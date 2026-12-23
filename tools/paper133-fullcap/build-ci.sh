#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true ]] || exit 2
test "${WWL_DESIGNATED_BUILD:-}" = 1 || { echo 'Designated build infrastructure required';exit 2; }
cd "$(dirname "$0")"
: "${PAPER_RUNTIME:?exact prepared Paper runtime required}"
echo "020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e  $PAPER_RUNTIME/versions/1.21.1/paper-1.21.1.jar" | sha256sum --check --status
ASM="$PAPER_RUNTIME/libraries/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"
mkdir -p build/classes build/tests build/agent
javac --release 21 -cp "$ASM" -d build/classes src/wwl/fullcap/*.java
javac --release 21 -cp build/classes -d build/tests tests/FullCapTest.java
java -cp build/classes:build/tests FullCapTest
python3 - "$ASM" <<'PY'
import sys,zipfile,pathlib
def put(z,n,b):
 i=zipfile.ZipInfo(n,(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
with zipfile.ZipFile('build/fullcap-agent.jar','w') as agent,zipfile.ZipFile('build/fullcap-bridge.jar','w') as bridge:
 put(agent,'META-INF/MANIFEST.MF',b'Manifest-Version: 1.0\r\nPremain-Class: wwl.fullcap.Agent\r\nBoot-Class-Path: fullcap-bridge.jar\r\n\r\n')
 for p in sorted(pathlib.Path('build/classes').rglob('*.class')):
  n=p.relative_to('build/classes').as_posix();put(bridge if n.startswith('wwl/fullcap/FullCapBridge') else agent,n,p.read_bytes())
 with zipfile.ZipFile(sys.argv[1]) as a:
  for n in sorted(a.namelist()):
   if n.startswith('org/objectweb/asm/') and n.endswith('.class'):put(agent,n,a.read(n))
PY
PAPER="$PAPER_RUNTIME/versions/1.21.1/paper-1.21.1.jar"
CP="$PAPER:$(find "$PAPER_RUNTIME/libraries" -name '*.jar' -printf '%p:'):build/fullcap-bridge.jar"
mkdir -p build/smoke
javac --release 21 -cp "$CP" -d build/smoke smoke/src/wwl/fullcap/smoke/*.java
printf "Manifest-Version: 1.0\\r\\npaperweight-mappings-namespace: mojang\\r\\n\\r\\n" > build/mojang.mf
jar --create --manifest build/mojang.mf --file build/WWLFullCapSmoke.jar -C build/smoke . -C smoke/resources .
