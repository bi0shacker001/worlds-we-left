#!/usr/bin/env bash
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${WWL_DESIGNATED_BUILD:-}" == 1 ]]
cd "$(dirname "$0")"
out="$(mktemp -d "${RUNNER_TEMP:?}/wwl-youer.XXXXXXXX")"
mkdir -p "$out/runtime/plugins" "$out/paper-api" "$out/classes"
echo "WWL_YOUER_RUNTIME=$out/runtime" >> "$GITHUB_ENV"
# Official raw build index explicitly identifies build 1051 as df081656.
url='https://mohistmc.com/builds-raw/builds/youer/1.21.1/1051/youer-1.21.1-df081656-server.jar'
curl --fail --location --silent --show-error --retry 2 --proto '=https' "$url" -o "$out/runtime/youer.jar"
printf '%s  %s\n' 7586a7346eec15831fbea6dcdd03454a48483706eb8aa52659b0edb2a7cf69e9 "$out/runtime/youer.jar" | sha256sum --check --strict
python3 - "$out/runtime/youer.jar" <<'PY'
import zipfile,sys
with zipfile.ZipFile(sys.argv[1]) as z:
 m=z.read('META-INF/MANIFEST.MF').decode();assert '1.21.1-df081656' in m and 'Youer' in m
print('Pinned exact official Youer launcher matched live hash and manifest')
PY
# Compile only against common Bukkit/Paper API; actual native classes are discovered in Youer runtime.
paper=39bd8c00b9e18de91dcabd3cc3dcfa5328685a53b7187a2f63280c22e2d287b9
curl --fail --location --silent --show-error --retry 2 --proto '=https' --user-agent 'WWL CI (https://github.com/bi0shacker001/worlds-we-left)' "https://fill-data.papermc.io/v1/objects/$paper/paper-1.21.1-133.jar" -o "$out/paper-api/paper.jar"
printf '%s  %s\n' "$paper" "$out/paper-api/paper.jar" | sha256sum --check --strict
(cd "$out/paper-api"; java -Dpaperclip.patchonly=true -jar paper.jar)
cp="$(find "$out/paper-api/libraries" "$out/paper-api/versions" -name '*.jar' -printf '%p:')"
javac --release 21 -proc:none -cp "$cp" -d "$out/classes" YouerNativeContractProbe.java
cp plugin.yml "$out/classes/"
jar --create --file "$out/runtime/plugins/WWLYouerNativeContractProbe.jar" -C "$out/classes" .
