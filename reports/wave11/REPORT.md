# Wave 11 report: frames start on the render thread, and the CPU tail of the transcript

2027-01-01. Branch `team/blood-improved3`, from `main` at `86ed5df`. Version stays `0.0.15`. The wave ran nothing on a phone: the phone P-5 runs used below are the wave 10 logs under `reports/wave10/phone/`. Gate and formula of P-5 are unchanged.

**خلاصه:** هدف ۱٪ در ۱۲۰ هرتز هنوز به دست نیامده و این کار آن را روی گوشی اثبات نکرده است. دو تغییر آمده: وصلهٔ ۸ که شروع فریم را از رشتهٔ رابط کاربری به `Choreographer` خود رشتهٔ رندر می‌برد (D-145)، و کوچک‌کردن پنجرهٔ ردیف‌های گفتگو در پشت سر و نمایه‌کردن جای ردیف‌ها (D-146). روی کامپیوتر، بازپخش همان فریم‌های ثبت‌شدهٔ گوشی از ۶٫۲–۷٫۰٪ به ۳٫۲–۴٫۲٪ می‌رسد. کفِ «چیزی برای نشان دادن نبود» در انتهای هر پرتاب ۰٫۵–۱٫۰۵٪ است و دنبالهٔ CPU و رندر متن هنوز باقی است. وصلهٔ اختیاری ۸ قبلی (D-144) در این مجموعه نیست.

## 1. Result

- **P-5 at 120 Hz is not ≤ 1% on the host's evidence and is not proved on a phone.** The two changes below are small, guarded and tested; they remove the main-thread start from the critical path and shorten the transcript CPU tail.
- **Patch 8** (`0008-android-view-start-frames-on-the-render-thread.patch`, D-145): normal frames start on the render thread's own `Choreographer`; the main thread only does its UI work after the frame.
- **Product D-146**: the D-138 transcript window keeps 640 dp ahead in the direction of scroll and 160 dp behind; row lookup in `settle_talk` uses a map built on rebuild and `strays` is O(1) when heights are known.
- On the real `BloodView` on a JVM with recorded phone frame costs, the three wave 10 patches 1–7 runs go from **6.19 / 5.94 / 7.03%** to **3.21 / 3.39 / 4.24%** over; this is a replay, not a forecast.
- What is left: the CPU tail (`blood` > 2 ms in 17–22% of frames, `host` > 2 ms in 2.3–2.9%), and the rests and finger misses that form a floor of 0.50–1.05% even if every frame were on time. The optional fling tail (D-144) remains the owner's decision and is not in this series.

## 2. What the wave 10 logs say

`reports/wave11/proof/analyze.py`, `ahead.py`, `floor.py`; full output in `reports/wave11/logs/analysis-1-7-120.txt` and `analysis-ahead-floor.txt`. Patches 1–7, 120 Hz, three runs of 1,604–1,612 scrolled frames:

| Run | over% | late own | late start | of it behind | of it free | missed | floor | ready >2 ms | blood >2/3 ms | host >2/3 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 102112 | 8.75 | 14 | 97 | 48 | 49 | 33 | 0.86% | 82 | 325 / 184 | 37 / 17 |
| 102230 | 8.79 | 18 | 94 | 55 | 39 | 32 | 1.05% | 87 | 284 / 158 | 46 / 26 |
| 102850 | 11.11 | 20 | 128 | 82 | 46 | 34 | 0.74% | 77 | 351 / 186 | 45 / 24 |

