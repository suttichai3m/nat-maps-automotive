package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Reads the traction battery from OverDrive's local HTTP API, for cars whose own source is
 * unavailable or untested: {@link BydEnergyReader} needs the DiLink 3 BYD SDK and
 * {@link TsEnergyReader} the TS car adapter, and BYD battery is off by default on DiLink 5.
 * OverDrive runs on the head unit and already reads the car; this asks it over 127.0.0.1
 * instead of reaching for the vehicle SDK a second time, which the SDK's single-consumer
 * getters do not always allow.
 * <p>
 * Reads only. No vehicle command is sent and no OverDrive setting is changed.
 * <p>
 * Configuration — a JSON file the owner drops in the app's own external files directory,
 * which adb can write without a storage permission:
 * <pre>
 * adb push overdrive.json /sdcard/Android/data/&lt;package&gt;/files/overdrive.json
 * {"baseUrl": "http://127.0.0.1:8080", "token": "&lt;OverDrive device token&gt;"}
 * </pre>
 * Without that file this reader stays off and the existing sources are chosen as before.
 * The device token is OverDrive's own (Settings → the device token it shows); it is exchanged
 * for a short-lived JWT through {@code POST /auth/token} and kept in memory only.
 * <p>
 * Endpoint: {@code GET /api/launcher/v1/summary}, OverDrive's stable aggregation face, which
 * carries {@code range.socPct}, {@code range.elecKm} and {@code battery.usableKwh}. Remaining
 * energy is usable capacity × SOC — an estimate from capacity and SOH, not a BMS reading, so it
 * moves in SOC steps rather than the BMS's 0.1 kWh steps. The odometer is not in that summary;
 * it is taken from {@code /api/mqtt/telemetry} when OverDrive's MQTT publisher is configured,
 * and is otherwise reported unknown (-1), which turns off the odometer-based consumption
 * learning in {@link BydCalibration} and leaves the rest of the forecast working.
 * <p>
 * Transport: a plain socket to the loopback address, not HttpURLConnection. Android blocks
 * cleartext HTTP from targetSdk 28 on and exempts no host, loopback included, so a URL
 * connection to OverDrive would be refused unless Maps' own network security config were
 * rewritten — which would mean touching Google's. A socket carries the same request without
 * changing that policy for the rest of the app. The request never leaves the head unit.
 */
final class OverDriveEnergyReader implements BydBatterySource {
    private static final String TAG = "MorpheBydBattery";
    static final String CONFIG_FILE = "overdrive.json";
    private static final String DEFAULT_BASE = "http://127.0.0.1:8080";
    /** Short: this runs on the battery worker, which polls every 10 s. */
    private static final int CONNECT_TIMEOUT_MS = 1500, READ_TIMEOUT_MS = 2500;
    /** Re-login this long before the JWT's own expiry. */
    private static final long JWT_MARGIN_MS = 60_000;
    /** The odometer is optional: ask again this often, not on every poll. */
    private static final long ODOMETER_EVERY_MS = 5 * 60_000;
    /** Reject a usable-capacity figure outside this band, as TsEnergyReader rejects energy. */
    private static final double MIN_KWH = 1, MAX_KWH = 150;

    private String baseUrl;
    private String deviceToken;
    private String jwt;
    private long jwtExpiresAtMs;
    private int odometer01km = -1;
    private long odometerAskedAtMs;
    private String lastValidity;

    /** Whether the owner has configured this source. Checked before the reader is chosen. */
    static boolean configured(Context context) {
        return config(context) != null;
    }

