#!/usr/bin/env bash
# Host build and reference-clip test for vendored tinyasr and voice/tests/asr_cli.c.
#
# Needs Rust 1.101.0 (host target), a C compiler, and when TINYASR_MODELS is set, the unpacked
# models fa.tzf, en-ru-uk.tzf and silero_vad.onnx plus the reference clips. Without
# TINYASR_MODELS the script only builds the host CLI and prints how to run the gate.
#
# Reference clip metadata (16 kHz mono float32, 0..1; no audio is stored in this repository):
#   enls0.f32  374,720 bytes  5.86 s  LibriSpeech dummy clean/validation/0 (1272-128104-0000,
#             LibriSpeech CC BY 4.0)
#             SHA-256 22d472b40f913206b6917115d136306be88df3b278e77f68be5910423250fa4d
#             expected: "Mr. Quilter is the apostle of the middle classes and we are glad to welcome his gospel."
#   facv1.f32  342,528 bytes  5.35 s  hezarai/common-voice-13-fa default/test/1 (Mozilla Common Voice)
#             SHA-256 4c55e2128b73ff78d1feab3d0f8a57d9263e508625abced029979d5350419ab2
#             expected: "انعکاس مثبت دهید و اعتبار ببخشید"
# Both source recordings are public datasets; the repository keeps only this metadata. If a small
# clip is later committed, copy the attribution and license rows into NOTICE.md and licenses/.
#
# Environment:
#   TINYASR_MODELS  directory containing unpacked fa.tzf, en-ru-uk.tzf, silero_vad.onnx
#   TINYASR_CLIPS   directory containing enls0.f32 and facv1.f32 (default: voice/tests/clips)
#   TINYASR_LIVE=1  also run live 40 ms push mode on the English clip
#   RUST_TOOLCHAIN  rust toolchain to use (default 1.101.0)
set -euo pipefail
umask 022

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_TOOLCHAIN="${RUST_TOOLCHAIN:-1.101.0}"
BUILD="$ROOT/build/voice-host"
TARGET_DIR="$ROOT/build/voice-host-target"
CLIPS="${TINYASR_CLIPS:-$ROOT/voice/tests/clips}"
MODELS="${TINYASR_MODELS:-}"
die() { printf 'error: %s\n' "$*" >&2; exit 1; }
info() { printf 'voice-host: %s\n' "$*"; }

FA_SHA=a80a02ad9ebf8d07b44ab748f7117a76406dab060b4db24d919095e4aab18d8e
EN_SHA=78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69
VAD_SHA=f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31

RUSTUP="${RUSTUP:-}"
if [[ -z "$RUSTUP" ]]; then
    for candidate in "$(command -v rustup || true)" "$HOME/.cargo/bin/rustup"; do
        if [[ -n "$candidate" && -x "$candidate" ]]; then RUSTUP="$candidate"; break; fi
    done
fi
CARGO_BIN="${CARGO:-$(command -v cargo || true)}"
HAVE_CARGO=0
if [[ -n "$RUSTUP" && -x "$RUSTUP" ]] && "$RUSTUP" run "$RUST_TOOLCHAIN" cargo --version >/dev/null 2>&1; then
    HAVE_CARGO=1
elif [[ -n "$CARGO_BIN" ]]; then
    have="$("$CARGO_BIN" --version 2>/dev/null || true)"
    if [[ "$have" == *"$RUST_TOOLCHAIN"* ]]; then HAVE_CARGO=1; fi
fi

if [[ "$HAVE_CARGO" == 0 ]]; then
    info "Rust $RUST_TOOLCHAIN not installed; skipping host build (set TINYASR_MODELS is ignored without a toolchain)"
    exit 0
fi

run_cargo() {
    if [[ -n "$RUSTUP" && -x "$RUSTUP" ]] && "$RUSTUP" run "$RUST_TOOLCHAIN" cargo --version >/dev/null 2>&1; then
        "$RUSTUP" run "$RUST_TOOLCHAIN" cargo "$@"
    else
        "$CARGO_BIN" "$@"
    fi
}

CC_HOST="${CC_HOST:-}"
if [[ -z "$CC_HOST" ]]; then
    for candidate in "$(command -v cc || true)" "$(command -v clang || true)" "$(command -v gcc || true)"; do
        if [[ -n "$candidate" ]]; then CC_HOST="$candidate"; break; fi
    done
