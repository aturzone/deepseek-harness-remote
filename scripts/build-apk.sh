#!/usr/bin/env bash
# Build, sign and check dist/dsh-remote-<version>.apk from the files in this repository.
#
# Needs Blood 0.0.25, a JDK 17 or later, Python 3, and the Android SDK with platform 35, build-tools 35.0.0
# and NDK r28c. It downloads nothing. Override what it finds with BLOOD, ANDROID_SDK_ROOT, ANDROID_NDK_HOME
# and JAVA_HOME.
set -euo pipefail
umask 022

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
PACKAGE=ir.aturzone.dshremote
MIN_SDK=28
TARGET_SDK=34
BUILD="$ROOT/build"
DIST="$ROOT/dist"

step() { printf '\n==> %s\n' "$*"; }
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
property() { sed -n "s/^$2=//p" "$1"; }

VERSION_NAME="$(property version.properties versionName)"
VERSION_CODE="$(property version.properties versionCode)"
[[ "$VERSION_NAME" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$VERSION_CODE" =~ ^[1-9][0-9]*$ ]] || die "version.properties is not valid"
APK="$DIST/dsh-remote-$VERSION_NAME.apk"

source "$ROOT/scripts/toolchain.sh"
[[ -z "${JAVA_HOME:-}" ]] || PATH="$JAVA_HOME/bin:$PATH"
for file in "$PLATFORM/android.jar" "$TOOLS"/{aapt2,d8,zipalign,apksigner}; do
  [[ -e "$file" ]] || die "missing $file; install platforms;android-35 and build-tools;35.0.0"
done
for tool in javac jar java python3; do command -v "$tool" > /dev/null || die "$tool is missing"; done

KEYSTORE="$ROOT/android/keystore/preview.keystore"
KEY_PROPERTIES="$ROOT/android/keystore/preview.properties"
[[ -f "$KEYSTORE" && -f "$KEY_PROPERTIES" ]] || die "the preview key is missing from android/keystore"

rm -rf "$BUILD/apk"
mkdir -p "$BUILD"/apk/{gen,classes,tests,dex,assets} "$BUILD/lib/arm64-v8a" "$DIST"
WORK="$BUILD/apk"

step "Native library (in the background)"
LIBRARY="$BUILD/lib/arm64-v8a/libdshremote.so"
VOICE_LIBRARY="$ROOT/voice/native/prebuilt/arm64-v8a/libdshasr.so"
[[ -f "$VOICE_LIBRARY" ]] || die "libdshasr.so is missing; scripts/build-voice.sh builds it"
rm -f "$LIBRARY"
"$BLOOD" build dshremote.host --release --emit cdylib --target android-arm64 -o "$LIBRARY" > "$WORK/native.log" 2>&1 &
NATIVE=$!
trap 'kill "$NATIVE" 2> /dev/null || true' EXIT

step "Resources"
cp -r NOTICE.md licenses "$WORK/assets/"
"$TOOLS/aapt2" compile --dir android/res -o "$WORK/resources.zip"
"$TOOLS/aapt2" link \
  -I "$PLATFORM/android.jar" \
  --manifest android/AndroidManifest.xml \
  --java "$WORK/gen" \
  -A "$WORK/assets" \
  --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" \
  --compile-sdk-version-code 35 --compile-sdk-version-name 15 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  -o "$WORK/unsigned.apk" "$WORK/resources.zip"

step "Java"
ZXING="$ROOT/vendor/zxing-core-3.5.3.jar"
# Deprecation is not reported: Android 9 to 14 behavior needs calls that API 35 replaced.
find android/java app/android/java "$WORK/gen" -name '*.java' -print0 | sort -z | xargs -0 \
  javac -source 11 -target 11 -encoding UTF-8 -Xlint:all,-options,-classfile,-serial,-deprecation -Werror \
    -classpath "$PLATFORM/android.jar:$ZXING" -d "$WORK/classes"

step "Java tests"
javac -encoding UTF-8 -classpath "$WORK/classes:$ZXING" -d "$WORK/tests" android/tests/*.java
java -ea -classpath "$WORK/classes:$WORK/tests:$ZXING:$PLATFORM/android.jar" "$PACKAGE.PolicyTest"
for test in CookieJarTest DshHttpTest DshSocketTest DshLoginTest DshClientTest DshTlsTest DshSessionStreamTest ChatDecodeTest ChatRoomTest ChatCacheTest AskRoomTest JsonTest \
    SessionMergeTest RowsCodecTest HomePageTest HarnessSessionTest DshAdapterTest \
    WidgetSnapshotTest WidgetRendererTest WidgetSyncTest WidgetFetchTest MarkBitmapTest LinksTest VoiceEventsTest VoiceModelsTest VoiceQueueTest \
    HarnessProfileTest HarnessWarmTest HarnessNoticesTest LockStateTest ShareTest; do
  java -ea -classpath "$WORK/classes:$WORK/tests:$ZXING:$PLATFORM/android.jar" "$PACKAGE.$test"
done
java -classpath "$WORK/classes:$WORK/tests" "$PACKAGE.StoreSchemaSql" > "$WORK/schema.json"
python3 android/tests/store_schema_test.py "$WORK/schema.json"

step "Framework API levels"
python3 scripts/check_api_levels.py "$PLATFORM/data/api-versions.xml" "$WORK/classes" "$MIN_SDK"

step "Dex"
jar --create --file "$WORK/classes.jar" -C "$WORK/classes" .
"$TOOLS/d8" --release --min-api "$MIN_SDK" --lib "$PLATFORM/android.jar" --output "$WORK/dex" "$WORK/classes.jar" "$ZXING"
[[ -f "$WORK/dex/classes.dex" && ! -e "$WORK/dex/classes2.dex" ]] || die "expected exactly one dex file"

step "Native library"
wait "$NATIVE" || { cat "$WORK/native.log" >&2; die "the native library did not build"; }
trap - EXIT
cat "$WORK/native.log"

step "Package and sign"
python3 - "$WORK/unsigned.apk" "$WORK/dex/classes.dex" "$LIBRARY" "$VOICE_LIBRARY" <<'PY'
import sys, zipfile
apk, dex, library, voice = sys.argv[1:]
with zipfile.ZipFile(apk, "a") as archive:
    # Fixed dates keep repeated builds comparable. Android maps an uncompressed library from the APK.
    for name, path, method in (("classes.dex", dex, zipfile.ZIP_DEFLATED),
                               ("lib/arm64-v8a/libdshremote.so", library, zipfile.ZIP_STORED),
                               ("lib/arm64-v8a/libdshasr.so", voice, zipfile.ZIP_STORED)):
        entry = zipfile.ZipInfo(name, (1981, 1, 1, 1, 1, 2))
        entry.external_attr = 0o644 << 16
        with open(path, "rb") as data:
            archive.writestr(entry, data.read(), method)
PY
"$TOOLS/zipalign" -P 16 -f 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"
rm -f "$APK" "$APK.sha256"
DSH_KEY_PASSWORD="$(property "$KEY_PROPERTIES" storePassword)" "$TOOLS/apksigner" sign \
  --ks "$KEYSTORE" --ks-type PKCS12 --ks-key-alias "$(property "$KEY_PROPERTIES" keyAlias)" \
  --ks-pass env:DSH_KEY_PASSWORD \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
  --out "$APK" "$WORK/aligned.apk"

step "Check the APK"
scripts/check-apk.sh "$APK" "$SDK"
(cd "$DIST" && sha256sum "$(basename "$APK")" > "$(basename "$APK").sha256")
printf '\nAPK     %s\nSize    %s bytes\nSHA-256 %s\n' "$APK" "$(stat -c %s "$APK")" "$(cut -d' ' -f1 "$APK.sha256")"
