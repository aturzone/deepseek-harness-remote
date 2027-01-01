# M0 status

State on 2027-01-01, version `0.0.15`. **M0 is not accepted.** S-6b/S-6c, the D-34 phone rows, P-3/P-7/P-13 (provisional) and the logo were run on the phone; the Attention widget was built in wave 5 and got partial real-launcher checks (`docs/acceptance/2027-01-01-wave5-qa.md`, `...-wave6-qa.md`). S-6/D-33, S-4 inputs, S-1/S-3, the rest of the widget checklist and the owner's acceptance are still open. Only the owner accepts M0.

## 1. Acceptance criteria (ROADMAP §3)

| Criterion | State | Proof, or what is missing |
| --- | --- | --- |
| `tools/build` from a clean clone; `tools/check`; guards fail on their examples | **Done on the host** | Fresh clone of `main` at `d1dc08a`: `tools/build sample` + `release`, full `tools/check` RC 0 (`clean-clone/` logs). All guard self-tests passed. Image goldens did not run |
| No WebView, JavaScript, DSH identity, Java library | **Done on the host** | `_apk.py` passes on release, sample and the three probe APKs. Repeat on the final APK |
| Hub, Connect, Session with approval, Settings and the Attention widget on the phone | **Partially checked; widget exists (B7) and was seen on the phone 2027-01-01** | Four screens seen earlier; Attention widget checked in dark/light/en/fa, needs-you, tap head/row, empty release (`docs/acceptance/2027-01-01-wave5-qa.md`); calm/stale/System/accent/resize/200%/TalkBack/P-13 checklist open |
| Owner has seen light, dark, English, Persian and approves | **Open: owner** | |
| New install is dark; Light and System apply at once and survive a restart | **Open: phone run** | Logic has host tests. The run on a phone set to light, with the process killed between choices, is not recorded |
| Accent: neutral default, custom per mode, live, survives, resets | **Open: phone run; the widget part is blocked** | As above; the widget is part of this criterion |
| A cut approval keeps Allow disabled | **Host tests; phone run open** | Cases `approval_cut` and `approval_cut_unavailable`, §4.6 |
| Harness marks move in all states; Q-5 | **Open: owner** | Q-5 is still open for harness marks |
| P-3, P-5, P-7, P-9 | **P-9 met; P-3/P-7 provisional pass on Hub (on cable, warm); P-5 not run with probe; P-1 over M1 target (1,533 ms)** | `docs/acceptance/2027-01-01-wave4-qa.md` §5, `measure/PHONE-RESULTS.md` |
| Six spikes recorded | **Open** | §1.1 |
| Record names the phone and its rates | **Open** | Phone: Xiaomi 2209116AG (sweet), 60 and 120 Hz (D-23, D-33). `docs/acceptance/M0.md` does not exist |

### 1.1 Spikes

| Spike | State |
| --- | --- |
| S-1 Notch | **Partial phone run 2027-01-01.** Code 30 stills clean at 4x in dark/light and mirrored RTL; code 31/32 captured. Motion 63.0% over, scroll 63.35% over at 60 Hz (provisional, cable+warm; boxes not triangle ground, D-33). 120 Hz not run; animation gate not passed |
| S-2 Headless | Passed (D-37). Widget text measurement is open |
| S-3 Threads | **Partial phone run 2027-01-01.** 10 s each mode: baseline ran; one-thread/two-thread/slices grew revision, torn=0 backwards=0 busy=0, no crash (two-thread `seen` trailed `revision` by 0–4). `tools/measure/frames scroll` failed because a probe line exceeded logcat's 1024-byte limit (#183); fixed on host (`PROBE_LINE=640`, several short lines per second) but not yet re-run/rebuild on the phone. S-3w (widget beside view) rebuilt with fixed probe (#183) and partially run on phone 2027-01-01: widget log runs=2215 none=0 different=0 bytes=1951 mean 16ms worst 45ms, no crash; baseline over 36.9–56.6% vs widget 49.0–53.2% (order/heat confounded; needs alternating order/120Hz/long run), not passed. No frame-pacing number, no long 150-fling, no 120 Hz. Still open; also depends on S-6(b)/D-33 |
| S-4 Text | Failed (D-34); see below |
| S-5 Accessibility | Native path passed (D-36). TalkBack by a person is open |
| S-6 Frame pacing | Failed (D-33); see below |

