# Wave 11 on the phone: P-5 with frames starting on the render thread

**I ran none of this.** Use Agent Phone, never raw adb. One P-5 run takes about 1.5 minutes. The probe format is the wave 10 one (same fields); after D-145 the field printed as `main_us` is the time from the vsync until the **render thread** begins the frame, not the main thread (there is no main-thread start any more). `PERFORMANCE.md` §7 and `tools/measure/_measure.py` say so.

**Four rounds of phone results are in.** The first `patches1-8` probe cut late frames but doubled `missed_vsyncs` at 120 Hz (76/75 against 31/43) and failed 60 Hz at 3.54% (29 missed). The first fix `patches1-8-fix` still missed 85/26 at 120/60 Hz (every second refresh in drags). The second fix `patches1-8-fix2` cut that to 70/14 missed, but 60 Hz still failed at 1.95% and 120 Hz was 10.54% against 9.11%. The third fix `patches1-8-fix3` cut that to **11 missed at 60 Hz** (1.57%) and **72 at 120 Hz** (11.05% against 10.41% baseline), leaving one or two 2-period gaps per fling: a drag MOVE reached main just after the render-thread vsync, the active-input-armed vsync had `pending=false && moveWaiting=false`, and it was dropped. `fix4` keeps the drag frame pending and flushes it on main so the move that arrives just after the vsync is included in that refresh; an empty pending tick cannot present anyway. It clears on lift, so a stationary hold draws no frames and idle stays 0. **Current probe: `patches1-8-fix4`**. Logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and summarised in `REPORT.md` §2a–2d.

| APK in `measure/` | What it holds | SHA-256 |
| --- | --- | --- |
| `…-session_1000-probe-patches1-7-wave10.apk` | Wave 10 `patches1-7` baseline: patches 1–7, product D-138, same probe fields | `6a88debd…` |
| `…-session_1000-probe-patches1-8.apk` | First wave 11 probe before any fix: round 1 regression (late cut, missed doubled; 60 Hz 3.54%) | `5c0daa65…` |
| `…-session_1000-probe-patches1-8-fix.apk` | First drag fix (b04358e); round 2 still dropped every second drag refresh | `38aa23e8…` |
| `…-session_1000-probe-patches1-8-fix2.apk` | Second fix (55fbcdf, `nextMove` boundary); round 3 missed 70/14, 60 Hz 1.95% | `5ee6669b…` |
| `…-session_1000-probe-patches1-8-fix2-noskip.apk` | Previous fix with patch 6 `skip` disabled (kept for history) | `35a6eb0d…` |
| `…-session_1000-probe-patches1-8-fix3.apk` | Third fix (634d209, drop gate/requests); round 4 missed 72/11, 60 Hz 1.57% | `3ec61ddc…` |
| `…-session_1000-probe-patches1-8-fix3-noskip.apk` | `fix3` with patch 6 `skip` disabled (kept as diagnostic) | `9e5598d6…` |
| `…-session_1000-probe-patches1-8-fix4.apk` | **Current probe**: patches 1–8 with the drag-frame main flush (a move arriving just after the vsync is drawn at that refresh) and product D-146. Optional D-144 fling-tail is **not** in it | `f616d44252c4e9e1fe4c566b48cf9fe0ef8853af806ecd1bba988feda3b86268` |

All have the same package, version and throwaway key and replace each other and the product. `measure/SHA256SUMS` lists all eight.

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
put() { # patches1-8-fix4 | patches1-7-wave10 | older probes
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }
```

First open the 1,000-block session: `put patches1-8-fix4`, then `$AP observe --json`, `$AP tap …` on the long sample session (it opens at its end). Then:

```bash
# 120 Hz, interleaved: patch 8 cannot be read from heat
put patches1-7-wave10;  p5 patches1-7-wave10 120
put patches1-8-fix4;    p5 patches1-8-fix4 120
put patches1-8-fix4;    p5 patches1-8-fix4 120
put patches1-7-wave10;  p5 patches1-7-wave10 120

