#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]] || exit 2
cd "$(dirname "$0")"
out="$(mktemp -d "${RUNNER_TEMP:?}/wwl-fullcap.XXXXXXXX")";echo "WWL_FULLCAP_OUTPUT=$out" >> "$GITHUB_ENV"
mkdir -p "$out/runtime";paper_hash=39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9
curl --fail --location --silent --show-error --retry 5 --retry-all-errors --retry-delay 8 --proto '=https' --user-agent 'WWL CI (https://github.com/bi0shacker001/worlds-we-left)' "https://fill-data.papermc.io/v1/objects/$paper_hash/paper-1.21.1-133.jar" -o "$out/runtime/paper.jar"
printf '%s  %s\n' "$paper_hash" "$out/runtime/paper.jar" | sha256sum --check --strict
(cd "$out/runtime";java -Dpaperclip.patchonly=true -jar paper.jar)
export PAPER_RUNTIME="$out/runtime"
printf '%s  %s\n' 8cadd43ac5eb6d09de05faecca38b917a040bb9139c7edeb4cc81c740b713281 "$PAPER_RUNTIME/libraries/org/ow2/asm/asm/9.7.1/asm-9.7.1.jar" | sha256sum --check --strict
bash build-ci.sh
cp build/fullcap-{agent,bridge}.jar "$out/runtime/"
cp build/WWLFullCapSmoke.jar "$out/probe.jar"
