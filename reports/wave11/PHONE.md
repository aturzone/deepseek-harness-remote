# Wave 11 on the phone: P-5 with frames starting on the render thread

**I ran none of this.** Use Agent Phone, never raw adb. One P-5 run takes about 1.5 minutes. The probe format is the wave 10 one (same fields); after D-145 the field printed as `main_us` is the time from the vsync until the **render thread** begins the frame, not the main thread (there is no main-thread start any more). `PERFORMANCE.md` §7 and `tools/measure/_measure.py` say so.

**Two rounds of phone results are in.** The first `patches1-8` probe cut late frames but doubled `missed_vsyncs` at 120 Hz (76/75 against 31/43) and failed 60 Hz at 3.54% (29 missed). The first fix (`patches1-8-fix`, b04358e) still missed 85 at 120 Hz (adjacent baseline 35; late 104 against 154) and failed 60 Hz at 3.39% (26 missed; late 2): every second refresh was dropped during each drag. The cause was the deferred move flush swallowing post-vsync MOVEs and then dropping the armed next vsync while `pending=false`; the second fix keeps a `nextMove` buffer so moves that arrive after the flush boundary go to the following frame. The **current probe is `patches1-8-fix2`**; `patches1-7-wave10` is the adjacent baseline; `patches1-8-fix2-noskip` is the same with patch 6's `FrameBacklog.skip` disabled for comparison. Logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and summarised in `REPORT.md` §2a/2b.

| APK in `measure/` | What it holds | SHA-256 |
| --- | --- | --- |
| `…-session_1000-probe-patches1-7-wave10.apk` | Wave 10 `patches1-7` baseline: patches 1–7, product D-138, same probe fields | `6a88debd…` |
| `…-session_1000-probe-patches1-8.apk` | First wave 11 probe before any fix: patches 1–8, D-146; its two 120 Hz runs and 60 Hz run are the first regression | `5c0daa65…` |
| `…-session_1000-probe-patches1-8-fix.apk` | First drag fix (deferred frame claims and does not re-defer); its phone run still dropped every second refresh in drags | `38aa23e8…` |
| `…-session_1000-probe-patches1-8-fix2.apk` | **Current corrected probe**: patches 1–8 with the move-flush boundary fix (`nextMove`, `moveFlushPending`, `flushMoves`) and product D-146. Optional D-144 fling-tail is **not** in it | `5ee6669b…` |
| `…-session_1000-probe-patches1-8-fix2-noskip.apk` | Diagnostic: `fix2` with patch 6's `FrameBacklog.skip()` changed to `return false` so catch-up frames are always drawn. Not the committed series; test only | `35a6eb0d…` |

All have the same package, version and throwaway key and replace each other and the product. `measure/SHA256SUMS` lists all five.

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
put() { # patches1-8-fix2 | patches1-7-wave10 | patches1-8-fix2-noskip | older probes
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }
```

First open the 1,000-block session: `put patches1-8-fix2`, then `$AP observe --json`, `$AP tap …` on the long sample session (it opens at its end). Then:

```bash
# 120 Hz, interleaved: patch 8 cannot be read from heat
put patches1-7-wave10;  p5 patches1-7-wave10 120
put patches1-8-fix2;    p5 patches1-8-fix2 120
put patches1-8-fix2;    p5 patches1-8-fix2 120
put patches1-7-wave10;  p5 patches1-7-wave10 120

# 60 Hz: must stay ≤ 1% (ideally 0), missed 0
put patches1-8-fix2; p5 patches1-8-fix2 60

