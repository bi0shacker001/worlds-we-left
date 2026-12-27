#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
JAVA_BIN="${JAVA_BIN:-${JAVA_HOME:+$JAVA_HOME/bin/}java}"
JAVAC_BIN="${JAVAC_BIN:-${JAVA_HOME:+$JAVA_HOME/bin/}javac}"
PYTHON="${PYTHON:-python3}"
MODE="${1:-core}"
require_file(){ test -f "$1" || { echo "Missing dependency: $2" >&2;exit 2; }; }
compile(){
 local cp="$1" out="$2";shift 2
 mkdir -p "$out"
 if [[ -n "${ECJ_JAR:-}" ]];then
   require_file "$ECJ_JAR" ECJ_JAR
   "$JAVA_BIN" -jar "$ECJ_JAR" -21 -encoding UTF-8 -proc:none -cp "$cp" -d "$out" "$@"
 else
   "$JAVAC_BIN" --release 21 -encoding UTF-8 -proc:none -cp "$cp" -d "$out" "$@"
 fi
}
sources(){ find "$1" -name '*.java' -type f | sort; }
run_test(){ "$JAVA_BIN" -cp "$1" "$2" "${@:3}"; }
planner_tests(){ "$PYTHON" -B -m unittest discover -s planners/city -p 'test_*.py'; (cd planners/underground; "$PYTHON" -B verify.py); "$PYTHON" -B tools/test_fast_origin_reservations.py; }
build_core(){
 require_file "${GSON_JAR:-}" GSON_JAR
 mapfile -t CS < <(sources core/src/main/java)
 mapfile -t TS < <(sources core/tests)
 compile "$GSON_JAR" build/core "${CS[@]}"
 compile "build/core:$GSON_JAR" build/core-tests "${TS[@]}"
 local cp="build/core:build/core-tests:$GSON_JAR" q=com.oniimediaworks.firstlightworld
 for t in WorldManifestTest TransitionBlendTest TransitionMaskTest;do run_test "$cp" "$q.$t";done
 [[ ! -f core/tests/VariableGradeTest.java ]] || run_test "$cp" "$q.VariableGradeTest"
 run_test "$cp" com.oniimediaworks.wwlboundary.BoundaryConditionerTest
 for t in ExteriorAuditTest VoxelBoundaryConditionerTest NativeEdgeAdmissionTest NativeFenceAdmissionTest RegionalFeaturePlannerTest SeededVanillaFeatureCandidatesTest WorldGenerationPolicyTest;do
   [[ ! -f core/tests/$t.java ]] || run_test "$cp" "com.oniimediaworks.wwlboundary.$t"
 done
 [[ ! -f core/tests/LazyAdmissionTest.java ]] || run_test "$cp" "$q.LazyAdmissionTest"
 mkdir -p build/build-fixtures
 # Generated cross-language fixtures are discarded/recreated only within build/.
 local f; f="$ROOT/build/build-fixtures"
 rm -rf "$f/native" "$f/cross"
 PYTHONPATH=planners/city "$PYTHON" -B -c 'from cityops import fixture;from pathlib import Path;import sys;fixture(Path(sys.argv[1]))' "$f/native"
 "$PYTHON" -B planners/city/worldgen.py freeze --config planners/city/wwl-example-config.json --out "$f/cross"
 run_test "$cp" "$q.CityOperationsTest" "$f/native" 4
 run_test "$cp" "$q.CrossManifestTest" "$f/cross"
}
build_paper(){
 test -n "${PAPER_API_CP:-}" || { echo 'Set PAPER_API_CP to exact Paper 1.21.1 API/runtime dependency classpath.' >&2;exit 2; }
 local cp="build/core:$GSON_JAR:$PAPER_API_CP"
 mapfile -t PS < <(sources paper/src/main/java)
 mapfile -t PT < <(sources paper/tests)
 compile "$cp" build/paper "${PS[@]}"
 compile "build/paper:$cp" build/paper-tests "${PT[@]}"
 for t in AdapterTest BiomeMaskTest;do run_test "build/paper:build/paper-tests:$cp" "com.oniimediaworks.firstlightworld.$t";done
 "$PYTHON" scripts/pack.py build/WWLGenerationEngine-paper.jar build/core build/paper paper/src/main/resources
}
build_neo(){
 test -n "${NEOFORGE_CP:-}" || { echo 'Set NEOFORGE_CP to mapped NeoForge 21.1.268/Minecraft 1.21.1 classpath.' >&2;exit 2; }
 mkdir -p build/generated-source/{server,client}
 for side in server client;do
  sed "s/package com.oniimediaworks.wwl;/package com.oniimediaworks.wwl.$side;/" neoforge/common/src/main/java/com/oniimediaworks/wwl/WorldInfoPayload.java > "build/generated-source/$side/WorldInfoPayload.java"
  mapfile -t NS < <(sources neoforge/"$side"/src/main/java)
  if [[ "$side" == server ]];then
    compile "build/core:$GSON_JAR:$NEOFORGE_CP" "build/neo-$side" "build/generated-source/$side/WorldInfoPayload.java" "${NS[@]}"
    "$PYTHON" scripts/pack.py "build/WWLGenerationEngine-neoforge-$side.jar" build/core "build/neo-$side" "neoforge/$side/src/main/resources"
  else
    compile "$NEOFORGE_CP" "build/neo-$side" "build/generated-source/$side/WorldInfoPayload.java" "${NS[@]}"
    "$PYTHON" scripts/pack.py "build/WWLGenerationEngine-neoforge-$side.jar" "build/neo-$side" "neoforge/$side/src/main/resources"
  fi
 done
}
# Loader packaging is intended to run on owner-designated build
# infrastructure, not automatically on the editing workstation.
case "$MODE" in
 paper|neoforge|all)
  [[ "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || { echo 'Loader packaging requires designated build infrastructure; set WWL_DESIGNATED_BUILD=1 there.' >&2;exit 2; };;
esac
case "$MODE" in
 core)build_core;;
 paper)build_core;build_paper;;
 neoforge)build_core;build_neo;;
 planners)planner_tests;;
 all)build_core;build_paper;build_neo;planner_tests;;
 *)echo 'Usage: scripts/build.sh {core|paper|neoforge|planners|all}' >&2;exit 2;;
esac
