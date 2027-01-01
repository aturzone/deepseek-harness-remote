# Wave 11 on the phone: P-5 with frames starting on the render thread

**I ran none of this.** Use Agent Phone, never raw adb. One P-5 run takes about 1.5 minutes. The probe format is the wave 10 one (same fields); after D-145 the field printed as `main_us` is the time from the vsync until the **render thread** begins the frame, not the main thread (there is no main-thread start any more). `PERFORMANCE.md` §7 and `tools/measure/_measure.py` say so.

**Five rounds of phone results are in.** The first `patches1-8` probe cut late frames but doubled `missed_vsyncs` at 120 Hz (76/75 against 31/43) and failed 60 Hz at 3.54% (29 missed). The first fix `patches1-8-fix` still missed 85/26 at 120/60 Hz. The second fix `patches1-8-fix2` cut that to 70/14 missed, but 60 Hz still failed at 1.95% and 120 Hz was 10.54% against 9.11%. The third fix `patches1-8-fix3` cut that to 11 missed at 60 Hz (1.57%) and 72 at 120 Hz (11.05% against 10.41% baseline). The fourth fix `patches1-8-fix4` **passed 60 Hz at 0.24% with 0 missed** (late 2, 827 frames) but wrecked 120 Hz: 18.24% against 4.81% cooled baseline and 20.63% against 9.63% in the reverse pair (work p95 11.2–14.0 ms, missed 71–108), because it sent every drag frame to main with a possible 1 ms retry. `fix5` removes that path: it keeps the next drag frame pending without a main round trip, and a move arriving before the vsync still takes the normal `moveWaiting`/`deferForMove` flush. **Current probe: `patches1-8-fix5`**. Logs are in `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` and summarised in `REPORT.md` §2a–2e.

| APK in `measure/` | What it holds | SHA-256 |
| --- | --- | --- |
| `…-session_1000-probe-patches1-7-wave10.apk` | Wave 10 `patches1-7` baseline: patches 1–7, product D-138, same probe fields | `6a88debd…` |
| `…-session_1000-probe-patches1-8.apk` | First wave 11 probe before any fix: round 1 regression (late cut, missed doubled; 60 Hz 3.54%) | `5c0daa65…` |
| `…-session_1000-probe-patches1-8-fix.apk` | First drag fix (b04358e); round 2 still dropped every second drag refresh | `38aa23e8…` |
| `…-session_1000-probe-patches1-8-fix2.apk` | Second fix (55fbcdf, `nextMove` boundary); round 3 missed 70/14, 60 Hz 1.95% | `5ee6669b…` |
| `…-session_1000-probe-patches1-8-fix2-noskip.apk` | Previous fix with patch 6 `skip` disabled (kept for history) | `35a6eb0d…` |
| `…-session_1000-probe-patches1-8-fix3.apk` | Third fix (634d209, drop gate/requests); round 4 missed 72/11, 60 Hz 1.57% | `3ec61ddc…` |
| `…-session_1000-probe-patches1-8-fix3-noskip.apk` | `fix3` with patch 6 `skip` disabled (kept as diagnostic) | `9e5598d6…` |
| `…-session_1000-probe-patches1-8-fix4.apk` | Fourth fix (80eb345, per-drag-frame main flush + retry); round 5: 60 Hz pass 0.24%, 120 Hz 18.24–35.88% | `f616d442…` |
| `…-session_1000-probe-patches1-8-fix5.apk` | **Current probe**: patches 1–8 with pending drag frames and no extra main round trip; product D-146. Optional D-144 fling-tail is **not** in it | `ac26e3f3074a8ee9c7377adbf1fcbb8bb405af28cfbc0361610c1ff87de0bdd0` |

All have the same package, version and throwaway key and replace each other and the product. `measure/SHA256SUMS` lists all nine.

## Before

- Battery above 50%, saver off, reduced motion off, **off the cable**, below 38 °C; otherwise the tool marks the run provisional. Run the builds **in turn** and interleave the pairs; heat moved wave 9 by several points. The phone is warm right now (~44 °C), so timed pairs are essential.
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
put() { # patches1-8-fix5 | patches1-7-wave10 | older probes
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }
```

First open the 1,000-block session: `put patches1-8-fix5`, then `$AP observe --json`, `$AP tap …` on the long sample session (it opens at its end). Then:

```bash
# 60 Hz: must stay ≤ 1% with missed 0 (fix4 passed at 0.24%)
put patches1-8-fix5; p5 patches1-8-fix5 60
put patches1-8-fix5; p5 patches1-8-fix5 60

