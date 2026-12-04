package app.morphe.extension.mapsautomotive.patches;

/** Accepts only native maneuver kinds and directional resource names observed in Maps. */
enum NatManeuverType {
    TURN_LEFT,TURN_RIGHT,SLIGHT_LEFT,SLIGHT_RIGHT,SHARP_LEFT,SHARP_RIGHT,KEEP_LEFT,KEEP_RIGHT,
    MERGE,STRAIGHT,U_TURN,ROUNDABOUT,ROUNDABOUT_EXIT,HIGHWAY_EXIT,DESTINATION,UNKNOWN;

    static NatManeuverType from(String kind,String icon,String side) {
        boolean left = "SIDE_LEFT".equals(side), right = "SIDE_RIGHT".equals(side);
        switch (kind) {
            case "STRAIGHT": return STRAIGHT;
            case "TURN": case "COUNTED_TURN":
                if ("maneuver_turn_slight_left".equals(icon) && !right) return SLIGHT_LEFT;
                if ("maneuver_turn_slight_right".equals(icon) && !left) return SLIGHT_RIGHT;
                if ("maneuver_turn_sharp_left".equals(icon) && !right) return SHARP_LEFT;
                if ("maneuver_turn_sharp_right".equals(icon) && !left) return SHARP_RIGHT;
                return left ? TURN_LEFT : right ? TURN_RIGHT : UNKNOWN;
            case "FORK": return left ? KEEP_LEFT : right ? KEEP_RIGHT : UNKNOWN;
            case "MERGE": return MERGE;
            case "UTURN": return U_TURN;
            case "ROUNDABOUT_ENTER": return ROUNDABOUT;
            case "ROUNDABOUT_EXIT": case "ROUNDABOUT_ENTER_AND_EXIT": return ROUNDABOUT_EXIT;
            case "OFF_RAMP": return HIGHWAY_EXIT;
            case "DESTINATION": return DESTINATION;
            default: return UNKNOWN;
        }
    }

    static int limit(int requested) { return Math.max(1,Math.min(4,requested)); }
    static int count(boolean enabled,int requested,int available) {
        return enabled ? Math.max(0,Math.min(limit(requested),available)) : 0;
    }
}
