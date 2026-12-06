#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
p=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$out/TestBattery55.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;

final class TestBattery55 {
    public static void main(String[] args){
        for(int value:new int[]{0,1,9,10,50,85,89,94,99,100}) {
            assert (value+"%").equals(NatBatteryFormat.text(value));
            assert NatBatteryFormat.physical(value,NatBatteryFormat.Unit.PERCENT)==value;
        }
        assert NatBatteryFormat.physical(.94d,NatBatteryFormat.Unit.RATIO)==94;
        assert NatBatteryFormat.physical(1d,NatBatteryFormat.Unit.RATIO)==100;
        assert NatBatteryFormat.physical(null,NatBatteryFormat.Unit.PERCENT)==null;
        assert NatBatteryFormat.physical(Double.NaN,NatBatteryFormat.Unit.PERCENT)==null;
        assert NatBatteryFormat.physical(Double.POSITIVE_INFINITY,NatBatteryFormat.Unit.PERCENT)==null;
        assert NatBatteryFormat.physical(-4,NatBatteryFormat.Unit.PERCENT)==null;
        assert NatBatteryFormat.physical(1.01,NatBatteryFormat.Unit.RATIO)==null;
        assert "—".equals(NatBatteryFormat.text(null));
        assert "−12%".equals(NatBatteryFormat.text(-12));
        assert NatNavigationSummary.explicitFinal("แบตเตอรี่เมื่อถึงปลายทาง 85%");
        assert !NatNavigationSummary.explicitFinal("85%");
        assert !NatNavigationSummary.explicitFinal("Battery at charging stop 85%");
        NatRouteBattery.Reading nativeRead=NatRouteBattery.resolve(8,false,false,8,1000,85,true,false,false,null);
        assert nativeRead.percent==85&&nativeRead.source==NatRouteBattery.Source.NATIVE_MAPS;
        assert NatRouteBattery.resolve(8,false,false,8,1000,85,false,false,false,null).percent==null;
        assert NatRouteBattery.resolve(8,false,false,8,1000,85,true,true,true,-12).percent==-12;
        assert NatRouteBattery.resolve(8,false,false,7,1000,85,true,false,false,null).percent==null;
        assert NatRouteBattery.resolve(8,true,false,8,1000,85,true,false,false,null).percent==null;
        assert NatRouteBattery.resolve(8,false,true,8,1000,85,false,false,true,95).source==NatRouteBattery.Source.STALE;
        assert NatRouteBattery.canHold(nativeRead,8,12999,false);
        assert !NatRouteBattery.canHold(nativeRead,8,13001,false);
        assert !NatRouteBattery.canHold(nativeRead,9,1001,false);
        assert !NatRouteBattery.canHold(nativeRead,8,1001,true);
        System.out.println("PASS V5.5 battery formatting, explicit units, native/final/stop distinction, stale expiry and route rollover");
    }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$out" "$p"/Nat{BatteryFormat,RouteBattery,SplitMath,NavigationSummary,SignedSoc}.java "$out/TestBattery55.java"
java -ea -cp "$out" app.morphe.extension.mapsautomotive.patches.TestBattery55
