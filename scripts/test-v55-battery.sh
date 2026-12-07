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
        assert NatRouteBattery.resolve(8,false,true,8,1000,85,false,false,true,95).stale;
        assert NatRouteBattery.canHold(nativeRead,8,12999,false);
        assert NatRouteBattery.canHold(nativeRead,8,13001,false);
        assert NatRouteBattery.canHold(nativeRead,8,181001,false);
        NatRouteBattery.Reading missing=NatRouteBattery.resolve(8,false,false,8,1500,null,false,false,false,null);
        NatRouteBattery.Hold memory=new NatRouteBattery.Hold();
        assert memory.update(nativeRead,8,21,1000,true,false)==nativeRead;
        for(long delay:new long[]{12_000,30_000,60_000,120_000,180_000,300_000,600_000}){
            NatRouteBattery.Reading held=memory.update(missing,8,21,1000+delay,true,false);
            assert held.stale&&held.percent==85&&held.freshPercent()==null;
            assert held.at==nativeRead.at&&held.source==nativeRead.source&&held.routeVersion==8;
        }
        assert memory.update(missing,8,21,125999,true,false).at==1000;
        assert memory.update(missing,8,21,181001,true,false).percent==85;
        NatRouteBattery.Reading uncertain=memory.update(missing,8,-1,182000,false,false);
        assert uncertain.percent==85&&uncertain.stale&&uncertain.freshPercent()==null;
        for(int invalidation=0;invalidation<3;invalidation++){
            assert memory.update(nativeRead,8,21,1000,true,false)==nativeRead;
            long version=invalidation==0?9:8, session=invalidation==1?22:21;
            assert memory.update(missing,version,session,2000,true,invalidation==2).percent==null;
            assert memory.update(missing,8,21,2001,true,false).percent==null;
        }
        assert !NatRouteBattery.canHold(nativeRead,9,1001,false);
        assert !NatRouteBattery.canHold(nativeRead,8,1001,true);
        assert NatNavigationSummary.routeFieldsWithoutSoc(java.util.List.of("12 นาที","6.1 กม.","14:23"));
        assert !NatNavigationSummary.routeFieldsWithoutSoc(java.util.List.of("6.1 กม.","14:23","70%"));
        assert !NatNavigationSummary.routeFieldsWithoutSoc(java.util.List.of("6.1 กม.","8 กม.","14:23"));
        NatRouteBattery.Reading recovered=NatRouteBattery.resolve(8,false,false,8,121100,77,true,false,false,null);
        assert memory.update(recovered,8,21,121100,true,false)==recovered;
        assert memory.update(nativeRead,8,21,121200,true,false).percent==77;
        System.out.println("PASS V5.5 battery formatting, explicit units, native/final/stop distinction, shared hold, same-route hold beyond three minutes and immediate invalidation");
    }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$out" "$p"/Nat{BatteryFormat,RouteBattery,SplitMath,NavigationSummary,SignedSoc}.java "$out/TestBattery55.java"
java -ea -cp "$out" app.morphe.extension.mapsautomotive.patches.TestBattery55
