#!/usr/bin/env bash
# Check, lint and test the Blood code, and test the download script of the web pages when Chrome is there.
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
