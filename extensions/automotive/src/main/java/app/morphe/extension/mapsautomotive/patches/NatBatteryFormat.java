package app.morphe.extension.mapsautomotive.patches;

final class NatBatteryFormat {
    enum Unit { PERCENT, RATIO }
    private NatBatteryFormat() {}

    static Integer physical(Number value, Unit unit) {
        if(value==null||unit==null)return null;
        double pct=value.doubleValue()*(unit==Unit.RATIO?100d:1d);
        return Double.isFinite(pct)&&pct>=0&&pct<=100?(int)Math.round(pct):null;
    }

    static String text(Integer percent) {
        if(percent==null||!NatSplitMath.validSoc(percent))return "—";
        return percent<0?"−"+(-(long)percent)+"%":percent+"%";
    }
}
