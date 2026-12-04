package app.morphe.extension.mapsautomotive.patches;

import java.util.Locale;

final class NatCockpitVisibility {
    enum State { VALID, UNSUPPORTED, UNAVAILABLE, STALE, DISCONNECTED, INVALID }
    private NatCockpitVisibility(){}
    static State state(String value){
        String text=value.trim().toUpperCase(Locale.ROOT);
        if(text.contains("DISCONNECT"))return State.DISCONNECTED;
        if(text.contains("STALE"))return State.STALE;
        if(text.contains("UNSUPPORTED")||text.contains("UNCONFIRMED"))return State.UNSUPPORTED;
        if(text.isEmpty()||text.equals("—")||text.equals("N/A")||text.startsWith("N/A ")
            ||text.contains("NO SIGNAL")||text.contains("NO FRESH")||text.contains("INSUFFICIENT DATA"))return State.UNAVAILABLE;
        if(text.matches(".*(^|\\s)(NAN|INFINITY)(\\s|$).*"))return State.INVALID;
        return State.VALID;
    }
    static boolean visible(String id,String value){
        return "soc".equals(id)||"arrival".equals(id)||"gps".equals(id)||"byd".equals(id)
            ||"connection".equals(id)||"oemWarning".equals(id)||"tyreWarning".equals(id)
            ||state(value)==State.VALID;
    }
}
