# Wave 11 report: frames start on the render thread, and the CPU tail of the transcript

2027-01-01. Branch `team/blood-improved3`, from `main` at `86ed5df`. Version stays `0.0.15`. The wave 10 phone logs are under `reports/wave10/phone/`; the wave 11 phone logs from the lead are under `/home/atur/Workspace/openhub-teams/reports/wave11/phone/`. Gate and formula of P-5 are unchanged.

**خلاصه:** هدف ۱٪ در ۱۲۰ هرتز هنوز به دست نیامده است. وصلهٔ ۸ فریم‌ها را روی `Choreographer` خود رشتهٔ رندر شروع می‌کند (D-145)، و پنجرهٔ پشت ردیف‌های گفتگو به ۱۶۰ dp و نمایه‌کردن جای ردیف‌ها آمده است (D-146). پنج دور اجرای گوشی پنج اشکال کشیدن انگشت را در وصلهٔ ۸ آشکار کرد: دور اول `missed` را دو برابر کرد (۷۶/۷۵ در برابر ۳۱/۴۳) و ۶۰ هرتز را ۳٫۵۴٪ کرد؛ دور دوم `missed` ۸۵/۲۶ ماند چون `flushMove` تعویق‌شده حرکت‌های بعد از vsync را می‌بلعید؛ دور سوم با `fix2` به ۷۰/۱۴ رسید ولی ۶۰ هرتز ۱٫۹۵٪ و ۱۲۰ هرتز ۱۰٫۵۴٪ در برابر ۹٫۱۱٪ پایه بود؛ دور چهارم با `fix3` به ۶۰ هرتز ۱٫۵۷٪ (۱۱ missed) و ۱۲۰ هرتز ۱۱٫۰۵٪ (۷۲ missed، پایهٔ مجاور ۱۰٫۴۱٪) رسید. دور پنجم با `fix4` ۶۰ هرتز را **پاس کرد** (۰٫۲۴٪، ۲ late، **۰ missed** از ۸۲۷ فریم) ولی ۱۲۰ هرتز را خراب کرد: ۱۸٫۲۴٪ در برابر ۴٫۸۱٪ پایهٔ خنک و ۲۰٫۶۳٪ در برابر ۹٫۶۳٪ در جفت برعکس، چون هر فریم کشیدن به main می‌رفت و تا ۱ ms منتظر می‌ماند. `fix5` آن مسیر `dragFrameWaiting`/`deferForDragFrame`/`flushDragFrame`/retry را برمی‌دارد: با ورودی کشیدن، `pending=true` می‌شود تا همان رفرش یک فریم خالیِ در انتظار بکشد؛ MOVE که قبل از vsync رسیده باشد از مسیر معمول `moveWaiting`/`deferForMove` در همان فریم می‌آید و هیچ رفت‌وبرگشت اضافه به main در کار نیست. آزمون‌های JVM در ۶۰/۱۲۰ هرتز هر رفرش را می‌کشند، نگهداشتن انگشت صفر فریم است، `Drag`/`DragRender`/`HeldMove`/`Fling`/`Lifecycle` بی‌تغییر و بازپخش‌ها دوباره ۳٫۲۱ / ۳٫۳۹ / ۴٫۲۴٪ هستند. پروب `patches1-8-fix5` آمادهٔ اجرای گوشی است. کفِ انتهای پرتاب و دنبالهٔ CPU باقی است؛ D-144 در مجموعه نیست.

## 1. Result

