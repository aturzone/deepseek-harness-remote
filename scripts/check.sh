#!/usr/bin/env bash
# Check, lint and test the Blood code, check the widget resources, and test the download script of the web pages when Chrome is there.
# scripts/build-apk.sh runs the Java tests. Needs the same tools as that script and downloads nothing.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
step() { printf '\n==> %s\n' "$*"; }
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
source scripts/toolchain.sh
# Blood links test programs with a C compiler. The one of the NDK also builds for this computer.
export BLOOD_CC="${BLOOD_CC:-$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/clang}"

for package in core app; do
  step "Check and lint $package"
  "$BLOOD" check "$package"
  "$BLOOD" lint "$package"
done

step "Native client classes"
# The native client knows nothing of the web view, and its protocol classes run without Android.
SOURCES=android/java/ir/aturzone/dshremote
PURE=("$SOURCES"/{Ask,AskRoom,ChatCache,ChatDecode,ChatRoom,PageText,Json,CookieJar,HarnessAccess,HarnessAdapter,HarnessNotices,HarnessProfile,HarnessSession,HarnessFailure,HarnessWarm,LockState,Arrivals,ShareTargets,SessionMerge,RowsCodec,HomePage,SessionSync,StoreSchema,WidgetFetch,WidgetLook,WidgetSync,VoiceEvents,VoiceQueue}.java
  "$SOURCES"/Dsh*.java)
if grep -nE 'android\.webkit|R\.raw\.|evaluateJavascript' "${PURE[@]}" "$SOURCES"/{HarnessHost,CookieFiles,Store}.java; then
  die "the native client must not use the web view; CookieBridge.java is its only connection to it"
fi
if grep -nE '^import (static )?android\.' "${PURE[@]}"; then die "these classes are tested without Android"; fi

step "Widget resources"
python3 android/tests/widget_resources_test.py

step "Blood tests"
"$BLOOD" test core

step "Page downloads"
if command -v google-chrome > /dev/null || command -v chromium > /dev/null; then
  python3 android/tests/page_downloads_test.py
elif [[ -n "${CI:-}" ]]; then
  die "Chrome is missing"
else
  echo "skipped: neither Chrome nor Chromium is installed"
fi
