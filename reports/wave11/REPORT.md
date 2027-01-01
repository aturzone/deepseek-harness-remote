# Wave 11 report: frames start on the render thread, and the CPU tail of the transcript

2027-01-01. Branch `team/blood-improved3`, from `main` at `86ed5df`. Version stays `0.0.15`. The wave 10 phone logs are under `reports/wave10/phone/`; the wave 11 phone logs from the lead are under `/home/atur/Workspace/openhub-teams/reports/wave11/phone/`. Gate and formula of P-5 are unchanged.

**خلاصه:** هدف ۱٪ در ۱۲۰ هرتز هنوز به دست نیامده است. وصلهٔ ۸ اکنون فریم‌ها را روی `Choreographer` خود رشتهٔ رندر شروع می‌کند (D-145)، و پنجرهٔ پشت ردیف‌های گفتگو به ۱۶۰ dp و نمایه‌کردن جای ردیف‌ها آمده است (D-146). اولین اجراهای گوشیِ وصلهٔ ۸ فریم‌های دیر را نصف کرد ولی به‌خاطر یک حلقهٔ `moveWaiting` در کشیدن انگشت، `missed` را دو برابر کرد و ۶۰ هرتز را ۳٫۵۴٪ کرد. این حلقه در همین موج اصلاح شد؛ آزمون کشیدن ۶۰ هرتز روی JVM دوباره مثل نمای قدیم هر رفرش را می‌کشد و پروب اصلاح‌شده (`patches1-8-fix`) آمادهٔ اجرای گوشی است. روی کامپیوتر، بازپخش همان فریم‌های ثبت‌شدهٔ گوشی از ۶٫۲–۷٫۰٪ به ۳٫۲–۴٫۲٪ می‌رسد. کفِ «چیزی برای نشان دادن نبود» در انتهای هر پرتاب ۰٫۵–۱٫۰۵٪ است و دنبالهٔ CPU و رندر متن هنوز باقی است. وصلهٔ اختیاری ۸ قبلی (D-144) در این مجموعه نیست.

## 1. Result

- **P-5 at 120 Hz is not ≤ 1% and the corrected probe has not yet been run on a phone.** Patch 8 and D-146 are small, guarded and tested; they remove the main-thread start from the critical path and shorten the transcript CPU tail.
- **Patch 8** (`0008-android-view-start-frames-on-the-render-thread.patch`, D-145): normal frames start on the render thread's own `Choreographer`; the main thread only does its UI work after the frame. After the wave 11 phone runs it now also claims a frame's request at the vsync, so a newer touch move waits for the next frame instead of making the deferred frame wait again (D-145 correction).
- **Product D-146**: the D-138 transcript window keeps 640 dp ahead in the direction of scroll and 160 dp behind; row lookup in `settle_talk` uses a map built on rebuild and `strays` is O(1) when heights are known.
- **Wave 11 phone runs (first probe, before the correction; provisional cable/warm):** patches 1–7 at 120 Hz gave over **5.09 / 10.29%** (late 53 / 126, missed 31 / 43). The first patches 1–8 gave over **7.69 / 8.15%** (late 51 / 54, missed **76 / 75**), and at 60 Hz over **3.54%** (late 0, missed 29) where patches 1–7 passed at 0.12–0.48%. The extra misses are mostly 2.0-period gaps during the drag: the main thread's `flushMove` cleared `moveWaiting`, a new MOVE set it again before the render thread started the deferred frame, and the deferred path tested `moveWaiting` again and deferred the same frame again. The fix makes the deferred continuation finish the frame it already claimed; newer moves keep a request for the next frame. `FrameBacklog.skip` (patch 6) is not the cause and is unchanged.
- On the real `BloodView` on a JVM with recorded phone frame costs, the three wave 10 patches 1–7 runs go from **6.19 / 5.94 / 7.03%** to **3.21 / 3.39 / 4.24%** over; this is a replay, not a forecast. The frame-for-frame fling trace is unchanged and the new 60 Hz synthetic drag passes (`[0, 0, 7, 0]`; the old patch 8 gave `[3, 3, 4, 3]`).
- What is left: the CPU tail (`blood` > 2 ms in 17–22% of frames, `host` > 2 ms in 2.3–2.9%), the rests and finger misses that form a floor of 0.50–1.05% even if every frame were on time, and the phone run of the corrected probe. The optional fling tail (D-144) remains the owner's decision and is not in this series.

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

