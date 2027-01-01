# Wave 11 on the phone: P-5 with frames starting on the render thread

**I ran none of this.** Use Agent Phone, never raw adb. One P-5 run takes about 1.5 minutes. The probe format is the wave 10 one (same fields); after D-145 the field printed as `main_us` is the time from the vsync until the **render thread** begins the frame, not the main thread (there is no main-thread start any more). `PERFORMANCE.md` §7 and `tools/measure/_measure.py` say so.

**Wave 11 has now run once on the phone with the first probe.** It cut late frames at 120 Hz but doubled `missed_vsyncs` (76/75 against 31/43) and failed 60 Hz at 3.54% with missed 29 where patches 1–7 passed at 0.12–0.48%. The cause was the drag deferral loop in patch 8, fixed in the corrected probe below; those logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and are summarised in `REPORT.md` §2a. The **first probe is kept** for comparison; use the **`-fix` probe** for every new wave 11 run.

| APK in `measure/` | What it holds |
| --- | --- |
| `…-session_1000-probe-patches1-7-wave10.apk` | The wave 10 `patches1-7` probe: patches 1–7, product D-138, same probe fields. The baseline for paired runs. SHA-256 `6a88debd…` |
| `…-session_1000-probe-patches1-8.apk` | The **first** wave 11 probe (before the drag fix; SHA-256 `5c0daa65…`). Its phone logs are the 120 Hz 7.69/8.15% and 60 Hz 3.54% runs. Keep for that comparison only; **do not use for new runs** |
| `…-session_1000-probe-patches1-8-fix.apk` | **Corrected wave 11 probe** (SHA-256 `38aa23e8…`): patches 1–8 with the drag deferral fix (D-145 correction) and product D-146 (trailing window 160 dp, indexed settling). Optional D-144 fling-tail is **not** in it |

All have the same package, version and throwaway key and replace each other and the product. `measure/SHA256SUMS` lists the hashes.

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
put() { # patches1-8-fix | patches1-7-wave10 | patches1-8 (old)
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }
```

First open the 1,000-block session: `put patches1-8-fix`, then `$AP observe --json`, `$AP tap …` on the long sample session (it opens at its end). Then:

```bash
# 120 Hz, interleaved: patch 8 cannot be read from heat
put patches1-7-wave10; p5 patches1-7-wave10 120
put patches1-8-fix;    p5 patches1-8-fix 120
put patches1-8-fix;    p5 patches1-8-fix 120
put patches1-7-wave10; p5 patches1-7-wave10 120
# and repeat the block for a third run each if time allows

# 60 Hz: must stay ≤ 1% (ideally 0), missed 0
put patches1-8-fix; p5 patches1-8-fix 60
```

The old probe remains available as `put patches1-8` if a direct old/fix pair is wanted. Use `tools/measure/frames` of **this** copy (`$W/tools/measure/frames`); `frames split LOG` reads a saved log again. Exit 0 is within target, 1 over, 2 not measured (write down no number). Logs go to `$R/phone/`.

### What the fields should show

First wave 11 phone values are from the old probe (provisional, cable/warm: 2 runs at 120 Hz, 1 at 60 Hz); the fix should restore the baseline behaviour while keeping the late gain.

| Field | Baseline (`patches1-7-wave10`, 120 Hz) | First `patches1-8` (before fix) | `patches1-8-fix` should say |
| --- | --- | --- | --- |
| `images` | 4 | 4 | 4 |
| `refresh_hz` | 120.0 | 120.0 (60 Hz run: 60.0) | 120.0 / 60.0 as set |
| `start_us` median / p95 | 1.67–1.97 / 3.7–5.5 ms | 1.39–1.48 / 3.8–4.2 ms | stay near the first probe's lower start (roughly 1.3–1.6 ms median) |
| `main_us` median / p95 | 0.90–1.08 / 2.0–3.9 ms (was main thread) | 1.00–1.07 / 3.3–3.6 ms (now render-thread start) | stay roughly 1 ms; it did not fall by itself in the first probe |
| `blood_us`, `host_us` | median 1.1–1.4 / 0.4–0.5 ms; p95 3–4 / 1.3–1.4 ms | unchanged (~1.1 / 0.43–0.45 ms) | unchanged; D-146 is the only product change |
| `ready_us` | p95 1.1–1.9 ms | p95 1.3–1.5 ms | same or lower |
| `late` | 53 / 126 | 51 / 54 | stay near 51–54 at 120 Hz |
| `missed_vsyncs` | 31 / 43 at 120 Hz; 0 at 60 Hz (0.12–0.48% pass) | **76 / 75 at 120 Hz; 29 at 60 Hz** | **120 Hz back near the baseline 31–43; 60 Hz 0 (missed must vanish)** |
| `late_start` / `late_behind` | 43–102 / 19–59 | 43 / 17–23 | stay lower than baseline |
| `late_own` | 10–24 | 8–11 | similar |
| `held`, `wait_us` | held 109–173, wait median 0.33–0.46 ms | held 127–140, wait median 0.48–0.49 ms | low, similar |
| `over_pct` | 5.09 / 10.29 at 120 Hz | 7.69 / 8.15 at 120 Hz; 3.54 at 60 Hz | 60 Hz ≤1% again; 120 Hz lower than the first patch 8 but **≤1 is not promised** (host replay ~3.2–4.2%; floor 0.74–1.05%) |

If 60 Hz still has misses in the drags, stop and keep the log: the deferral fix did not cover that path. If 120 Hz missed stays near 75 while late stays ~51, keep the log too. Record every run including worse ones.

After a run, `$W/tools/measure/frames split LOG` prints the split. The pair comparison removes heat/order bias; one run each is only an early look.

### P-7 idle

With the session open at rest and no finger: `$W/tools/measure/frames --out $R/phone/$1-idle idle` (10 s). It must report 0 frames in 10 s. Run it once with `patches1-8-fix` (D-145 moved frame scheduling; idle must stay free; the old probe already passed both session and Hub). Also leave the app open 10 s on Hub.

## 2. Look and feel (more important than before for patch 8)

1. **Fling and drag**: the list must not jump or lag; compare `patches1-8-fix` with `patches1-7-wave10` side by side. Touch move events are still coalesced on the main thread and flushed before the tick; a lost or doubled move is a bug, and the drag must not leave one refresh in two empty.
2. **Typing**: open the composer, type English and Persian, move the caret, send. While BloodEditor has focus editor-state frames go through the main clock (D-145); check typing does not lag or drop characters, and the keyboard does not flicker.
3. **Keyboard show/hide, search field, back gesture**: open and close the IME several times, rotate once, leave and return to the app, open a sheet. No old frame, torn frame or stuck frame.
4. **Hidden**: press Home, wait, return. No frame while hidden; a frame after return.
5. **TalkBack** (still open from earlier waves): scroll past 30 rows; rows must be read and follow the selection.
6. **Pixels**: still open from wave 9 — equal pixels on the Adreno, and the look of a fling with 4 images. D-146 only drops off-screen rows beyond 160 dp behind the scroll direction; nothing visible should change.

## 3. If `patches1-8-fix` is worse

Stop after the first paired run and keep both logs. The likely places are `main_us`/`ready_us` (render-thread scheduling), `start_us` with low `main_us` (worker busy in `advanceFling`/drain), drag/move cadence (the new claim path), or IME/editor behavior in section 2. Restore the product release build at the end:

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86.
