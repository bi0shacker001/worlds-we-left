#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || { echo 'GitHub-hosted designated CI only'; exit 2; }
cd "$(dirname "$0")"
: "${RUNNER_TEMP:?}"
out="$(mktemp -d "$RUNNER_TEMP/wwl-ci.XXXXXXXX")"
echo "WWL_CI_OUTPUT=$out" >> "$GITHUB_ENV"
runtime="$out/runtime"; mkdir -p "$runtime"
download(){
 local url="$1" file="$2" hash="$3"
 curl --fail --location --silent --show-error --retry 5 --retry-all-errors --retry-delay 8 --proto '=https' --user-agent 'WWL CI (https://github.com/bi0shacker001/worlds-we-left)' "$url" -o "$file"
 printf '%s  %s\n' "$hash" "$file" | sha256sum --check --strict
}
paper_hash=39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9
download "https://fill-data.papermc.io/v1/objects/$paper_hash/paper-1.21.1-133.jar" "$runtime/paper.jar" "$paper_hash"
download https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.38.0/ecj-3.38.0.jar "$out/ecj.jar" 97c566b120009c203a2fc8b291f4a9adbc171cf1ccb70f06f6b4e1828c00ce8e
download https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar "$out/gson.jar" 4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593
(cd "$runtime"; java -Dpaperclip.patchonly=true -jar paper.jar)
printf '%s  %s\n' 020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e "$runtime/versions/1.21.1/paper-1.21.1.jar" | sha256sum --check --strict
cp_native="$(find "$runtime/libraries" -name '*.jar' -type f -printf '%p:' | sort)"
[[ -n "$cp_native" ]]
export PAPER133_JAR="$runtime/versions/1.21.1/paper-1.21.1.jar"
export ASM_JAR="$runtime/libraries/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"
export ASM_TREE_JAR="$runtime/libraries/org/ow2/asm/asm-tree/9.7.1/asm-tree-9.7.1.jar"
printf '%s  %s\n' 8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281 "$ASM_JAR" | sha256sum --check --strict
printf '%s  %s\n' 9929881f59eb6b840e86d54570c77b59ce721d104e6dfd7a40978991c2d3b41f "$ASM_TREE_JAR" | sha256sum --check --strict
bash ../paper133-predequeue-guard/build-and-check.sh
cp ../paper133-predequeue-guard/build/admission-{agent,bridge}.jar "$runtime/"
PAPER_RUNTIME="$runtime" bash ../paper133-fullcap/build-ci.sh
cp ../paper133-fullcap/build/fullcap-{agent,bridge}.jar "$runtime/"
cp_native="$runtime/fullcap-bridge.jar:$runtime/admission-bridge.jar:$out/gson.jar:$cp_native"
python3 make-synthetic.py "$out/synthetic" "${WWL_SYNTHETIC_CASE:?}"
mapfile -t pins < "$out/synthetic/reader-args"
mkdir -p "$out/classes" "$out/tests"
java -jar "$out/ecj.jar" -21 -proc:none -cp "$cp_native" -d "$out/classes" \
  reader-snapshot/*.java core-snapshot/*.java \
  ../../core/src/main/java/com/oniimediaworks/wwlboundary/WorldGenerationPolicy.java \
  "$out/synthetic/FixturePins.java" src/main/java/com/oniimediaworks/wwlboundary/directrc6/*.java
java -jar "$out/ecj.jar" -21 -proc:none -cp "$out/classes:$cp_native" -d "$out/tests" \
  tests/*.java ../../core/tests/WorldGenerationPolicyTest.java
cp_tests="$out/classes:$out/tests:$cp_native"
for t in ChunkPublicationLedgerTest ChunkSemanticDigestTest DirectGenerationSchedulerTest OrganicApronPolicyTest OrganicApronShapeTest RegionalFeaturePlannerTest SeededVanillaFeatureCandidatesTest NativeOriginPolicyTest WorldGenerationPolicyTest StructureConfirmationTest; do
 java -cp "$cp_tests" "com.oniimediaworks.wwlboundary.$t"
done
java -cp "$cp_tests" com.oniimediaworks.firstlightworld.ChestMetadataTest
java -cp "$cp_tests" com.oniimediaworks.firstlightworld.DirectPlanTest "$out/synthetic/data/plan" "${pins[0]}" "${pins[1]}"
python3 ../../scripts/pack.py "$out/WWLDirectSyntheticProbe.jar" "$out/classes" src/main/resources
sha256sum "$out/WWLDirectSyntheticProbe.jar"
mkdir -p "$out/client"; cp ../paper133-predequeue-guard/bot.cjs "$out/client/"
(cd "$out/client"; npm install --ignore-scripts --no-audit --no-fund --save-exact minecraft-protocol@1.54.0)
