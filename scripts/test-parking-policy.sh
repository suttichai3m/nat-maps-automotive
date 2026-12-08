#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
p=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
cat > "$out/TestParkingPolicy.java" <<'JAVA'
package app.morphe.extension.mapsautomotive.patches;
import static app.morphe.extension.mapsautomotive.patches.NatEditAccessRules.Oem.*;
import static app.morphe.extension.mapsautomotive.patches.NatEditAccessRules.Decision.*;
final class TestParkingPolicy {
 public static void main(String[] args){
  assert NatEditAccessRules.decide(ALLOWED,true,true,true,"",false)==ALLOW;
  assert NatEditAccessRules.decide(RESTRICTED,true,true,true,"P",false)==OEM_RESTRICTED;
  assert NatEditAccessRules.decide(RESTRICTED,false,true,true,"P",false)==OEM_RESTRICTED;
  assert NatEditAccessRules.decide(PENDING,true,false,true,"P",false)==WAIT;
  assert NatEditAccessRules.decide(PENDING,true,true,true,"P",false)==ALLOW;
  assert NatEditAccessRules.decide(UNAVAILABLE,true,false,true,"P",false)==OEM_UNAVAILABLE;
  assert NatEditAccessRules.decide(UNAVAILABLE,true,true,true,"P",false)==ALLOW;
  assert NatEditAccessRules.decide(RESTRICTED,true,true,true,"P",false)==OEM_RESTRICTED;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,true,true,true,"P",false)==OEM_UNAVAILABLE;
  // V5.5.5 SI (Claude): DiLink without a working OEM UX service may edit, parked or driving.
  assert NatEditAccessRules.decide(UNAVAILABLE,false,true,true,"—",true)==ALLOW;
  assert NatEditAccessRules.decide(PENDING,false,true,true,"—",false)==ALLOW;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"P",false)==ALLOW;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"D",true)==ALLOW;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"—",false)==ALLOW;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,false,true,"",false)==ALLOW;
  System.out.println("PASS edit access: OEM restriction wins, AAOS must answer, DiLink edits while parked or driving");
 }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$out" "$p/NatEditAccessRules.java" "$out/TestParkingPolicy.java"
java -ea -cp "$out" app.morphe.extension.mapsautomotive.patches.TestParkingPolicy
if rg -n 'NatHistoryScreen\.moving\(|parkedForZoom|tariffCell\.setOnClickListener|NatCockpitUi\.allowed' "$p/NatSplitScreen.java"; then
  echo "Unexpected parking check or overridden tap on passive cockpit actions" >&2
  exit 1
fi