fi
[[ -n "$CC_HOST" ]] || die "a host C compiler is required (set CC_HOST)"

mkdir -p "$BUILD" "$TARGET_DIR"
export LC_ALL=C
export TZ=UTC
export SOURCE_DATE_EPOCH=0
# Host staticlib output is only a test artifact; keep the target dir inside build/.
info "building host libtinyasr.a (Rust $RUST_TOOLCHAIN, offline, locked)"
run_cargo build --manifest-path "$ROOT/vendor/tinyasr/Cargo.toml" \
    --release --features c-api --offline --locked --target-dir "$TARGET_DIR"
HOST_LIB="$TARGET_DIR/release/libtinyasr.a"
[[ -f "$HOST_LIB" ]] || die "host libtinyasr.a was not produced"

info "compiling voice/tests/asr_cli.c"
"$CC_HOST" -O2 -std=gnu11 -I "$ROOT/vendor/tinyasr/include" \
    "$ROOT/voice/tests/asr_cli.c" "$HOST_LIB" -lm -ldl -lpthread -o "$BUILD/asr_cli"

if [[ -z "$MODELS" ]]; then
    info "built $BUILD/asr_cli; set TINYASR_MODELS to run the reference clips"
    exit 0
fi
[[ -d "$MODELS" ]] || die "TINYASR_MODELS is not a directory: $MODELS"
for spec in "fa.tzf:$FA_SHA" "en-ru-uk.tzf:$EN_SHA" "silero_vad.onnx:$VAD_SHA"; do
    name="${spec%%:*}"
    want="${spec#*:}"
    file="$MODELS/$name"
    [[ -f "$file" ]] || die "missing model: $file"
    got="$(sha256sum "$file" | cut -d' ' -f1)"
    [[ "$got" == "$want" ]] || die "SHA-256 mismatch for $name: expected $want, got $got"
done
info "model hashes verified"

if [[ ! -f "$CLIPS/enls0.f32" || ! -f "$CLIPS/facv1.f32" ]]; then
    info "reference clips not found in $CLIPS (set TINYASR_CLIPS); built CLI only"
    exit 0
fi
check_clip() {
    local file="$1" want="$2" got
    got="$(sha256sum "$file" | cut -d' ' -f1)"
    [[ "$got" == "$want" ]] || die "SHA-256 mismatch for $file: expected $want, got $got"
}
check_clip "$CLIPS/enls0.f32" 22d472b40f913206b6917115d136306be88df3b278e77f68be5910423250fa4d
check_clip "$CLIPS/facv1.f32" 4c55e2128b73ff78d1feab3d0f8a57d9263e508625abced029979d5350419ab2
info "reference clip hashes verified"

EN_OUT="$BUILD/enls0.txt"
FA_OUT="$BUILD/facv1.txt"
info "English reference: en-ru-uk.tzf lang=en file beam=1 threads=1"
"$BUILD/asr_cli" "$MODELS/en-ru-uk.tzf" "$MODELS/silero_vad.onnx" en file 1 1 "$CLIPS/enls0.f32" | tee "$EN_OUT"
grep -q 'Quilter' "$EN_OUT" || die "English reference did not contain Quilter"
grep -q 'apostle' "$EN_OUT" || die "English reference did not contain apostle"
grep -q 'gospel' "$EN_OUT" || die "English reference did not contain gospel"

info "Persian reference: fa.tzf lang=fa file beam=1 threads=1"
"$BUILD/asr_cli" "$MODELS/fa.tzf" "$MODELS/silero_vad.onnx" fa file 1 1 "$CLIPS/facv1.f32" | tee "$FA_OUT"
grep -q 'انعکاس' "$FA_OUT" || die "Persian reference did not contain انعکاس"
grep -q 'اعتبار' "$FA_OUT" || die "Persian reference did not contain اعتبار"
grep -q 'ببخشید' "$FA_OUT" || die "Persian reference did not contain ببخشید"

if [[ "${TINYASR_LIVE:-0}" == 1 ]]; then
    info "English reference live 40 ms push mode"
    "$BUILD/asr_cli" "$MODELS/en-ru-uk.tzf" "$MODELS/silero_vad.onnx" en live 1 1 "$CLIPS/enls0.f32" \
        | tee "$BUILD/enls0-live.txt"
fi
info "host voice test passed"
