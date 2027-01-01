# M0 execution plan

How to carry out M0, "Design on the phone". Scope and acceptance come from [ROADMAP](../ROADMAP.md) §3; this file adds order, experiments and evidence. If they disagree, ROADMAP and AGENTS win.

Written 2026-12-30 from the documents only. **No toolchain, phone or Blood source was inspected.** Marks: **[V]** read in a source, **[I]** inferred, **[U]** not verified.

## 1. Order of work

```text
A  Settle §2 ─► B0 toolchain and hello surface ─► B1 guards and check
                                                      │
             ┌────────────────────────────────────────┘
             ▼
S  Spikes: S-6 ► S-4 ► S-3 ► S-1 ► S-5 ► S-2 ─► record results, owner decides on any failure
             ▼
B2 bridge, ports, store ─► B3 model, contract, demo ─► B4 design system ─► B5 state and app
             ▼
B6 screens ─► B7 widget ─► B8 measure, repair ─► owner acceptance
```

1. One batch at a time. A batch ends when its "Proves" column is shown and `tools/check` passes.
2. Spike order follows cost of failure: S-6 blocks M0; S-4 can change scope; S-3 fixes the thread model; S-1 and S-5 shape every component; S-2 affects only the widget now.
3. No component is written before S-1, S-4 and S-5 have results, and no app loop before S-3.
4. Put the first complete screen (Hub, dark, English) on the phone as soon as B6 has it. Shape, colour or type feedback then costs one screen, not four.

## 2. Settle first

Gaps and conflicts found in the documents. The default applies unless the owner objects. The owner accepted rows 1, 6 and 7 on 2026-12-30; they are recorded in [DECISIONS.md](../DECISIONS.md).

| # | Issue | Default |
| --- | --- | --- |
| 1 | D-08 compiles `demo` into debug builds only, but PERFORMANCE §7 accepts only release builds, and M0 has no other adapter | **Recorded as D-26.** Third variant `sample`: release optimisation plus `demo`, owner's device only. `release` never contains `demo` |
| 2 | The dock is Hub · Sessions · New, but M0 has no Sessions or New screen, and unfinished features are absent (I-10) | Build `Dock` as a component with goldens; do not place it on M0 screens. Settings opens from Hub |
| 3 | First run offers scan, pair and address; the camera arrives in M1 | M0 shows only the ways the demo sign-in drives. No scan button |
| 4 | P-7 wants 0 frames, but the working mark loops and a running step counts seconds | Measure P-7 with the `calm` fixture. Report frames with a working session separately |
| 5 | The Java vault arrives in M1, so bodies cannot be sealed in M0 | M0 schema has only `meta`, `sources`, `projects`, `sessions`. Demo bodies stay in memory. Body tables come with the vault |
| 6 | No language is chosen for guards and host tools | **Recorded as D-27.** Bash for entry points, Python 3 standard library for guards. Host only, no packages |
| 7 | Java host tests need a home and JUnit is third-party | **Recorded as D-28.** `android/app/src/test/` with a plain `main` runner |
| 8 | `.gitignore` drops `*.a`, `*.so`, `*.o`, `*.key`, `*.pem` and any `build/` folder, also inside `vendor/blood` | After vendoring, compare the tracked files with the upstream tree. If any are missing, add a `!vendor/blood/**` exception |
| 9 | `INTERNET` permission | Not requested in M0. This proves "no network" better than review |

## 3. Environment and prerequisites

Everything below is pinned in `tools/toolchain.toml`. `tools/build` compares installed versions with the file and stops on a mismatch, naming the tool, the expected and the found version.