- **P-5 at 120 Hz is not ≤ 1% and `fix5` has not yet been run on a phone.** Patch 8 and D-146 are small, guarded and tested; they remove the main-thread start from the critical path and shorten the transcript CPU tail.
- **Patch 8** (`0008-android-view-start-frames-on-the-render-thread.patch`, D-145): normal frames start on the render thread's own `Choreographer`; the main thread only does its UI work after the frame. After five phone rounds it claims a frame's request at the vsync, finishes a deferred frame once after main's one `flushMove`, keeps `nextMove` for MOVEs arriving after the deferred flush boundary, treats `moveWaiting` as a reason to draw even when `pending` is false, requests the next frame on `nextMove` promotion and on `addBatch` merges, and keeps a drag frame pending after touch input so a refresh is not dropped when the next move is still on its way to main. `fix5` removed `fix4`'s per-frame main deferral/retry.
- **Product D-146**: the D-138 transcript window keeps 640 dp ahead in the direction of scroll and 160 dp behind; row lookup in `settle_talk` uses a map built on rebuild and `strays` is O(1) when heights are known.
- **Wave 11 phone runs (five rounds, provisional cable/warm):**
  - Round 1, `patches1-8`: 120 Hz over 7.69 / 8.15%, late 51 / 54 (baseline 53 / 126), **missed 76 / 75** (baseline 31 / 43); 60 Hz **3.54%**, late 0, missed 29 (baseline passes 0.12–0.48%). Cause: a MOVE re-set `moveWaiting` between main's `flushMove` and the render continuation, deferring the same frame again.
  - Round 2, `patches1-8-fix` (b04358e): 120 Hz adjacent baseline 11.54% (late 154, missed 35) vs 11.73% (late 104, **missed 85**); 60 Hz 3.39% (late 2, **missed 26**). Cause: the deferred main flush swallowed MOVEs arriving after the vsync; the next `activeInput`-armed vsync was dropped with `pending=false`.
  - Round 3, `patches1-8-fix2` (55fbcdf): 60 Hz **1.95%** (late 2, **missed 14**; 13 in the first 140 ms); 120 Hz adjacent baseline 9.11% (late 112, missed 38) vs **10.54%** (late 101, **missed 70**; 56 gaps of 2 periods and 7 of 3, 38 in the first 140 ms). Cause: `onRenderVsync`/`startFrameOnWorker` returned at `if (!pending)` before checking `moveWaiting`; `deferForMove` promoted `nextMove` without requesting a frame; `addBatch` merges set `moveWaiting` without a request; `startFrameOnWorker` did not set `moveFlushPending`.
  - Round 4, `patches1-8-fix3` (634d209): 60 Hz **1.57%** (late 2, **missed 11** of 816 frames; all 2-period gaps; baseline 0.12–0.48%); 120 Hz **11.05%** (late 108, **missed 72** of 1,557; 50 gaps of 2 periods and 11 of 3) against adjacent baseline run 5 **10.41%** (late 126, missed 45 of 1,597). Cause: a drag move reaches main just after the render-thread vsync; the active-input-armed vsync had `pending=false && moveWaiting=false`, returned without drawing or re-arming, and the move then requested the following vsync.
  - Round 5, `patches1-8-fix4` (80eb345): 60 Hz **PASS, 0.24%** (late 2, **missed 0** of 827 frames, interval p95 16.76 ms). 120 Hz **much worse than baseline in both orders**: hot run 35.88% (late 412, missed 170 of 1,452) vs baseline 47.99% (late 571, missed 206 of 1,413); cooled pair baseline 4.81% (late 51, missed 28 of 1,615) vs `fix4` 18.24% (late 226, missed 71 of 1,557); reverse pair `fix4` 20.63% (late 219, missed 108 of 1,477) vs baseline 9.63% (late 110, missed 47 of 1,583). Work p95 11.2–14.0 vs baseline 7.3–9.4 ms, start p95 6.2–7.8 vs 3.5–5.2 ms, ready p95 3.0–3.4 vs 1.4–1.7 ms. Cause: `fix4` posted a main round trip (`deferForDragFrame`/`flushDragFrame`, with a 1 ms retry) on every drag frame; at 120 Hz that overhead and cascade wrecked the frame budget.
  - `fix5` (this commit) removes that path and sets `pending=true` after drag input while active, so the next refresh draws without a main round trip; a MOVE already waiting still goes through `moveWaiting`/`deferForMove`. The 60 Hz pass is expected to hold and the 120 Hz regression to disappear. `FrameBacklog.skip` remains ruled out (candidate gaps 0–79 in hot runs, 0 in every 60 Hz log; patch 6 unchanged).
