# Wave 11 report: frames start on the render thread, and the CPU tail of the transcript

2027-01-01. Branch `team/blood-improved3`, from `main` at `86ed5df`. Version stays `0.0.15`. The wave 10 phone logs are under `reports/wave10/phone/`; the wave 11 phone logs from the lead are under `/home/atur/Workspace/openhub-teams/reports/wave11/phone/`. Gate and formula of P-5 are unchanged.

**خلاصه:** هدف ۱٪ در ۱۲۰ هرتز هنوز به دست نیامده است. وصلهٔ ۸ فریم‌ها را روی `Choreographer` خود رشتهٔ رندر شروع می‌کند (D-145)، و پنجرهٔ پشت ردیف‌های گفتگو به ۱۶۰ dp و نمایه‌کردن جای ردیف‌ها آمده است (D-146). دو دور اجرای گوشی دو اشکال کشیدن انگشت را در وصلهٔ ۸ نشان داد: دور اول فریم‌های دیر را نصف کرد ولی `missed` را دو برابر کرد (۷۶/۷۵ در برابر ۳۱/۴۳) و ۶۰ هرتز را ۳٫۵۴٪ کرد؛ دور دوم با نخستین اصلاح هنوز هر دو رفرش یک فریم می‌انداخت (۱۲۰ هرتز `missed` ۸۵، ۶۰ هرتز ۲۶) چون `flushMove` تعویق‌شده حرکت‌های بعد از vsync را می‌بلعید و vsync بعدی با `pending=false` رها می‌شد. اصلاح دوم یک بافر `nextMove` برای حرکت‌های بعد از مرز flush می‌گیرد. آزمون JVM در ۶۰ و ۱۲۰ هرتز الآن مثل نمای قدیم هر رفرش را می‌کشد و idle صفر است؛ بازپخش‌ها ۳٫۲۱–۴٫۲۴٪ و Fling فریم‌به‌فریم یکسان است. پروب اصلاح‌شدهٔ `patches1-8-fix2` (و نوع `-noskip` برای آزمودن قاعدهٔ وصلهٔ ۶) آمادهٔ اجرای گوشی است. کفِ انتهای پرتاب ۰٫۵–۱٫۰۵٪ و دنبالهٔ CPU باقی است؛ وصلهٔ اختیاری ۸ قبلی (D-144) در مجموعه نیست.

## 1. Result

