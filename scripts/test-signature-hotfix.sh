#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D="$(mktemp -d)"
trap 'rm -rf "$D"' EXIT
P=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$D/TestSignatureHotfix.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;

final class TestSignatureHotfix {
    public static void main(String[] args) {
        NatSocHold hold=new NatSocHold();
        assert hold.read(100,false)==null;
        hold.observe(81.4,100,1_700_000_000L,"BYD",NatSocHold.SDK_SOC_FRESH_MS);
        assert hold.read(101,false).live && hold.read(101,false).percent==81;
        hold.observe(Double.NaN,200,1_700_000_100L,"BYD",NatSocHold.FAST_SOC_FRESH_MS);
        for(int minutes:new int[]{2,5,10,15,30,60,120}){
            NatSocHold.Value value=hold.read(100+minutes*60_000L,false);
            assert !value.live && value.percent==81 && value.sampleWall==1_700_000_000L;
        }
        hold.observe(79,1000,1_700_001_000L,"BYD",NatSocHold.FAST_SOC_FRESH_MS);
        hold.observe(1,900,1_700_000_900L,"out of order",NatSocHold.FAST_SOC_FRESH_MS);
        assert hold.read(1001,false).live && hold.read(1001,false).percent==79;
        assert !hold.read(1001,true).live;
        assert !hold.read(3000,false).live;
        assert NatRouteBattery.finalSoc(7,7,8,8,8,false,-12)==-12;
        assert NatRouteBattery.finalSoc(7,7,8,8,8,true,-12)==null;
        assert NatRouteBattery.finalSoc(7,7,8,8,9,false,-12)==null;
        assert NatRouteBattery.finalSoc(7,8,8,8,8,false,-12)==null;
        assert NatRouteBattery.finalSoc(-1,-1,8,8,8,false,18)==null;
        assert NatRouteBattery.finalSoc(7,7,8,8,8,false,Integer.MIN_VALUE)==null;
        String energy=NatChargingAmount.normalize("46.5",3),paid=NatChargingAmount.normalize("350.75",2);
        assert NatChargingPrice.cents("paid",energy,"","","",paid)==35075;
        assert NatChargingAmount.rate(35075,energy).equals("7.54");
        assert NatDailyMath.tariffInput("7.49")==7.49;
        assert NatTripMath.charge(80,25,80)==44;
        System.out.println("PASS: SOC live/stale/recovered, simulated 2–120 minutes, route validity, receipt and tariff arithmetic");
    }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$D" "$D/TestSignatureHotfix.java" \
  "$P"/Nat{SocHold,RouteBattery,SplitMath,ChargingAmount,ChargingPrice,DailyMath,TripMath}.java
java -ea -cp "$D" app.morphe.extension.mapsautomotive.patches.TestSignatureHotfix
