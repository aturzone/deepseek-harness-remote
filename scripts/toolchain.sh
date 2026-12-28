# Sourced by the other scripts: finds Blood, the Android SDK and the NDK. Sets BLOOD, SDK, NDK, PLATFORM and
# TOOLS, and exports ANDROID_NDK_HOME. Needs ROOT and die() from the caller.
BLOOD_VERSION=0.0.25

# Print the first argument that names an existing directory.
first_dir() { local dir; for dir in "$@"; do [[ -n "$dir" && -d "$dir" ]] && { printf '%s' "$dir"; return; }; done; return 0; }

BLOOD="${BLOOD:-$(command -v blood || true)}"
[[ -n "$BLOOD" ]] || BLOOD="$HOME/.blood/bin/blood"
[[ -x "$BLOOD" ]] || die "Blood $BLOOD_VERSION is missing; install it or set BLOOD to its executable"
"$BLOOD" --version | grep -qF "$BLOOD_VERSION" || die "this project needs Blood $BLOOD_VERSION, found: $("$BLOOD" --version | head -1)"

SDK="$(first_dir "${ANDROID_SDK_ROOT:-}" "${ANDROID_HOME:-}" "$ROOT/../deepseek-harness/.tools/android-sdk" \
  "$HOME/Android/Sdk" /usr/local/lib/android/sdk)"
[[ -n "$SDK" ]] || die "the Android SDK is missing; set ANDROID_SDK_ROOT"
NDK="$(first_dir "${ANDROID_NDK_HOME:-}" "$SDK/ndk/28.2.13676358" "$SDK/ndk/android-ndk-r28c")"
[[ -n "$NDK" ]] || die "NDK r28c is missing in $SDK/ndk; install ndk;28.2.13676358 or set ANDROID_NDK_HOME"
grep -q '^Pkg.Revision = 28\.' "$NDK/source.properties" || die "NDK r28c is needed, but ANDROID_NDK_HOME is another version: $NDK"
export ANDROID_NDK_HOME="$NDK"
PLATFORM="$SDK/platforms/android-35"
TOOLS="$SDK/build-tools/35.0.0"
