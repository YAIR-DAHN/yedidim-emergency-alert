#!/usr/bin/env bash
# Builds a new version and puts it in dist/, where the app looks for updates.
#
#   tools/publish.sh <versionCode> <versionName> ["notes"] [minSupportedVersionCode]
#
# Then commit dist/ and push to main. Phones see the new version at their
# next check (every 12 hours, or "בדוק עכשיו" in the app). GitHub may cache
# the files for a few minutes. Use the same keystore every time.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CODE="${1:?versionCode (whole number, higher than the last one)}"
NAME="${2:?versionName, e.g. 1.7}"
"$ROOT/tools/make-release.sh" "$CODE" "$NAME" "https://raw.githubusercontent.com/YAIR-DAHN/yedidim-emergency-alert/main/dist" "${3:-}" "${4:-0}"
mkdir -p "$ROOT/dist"
rm -f "$ROOT/dist/"*.apk
cp "$ROOT/release/emergency-alert-$NAME.apk" "$ROOT/release/update.json" "$ROOT/dist/"
echo "dist/ is ready. Now: git add dist && git commit -m 'Release $NAME' && git push"
