# Wave 11 on the phone: P-5 with frames starting on the render thread

**I ran none of this.** Use Agent Phone, never raw adb. One P-5 run takes about 1.5 minutes. The probe format is the wave 10 one (same fields); after D-145 the field printed as `main_us` is the time from the vsync until the **render thread** begins the frame, not the main thread (there is no main-thread start any more). `PERFORMANCE.md` §7 and `tools/measure/_measure.py` say so.

| APK in `measure/` | What it holds |
| --- | --- |
| `…-session_1000-probe-patches1-7-wave10.apk` | The wave 10 `patches1-7` probe: patches 1–7, product D-138, same probe fields. The baseline for paired runs |
| `…-session_1000-probe-patches1-8.apk` | **Wave 11**: patches 1–8 (patch 8 starts frames on the render thread, D-145) and product D-146 (trailing window 160 dp, indexed settling). Optional D-144 fling-tail is **not** in it |

Both have the same package, version and throwaway key and replace each other and the product. `measure/SHA256SUMS` lists them.

## Before

- Battery above 50%, saver off, reduced motion off, **off the cable**, below 38 °C; otherwise the tool marks the run provisional. Run the two builds **in turn** and interleave the pairs; heat moved wave 9 by several points.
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
put() { # patches1-8 | patches1-7-wave10
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }
```

First open the 1,000-block session: `put patches1-8`, then `$AP observe --json`, `$AP tap …` on the long sample session (it opens at its end). Then:

```bash
# 120 Hz, interleaved: patch 8 cannot be read from heat
put patches1-7-wave10; p5 patches1-7-wave10 120
put patches1-8;        p5 patches1-8 120
put patches1-8;        p5 patches1-8 120
put patches1-7-wave10; p5 patches1-7-wave10 120
# and repeat the block for a third run each if time allows

# 60 Hz: must stay ≤ 1% (ideally 0), missed 0
put patches1-8; p5 patches1-8 60
```

Use `tools/measure/frames` of **this** copy (`$W/tools/measure/frames`); `frames split LOG` reads a saved log again. Exit 0 is within target, 1 over, 2 not measured (write down no number). Logs go to `$R/phone/`.

### What the fields should show

| Field | Before (`patches1-7-wave10`, 120 Hz) | `patches1-8` should say | If not |
| --- | --- | --- | --- |
| `images` | 4 | 4 | Patch 7 still not giving 4: stop and keep the log |
| `refresh_hz` | 120.0 | 120.0 (60.0 in the 60 Hz run) | The mode was not set |
| `start_us` median / p95 | 1.90–2.00 / 5.1–5.8 ms | **lower**, roughly 0.4–1.5 ms median and p95 near 2–3 ms | If unchanged, the frame is not starting on the render thread |
| `main_us` median / p95 | 1.05–1.08 / 3.2–4.5 ms (was main thread) | now render-thread start: expect roughly 0.1–0.8 ms median and much smaller p95; the rest of `start_us` is worker scheduling/advanceFling | p95 still >2 ms means the render thread is busy/preempted before `drawFrameOnWorker` |
| `hand` (start − main − scrolled) | ~0.6 ms median | small, ~0.1–0.5 ms | Worker is still occupied by the previous frame's work |
| `blood_us`, `host_us` | median 1.3–1.4 / 0.46–0.47 ms; p95 3.8–4.1 / 1.3–1.4 ms | unchanged or a little better with D-146 | Stable is expected: this wave did not remove the CPU tail |
| `ready_us` | median 0, p95 ~2.0 ms | same or lower | High `ready_us` with high `blood` is the OS preempting the render thread |
| `late_start` / `late_behind` | 94–128 / 48–82 | **should fall the most** (patch 8 removes the main hop and catches the next vsync) | If `late_behind` stays high, look at `wait_us`/`present_us` (display queue) |
| `late_own` | 14–20 | may stay similar (window changes and CPU tail) | If it grows, D-146 or patch 8 needs another look |
| `held`, `wait_us` | 109–173, median 0.33–0.46 ms | stays low (~100–200, median <1 ms) | `held` high means patch 7/4 images regressed or GPU |
| `over_pct` | 8.75 / 8.79 / 11.11 | lower; **≤1 is not promised** (host replay says ~3.2–4.2%; the measured floor from rests is 0.74–1.05%) | Record every run including worse ones |

After a run, `$W/tools/measure/frames split LOG` prints the split. The pair comparison removes heat/order bias; one run each is only an early look.

### P-7 idle

With the session open at rest and no finger: `$W/tools/measure/frames --out $R/phone/$1-idle idle` (10 s). It must report 0 frames in 10 s. Run it once with `patches1-8` (D-145 moved frame scheduling; idle must stay free). Also leave the app open 10 s on Hub.

## 2. Look and feel (more important than before for patch 8)

1. **Fling and drag**: the list must not jump or lag; compare `patches1-8` with `patches1-7-wave10` side by side. Touch move events are still coalesced on the main thread and flushed before the tick; a lost or doubled move is a bug.
2. **Typing**: open the composer, type English and Persian, move the caret, send. While BloodEditor has focus editor-state frames go through the main clock (D-145); check typing does not lag or drop characters, and the keyboard does not flicker.
3. **Keyboard show/hide, search field, back gesture**: open and close the IME several times, rotate once, leave and return to the app, open a sheet. No old frame, torn frame or stuck frame.
4. **Hidden**: press Home, wait, return. No frame while hidden; a frame after return.
5. **TalkBack** (still open from earlier waves): scroll past 30 rows; rows must be read and follow the selection.
6. **Pixels**: still open from wave 9 — equal pixels on the Adreno, and the look of a fling with 4 images. D-146 only drops off-screen rows beyond 160 dp behind the scroll direction; nothing visible should change.

## 3. If `patches1-8` is worse

Stop after the first paired run and keep both logs. The likely places are `main_us`/`ready_us` (render-thread scheduling), `start_us` with low `main_us` (worker busy in `advanceFling`/drain), or IME/editor behavior in section 2. Restore the product release build at the end:

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86.
