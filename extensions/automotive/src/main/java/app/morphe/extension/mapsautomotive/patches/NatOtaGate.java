package app.morphe.extension.mapsautomotive.patches;

final class NatOtaGate {
    enum Navigation { UNKNOWN, UNAVAILABLE, IDLE, ROUTE_PREVIEW, STARTING, ACTIVE, STOPPING }
    enum Decision { READY, MANUALLY_CONFIRMED_PARKED, VEHICLE_DATA_STALE, VEHICLE_MOVING, NOT_PARKED, NAVIGATION_UNKNOWN, NAVIGATION_BUSY }

    static Decision evaluate(String gear, Double speed, Navigation navigation) {
        if (speed == null || !Double.isFinite(speed) || speed < 0 || gear == null || gear.equals("—"))
            return Decision.VEHICLE_DATA_STALE;
        if (speed != 0) return Decision.VEHICLE_MOVING;
        if (!gear.equals("P")) return Decision.NOT_PARKED;
        if (navigation == null || navigation == Navigation.UNKNOWN || navigation == Navigation.UNAVAILABLE) return Decision.NAVIGATION_UNKNOWN;
        return navigation == Navigation.IDLE ? Decision.READY : Decision.NAVIGATION_BUSY;
    }

    static Decision authorized(String gear, Double speed, Navigation navigation, long now, long expires) {
        Decision decision=evaluate(gear,speed,navigation);
        return decision==Decision.NAVIGATION_UNKNOWN && navigation==Navigation.UNKNOWN
                && now>=0 && expires>now ? Decision.MANUALLY_CONFIRMED_PARKED : decision;
    }

    static boolean allowsInstall(Decision decision) {
        return decision==Decision.READY || decision==Decision.MANUALLY_CONFIRMED_PARKED;
    }

    static boolean newer(long proposed, long installed) {
        return installed > 0 && proposed > installed;
    }
}
