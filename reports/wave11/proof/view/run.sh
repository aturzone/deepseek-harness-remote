#!/usr/bin/env bash
# run.sh PKG MAIN ARGS...: compiles the BloodView of PKG with this harness and runs sim.MAIN. Nothing of it is in the product.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd -P)"; pkg="$1"; main="$2"; shift 2
jar="${ANDROID_JAR:-/home/atur/Workspace/deepseek-harness/.tools/android-sdk/platforms/android-35/android.jar}"
out="$(mktemp -d)"; trap 'rm -rf "$out"' EXIT
asm=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
mkdir "$out/w" "$out/c"
javac -nowarn --add-exports "$asm" -d "$out/w" "$here/Weave.java"
# Hooks reach what the SDK hides, so it is compiled against a copy of android.jar where every constructor is public.
[[ -f "${TMPDIR:-/tmp}/w11-open.jar" ]] || java --add-exports "$asm" -cp "$out/w" Open "$jar" "${TMPDIR:-/tmp}/w11-open.jar"
javac -nowarn -proc:none -source 17 -target 17 -cp "${TMPDIR:-/tmp}/w11-open.jar" -d "$out/c" "$pkg"/pkg/ui/android/java/org/bloodlang/ui/*.java "$here"/sim/*.java 2>&1 | grep -v '^warning\|^Note\|^[0-9]* warning' || true
java --add-exports "$asm" -cp "$out/w" Weave "$jar" "$out/c" "sim.$main" "$@"