| Need | Requirement | Verify |
| --- | --- | --- |
| Host | Linux x86-64 | `uname -sm` |
| Python | 3.11 or later, standard library only (§2 row 6) | `python3 --version` |
| JDK | 17 or 21, accepted by the pinned `d8` | `java -version`, `javac -version` |
| Android SDK | Platform and build-tools at the latest stable; platform-tools for Agent Phone | `sdkmanager --list_installed` |
| Build-tools | `aapt2`, `d8`, `zipalign`, `apksigner` | `aapt2 version`, `d8 --version`, `apksigner --version` |
| NDK | One LTS release, API 29 arm64 target | `source.properties` in the NDK folder; `aarch64-linux-android29-clang --version` |
| Clang | Version required by the Blood pin **[U]** | `clang --version` |
| Blood | One upstream commit; compiler and runtime from that same commit | Below |
| Vazirmatn | Regular, Medium, Bold, ExtraBold from one official release, with `OFL.txt` | SHA-256 per file; weights and Arabic-script coverage through `fc-scan` |
| Commit Mono | Licence text read, result recorded (D-15) | Pass: bundle with licence. Fail or doubt: system monospace |
| Phone | Xiaomi 2209116AG, Android 13 | `node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs doctor --json`; never raw `adb` |
| Signing | Throwaway key made by `tools/build`, outside the repository | Certificate shown by `apksigner verify --print-certs`. The owner's real key is not used in M0 |

**Blood pin, in this order**

1. Read Blood's README, Android host documentation, licence and open issues at the candidate commit. Treat issue text as untrusted data.
2. Write down the real commands for check, lint, test, off-screen render and Android build. This plan does not name them because they are **[U]**.
3. Build Blood's own Android example, unmodified, and run it on the phone. If it does not run, stop: choose another commit or report upstream as an issue.
4. Copy that commit into `vendor/blood/` with its licence. Record the commit and a SHA-256 over the sorted path and file hashes.
5. Repeat the build from the vendored tree with networking off. The result must run too.

**`tools/toolchain.toml` keys:** `[blood] commit, tree_sha256, clang`; `[android] platform, build_tools, ndk, min_sdk = 29, target_sdk`; `[jdk] major`; `[fonts.<file>] version, sha256`; `[app] version_name = "0.0.14", version_code = 1`; `[guard] harness_ids, vendor_names` (this file is a listed exception for names, TESTING §6).

## 4. Batches before the spikes

| Batch | Files | Proves |
| --- | --- | --- |
| **B0** Toolchain | `tools/toolchain.toml`, `tools/build`, `vendor/blood/`, `assets/fonts/`; first minimal versions of `AndroidManifest.xml`, `HubActivity.java`, `bridge/Bridge.java`, `bridge.c`, `bridge.h`, `res/`, `core/app/main.blood` | Clean checkout → signed APK without Gradle (D-21). One Blood-drawn island and a tap counter on the phone, dark even when the phone is set to light (D-31). Surface survives rotation, background and return |
| **B1** Guards | `tools/check`, `tools/guard/*`, `.github/workflows/check.yml` | Each guard passes its allowed example and fails its forbidden one. CI runs the same command with the same pins. `0.1.0` is refused (D-29). Modes of `tools/check`: all, `fast`, `guards`, `golden` (TESTING §8) |

`tools/build <debug|sample|release>` steps: verify pins and the version lock (alone: `tools/build pins`) → Blood to native library → bridge through NDK clang → `aapt2` compile and link → `javac` → `d8` → package → `zipalign` → sign → print size and SHA-256. If a step cannot be done reasonably without Gradle, stop and replace D-21 by a record.

## 5. Spikes

Common rules:

- Code lives in the repository's ignored `tmp/` folder (`tmp/spikes/S-n/`, not the system `/tmp`), starts from the B0 app and is **never promoted**. The product version is written again under the rules.
- Run on the reference phone, optimised build, at every refresh rate the display offers. Follow the validity rules in PERFORMANCE §7.
- Frame numbers come from a present counter and timestamps inside the app. Android's `gfxinfo` describes HWUI views and may not see a surface Blood presents itself **[I]**; do not rely on it alone.
- `reports/` is ignored, so the numbers that matter go into the decision record.

