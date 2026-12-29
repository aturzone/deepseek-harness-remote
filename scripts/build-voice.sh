#!/usr/bin/env bash
# Build libdshasr.so for Android arm64 (API 28) from vendor/tinyasr and voice/native/dshasr_jni.c.
#
# Usage:
#   scripts/build-voice.sh [--out PATH] [--prebuilt] [--rebuild]
#
# Defaults:
#   --out       build/voice/arm64-v8a/libdshasr.so
#   --prebuilt  voice/native/prebuilt/arm64-v8a/libdshasr.so (released fallback)
#
# Requirements: Android NDK r28c (ANDROID_NDK_HOME or an SDK under ANDROID_SDK_ROOT/ANDROID_HOME),
# rustup toolchain 1.101.0 with target aarch64-linux-android, and the vendored source. If the
# toolchain is absent, the checked-in stripped prebuilt is copied unless --rebuild is passed.
# The build is offline and locked; output only depends on the pinned toolchain and source.
set -euo pipefail
umask 022

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/build/voice/arm64-v8a/libdshasr.so"
PREBUILT="$ROOT/voice/native/prebuilt/arm64-v8a/libdshasr.so"
REBUILD=0

while [[ $# -gt 0 ]]; do
    case "$1" in
        --out) [[ $# -ge 2 ]] || { echo "error: --out needs a path" >&2; exit 1; }; OUT="$2"; shift 2 ;;
        --prebuilt) OUT="$PREBUILT"; shift ;;
        --rebuild) REBUILD=1; shift ;;
        -h|--help) sed -n '2,15p' "$0"; exit 0 ;;
        *) echo "error: unknown argument: $1" >&2; exit 1 ;;
    esac
done

