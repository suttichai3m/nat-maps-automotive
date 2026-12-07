#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
src=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$tmp/TestUnified.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
final class TestUnified {
 public static void main(String[] args){
  assert NatCockpitLayout.parse(null).order.equals("MD");
  assert NatCockpitLayout.legacy(3).order.equals("MND");
  assert NatCockpitLayout.DEFAULT_ORDER.equals("MND");
  assert NatCockpitLayout.legacy(2).order.equals("MD");
  for(String order:new String[]{"M","MN","MD","NM","DM","MND","CM","MNC","NMC","DCM","CMD"}){
   NatCockpitLayout layout=NatCockpitLayout.parse(order);
   int sum=0,size=1409;
   for(char panel:order.toCharArray()){
    assert layout.left(size,panel)==sum;
    sum+=layout.width(size,panel);
    assert panel=='M'||layout.width(size,panel)==size/5;
   }
   assert sum==size&&layout.fits(size,792,260,150);
   assert layout.width(1400,'M')==1400-280*(order.length()-1);
  }
  assert NatCockpitLayout.parse("NMC").replace('N','C').order.equals("CMN");
  assert NatCockpitLayout.parse("MNC").replace('N','D').order.equals("MDC");
  assert NatCockpitLayout.parse("MD").toggleNavigation().order.equals("MDN");
  assert NatCockpitLayout.parse("DMD").order.equals("MD");
  assert !NatCockpitLayout.parse("NMC").fits(410,310,260,150);
  for(String zero:new String[]{"0","0 kW","0.0 km/h","0 kWh"})assert NatCockpitVisibility.visible("power",zero);
  for(String absent:new String[]{"N/A","—","DISCONNECTED","STALE","Unsupported","NaN"})assert !NatCockpitVisibility.visible("power",absent);
  assert NatCockpitVisibility.visible("byd","DISCONNECTED");
  assert NatCockpitVisibility.visible("soc","STALE");
  NatDashboardModel model=new NatDashboardModel();
  assert model.visible().equals(java.util.List.of("arrival","range","todayRate","tariff","tripCost"));
  assert model.large&&model.header;
  model.restore("tariff,speed,arrival,soc,power","speed,power,chargingPaid");
  model.migratePinnedBatteries();
  assert model.visible().contains("arrival")&&model.visible().contains("soc");
  assert model.visible().contains("chargingPaid");
  model.visible("soc",false);assert !model.visible().contains("soc");
  model.move("power","speed");assert model.order.indexOf("power")<model.order.indexOf("speed");
  model.visible("power",false);assert !model.visible().contains("power");
  NatDashboardModel copy=new NatDashboardModel();copy.restore(model.packedOrder(),model.packedEnabled());
  assert copy.visible().equals(model.visible());
  System.out.println("PASS cockpit layout geometry, reorder, replacement, legacy migration, zero visibility and critical status");
 }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$tmp" "$src/NatDashboardModel.java" "$src/NatCockpitLayout.java" "$src/NatCockpitVisibility.java" "$tmp/TestUnified.java"
java -ea -cp "$tmp" app.morphe.extension.mapsautomotive.patches.TestUnified
