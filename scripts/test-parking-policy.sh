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
  assert NatEditAccessRules.decide(PENDING,true,true,true,"P",false)==WAIT;
  assert NatEditAccessRules.decide(UNAVAILABLE,true,true,true,"P",false)==OEM_UNAVAILABLE;
  assert NatEditAccessRules.decide(UNAVAILABLE,false,true,true,"P",false)==OEM_UNAVAILABLE;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,true,true,true,"P",false)==OEM_UNAVAILABLE;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"P",false)==ALLOW;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"P",true)==LEGACY_PARK_REQUIRED;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"D",false)==LEGACY_PARK_REQUIRED;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,true,true,"—",false)==LEGACY_PARK_REQUIRED;
  assert NatEditAccessRules.decide(NO_FRAMEWORK,false,false,true,"",false)==OEM_UNAVAILABLE;
  System.out.println("PASS edit access OEM priority, unavailable restriction handling, legacy confirmed Park and conflicting motion");
 }
}
JAVA
javac --release 17 -encoding UTF-8 -d "$out" "$p/NatEditAccessRules.java" "$out/TestParkingPolicy.java"
java -ea -cp "$out" app.morphe.extension.mapsautomotive.patches.TestParkingPolicy
if rg -n 'NatHistoryScreen\.moving\(|parkedForZoom|tariffCell\.setOnClickListener|NatCockpitUi\.allowed' "$p/NatSplitScreen.java"; then
  echo "Unexpected parking check or overridden tap on passive cockpit actions" >&2
  exit 1
fi