- On the real `BloodView` on a JVM with recorded phone frame costs, the three wave 10 patches 1–7 runs go from **6.19 / 5.94 / 7.03%** to **3.21 / 3.39 / 4.24%** over; this is a replay, not a forecast. Fling and Lifecycle are unchanged. `Drag 60/120` and `DragRender 60/120` (MOVEs injected on main while the render thread works) match the old view at every refresh (`[0, 0, 6, 0]` / `[0, 0, 13, 0]`, idle 0); `HeldMove 60/120` (a waiting MOVE with `pending=false`) fails `fix2` (0 frames) and passes `fix3`/`fix4`/`fix5` (1 frame, page 640); `DragAfterVsync 60/120` fails `fix3` (one 2-period gap) and passes `fix4`/`fix5` (every refresh, idle 0); `Hold 60/120` stays at 0 frames during a stationary hold.
- What is left: the phone run of `fix5`, the CPU tail (`blood` > 2 ms in 17–22% of frames, `host` > 2 ms in 2.3–2.9%), the rests and finger misses that form a floor of 0.50–1.05% even if every frame were on time, and the optional fling tail (D-144, owner decision, not in this series).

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
  - `blood` > 2 ms in 284–351 frames and > 3 ms in 158–186. Host bench of `session_1000` shows every D-138 window change costs ~330–400 µs on the host against ~55–60 µs for a paint frame (about six times) and happens in 5/9/19/28/35 of 300 frames at 10/20/40/60/120 dp per frame. The probe does not record window changes directly, so the match on the phone is inferred; the host bench is the direct measurement.
  - `host` > 2 ms in 37–46 frames, of which only a fifth (10–20) also have `blood` > 2 ms. They sit on normal paint frames (`host` median 0.45 ms when `blood` ≤ 2 ms, 0.76–1.0 ms when `blood` > 2 ms). So the host tail is not the window rebuild; it is new visible text being rasterized through Android `Paint` and/or command recording on newly visible rows. The logs cannot say which yet.
- **Start on the render thread, replayed.** `ahead.py` on these runs gives `render` 4.27–5.29% and `render+1` 1.07–2.10%; with no waiting and start within 1.3 ms plus a floor of 0.5–1.05%, ≤1% would still be tight. Through the real `BloodView` JVM replay, the old view gives 6.19/5.94/7.03% and the new view + D-146 gives 3.21/3.39/4.24% (late 75/75/89 → 29/33/43; finger late 20/11/16 → 9/5/9; missed 27/23/27 → 24/23/27).
- **Floor.** Missed refreshes with nothing to show (finger 5–9, end of fling 6–12, between 0–1) give 0.74–1.05% in these runs; one run's floor already exceeds 1%. That is the optional fling-tail question (D-144), not this wave's series.

## 2a. Phone round 1: 2-period gaps and the first drag fix (b04358e)

The first wave 11 probe (`patches1-8`, `5c0daa65…`) against `patches1-7-wave10` (`6a88debd…`); logs in shared `reports/wave11/phone/`, parsed in `logs/phone-analysis.txt`. Provisional: cable, warm/unknown.

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 1 | 120 | 5.09 | 53 | 31 | 1620 |
| `patches1-7-wave10` run 2 | 120 | 10.29 | 126 | 43 | 1600 |
| first `patches1-8` run 1 | 120 | 7.69 | 51 | 76 | 1576 |
| first `patches1-8` run 2 | 120 | 8.15 | 54 | 75 | 1508 |
| first `patches1-8` | 60 | 3.54 | 0 | 29 | 791 |

At 120 Hz the first patch 8 cut late and `start_us` median (1.39/1.48 vs 1.67/1.97 ms) but doubled `missed_vsyncs`; at 60 Hz it was not late yet had 29 missed refreshes, all 2.0-period gaps inside the 120 ms drags. A new MOVE re-set `moveWaiting` between main's `flushMove` and the render continuation, and `startFrameOnWorker` deferred the same frame again. The first fix claimed the request at the vsync and finished the deferred frame once (`claimFrameRequest`/`finishClaimedFrame`).