- **P-5 at 120 Hz is not ≤ 1% and the corrected probe has not yet been run on a phone.** Patch 8 and D-146 are small, guarded and tested; they remove the main-thread start from the critical path and shorten the transcript CPU tail.
- **Patch 8** (`0008-android-view-start-frames-on-the-render-thread.patch`, D-145): normal frames start on the render thread's own `Choreographer`; the main thread only does its UI work after the frame. After two phone rounds it now claims a frame's request at the vsync, finishes a deferred frame once after main's one `flushMove`, and keeps a `nextMove` buffer so MOVEs that arrive after the deferred flush boundary go to the next frame instead of being swallowed into the current frame.
- **Product D-146**: the D-138 transcript window keeps 640 dp ahead in the direction of scroll and 160 dp behind; row lookup in `settle_talk` uses a map built on rebuild and `strays` is O(1) when heights are known.
- **Wave 11 phone runs (two rounds, provisional cable/warm):**
  - Round 1, first `patches1-8` probe: at 120 Hz over **7.69 / 8.15%** with **late 51 / 54** (from baseline patches 1–7's 53 / 126) but **missed 76 / 75** (from 31 / 43); at 60 Hz **3.54%** over with late 0 and missed 29 where patches 1–7 passed at 0.12–0.48%. Cause: a new MOVE re-set `moveWaiting` between main's `flushMove` and the render continuation, so the same frame deferred again. First fix: claim the request at the vsync and finish the deferred frame without re-testing `moveWaiting`.
  - Round 2, first fix `patches1-8-fix`: still **11.73%** over at 120 Hz with late 104 and **missed 85** against the adjacent baseline's 11.54%, late 154, missed 35; at 60 Hz **3.39%** with late 2 and **missed 26**. The fix log had 71 gaps of 2 periods and 7 of 3; 50 of 85 missed refreshes were in the first 140 ms (the drag), 63 within 1 s after touch-down; frames after gaps had normal work 3–5 ms. Second cause: the deferred main flush swallowed MOVEs that arrived after the vsync, so they were rendered in the current frame with no request left; `drawFrameOnWorker` armed the next vsync only because `activeInput` was true with `pending=false`, and `onRenderVsync` returned at `if (!pending)` without re-arming. The next MOVE after the drop requested the following vsync, giving one frame every two refreshes. Second fix: `moveFlushPending` + `nextMove`; flush only the moves waiting at that vsync and promote newer moves to `latestMove` for the next frame; `flushMoves` flushes both in order for terminal events and insets.
  - Catch-up/`FrameBacklog.skip` was checked and is not the cause: only 3 of the 78 missed gaps in the fix log had a preceding frame over 5/3 of a period with wait over 1/5 of one (0 at 60 Hz). Patch 6 is unchanged; a diagnostic `patches1-8-fix2-noskip` probe with `FrameBacklog.skip()` returning false was built for the phone.
- On the real `BloodView` on a JVM with recorded phone frame costs, the three wave 10 patches 1–7 runs go from **6.19 / 5.94 / 7.03%** to **3.21 / 3.39 / 4.24%** over; this is a replay, not a forecast. The frame-for-frame fling trace and Lifecycle are unchanged. The new 60/120 Hz drags now match the old view exactly: 60 Hz base and fixed 6 frames every refresh vs old patch 8 / first fix 4 frames `[0, 3, 4, 3]`; 120 Hz base and fixed 13 frames vs 8 frames `[0, 6, 8, 6]`; idle stays 0.
- What is left: the phone run of `fix2`, the CPU tail (`blood` > 2 ms in 17–22% of frames, `host` > 2 ms in 2.3–2.9%), the rests and finger misses that form a floor of 0.50–1.05% even if every frame were on time, and the optional fling tail (D-144, owner decision, not in this series).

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

## 2a. Wave 11 phone round 1: 2-period gaps and the first drag fix

The first wave 11 probe (`patches1-8`, SHA-256 `5c0daa65…`) was run against the wave 10 `patches1-7` probe (`6a88debd…`); logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and parsed in `reports/wave11/logs/phone-analysis.txt`. Runs are provisional: on a cable, warm/unknown temperature.

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 1 | 120 | 5.09 | 53 | 31 | 1620 |
| `patches1-7-wave10` run 2 | 120 | 10.29 | 126 | 43 | 1600 |
| first `patches1-8` run 1 | 120 | 7.69 | 51 | 76 | 1576 |
| first `patches1-8` run 2 | 120 | 8.15 | 54 | 75 | 1508 |
| first `patches1-8` | 60 | 3.54 | 0 | 29 | 791 |

At 120 Hz the first patch 8 cut late frames (51/54 against 53/126) and `start_us` median (1.39/1.48 ms against 1.67/1.97 ms), but `missed_vsyncs` rose from 31/43 to 76/75; at 60 Hz the view was not late at all (work 3.2 ms median, 7.3 ms p95) yet 29 refreshes had no frame. P-7 idle passed both on the session and on Hub (0 frames in 10 s).

Where the misses sat: at 120 Hz, 48 of 76 and 57 of 75 missed refreshes were in the first 140 ms (the 120 ms drag) against 8/14 for patches 1–7; gap-miss histograms were `{1:57, 2:8, 3:1}` and `{1:47, 2:14}`, mostly one omitted refresh (2.0 periods). At 60 Hz all 29 missed refreshes were inside the 120 ms drags, 2–4 per fling, all 2.0-period gaps; frames after the drag were on time. Patch 6's `FrameBacklog.skip` matched at most 0–2 of the 75 missed frames when its inputs were checked on the saved frames, so it was not the cause.

**First fix (b04358e in patch 8).** A frame claims its request(s) at the vsync (`claimFrameRequest`), and the post-`flushMove` continuation finishes that claimed frame directly (`finishClaimedFrame`) instead of testing `moveWaiting` again; newer requests use the request counter. That removed the repeated deferral, but did not fix the phone's drag cadence because a second boundary problem remained.

## 2b. Wave 11 phone round 2: the deferred flush boundary and the `nextMove` fix

The first fix probe (`patches1-8-fix`, SHA-256 `38aa23e8…`) was paired with an adjacent baseline run:

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 3 (124652) | 120 | 11.54 | 154 | 35 | 1603 |
| first fix `patches1-8-fix` (124809) | 120 | 11.73 | 104 | **85** | 1526 |
| first fix `patches1-8-fix` | 60 | 3.39 | 2 | **26** | 799 |

The 120 Hz fix log had 78 gaps: 71 of 2 periods and 7 of 3; 50 of 85 missed were in the first 140 ms after touch-down (63 within 1 s). Many gap frames had normal work 3–5 ms while preceding frames had work 9–17 ms; `interval_us` p95 was 16.6 ms against 8.4 ms baseline. At 60 Hz the first drag frames were at +21.8 ms (flags 2), +38.5 ms (flags 1), then +71.8, +105.1, +138.5 ms — every second refresh during the drag, then normal after lift.

**Why.** The render thread claims the vsync, sees `moveWaiting`, sets `moveFlushPending`, and posts `deferForMove` to main. A MOVE that arrives on main before that task runs sees an existing `latestMove` and merges into it; the deferred `flushMove()` then sends it into the current frame, leaving no request for the next frame. At the end of `drawFrameOnWorker`, `wantsMore` is false (the tick reply does not ask for a frame during the drag) but `activeInput` is true, so the next vsync is armed **without** setting `pending=true`. The next `onRenderVsync` calls `consumeRequests()`, sees no new request, returns at `if (!pending)` and drops that refresh without re-arming. The next MOVE after the drop calls `requestFrame()` and arms the following vsync, so every other refresh is drawn. `FrameBacklog.skip` is not involved: only 3 of the 78 missed gaps had a preceding frame with `done > 5/3` periods and `wait > 1/5` period (0 at 60 Hz); patch 6 is unchanged.

**Second fix in patch 8 (`fix2`).**

- `moveFlushPending` is volatile, set by the render thread before posting the deferred flush and cleared by the main task.
- `queueTouch` sends single-pointer MOVEs to `nextMove` while `moveFlushPending` is set (starting one next-frame request), and to `latestMove` otherwise. When the main deferred task runs it clears the flag, takes `nextMove`, flushes only `latestMove` (the moves waiting at that vsync), then promotes `nextMove` to `latestMove` for the next frame. `flushMoves()` flushes `latestMove` then `nextMove` in order for terminal events and insets; `stopTouch` recycles both.
- No move is lost or doubled; moves about to be drawn keep `flushMove → handleTouch → tick` order, and a move that arrives after the flush boundary is drawn one refresh later like the old main-thread view.

**Proof on the JVM harness** (`reports/wave11/logs/view-sim.txt`, `reports/wave11/proof/view/sim/Drag.java`; one MOVE per refresh, 1 ms main / 0.5 ms render wake costs, 120 ms drag):

| Synthetic drag | Baseline patches 1–7 | Old patch 8 / first fix | `fix2` |
| --- | --- | --- | --- |
| 60 Hz | 6 frames every refresh `[0, 0, 6, 0]` | 4 frames, gaps `0 2 2 2`, `[0, 3, 4, 3]` | 6 frames every refresh `[0, 0, 6, 0]` |
| 120 Hz | 13 frames every refresh `[0, 0, 13, 0]` | 8 frames, gaps `0 2 2 2 2 2 2 1`, `[0, 6, 8, 6]` | 13 frames every refresh `[0, 0, 13, 0]` |

The fixed run has the same page sequence as the old view and `idleFrames 0` after the finger lifts (stationary touch and empty idle also draw 0 extra frames). Fling stays frame-for-frame equal to old patch 8 and the old view (`163` frames, `[0, 2, 163, 2]`), Lifecycle passes (`327` frames, no problems), and the three replays stay at 3.21 / 3.39 / 4.24%.

**Probes built for the phone:**

| Probe | SHA-256 | What it is |
| --- | --- | --- |
| `patches1-7-wave10.apk` | `6a88debd…` | baseline |
| `patches1-8.apk` | `5c0daa65…` | first patch 8, round 1 logs |
| `patches1-8-fix.apk` | `38aa23e8…` | first fix, round 2 logs |
| `patches1-8-fix2.apk` | `5ee6669b98f568bab0838347c3a989e354833436d4f36bfc63da13fd87cb7960` | current corrected probe (5,547,406 bytes) |
| `patches1-8-fix2-noskip.apk` | `35a6eb0dfc78ab29d78e2e45bb7e5fdba443cab8ac95a1dd5ae0eadf49691981` | diagnostic: `fix2` with patch 6's `FrameBacklog.skip()` returning false (5,547,406 bytes) |

The two new probes are `measure/SHA256SUMS`. Neither has been run on a phone yet.

## 3. Changes

### D-145: frames start on the render thread (`vendor/patches/blood/0008-...patch`)

`BloodView` creates its own `Choreographer` on the `BloodView` `HandlerThread` and arms normal frame vsyncs there. The vsync callback runs on the render thread, executes the tick there and schedules the next frame without a main-thread callback or Handler hop. Frame state, the `FrameBacklog`, wake timers and the request counter belong to the render thread. A request from the main thread bumps an `AtomicLong` that the next vsync sees before its posted task runs, so boundary arrivals do not skip a refresh. Coalesced moves stay on the main thread and are flushed on main before the tick when one is waiting, preserving `flushMove → handleTouch → tick` order. Main keeps Activity/Surface lifecycle, input collection, editor sync, rate voting, accessibility and IME animation callbacks; IME animation/step frames keep the main-thread `Choreographer` ordering and editor-state frames use the main clock as well. Pre-arming the next vsync before the work lets a refresh that passes during a slow frame be caught; `FrameBacklog.skip` still applies to catch-up frames. Pixels are not touched.

**Corrections after the phone rounds:** the frame claims its request at the vsync; the post-`flushMove` continuation finishes that frame once without re-testing `moveWaiting`; and `moveFlushPending`/`nextMove` keep MOVEs that arrive after the deferred flush boundary for the next frame instead of swallowing them into the current frame (see §2a/2b).

Proof: upstream C tests unchanged and green; `tools/check` (Java compile, 608 Blood, 275 component, 82 app frames) passes; the real view on the JVM matches the old view frame-for-frame on a synthetic fling (163 frames, same pages, `[0, 2, 163, 2]`), passes idle/hide/show/detach checks (`Lifecycle`), passes both drag regressions (`Drag 60`, `Drag 120`: fixed matches baseline, old patch 8 and first fix fail), and replays the recorded runs as above. Not proved: the corrected build on the phone, the real Adreno/API 33 swapchain path, IME animation callbacks on Android, TalkBack. IME ordering is preserved by construction (main-thread clock + post after `doFrame`) but has not run on Android here.

### D-146: transcript window and settling (`core/`)

- `TALK_AHEAD` stays 640 dp in the leading direction; new `TALK_BEHIND` 160 dp trailing; `Talk.aim` chooses per-side room from which edge needs rows and keeps the 64 dp hysteresis. Host `session_1000` bench over three runs: nodes 138–171 → 114–143, paint median 55–66 → 51–61 µs, window-change median 330–406 → 300–349 µs, window changes unchanged. A trailing 96 dp failed the whole-vs-windowed picture test after an out-of-sight row grew; 160 passes all 82 app tests.
- `Talk.take` records each row id's index in a `Map` and counts unmeasured non-loose rows; `settle_talk` looks a declared node up in O(1) instead of scanning up to 1,000 rows for every non-row child; `Talk.strays` returns 0 immediately when `unmeasured == 0`. No pixels or screen behavior change (the existing picture comparisons pass).
- Rejected after host measurements: a wider ahead margin (more nodes and higher median paint than the refill saving), row memos (declaration building is a small part of a window-change frame), and optional D-144 (owner decision, not in series).

## 4. Checks

| | Result |
| --- | --- |
| `tools/check guards` | Passed (14 guards and self-tests, 93 measure self-tests, probe self-test) |
| `tools/check fast` | Passed: debug build, 159 Java, 608 Blood, 275 component, 82 app frames, SQL 66 statements; debug APK `69483ced…` |
| `tools/check` | Passed; APK inspection ok for debug and release; **image goldens NOT RUN** (no renderer tools on this host) |
| `tools/build sample`, `release` | Passed. sample 5,543,310 bytes `03c859ed…`; release 5,416,334 bytes `5fcabfaf…` (P-9 ≤ 6,000,000) |
| Probes | `tools/measure/build session_1000` passed: `fix2` 5,547,406 bytes `5ee6669b…`; `fix2-noskip` same size `35a6eb0d…`, built with patch 6's `skip` returning false; old `patches1-8`, `fix`, baseline kept in `measure/SHA256SUMS`; dex markers in `logs/apk-inspection.txt` |
| Upstream Blood tests | `vulkan_android_test.c` on the upstream test tree with patches 1–8: clang `-Werror` renderer/text/fill/pace/ground/ground-tri/solid/scene ok; gcc `-fsanitize=address,undefined` and `-fsanitize=undefined` ok (with `-Wno-error=type-limits` for two pre-existing upstream `(size_t)cap > SIZE_MAX / sizeof` warnings) |
| Upstream JVM | `FrameBacklogTest` ok (patch 6 series) |
| View JVM harness | Fling frame-for-frame equal; Lifecycle ok; `Drag 60` and `Drag 120` baseline `[0, 0, 6, 0]` / `[0, 0, 13, 0]`, old patch 8 and first fix fail `[0, 3, 4, 3]` / `[0, 6, 8, 6]`, `fix2` matches baseline with idle 0; 3 recorded replays as above |
| Phone | First two probes logged in shared `reports/wave11/phone/` (P-5 fails at 120 and 60 Hz, P-7 idle passes); `fix2` and `fix2-noskip` **not run yet** |

## 5. Proved on the host, and not proved

| Proved | How |
| --- | --- |
| Round 1 phone miss regression came from the moveWaiting re-deferral loop, not patch 6 | Saved round 1 logs and `logs/phone-analysis.txt`; first fix |
| Round 2 phone miss regression came from the deferred flush swallowing post-vsync MOVEs and dropping the armed vsync, not catch-up skip | Round 2 logs; `Drag 60`/`Drag 120` reproduce the 4/8-frame half cadence on old patch 8 and first fix and match baseline with `fix2` |
| Moves keep order and no move is lost or doubled across the deferred flush | `Drag` page sequence equals baseline; Fling frame-for-frame equal; 60/120 drags every refresh and idle 0 |
| The new view starts normal frames on the render thread and keeps cadence behavior in virtual time | Real `BloodView` JVM harness: Fling, Lifecycle, Drag |
| Recorded phone costs replay to about half the over% with the new view | Replay through real view on 3 wave 10 logs |
| D-146 makes paint and window-change frames cheaper and shorter on host | `session_1000` bench; 82 app tests including whole-vs-windowed pictures |
| Everything ships and guards know patch 8 | `tools/check`, builds, APK inspection |

| **Not proved** | |
| --- | --- |
| P-5 on the phone at 120 or 60 Hz with `fix2` | Needs `reports/wave11/measure` probe `patches1-8-fix2` (PHONE.md) |
| Whether disabling patch 6's skip helps the remaining baseline misses without a late rise | Needs `patches1-8-fix2-noskip` on the phone |
| IME/editor frame callback paths on Android, rotation, TalkBack | Needs phone |
| Why the remaining host tail spikes occur (text rasterization vs Vulkan command recording) | Logs cannot separate; needs a probe field or profiling |
| Pixels on the Adreno; 120 Hz ≤ 1% reachable without fling-tail/motion change | Floor 0.74–1.05% before CPU tail |

## 6. Commits, files, next step

- `e6b0b8e` first patch 8, pin, D-145.
- `07c3862` D-146 core window/settling and docs.
- `4e047f7` report, phone plan, issue notes and proof.
- `824f6a3` host bench log.
- `b04358e` first drag fix: do not re-defer a claimed frame on new moves.
- The current correction commit updates patch 8 to `fix2` (nextMove boundary), its pin/hash, D-142/D-145 notes, the 60/120 Hz Drag proof, reports and logs.

Deliverables: this file, `PHONE.md`, `ISSUE-NOTES.md`, `measure/` (baseline, old and fixed probes including `fix2` and `fix2-noskip`, `SHA256SUMS`), `apk/` (sample, release, `SHA256SUMS`), `patches/` (series 1–8), `proof/` (analysis, replays, JVM harness including `Drag.java`, host bench, README), `logs/` (checks, builds, APK inspection, upstream tests, simulations, phone analysis, analysis, bench). `vendor/blood` is untouched (tree pin verified); `main` of this copy is still `86ed5df`.

**Next step:** run the phone P-5 on `patches1-8-fix2` against `patches1-7-wave10` at 120 Hz and 60 Hz (`PHONE.md`), and optionally pair `patches1-8-fix2-noskip` to test patch 6's skip rule. At 60 Hz `fix2` should restore ≤1% with misses gone; at 120 Hz missed should fall from 85 toward the baseline 31–43 while late stays near 104. If 120 Hz remains above 1%, use the `main_us`/`ready_us`/`wait_us`/`host` split to decide between the remaining Blood host CPU tail (a probe with text-prep versus command-recording time settles whether `host` spikes are rasterization) and the owner's fling-tail choice (D-144), without which the measured floor alone can exceed 1% on a warm run.
