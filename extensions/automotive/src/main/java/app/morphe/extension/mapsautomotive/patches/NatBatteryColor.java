package app.morphe.extension.mapsautomotive.patches;

final class NatBatteryColor {
    private NatBatteryColor() {}
    static int resolve(Integer soc, boolean dark, int unavailable) {
        if (soc == null) return unavailable;
        if (soc > 50) return dark ? 0xff43e794 : 0xff008c48;
        if (soc >= 30) return dark ? 0xffffbd42 : 0xffc98300;
        if (soc >= 20) return dark ? 0xffff8c42 : 0xffd45b08;
        return dark ? 0xffff5c65 : 0xffd32335;
    }

    static int fill(Integer soc) {
        return soc == null ? 0 : Math.max(0, Math.min(100, soc));
    }
}
