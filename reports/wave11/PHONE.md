# Wave 11 on the phone: P-5 with frames starting on the render thread

**I ran none of this.** Use Agent Phone, never raw adb. One P-5 run takes about 1.5 minutes. The probe format is the wave 10 one (same fields); after D-145 the field printed as `main_us` is the time from the vsync until the **render thread** begins the frame, not the main thread (there is no main-thread start any more). `PERFORMANCE.md` §7 and `tools/measure/_measure.py` say so.

**Three rounds of phone results are in.** The first `patches1-8` probe cut late frames but doubled `missed_vsyncs` at 120 Hz (76/75 against 31/43) and failed 60 Hz at 3.54% (29 missed). The first fix `patches1-8-fix` still missed 85/26 at 120/60 Hz (every second refresh in drags). The second fix `patches1-8-fix2` cut that to 70/14 missed, but 60 Hz still failed at 1.95% and 120 Hz was 10.54% against the adjacent 9.11% baseline (late 101 vs 112, missed **70 vs 38**). `fix3` closes the remaining drop path: a vsync now draws whenever a move is waiting even if `pending` is false, `deferForMove` requests a frame when it promotes `nextMove`, and `queueTouch` requests a frame when it merges a MOVE into an existing event. **Current probe: `patches1-8-fix3`**; `patches1-8-fix3-noskip` is the same with patch 6's `FrameBacklog.skip` disabled for comparison. Logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and summarised in `REPORT.md` §2a–2c.

| APK in `measure/` | What it holds | SHA-256 |
| --- | --- | --- |
| `…-session_1000-probe-patches1-7-wave10.apk` | Wave 10 `patches1-7` baseline: patches 1–7, product D-138, same probe fields | `6a88debd…` |
| `…-session_1000-probe-patches1-8.apk` | First wave 11 probe before any fix: round 1 regression (late cut, missed doubled; 60 Hz 3.54%) | `5c0daa65…` |
| `…-session_1000-probe-patches1-8-fix.apk` | First drag fix (b04358e); round 2 still dropped every second drag refresh | `38aa23e8…` |
| `…-session_1000-probe-patches1-8-fix2.apk` | Second fix (55fbcdf, `nextMove` boundary); round 3 missed 70/14, 60 Hz 1.95% | `5ee6669b…` |
| `…-session_1000-probe-patches1-8-fix2-noskip.apk` | Previous fix with patch 6 `skip` disabled (kept for history) | `35a6eb0d…` |
| `…-session_1000-probe-patches1-8-fix3.apk` | **Current corrected probe**: patches 1–8 with the move-waiting/request fixes in patch 8 and product D-146. Optional D-144 fling-tail is **not** in it | `3ec61ddc59d9dad9d8d830d0c43e13d6f28210f7bd2cb349086a8fdba624a4c7` |
| `…-session_1000-probe-patches1-8-fix3-noskip.apk` | Diagnostic: `fix3` with patch 6's `FrameBacklog.skip()` returning false. Not the committed series | `9e5598d61ec0c2d624d5486bce7f17d12c64bee987cec65554d09c4e6f224dae` |

All have the same package, version and throwaway key and replace each other and the product. `measure/SHA256SUMS` lists all seven.

## Before

- Battery above 50%, saver off, reduced motion off, **off the cable**, below 38 °C; otherwise the tool marks the run provisional. Run the builds **in turn** and interleave the pairs; heat moved wave 9 by several points.
- Set the display rate by hand and check `refresh_hz` in the printed report.
- The lead's phone was left at 60 Hz and font scale 0.86 after wave 10.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"; P=ir.aturzone.openhub
W=/home/atur/Workspace/openhub-teams/lead-wave11; R=/home/atur/Workspace/openhub-teams/reports/wave11
(cd $R/measure && sha256sum -c SHA256SUMS) && $AP doctor --json
```

If MIUI refuses an install (`INSTALL_FAILED_USER_RESTRICTED`): `$AP files push FILE /sdcard/Download/x.apk`, then install it with the phone's file manager.

## 1. P-5

```bash
put() { # patches1-8-fix3 | patches1-7-wave10 | patches1-8-fix3-noskip | older probes
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }
```

First open the 1,000-block session: `put patches1-8-fix3`, then `$AP observe --json`, `$AP tap …` on the long sample session (it opens at its end). Then:

```bash
# 120 Hz, interleaved: patch 8 cannot be read from heat
put patches1-7-wave10;  p5 patches1-7-wave10 120
put patches1-8-fix3;    p5 patches1-8-fix3 120
put patches1-8-fix3;    p5 patches1-8-fix3 120
put patches1-7-wave10;  p5 patches1-7-wave10 120

# 60 Hz: must stay ≤ 1% (ideally 0), missed 0
put patches1-8-fix3; p5 patches1-8-fix3 60

