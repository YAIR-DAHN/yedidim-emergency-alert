#!/usr/bin/env bash
# Builds a signed APK without Android Studio / the Android Gradle Plugin.
# Needs: JDK 17+, Gradle 8, aapt2, dalvik-exchange (dx), zipalign, apksigner
# (Debian/Ubuntu: apt install android-sdk android-sdk-platform-23 dalvik-exchange).
#
#   VERSION_CODE=2 VERSION_NAME=1.1 KEYSTORE=/path/release.keystore ./build-apk.sh
#
# Keep the keystore safe: updates install over the old version only when
# signed with the same key.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
OUT="${OUT:-$HERE/build}"
ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0}"
KEYSTORE="${KEYSTORE:-$HERE/release.keystore}"
KS_PASS="${KS_PASS:-changeit}"
KEY_ALIAS="${KEY_ALIAS:-emergency-alert}"

rm -rf "$OUT"; mkdir -p "$OUT/gen" "$OUT/dex"

echo "== resources"
# The source manifest has no package attribute (Android Studio takes it from
# the namespace in app/build.gradle.kts); aapt2 needs it, so add it here.
sed 's|<manifest |<manifest package="il.volunteer.alert" |' \
  "$ROOT/app/src/main/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
aapt2 compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"
aapt2 link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$OUT/AndroidManifest.xml" \
  --java "$OUT/gen" --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -0 wav "$OUT/res.zip"

echo "== compile"
gradle -q -p "$HERE" --no-daemon :core:test :androidApp:dexInputs \
  -PandroidJar="$ANDROID_JAR" -PgeneratedR="$OUT/gen"

echo "== dex"
INPUTS=()
for j in "$HERE/android-jvm/build/dex-inputs/"*.jar; do
  c="$OUT/dex/$(basename "$j")"
  cp "$j" "$c"
  zip -q -d "$c" 'META-INF/versions/*' 'META-INF/*.kotlin_module' 'META-INF/MANIFEST.MF' >/dev/null 2>&1 || true
  INPUTS+=("$c")
done
# min-sdk 24 makes dx reject any invokedynamic (unsupported lambdas on Android)
dalvik-exchange --dex --min-sdk-version=24 --output="$OUT/classes.dex" "${INPUTS[@]}"

echo "== package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q unsigned.apk classes.dex)
zipalign -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  echo "== creating signing key $KEYSTORE (back it up!)"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias "$KEY_ALIAS" -keyalg RSA -keysize 3072 -validity 10000 \
    -dname "CN=Emergency Alert Volunteers" >/dev/null 2>&1
fi
FINAL="$OUT/emergency-alert-$VERSION_NAME.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias "$KEY_ALIAS" \
  --v1-signing-enabled true --v2-signing-enabled true --out "$FINAL" "$OUT/aligned.apk"
apksigner verify "$FINAL"
echo "APK: $FINAL"
sha256sum "$FINAL"
