package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * V5.5.6 (Claude): read-only BYD SDK explorer. Every 60 s on the telemetry worker it opens each known
 * BYDAuto*Device through the read-only permission wrapper and calls only public, zero-argument getters
 * ("get*"). Raw results go to the diagnostic report and to Documents/nat-sdk-explorer.txt, so the car itself
 * shows which getters exist and what they return. It never calls a setter, never takes arguments, never
 * registers a listener. Values are shown on the dashboard only when a rule below accepts them.
 */
final class NatSdkExplorer {
    private NatSdkExplorer() {}

    private static final String PREFIX = "android.hardware.bydauto.";
    private static final String[] DEVICES = {
        "bodywork.BYDAutoBodyworkDevice", "charging.BYDAutoChargingDevice", "energy.BYDAutoEnergyDevice",
        "engine.BYDAutoEngineDevice", "gearbox.BYDAutoGearboxDevice", "instrument.BYDAutoInstrumentDevice",
        "power.BYDAutoPowerDevice", "statistic.BYDAutoStatisticDevice", "tyre.BYDAutoTyreDevice",
        "ac.BYDAutoAcDevice", "speed.BYDAutoSpeedDevice", "setting.BYDAutoSettingDevice",
        "sensor.BYDAutoSensorDevice", "safetybelt.BYDAutoSafetyBeltDevice", "light.BYDAutoLightDevice"
    };
    private static final long EVERY_MS = 60_000;
    private static final int MAX_METHODS = 120;

    private static volatile JSONObject last = new JSONObject();
    private static volatile String lastText = "SDK explorer: waiting";
    private static long next = 0;

    static JSONObject snapshot() { return last; }
    static String text() { return lastText; }

    /** Worker thread only. */
    static void poll(Context context) {
        long now = SystemClock.elapsedRealtime();
        if (context == null || now < next) return;
        next = now + EVERY_MS;
        JSONObject out = new JSONObject();
        StringBuilder text = new StringBuilder("NAT SDK explorer (read-only getters) ")
                .append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new java.util.Date())).append('\n');
        Map<String, Object> flat = new LinkedHashMap<>();
        Context reader = NatSdkReadContext.readAll(context.getApplicationContext());
        for (String name : DEVICES) {
            JSONObject device = new JSONObject();
            String key = name.substring(0, name.indexOf('.'));
            try {
                Class<?> type = Class.forName(PREFIX + name);
                Object instance = null;
                String instanceState = "ok";
                try { instance = type.getMethod("getInstance", Context.class).invoke(null, reader); }
                catch (Throwable error) { instanceState = BydEnergyReader.describe(error); }
                if (instance == null && "ok".equals(instanceState)) instanceState = "null instance";
                put(device, "instance", instanceState);
                text.append('\n').append(key).append(" • ").append(instanceState).append('\n');
                int count = 0;
                Method[] methods = type.getMethods();
                Arrays.sort(methods, (a, b) -> a.getName().compareTo(b.getName()));
                for (Method m : methods) {
                    if (!getter(m) || count++ >= MAX_METHODS) continue;
                    String label = m.getName();
                    Object value;
                    if (instance == null) value = "no instance";
                    else try { value = render(BydEnergyReader.invoke(m, instance)); }
                    catch (Throwable error) { value = "ERR " + BydEnergyReader.describe(error); }
                    put(device, label, value);
                    flat.put(key + "." + label, value);
                    text.append("  ").append(label).append(" = ").append(value).append('\n');
                }
            } catch (ClassNotFoundException missing) {
                put(device, "instance", "class not on this firmware");
                text.append('\n').append(key).append(" • class not on this firmware\n");
            } catch (Throwable error) {
                put(device, "instance", BydEnergyReader.describe(error));
            }
            put(out, key, device);
        }
        put(out, "captured_wall_ms", System.currentTimeMillis());
        last = out;
        lastText = text.toString();
        publish(flat);
        save(lastText);
    }

    private static boolean getter(Method m) {
        if (!Modifier.isPublic(m.getModifiers()) || Modifier.isStatic(m.getModifiers())) return false;
        if (m.getParameterTypes().length != 0 || !m.getName().startsWith("get") || m.getName().equals("getInstance")) return false;
        Class<?> r = m.getReturnType();
        return r.isPrimitive() && r != void.class || r == String.class || r == int[].class || r == double[].class || r == float[].class;
    }

    private static Object render(Object value) {
        if (value == null) return "null";
        if (value instanceof int[]) return Arrays.toString((int[]) value);
        if (value instanceof double[]) return Arrays.toString((double[]) value);
        if (value instanceof float[]) return Arrays.toString((float[]) value);
        return value;
    }

    /** Dashboard values the explorer may fill, each with a plain acceptance rule; unverified scales stay raw. */
    private static void publish(Map<String, Object> flat) {
        for (Map.Entry<String, Object> e : flat.entrySet()) {
            String key = e.getKey().toLowerCase(Locale.ROOT);
            Double number = number(e.getValue());
            if (number == null) continue;
            if (key.startsWith("charging.")) {
                if (key.contains("state") || key.contains("status"))
                    NatVehicleData.recordExplored("Charging Status", e.getKey(), "", number, "Raw SDK code · meaning unverified");
                else if (key.contains("power"))
                    NatVehicleData.recordExplored("Charging Power", e.getKey(), "", number, "Raw SDK value · unit unverified");
                else if (key.contains("soc") || key.contains("percent"))
                    NatVehicleData.recordExplored("Charging SOC", e.getKey(), "%", number, "SDK");
                else if (key.contains("remain") || key.contains("time"))
                    NatVehicleData.recordExplored("Estimated Charging Time", e.getKey(), "", number, "Raw SDK value · unit unverified");
                else if (key.contains("capacity") || key.contains("energy"))
                    NatVehicleData.recordExplored("Charging Energy", e.getKey(), "", number, "Raw SDK value · unit unverified");
            }
            // 12V battery: only a value that is already a plausible volt reading; no scale is guessed.
            if (key.contains("voltage") && !key.contains("level") && !key.contains("hv") && !key.contains("cell")
                    && !key.startsWith("charging.") && number >= 8 && number <= 16)
                NatVehicleData.recordExplored("12V Battery Voltage", e.getKey(), "V", number, "SDK getter, read directly in volts");
        }
    }

    private static Double number(Object value) {
        if (value instanceof Number) {
            double d = ((Number) value).doubleValue();
            return Double.isFinite(d) && d != Integer.MIN_VALUE && d != -1 ? d : null;
        }
        return null;
    }

    private static void save(String text) {
        try {
            java.io.File dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS);
            if (dir == null || !(dir.isDirectory() || dir.mkdirs())) return;
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, "nat-sdk-explorer.txt"), false)) {
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) { /* the diagnostic report still carries it */ }
    }

    private static void put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (JSONException ignored) { }
    }
}
