package app.morphe.extension.mapsautomotive.patches;

public class NatBatteryRulesTest {
    public static void main(String[] args) {
        check(NatBatteryRules.decide(true,false,false) == NatBatteryRules.Mode.ACTIVE);
        check(NatBatteryRules.decide(true,true,false) == NatBatteryRules.Mode.SLEEP);
        check(NatBatteryRules.decide(false,false,false) == NatBatteryRules.Mode.SLEEP);
        check(NatBatteryRules.decide(true,false,true) == NatBatteryRules.Mode.OPTIONAL_PAUSED);
        check(NatBatteryRules.decide(false,false,true) == NatBatteryRules.Mode.SLEEP);
        check("OFF".equals(NatBatteryRules.powerMode(0)));
        check("ACC".equals(NatBatteryRules.powerMode(1)));
        check("ON".equals(NatBatteryRules.powerMode(2)));
        check("READY".equals(NatBatteryRules.powerMode(3)));
        check(NatBatteryRules.powerMode(-2147483648) == null);
        check(NatBatteryRules.powerMode(0.0) == null);
        check(NatBatteryRules.powerMode(null) == null);
        check(NatBatteryRules.fresh(1200,1000,200));
        check(!NatBatteryRules.fresh(1201,1000,200));
        check(!NatBatteryRules.fresh(999,1000,200));
        System.out.println("PASS: 15 power-state, missing-signal and sample-age cases");
    }
    private static void check(boolean state) { if (!state) throw new AssertionError(); }
}
