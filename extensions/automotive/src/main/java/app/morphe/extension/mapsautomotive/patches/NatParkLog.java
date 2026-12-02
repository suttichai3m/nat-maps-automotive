package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.Environment;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * NAT Park Log (experimental, off until the owner turns it on). Like a parking-spot memory, but for a
 * ride-hailing driver: each shift into P saves where, when, the battery and the odometer, and the next shift
 * out of P saves how long the car waited there. The phone app (NAT Drive) reads these to learn which waiting
 * spots and hours bring jobs fastest.
 * <p>
 * On only when {@code Documents/nat-config.json} in Maps' external files holds {@code "parkLog": true}:
 * <pre>
 * {"parkLog": true, "telegramToken": "123:ABC", "telegramChatId": "123456", "sendDepart": true}
 * </pre>
 * Events are appended to {@code Documents/nat-park-log.jsonl} (one JSON object per line). With a Telegram bot
 * token and chat id, each event is also sent to the owner's own Telegram chat, with a machine-readable
 * {@code #NATPARK} line that NAT Drive can import from a paste.
 * <p>
 * Called from BYD battery's worker thread on each reading ({@link #onSample}); never throws, never blocks it
 * (the network send runs on its own thread). The position is read only at these two moments and goes only to
 * the owner's file and the owner's own bot.
 */
final class NatParkLog {
    private static final String TAG = "NatParkLog";
    static final String CONFIG_FILE = "nat-config.json";
    static final String LOG_FILE = "nat-park-log.jsonl";
    /** A park within this of the previous one is the same stop (P, R, P while parking). */
    static final long MIN_GAP_MS = 90_000;
    /** The config file is read again at most this often. */
    private static final long CONFIG_RECHECK_MS = 60_000;
    /** A last known fix older than this is not where the car is now. */
    static final long MAX_FIX_AGE_MS = 10 * 60_000;
    private static final int HTTP_TIMEOUT_MS = 15_000;

    private static BydGear gear;
    private static boolean gearTried;
    private static int lastGear = BydGear.UNKNOWN;
    private static long parkedAtWall, lastParkWall, configReadAt;
    private static double parkedSoc = Double.NaN;
    private static Config config;
    private static boolean failureLogged;

    private NatParkLog() {
    }

    static final class Config {
        boolean parkLog;
        boolean sendDepart = true;
        String telegramToken = "";
        String telegramChatId = "";

        boolean telegram() {
            return !telegramToken.isEmpty() && !telegramChatId.isEmpty();
        }

        /** Plain Java: the config from the file's text; off when the text is not a JSON object. */
        static Config parse(String text) {
            Config c = new Config();
            try {
                JSONObject json = new JSONObject(text);
                c.parkLog = json.optBoolean("parkLog", false);
                c.sendDepart = json.optBoolean("sendDepart", true);
                c.telegramToken = json.optString("telegramToken", "").trim();
                c.telegramChatId = json.optString("telegramChatId", "").trim();
            } catch (Throwable error) {
                c.parkLog = false;
            }
            return c;
        }
    }

    /** One event, written as one line of the log. */
    static final class Event {
        String kind; // "park" or "depart"
        long wall;
        double lat = Double.NaN, lng = Double.NaN;
        double soc = Double.NaN;
        double odometerKm = Double.NaN;
        long waitMinutes = -1;

        boolean located() {
            return !Double.isNaN(lat) && !Double.isNaN(lng);
        }

        String json() {
            try {
                JSONObject o = new JSONObject();
                o.put("type", kind);
                o.put("ts", wall);
                o.put("time", iso(wall));
                if (located()) {
                    o.put("lat", round(lat, 6));
                    o.put("lng", round(lng, 6));
                }
                if (!Double.isNaN(soc)) o.put("soc", soc);
                if (!Double.isNaN(odometerKm)) o.put("odoKm", round(odometerKm, 1));
                if (waitMinutes >= 0) o.put("waitMin", waitMinutes);
                return o.toString();
            } catch (Throwable error) {
                return "{}";
            }
        }

        /** The machine-readable line NAT Drive imports: #NATPARK|v1|kind|ts|lat|lng|soc|odoKm|waitMin. Plain Java. */
        String tag() {
            return "#NATPARK|v1|" + kind + "|" + wall + "|" + (located() ? fmt(lat, 6) : "") + "|"
                    + (located() ? fmt(lng, 6) : "") + "|" + (Double.isNaN(soc) ? "" : fmt(soc, 0)) + "|"
                    + (Double.isNaN(odometerKm) ? "" : fmt(odometerKm, 1)) + "|" + (waitMinutes >= 0 ? waitMinutes : "");
        }

        /** The Thai message for Telegram. Plain Java. */
        String message() {
            StringBuilder b = new StringBuilder();
            String clock = clock(wall);
            if ("park".equals(kind)) {
                b.append("🅿️ จอดแล้ว ").append(clock).append('\n');
            } else {
                b.append("🚗 ออกจากจุดจอด ").append(clock);
                if (waitMinutes >= 0) b.append(" · รอ ").append(waitMinutes).append(" นาที");
                b.append('\n');
            }
            if (!Double.isNaN(soc)) b.append("🔋 ").append(fmt(soc, 0)).append('%');
            if (!Double.isNaN(odometerKm)) b.append(Double.isNaN(soc) ? "" : " · ").append("ไมล์ ").append(fmt(odometerKm, 1)).append(" km");
            if (!Double.isNaN(soc) || !Double.isNaN(odometerKm)) b.append('\n');
            if (located()) b.append("📍 https://maps.google.com/?q=").append(fmt(lat, 6)).append(',').append(fmt(lng, 6)).append('\n');
            b.append(tag());
            return b.toString();
        }
    }

    /** Worker thread. One BYD battery reading: watches the gear for P. Never throws. */
    static void onSample(Context context, long wall, double soc, int mileage01km) {
        try {
            long now = System.currentTimeMillis();
            if (config == null || now - configReadAt >= CONFIG_RECHECK_MS) {
                configReadAt = now;
                config = readConfig(context);
            }
            if (!config.parkLog) return;
            BydGear reader = gearReader(context);
            if (reader == null) return;
            int value = reader.read();
            if (value == BydGear.UNKNOWN) return;
            int previous = lastGear;
            lastGear = value;
            if (previous == BydGear.UNKNOWN || previous == value) return;
            double odometer = mileage01km > 0 ? mileage01km / 10.0 : Double.NaN;
            if (value == BydGear.PARK) {
                if (lastParkWall != 0 && wall - lastParkWall < MIN_GAP_MS && parkedAtWall != 0) return;
                lastParkWall = wall;
                parkedAtWall = wall;
                parkedSoc = soc;
                emit(context, event("park", wall, soc, odometer, -1, context));
            } else if (previous == BydGear.PARK && BydGear.driving(value) && parkedAtWall != 0) {
                long waited = waitMinutes(parkedAtWall, wall);
                parkedAtWall = 0;
                emit(context, event("depart", wall, soc, odometer, waited, context));
            }
        } catch (Throwable error) {
            if (!failureLogged) {
                failureLogged = true;
                ReportLog.w(TAG, "park log failed: " + error.getClass().getName());
            }
        }
    }

    /** Plain Java: whole minutes from parking to leaving, never negative. */
    static long waitMinutes(long parkedWall, long departWall) {
        return Math.max(0, (departWall - parkedWall) / 60_000);
    }

    private static Event event(String kind, long wall, double soc, double odometerKm, long waited, Context context) {
        Event e = new Event();
        e.kind = kind;
        e.wall = wall;
        e.soc = soc >= 0 && soc <= 100 ? soc : Double.NaN;
        e.odometerKm = odometerKm;
        e.waitMinutes = waited;
        Location fix = lastFix(context);
        if (fix != null) {
            e.lat = fix.getLatitude();
            e.lng = fix.getLongitude();
        }
        return e;
    }

    private static void emit(Context context, Event e) {
        append(context, e.json());
        ReportLog.i(TAG, "park log: " + e.kind + (e.waitMinutes >= 0 ? " after " + e.waitMinutes + " min" : ""));
        Config c = config;
        if (c == null || !c.telegram()) return;
        if ("depart".equals(e.kind) && !c.sendDepart) return;
        String token = c.telegramToken, chat = c.telegramChatId, text = e.message();
        new Thread(() -> sendTelegram(token, chat, text), TAG + "-send").start();
    }

    private static BydGear gearReader(Context context) {
        if (!gearTried) {
            gearTried = true;
            BydGear reader = new BydGear();
            String status = reader.init(context);
            ReportLog.i(TAG, "gear for park log: " + status);
            if (reader.ready()) gear = reader;
        }
        return gear;
    }

    private static Location lastFix(Context context) {
        try {
            LocationManager manager = (LocationManager) context.getApplicationContext().getSystemService(Context.LOCATION_SERVICE);
            if (manager == null) return null;
            Location best = null;
            for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                Location fix;
                try {
                    fix = manager.getLastKnownLocation(provider);
                } catch (Throwable error) {
                    continue;
                }
                if (fix != null && (best == null || fix.getTime() > best.getTime())) best = fix;
            }
            if (best == null || System.currentTimeMillis() - best.getTime() > MAX_FIX_AGE_MS) return null;
            return best;
        } catch (Throwable error) {
            return null;
        }
    }

    private static File documents(Context context) {
        File base = context.getApplicationContext().getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (base != null && !base.exists()) base.mkdirs();
        return base;
    }

    private static Config readConfig(Context context) {
        File base = documents(context);
        File file = base != null ? new File(base, CONFIG_FILE) : null;
        if (file == null || !file.isFile() || file.length() > 16_384) return new Config();
        try (InputStream in = new FileInputStream(file)) {
            return Config.parse(new String(readAll(in), StandardCharsets.UTF_8));
        } catch (Throwable error) {
            return new Config();
        }
    }

    private static synchronized void append(Context context, String line) {
        File base = documents(context);
        if (base == null) return;
        try (OutputStream out = new FileOutputStream(new File(base, LOG_FILE), true)) {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Throwable error) {
            ReportLog.w(TAG, "park log not written: " + error.getClass().getName());
        }
    }

    private static void sendTelegram(String token, String chat, String text) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://api.telegram.org/bot" + token + "/sendMessage");
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(HTTP_TIMEOUT_MS);
            connection.setReadTimeout(HTTP_TIMEOUT_MS);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            String body = "chat_id=" + URLEncoder.encode(chat, "UTF-8") + "&disable_web_page_preview=true&text="
                    + URLEncoder.encode(text, "UTF-8");
            try (OutputStream out = connection.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            // The token is never logged.
            ReportLog.i(TAG, "telegram send: HTTP " + code);
        } catch (Throwable error) {
            ReportLog.w(TAG, "telegram send failed: " + error.getClass().getName());
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    static String fmt(double value, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    private static double round(double value, int decimals) {
        double scale = Math.pow(10, decimals);
        return Math.round(value * scale) / scale;
    }

    private static String iso(long wall) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT);
        format.setTimeZone(TimeZone.getDefault());
        return format.format(new Date(wall));
    }

    private static String clock(long wall) {
        SimpleDateFormat format = new SimpleDateFormat("HH:mm", Locale.ROOT);
        format.setTimeZone(TimeZone.getDefault());
        return format.format(new Date(wall));
    }
}
