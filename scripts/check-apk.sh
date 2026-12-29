#!/usr/bin/env bash
# Check identity, signature, alignment and contents of a built APK.
# Usage: check-apk.sh app.apk android-sdk
set -euo pipefail

APK="$1"
TOOLS="$2/build-tools/35.0.0"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PACKAGE=ir.aturzone.dshremote
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
property() { sed -n "s/^$2=//p" "$ROOT/$1"; }

"$TOOLS/apksigner" verify "$APK" || die "the signature is not valid"
# apksigner checks only the schemes that the oldest Android version needs, so ask for one that also uses v2.
signature="$("$TOOLS/apksigner" verify --min-sdk-version 24 --verbose --print-certs "$APK")" || die "the signature is not valid"
for scheme in v2 v3; do
  grep -q "^Verified using $scheme scheme.*: true" <<< "$signature" || die "the $scheme signature is missing"
done
grep -q "certificate SHA-256 digest: $(property android/keystore/preview.properties certificateSha256)" <<< "$signature" \
  || die "the APK is not signed with the preview key"
"$TOOLS/zipalign" -c -P 16 4 "$APK" || die "the APK is not aligned to 16 KB pages"

badging="$("$TOOLS/aapt2" dump badging "$APK")"
for expected in \
  "package: name='$PACKAGE' versionCode='$(property version.properties versionCode)' versionName='$(property version.properties versionName)'" \
  "application-label:'DSH Remote'" "targetSdkVersion:'34'" "native-code: 'arm64-v8a'" \
  "launchable-activity: name='$PACKAGE.MainActivity'"; do
  grep -qF "$expected" <<< "$badging" || die "badging lacks: $expected"
done
grep -qE "^(minSdkVersion|sdkVersion):'28'" <<< "$badging" || die "wrong minSdkVersion"
permissions="$(sed -n "s/^uses-permission: name='android.permission.\([A-Z_]*\)'.*/\1/p" <<< "$badging" | sort | xargs)"
[[ "$permissions" == "ACCESS_NETWORK_STATE CAMERA INTERNET MODIFY_AUDIO_SETTINGS RECORD_AUDIO" ]] \
  || die "unexpected permissions: $permissions"

files="$(unzip -Z1 "$APK")"
for expected in AndroidManifest.xml resources.arsc classes.dex lib/arm64-v8a/libdshremote.so assets/NOTICE.md; do
  grep -qxF "$expected" <<< "$files" || die "missing in the APK: $expected"
done
[[ "$(grep -c '^lib/' <<< "$files")" == 1 ]] || die "unexpected native libraries"
if grep -iE 'keystore|\.properties$|\.jks$|\.p12$|\.env$' <<< "$files"; then die "key material inside the APK"; fi
manifest="$("$TOOLS/aapt2" dump xmltree --file AndroidManifest.xml "$APK")"
if grep -E 'debuggable.*true|testOnly.*true' <<< "$manifest"; then die "the APK is debuggable"; fi
# Only the launcher activity can be opened by other apps.
receivers="$(grep -A 3 'E: receiver' <<< "$manifest" | sed -n 's/.*:name([^)]*)="\([^"]*\)".*/\1/p' | sort | xargs)"
[[ "$receivers" == ".WidgetActions .WidgetRecent .WidgetRefresh .WidgetServer" ]] \
  || die "unexpected receivers: $receivers"
[[ "$(grep -c ':exported([^)]*)=true' <<< "$manifest")" == 1 ]] || die "unexpected exported components"
grep -E "^(package|minSdkVersion|sdkVersion|targetSdkVersion|application-label:|launchable-activity|uses-permission|native-code)" <<< "$badging"