## 2b. Phone round 2: the deferred flush boundary (55fbcdf)

The first fix (`patches1-8-fix`, `38aa23e8…`) paired with an adjacent baseline:

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 3 (124652) | 120 | 11.54 | 154 | 35 | 1603 |
| first fix `patches1-8-fix` (124809) | 120 | 11.73 | 104 | **85** | 1526 |
| first fix `patches1-8-fix` | 60 | 3.39 | 2 | **26** | 799 |

The 120 Hz fix log had 78 gaps (71 of 2 periods, 7 of 3), 50 of 85 missed in the first 140 ms; at 60 Hz first drags were every second refresh. A MOVE arriving on main before the deferred task ran merged into `latestMove` and was flushed into the current frame, leaving the next `activeInput`-armed vsync with `pending=false`, dropped without re-arming. The second fix added `moveFlushPending` + `nextMove`: the deferred task flushes only `latestMove` (moves waiting at that vsync) and promotes `nextMove` for the next frame; `flushMoves` flushes both in order for terminal events and insets.

## 2c. Phone round 3: the drop gate and missing requests (`fix3`)

`patches1-8-fix2` (`5ee6669b…`) against the adjacent fourth baseline run:

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 4 (132730) | 120 | 9.11 | 112 | 38 | 1608 |
| `patches1-8-fix2` (132846) | 120 | 10.54 | 101 | **70** | 1552 |
| `patches1-8-fix2` (132613) | 60 | 1.95 | 2 | **14** | 808 |

`fix2` cut missed from 85/26 to 70/14 but still failed both rates. At 60 Hz all 14 misses were 2.0-period gaps, 13 in the first 140 ms, 1–2 per fling at 0.05–0.15 s after touch-down. At 120 Hz the 70 misses were 56 gaps of 2 periods and 7 of 3; 38 fell in the first 140 ms and 53 within 1 s. One fling showed the old half-rate pattern on its first drag frames, while frames after 113 ms were every refresh again.

**Why.** Three remaining gaps in the code let a waiting move exist with no request: (1) `onRenderVsync` and `startFrameOnWorker` did `if (!pending) return;` before looking at `moveWaiting`; (2) `deferForMove` promoted `nextMove` to `latestMove` and set `moveWaiting=true` without calling `requestFrame()`; (3) `queueTouch`'s `addBatch` branch set `moveWaiting=true` without a request. `startFrameOnWorker` also deferred without setting `moveFlushPending`. With `wantsMore` false during a drag, `drawFrameOnWorker` then armed the next vsync on `activeInput` alone with `pending=false`; the next callback dropped that refresh, and moves joining the existing `latestMove` did not re-request it. `FrameBacklog.skip` has no part in it (candidate gaps 0–4 across all logs, 0 in both 60 Hz logs; patch 6's rule is unchanged).

**`fix3` in patch 8.**
- `onRenderVsync` and `startFrameOnWorker` proceed when `pending || moveWaiting` (the `imeStepActive` check does too).
- `startFrameOnWorker` sets `moveFlushPending = true` before `deferForMove`.
- `deferForMove` recycles a stale `nextMove` if the worker changed, and on promoting `nextMove` sets `moveWaiting=true` and calls `requestFrame()`. The `nextMove` creation branch still requests.
- `queueTouch` requests a frame on an `addBatch` merge of a same-pointer MOVE (and on creation / non-MOVE events as before).
- `flushMoves`/`stopTouch`/`drawInsetsFrame` and the claim/counter behavior from the earlier fixes are kept.

## 2d. Phone round 4: the move just after the vsync (`fix3` results, `fix4` attempt)

`patches1-8-fix3` (`3ec61ddc…`) against the adjacent fifth baseline run:

