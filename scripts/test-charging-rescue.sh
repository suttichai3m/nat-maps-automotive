#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
src=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$classes/TestRescue.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
import static app.morphe.extension.mapsautomotive.patches.NatChargingRescueRules.Mode.*;
final class TestRescue {
 public static void main(String[] args) {
  for (int reserve : new int[]{0,10,15,20}) {
   for (Integer soc : new Integer[]{50,15,14,5,0,-22,null}) {
    var expected = soc == null ? INSUFFICIENT_DATA :
      soc <= 0 || soc < reserve ? CHARGING_RECOMMENDATION_MODE : NORMAL_EV_DASHBOARD;
    assert NatChargingRescueRules.mode(soc,reserve,true,false,true,false,NORMAL_EV_DASHBOARD) == expected;
    assert NatChargingRescueRules.batteryFill(soc) == (soc == null ? 0 : Math.max(0,soc));
   }
  }
  assert NatChargingRescueRules.batteryFill(100) == 100;
  assert NatChargingRescueRules.batteryFill(-61) == 0;
  assert NatChargingRescueRules.canTryStationFallback(401);
  assert NatChargingRescueRules.canTryStationFallback(503);
  assert !NatChargingRescueRules.canTryStationFallback(429);
  assert NatChargingRescueRules.measuredCapacity(44.8,56)==80;
  assert Double.isNaN(NatChargingRescueRules.measuredCapacity(1,5));
  assert NatChargingRescueRules.mode(-22,15,true,true,true,true,CHARGING_RECOMMENDATION_MODE) == RECALCULATING_ROUTE;
  assert NatChargingRescueRules.mode(null,15,true,false,true,true,CHARGING_RECOMMENDATION_MODE) == INSUFFICIENT_DATA;
  assert NatChargingRescueRules.mode(15,15,true,false,true,true,CHARGING_RECOMMENDATION_MODE) == CHARGING_RECOMMENDATION_MODE;
  assert NatChargingRescueRules.mode(15,15,true,false,true,false,CHARGING_RECOMMENDATION_MODE) == NORMAL_EV_DASHBOARD;
  assert NatChargingRescueRules.mode(17,15,true,false,true,true,CHARGING_RECOMMENDATION_MODE) == NORMAL_EV_DASHBOARD;
  assert NatChargingRescueRules.mode(5,15,false,false,true,true,CHARGING_RECOMMENDATION_MODE) == NORMAL_EV_DASHBOARD;
  assert NatChargingRescueRules.mode(0,0,false,false,true,false,NORMAL_EV_DASHBOARD) == CHARGING_RECOMMENDATION_MODE;
  assert Double.isNaN(NatChargingRescueRules.stationSoc(null,5,.2,60));
  assert Double.isNaN(NatChargingRescueRules.stationSoc(20,5,.2,Double.NaN));
  assert NatChargingRescueRules.stationSoc(5,35,.2,60) < 0;
  assert NatChargingRescueRules.stationSoc(9,3,.2,60) < 15;
  System.out.println("PASS: charging state, reserve settings, hysteresis, reroute, missing feed, battery fill and station screening");
 }
}
JAVA
javac -encoding UTF-8 -d "$classes" "$src/NatChargingRescueRules.java" "$classes/TestRescue.java"
java -ea -cp "$classes" app.morphe.extension.mapsautomotive.patches.TestRescue
