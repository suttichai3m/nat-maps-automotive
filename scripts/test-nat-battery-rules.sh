#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes="$(mktemp -d)"
trap 'rm -rf -- "$classes"' EXIT
source="extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches"
javac -d "$classes" "$source/NatBatteryRules.java" scripts/NatBatteryRulesTest.java
java -cp "$classes" app.morphe.extension.mapsautomotive.patches.NatBatteryRulesTest