# 60 Hz: must stay ≤ 1% (ideally 0 missed)
put patches1-8-fix4; p5 patches1-8-fix4 60
put patches1-8-fix4; p5 patches1-8-fix4 60
```

Use `tools/measure/frames` of **this** copy (`$W/tools/measure/frames`); `frames split LOG` reads a saved log again. Exit 0 is within target, 1 over, 2 not measured (write down no number). Logs go to `$R/phone/`.

### What the fields should show

Observed values from the four failed rounds (provisional cable/warm):

| Field | Baseline `patches1-7-wave10` | `patches1-8` | `fix` | `fix2` | `fix3` observed | `fix4` should say |
| --- | --- | --- | --- | --- | --- | --- |
| `images` | 4 | 4 | 4 | 4 | 4 | 4 |
| `refresh_hz` | 120.0 (60.0 in 60 runs) | 120 / 60 | 120 / 60 | 120 / 60 | 120 / 60 | as set |
| `start_us` median / p95 | 1.67–1.97 / 3.7–5.5 ms | 1.39–1.48 / 3.8–4.2 ms | 1.60 / 4.5 ms at 120 | — | 1.58 / 4.80 at 120; 1.60 / 2.94 at 60 | near 1.5–1.7 ms |
| `main_us` median / p95 | 0.90–1.08 / 2.0–3.9 ms | 1.00–1.07 / 3.3–3.6 ms | 1.15 / 3.9 ms at 120 | — | 1.12 / 4.10 at 120; 1.20 / 2.79 at 60 | near 1.1–1.2 ms |
| `blood_us`, `host_us` | median 1.1–1.4 / 0.4–0.5 ms | unchanged | unchanged | unchanged | unchanged | unchanged; D-146 only |
| `late` | 53 / 126 / 154 / 112 / 126 (five 120 runs) | 51 / 54 | 104 at 120 | 101 at 120; 2 at 60 | 108 at 120; 2 at 60 | stay near 108 at 120; ~0–2 at 60 |
| `missed_vsyncs` | 31 / 43 / 35 / 38 / 45 at 120; 0 at 60 | **76 / 75** at 120; **29** at 60 | **85** at 120; **26** at 60 | **70** at 120; **14** at 60 | **72** at 120; **11** at 60 | **60 Hz 0 (≤1% pass); 120 Hz toward baseline 31–45** |
| `interval_us` p95 | ~8.4 ms at 120 | ~8.4 ms | **16.6 ms** at 120 | ~8.45 ms at 120 (sporadic 2P gaps) / 16.8 at 60 | 8.47 ms at 120; 16.75 ms at 60 | ~8.4 ms at 120; ~16.8 ms at 60 |
| `late_own` / `late_start` / `late_behind` | 15–24 / 97–130 / 55–76 | 8–11 / 43 / 17–23 | 28 / 76 / 44 at 120 | 17 / 84 / 50 at 120 | 16 / 92 / 55 at 120; 2 / 0 / 0 at 60 | keep lower `late_start` from patch 8 |
| `held`, `wait_us` | held 109–173, wait 0.33–0.46 ms | held 127–140 | held 138 | — | held 145 at 120; 0.53 ms wait | similar low |
| `over_pct` | 5.09 / 10.29 / 11.54 / 9.11 / 10.41 at 120 | 7.69 / 8.15 at 120; 3.54 at 60 | 11.73 at 120; 3.39 at 60 | 10.54 at 120; 1.95 at 60 | 11.05 at 120; 1.57 at 60 | 60 Hz ≤1% again; 120 Hz lower than fix3; **≤1 not promised** (replay 3.3–4.2%, floor 0.74–1.05%) |

At 60 Hz the two late frames in fix3 were the same frames flagged as missed; with `fix4` expect missed 0 and late still ~2 (≤0.3% over). If 60 Hz still shows drag misses (or `interval_us` p95 near 33 ms), stop and keep the log. If 120 Hz missed stays near 72 or p95 stays ~16 ms, keep that log too. Record every run including worse ones.

After a run, `$W/tools/measure/frames split LOG` prints the split. The pair comparison removes heat/order bias; two runs each is only an early look.

### P-7 idle

With the session open at rest and no finger: `$W/tools/measure/frames --out $R/phone/$1-idle idle` (10 s). It must report 0 frames in 10 s. Run it once with `patches1-8-fix4`; the earlier probes already passed both session and Hub. Also leave the app open 10 s on Hub. A stationary finger held still after a drag must draw nothing either (JVM `Hold` checks this).

## 2. Look and feel (more important than before for patch 8)

1. **Fling and drag**: the list must not jump or lag; compare `patches1-8-fix4` with `patches1-7-wave10` side by side. Touch move events are still coalesced on the main thread and flushed before the tick; a lost or doubled move is a bug, and the drag must not leave one refresh in two empty. `fix4` keeps the next drag frame pending after a touch event and flushes a move that arrives just after the render-thread vsync on main before the tick; a stationary hold must stop drawing.
2. **Typing**: open the composer, type English and Persian, move the caret, send. While BloodEditor has focus editor-state frames go through the main clock (D-145); check typing does not lag or drop characters, and the keyboard does not flicker.
3. **Keyboard show/hide, search field, back gesture**: open and close the IME several times, rotate once, leave and return to the app, open a sheet. No old frame, torn frame or stuck frame.
4. **Hidden**: press Home, wait, return. No frame while hidden; a frame after return.
5. **TalkBack** (still open from earlier waves): scroll past 30 rows; rows must be read and follow the selection.
6. **Pixels**: still open from wave 9 — equal pixels on the Adreno, and the look of a fling with 4 images. D-146 only drops off-screen rows beyond 160 dp behind the scroll direction; nothing visible should change.

## 3. If `patches1-8-fix4` is worse

Stop after the first paired run and keep both logs. The likely places are `main_us`/`ready_us` (render-thread scheduling or the 1 ms flush retry), `start_us` with low `main_us` (worker busy in `advanceFling`/drain), drag/move cadence (the `dragFrameWaiting`/`flushDragFrame` path), or IME/editor behavior in section 2. Restore the product release build at the end:

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86.
