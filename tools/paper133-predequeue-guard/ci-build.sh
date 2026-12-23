#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || exit 2
cd "$(dirname "$0")"
out="$(mktemp -d "${RUNNER_TEMP:?}/wwl-packet.XXXXXXXX")"; echo "WWL_PACKET_OUTPUT=$out" >> "$GITHUB_ENV"
mkdir -p "$out/runtime" "$out/classes" "$out/client"
download(){ curl --fail --location --silent --show-error --retry 5 --retry-all-errors --retry-delay 8 --proto '=https' --user-agent 'WWL CI (https://github.com/bi0shacker001/worlds-we-left)' "$1" -o "$2"; printf '%s  %s\n' "$3" "$2" | sha256sum --check --strict; }
paper_hash=39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9
download "https://fill-data.papermc.io/v1/objects/$paper_hash/paper-1.21.1-133.jar" "$out/runtime/paper.jar" "$paper_hash"
(cd "$out/runtime"; java -Dpaperclip.patchonly=true -jar paper.jar)
export PAPER133_JAR="$out/runtime/versions/1.21.1/paper-1.21.1.jar"
printf '%s  %s\n' 020b6831758cfbaad2890d77eb05d664758319c12a1b190f6abf40323e96120e "$PAPER133_JAR" | sha256sum --check --strict
export ASM_JAR="$out/runtime/libraries/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar"
export ASM_TREE_JAR="$out/runtime/libraries/org/ow2/asm/asm-tree/9.7.1/asm-tree-9.7.1.jar"
printf '%s  %s\n' 8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281 "$ASM_JAR" | sha256sum --check --strict
printf '%s  %s\n' 9929881f59eb6b840e86d54570c77b59ce721d104e6dfd7a40978991c2d3b41f "$ASM_TREE_JAR" | sha256sum --check --strict
bash build-and-check.sh
cp build/admission-{agent,bridge}.jar "$out/runtime/"
cp_native="$(find "$out/runtime/libraries" -name '*.jar' -printf '%p:')"
javac --release 21 -cp "build/admission-bridge.jar:$cp_native" -d "$out/classes" src-probe/wwl/probe/Probe.java
python3 ../../scripts/pack.py "$out/WWLPacketProbe.jar" "$out/classes" resources
cp bot.cjs "$out/client/"
# Exact top-level public test-client version; no package scripts, auth or credentials.
(cd "$out/client"; npm install --ignore-scripts --no-audit --no-fund --save-exact minecraft-protocol@1.54.0)
