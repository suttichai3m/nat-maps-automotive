package app.morphe.extension.mapsautomotive.patches;

final class NatChargingRescueRules {
    enum Mode {
        NORMAL_EV_DASHBOARD, CHARGING_RECOMMENDATION_MODE, RECALCULATING_ROUTE,
        INSUFFICIENT_DATA, EMERGENCY_CHARGING_CANDIDATES
    }

    static Mode mode(Integer arrival, double reserve, boolean suggest, boolean recalculating,
                     boolean routeExpected, boolean sameRoute, Mode previous) {
        if (recalculating) return Mode.RECALCULATING_ROUTE;
        if (arrival == null) return routeExpected ? Mode.INSUFFICIENT_DATA : Mode.NORMAL_EV_DASHBOARD;
        if (arrival <= 0 || (suggest && arrival < reserve)) return Mode.CHARGING_RECOMMENDATION_MODE;
        if (suggest && sameRoute && previous != Mode.NORMAL_EV_DASHBOARD
                && reserve > 0 && arrival < Math.min(100, reserve + 2)) {
            return Mode.CHARGING_RECOMMENDATION_MODE;
        }
        return Mode.NORMAL_EV_DASHBOARD;
    }

    enum BatteryBand { GREEN,YELLOW,ORANGE,RED,GREY }

    static BatteryBand batteryBand(Integer soc) {
        if(soc==null)return BatteryBand.GREY;
        if(soc<=0)return BatteryBand.RED;
        if(soc<10)return BatteryBand.ORANGE;
        if(soc<20)return BatteryBand.YELLOW;
        return BatteryBand.GREEN;
    }

    static int batteryFill(Integer value) {
        return value == null ? 0 : Math.max(0, Math.min(100, value));
    }

    static boolean canTryStationFallback(int code) {
        return code==401||code==403||code==404||code==502||code==503||code==504;
    }

    static double measuredCapacity(double kwh,double soc) {
        if(!Double.isFinite(kwh)||!Double.isFinite(soc)||soc<10||soc>100)return Double.NaN;
        double estimate=100*kwh/soc;
        return estimate>=5&&estimate<=150?estimate:Double.NaN;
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
