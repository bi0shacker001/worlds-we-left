#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || exit 2
cd "$(dirname "$0")"
out="$(mktemp -d "${RUNNER_TEMP:?}/wwl-native.XXXXXXXX")";echo "WWL_NATIVE_OUTPUT=$out" >> "$GITHUB_ENV"
mkdir -p "$out/runtime"
paper_hash=39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9
curl --fail --location --silent --show-error --retry 5 --retry-all-errors --retry-delay 8 --proto '=https' --user-agent 'WWL CI (https://github.com/bi0shacker001/worlds-we-left)' "https://fill-data.papermc.io/v1/objects/$paper_hash/paper-1.21.1-133.jar" -o "$out/runtime/paper.jar"
printf '%s  %s\n' "$paper_hash" "$out/runtime/paper.jar" | sha256sum --check --strict
(cd "$out/runtime"; java -Dpaperclip.patchonly=true -jar paper.jar)
printf '%s  %s\n' 020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e "$out/runtime/versions/1.21.1/paper-1.21.1.jar" | sha256sum --check --strict
export PAPER_RUNTIME="$out/runtime"
if [[ "$WWL_NATIVE_PROBE" == player ]];then
 export PAPER133_JAR="$PAPER_RUNTIME/versions/1.21.1/paper-1.21.1.jar"
 export ASM_JAR="$PAPER_RUNTIME/libraries/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"
 export ASM_TREE_JAR="$PAPER_RUNTIME/libraries/org/ow2/asm/asm-tree/9.7.1/asm-tree-9.7.1.jar"
 printf '%s  %s\n' 8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281 "$ASM_JAR" | sha256sum --check --strict
 printf '%s  %s\n' 9929881f59eb6b840e86d54570c77b59ce721d104e6dfd7a40978991c2d3b41f "$ASM_TREE_JAR" | sha256sum --check --strict
 bash ../paper133-predequeue-guard/build-and-check.sh
 bash ../paper133-fullcap/build-ci.sh
 cp ../paper133-predequeue-guard/build/admission-{agent,bridge}.jar "$PAPER_RUNTIME/"
 cp ../paper133-fullcap/build/fullcap-{agent,bridge}.jar "$PAPER_RUNTIME/"
 export WWL_NATIVE_BRIDGE_CP="$PAPER_RUNTIME/admission-bridge.jar:$PAPER_RUNTIME/fullcap-bridge.jar"
 mkdir -p "$out/client";cp bot.cjs "$out/client/"
 (cd "$out/client";npm install --ignore-scripts --no-audit --no-fund --save-exact minecraft-protocol@1.54.0)
fi
case "${WWL_NATIVE_PROBE:?}" in
 detached|profile|direct|integrated|player) (cd detached; bash build.sh); cp detached/build/WWLDetachedTerrainProbe.jar "$out/probe.jar";;
 registry) (cd registry; bash build-ci.sh); cp registry/build/WWLNativeRegistryInventory.jar "$out/probe.jar";;
 *) exit 2;;
esac
