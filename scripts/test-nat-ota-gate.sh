#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
p=extensions/automotive/src/main/java/app/morphe/extension/mapsautomotive/patches
javac --release 17 -d "$d" "$p/NatOtaGate.java" scripts/NatOtaGateTest.java
java -cp "$d" app.morphe.extension.mapsautomotive.patches.NatOtaGateTest
