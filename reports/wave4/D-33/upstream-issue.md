<!-- DRAFT, not posted. Replaces reports/S-6/upstream-issue.md. Post it after the phone run: fill in the table "On the phone",
or delete the table and keep the sentence that says it was not run. Issues only, never a pull request. -->

# Android/Vulkan: every filled box runs the whole quad.frag, and two screens of fill take a full 35 ms on Adreno 618

## Summary

On an Adreno 618 a scrolling list with about ten filled cards on a filled ground presents every 36 ms. With the cards' fill removed it keeps 60 frames per second. The CPU needs 2–3 ms.

`vk_record_frame` binds one pipeline for boxes, triangles, images and strokes. A plain opaque fill therefore runs `quad.frag`, whose main path does the clip, the corner distance, the border test, the shadow test and a `discard`, with ten interpolants and a storage buffer. Ground plus cards cover the screen about twice.

## What supports it

- From our earlier runs: the time from submit to the fence is 35.5 ms (median) with ground and cards, the same as the frame interval (35.9 ms). With the ground alone it is at most 16.3 ms, which includes the wait for the image. So the GPU sets the pace.
- The pace is the same at 60 and at 120 Hz, with 3 and with 4 images, with squircles, circles and square corners, and with either blending mode. All of these keep the shader and the area.
- On a desktop GPU where fragment cost dominates (Intel UHD, Raptor Lake-S) we ran your SPIR-V on the same scene off screen, 1080 × 2400, fastest of 200 frames: 3.4 ms with `quad.frag`, 1.9 ms with a shader for plain fills. Every pixel was equal, also on NVIDIA and llvmpipe. On the NVIDIA card there was no difference in time.

**Not proven:** that the shader is the whole reason on the Adreno. GPU clock and bandwidth were not measured.

## On the phone

Xiaomi 2209116AG, Android 13, Adreno 618, battery 100% plugged, 44.2–45.3 °C, saver off, thermal 0. Six flings forward and reverse for each variant; S-6b APK, logs `s6b-60.json` / `s6b-120.json`. The first run labelled 120 was actually 60 Hz and was discarded; the 120 Hz run confirmed `hz = 120.00001`.

**60 Hz** (median frame interval / median GPU µs / missed %):

| Variant | Interval µs | GPU µs | Missed % |
| --- | ---: | ---: | ---: |
| As it is (box ground, box cards) | 32,531 | 30,049 | 50.18 |
| Ground as a triangle (`View.tri`) | 20,313 | 18,390 | 2.71 |
| Ground and cards as triangles | 16,676 | 8,757 | 0.98 |
| The patch below | 16,699 | 9,197 | 1.01 |
| Ground triangle, no cards | 16,651 | 4,067 | 1.32 |
| Box ground, no cards | 16,623 | 12,347 | 0.39 |

**120 Hz**:

| Variant | Interval µs | GPU µs | Missed % |
| --- | ---: | ---: | ---: |
| As it is | 32,545 | 30,053 | 75.03 |
| Ground as a triangle | 20,246 | 18,417 | 57.56 |
| Ground and cards as triangles | 9,539 | 7,310 | 22.25 |
| The patch below | 9,233 | 7,658 | 7.17 |
| Ground triangle, no cards | 8,408 | 4,046 | 6.90 |
| Box ground, no cards | 13,908 | 12,342 | 49.63 |

The filled area drives the GPU time, and the patch removes most of it at both rates (30 → 7.7–9.2 ms). At 120 Hz even the no-cards ground-triangle variant misses 6.9% (median interval 8.408 ms against 8.333 ms, `wait_us` 4.96 ms), so a further floor remains beyond the shader on this phone. Upstream issue posted by the owner; issue/patch draft only.

## Suggested change

`0001-android-vulkan-short-shader-for-plain-fills.patch`, against `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd`:

- `shaders/quad_fill.frag`: `quad.frag` with only the clip and the corner distance. No storage buffer, no `discard`.
- One bit for each quad says whether it is only a fill (no border, shadow, gradient or glow). `vk_record_frame` cuts a band into runs of equal quads, so the order stays.
- If the second pipeline cannot be made, the general one draws everything as before.
- `vulkan_android_test.c` has a case for the runs, and its counts of shader modules and pipelines are raised by the new pipeline. Renderer and text tests pass, with address and undefined-behaviour sanitizers for the renderer.

## Questions

1. Would you take a second pipeline like this, or do you prefer specialization constants?
2. Is waiting on `images_in_flight[img_idx]` for the most recently submitted frame meant? With 3 images it keeps CPU and GPU from overlapping.