## 2a. The wave 11 phone runs, and the drag correction

The lead ran the first wave 11 probe (`patches1-8`, SHA-256 `5c0daa65…`) against the wave 10 `patches1-7` probe (`6a88debd…`); logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and the parsed summary is `reports/wave11/logs/phone-analysis.txt`. Runs are provisional: on a cable, warm/unknown temperature.

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 1 | 120 | 5.09 | 53 | 31 | 1620 |
| `patches1-7-wave10` run 2 | 120 | 10.29 | 126 | 43 | 1600 |
| first `patches1-8` run 1 | 120 | 7.69 | 51 | 76 | 1576 |
| first `patches1-8` run 2 | 120 | 8.15 | 54 | 75 | 1508 |
| first `patches1-8` | 60 | 3.54 | 0 | 29 | 791 |

The wave 10 `patches1-7` 60 Hz runs passed at 0.12–0.48%. P-7 idle with the first `patches1-8` passed both on the session (0 frames in 10 s) and on Hub (0 frames in 14 s window / 10 s target). At 120 Hz the first patch 8 did cut late frames (51/54 against 53/126) and `start_us` median (1.39/1.48 ms against 1.67/1.97 ms), but `missed_vsyncs` rose from 31/43 to 76/75; at 60 Hz the view was not late at all (work 3.2 ms median, 7.3 ms p95) yet 29 refreshes had no frame.

Where the misses sit (`logs/phone-analysis.txt`, `proof/logs.py`):

