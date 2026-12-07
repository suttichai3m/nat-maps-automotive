#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
p=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$out/TestAli.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
final class TestAli {
 public static void main(String[] args){
  assert NatAliCommand.normalize("อาลี ตอนนี้แบตเหลือเท่าไหร่?").equals("ตอนนี้แบตเหลือเท่าไหร่");
  assert NatAliCommand.normalize("Hey ALI, Add Stop!").equals("add stop");
  assert NatAliCommand.has("what is the eta?","eta");
  assert !NatAliCommand.has("details","eta");
  assert NatAliCommand.tariff("ตั้งค่าไฟเป็น 6.5 บาทต่อหน่วย")==6.5;
  assert NatAliCommand.tariff("set tariff to 7,25 baht per kwh")==7.25;
  assert Double.isNaN(NatAliCommand.tariff("ตั้งค่าไฟเป็น -1 บาทต่อหน่วย"));
  assert Double.isNaN(NatAliCommand.tariff("ตั้งค่าไฟเป็น 101 บาทต่อหน่วย"));
  assert Double.isNaN(NatAliCommand.tariff("set tariff to 5"));
  assert NatAliCommand.destination("อาลี พาฉันไปสนามบินสุวรรณภูมิ").equals("สนามบินสุวรรณภูมิ");
  assert NatAliCommand.destination("Hey ALI, take me to Bangkok").equals("Bangkok");
  assert NatAliCommand.destination("cancel")==null;
  System.out.println("PASS ALI Thai/English parsing, exact confirmations, tariff limits, and destination extraction");
 }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$out" "$p/NatDailyMath.java" "extensions/automotive/src/disabledAli/${p#extensions/automotive/src/main/}/NatAliCommand.java" "$out/TestAli.java"
java -ea -cp "$out" app.morphe.extension.mapsautomotive.patches.TestAli
