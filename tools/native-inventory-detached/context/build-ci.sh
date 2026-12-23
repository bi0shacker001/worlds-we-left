#!/usr/bin/env bash
set -euo pipefail
test "${WWL_DESIGNATED_BUILD:-}" = 1 || { echo "Designated build infrastructure required";exit 2; }
cd "$(dirname "$0")"
: "${PAPER_RUNTIME:?exact prepared Paper133 runtime tree required}"
PAPER="$PAPER_RUNTIME/versions/1.21.1/paper-1.21.1.jar"
echo "020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e  $PAPER" | sha256sum --check --status
CP="$PAPER:$(find "$PAPER_RUNTIME/libraries" -name '*.jar' -printf '%p:')"
# Compile against the existing exact DetachedTerrain implementation and pure core.
CORE=../detached/core-snapshot
DETACHED=../detached/src/main/java/com/oniimediaworks/wwlboundary/detached
mkdir -p build/classes
javac --release 21 -cp "$CP" -d build/classes "$CORE"/{ExteriorAudit,BoundaryConditioner,VoxelBoundaryConditioner,AnalyticalTerrainSampler,RegionalFeaturePlanner,SeededVanillaFeatureCandidates}.java "$DETACHED"/{RegistryFingerprint,DetachedTerrain,VirtualTerrainSource,VirtualConfiguredFeature,VirtualSpruceTransaction,FeatureEffectCertificate}.java src/com/oniimediaworks/wwlboundary/context/*.java
printf "Manifest-Version: 1.0\\r\\npaperweight-mappings-namespace: mojang\\r\\n\\r\\n" > build/mojang.mf
jar --create --manifest build/mojang.mf --file build/WWLContextVirtualProof.jar -C build/classes . plugin.yml