- At 120 Hz, 48 of 76 and 57 of 75 missed refreshes are in the first 140 ms of each run (the 120 ms drag) against 8/14 for patches 1–7. Histograms of missed refreshes per gap: first patch 8 run 1 `{1: 57, 2: 8, 3: 1}`, run 2 `{1: 47, 2: 14}`; patches 1–7 `{1: 13, 2: 9}` / `{1: 33, 2: 5}`. Most gaps are one omitted refresh (2.0 periods).
- At 60 Hz all 29 missed refreshes are inside the 120 ms drags, 2–4 per fling, all 2.0-period gaps; frames after the drag are on time. The work of the frames around them is 3–7 ms, not late.
- Patch 6's `FrameBacklog.skip` matched at most 0–2 of the 75 missed frames when its rule's inputs were checked on the saved frames (1/2 for patches 1–7, 1/0 for first patches 1–8, 0 at 60 Hz). It was not the cause; no-patch-6 variant was therefore not built. The likely place was the second `if (moveWaiting) deferForMove` in `startFrameOnWorker`: a new MOVE event on the main thread sets `moveWaiting` again between the main thread's one `flushMove` and the render thread's continuation, so the same frame is deferred again and again (the user's diagnosis from the 120/60 Hz logs).

**Fix in patch 8.** A frame claims its request(s) when the vsync starts (`claimFrameRequest` updates `handledRequest = frameRequests.get()` and clears `pending`), so later requests are for the next frame. If a move is waiting, the render thread asks main to flush it once; the continuation runs `finishClaimedFrame` directly and does not test `moveWaiting` again. A newer MOVE that arrives after the flush keeps its own request (the next vsync draws it) instead of being swallowed by the current frame; `drawFrameOnWorker` no longer clears `pending` at its start. `flushMove → handleTouch → tick` order is unchanged, and the pre-arm/`FrameBacklog` check is unchanged. The same claim discipline covers `flushDeferredOnWorker`, `drawInsetsOnWorker` (claims up to the pre-flush request number) and the IME step paths.

Proof of the fix on the JVM harness (`reports/wave11/logs/view-sim.txt`, `reports/wave11/proof/view/sim/Drag.java`):

| 60 Hz drag, move every 1 ms, main/work wake 1 / 0.5 ms | frames | late / missed | frame refreshes (periods from first) |
| --- | ---: | --- | --- |
| patches 1–7 old view | 7 | 0 / 0 | 0, 1, 2, 3, 4, 5, 6 |
| first patch 8 (before fix) | 4 | 3 / 3 | 0, 1, 4, 6 |
| patch 8 with fix | 7 | 0 / 0 | 0, 1, 2, 3, 4, 5, 6 |

The old patch 8 fails the drag test (exit 1), the fixed one and the old view match (exit 0). The synthetic fling trace is frame-for-frame equal to the first patch 8 and the old view (`163` frames, `[0, 2, 163, 2]`), `Lifecycle` still passes (`327` frames, no problems), and the three recorded replays stay at 3.21 / 3.39 / 4.24%. The corrected probe `openhub-0.0.15-session_1000-probe-patches1-8-fix.apk` (5,547,406 bytes, SHA-256 `38aa23e87e67774843062c652684e05b812782393348de6196ac5e1a1f9d2830`) holds the fixed classes; the old probe is kept under its hash in `measure/`. **The fixed probe has not been run on a phone yet.**

## 3. Changes

### D-145: frames start on the render thread (`vendor/patches/blood/0008-...patch`)

`BloodView` creates its own `Choreographer` on the `BloodView` `HandlerThread` and arms normal frame vsyncs there. The vsync callback runs on the render thread, executes the tick there and schedules the next frame without a main-thread callback or Handler hop. Frame state, the `FrameBacklog`, wake timers and the request counter belong to the render thread. A request from the main thread bumps an `AtomicLong` that the next vsync sees before its posted task runs, so boundary arrivals do not skip a refresh. Coalesced moves stay on the main thread and are flushed on main before the tick when one is waiting, preserving `flushMove → handleTouch → tick` order. Main keeps Activity/Surface lifecycle, input collection, editor sync, rate voting, accessibility and IME animation callbacks; IME animation/step frames keep the main-thread `Choreographer` ordering and editor-state frames use the main clock as well. Pre-arming the next vsync before the work lets a refresh that passes during a slow frame be caught; `FrameBacklog.skip` still applies to catch-up frames. Pixels are not touched.

**Correction after the first phone runs:** a frame now claims its request at the vsync before waiting for a move, and the post-`flushMove` continuation finishes that claimed frame without testing `moveWaiting` again. Newer moves retain their request for the next frame. This fixes the doubled missed refreshes and the 60 Hz drag clusters described in §2a.

Proof: upstream C tests unchanged and green; `tools/check` (Java compile, 608 Blood, 275 component, 82 app frames) passes; the real view on the JVM matches the old view frame-for-frame on a synthetic fling (163 frames, same pages, `[0, 2, 163, 2]`), passes idle/hide/show/detach checks (`Lifecycle`), passes the 60 Hz drag regression (`Drag`: fixed 7 frames `[0, 0, 7, 0]` against old patch 8 4 frames `[3, 3, 4, 3]`), and replays the recorded runs as above. Not proved: the corrected build on the phone, the real Adreno/API 33 swapchain path, IME animation callbacks on Android, TalkBack. IME ordering is preserved by construction (main-thread clock + post after `doFrame`) but has not run on Android here.

### D-146: transcript window and settling (`core/`)

- `TALK_AHEAD` stays 640 dp in the leading direction; new `TALK_BEHIND` 160 dp trailing; `Talk.aim` chooses per-side room from which edge needs rows and keeps the 64 dp hysteresis. Host `session_1000` bench over three runs: nodes 138–171 → 114–143, paint median 55–66 → 51–61 µs, window-change median 330–406 → 300–349 µs, window changes unchanged. A trailing 96 dp failed the whole-vs-windowed picture test after an out-of-sight row grew; 160 passes all 82 app tests.
- `Talk.take` records each row id's index in a `Map` and counts unmeasured non-loose rows; `settle_talk` looks a declared node up in O(1) instead of scanning up to 1,000 rows for every non-row child; `Talk.strays` returns 0 immediately when `unmeasured == 0`. No pixels or screen behavior change (the existing picture comparisons pass).
- Rejected after host measurements: a wider ahead margin (more nodes and higher median paint than the refill saving), row memos (declaration building is a small part of a window-change frame), and optional D-144 (owner decision, not in series).

## 4. Checks

| | Result |
| --- | --- |
| `tools/check guards` | Passed (14 guards and self-tests, 93 measure self-tests, probe self-test) |
| `tools/check fast` | Passed: debug build, 159 Java, 608 Blood, 275 component, 82 app frames, SQL 66 statements; debug APK `98a89360…` |
| `tools/check` | Passed; APK inspection ok for debug and release; **image goldens NOT RUN** (no renderer tools on this host) |
| `tools/build sample`, `release` | Passed. sample 5,543,310 bytes `20fb7eca…`; release 5,416,334 bytes `590073a3…` (P-9 ≤ 6,000,000) |
| Probe | `tools/measure/build session_1000` passed; `openhub-0.0.15-session_1000-probe-patches1-8-fix.apk` 5,547,406 bytes `38aa23e8…`; old `...-patches1-8.apk` retained at `5c0daa65…`; baseline `...-patches1-7-wave10.apk` `6a88debd…`; dex markers checked in `logs/apk-inspection.txt` |
| Upstream Blood tests | `vulkan_android_test.c` on the upstream test tree with patches 1–8: clang `-Werror` renderer/text/fill/pace/ground/ground-tri/solid/scene ok; gcc `-fsanitize=address,undefined` and `-fsanitize=undefined` ok (with `-Wno-error=type-limits` for two pre-existing upstream `(size_t)cap > SIZE_MAX / sizeof` warnings) |
| Upstream JVM | `FrameBacklogTest` ok |
| View JVM harness | synthetic fling frame-for-frame equal; Lifecycle idle/hide/show/detach ok; 60 Hz drag fixed matches old view, old patch 8 fails; 3 recorded replays as above |
| Phone | First probe runs recorded in shared `reports/wave11/phone/` (P-5 fails at 120 Hz and 60 Hz, P-7 idle passes); corrected fix probe **not run yet**. |

## 5. Proved on the host, and not proved

| Proved | How |
| --- | --- |
| The old patch 8 regressed 60 Hz drags and doubled 120 Hz misses on the phone; the cause was the move deferral loop, not patch 6 | Saved wave 11 phone logs and analysis (`logs/phone-analysis.txt`) |
| The new drag continuation does not re-defer, and newer moves wait for the next frame | 60 Hz synthetic drag through the real view: old patch 8 `[3, 3, 4, 3]`, fixed `[0, 0, 7, 0]` |
| The new view starts normal frames on the render thread and keeps event/cadence behavior in virtual time | Real `BloodView` JVM harness: Fling frame-for-frame equal, Lifecycle idle queues empty, hide/show/detach, problems 0 |
| Recorded phone costs replay to about half the over% with the new view | Replay through real view on 3 wave 10 logs |
| D-146 makes paint and window-change frames cheaper and shorter on host | `session_1000` bench; 82 app tests including whole-vs-windowed pictures |
| Everything ships and guards know patch 8 | `tools/check`, builds, APK inspection, `inapk.py` |

| **Not proved** | |
| --- | --- |
| P-5 on the phone, at 120 or 60 Hz, with the corrected fix | Needs `reports/wave11/measure` probe `patches1-8-fix` (PHONE.md) |
| IME/editor frame callback paths on Android, rotation, TalkBack | Needs phone |
| Why the remaining host tail spikes occur (text rasterization vs Vulkan command recording) | Logs cannot separate; needs a probe field or profiling |
| Pixels on the Adreno; 120 Hz ≤ 1% reachable without fling-tail/motion change | Floor 0.74–1.05% before CPU tail |

## 6. Commits, files, next step

- `e6b0b8e` first patch 8, pin, D-145.
- `07c3862` D-146 core window/settling and docs.
- `4e047f7` report, phone plan, issue notes and proof.
- `824f6a3` host bench log.
- The correction commit on top updates patch 8, its pin/hash, D-142/D-145 notes, the Drag proof, reports and logs.

Deliverables: this file, `PHONE.md`, `ISSUE-NOTES.md`, `measure/` (baseline, old and fixed probes and `SHA256SUMS`), `apk/` (sample, release, `SHA256SUMS`), `patches/` (series 1–8), `proof/` (analysis, replays, JVM harness including `Drag.java`, host bench, README), `logs/` (checks, builds, APK inspection, upstream tests, simulations, phone analysis, analysis, bench). `vendor/blood` is untouched (tree pin verified); `main` of this copy is still `86ed5df`.

**Next step:** run the phone P-5 on `patches1-8-fix` against `patches1-7-wave10` at 120 Hz and 60 Hz (`PHONE.md`). At 60 Hz it should return to the baseline's ≤1% with misses gone; at 120 Hz it should restore missed from 75–76 toward the baseline's 31–43 while keeping late near 51–54. The phone result is still needed before judging patch 8; if 120 Hz remains above 1%, use the `main_us`/`ready_us`/`wait_us`/`host` split to decide between (a) the remaining Blood host CPU tail (a probe with text-prep versus command-recording time settles whether `host` spikes are rasterization) and (b) the owner's fling-tail choice (D-144), without which the measured floor alone can exceed 1% on a warm run.
