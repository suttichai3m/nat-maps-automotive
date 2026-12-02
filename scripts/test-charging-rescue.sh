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
  int[] values={-61,-21,0,5,15,54,100};
  String[] colors={"RED","RED","RED","ORANGE","YELLOW","GREEN","GREEN"};
  for(int i=0;i<values.length;i++){
   assert NatChargingRescueRules.batteryBand(values[i]).name().equals(colors[i]);
   assert NatChargingRescueRules.batteryFill(values[i])==Math.max(0,values[i]);
  }
  assert NatChargingRescueRules.batteryBand(null).name().equals("GREY");
  assert NatDailyMath.tariffInput("0.00")==0;
  assert NatDailyMath.tariffInput("7.50")==7.5;
  assert NatDailyMath.tariffInput("100.00")==100;
  for(String invalid:new String[]{"","-1","7.500","100.01","NaN"})assert Double.isNaN(NatDailyMath.tariffInput(invalid));
  assert NatVehicleSignalRules.battery12v(7,7,8).equals("Normal");
  assert NatVehicleSignalRules.battery12v(8L,7,8).equals("Low");
  assert NatVehicleSignalRules.battery12v(7.0,7,8).equals("—");
  assert NatVehicleSignalRules.battery12v(7,7,7).equals("—");
  assert NatVehicleSignalRules.battery12v(7,Integer.MIN_VALUE,Integer.MIN_VALUE).equals("—");
  // Wire tags from the existing Maps forecast parser. Include a non-charging intermediate stop.
  byte[] bytes={42,6,10,4,8,20,32,40,42,12,10,6,8,30,16,24,32,15,18,2,8,76,
                42,8,10,4,8,50,32,60,18,0};
  var plan=BydForecast.plannedCharges(BydForecast.parse(bytes));
  assert plan.size()==2;
  assert plan.get(0).number==1&&plan.get(0).distanceM==50&&plan.get(0).driveSeconds==55;
  assert plan.get(0).arrivalWh==24&&plan.get(0).targetWh==76;
  assert plan.get(1).number==2&&plan.get(1).distanceM==100;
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
  System.out.println("PASS: charging state, battery colors and fill, verified 12V mappings, tariff parsing and ordered Maps charging stops");
 }
}
JAVA
javac -encoding UTF-8 -d "$classes" "$src/NatChargingRescueRules.java" "$src/NatDailyMath.java" "$src/NatVehicleSignalRules.java" "$src/BydForecast.java" "$classes/TestRescue.java"
java -ea -cp "$classes" app.morphe.extension.mapsautomotive.patches.TestRescue