- **Own work is not the most common late cause, but it is the longest.** `own` (blood + host over a period) is 14–20 frames. Its median `blood` is 8.2–8.7 ms, `blood_cpu` 1.9–4.1 ms and `ready` 3.6–6.0 ms: part real work (window changes), part the render thread not getting a processor.
- **Late starts dominate.** `behind` (48–82) are frames whose vsync came while the previous frame was still being presented: `start` median 5.8–7.0 ms, mostly `main_us` 4.8–5.6 ms (that includes the previous frame's overhang). `free` late starts (39–49) have `start` median 4.4–4.8 ms with `main_us` 1.2–1.7 ms and `hand` 0.75–1.4 ms; even capping their start at 1.3 ms still leaves 10/49, 10/39, 10/46 late because their own `blood`+`host` is already 4–7 ms.
- **Waits are no longer the cause.** `held` is 109–173, `wait` median 0.33–0.46 ms, `gpu` ~16 µs and `display` ~95 µs (D-143 did that).
- **The CPU tail has two separate parts.**
  - `blood` > 2 ms in 284–351 frames and > 3 ms in 158–186. Host bench of `session_1000` shows every D-138 window change costs ~330–400 µs on the host against ~55–60 µs for a paint frame (about six times) and happens in 5/9/19/28/35 of 300 frames at 10/20/40/60/120 dp per frame. The phone's blood spikes match that shape. The probe does not record window changes directly, so the match on the phone is inferred; the host bench is the direct measurement.
  - `host` > 2 ms in 37–46 frames, of which only a fifth (10–20) also have `blood` > 2 ms. They sit on normal paint frames (`host` median 0.45 ms when `blood` ≤ 2 ms, 0.76–1.0 ms when `blood` > 2 ms). So the host tail is not the window rebuild; it is new visible text being rasterized through Android `Paint` and/or command recording on newly visible rows. The logs cannot say which yet.
- **Start on the render thread, replayed.** `ahead.py` on these runs gives `render` 4.27–5.29% and `render+1` 1.07–2.10%; with no waiting and start within 1.3 ms plus a floor of 0.5–1.05%, ≤1% would still be tight. Through the real `BloodView` JVM replay, the old view gives 6.19/5.94/7.03% and the new view + D-146 gives 3.21/3.39/4.24% (late 75/75/89 → 29/33/43; finger late 20/11/16 → 9/5/9; missed 27/23/27 → 24/23/27).
- **Floor.** Missed refreshes with nothing to show (finger 5–9, end of fling 6–12, between 0–1) give 0.74–1.05% in these runs; one run's floor already exceeds 1%. That is the optional fling-tail question (D-144), not this wave's series.

## 3. Changes

### D-145: frames start on the render thread (`vendor/patches/blood/0008-...patch`)

`BloodView` creates its own `Choreographer` on the `BloodView` `HandlerThread` and arms normal frame vsyncs there. The vsync callback runs on the render thread, executes the tick there and schedules the next frame without a main-thread callback or Handler hop. Frame state, the `FrameBacklog`, wake timers and the request counter belong to the render thread. A request from the main thread bumps an `AtomicLong` that the next vsync sees before its posted task runs, so boundary arrivals do not skip a refresh. Coalesced moves stay on the main thread and are flushed on main before the tick when one is waiting, preserving `flushMove → handleTouch → tick` order. Main keeps Activity/Surface lifecycle, input collection, editor sync, rate voting, accessibility and IME animation callbacks; IME animation/step frames keep the main-thread `Choreographer` ordering and editor-state frames use the main clock as well. Pre-arming the next vsync before the work lets a refresh that passes during a slow frame be caught; `FrameBacklog.skip` still applies to catch-up frames. Pixels are not touched.

Proof: upstream C tests unchanged and green; `tools/check` (Java compile, 608 Blood, 275 component, 82 app frames) passes; the real view on the JVM matches the old view frame-for-frame on a synthetic fling (163 frames, same pages, `[0, 2, 163, 2]`), passes idle/hide/show/detach checks (`Lifecycle`), and replays the recorded runs as above. Not proved: the phone, the real Adreno/API 33 swapchain path, IME animation callbacks on Android, TalkBack. IME ordering is preserved by construction (main-thread clock + post after `doFrame`) but has not run on Android here.

### D-146: transcript window and settling (`core/`)

- `TALK_AHEAD` stays 640 dp in the leading direction; new `TALK_BEHIND` 160 dp trailing; `Talk.aim` chooses per-side room from which edge needs rows and keeps the 64 dp hysteresis. Host `session_1000` bench over three runs: nodes 138–171 → 114–143, paint median 55–66 → 51–61 µs, window-change median 330–406 → 300–349 µs, window changes unchanged. A trailing 96 dp failed the whole-vs-windowed picture test after an out-of-sight row grew; 160 passes all 82 app tests.
- `Talk.take` records each row id's index in a `Map` and counts unmeasured non-loose rows; `settle_talk` looks a declared node up in O(1) instead of scanning up to 1,000 rows for every non-row child; `Talk.strays` returns 0 immediately when `unmeasured == 0`. No pixels or screen behavior change (the existing picture comparisons pass).
- Rejected after host measurements: a wider ahead margin (more nodes and higher median paint than the refill saving), row memos (declaration building is a small part of a window-change frame), and optional D-144 (owner decision, not in series).

## 4. Checks

| | Result |
| --- | --- |
| `tools/check guards` | Passed (14 guards and self-tests, 93 measure self-tests, probe self-test) |
| `tools/check fast` | Passed: debug build, 159 Java, 608 Blood, 275 component, 82 app frames, SQL 66 statements |
| `tools/check` | Passed; APK inspection ok for debug and release; **image goldens NOT RUN** (no renderer tools on this host) |
| `tools/guard/_apk.py sample` | ok (checked separately; full check inspects debug and release) |
| `tools/build sample`, `release` | Passed. sample 5,543,310 bytes `b8a1fc3a...`; release 5,416,334 bytes `28912f5b...` (P-9 ≤ 6,000,000) |
| Probe | `tools/measure/build session_1000` passed; `openhub-0.0.15-session_1000-probe-patches1-8.apk` 5,547,406 bytes `5c0daa65...`; holds the new view code (dex markers checked in `logs/apk-inspection.txt`) and all shaders/classes of patches 1–8 |
| Upstream Blood tests | `vulkan_android_test.c` on the upstream test tree with patches 1–8: clang `-Werror` renderer/text/fill/pace/ground/ground-tri/solid/scene ok; gcc `-fsanitize=address,undefined -O1` and `-fsanitize=undefined` ok (with `-Wno-error=type-limits` for two pre-existing upstream `(size_t)cap > SIZE_MAX / sizeof` warnings) |
| Upstream JVM | `FrameBacklogTest` ok |
| View JVM harness | synthetic fling matches old view; Lifecycle idle/hide/show/detach ok; 3 recorded replays as above |
| Phone | **Not run.** |

## 5. Proved on the host, and not proved

| Proved | How |
| --- | --- |
| The new view starts normal frames on the render thread and keeps event/cadence behavior in virtual time | Real `BloodView` JVM harness: Fling frame-for-frame equal, Lifecycle idle queues empty, hide/show/detach, problems 0 |
| Recorded phone costs replay to about half the over% with the new view | Replay through real view on 3 wave 10 logs |
| D-146 makes paint and window-change frames cheaper and shorter on host | `session_1000` bench; 82 app tests including whole-vs-windowed pictures |
| Everything ships and guards know patch 8 | `tools/check`, builds, APK inspection, `inapk.py` |

| **Not proved** | |
| --- | --- |
| P-5 on the phone, at 120 or 60 Hz, with these changes | Needs `reports/wave11/measure` probe (PHONE.md) |
| IME/editor frame callback paths on Android, rotation, TalkBack | Needs phone |
| Why the remaining host tail spikes occur (text rasterization vs Vulkan command recording) | Logs cannot separate; needs a probe field or profiling |
| Pixels on the Adreno; 120 Hz ≤ 1% reachable without fling-tail/motion change | Floor 0.74–1.05% before CPU tail |

## 6. Commits, files, next step

- `e6b0b8e` patch 8, pin, D-145.
- `07c3862` D-146 core window/settling and docs.
- next: reports, proof and logs of this wave.

Deliverables: this file, `PHONE.md`, `ISSUE-NOTES.md`, `measure/` (two probes and `SHA256SUMS`), `apk/` (sample, release, `SHA256SUMS`), `patches/` (series 1–8), `proof/` (analysis, replays, JVM harness, host bench, README), `logs/` (checks, builds, APK inspection, upstream tests, simulations, analysis, bench). `vendor/blood` is untouched (tree pin verified); `main` of this copy is still `86ed5df`.

**Next step:** run the phone P-5 on `patches1-8` against the included wave 10 `patches1-7` probe at 120 Hz and 60 Hz (`PHONE.md`), and if 120 Hz is still above 1%, use the `main_us`/`ready_us`/`wait_us`/`host` split to decide between (a) the remaining Blood host CPU tail (a probe with text-prep versus command-recording time settles whether `host` spikes are rasterization) and (b) the owner's fling-tail choice (D-144), without which the measured floor alone can exceed 1% on a warm run.
