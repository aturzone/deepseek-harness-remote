# Image goldens

There are none yet, and nothing here has been rendered. `tools/check` prints that on every run and fails if an image is added without a comparison.

**What is missing.** Blood's off-screen renderer on Linux is C code in `vendor/blood/pkg/ui/linux/`. It needs, on the host:

- `clang` 19 or later
- `wgpu-native` 29
- development files of FreeType, HarfBuzz and Fontconfig

The host has Mesa's software Vulkan driver (lavapipe) and Xvfb, but not these. The `clang` of the Android NDK builds only for Android here.

**What runs instead.** `tools/check golden` lays out every component off-screen under Blood's VM (`core/test/ui/component_tests.blood`) in light, dark, RTL, 200% text, reduced motion and custom accents. It checks sizes, places, messages, warnings, and that two runs give the same frame. Text has fixed widths there, not those of Vazirmatn, and nothing is painted.

**Still not proven by any test:** how a component looks, clean edges of the notch, real line breaks, and the shaping of Persian text.

**When the renderer is available:**

1. Pin its tools in `tools/toolchain.toml`.
2. Render the sets of [M0-EXECUTION](../../docs/plans/M0-EXECUTION.md) §9 with the bundled fonts on the software driver, twice, and require equal images.
3. Put the images here after a person has looked at each one. New output goes to `_actual/`, which is not tracked.
4. Replace the message in `check_goldens` of `tools/check` by the comparison (TESTING §4).
