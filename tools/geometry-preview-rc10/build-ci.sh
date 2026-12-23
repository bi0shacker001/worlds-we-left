#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || exit 2
cd "$(dirname "$0")"
out="$(mktemp -d "${RUNNER_TEMP:?}/wwl-geometry.XXXXXXXX")"; echo "WWL_GEOMETRY_OUTPUT=$out" >> "$GITHUB_ENV"
mkdir -p "$out/runtime" "$out/classes" "$out/tests"
download(){
 local url="$1" file="$2" hash="$3"
 curl --fail --location --silent --show-error --retry 5 --retry-all-errors --retry-delay 8 --proto '=https' --user-agent 'WWL CI (https://github.com/bi0shacker001/worlds-we-left)' "$url" -o "$file"
 printf '%s  %s\n' "$hash" "$file" | sha256sum --check --strict
}
paper_hash=39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9
download "https://fill-data.papermc.io/v1/objects/$paper_hash/paper-1.21.1-133.jar" "$out/runtime/paper.jar" "$paper_hash"
download https://repo.maven.apache.org/maven2/org/eclipse/jdt/ecj/3.38.0/ecj-3.38.0.jar "$out/ecj.jar" 97c566b120009c203a2fc8b291f4a9adbc171cf1ccb70f06f6b4e1828c00ce8e
download https://repo.maven.apache.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar "$out/gson.jar" 4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593
(cd "$out/runtime"; java -Dpaperclip.patchonly=true -jar paper.jar)
printf '%s  %s\n' 020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e "$out/runtime/versions/1.21.1/paper-1.21.1.jar" | sha256sum --check --strict
cp_native="$out/gson.jar:$(find "$out/runtime/libraries" -name '*.jar' -printf '%p:')"
java -jar "$out/ecj.jar" -21 -proc:none -cp "$cp_native" -d "$out/classes" src/main/java/com/oniimediaworks/firstlightworld/*.java
java -jar "$out/ecj.jar" -21 -proc:none -cp "$out/classes:$cp_native" -d "$out/tests" tests/*.java
for t in WorldManifestTest AdapterTest TransitionBlendTest TransitionMaskTest BiomeMaskTest VariableGradeTest LazyAdmissionTest ChestMetadataTest; do
 java -cp "$out/classes:$out/tests:$cp_native" "com.oniimediaworks.firstlightworld.$t"
done
mkdir -p "$out/artifact"
python3 ../../scripts/pack.py "$out/artifact/WWLGenerationEngine-geometry-preview.jar" "$out/classes" src/main/resources
(cd "$out/artifact"; sha256sum WWLGenerationEngine-geometry-preview.jar > SHA256SUMS; cat SHA256SUMS)
