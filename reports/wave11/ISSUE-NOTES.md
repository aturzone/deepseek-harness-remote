# Wave 11: notes for GitHub issues

**Nothing was posted.** The owner or the lead decides.

| Issue | Text | State |
| --- | --- | --- |
| #22 Engine, D-33 | Wave 10 logs at 120 Hz with patches 1–7: late frames are mostly late starts (94–128), split behind the previous frame (48–82) and free (39–49); own work is only 14–20. `main_us` (main thread start) was 1.05–1.08 ms median and 3.2–4.5 ms p95, and the Handler hop ~0.6 ms. Patch 8 (D-145) moves normal frame starts onto the render thread's own `Choreographer`; product D-146 narrows the trailing transcript window to 160 dp and indexes row settling. Host-only proof: replay of the recorded runs through the real view goes from 6.19/5.94/7.03% to 3.21/3.39/4.24% over; 82 app tests, `tools/check`, sample/release and probe APKs pass. Phone probe ready (`reports/wave11/measure`, `PHONE.md`) | Open: phone P-5, then CPU tail / fling rests |
| #22 / upstream #14387, wave 8–10 data | Patch 7 works on the phone: 4 images, `held` 1059–1112 → 109–173, `display_us` 2.6–3.0 ms → 95 µs, 120 Hz over 13.9–14.3% → **8.75/8.79/11.11%** (60 Hz 0.12%, pass). Patch 6's gain is unclear (1–5+7 8.11% in one run). | In the issue draft below |
| New: host CPU tail at 120 Hz | Even after patch 8 + D-146, host replay leaves **3.2–4.2%** (plus 0.7–1.1% floor from fling rests/finger). `blood` >2/3 ms in 284–351/158–186 frames (D-138 window changes; host bench ~6× a paint frame) and `host` >2 ms in 37–46 frames (mostly paint frames with `blood` ≤2 ms — new visible text rasterization through Android `Paint` and/or Vulkan command recording). The current probe cannot separate those two host parts. Next probe: time `blood_vk_text_prepare` vs `vk_record_frame`/submit in the present | Proposed |
| New: product D-146 | Trailing transcript margin 160 dp, indexed settle lookup and O(1) `strays` when known. Host `session_1000`: nodes 138–171 → 114–143, paint median 55–66 → 51–61 µs, window-change median 330–406 → 300–349 µs; all 82 app tests green. Not on a phone | Proposed |
| Optional D-144 fling tail | Still the owner's decision; not in this series. The measured floor (0.74–1.05% before CPU tail) shows it will matter for ≤1% on warm runs. Ready on the earlier optional branch | Needs the owner |

## Upstream: draft addition for anomalyco/blood#14387

To go after the earlier draft, which was not posted either.

> **Wave 10 device result.** Patch 7 (four images) helped on the device: at 120 Hz, with patches 1–7, over% (frames with work over one refresh + missed refreshes / all) fell from 13.89/14.32% with 3 images to 8.75/8.79/11.11% with 4, and `held` (frames blocked >1/5 refresh in Vulkan) fell from ~1059–1112 to 109–173. 60 Hz passes at 0.12%. So the display/image wait was real and largely removed.
>
> **What is left on the device** is not the GPU wait: waits median 0.33–0.46 ms, GPU wait ~16 µs; it is CPU and start latency. `start` (vsync → Blood tick) is 1.9–2.0 ms median, of which 1.05–1.08 ms was the main thread's `Choreographer` callback and the rest a `Handler` hop to the render thread; `blood` work p95 3.8–4.1 ms (window changes on our side), `host` p95 1.3–1.4 ms with occasional 2–7 ms CPU spikes on paint frames when new text becomes visible.
>
> **Patch 8** in our series (D-145) gives the view's render thread its own `Choreographer` and starts normal frames there; the main thread only runs UI updates after present. It also pre-arms the next vsync before the frame work so a missed refresh is caught, and leaves IME animation frames on the main clock. Pixels unchanged. We have no device run of it yet; on a JVM harness with recorded device frame costs the same runs replay to 3.2–4.2% instead of 6.2–7.0%. We are happy to send the patch to the issue if useful.

## Upstream: possible separate question

> On Android, `vk_prepare_text` / `blood_android_text_rasterize_locale` is called from `present` when a new visible text run appears (Android `Paint` + `Canvas.drawText` + `Bitmap.getPixels`). On the device, frames with `host` >2 ms (37–46 of ~1,600) mostly have normal `blood` time (≤2 ms); before proposing a change we want to know whether you see the same tail from text rasterization or from Vulkan command recording/submit.