| Probe | Hz | over% | late | missed | scrolled frames |
| --- | ---: | ---: | ---: | ---: | ---: |
| `patches1-7-wave10` run 5 (142329) | 120 | 10.41 | 126 | 45 | 1597 |
| `patches1-8-fix3` (142444) | 120 | 11.05 | 108 | **72** | 1557 |
| `patches1-8-fix3` (142212) | 60 | 1.57 | 2 | **11** | 816 |

`fix3` improved on `fix2` (60 Hz 14 → 11 missed; 120 Hz missed 70 → 72 but late 101 → 108 and against a 10.41% baseline) but still left one or two 2-period gaps per fling during the swipe drag. At 60 Hz all 11 misses were 2.0-period gaps, 10 within the first 140 ms; at 120 Hz 50 were gaps of 2 periods and 11 of 3, 36 in the first 140 ms and 50 within 1 s.

**Exact 60 Hz trace of the first fling:** `D +0`, `F +13.1` flags 2, `F +29.7` flags 1, `F +46.4` flags 1 (work 7.3 ms), then **`F +79.7`** — a 33.3 ms interval missing the +62.9 vsync, then every 16.7 ms normally. On the same tool baseline patches 1–7 drew every 16.7 ms continuously from +22.5 onward.

**Why.** After the frame at +46.4, `wantsMore` is false during the drag, `activeInput` is true, so the end of `drawFrameOnWorker` called `armVsyncOnWorker(owner)` without setting `pending=true`. If the next MOVE reaches main just after the render-thread vsync, `onRenderVsync` at +62.9 sees `pending=false && moveWaiting=false` and returns without drawing or re-arming; the MOVE then requests +79.7. The old main-thread view drew every refresh because its input dispatch and frame callback share the main thread. The render-thread vsync runs before main has received that move.

**`fix4` (80eb345) tried to fix it by waiting on main.** It kept `dragFrameWaiting` after every drag frame and posted `deferForDragFrame`/`flushDragFrame` to main, with a 1 ms retry when no move was there yet, so the move just after the vsync was included in the tick. On the JVM it passed `DragAfterVsync`, `Drag`, `DragRender`, `Hold`, `HeldMove`, `Fling`, `Lifecycle` and the replays (first replay 3.33% from the retry). On the phone it passed 60 Hz with 0 missed, but its per-frame main round trip and retry wrecked 120 Hz (round 5 below).

## 2e. Phone round 5: `fix4` at 120 Hz, and `fix5`

| Probe | Hz | over% | late | missed | scrolled frames | Note |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| `patches1-8-fix4` run 1 (152421) | 120 | 35.88 | 412 | 170 | 1452 | hot 45.6 °C |
| `patches1-7-wave10` (152258) | 120 | 47.99 | 571 | 206 | 1413 | hot pair baseline |
| `patches1-7-wave10` (154233) | 120 | 4.81 | 51 | 28 | 1615 | cooled 43.7 °C |
| `patches1-8-fix4` run 2 (154345) | 120 | 18.24 | 226 | 71 | 1557 | cooled 44.0 °C |
| `patches1-8-fix4` run 3 (155024) | 120 | 20.63 | 219 | 108 | 1477 | reverse pair, 44.0 °C |
| `patches1-7-wave10` (155138) | 120 | 9.63 | 110 | 47 | 1583 | reverse pair baseline, 44.1 °C |
| `patches1-8-fix4` run 1 (152140) | 60 | **0.24** | 2 | **0** | 827 | PASS |

At 120 Hz `fix4` was worse than baseline in every order: work p95 11.2–14.0 ms vs baseline 7.3–9.4, start p95 6.2–7.8 vs 3.5–5.2, ready p95 3.0–3.4 vs 1.4–1.7; missed 71–170 vs 28–47, late 219–412 vs 51–126. The cause was the new per-drag-frame path: when `dragFrameWaiting` was set, `deferForDragFrame` posted a main round trip and a possible 1 ms retry even without `moveWaiting`; at 120 Hz that overhead and its cascade wrecked the frame budget. It was not needed to prevent the dropped vsync: a pending empty frame is fine, and a move arriving before the vsync is still included by the normal `moveWaiting`/`deferForMove` flush.

