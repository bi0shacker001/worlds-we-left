#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]]
cd "$(dirname "$0")"
out="$(mktemp -d "${RUNNER_TEMP:?}/wwl-youer-primary.XXXXXXXX")"
mkdir -p "$out/runtime/mods" "$out/classes"
export WWL_YOUER_PRIMARY_RUNTIME="$out/runtime"
echo "WWL_YOUER_PRIMARY_RUNTIME=$out/runtime" >> "$GITHUB_ENV"
echo "WWL_YOUER_VERIFIED=$out/city-verified" >> "$GITHUB_ENV"
echo "WWL_YOUER_EVIDENCE=$out/evidence" >> "$GITHUB_ENV"
curl --fail --location --silent --show-error --retry 2 --proto '=https' 'https://mohistmc.com/builds-raw/builds/youer/1.21.1/1055/youer-1.21.1-3b807bbe-server.jar' -o "$out/runtime/youer.jar"
printf '%s  %s\n' 8ea31bf84f13cb9ecec2d79f9bc6f2296dc886d71f264647b7144e7c4744b1c0 "$out/runtime/youer.jar" | sha256sum --check --strict
python3 - "$out/runtime/youer.jar" <<'PY'
import zipfile,sys
with zipfile.ZipFile(sys.argv[1]) as z:
 m=z.read('META-INF/MANIFEST.MF').decode();assert '1.21.1-3b807bbe' in m and 'Youer' in m
print('Pinned stable release Youer 1055 checksum and manifest verified')
PY
python3 boot.py prepare
# Build only after hydrating exact server on designated hosted runner.
# Locate actual patched native class provider before compiling.
cp="$(python3 - "$out/runtime" <<'PY'
import pathlib,zipfile,sys
r=pathlib.Path(sys.argv[1]);jars=sorted(r.rglob('*.jar'));native=[]
for p in jars:
 try:
  with zipfile.ZipFile(p) as z:
   if 'net/minecraft/world/level/chunk/status/ChunkStatusTasks.class' in z.namelist():native.append(p)
 except zipfile.BadZipFile:pass
assert native,'No exact native server classpath provider found'
native.sort(key=lambda p:(0 if 'neoforge-21.1.268-server.jar' in p.name else 1 if '-srg.jar' in p.name else 2,str(p)))
print('Native providers: '+str(native),file=sys.stderr)
print(':'.join(str(p) for p in native+[p for p in jars if p not in native]))
PY
)"
javap -classpath "$cp" -p net.minecraft.world.level.chunk.status.ChunkStatusTasks | grep 'generateFeatures'
javap -classpath "$cp" -p net.minecraft.world.level.GameRules | grep "SPAWN" ; javap -classpath "$cp" -p "net.neoforged.neoforge.event.level.LevelEvent\$CreateSpawnPosition" || true
mapfile -t src < <(find src/main/java -name '*.java' ! -name 'NativeRefinementTest.java' | sort)
edge="../../core/src/main/java/com/oniimediaworks/wwlboundary/NativeEdgeAdmission.java"
fence="../../core/src/main/java/com/oniimediaworks/wwlboundary/NativeFenceAdmission.java"
javac --release 21 -proc:none -cp "$cp" -d "$out/classes" "${src[@]}" "$edge" "$fence"
mkdir -p "$out/edge-tests"
javac --release 21 -proc:none -cp "$out/classes" -d "$out/edge-tests" ../../core/tests/NativeEdgeAdmissionTest.java ../../core/tests/NativeFenceAdmissionTest.java
java -cp "$out/classes:$out/edge-tests" com.oniimediaworks.wwlboundary.NativeEdgeAdmissionTest
java -cp "$out/classes:$out/edge-tests" com.oniimediaworks.wwlboundary.NativeFenceAdmissionTest
javac --release 21 -proc:none -cp "$out/classes:$cp" -d "$out/edge-tests" src/main/java/com/oniimediaworks/wwl/youerprobe/NativeRefinementTest.java
java -cp "$out/edge-tests:$out/classes:$cp" com.oniimediaworks.wwl.youerprobe.NativeRefinementTest
cp -r src/main/resources/. "$out/classes/"
jar --create --file "$out/runtime/mods/WWLYouerNativeCity.jar" -C "$out/classes" .