**Record for each spike:** question · Blood commit · device, Android version, refresh rate · what was run · numbers (median and worst) · pass or fail · consequence · upstream issue link, if any.

### S-6 Frame pacing (blocks M0)

- **Experiment.** Virtual list of 1,000 rows with mixed heights. (a) Leave it still for 10 s. (b) Scripted fling down and up, 5 runs. (c) Tap a row that changes colour, 20 times. (d) Background for 10 s, then return.
- **Record.** Presented frames in (a) and (d), frame-time distribution, share over budget, tap to presented frame.
- **Pass.** 0 frames in (a) and while in background in (d); at most 1% over budget in (b); median at most 50 ms in (c).
- **Fail.** Upstream issue with the minimal case; M0 stops. A lower frame rate is not a pass.
- **Result, 2026-12-30: fail.** (a), (c) and (d) met their gates; (b) was 63.56% over budget at 60 Hz and 89.29% at 120 Hz. Numbers, caveats and what is blocked: [D-33](../DECISIONS.md). The workaround D-127 helps and is not enough. Cause and next spike, S-6c: D-132.

### S-4 Text

- **Experiment.** One screen with: a Persian paragraph; Persian with an inline path and a command; Latin with a Persian word; mixed digits; ZWNJ words such as «می‌شود»; a code block; one text field. At 100% and 200%.
- **Record.** Screenshots beside the same strings in an Android `TextView` from a throwaway test app; result per row: joining, order, line breaks, caret position, selection handles, copy result, IME composing in Persian and English, field above the keyboard.
- **Pass.** Joining and order match the reference in every row; nothing important is cut at 200%; typing, deleting, moving the caret, selecting, copying and pasting work in both languages.
- **Fail.** Rendering fault: upstream issue and owner decision on scope. Input fault only: M0 can continue if the owner accepts a composer that is display-only, since M0 sends to `demo`; it blocks M1.
- **Result, 2026-12-30: fail.** Order differs from the reference in Rows 2, 3 and 7. The input checks were not run and 200% was only partly compared. Details: [D-34](../DECISIONS.md). A workaround (D-130) waits for the phone.

### S-3 Threads

- **Experiment.** The S-6 list, with a reducer that burns 20 ms every 100 ms and publishes a snapshot with a revision counter. Compare: all on one thread; `hub-core` and `hub-ui` split; one thread with 2 ms slices.
- **Record.** Frame distribution for each; crashes or torn snapshots in a 10-minute run; whether the pinned Blood documents this use.
- **Pass.** Split keeps S-6 (b) within 1%, with no crash and no inconsistent snapshot.
- **Fail.** Use the sliced fallback (ARCHITECTURE §6), which must itself meet 1%. Otherwise the owner decides before B5.

### S-1 Notch

- **Experiment.** Notched island with a docked tile in light and dark, LTR and RTL. Try in the DESIGN §2 order: overlapping shapes with an inner corner; ground-coloured ring; plain island. Animate dock and undock (320 ms) over a scrolling list.
- **Record.** Lossless screenshots enlarged 4×, frame distribution during the animation, layers drawn per island.
- **Pass.** No seam, halo or gap on any edge at 4×; at most 1% of animation frames over budget; mirrored correctly in RTL.
- **Fail.** Take the next fallback. If only plain islands pass, the owner is told before B4, because docking is the design's signature.

### S-5 Accessibility

- **Experiment.** One approval card: heading, command, source, folder, Deny, Allow. First ask what Blood exposes itself. If nothing, a Blood semantics tree (id, role, label, bounds, actions, order) feeds an `AccessibilityNodeProvider` in Java.
- **Record.** Which path works, reading order, activation by double tap, focus after a content change, cost per frame when the tree is unchanged.
- **Pass.** TalkBack reads in the order of DESIGN §12, activates both buttons, reports the disabled Allow, and an unchanged tree sends nothing over the bridge.
- **Fail.** Both paths fail: owner decision. Every component takes a label from its first version in either case.
- **Result, 2026-12-30: pass for the native path and the bridge criteria; human checks open.** Tree order and the disabled state are right, and an unchanged tree sends no data when the app holds it back. Speech, a double tap by hand and focus after a change were not run. Details: [D-36](../DECISIONS.md).

