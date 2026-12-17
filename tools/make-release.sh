#!/usr/bin/env bash
# Builds a new version and writes update.json for over-the-air updates.
#
#   tools/make-release.sh <versionCode> <versionName> <apk-base-url> ["notes"] [minSupportedVersionCode]
#
# Example with GitHub Releases (tag v1.1):
#   tools/make-release.sh 2 1.1 https://github.com/<user>/<repo>/releases/download/v1.1 "תיקון זיהוי כתובת"
#
# Then upload BOTH files from release/ to that release. If the app's update
# address is .../releases/latest/download/update.json, every phone sees the
# newest release by itself. Use the same keystore every time.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CODE="${1:?versionCode (whole number, higher than the last one)}"
NAME="${2:?versionName, e.g. 1.1}"
BASE="${3:?https address the APK will be downloaded from (without the file name)}"
NOTES="${4:-}"
MIN="${5:-0}"
case "$BASE" in https://*) ;; *) echo "the address must start with https://" >&2; exit 1;; esac

VERSION_CODE="$CODE" VERSION_NAME="$NAME" "$ROOT/offline-build/build-apk.sh"
# (In Android Studio instead: ./gradlew :app:assembleRelease -PversionCode=$CODE -PversionName=$NAME)

mkdir -p "$ROOT/release"
APK="emergency-alert-$NAME.apk"
cp "$ROOT/offline-build/build/$APK" "$ROOT/release/$APK"
SHA="$(sha256sum "$ROOT/release/$APK" | cut -d' ' -f1)"
python3 - "$ROOT/release/update.json" "$CODE" "$NAME" "${BASE%/}/$APK" "$SHA" "$NOTES" "$MIN" <<'PY'
import json, sys
out, code, name, url, sha, notes, mn = sys.argv[1:]
json.dump({"versionCode": int(code), "versionName": name, "apkUrl": url, "sha256": sha,
           "notes": notes, "minSupportedVersionCode": int(mn)},
          open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
PY
echo "Ready in $ROOT/release:"; ls -l "$ROOT/release"; cat "$ROOT/release/update.json"