    private static JSONObject config(Context context) {
        try {
            File dir = context.getExternalFilesDir(null);
            if (dir == null) return null;
            File file = new File(dir, CONFIG_FILE);
            if (!file.isFile() || file.length() > 8192) return null;
            byte[] bytes = new byte[(int) file.length()];
            try (InputStream in = new FileInputStream(file)) {
                int read = 0;
                while (read < bytes.length) {
                    int n = in.read(bytes, read, bytes.length - read);
                    if (n < 0) break;
                    read += n;
                }
            }
            JSONObject json = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            String token = json.optString("token", "");
            return token.isEmpty() ? null : json;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public String init(Context context) {
        try {
            JSONObject json = config(context.getApplicationContext());
            if (json == null) return "overdrive_not_configured";
            baseUrl = trimSlash(json.optString("baseUrl", DEFAULT_BASE));
            deviceToken = json.optString("token", "");
            // A remote host would send the device token off the car; keep this to the head unit.
            if (!isLocal(baseUrl)) {
                baseUrl = null;
                return "overdrive_refused non_local_base_url";
            }
            return "overdrive " + baseUrl;
        } catch (Throwable e) {
            baseUrl = null;
            return "overdrive error " + BydEnergyReader.describe(e);
        }
    }

    @Override
    public boolean ready() {
        return baseUrl != null && deviceToken != null && !deviceToken.isEmpty();
    }

    @Override
    public BydEnergyReader.Sample read() throws Exception {
        if (!ready()) return null;

        JSONObject summary = getJson("/api/launcher/v1/summary", true);
        if (summary == null) return null;

        JSONObject range = summary.optJSONObject("range");
        JSONObject battery = summary.optJSONObject("battery");
        double soc = optDouble(range, "socPct", optDouble(battery, "socPct", Double.NaN));
        double usableKwh = optDouble(battery, "usableKwh", Double.NaN);

        // Validity in the order TsEnergyReader uses, so the log reads the same way.
        String validity = !(soc > 0 && soc <= 100) ? "soc"
                : !(usableKwh > MIN_KWH && usableKwh < MAX_KWH) ? "usable_capacity"
                : "ok";
        if (!validity.equals(lastValidity)) {
            lastValidity = validity;
            ReportLog.i(TAG, "OverDrive reading " + (validity.equals("ok") ? "valid" : "rejected (" + validity + ")")
                    + ": soc=" + soc + " usableKwh=" + usableKwh);
        }
        if (!validity.equals("ok")) return null;

        refreshOdometer();

        BydEnergyReader.Sample sample = new BydEnergyReader.Sample();
        sample.elapsed = SystemClock.elapsedRealtime();
        sample.wall = System.currentTimeMillis();
        sample.soc = soc;
        sample.energy = usableKwh * (soc / 100.0);
        sample.mileage = odometer01km;
        // OverDrive exposes no finer battery-level counter here.
        sample.raw = -1;
        // Values arrive in km and kWh already; no unit code to translate.
        sample.mileageUnit = odometer01km >= 0 ? 1 : -1;
        sample.consumptionUnit = -1;
        sample.telemetryStatus = "source=overdrive;energy=estimated_from_usable_kwh"
                + ";odometer=" + (odometer01km >= 0 ? "ok" : "unavailable")
                + ";elec_range_km=" + optDouble(range, "elecKm", Double.NaN);
        return sample;
    }

    /**
     * The odometer, when OverDrive's MQTT publisher is configured. Optional on purpose: a car
     * without it still gets SOC and energy, and a failure here never fails a reading.
     */
    private void refreshOdometer() {
        long now = SystemClock.elapsedRealtime();
        if (odometerAskedAtMs != 0 && now - odometerAskedAtMs < ODOMETER_EVERY_MS) return;
        odometerAskedAtMs = now;
        try {
            JSONObject response = getJson("/api/mqtt/telemetry", true);
            JSONObject telemetry = response == null ? null : response.optJSONObject("telemetry");
            if (telemetry == null) return;
            double km = telemetry.optDouble("odometer", Double.NaN);
            if (km > 0 && km < 2_000_000) odometer01km = (int) Math.round(km * 10);
        } catch (Throwable ignored) {
            // Keeps the last known value; the reading itself does not depend on it.
        }
    }

    /** A JSON GET with the session JWT, logging in first and once more after a 401. */
    private JSONObject getJson(String path, boolean mayRetry) throws Exception {
        if (!ensureJwt()) return null;
        Response response = request("GET", path, "Bearer " + jwt, null);
        if (response == null) return null;
        if (response.status == 401 || response.status == 403) {
            jwt = null;
            jwtExpiresAtMs = 0;
            return mayRetry ? getJson(path, false) : null;
        }
        if (response.status != 200) return null;
        return new JSONObject(response.body);
    }

    private boolean ensureJwt() throws Exception {
        if (jwt != null && SystemClock.elapsedRealtime() < jwtExpiresAtMs) return true;
        String payload = new JSONObject().put("token", deviceToken).toString();
        Response response = request("POST", "/auth/token", null, payload);
        if (response == null || response.status != 200) return false;
        JSONObject json = new JSONObject(response.body);
        if (!json.optBoolean("success", false)) {
            // A wrong or regenerated device token lands here; say so once per change.
            String error = json.optString("error", "login_failed");
            if (!error.equals(lastValidity)) {
                lastValidity = error;
                ReportLog.i(TAG, "OverDrive login refused: " + error);
            }
            return false;
        }
        jwt = json.optString("jwt", "");
        if (jwt.isEmpty()) return false;
        long expiresInS = json.optLong("expiresIn", 0);
        long lifetimeMs = expiresInS > 0 ? expiresInS * 1000 : 10 * 60_000;
        jwtExpiresAtMs = SystemClock.elapsedRealtime() + Math.max(0, lifetimeMs - JWT_MARGIN_MS);
        return true;
    }

    private static final class Response {
        int status;
        String body;
    }

    /**
     * One HTTP/1.1 exchange on the loopback socket. {@code Connection: close} lets the body be
     * read to the end of the stream, so neither Content-Length nor chunked framing is parsed.
     * Returns null when the socket, the status line or the header block does not come through.
     */
    private Response request(String method, String path, String authorization, String bodyJson)
            throws Exception {
        URI url = URI.create(baseUrl);
        int port = url.getPort() > 0 ? url.getPort() : 80;
        byte[] payload = bodyJson == null ? null : bodyJson.getBytes(StandardCharsets.UTF_8);

        StringBuilder head = new StringBuilder()
                .append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                .append("Host: ").append(url.getHost()).append(':').append(port).append("\r\n")
                .append("User-Agent: NatMaps-OverDriveReader\r\n")
                .append("Accept: application/json\r\n")
                .append("Connection: close\r\n");
        if (authorization != null) head.append("Authorization: ").append(authorization).append("\r\n");
        if (payload != null) {
            head.append("Content-Type: application/json\r\n")
                    .append("Content-Length: ").append(payload.length).append("\r\n");
        }
        head.append("\r\n");

        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(url.getHost(), port), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            OutputStream out = socket.getOutputStream();
            out.write(head.toString().getBytes(StandardCharsets.UTF_8));
            if (payload != null) out.write(payload);
            out.flush();

            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (InputStream in = socket.getInputStream()) {
                byte[] chunk = new byte[4096];
                int n;
                // The summary is a few kB; a runaway response is cut rather than held.
                while ((n = in.read(chunk)) > 0 && buffer.size() < 256 * 1024) buffer.write(chunk, 0, n);
            }
            String raw = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            int split = raw.indexOf("\r\n\r\n");
            if (split < 0) return null;
            String statusLine = raw.substring(0, Math.max(0, raw.indexOf("\r\n")));
            String[] parts = statusLine.split(" ");
            if (parts.length < 2) return null;
            Response response = new Response();
            response.status = Integer.parseInt(parts[1]);
            response.body = raw.substring(split + 4);
            return response;
        }
    }

    private static double optDouble(JSONObject json, String key, double fallback) {
        return json == null ? fallback : json.optDouble(key, fallback);
    }

    private static String trimSlash(String url) {
        String out = url == null ? "" : url.trim();
        while (out.endsWith("/")) out = out.substring(0, out.length() - 1);
        return out.isEmpty() ? DEFAULT_BASE : out;
    }

    /** Only the head unit itself: the device token must not leave the car. */
    private static boolean isLocal(String url) {
        try {
            String host = URI.create(url).getHost();
            return "127.0.0.1".equals(host) || "localhost".equals(host) || "[::1]".equals(host)
                    || "::1".equals(host);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
