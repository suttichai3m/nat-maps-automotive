#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
p=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$out/Test554.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
final class Test554 {
 public static void main(String[] args){
  int[] values={100,67,51,50,49,31,30,29,21,20,19,1,0,-1,-8};
  int[] bands={0,0,0,1,1,1,1,2,2,2,3,3,3,3,3};
  int[] day={0xff008c48,0xffc98300,0xffd45b08,0xffd32335};
  int[] night={0xff43e794,0xffffbd42,0xffff8c42,0xffff5c65};
  for(int i=0;i<values.length;i++){
   assert NatBatteryColor.resolve(values[i],false,0)==day[bands[i]];
   assert NatBatteryColor.resolve(values[i],true,0)==night[bands[i]];
   assert NatBatteryColor.fill(values[i])==Math.max(0,values[i]);
  }
  assert NatBatteryColor.resolve(null,false,123)==123;
  assert NatBatteryColor.fill(null)==0&&NatBatteryColor.fill(120)==100;
  assert NatBatteryFormat.text(-8).equals("−8%");
  NatRouteBattery.Reading live=NatRouteBattery.resolve(7,false,false,7,1000,29,true,false,false,null);
  NatRouteBattery.Reading absent=NatRouteBattery.resolve(7,true,false,7,2000,null,false,false,false,null);
  NatRouteBattery.Hold hold=new NatRouteBattery.Hold();
  hold.update(live,7,4,1000,true,false);
  NatRouteBattery.Reading stored=hold.update(absent,7,4,601000,true,false);
  assert stored.stale&&stored.freshPercent()==null;
  assert NatBatteryColor.resolve(stored.percent,true,0)==night[2];
  assert hold.update(absent,7,5,601100,true,false).percent==null;
  String a="https://www.google.com/maps/dir/?destination=A";
  String b="https://www.google.com/maps/dir/?destination=B";
  NatSentTripInbox queue=new NatSentTripInbox("");
  assert queue.offer(a)&&!queue.offer(a)&&queue.offer(b);
  NatSentTripInbox restored=new NatSentTripInbox(queue.encode());
  assert a.equals(restored.next())&&restored.remove(a)&&b.equals(restored.next());
  assert !restored.offer("invalid\nentry")&&!restored.remove(a);
  assert b.equals(new NatSentTripInbox(restored.encode()).next());
  System.out.println("PASS SI battery boundaries, stale hold, and destination inbox recovery, ordering and deduplication");
 }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$out" "$p"/Nat{BatteryColor,BatteryFormat,RouteBattery,SplitMath,SignedSoc,SentTripInbox}.java "$out/Test554.java"
java -ea -cp "$out" app.morphe.extension.mapsautomotive.patches.Test554
