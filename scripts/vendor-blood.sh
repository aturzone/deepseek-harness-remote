#!/usr/bin/env bash
# Refreshes vendor/blood from a Blood source checkout. Maintainers run it by
# hand; the build never does. Usage: scripts/vendor-blood.sh /path/to/blood
set -euo pipefail
src=${1:?usage: scripts/vendor-blood.sh /path/to/blood-checkout}
root=$(cd "$(dirname "$0")/.." && pwd)
dst=$root/vendor/blood
[ -f "$src/pkg/ui/android/AndroidApp.h" ] || { echo "$src is not a Blood checkout" >&2; exit 1; }

rm -rf "$dst"
mkdir -p "$dst/pkg"
for p in abi color gpu motion ui; do cp -r "$src/pkg/$p" "$dst/pkg/$p"; done

# Desktop, web and terminal parts of pkg/ui are not used by an Android app.
# mac/ui_types.h stays: the Android renderer includes it.
cd "$dst/pkg"
rm -rf ui/web ui/terminal ui/desktop ui/app ui/examples ui/win ui/ios/*.h ui/ios/*.m
find ui/mac -type f ! -name ui_types.h -delete
rm -rf ui/android/tests

# The Android host is compiled into the app library. Blood refuses native
# sources outside the app package, so these files live under app/ in the
# directory layout that pkg/ui/android/README.md prescribes.
app=$root/app
rm -rf "$app/android" "$app/mac"
mkdir -p "$app/android" "$app/mac"
mv ui/android/host ui/android/java ui/android/AndroidApp.h "$app/android/"
rm -rf "$app/android/host/test_stubs" "$app/android/host/shaders" "$app/android/host/vulkan_android_test.c"
cp ui/ui_host_abi.h ui/ui_host_abi_gen.h ui/ui_clips.h ui/ui_icons.h "$app/"
cp ui/mac/ui_types.h "$app/mac/"
find . -name '*_tests.blood' -delete
find . -type d \( -name tests -o -name export_tests \) -prune -exec rm -rf {} +
find . -name '*_test.c' -delete

# The tests are gone, so the dependencies only they need are dropped as well.
python3 - <<'PY'
import pathlib, re
for m in pathlib.Path('.').rglob('package.blood'):
    text = m.read_text()
    new = re.sub(r'\n    test_deps: \[(?:[^\[\]]|\[[^\]]*\])*\]', '', text)
    new = re.sub(r'\n    test_caps: \[[^\]]*\]', '', new)
    if new != text:
        m.write_text(new)
PY

chmod -R u+w "$dst" "$app/android" "$app/mac"
find "$dst" "$app/android" "$app/mac" "$app"/ui_*.h -type f -exec chmod 644 {} +
cp "$src/LICENSE" "$dst/LICENSE"
cp "$src/THIRD-PARTY-NOTICES.md" "$dst/THIRD-PARTY-NOTICES.md"
git -C "$src" rev-parse HEAD > "$dst/UPSTREAM-COMMIT"
echo "vendored $(cat "$dst/UPSTREAM-COMMIT") into $dst"