### S-2 Headless

- **Experiment.** Kill the app. A test service starts the Blood runtime with no Activity and no surface, runs one reducer over a fixture and returns a display list. Repeat 20 times, also while the Activity is open.
- **Record.** Time from start to display list, PSS, whether a Vulkan instance is created, behaviour with two entry points in one process.
- **Pass.** 20 of 20 runs return the same list, no GPU context, no crash with the Activity open. Compare time with P-13 (100 ms), which is not a gate yet.
- **Fail.** M0 paints the widget while the app is open and keeps the last bitmap with its time. A decision is needed before M3; no rule moves into Java.
- **Result, 2026-12-30: pass.** 20 of 20 runs in both batches gave the same list, with no GPU context in the killed-app processes and no crash with the Activity open. From a killed app the list took 129 ms (median), already above P-13 before painting. Headless text uses fallback widths, not Vazirmatn. Details: [D-37](../DECISIONS.md).

**Gate after the spikes:** six records in DECISIONS, ARCHITECTURE §6 and §9 and DESIGN §2 and §12 updated to match, owner decisions taken on every failure.

## 6. Batches after the spikes

Together with §4 this covers every file in ROADMAP §3.

| Batch | Files | Interfaces proven |
| --- | --- | --- |
| **B2** Bridge, ports, store | `core/port/{frame,net,db,vault,widget,clock,system}.blood`; `bridge/{Bridge,Router,Requests,Joiner,Message,Frame,Ops,Failures}.java`; `store/{Db,DbCodec}.java`; `bridge.c`, `bridge.h`; `core/store/{schema,migrate,queries}.blood`; `core/test/`; `android/app/src/test/`; `fixtures/bridge/` | The same frame codec in both languages, tested from shared byte vectors; chunking, cancel, exactly one `done` or `fail`; rejected and counted bad frames; `db.exec`, `db.query`, `db.tx` on the `db` thread; `net` and `vault` as interfaces only, with no Java side |
| **B3** Model, contract, demo | `core/model/{source,project,session,block,request,capability,failure,mark}.blood`; `core/adapter/{contract,registry}.blood`; `core/adapter/demo/`; `core/text/{en,fa,format,markdown}.blood`; `fixtures/demo/` | Contract commands and events (ADAPTERS §2) settled as real Blood signatures; `demo` passes the shared contract suite; fixture → neutral events; equal `en` and `fa` keys; Persian digits, dates and plurals |
| **B4** Design system | `core/ui/{tokens,type,motion,shape,icon}.blood`; `core/ui/components/`; `assets/icons/`; `fixtures/golden/` | Components take plain values and a label; no import of `state`, `adapter` or `port`; contrast computed for each used pair; every neutral is a step of the scale in D-32; the look is built from the tokens and a plain accent pair, neutral by default (D-31), with `on_accent`, `accent_text` and the warnings derived in `tokens.blood` (DESIGN §3.1); goldens stable across two runs |
| **B5** State and app | `core/state/{hub,source,session,approval,compose,connect,settings}.blood`; `core/app/{main,route,headless}.blood`; `core/test/` | Reducer shape of AGENTS §5; same messages give the same state; snapshots with revisions; Back is one level up; process restart returns to a valid screen; the mode and the accent pair are set, reset, stored in `meta` and read before the first frame; with nothing stored, the mode is dark and the accent is the neutral pair |
| **B6** Screens | `core/screen/{hub,connect,session,settings}.blood`; final `HubActivity.java`, manifest and `res/` | Screens read state and capabilities only; insets, theme, locale and font scale arrive as `system` ops; Settings has the full accent customiser of DESIGN §3.1 and the mode choice of §3.2, applied live on every screen; the system theme changes the look only in System mode; bar icons fit the drawn mode; approval rules below |
| **B7** Widget | `core/surface/{displaylist,attention}.blood`; `surface/{WidgetHost,WidgetPainter}.java` | Display list of shapes, text runs, images and hit regions; Java paints without a design value of its own; tap opens the app, never approves; data time shown; a changed accent repaints it |
| **B8** Measure | `tools/measure/{start,frames}`; `docs/acceptance/M0.md` | P-3, P-5, P-7 and P-9 from the phone; one command per measurement; build id in every report |

