#!/usr/bin/env bash
# Source-only CI helper. JDK21, ASM 9.7.1 core/tree, exact Paper133 server jar.
set -euo pipefail
test "${WWL_DESIGNATED_BUILD:-}" = 1 || { echo "Designated build infrastructure required"; exit 2; }
cd "$(dirname "$0")"
: "${PAPER133_JAR:?must supply exact remapped server jar}"
: "${ASM_JAR:?must supply pinned ASM 9.7.1 core jar}"
: "${ASM_TREE_JAR:?must supply pinned ASM 9.7.1 tree jar}"
mkdir -p build/classes
javac --release 21 -cp "$ASM_JAR:$ASM_TREE_JAR" -d build/classes src/wwl/admission/*.java tests/wwl/admission/*.java
java -cp "build/classes:$ASM_JAR:$ASM_TREE_JAR" wwl.admission.GuardTest
java -cp "build/classes:$ASM_JAR:$ASM_TREE_JAR" wwl.admission.TransformTest "$PAPER133_JAR"
python3 - "$ASM_JAR" "$ASM_TREE_JAR" <<'PY'
import zipfile,pathlib,sys
def write(z,n,b):
 i=zipfile.ZipInfo(n,(1980,1,1,0,0,0));i.compress_type=zipfile.ZIP_DEFLATED;z.writestr(i,b)
with zipfile.ZipFile('build/admission-agent.jar','w') as agent,zipfile.ZipFile('build/admission-bridge.jar','w') as bridge:
 write(agent,'META-INF/MANIFEST.MF',b'Manifest-Version: 1.0\r\nPremain-Class: wwl.admission.Agent\r\nBoot-Class-Path: admission-bridge.jar\r\n\r\n')
 for p in sorted(pathlib.Path('build/classes/wwl/admission').glob('*.class')):
  n=p.name
  if n.startswith('GuardTest') or n.startswith('TransformTest'):continue
  write(bridge if n.startswith('Guard') else agent,'wwl/admission/'+n,p.read_bytes())
 for source in sys.argv[1:]:
  with zipfile.ZipFile(source) as z:
   for n in sorted(z.namelist()):
    if n.startswith('org/objectweb/asm/') and n.endswith('.class'):write(agent,n,z.read(n))
PY
sha256sum build/{admission-agent,admission-bridge}.jar
