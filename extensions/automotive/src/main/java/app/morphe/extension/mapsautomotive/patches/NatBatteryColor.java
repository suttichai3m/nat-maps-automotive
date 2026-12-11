package app.morphe.extension.mapsautomotive.patches;

final class NatBatteryColor {
    private NatBatteryColor() {}
    static int resolve(Integer soc, boolean dark, int unavailable) {
        if (soc == null) return unavailable;
        // V5.5.5 SI (Claude), as the owner asked: above 50 green, 50 to 30 orange, below 30 red (also below 0).
        if (soc > 50) return dark ? 0xff43e794 : 0xff008c48;
        // V5.9.8 (Claude): 50-30 orange, 30-20 dark orange, below 20 red.
        if (soc >= 30) return dark ? 0xffffa63d : 0xffe08a00;
        if (soc >= 20) return dark ? 0xffe8590c : 0xffc2410c;
        return dark ? 0xffff3b3b : 0xffd32335;
    }

    static int fill(Integer soc) {
        return soc == null ? 0 : Math.max(0, Math.min(100, soc));
    }
}