### S-6 / D-33

**S-6b run on the phone 2027-01-01; gate still missed.** At 60 Hz (median GPU µs / missed %): as-is 30,049 / 50.18; ground triangle (D-127 product) 18,390 / 2.71; ground + cards triangles 8,757 / 0.98; upstream short-shader patch 9,197 / 1.01; no cards 4,067 / 1.32; box ground no cards 12,347 / 0.39. At 120 Hz: 30,053 / 75.03; 18,417 / 57.56; 7,310 / 22.25; 7,658 / 7.17; 4,046 / 6.90; 12,342 / 49.63. Details and caveats in `docs/acceptance/2027-01-01-wave4-qa.md`.

**Correction (D-132):** S-6b's rounded missed% were optimistic; by time the product loses 19.2% at 60 Hz, the short-shader patch 14.4% at 120 Hz. **S-6c run on the phone 2027-01-01 (D-132):** at 120 Hz, today's product lost 59.35% (shown 59.43, over 78.24), GPU 18,420 µs; patch 1 only lost 10.84% / over 34.15 (GPU 7,659); patch 2 only wait-image 0 but GPU 18,483 → lost 58.08%; patches 1+2 lost 0.50% / shown 0.64% / over 6.41 (GPU 7,663, wait-image 0); patches 1+2+3 cleared_pct 100, GPU 6,249, lost 0.85 / shown 1.41 / over 6.69; no cards patch 2 lost 0.29 / shown 0.50 / over 1.14; mailbox shown_lost 4.49. At 60 Hz: product lost 21.35 / over 34.38; patch 1 (c/d) and 1+2+3 (e) 0 lost / 0 over (GPU 6,394 for e). Upstream patches 1+2 are validated on the phone (wait-image 15.7 ms → 0; lost 59 → 0.5%), patch 3 works on the phone and cuts GPU 7.66 → 6.25 ms; **strict P-5 over% at 120 Hz still 6.4–6.7%** (and 1.14% no cards) — residual to address upstream. Upstream issue + three patches: `reports/wave6/D-33/upstream-issue.md` (owner posts). P-5 of the product has not run. Owner decisions: cards as triangles (#178), carrying patches (I-14), posting the issue. D-33 stays open. After wave 7: decisions D-135 (no triangle cards), D-136 (staged patches 1+2 only on branch `team/blood-patches`, merge only if no usable upstream fix by 22 Jan and product gain shown), D-137 (upstream issue posted: https://github.com/anomalyco/blood/issues/14387). Product P-5 phone runs (provisional, cable/warm): 60 Hz unpatched over 45.7–55.4% (missed 6.9–8.4%) → patched 20.5–27.3% (missed 1.6–2.5%); 120 Hz unpatched 99.8–100% (missed 53.8–54.3%) → patched 98.7–99.2% (missed 32.9–34.4%). Gain real; P-5 still fails at both rates; product has own scroll work to profile (`docs/acceptance/2027-01-01-wave7-qa.md`). Fixes #184–#186 on main `65c3dd0`; branch not merged. **Wave 8 D-138 (windowed transcript) phone P-5 (provisional, cable/warm, 3 runs each):** 60 Hz unpatched over 45.7–55.4 → 10.8–12.9%; 60 Hz + patches 20.5–27.3 → **0.00–0.36% (PASS, 0 missed)**; 120 Hz unpatched 99.8–100 → 69.8–71.9%; 120 Hz + patches 98.7–99.2 → **51.3–52.1% over / 26.0–26.3% missed**; split at 120 Hz shows late_own 1–3 vs late_start 409–422 / late_behind 409–417 of 412–425 late frames, work median ~7.0 ms <8.33 ms, wait ~8.1 ms. So D-138 removes product work; 60 Hz needs patches 1+2 (branch unmerged pending 22 Jan); 120 Hz remains blocked by late starts behind the previous frame's present/display. Details `docs/acceptance/2027-01-01-wave8-qa.md`. **Wave 9 improved Blood (patches 1–6) phone P-5 (provisional, cable/warm):** 60 Hz passes (1+2 0.00%, 1–6 0.48%); 120 Hz drops from 51–52% to **8.8–9.0% (1–5)** and **7.5–14.8% (1–6)** over / 1.9–2.8% missed — still fails ≤1% (work p95 8.5–10.8 ms vs 8.33 ms). Patches 3–5 prove the GPU was the main 120 Hz limit; remaining tail is text/remaining shader plus queue. Details `docs/acceptance/2027-01-01-wave9-qa.md`. **Wave 10 patch 7 (4th swapchain image) phone P-5 (provisional, cable/warm, new probe):** 60 Hz passes (0.12%); 120 Hz patch 1–6 13.9–14.3% → **patch 1–7 8.75–11.11%** over / ~2% missed; `held` fell 1059–1112 → 109–173, `display_us` 2.6–3.0 ms → 95 µs, wait median ~0.4 ms. Still far above ≤1%: remaining tail is CPU/work (work p95 9.3–10.3 ms vs 8.33 ms) and start latency (start p95 5.1–5.8 ms, main ~1.08 ms, ready p95 ~2 ms). Patch 6 value unclear (1–5+7 8.11% one run); optional fling-tail patch 8 9.82% one run, not merged (owner decision). Details `docs/acceptance/2027-01-01-wave10-qa.md`. **Wave 11 patch 8 (render-thread frames, D-145) was dropped from main after five phone rounds:** host replay predicted 3.2–4.2%, but on the phone 60 Hz drag tests failed until fix4 (0.24% pass, missed 0), and 120 Hz regressed (fix4 18.2–20.6% vs adjacent baseline 4.8–9.6%; fix5 11.36% vs baseline 9.17%, because pending empty ticks do not present); main now carries patches 1–7 and D-146 (transcript window/settling) only. 60 Hz p1–7 passes (0.12–0.48%); 120 Hz remains ~4.8–10% and open. Details `docs/acceptance/2027-01-01-wave11-qa.md`.

### S-4 / D-34

**Rows 2, 3, 7 verified on the phone 2027-01-01; input checks still open.** Since D-130 every word that can start a line carries unseen direction marks; what is copied, sent and read aloud stays the original. Host: 0 wrong in 99,971 random texts vs ICU. Phone QA (dark/light, English/Persian, 100% and 200%): A/B/C and row-3 strings match Android/ICU order, no boxes or extra gaps; hidden-character approval shows `⟨U+202E⟩`, `⏎`, `⟨U+200B⟩` and Allow closes it. The un-isolated path can show Android's own neutral order (`Workspace//~`); row 3 with isolates keeps `~/Workspace/` intact. Details: `docs/acceptance/2027-01-01-wave4-qa.md`, `D-34/phone-plan.md`.

Open: S-4 input checks partly done on the product composer (partial phone run 2027-01-01: ASCII and Persian via clipboard paste produced `Hello سلام `; tapping moved the caret; `X` inserted at the caret and `KEYCODE_DEL` removed it; field moved above the keyboard). Not tested: selection handles, cut/copy/paste menu, IME composing in Persian/English (no Persian Gboard subtype on the phone), copy B/paste, TalkBack reading, light + 200% together. The marks do not cover words wider than a line, `@` links, numbers broken behind `/`, or text with its own embeddings/isolates (#175). D-34 rows pass; S-4 is not formally accepted until the input checks and owner decision.

## 2. Files of ROADMAP §3 that do not exist

| File | Consequence |
| --- | --- |
| `docs/acceptance/M0.md` | Written with the owner's run |
| Images in `fixtures/golden/` | Only its README. `tools/check` prints "NOT RUN: image goldens" |

The Attention widget now exists (`core/surface/`, `WidgetHost`/`WidgetPainter`, D-131) and passed a partial real-launcher phone run; its remaining checklist is open. M0 stays incomplete because of S-6/D-33, S-4 input checks, S-1/S-3, the rest of the widget check and the owner's acceptance.

## 3. P-9, APK size: within target

| Part | Release | Sample |
| --- | ---: | ---: |
| Native code | 4,591,128 | 4,711,592 |
| Fonts | 491,768 | 491,768 |
| Dex | 117,517 | 117,517 |
| Resources | 4,280 | 4,280 |
| Other files | 3,208 | 3,208 |
| Signature, index and padding | 11,538 | 13,954 |
| **Total, bytes** | **5,219,439** | **5,342,319** |

Limit 6,000,000 bytes each. SHA-256 from the clean clone of `d1dc08a`: release `a0d040bd0c0798c4c3c9c814c33a98dd6b40d48ca19bbbf50d6195df06556166`, sample `40eb4d2172b7ed631e2570f0996f8c7baa801035d30d25c44abb6a5d7c61f6ec` (debug 11,195,503 bytes, `8cea7225d2639d978bd42305075197cf6f045e20fcc7208512183584a94ff2a8`).

Built from a snapshot of the working tree while other work was going on. Repeat on the final APKs: `tools/measure/size` (no phone).

## 4. Phone commands

### 4.0 S-6b, slow filled cards (run this first)

One APK, no taps, about two and a half minutes per rate. Set the display to the rate first (`settings put secure miui_refresh_rate 120` on this phone) and check the `start` log line reports `hz:120.00001`; both the first 60 Hz run and the true 120 Hz run were recorded on 2027-01-01 (`docs/acceptance/2027-01-01-wave4-qa.md`). What the numbers mean: `D-33/PHONE.md`.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"
P=ir.aturzone.openhub.spike.s6b
$AP packages install /home/atur/Workspace/openhub-teams/reports/wave4/spikes/S-6b/s6b.apk --json
for hz in 60 120; do
  $AP intent force-stop $P --json; $AP logs logcat --clear --json
  $AP intent start --component $P/.SpikeActivity --extra-int hz=$hz --json
  sleep 200; $AP logs logcat --tag S6B --lines 40 --json | tee /home/atur/Workspace/openhub-tmp/s6b-$hz.json
done
$AP packages uninstall $P --json
```

The log must end with `S6B: done`; without it the run does not count.

### 4.1 Prepare

The probe APKs in `dist/measure/` and `reports/wave4/measure/` are built from the final tree of wave 4. Build them again only if the tree changed. If MIUI refuses a new package with `INSTALL_FAILED_USER_RESTRICTED` (it did for S-6b), push the APK to `/sdcard/Download/` and install it through the MIUI file manager / package installer UI instead of `$AP packages install`; upgrades of the same `ir.aturzone.openhub` package install normally.

```bash
cd /home/atur/Workspace/openhub-teams/lead-wave4
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"
tools/measure/build needs_you && tools/measure/build session_1000 && tools/measure/build calm
$AP doctor --json && $AP device info --json
```

- The probe APK **replaces the installed app** (same id and throwaway key) and shares its data. Install the normal release again at the end.
- Valid run: battery above 50%, not charging, saver off, cool. The tools check this and list what failed as "provisional". Agent Phone over USB charges the phone, so such a run is provisional.
- Rates: measure at 60 and at 120 Hz. Set the rate in the phone's display settings. Every report states the rate that was in force (`refresh_hz`); trust that and not the setting.
- Do not touch the phone during a run. Exit code: 0 within target, 1 over, 2 not measured. Reports: `reports/measure/*.json`.

Install and open one case:

```bash
probe() { $AP packages install "dist/measure/openhub-0.0.15-$1-probe.apk" --reinstall --json &&
  $AP intent force-stop ir.aturzone.openhub --json && $AP logs logcat --clear --json &&
  $AP intent start --component ir.aturzone.openhub/.HubActivity --json; }
```

### 4.2 P-5, scrolling (≤ 1% over budget)

```bash
probe session_1000          # then open the long session by hand or with: $AP observe --json, $AP tap ...
for n in 1 2 3 4 5; do tools/measure/frames scroll; done     # once at 60 Hz, once at 120 Hz
```

Read `over_pct`; `missed_pct` is the part that cannot count a frame twice. All five runs must pass.

### 4.3 P-7, idle (0 frames in 10 s)

```bash
probe calm
tools/measure/frames idle   # repeat with Hub, Connect, a session and Settings in front
```

`frames` must be 0 on all four. More than 0 names a real defect: something moves while nothing changes.

### 4.4 P-3, taps (median ≤ 50 ms)

```bash
probe needs_you
$AP observe --json                                            # gives the bounds; use the middle of the target
tools/measure/frames tap --at X Y --count 20 --back           # a Hub row, and Back
tools/measure/frames tap --at X Y --count 20                  # a toggle in Settings
```

Allow closes its request, so it can be tapped once per start. Do this 20 times and take the median of the 20 reports:

```bash
$AP intent force-stop ir.aturzone.openhub --json; $AP intent start --component ir.aturzone.openhub/.HubActivity --json
sleep 4; tools/measure/frames tap --at X Y --count 1
```

- If the request stays closed after a restart, reinstall instead, or write "not measured" for Allow.
- The number ends when the frame is handed to the display. The panel shows it up to two refresh periods later: about 33 ms at 60 Hz, 17 ms at 120 Hz. Report both.
- If something is already moving, the next frame counts as the answer. Tap only when the screen is still.

### 4.5 P-1, start (information only until M1)

```bash
tools/measure/start --runs 10
```

It gives process start to the first frame of any kind, not to a cached Hub.

### 4.6 Cut approval

`tools/measure/build approval_cut`, install as above. Allow must stay disabled until the end of the text was on the screen. `approval_cut_unavailable`: only Deny.

### 4.7 S-3 threads

```bash
P=ir.aturzone.openhub.spike.s3; A=$P/ir.aturzone.openhub.spike.SpikeActivity
$AP packages install ../reports/wave4/spikes/S-3.apk --json
s3() { $AP intent force-stop $P --json; $AP logs logcat --clear --json; $AP intent start --component $A "$@" --json; sleep 4
  tools/measure/frames --package $P scroll --flings "${FLINGS:-10}"; $AP logs logcat --tag OpenHubSpike --lines 1 --json; }
s3 --extra codes=20,10                                        # nothing beside drawing
s3 --extra codes=21,10 --extra every=100 --extra beat=3       # one thread
s3 --extra codes=22,10 --extra core=100                       # two threads
s3 --extra codes=23,10 --extra every=10 --extra beat=2        # one thread, slices of 2 ms
FLINGS=150 s3 --extra codes=22,10 --extra core=100            # more than 10 minutes
```

`codes=…,10` draws no fills, so that D-33 does not hide the result. The gate itself needs `11` (fills) instead of `10`.

Pass: two threads with `over_pct` ≤ 1 at both rates; in the long run no crash, `torn=0`, `backwards=0`, and `revision` that grew. `busy` counts harmless collisions. If two threads fail and slices pass, ARCHITECTURE §6 already has the fallback.

The spike also answers a question of its record: the pinned Blood documents sharing between threads (`docs/guide/concurrency.md`, shared boxes in `std.hot`).

### 4.8 S-1 notch

```bash
P=ir.aturzone.openhub.spike.s1; A=$P/ir.aturzone.openhub.spike.SpikeActivity
$AP packages install ../reports/wave4/spikes/S-1.apk --json
s1() { $AP intent force-stop $P --json; $AP logs logcat --clear --json; $AP intent start --component $A "$@" --json; sleep 3; }
for v in 30 31 32; do for m in 10 11; do for d in 20 21; do   # 12 images
  s1 --extra codes=$v,$m,$d; $AP screenshot --out /home/atur/Workspace/openhub-tmp/s1-$v-$m-$d.png --json; done; done; done
s1 --extra codes=30,10,20 --extra every=800 --extra beat=40   # docks and undocks by itself
tools/measure/frames --package $P motion --seconds 20         # at rest
tools/measure/frames --package $P scroll                      # while the list scrolls, as M0-EXECUTION asks
```

Codes: 30 the product's notch, 31 a ring in the ground colour, 32 a plain island. 10 dark, 11 light. 20 left to right, 21 right to left.

Pass for 30: enlarge each PNG 4× without smoothing; no seam, halo or gap, and right-to-left is the mirror image; `over_pct` ≤ 1 in both runs at both rates. Otherwise judge 31, then 32. The system setting "remove animations" must be off. Layers per island are not counted by the spike.

### 4.9 Clean up

```bash
$AP packages uninstall ir.aturzone.openhub.spike.s1 --json; $AP packages uninstall ir.aturzone.openhub.spike.s3 --json
$AP packages install dist/openhub-0.0.15-release.apk --reinstall --json
```
