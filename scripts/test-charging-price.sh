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
  try { NatChargingPrice.cents("per_kwh","","7","","",""); throw new AssertionError(); }
  catch (IllegalArgumentException expected) {}
  System.out.println("PASS: actual payment, receipt pricing and free charging");
 }
}
JAVA
javac -encoding UTF-8 -d "$classes" "$src/NatChargingPrice.java" "$classes/TestPrice.java"
java -ea -cp "$classes" app.morphe.extension.mapsautomotive.patches.TestPrice
