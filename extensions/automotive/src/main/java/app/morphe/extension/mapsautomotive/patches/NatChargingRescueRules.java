package app.morphe.extension.mapsautomotive.patches;

final class NatChargingRescueRules {
    enum Mode { NORMAL_EV_DASHBOARD, CHARGING_RECOMMENDATION_MODE }

    static Mode mode(Integer arrival, double reserve) {
        return arrival != null && (arrival < 0 || arrival < reserve)
                ? Mode.CHARGING_RECOMMENDATION_MODE : Mode.NORMAL_EV_DASHBOARD;
    }

    // Straight-line distance cannot establish road reachability. This screen uses it
    // only to screen out candidates and displays the result as an optimistic estimate.
    static double stationSoc(Integer current, double km, double kwhPerKm, double capacity) {
        if (current == null || current < 0 || current > 100 || !Double.isFinite(km)
                || km < 0 || !Double.isFinite(kwhPerKm) || kwhPerKm <= 0
                || !Double.isFinite(capacity) || capacity <= 0) return Double.NaN;
        return current - km * kwhPerKm / capacity * 100;
    }

    static int rankBand(double estimatedArrival, double reserve) {
        return (int) Math.floor((estimatedArrival - reserve) / 5);
    }
}
