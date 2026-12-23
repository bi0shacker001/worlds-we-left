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
case "${WWL_NATIVE_PROBE:?}" in
 context) (cd context; bash build-ci.sh); cp context/build/WWLContextVirtualProof.jar "$out/probe.jar";;
 physical) (cd context-physical; bash build-ci.sh); cp context-physical/build/WWLPhysicalContextProof.jar "$out/probe.jar";;
 detached|profile) (cd detached; bash build.sh); cp detached/build/WWLDetachedTerrainProbe.jar "$out/probe.jar";;
 registry) (cd registry; bash build-ci.sh); cp registry/build/WWLNativeRegistryInventory.jar "$out/probe.jar";;
 *) exit 2;;
esac