# Optional skip comparison, paired:
put patches1-8-fix3-noskip; p5 patches1-8-fix3-noskip 120
put patches1-8-fix3;        p5 patches1-8-fix3 120
put patches1-8-fix3-noskip; p5 patches1-8-fix3-noskip 60
```

Use `tools/measure/frames` of **this** copy (`$W/tools/measure/frames`); `frames split LOG` reads a saved log again. Exit 0 is within target, 1 over, 2 not measured (write down no number). Logs go to `$R/phone/`.

### What the fields should show

Observed values from the three failed rounds (provisional cable/warm):

| Field | Baseline `patches1-7-wave10` | `patches1-8` | `fix` | `fix2` | `fix3` should say |
| --- | --- | --- | --- | --- | --- |
| `images` | 4 | 4 | 4 | 4 | 4 |
| `refresh_hz` | 120.0 (60.0 in 60 runs) | 120 / 60 | 120 / 60 | 120 / 60 | as set |
| `start_us` median / p95 | 1.67–1.97 / 3.7–5.5 ms | 1.39–1.48 / 3.8–4.2 ms | 1.60 / 4.5 ms at 120 | — | near 1.5–1.7 ms |
| `main_us` median / p95 | 0.90–1.08 / 2.0–3.9 ms | 1.00–1.07 / 3.3–3.6 ms | 1.15 / 3.9 ms at 120 | — | near 1.1 ms |
| `blood_us`, `host_us` | median 1.1–1.4 / 0.4–0.5 ms | unchanged | unchanged | unchanged | unchanged; D-146 only |
| `late` | 53 / 126 / 154 / 112 (four 120 runs) | 51 / 54 | 104 at 120 | 101 at 120; 2 at 60 | stay near 101 at 120; ~0–2 at 60 |
| `missed_vsyncs` | 31 / 43 / 35 / 38 at 120; 0 at 60 | **76 / 75** at 120; **29** at 60 | **85** at 120; **26** at 60 | **70** at 120; **14** at 60 | **120 back near baseline 31–43; 60 Hz 0 (≤1% pass)** |
| `interval_us` p95 | ~8.4 ms at 120 | ~8.4 ms | **16.6 ms** at 120 | ~8.45 ms at 120 (sporadic 2P gaps) / 16.8 at 60 | ~8.4 ms at 120; ~16.8 ms at 60 |
| `late_own` / `late_start` / `late_behind` | 15–24 / 97–130 / 55–76 | 8–11 / 43 / 17–23 | 28 / 76 / 44 at 120 | 17 / 84 / 50 at 120 | keep lower `late_start` from patch 8 |
| `held`, `wait_us` | held 109–173, wait 0.33–0.46 ms | held 127–140 | held 138 | — | similar low |
| `over_pct` | 5.09 / 10.29 / 11.54 / 9.11 at 120 | 7.69 / 8.15 at 120; 3.54 at 60 | 11.73 at 120; 3.39 at 60 | 10.54 at 120; 1.95 at 60 | 60 Hz ≤1% again; 120 Hz lower than fix2; **≤1 not promised** (replay 3.2–4.2%, floor 0.74–1.05%) |

If 60 Hz still shows drag misses (or `interval_us` p95 near 33 ms), stop and keep the log. If 120 Hz missed stays near 70 or p95 stays ~16 ms, keep that log too. Record every run including worse ones.

**The no-skip comparison:** `patches1-8-fix3-noskip` only changes `FrameBacklog.skip()` to return false. If the saved baseline ~31–43 misses at 120 Hz are mostly catch-up frames that patch 6 skipped, this variant should lower `missed_vsyncs`; watch `late` too, because drawing a catch-up frame at a past vsync may turn a missed refresh into a late frame. Patch 6 stays unless the phone shows a clear win without a late rise. At 60 Hz skip had 0 candidates in the logs.

After a run, `$W/tools/measure/frames split LOG` prints the split. The pair comparison removes heat/order bias; one run each is only an early look.

### P-7 idle

With the session open at rest and no finger: `$W/tools/measure/frames --out $R/phone/$1-idle idle` (10 s). It must report 0 frames in 10 s. Run it once with `patches1-8-fix3`; the earlier probes already passed both session and Hub. Also leave the app open 10 s on Hub.

## 2. Look and feel (more important than before for patch 8)

1. **Fling and drag**: the list must not jump or lag; compare `patches1-8-fix3` with `patches1-7-wave10` side by side. Touch move events are still coalesced on the main thread and flushed before the tick; a lost or doubled move is a bug, and the drag must not leave one refresh in two empty. `fix3` now draws on `moveWaiting` even with `pending=false` and requests a frame on promotion and on `addBatch`.
2. **Typing**: open the composer, type English and Persian, move the caret, send. While BloodEditor has focus editor-state frames go through the main clock (D-145); check typing does not lag or drop characters, and the keyboard does not flicker.
3. **Keyboard show/hide, search field, back gesture**: open and close the IME several times, rotate once, leave and return to the app, open a sheet. No old frame, torn frame or stuck frame.
4. **Hidden**: press Home, wait, return. No frame while hidden; a frame after return.
5. **TalkBack** (still open from earlier waves): scroll past 30 rows; rows must be read and follow the selection.
6. **Pixels**: still open from wave 9 — equal pixels on the Adreno, and the look of a fling with 4 images. D-146 only drops off-screen rows beyond 160 dp behind the scroll direction; nothing visible should change.

## 3. If `patches1-8-fix3` is worse

Stop after the first paired run and keep both logs. The likely places are `main_us`/`ready_us` (render-thread scheduling), `start_us` with low `main_us` (worker busy in `advanceFling`/drain), drag/move cadence (the `moveFlushPending`/`nextMove` path), or IME/editor behavior in section 2. Restore the product release build at the end:

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86.