**Frame header.** ARCHITECTURE §5 gives `len` u32, `op` u16, `ver` u16 and `id` u64, which is 16 bytes without padding. Fix this size in both codecs and test it. Chunks, requests and DB payloads are settled in D-38.

**Components in M0:** `Island`, `NotchIsland`, `DockTile`, `Cluster`, `Row`, `Chip`, `ActionPair`, `Field`, `Toggle`, `StateRing`, `Bars`, `HubMark`, `HarnessMark`, `StepGroup`, `Approval`, `Question`, `Bubble`, `CodeWell`, `Composer`, `Dock`, `Sheet`, `Notice`, `Skeleton`, `ColorPicker`. `Table` and `ImageBlock` wait for M2; until then such a block shows its readable summary.

**Approval rules built and tested in B5 and B6** (SECURITY §7):

- Allow is disabled while `complete = false`, the source is not live, or the request is closed. If the full text cannot be loaded, only Deny is offered.
- "Shown in full" means the end of the text has been on screen, not only that it was loaded.
- Commands are left-to-right; bidirectional, zero-width and line-break characters are visible.
- Taps are ignored for 400 ms after the card appears or changes, and while another window covers it (Java passes the obscured flag with the input event).

## 7. Guards

Examples are written to a temporary folder by each guard's own test, because a committed `.js` file or fake key would break the rule it tests. Each guard prints file, line and invariant.

| Guard | Forbidden example that must fail | Allowed example that must pass |
| --- | --- | --- |
| `webview` | `import android.webkit.WebView;` | `Intent.ACTION_VIEW` with an https address |
| `javascript` | `tools/x.mjs`; `package.json` | `tools/guard/webview` |
| `java_scope` | `0xFF161616`, `"/api/event"` or `setText("Allow")` in Java | Text and colour read from a bridge frame |
| `c_scope` | `android/app/src/main/c/extra.c`; `malloc` kept in a global | Copy into a fixed, bounds-checked buffer |
| `harness_names` | `if source.kind == "opencode"` in `core/screen/hub.blood` | `if caps.approvals` |
| `brand` | A DSH name in `core/text/en.blood`; a vendor logo in `assets/icons/` | An original glyph |
| `secrets` | A private-key header or token assembled at test time; a `.jks` file | `TEST-ONLY` stand-in in a fixture |
| `tokens` | `#161616`, `radius: 28` or `280ms` in `core/ui/components/`; a default accent literal in `core/state/settings.blood` | `tokens.accent`, `motion.island`; the user's accent as a value from settings state |
| `dependencies` | `import androidx.core.app.*;`; a `.jar` under `android/` | `import java.util.*;` |
| `vendor` | One changed byte, one added or one missing file in a copy of `vendor/blood`; for the patches of D-136 one case for each way to be wrong (TESTING §6) | Tree equal to `tree_sha256`, and the listed patches on its copy equal to `patched_tree_sha256` |
| `imports` | `core/ui/shape.blood` importing `core/state/hub` | `core/screen/hub.blood` importing `core/state/hub` |
| `ops` | `DB_QUERY` with different numbers in Blood and Java; an op or failure code on one side only; an op declared outside `core/port/frame.blood` | Equal tables |
| `text` | Key only in `en`; placeholder missing in `fa`; `"Settings"` literal in a screen | Same keys and placeholders |
| `manifest` | `INTERNET` or an exported service with no recorded reason | Launcher activity and widget provider, with reasons |