**`fix5` in patch 8.**
- Reverted `fix4`'s `dragFrameWaiting`, `deferForDragFrame`, `flushDragFrame` and 1 ms retry. `claimFrameRequest`/`nextMove`/`moveWaiting` checks and `flushMoves` stay.
- `handleTouch` keeps `dragInputSinceTick` for DOWN/MOVE while touching; `drawFrameOnWorker` consumes it. At the end of the frame, when `hadDragInput && activeInput`, it sets `pending=true`, so the next vsync is pending and draws an empty frame if no move is queued yet; no main hop is added. `dragInputSinceTick` clears on ACTION_UP, cancel and stop; a stationary hold has no drag input since the last tick, so it stops.
- A move already waiting at the next vsync still takes the existing `moveWaiting` → `deferForMove` flush and is drawn in that frame.

**JVM proof after `fix5` (`logs/view-sim.txt`):**
- `DragAfterVsync 60/120` passes with every refresh: `[0, 0, 8, 0]` / `[0, 0, 15, 0]`, gaps all 1, idle 0, page 2968. `fix3` still fails with a 2-period gap (it never starts the pending tick); `fix4` passed too but is not used. The test sets `App.presentEmptyTick` to count the empty pending drag tick as the phone's repaint; the other tests leave it off.
- `Hold 60/120`: 0 frames during the stationary hold, 1 resumed frame, idle 0.
- `Drag 60/120` and `DragRender 60/120`: 6 / 13 frames every refresh, page 2968, idle 0; `HeldMove 60/120`: 1 frame, page 0 → 640; `Fling`: frame-for-frame `[0, 2, 163, 2]`; `Lifecycle`: ok (327 frames).
- Replays back to **3.21 / 3.39 / 4.24%** over (late 29/33/43, missed 24/23/27), recovering `fix4`'s first-log 3.33% / 2 extra late frames.

**Probes in `reports/wave11/measure/` (`SHA256SUMS`):**

| Probe | SHA-256 | What it is |
| --- | --- | --- |
| `patches1-7-wave10` | `6a88debd…` | baseline |
| `patches1-8` | `5c0daa65…` | first patch 8, round 1 |
| `patches1-8-fix` | `38aa23e8…` | first fix, round 2 |
| `patches1-8-fix2` | `5ee6669b…` | second fix, round 3 |
| `patches1-8-fix2-noskip` | `35a6eb0d…` | earlier no-skip diagnostic |
| `patches1-8-fix3` | `3ec61ddc…` | third fix, round 4 |
| `patches1-8-fix3-noskip` | `9e5598d6…` | `fix3` with patch 6 skip disabled (diagnostic) |
| `patches1-8-fix4` | `f616d442…` | fourth fix, round 5: 60 Hz pass 0.24%, 120 Hz regression |
| `patches1-8-fix5` | `ac26e3f3074a8ee9c7377adbf1fcbb8bb405af28cfbc0361610c1ff87de0bdd0` | **current probe** (5,547,406 bytes) |

`fix5` has not been run on a phone yet.

## 3. Changes

### D-145: frames start on the render thread (`vendor/patches/blood/0008-...patch`)

`BloodView` creates its own `Choreographer` on the `BloodView` `HandlerThread` and arms normal frame vsyncs there. The vsync callback runs on the render thread, executes the tick there and schedules the next frame without a main-thread callback or Handler hop. Frame state, the `FrameBacklog`, wake timers and the request counter belong to the render thread. A request from the main thread bumps an `AtomicLong` that the next vsync sees before its posted task runs, so boundary arrivals do not skip a refresh. Coalesced moves stay on the main thread and are flushed on main before the tick when one is waiting, preserving `flushMove → handleTouch → tick` order. Main keeps Activity/Surface lifecycle, input collection, editor sync, rate voting, accessibility and IME animation callbacks; IME animation/step frames keep the main-thread `Choreographer` ordering and editor-state frames use the main clock as well. Pre-arming the next vsync before the work lets a refresh that passes during a slow frame be caught; `FrameBacklog.skip` still applies to catch-up frames. Pixels are not touched.

