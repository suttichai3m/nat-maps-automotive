package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.TreeSet;

/** Read-only thermal diagnostics. Uses the existing battery worker and never guesses motor FIDs or units. */
final class NatThermalMonitor {
    private static volatile boolean discovered;
    private static volatile String candidates = "SDK discovery pending";
    private static volatile String today = "No recorded samples";
    private static volatile String todayDate = "";
    private static volatile String historyStatus = "Waiting for valid battery sample";
    private static final long FRESH_MS = 180000;
    private NatThermalMonitor() {}

    // Worker only. Inspect public declarations, not feature values; no additional SDK polling or permission wrapper.
    static void discoverOnce() {
        if (discovered) return;
        discovered = true;
        TreeSet<String> found = new TreeSet<>();
        String root = "android.hardware.bydauto.";
        String[] classes = {"BYDAutoFeatureIds", "BYDAutoFeatureIds$Energy",
            "BYDAutoFeatureIds$Statistic", "BYDAutoFeatureIds$Motor",
            "statistic.BYDAutoStatisticDevice", "energy.BYDAutoEnergyDevice",
            "motor.BYDAutoMotorDevice", "power.BYDAutoPowerDevice",
            "instrument.BYDAutoInstrumentDevice"};
        for (String name : classes) {
            try {
                Class<?> type = Class.forName(root + name, false, NatThermalMonitor.class.getClassLoader());
                for (Field f : type.getFields()) {
                    if (Modifier.isStatic(f.getModifiers()) && thermalName(f.getName()))
                        found.add(name + "." + f.getName());
                }
                for (Method m : type.getMethods()) {
                    if (m.getName().startsWith("get") && thermalName(m.getName()))
                        found.add(name + "." + m.getName() + "(" + m.getParameterTypes().length + " args)");
                }
            } catch (Exception | LinkageError unavailable) { /* optional firmware class */ }
        }
        StringBuilder text = new StringBuilder();
        int n = 0;
        for (String item : found) {
            if (n++ == 30) { text.append("\n… more candidates omitted"); break; }
            if (text.length() > 0) text.append('\n');
            text.append(item);
        }
        candidates = text.length() == 0 ? "No matching public declarations found" : text.toString();
        ReportLog.i("NatThermal", "Unverified declarations (no calls): " + candidates);
    }

    static boolean thermalName(String name) {
        String s = name.toUpperCase(Locale.ROOT);
        return (s.contains("TEMP") || s.contains("THERMAL") || s.contains("OVERHEAT")
            || s.contains("COOLANT") || s.contains("COOLING"))
            && (s.contains("MOTOR") || s.contains("INVERTER") || s.contains("CONTROLLER")
            || s.contains("BATTERY") || s.contains("WATER") || s.contains("COOLANT"));
    }

    static boolean fresh(long ageMs) { return ageMs >= 0 && ageMs <= FRESH_MS; }

    // Called once per actual battery read, never from the UI. Invalid channels remain NULL.
    static void record(Context context, BydBatteryHealth.Raw raw, long wall) {
        if (context == null || raw == null) return;
        int avg = BydBatteryHealth.celsius(raw.average);
        int high = BydBatteryHealth.celsius(raw.highest);
        int low = BydBatteryHealth.celsius(raw.lowest);
        int na = BydBatteryHealth.UNAVAILABLE;
        if (high != na && low != na && high < low) {
            historyStatus = "Inconsistent battery extrema; sample rejected";
            return;
        }
        if (avg != na && ((high != na && avg > high) || (low != na && avg < low))) {
            historyStatus = "Inconsistent battery average; sample rejected";
            return;
        }
        if (avg == na && high == na && low == na) {
            historyStatus = "No valid battery reading";
            return;
        }
        try {
            String date = NatHistoryStore.day(wall);
            String summary = NatHistoryStore.get(context).recordThermal(wall, avg, high, low);
            today = summary;
            todayDate = date;
            historyStatus = "Saved locally";
        } catch (RuntimeException e) {
            historyStatus = "Local history unavailable: " + e.getClass().getSimpleName();
            ReportLog.i("NatThermal", historyStatus);
        }
    }
    static String diagnostics(Context context) {
        String permission="android.permission.BYDAUTO_STATISTIC_GET";
        boolean granted=context.checkSelfPermission(permission)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        StringBuilder out=new StringBuilder("BYD thermal diagnostics · read only\n")
            .append("Battery method: BYDAutoStatisticDevice.get(int[], Class)\n")
            .append("Permission ").append(permission).append(": ").append(granted?"GRANTED":"NOT GRANTED by Android").append('\n')
            .append("Unit: °C · decode raw − 40 · raw 0 and failed reads unavailable\n");
        try {
            org.json.JSONObject sample=BydBatteryPatch.natHealthSnapshot();
            if(sample!=null) {
                long age=sample.optLong("temp_read_age_s",-1);
                out.append("Last read: ").append(age>=0?age+" s ago":"N/A").append('\n')
                    .append("Availability: ").append(NatThermalWarning.dataStatus(age,sample.optJSONObject("temp_c"))).append('\n')
                    .append("Raw: ").append(sample.opt("temp_raw")).append('\n')
                    .append("Decoded: ").append(sample.opt("temp_c")).append('\n');
            }else out.append("Battery reading: N/A\n");
        } catch(Exception unavailable){out.append("Battery reading: N/A\n");}
        return out.append("Motor / coolant / inverter / ECU warning: unverified\n")
            .append("Public declarations found (candidate discovery only):\n").append(candidates).toString();
    }

    static String candidates() { return candidates; }
    static String historyStatus() { return historyStatus; }
    static String today() {
        return NatHistoryStore.day(System.currentTimeMillis()).equals(todayDate) ? today : "No loaded samples today";
    }
}