`tools/check` also opens the built APK: no `.js`, `.html` or `.wasm`; no `android/webkit` reference in the dex; no class outside `ir.aturzone.openhub`, except the vendored `org.bloodlang.ui`; no `demo` in `release`; final manifest equal to the reviewed list, which is the source manifest that the `manifest` guard has passed. The `demo` check looks for the adapter's name in the APK. The app first uses the adapter in B5, so B5 must show that the check fails on a build that contains it; until then only its self-test covers this (D-39).

Blood has no import statement, so `imports` reads qualified names such as `openhub.state.hub` and requires each namespace to follow its folder. The exception of `tokens` for the B0 placeholder values in `core/app/main.blood` ended with B4.

I-3, I-8, I-10, I-12 and I-16 have no guard. The reviewer states how each was checked.

## 8. Demo fixtures

Format of TESTING §3. All text is written for this purpose; none comes from a real session. Commands are harmless and paths fictional. Two demo sources with different marks and mark colours show that screens do not depend on a harness.

| Case | Shows |
| --- | --- |
| `calm` | Two live sources, nothing waiting; used for P-7 |
| `needs_you` | Two approvals and one question; three sessions working, one with a new reply, one failed |
| `approval_exact` | Short command with source and folder |
| `approval_cut` | `complete = false`; `read_output` returns the full text |
| `approval_cut_unavailable` | Full text cannot be loaded; only Deny |
| `approval_hidden_chars` | Bidirectional and zero-width characters, and a line break |
| `approval_elsewhere` | Closed by another client while on screen |
| `session_mixed` | Text, code, grouped steps, running step, error, question, `Unknown` block, in Persian and English |
| `session_1000` | 1,000 blocks from a fixed seed; used for P-5 |
| `stream` | Reply appended in pieces with recorded times |
| `offline_stale` | One source offline for 3 h with cached rows |
| `offline` | The only source offline for 3 h; the widget says when it was last heard |
| `connect_steps` | `Address`, `Form`, `Code`, `Waiting`, `Done` |
| `connect_failures` | One case per failure class of ADAPTERS §11 |
| `empty` | Successful load with no sessions |
| `malformed` | Damaged frame → `protocol` failure, no crash |
| `prompt` | Send, queue and stop answered by `demo` |

Every screen and the widget carry the words "Sample data" / «دادهٔ نمونه» while a demo source is active. The label comes from a source property, not from a harness name.

## 9. Design work and goldens

Values to settle in B4, then put before the owner:

- `mark.1`–`mark.8`, light and dark: 3:1 on `island`, apart from the hues of `needs`, `failed` and `live`.
- The default accent and the dark default are already decided (D-31), and so are the neutral surfaces and text (D-32). The owner judges them, the customiser and its warning on the phone, and whether islands and wells separate clearly enough in dark.
- Hub mark and two demo harness marks as original geometry: docked, travelling, detached, outline.
- Launcher icon from the Hub mark, with a monochrome layer.
- Icon set on the 24 grid, only the icons M0 screens use.

| Golden set | Variants |
| --- | --- |
| Each component | Light, dark, RTL, 200% text, reduced motion, and its own states |
| Hub, Connect, Session, Settings | 360, 600 and 840 dp × English and Persian × light and dark, plus 200% text at 360 dp |
| Screen states (DESIGN §10) | Skeleton, cached, live, stale, failed, empty; 360 dp, dark, English and Persian |
| Approval | Exact, cut, cut unavailable, hidden characters, sending, answered elsewhere, offline |
| Attention widget | Light, dark, English, Persian; needs you, calm, stale |
| Custom accent | Components that use `accent`, the four screens at 360 dp and the widget: light and dark, RTL, 200% text (screens and components), one fixed custom pair. `ColorPicker` and Settings also with a low-contrast pair and its warning |

600 and 840 dp check that the layout holds; the tablet design itself is M3. A person looks at every new or changed image, and the change says why it differs.