**Corrections after five phone rounds:** claim the frame's request at the vsync; defer once and finish the claimed frame; keep `moveFlushPending`/`nextMove` for moves after the flush boundary; draw when `pending || moveWaiting`; request a frame when promoting `nextMove` and on `addBatch` merges; set `moveFlushPending` in `startFrameOnWorker`; keep the next drag frame pending after touch input so a just-after-vsync move does not drop a refresh. `fix5` uses the pending frame only (no per-frame main deferral/retry).

Proof: upstream C tests green; `tools/check` (Java compile, 608 Blood, 275 component, 82 app frames) passes; the real view on the JVM matches the old view frame-for-frame on a synthetic fling, passes Lifecycle, `Drag`/`DragRender` at 60/120 Hz, `DragAfterVsync` at 60/120 Hz, `Hold` at 60/120 Hz, `HeldMove` at both rates, and the recorded replays. Not proved: phone `fix5`, real Adreno/API 33 swapchain, IME animation on Android, TalkBack.

### D-146: transcript window and settling (`core/`)

- `TALK_AHEAD` stays 640 dp in the leading direction; new `TALK_BEHIND` 160 dp trailing; `Talk.aim` chooses per-side room from which edge needs rows and keeps the 64 dp hysteresis. Host `session_1000` bench over three runs: nodes 138–171 → 114–143, paint median 55–66 → 51–61 µs, window-change median 330–406 → 300–349 µs, window changes unchanged. A trailing 96 dp failed the whole-vs-windowed picture test after an out-of-sight row grew; 160 passes all 82 app tests.
- `Talk.take` records each row id's index in a `Map` and counts unmeasured non-loose rows; `settle_talk` looks a declared node up in O(1) instead of scanning up to 1,000 rows for every non-row child; `Talk.strays` returns 0 immediately when `unmeasured == 0`. No pixels or screen behavior change.
- Rejected after host measurements: a wider ahead margin, row memos, and optional D-144 (owner decision, not in series).

## 4. Checks

| | Result |
| --- | --- |
| `tools/check guards` | Passed (14 guards and self-tests, 93 measure self-tests, probe self-test) |
| `tools/check fast` | Passed: debug build, 159 Java, 608 Blood, 275 component, 82 app frames, SQL 66 statements; debug APK `7e898eb4…` |
| `tools/check` | Passed; APK inspection ok for debug and release; **image goldens NOT RUN** (no renderer tools on this host) |
| `tools/build sample`, `release` | Passed. sample 5,543,310 bytes `bb98f6bf…`; release 5,416,334 bytes `15f086b3…` (P-9 ≤ 6,000,000) |
| Probes | `tools/measure/build session_1000` passed: `fix5` 5,547,406 bytes `ac26e3f3…`; earlier probes kept; dex markers in `logs/apk-inspection.txt` |
| Upstream Blood tests | `vulkan_android_test.c` on upstream test tree with patches 1–8: clang `-Werror` 8 groups ok; gcc ASan+UBSan and UBSan ok (with `-Wno-error=type-limits` for two pre-existing warnings); `FrameBacklogTest` ok |
| View JVM harness | Fling frame-for-frame equal; Lifecycle ok; `Drag 60/120`, `DragRender 60/120`, `DragAfterVsync 60/120` every refresh, idle 0; `Hold 60/120` stationary 0 frames; `HeldMove 60/120` passes; 3 replays 3.21 / 3.39 / 4.24% |
| Phone | Five rounds logged in shared `reports/wave11/phone/`; `fix4` 60 Hz PASS 0.24% (0 missed), 120 Hz 18.24–35.88% vs 4.81–47.99% baseline; `fix5` **not run yet** |

## 5. Proved on the host, and not proved

