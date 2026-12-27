#!/usr/bin/env bash
set -euo pipefail
[[ "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || { echo "Owner designated CI only" >&2; exit 2; }
cd "$(dirname "$0")"
: "${PAPER_RUNTIME:?Set extracted exact Paper 1.21.1 build133 runtime directory}"
CP="$(find "$PAPER_RUNTIME/libraries" "$PAPER_RUNTIME/versions" -name '*.jar' -printf '%p:')"
if [[ -n "${WWL_NATIVE_BRIDGE_CP:-}" ]];then CP="$WWL_NATIVE_BRIDGE_CP:$CP";fi
mkdir -p build/classes
sha256sum src/main/java/com/oniimediaworks/wwlboundary/detached/VirtualTerrainSource.java
grep -n 'Identity' src/main/java/com/oniimediaworks/wwlboundary/detached/VirtualTerrainSource.java
edge="../../../core/src/main/java/com/oniimediaworks/wwlboundary/NativeEdgeAdmission.java"
fence="../../../core/src/main/java/com/oniimediaworks/wwlboundary/NativeFenceAdmission.java"
javac --release 21 -proc:none -cp "$CP" -d build/classes $(find src/main/java core-snapshot -name '*.java') "$edge" "$fence"
mkdir -p build/edge-tests
javac --release 21 -proc:none -cp build/classes -d build/edge-tests ../../../core/tests/NativeEdgeAdmissionTest.java ../../../core/tests/NativeFenceAdmissionTest.java
java -cp build/classes:build/edge-tests com.oniimediaworks.wwlboundary.NativeEdgeAdmissionTest
java -cp build/classes:build/edge-tests com.oniimediaworks.wwlboundary.NativeFenceAdmissionTest
python3 - <<'PY'
import pathlib,zipfile,hashlib
p=pathlib.Path('build/WWLDetachedTerrainProbe.jar')
with zipfile.ZipFile(p,'w',zipfile.ZIP_DEFLATED) as z:
 for base in map(pathlib.Path,['build/classes','src/main/resources']):
  for f in sorted(base.rglob('*')):
   if f.is_file():
    i=zipfile.ZipInfo(f.relative_to(base).as_posix(),(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,f.read_bytes())
 planner=pathlib.Path('../city-source')
 files=sorted(p for p in planner.glob('*.py') if p.is_file())
 z.writestr('seed-planner/files.txt','\n'.join(p.name for p in files)+'\n')
 for f in files:z.write(f,'seed-planner/'+f.name)
 z.writestr('META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\npaperweight-mappings-namespace: mojang\r\n\r\n')
print(p,hashlib.sha256(p.read_bytes()).hexdigest())
PY