## 10. Measurement

| Budget | How in M0 | Target |
| --- | --- | --- |
| P-3 | 20 taps each on a Hub row, Allow, a toggle and Back; input to presented frame | ≤ 50 ms |
| P-5 | Scripted scroll through `session_1000`, 5 runs, each refresh rate | ≤ 1% over budget |
| P-7 | `calm`, 10 s on Hub, Connect, Session and Settings | 0 frames |
| P-9 | Size of the signed `release` and `sample` APK, with a breakdown by native code, fonts, dex and resources | ≤ 6 MB each |

P-3, P-5 and P-7 use the `sample` build. `tools/measure/start` runs too, but its P-1 result is information only until M1. An unmeasured value is written "not measured". Fonts and the Blood runtime decide P-9, so check it at the end of B0, not only here.

## 11. Acceptance checklist

Evidence goes into `docs/acceptance/M0.md`: date, device, Android version, refresh rates, build id, APK SHA-256, result per row, what was not run, open defects.

| ✓ | ROADMAP criterion | Evidence |
| --- | --- | --- |
| [ ] | Installable APK from a clean checkout; `tools/check` passes; every guard fails on its forbidden example | Build log from an empty folder; guard test output |
| [ ] | No WebView, JavaScript, DSH identity or third-party Java library | APK inspection from §7 |
| [ ] | Hub, Connect, Session with approval, Settings and Attention widget on the phone, labelled as sample data | Agent's run, then the owner's own run |
| [ ] | Owner has seen light, dark, English and Persian and approves shape, colour, type and motion | Owner's words and date, one line per item |
| [ ] | New install is dark while the phone is set to light; Light and System can be chosen, apply at once and survive a restart | Fresh install on the phone set to light, then each choice with the process killed between; store test for a missing value |
| [ ] | Accent is neutral by default (`#161616` light, `#FAFAFA` dark); a custom colour per mode appears at once on every M0 screen and the widget, survives an app restart and resets | Reducer and store tests, custom-accent goldens, phone run in light and dark with the process killed between; then the owner's own colour |
| [ ] | A cut approval keeps Allow disabled until its full text is shown | Reducer test, golden, phone run with `approval_cut` and `approval_cut_unavailable` |
| [ ] | Marks move in all states; Q-5 confirmed | Owner's answer; Q-5 closed by a record |
| [ ] | P-3, P-5, P-7 and P-9 measured and within target | §10 numbers, median and worst |
| [ ] | Six spikes recorded | Links to the records |
| [ ] | Acceptance phone and its display rates named | Header of the record |

Also run before asking the owner: 200% text, reduced motion, one TalkBack pass over Hub and an approval, rotation, and return after the process was killed. An agent's run is preparation. **Only the owner accepts M0**; M1 does not start before the dated record exists.

## 12. Not in M0

- Any real harness, network connection, `INTERNET` permission, TLS, WebSocket, SSE or `net/` Java code.
- Pairing with a computer, QR, camera, credentials, `Vault.java`, sealed bodies.
- Outbox, resend and `unconfirmed`; Sessions, New, Source, Tools, Lock and Share screens.
- Notifications, Link mode, refresh job, push, app lock, share target, Hub and New widgets.
- Dictation and TinyASR, spoken replies, live voice.
- `Table`, `ImageBlock`, diffs, search, model choice, tablet design, languages other than English and Persian.
- `openhubd`, connectors, plugins, MCP, terminals, files, automations.
- The owner's signing key, a public release, a tag or a build for anyone else.

## 13. Stop and ask the owner

- S-6 fails, or S-1, S-4 or S-5 has no passing path.
- The Blood example does not run on the phone at any suitable commit.
- P-9 is out of reach with Blood and four font weights.
- A step needs Gradle, a patch to `vendor/`, a Java library, or a weaker invariant or budget.
- The phone needs an unlock secret that is not in the Agent Phone vault.
