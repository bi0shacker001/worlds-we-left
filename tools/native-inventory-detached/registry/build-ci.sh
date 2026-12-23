#!/usr/bin/env bash
# CI entrypoint; no local build/run. Runtime tree supplied by approved CI.
set -euo pipefail
test "${WWL_DESIGNATED_BUILD:-}" = 1 || { echo 'Designated build infrastructure required';exit 2; }
cd "$(dirname "$0")"
: "${PAPER_RUNTIME:?exact prepared Paper runtime required}"
PAPER="$PAPER_RUNTIME/versions/1.21.1/paper-1.21.1.jar"
echo "020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e  $PAPER" | sha256sum --check --status
CP="$PAPER:$(find "$PAPER_RUNTIME/libraries" -name '*.jar' -printf '%p:')"
mkdir -p build/classes build/tests
javac --release 21 -cp "$CP" -d build/classes $(find src/main/java -name '*.java')
javac --release 21 -cp build/classes -d build/tests tests/ObservedStagesTest.java
java -cp build/classes:build/tests ObservedStagesTest
printf "Manifest-Version: 1.0\\r\\npaperweight-mappings-namespace: mojang\\r\\n\\r\\n" > build/mojang.mf
jar --create --manifest build/mojang.mf --file build/WWLNativeRegistryInventory.jar -C build/classes . -C src/main/resources .
