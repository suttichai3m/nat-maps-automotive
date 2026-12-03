package app.morphe.extension.mapsautomotive.patches;

final class NatBatteryRules {
    enum Mode { ACTIVE, OPTIONAL_PAUSED, SLEEP }
    private NatBatteryRules() {}

    static Mode decide(boolean interactive, boolean verifiedOff, boolean oemLow) {
        if (!interactive || verifiedOff) return Mode.SLEEP;
        return oemLow ? Mode.OPTIONAL_PAUSED : Mode.ACTIVE;
    }

    static String powerMode(Object raw) {
        if (!(raw instanceof Integer)) return null;
        switch ((Integer) raw) {
            case 0: return "OFF";
            case 1: return "ACC";
            case 2: return "ON";
            case 3: return "READY";
            default: return null;
        }
    }

    static boolean fresh(long now, long at, long ttl) {
        return at >= 0 && now >= at && now - at <= ttl;
    }
}