# 120 Hz, interleaved: fix4 failed by overhead, so compare against baseline in both orders
put patches1-7-wave10;  p5 patches1-7-wave10 120
put patches1-8-fix5;    p5 patches1-8-fix5 120
put patches1-8-fix5;    p5 patches1-8-fix5 120
put patches1-7-wave10;  p5 patches1-7-wave10 120
```

Use `tools/measure/frames` of **this** copy (`$W/tools/measure/frames`); `frames split LOG` reads a saved log again. Exit 0 is within target, 1 over, 2 not measured (write down no number). Logs go to `$R/phone/`.

### What the fields should show

Observed values from the five failed/partly passing rounds (provisional cable/warm):

| Field | Baseline `patches1-7-wave10` | `fix2` | `fix3` | `fix4` observed | `fix5` should say |
| --- | --- | --- | --- | --- | --- |
| `images` | 4 | 4 | 4 | 4 | 4 |
| `refresh_hz` | 120.0 (60.0 in 60 runs) | 120 / 60 | 120 / 60 | 120 / 60 | as set |
| `start_us` median / p95 | 1.67–1.97 / 3.5–5.5 ms | — | 1.58 / 4.80 at 120; 1.60 / 2.94 at 60 | p95 6.2–7.8 at 120 (baseline 3.5–5.2) | back to ~1.5–1.7 / ~4–5 ms at 120 |
| `main_us` median / p95 | 0.90–1.08 / 2.0–3.9 ms | — | 1.12 / 4.10 at 120; 1.20 / 2.79 at 60 | — | near 1.1–1.2 ms |
| `blood_us`, `host_us` | median 1.1–1.4 / 0.4–0.5 ms | unchanged | unchanged | unchanged | unchanged; D-146 only |
| `late` | 51 / 110 / 126 etc at 120; 2 at 60 | 101 at 120; 2 at 60 | 108 at 120; 2 at 60 | 219–412 at 120; 2 at 60 | near 108 or lower at 120; ~2 at 60 |
| `missed_vsyncs` | 28–47 at 120; 0 at 60 | 70 at 120; 14 at 60 | 72 at 120; 11 at 60 | 71–170 at 120; **0 at 60** | **60 Hz 0 (≤1% pass); 120 Hz back near baseline 28–47** |
| `interval_us` p95 | ~8.4 ms at 120 | ~8.45 ms at 120 (sporadic 2P gaps) / 16.8 at 60 | 8.47 ms at 120; 16.75 ms at 60 | 8.45–16.67 ms at 120; 16.76 ms at 60 | ~8.4 ms at 120; ~16.8 ms at 60 |
| `late_own` / `late_start` / `late_behind` | 10–24 / 41–130 / 55–76 | 17 / 84 / 50 at 120 | 16 / 92 / 55 at 120; 2 / 0 / 0 at 60 | late_start 179–327 at 120 | keep lower `late_start` from patch 8 |
| `held`, `wait_us` | held 109–173, wait 0.33–0.46 ms | — | held 145 at 120; 0.53 ms wait | — | similar low |
| `work_us` p95 | 7.3–9.4 ms at 120 | — | — | 11.2–14.0 at 120 | back near baseline 7–10 ms |
| `ready_us` p95 | 1.4–1.7 ms at 120 | — | — | 3.0–3.4 at 120 | back near baseline 1.4–1.8 ms |
| `over_pct` | 4.81–10.41 (cooled pairs) at 120 | 10.54 at 120; 1.95 at 60 | 11.05 at 120; 1.57 at 60 | **18.24–20.63 (cooled), 35.88 (hot) at 120; 0.24 at 60 PASS** | 60 Hz ≤1% pass again; 120 Hz back near baseline, not worse from patch 8 overhead; **≤1 not promised** (replay 3.2–4.2%, floor 0.74–1.05%) |

If 60 Hz shows any missed refresh, stop and keep the log. If 120 Hz is still 18% or `work_us`/`ready_us` p95 stay like `fix4` (start p95 >6 ms, missed >70), keep the paired logs; that would point at patch 8 beyond the removed drag path. Record every run including worse ones.

After a run, `$W/tools/measure/frames split LOG` prints the split. The pair comparison removes heat/order bias; two runs each is only an early look.

### P-7 idle

With the session open at rest and no finger: `$W/tools/measure/frames --out $R/phone/$1-idle idle` (10 s). It must report 0 frames in 10 s. Run it once with `patches1-8-fix5`; the earlier probes already passed both session and Hub. Also leave the app open 10 s on Hub. A stationary finger held still after a drag must draw nothing either (JVM `Hold` checks this).

## 2. Look and feel (more important than before for patch 8)

1. **Fling and drag**: the list must not jump or lag; compare `patches1-8-fix5` with `patches1-7-wave10` side by side. Touch move events are still coalesced on the main thread and flushed before the tick; a lost or doubled move is a bug, and the drag must not leave one refresh in two empty. `fix5` keeps the next drag frame pending after touch input without a main round trip; a move arriving before the vsync still uses the normal flush, and a stationary hold must stop drawing.
2. **Typing**: open the composer, type English and Persian, move the caret, send. While BloodEditor has focus editor-state frames go through the main clock (D-145); check typing does not lag or drop characters, and the keyboard does not flicker.
3. **Keyboard show/hide, search field, back gesture**: open and close the IME several times, rotate once, leave and return to the app, open a sheet. No old frame, torn frame or stuck frame.
4. **Hidden**: press Home, wait, return. No frame while hidden; a frame after return.
5. **TalkBack** (still open from earlier waves): scroll past 30 rows; rows must be read and follow the selection.
6. **Pixels**: still open from wave 9 — equal pixels on the Adreno, and the look of a fling with 4 images. D-146 only drops off-screen rows beyond 160 dp behind the scroll direction; nothing visible should change.

## 3. If `patches1-8-fix5` is worse

Stop after the first paired run and keep both logs. The likely places are `start_us`/`ready_us`/`work_us` if the 120 Hz regression persists (not `fix4`'s drag deferral), `main_us` with low `start_us`, drag/move cadence, or IME/editor behavior in section 2. Restore the product release build at the end:

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86.
