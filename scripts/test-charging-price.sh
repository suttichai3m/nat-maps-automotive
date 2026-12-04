#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
src=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$classes/TestPrice.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
final class TestPrice {
 public static void main(String[] args) {
  assert NatChargingPrice.cents("per_kwh","35.5","7.50","","","")==26625;
  assert NatChargingPrice.cents("per_kwh","35.5","7.50","5","2.15","")==26910;
  assert NatChargingPrice.cents("paid","","","","","266.25")==26625;
  assert NatChargingPrice.cents("free","","","","","")==0;
  for (String sample : new String[]{"100","250.50","1,250.75","1.250,75","250,50"}) {
   String normalized=NatChargingAmount.normalize(sample,2);
   long paid=NatChargingPrice.cents("paid","","","","",normalized);
   assert paid==10000 || paid==25050 || paid==125075 : sample;
  }
  assert NatChargingAmount.normalize("1,250.75",2).equals("1250.75");
  assert NatChargingAmount.normalize("1,250",2).equals("1250");
  assert NatChargingAmount.rate(25050,"25").equals("10.02");
  assert NatChargingAmount.rate(100,"0")==null;
  assert NatChargingAmount.rate(100,"")==null;
  assert NatChargingAmount.rate(-1,"50")==null;
  for (String invalid : new String[]{"-1","NaN","12,50.75","250.505","1e3"}) {
   try { NatChargingAmount.normalize(invalid,2); throw new AssertionError(invalid); }
   catch (IllegalArgumentException expected) {}
  }
  try { NatChargingPrice.cents("per_kwh","","7","","",""); throw new AssertionError(); }
  catch (IllegalArgumentException expected) {}
  System.out.println("PASS: actual payment, receipt pricing and free charging");
 }
}
JAVA
javac -encoding UTF-8 -d "$classes" "$src/NatChargingPrice.java" "$src/NatChargingAmount.java" "$classes/TestPrice.java"
java -ea -cp "$classes" app.morphe.extension.mapsautomotive.patches.TestPrice
