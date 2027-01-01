# Android/Vulkan: the GPU stands still between frames, and plain fills run the whole quad.frag

Commit `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd`. Xiaomi 2209116AG, Android 13, Adreno 618, 1080 × 2400, 3 swapchain images.

A scrolling list with about ten filled cards on a filled ground needs 32.5 ms for a frame. We found three separate costs. Each has its own patch; they apply in order. Data, phone CSVs and the three patches: https://gist.github.com/aturzone/30b482306db95164f4b7ffa1153e6538

## 1. With 3 images every frame waits for the frame before it

`blood_vk_present` waits for `images_in_flight[img_idx]`. That array holds fences, and there are only two, one for each slot. With 3 images in turn, the image of frame N was last used by frame N−3. Its fence is that of the *other* slot, which was reset since and now belongs to frame N−1. So the CPU waits until frame N−1 has finished, and only then records and submits frame N. With 2 or 4 images the fence is the frame's own, and the wait is skipped.

- A new test in `vulkan_android_test.c` shows it with stubs: 3 images in turn, and each frame waits for the fence of the frame before.
- On the phone, in every case where the GPU sets the pace, the interval is the GPU time **plus 1.6 to 2.5 ms**:

| 120 Hz, median µs | GPU | Interval | Difference |
| --- | ---: | ---: | ---: |
| Box ground, box cards | 30,053 | 32,545 | 2,492 |
| Triangle ground, box cards | 18,417 | 20,246 | 1,829 |
| All triangles | 7,310 | 9,539 | 2,229 |
| Short shader (patch 1) | 7,658 | 9,233 | 1,575 |
| Box ground, no cards | 12,342 | 13,908 | 1,566 |

A refresh at 120 Hz lasts 8,333 µs. Two of these have a GPU time below that and still do not keep up.

**Patch 2** keeps the number of the frame that last used each image. Its own slot has just been waited for, so everything up to two frames ago is done, and only an image of frame N−1 needs the wait. We found nothing else that leans on the extra wait: vertex, staging and descriptor data are per slot, the atlas has barriers, cards have `card_wait_other_frame`, and with 4 images the wait never happens today.

## 2. Plain fills run the whole `quad.frag`

One pipeline draws boxes, triangles, images and strokes. An opaque fill pays for the border and shadow tests, a storage buffer and a `discard`. **Patch 1** adds a short shader for quads that are only a fill. GPU time on the phone: 30.1 → 7.7 ms. Equal pixels on Intel, NVIDIA and llvmpipe.

## 3. The ground is drawn and not cleared

The render pass already clears, always to black. Then a box of the size of the screen covers it. **Patch 3** uses the colour of that box as the clear colour when it is the first quad, opaque, without corners or a clip, and the target does the sRGB conversion. Fastest of 30 frames off screen, patch 1 alone against patches 1 and 3: Intel 2.28 → 1.52 ms, NVIDIA 2.07 → 1.30 ms, llvmpipe 3.65 → 2.11 ms. Pixels are equal there, for all 256 greys too. On the Adreno 618 (S-6c, 2027-01-01) it ran and `cleared_pct` was 100%: GPU time fell 7.66 → 6.25 ms at 120 Hz and 9.19 → 6.39 ms at 60 Hz. Strict `over%` did not improve at 120 Hz (6.41 → 6.69), and because our app draws its ground as a triangle (D-127), patch 3 does not act in the product.

## S-6c on the phone (2027-01-01)

Xiaomi 2209116AG, Android 13, Adreno 618. Valid 120 Hz (`hz=120.00001`) and 60 Hz (`hz=60.000004`) runs, 12 ways each; battery 100% on cable, 43.0–43.9 °C, thermal 0, rate_changes 0. Medians µs; `lost%` from vsync times, `shown%` from display times. `over%` is P-5's late-or-missed share: a frame is late when `end − vsync − all five waits` exceeds one refresh period; missed refreshes between consecutive frames are added, denominator frames + missed.

| Way | Ground / cards / host | 120 Hz lost% / shown% / over% | 120 Hz GPU / wait-image | 60 Hz lost% / over% | 60 Hz GPU |
| --- | --- | --- | --- | --- | --- |
| a | triangle / box / as-is (today's product) | 59.35 / 59.43 / 78.24 | 18,420 / 15,687 | 21.35 / 34.38 | 18,447 |
| b | triangle / box / patch 2 | 58.08 / 58.11 / 79.34 | 18,483 / 0 | 16.40 / 35.70 | 18,449 |
| c | box / box / patch 1 | 10.84 / 11.02 / 34.15 | 7,659 / 5,611 | 0.00 / 0.00 | 9,189 |
| d | box / box / patches 1+2 | **0.50 / 0.64 / 6.41** | 7,663 / 0 | 0.00 / 0.00 | 9,186 |
| e | clear colour / box / patches 1+2+3 | **0.85 / 1.41 / 6.69** | 6,249 / 0 | 0.00 / 0.00 | 6,394 |
| h | triangle / none / as-is | 0.57 / 1.19 / 4.93 | 4,040 / 1,178 | 0.00 / 0.00 | 4,057 |
| i | triangle / none / patch 2 | 0.29 / 0.50 / 1.14 | 4,043 / 0 | 0.00 / 0.00 | 4,042 |
| l | triangle / none / 4 images mailbox | 0.00 / 4.49 / 0.21 | 4,035 / 0 | 0.00 / 0.00 | 4,048 |

`e` reported `cleared_pct = 100.0`; all other ways 0.0. Way **a** uses the triangle ground (D-127) while **d** uses a box ground, so 59.35 → 0.50 is not a patch-only comparison; **c → d** (10.84 → 0.50) isolates patch 2. Patch 2 removes `wait_image_us` (15.7 ms → 0); with patch 1 it cuts lost refreshes from 59.35% to 0.50% at 120 Hz, and at 60 Hz patch 1 alone already gives 0% lost / 0% over. Patch 3 acts on the phone (cleared 100%) and cuts GPU 7.66 → 6.25 ms. **Still open:** strict P-5 `over%` at 120 Hz is 6.4–6.7% (and 1.14% even without cards with patch 2); the mailbox way shows frames late (4.49%).

## What is not proven

- Why strict `over%` at 120 Hz stays 6.4–6.7% after patches 1+2+3, while lost refreshes are 0.5–0.85%; and the 1.14% no-cards floor with patch 2.
- The phone was on a cable, at 43–44 °C, without throttling; S-6c ran in one session per rate.
- The host renderer tests pass, with address/UB sanitizers; patch 3 off-screen pixel equality was tested on Intel, NVIDIA and llvmpipe, not other drivers.

## Tests

Renderer and text tests pass, the renderer also with address and undefined-behaviour sanitizers. New cases: `fill` (order of runs), `pace` (2, 3 and 4 images, and the same image twice), `ground` (one case that clears, ten that must not).

## Questions

1. Is a wait for frame N−1 meant, for latency? Then a wait that leaves the GPU one frame of work would do the same without the gap.
2. Would you take the second pipeline, or do you prefer specialization constants?
3. After patches 1+2+3, why does strict `over%` at 120 Hz stay 6.4–6.7% (and 1.14% with no cards and patch 2) when lost refreshes are 0.5–0.85%? Is that late-start tail expected, or is something still waiting on the previous frame or the display?