die() { printf 'error: %s\n' "$*" >&2; exit 1; }
info() { printf 'voice-build: %s\n' "$*"; }
first_dir() { local dir; for dir in "$@"; do [[ -n "$dir" && -d "$dir" ]] && { printf '%s' "$dir"; return; }; done; return 0; }
realpath_dir() {
    local dir
    dir="$(cd "$(dirname "$1")" 2>/dev/null && pwd -P)" || dir="$(dirname "$1")"
    printf '%s/%s\n' "$dir" "$(basename "$1")"
}
OUT_ABS="$OUT"
case "$OUT_ABS" in /*) ;; *) OUT_ABS="$ROOT/$OUT_ABS" ;; esac

RUST_TOOLCHAIN="${RUST_TOOLCHAIN:-1.101.0}"
TARGET=aarch64-linux-android
TARGET_API=28

# Android NDK r28c.
NDK="$(first_dir "${ANDROID_NDK_HOME:-}" "${ANDROID_NDK_ROOT:-}" \
    "${ANDROID_SDK_ROOT:+$ANDROID_SDK_ROOT/ndk/28.2.13676358}" \
    "${ANDROID_HOME:+$ANDROID_HOME/ndk/28.2.13676358}" \
    "${ANDROID_SDK_ROOT:+$ANDROID_SDK_ROOT/ndk/android-ndk-r28c}" \
    "${ANDROID_HOME:+$ANDROID_HOME/ndk/android-ndk-r28c}" \
    "$ROOT/../deepseek-harness/.tools/android-sdk/ndk/28.2.13676358" \
    "$ROOT/../deepseek-harness/.tools/android-sdk/ndk/android-ndk-r28c" \
    "$HOME/Android/Sdk/ndk/28.2.13676358" \
    "$HOME/Android/Sdk/ndk/android-ndk-r28c" \
    /usr/local/lib/android/sdk/ndk/28.2.13676358 \
    /usr/local/lib/android/sdk/ndk/android-ndk-r28c)"
[[ -n "$NDK" && -f "$NDK/source.properties" ]] || NDK=""
if [[ -n "$NDK" ]]; then
    grep -q '^Pkg.Revision = 28\.' "$NDK/source.properties" || die "NDK r28c is required, found $NDK"
fi
HOST_TAG=linux-x86_64
CLANG="${CLANG:-${NDK:+$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin/aarch64-linux-android${TARGET_API}-clang}}"
LLVM_STRIP="${LLVM_STRIP:-${NDK:+$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin/llvm-strip}}"
LLVM_READELF="${LLVM_READELF:-${NDK:+$NDK/toolchains/llvm/prebuilt/$HOST_TAG/bin/llvm-readelf}}"

# Rust toolchain. rustup is preferred so the pinned toolchain and target are explicit.
RUSTUP="${RUSTUP:-}"
if [[ -z "$RUSTUP" ]]; then
    for candidate in "$(command -v rustup || true)" "$HOME/.cargo/bin/rustup"; do
        if [[ -n "$candidate" && -x "$candidate" ]]; then RUSTUP="$candidate"; break; fi
    done
fi
CARGO_BIN="${CARGO:-$(command -v cargo || true)}"
HAVE_TOOLCHAIN=0
if [[ -n "$RUSTUP" && -x "$RUSTUP" ]]; then
    if "$RUSTUP" run "$RUST_TOOLCHAIN" rustc --version >/dev/null 2>&1; then
        if "$RUSTUP" run "$RUST_TOOLCHAIN" rustup target list --installed 2>/dev/null | grep -qx "$TARGET" \
            || "$RUSTUP" target list --installed --toolchain "$RUST_TOOLCHAIN" 2>/dev/null | grep -qx "$TARGET"; then
            HAVE_TOOLCHAIN=1
        fi
    fi
fi
if [[ "$HAVE_TOOLCHAIN" == 0 && -n "$CARGO_BIN" ]]; then
    RUSTC_BIN="${RUSTC:-$(command -v rustc || true)}"
    if [[ -n "$RUSTC_BIN" ]] && "$RUSTC_BIN" --version | grep -qF "$RUST_TOOLCHAIN"; then
        sysroot="$("$RUSTC_BIN" --print sysroot 2>/dev/null || true)"
        if [[ -n "$sysroot" && -d "$sysroot/lib/rustlib/$TARGET/lib" ]]; then
            HAVE_TOOLCHAIN=1
        fi
    fi
fi

if [[ "$HAVE_TOOLCHAIN" == 0 || -z "$CLANG" || ! -x "$CLANG" || -z "$LLVM_STRIP" || ! -x "$LLVM_STRIP" ]]; then
    if [[ "$REBUILD" == 1 ]]; then
        die "Rust $RUST_TOOLCHAIN with $TARGET and NDK r28c are required for --rebuild"
    fi
    if [[ -f "$PREBUILT" ]]; then
        if [[ "$(realpath_dir "$PREBUILT")" == "$(realpath_dir "$OUT_ABS")" ]]; then
            info "toolchain unavailable; keeping prebuilt $PREBUILT"
        else
            mkdir -p "$(dirname "$OUT_ABS")"
            cp "$PREBUILT" "$OUT_ABS"
            chmod 644 "$OUT_ABS"
            info "toolchain unavailable; copied prebuilt $PREBUILT -> $OUT_ABS"
        fi
        exit 0
    fi
    die "Rust $RUST_TOOLCHAIN with target $TARGET, NDK r28c clang and llvm-strip are required (no prebuilt at $PREBUILT)"
fi

run_cargo() {
    if [[ -n "$RUSTUP" && -x "$RUSTUP" ]] && "$RUSTUP" run "$RUST_TOOLCHAIN" rustc --version >/dev/null 2>&1; then
        "$RUSTUP" run "$RUST_TOOLCHAIN" cargo "$@"
    else
        "$CARGO_BIN" "$@"
    fi
}

TOOLCHAIN_DIR="$ROOT/build/voice-target"
mkdir -p "$TOOLCHAIN_DIR" "$(dirname "$OUT_ABS")"
export LC_ALL=C
export TZ=UTC
export SOURCE_DATE_EPOCH=0
# Stable panic and source strings for reproducible builds of the vendored crate.
export RUSTFLAGS="${RUSTFLAGS:-} --remap-path-prefix=$ROOT/vendor/tinyasr=/src/tinyasr --remap-path-prefix=$ROOT=/src/dsh-remote"
export CARGO_TARGET_DIR="$TOOLCHAIN_DIR"

info "building vendored tinyasr for $TARGET (Rust $RUST_TOOLCHAIN, offline, locked)"
run_cargo build --manifest-path "$ROOT/vendor/tinyasr/Cargo.toml" \
    --release --features c-api --target "$TARGET" --offline --locked \
    --target-dir "$CARGO_TARGET_DIR"

STATIC_LIB="$CARGO_TARGET_DIR/$TARGET/release/libtinyasr.a"
[[ -f "$STATIC_LIB" ]] || die "Rust did not produce $STATIC_LIB"

info "linking libdshasr.so with NDK r28c (API $TARGET_API, 16 KB pages)"
"$CLANG" -O2 -fPIC -fvisibility=hidden -shared \
    -I "$ROOT/vendor/tinyasr/include" \
    "$ROOT/voice/native/dshasr_jni.c" "$STATIC_LIB" \
    -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,--build-id=none \
    -Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -Wl,-z,defs -Wl,--as-needed \
    -lm -ldl -o "$OUT_ABS"

"$LLVM_STRIP" --strip-unneeded "$OUT_ABS"
chmod 644 "$OUT_ABS"

# Verify the Android arm64 ELF and its 16 KB segment alignment without relying on host readelf.
if [[ -n "$LLVM_READELF" && -x "$LLVM_READELF" ]]; then
    "$LLVM_READELF" -lW "$OUT_ABS" | awk '
        /^  LOAD/ { if ($NF != "0x4000") { print "error: unaligned LOAD segment: " $0 > "/dev/stderr"; exit 1 } }
    '
    "$LLVM_READELF" -dW "$OUT_ABS" | grep -E 'NEEDED' || true
    "$LLVM_READELF" -Ws "$OUT_ABS" | grep -E 'Java_ir_aturzone_dshremote_TinyAsr_' || true
fi
info "built $OUT_ABS ($(stat -c %s "$OUT_ABS") bytes, sha256 $(sha256sum "$OUT_ABS" | cut -d' ' -f1))"