# Optional skip comparison, same rate, paired:
put patches1-8-fix2-noskip; p5 patches1-8-fix2-noskip 120
put patches1-8-fix2;        p5 patches1-8-fix2 120
put patches1-8-fix2-noskip; p5 patches1-8-fix2-noskip 60
# and a repeat block if time allows
```

Use `tools/measure/frames` of **this** copy (`$W/tools/measure/frames`); `frames split LOG` reads a saved log again. Exit 0 is within target, 1 over, 2 not measured (write down no number). Logs go to `$R/phone/`.

### What the fields should show

Observed values from the two failed rounds (provisional cable/warm) and what `fix2` should restore:

| Field | Baseline (`patches1-7-wave10`, 120 Hz) | First `patches1-8` | First fix `patches1-8-fix` | `patches1-8-fix2` should say |
| --- | --- | --- | --- | --- |
| `images` | 4 | 4 | 4 | 4 |
| `refresh_hz` | 120.0 | 120.0 / 60.0 | 120.0 / 60.0 | 120.0 / 60.0 as set |
| `start_us` median / p95 | 1.67–1.97 / 3.7–5.5 ms | 1.39–1.48 / 3.8–4.2 ms | 1.60 / 4.5 ms at 120; 1.60 / 2.9 ms at 60 | stay near 1.4–1.7 ms |
| `main_us` median / p95 | 0.90–1.08 / 2.0–3.9 ms (was main thread) | 1.00–1.07 / 3.3–3.6 ms | 1.15 / 3.9 ms at 120 | stay roughly 1–1.2 ms |
| `blood_us`, `host_us` | median 1.1–1.4 / 0.4–0.5 ms | unchanged | unchanged | unchanged; D-146 is the only product change |
| `late` | 53 / 126 / 154 (three runs) | 51 / 54 | 104 at 120; 2 at 60 | stay near 104 at 120 (or lower); ~0–2 at 60 |
| `missed_vsyncs` | 31 / 43 / 35 at 120; 0 at 60 | **76 / 75 at 120; 29 at 60** | **85 at 120; 26 at 60** | **120 back near the baseline 31–43** (all moved to next refresh); **60 Hz 0 (≤1% pass)** |
| `interval_us` median / p95 | 8.33 / 8.4 ms | 8.33 / 8.4 ms | 8.33 / **16.6 ms** (half cadence in drag) | median 8.33, p95 back near 8.4 ms at 120; 16.67 / ~16.8 at 60 |
| `late_own` / `late_start` / `late_behind` | 10–24 / 43–102 / 19–59 | 8–11 / 43 / 17–23 | 28 / 76 / 44 at 120 | keep the lower `late_start` from patch 8 |
| `held`, `wait_us` | held 109–173, wait median 0.33–0.46 ms | held 127–140, wait 0.48–0.49 ms | held 138, wait 0.54 ms at 120 | similar |
| `over_pct` | 5.09 / 10.29 / 11.54 at 120 | 7.69 / 8.15 at 120; 3.54 at 60 | 11.73 at 120; 3.39 at 60 | 60 Hz ≤1% again; 120 Hz lower than the first patch 8 only if late behaves; **≤1 is not promised** (host replay ~3.2–4.2%; floor 0.74–1.05%) |

If 60 Hz still shows misses in the drags (or `interval_us` p95 near 33 ms), the move boundary fix did not cover the path: stop and keep the log. If 120 Hz missed stays near 85 or p95 stays 16 ms, keep that log too. Record every run including worse ones.

**The no-skip comparison:** `patches1-8-fix2-noskip` only changes `FrameBacklog.skip()` to return false. If the saved ~35 baseline misses at 120 Hz are mostly catch-up frames that patch 6 skipped, this variant should lower `missed_vsyncs`; watch `late` too, because drawing a catch-up frame at a past vsync may turn a missed refresh into a late frame. The series keeps patch 6 unless the phone shows a clear win without a late rise. At 60 Hz skip had 0 candidates in the logs; it should not change the passing cadence.

After a run, `$W/tools/measure/frames split LOG` prints the split. The pair comparison removes heat/order bias; one run each is only an early look.

### P-7 idle

With the session open at rest and no finger: `$W/tools/measure/frames --out $R/phone/$1-idle idle` (10 s). It must report 0 frames in 10 s. Run it once with `patches1-8-fix2`; the old probes already passed both session and Hub. Also leave the app open 10 s on Hub.

## 2. Look and feel (more important than before for patch 8)

1. **Fling and drag**: the list must not jump or lag; compare `patches1-8-fix2` with `patches1-7-wave10` side by side. Touch move events are still coalesced on the main thread and flushed before the tick; a lost or doubled move is a bug, and the drag must not leave one refresh in two empty. The move flush now keeps a `nextMove` buffer so a move after the vsync boundary goes to the next frame.
2. **Typing**: open the composer, type English and Persian, move the caret, send. While BloodEditor has focus editor-state frames go through the main clock (D-145); check typing does not lag or drop characters, and the keyboard does not flicker.
3. **Keyboard show/hide, search field, back gesture**: open and close the IME several times, rotate once, leave and return to the app, open a sheet. No old frame, torn frame or stuck frame.
4. **Hidden**: press Home, wait, return. No frame while hidden; a frame after return.
5. **TalkBack** (still open from earlier waves): scroll past 30 rows; rows must be read and follow the selection.
6. **Pixels**: still open from wave 9 — equal pixels on the Adreno, and the look of a fling with 4 images. D-146 only drops off-screen rows beyond 160 dp behind the scroll direction; nothing visible should change.

## 3. If `patches1-8-fix2` is worse

Stop after the first paired run and keep both logs. The likely places are `main_us`/`ready_us` (render-thread scheduling), `start_us` with low `main_us` (worker busy in `advanceFling`/drain), drag/move cadence (the new `nextMove`/`moveFlushPending` path), or IME/editor behavior in section 2. Restore the product release build at the end:

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86.