| Proved | How |
| --- | --- |
| Round 1 drag regression was the moveWaiting re-deferral loop, not patch 6 | Saved round 1 logs and `logs/phone-analysis.txt`; first fix |
| Round 2 drag regression was the deferred flush swallowing post-vsync MOVEs, not catch-up skip | Round 2 logs; `Drag` 4/8-frame half cadence reproduced and fixed |
| Round 3 remaining gaps were the missing-vsync guard and missing requests on promotion/merge | `HeldMove` fails `fix2` and passes `fix3`; `DragRender` injects MOVEs during render and keeps every refresh |
| Round 4 gaps were the just-after-vsync move with no pending frame | `DragAfterVsync` fails `fix3` with a 2-period gap, passes `fix4`/`fix5` |
| Round 5 120 Hz regression was `fix4`'s per-drag-frame main deferral/retry | Phone pairs (60 Hz pass, 120 Hz work/start/ready p95 and missed much worse in both orders); `fix5` removes that path, replay returns from 3.33% to 3.21% |
| Pending drag input keeps the next refresh without a main round trip; stationary hold stops, idle 0 | `DragAfterVsync`, `Hold`, `Drag`, `DragRender`, `Lifecycle` |
| Recorded phone costs replay to about half the over% with the new view | Replay on 3 wave 10 logs |
| D-146 makes paint/window changes cheaper on host | `session_1000` bench; 82 app tests including picture comparisons |
| Everything ships and guards know patch 8 | `tools/check`, builds, APK inspection |

| **Not proved** | |
| --- | --- |
| P-5 on the phone at 120 or 60 Hz with `fix5` | Needs `reports/wave11/measure` probe `patches1-8-fix5` (PHONE.md) |
| Whether an empty pending drag frame presents on the phone and removes the gap | `fix4` passed 60 Hz; `fix5` relies on the pending tick and will be measured on the phone |
| IME/editor frame callback paths on Android, rotation, TalkBack | Needs phone |
| Why the remaining host tail spikes occur (text rasterization vs Vulkan command recording) | Logs cannot separate; needs a probe field or profiling |
| Pixels on the Adreno; 120 Hz ≤ 1% reachable without fling-tail/motion change | Floor 0.74–1.05% before CPU tail |

## 6. Commits, files, next step

- `e6b0b8e` first patch 8, pin, D-145.
- `07c3862` D-146 core window/settling and docs.
- `4e047f7` report, phone plan, issue notes and proof.
- `824f6a3` host bench log.
- `b04358e` first drag fix: do not re-defer a claimed frame on new moves.
- `55fbcdf` second drag fix: move flush boundary with `nextMove`.
- `634d209` third drag fix: draw a waiting move even without a pending request (fix3).
- `80eb345` fourth drag fix: drag-frame main flush and retry (fix4); 60 Hz pass, 120 Hz regression.
- This correction commit updates patch 8 to `fix5` (pending drag frame, no main round trip), its pin/hash, D-145 notes, `DragAfterVsync` empty-tick model, round 5 logs/analysis, reports, product APKs and the `fix5` probe.

Deliverables: this file, `PHONE.md`, `ISSUE-NOTES.md`, `measure/` (baseline and all fixed probes including `fix5`, `SHA256SUMS`), `apk/` (sample, release, `SHA256SUMS`), `patches/` (series 1–8), `proof/` (analysis, replays, JVM harness including `Drag.java`, `DragRender.java`, `DragAfterVsync.java`, `Hold.java`, `HeldMove.java`, host bench, README), `logs/` (checks, builds, APK inspection, upstream tests, simulations, phone analysis, analysis, bench). `vendor/blood` is untouched (tree pin verified); `main` of this copy is still `86ed5df`.

**Next step:** run the phone P-5 on `patches1-8-fix5` against `patches1-7-wave10` at 60 Hz and 120 Hz (`PHONE.md`), paired at 120 Hz because the phone is warm (~44 °C). `fix5` should keep the 60 Hz pass (≤1%, missed 0) and remove the `fix4` 120 Hz regression; then use the remaining split to decide between the Blood host CPU tail and the owner's fling-tail choice (D-144), without which the measured floor alone can exceed 1% on a warm run.
