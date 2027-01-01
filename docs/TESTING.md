# Testing

How a change is proven. A green run shows that known cases still work; it does not show that a screen looks right or feels fast.

## 1. Rules

1. Test behaviour at the boundary where it can break: wire → decoder → reducer → frame.
2. Every fixed bug first gets a failing test or fixture.
3. Tests are offline and deterministic: clock, random values and network come from ports.
4. A report says what ran, what did not, and on which device.
5. A golden or fixture is updated only with a sentence that explains the difference.

## 2. Layers

| Layer | Where | Covers |
| --- | --- | --- |
| Reducer | `core/test/`, host | State transitions, commands, outbox, approvals |
| Decode | `core/test/` with `fixtures/<id>/` | Wire bytes to neutral events, unknown and damaged input |
| Contract | `core/test/`, all adapters | The same suite for `demo` and every real adapter |
| Store | Host SQLite | Schema, queries, migration from every shipped version |
| Text | Host | Same keys in `en` and `fa`, placeholders, digits, plurals, Markdown |
| Golden | Blood off-screen render | Components and screens |
| Java | Host JVM | HTTP, WebSocket, SSE, `NetPolicy`, frame codec |
| Bridge | Host, Blood and Java, both from `fixtures/bridge/vectors.txt` | Round trip, wrong length, unknown op, chunking, cancel |
| Integration | Fake servers in `tools/fake/` | Sign-in, reconnect, gaps, slow and lost networks |
| Device | Owner's phone, Agent Phone | §7 |

The contract suite includes: repeated events are harmless; a gap ends in the same state as no gap; a cancelled call ends once; an undeclared capability is never called; a cut approval reports `complete = false`. From M4 also: an unknown item kind appears as `other`; a change with an old revision is refused; no item change enters the outbox.

**How the host suites run.** Work files go to the ignored `build/test/`.

- Java: `tools/check` compiles the classes without Android together with `android/app/src/test/` and runs `HostTests` (D-28). `android.jar` is not on the class path.
- Blood: `tools/check` copies `core/model`, `core/adapter`, `core/text`, `core/port`, `core/store`, `core/state`, `core/surface`, `core/app/{route,headless,runner,widget}.blood` and `core/test` into a package of their own, adds one test per shared vector and one per case of `fixtures/demo/`, and runs `blood test --engine vm`. A batch that brings another tested layer adds it to the copy. The parts of `core/ui` that are plain numbers are in it too: tokens, type, motion and shape. `core/app/main.blood` is not in this package; the app frames below run it.
- State and app tests: `core/test/state_tests.blood`, `approval_tests.blood` and `hub_tests.blood` cover settings, sources, sessions, compose, connect, routes, boot/restore, approval rules, revisions and the sample fixture loaded through the root reducer.
- Component frames: a second package with `core/ui`, `core/model`, `core/test/ui` and the vendored UI. It lays out each component off-screen and checks sizes, places, messages and warnings, and that two runs agree. It paints nothing and measures text with fixed widths, so it does not replace §4.
- App frames: a third package with the whole of `core/` and `core/test/app`. It sends events to `blood_android_event` the way `BloodView` does and runs a frame only when the app asked for one, so a screen that needs a touch to finish, or that keeps drawing at rest, fails. Pictures are given to a stand-in for the toolkit (`PictureHost` in `core/app/main.blood`), so what is held and given back is tested, and not what is drawn. The host symbols are empty C stand-ins that `tools/check` writes into its copy; the Java loop, the GPU, real text widths and TalkBack are not covered. They also count the allocations of a frame that only moves something. `talk_tests.blood` compares the transcript with rows left out (D-138) to the whole one, at many places: every box, text and line on the screen must have the same place, colour and words.
- Widget: `core/test/surface_tests.blood` draws the Attention widget in every state, size, language, mode and font scale with made-up letter widths, damages display lists, and plays Java for whole headless runs. The Java tests read and damage the same vectors. `_apk.py` checks that the receiver, its class and its resources are in every APK. Not covered: `WidgetHost`, `WidgetPainter` and real letter widths of Android, which need a phone.
- Contract: `core/test/contract_suite.blood` knows only the contract. The test file of each adapter opens the adapter on its own fixtures and calls the `check_` functions. The suite cannot see whether a caller asks for capabilities; it tests `allows`, which the reducers of B5 must use.
- SQL: `tools/guard/_sql.py` runs the schema of `core/store/` and prepares every other statement on the SQLite of the host's Python, which is newer than Android's.
- Android view: `reports/wave11/proof/view/` runs the real `BloodView` on a plain JVM against instrumented Android stubs and virtual time. It compares one synthetic fling with the view before the render-thread change, checks idle queues, hide/show and detach, and replays recorded phone frames with their costs. It needs an `android.jar` and is not part of `tools/check`. Not covered there: a real SurfaceFlinger swapchain, the API 33 callback type, IME animation callbacks on Android, TalkBack and GPU waits.
- Not covered on the host: `Bridge.java`, `bridge.c` and `Db.java`, which means write-ahead logging, the replacement of the file in a migration, cancelling a running query and the mapping of SQLite errors. They need a phone.

**Coverage.** From M1, `tools/check` compares each `docs/coverage/<id>.md` with the rows of ECOSYSTEM §7. It fails on a missing row, a missing outcome, an open row whose milestone has been accepted, or a **phone** or **view** outcome without a fixture (D-24).

## 3. Fixtures

```text
fixtures/<id>/<case>/
  meta.toml     harness, version, date, what it shows, redaction tool version
  in.jsonl      recorded frames with relative times
  expect.jsonl  neutral events
```

- Recorded from a throwaway source, then redacted: hosts, names, paths, ids, tokens and text become stable stand-ins.
- Minimum set per adapter: sign-in success and each failure class, index, long session, stream, approval, cut approval, question, answered elsewhere, gap, unknown block, malformed frame. From M4, also one case per tool surface the adapter declares, and an unknown item kind.
- Push fixtures use fixed test keys: valid box, wrong `ref`, wrong tag, replay, silent box and empty body.
- Test keys and certificates are generated at run time or clearly marked as test data; `.gitignore` already excludes key files.
- Useful legacy Java cases on branch `old` are ported to `fixtures/dsh/` as data, not code.

**Order of mixed text.** `fixtures/bidi/cases.jsonl` holds texts, the marks they get, and for the strings of D-34 the visual order of every line (`wanted`) and the order without marks (`before`). `tools/bidi_data.py generate` writes it and compares 100,000 random texts, broken at random places, with ICU; it needs `libicuuc`. `tools/bidi_data.py tests` turns the cases into component tests and needs only Python. ICU stands in for Android here; the glyphs on a phone are not covered.

**Demo cases.** `fixtures/demo/` is written by hand and is the only source of the sample data. `tools/demo_data.py` turns it into Blood for the staged copies of `tools/build` and `tools/check`; the result is never committed.

| File | Content |
| --- | --- |
| `meta.toml` | Also `[[source]]` with `id`, `name` and `adapter`, and `run`: the steps of the replay, such as `studio watch_index`, `studio prompt talk c1 send Hello` or `wait 500` |
| `in.jsonl` | One frame per line. `type`; `on`, the command that starts it (default `watch_index`); `at`, milliseconds after that command (default 0); `source` (default all); `ago` for times in the past |
| `expect.jsonl` | One neutral event per line as JSON. The replay starts at 1800000000000. A field that is `None` may be left out |

- Frame types: `state`, `project`, `session`, `gone`, `request`, `close`, `block`, `append`, `turn`, `earlier`, `history`, `output`, `sign_in`, `found`, `failed` and `many`. `core/adapter/demo/frame.blood` reads their fields.
- Values of `on`: `watch_index`, `watch_requests`, `open:ID`, `history:ID:CURSOR`, `output:ID`, `prompt:ID`, `answer:ID`, `probe`, `probe:NAME` and `sign_in:N`.
- Control, direction and zero-width characters are written as JSON escapes, so that a reader sees them.
- `session_1000` has no `expect.jsonl`, because it is made from a seed. Its `checked_by` names the test that covers it.

## 4. Goldens

**State, 2026-12-30: no image golden exists.** Blood's off-screen renderer needs host tools that are missing; [fixtures/golden/README.md](../fixtures/golden/README.md) lists them. The rules below apply once it runs. Until then `tools/check` reports the images as not run, and the component frames of §2 cover layout and state only.

- Each component: light, dark, RTL, 200% text, reduced motion, and its states.
- Each screen: 360, 600 and 840 dp wide, English and Persian, with the states in DESIGN §10.
- Custom accent (I-16): every component that uses `accent`, and every screen at 360 dp, in light and dark, RTL and 200% text, with a fixed custom pair. `ColorPicker` and Settings also with a low-contrast pair that shows the warning. `live`, `needs`, `failed` and mark colours must not change.
- Rendering uses pinned fonts and a software path. Comparison allows a small tolerance for edges, none for layout.
- New output goes to `fixtures/**/_actual/`, which is not tracked. A person looks at every changed image.
- The suite computes contrast for each text and background pair in use, with the default accent. For custom accents, a test over a fixed sample of the sRGB range checks the derivation instead: `on_accent` is the better of its two candidates, `accent_text` reaches 4.5:1 on `ground`, `island` and `well`, `accent` is unchanged, and the warning appears exactly below its limits.

## 5. Integration cases

| Case | Expected |
| --- | --- |
| Socket drops during a stream | No lost or repeated text after reconnect |
| Prompt sent, reply lost | `unconfirmed`; no second prompt |
| Two sources, one dead | The live one is not delayed |
| Approval answered on the computer | Card closes and says so; Allow does nothing |
| Pairing code used twice | One request; clear failure |
| Host resolves to a public address after the check | Refused |
| Redirect to another origin | No credential sent |
| Process killed while sending | Draft or `unconfirmed` survives |
| Push while the source is offline | Notification with age; no Allow |

## 6. Guards

`tools/guard/`, run by `tools/check` and CI. Each guard has a small test with one allowed and one forbidden example.

| Guard | Fails on | Invariant |
| --- | --- | --- |
| `webview` | `android.webkit`, Custom Tabs, embedded engines, HTML rendering | I-1 |
| `javascript` | Tracked `.js`, `.ts`, `.mjs`, `.wasm`, `package.json`, a JS engine | I-2 |
| `java_scope` | Harness names, colours, dimensions, endpoint paths, user-facing text in Java | I-4 |
| `c_scope` | New C files outside the bridge; allocation that outlives a call | I-5 |
| `harness_names` | Harness ids in `core/ui`, `core/screen`, `core/state`, `core/surface` | I-6 |
| `brand` | DSH identity outside its adapter, the registry and the adapter's own test file; vendor logos | I-7 |
| `secrets` | Keys, tokens, key files, unredacted fixtures | I-9 |
| `tokens` | Raw colour, size, radius, duration or font outside the three token files. The user's accent passes as a value from settings, never as a literal | I-11 |
| `dependencies` | A Java library, or an import outside the JDK, Android SDK and this package | I-13 |
| `vendor` | `vendor/blood` differs from its pinned commit or sum. A patch in `vendor/patches/` that is unlisted, missing, changed, out of order, without upstream issue, or not named by its decision record. A patch that touches anything outside `pkg/ui/android/host/` and `pkg/ui/android/java/org/bloodlang/ui/`, or fits only with fuzz or an offset. A patched tree with another sum than `patched_tree_sha256` | I-14, D-136, D-142 |
| `imports` | An import against AGENTS §4 | – |
| `ops` | Op numbers or failure codes differ between Blood and Java, or are declared elsewhere in `core/` | – |
| `text` | Different keys in `en` and `fa`; literal text in screens | – |
| `manifest` | New permission or exported component without a recorded reason | – |

- I-3, I-8, I-10, I-12 and I-16 need review, tests or measurement; no pattern search proves them.
- `vendor/`, `fixtures/` and `docs/` are excluded where a name is legitimate, except from `secrets`.
- `tools/toolchain.toml` and `core/adapter/registry.blood` are the only listed exceptions for names. Adding one needs a decision record.
- Each guard states its exact scope at the top of its file. `tools/guard/<name>` checks the repository, `tools/guard/<name> <folder>` another tree, and `tools/guard/<name> --self-test` runs its examples in temporary folders. Files there that start with `_` are shared code, the version lock (D-29), the APK inspection and the SQL check (§2).
- `vendor` shares `tools/guard/_vendor.py` with the builds. `tools/build`, the component and app frames of `tools/check`, and `tools/measure/build` all take Blood from the staged copy it makes: clean tree verified, patches applied, result verified. So what is tested is what ships. The parts of a patch for upstream's own tests are left out, because those are not vendored; `not_vendored` in `tools/toolchain.toml` names them, and any other missing file is an error.
- The APK inspection also looks for the words of every shader that a listed patch adds in `libopenhub.so`, and for every Java class it adds in the dex.
- A patch that changes how something is drawn needs equal pixels first: real frames of the product and random scenes, before and after the patch, on at least two host drivers, turned screens and the encoded colour mode too. The tools of wave 9 are in `reports/wave9/proof/`. They draw no text and say nothing about the phone's own driver. A patch that changes the Java view (D-142, D-145) is run against upstream's Java test and the JVM harness of `reports/wave11/proof/view/` as well as the app frames and the APK inspection. Product changes to the transcript window keep the whole-vs-windowed picture test in `core/test/app/talk_tests.blood` green.
- `dependencies` and the APK inspection accept one vendored Java package, `org.bloodlang.ui`: the Android view of the pinned Blood, compiled from `vendor/blood`.
- `tokens` has no exception for the app any more. It does not cover `android/app/src/main/res/`: Android draws the launcher icon and the launch window before Blood runs, so their colours are resources that repeat the dark defaults (D-40).
- `manifest` reads a reason from a comment in the manifest: `<!-- reason(<android:name>): <why> (D-nn) -->`, naming an existing decision record. The launcher activity needs none.

## 7. Device acceptance

Run on the reference phone, a Xiaomi 2209116AG (sweet) with Android 13, through Agent Phone, then by the owner. D-23 lists what this phone cannot prove.

| Journey | Pass |
| --- | --- |
| 1. Approve | Read the exact command and source, allow it in two taps from opening the app |
| 2. First connection | Scan, signed in, real sessions on Hub |
| 3. Catch up | Open at the end, or at a request that waits; many steps read as one group |
| 4. Start | New, last project preselected, speak or type in Persian or English, send |
| 5. Bad network | Cached content opens with its age; one written message is sent once |

From M4, each milestone adds the tool surfaces it names in ECOSYSTEM §7 to its device run.

- Matrix: light and dark, English and Persian, 100% and 200% text, TalkBack once per milestone, reduced motion.
- Record device, Android version, build id, date, result and what was not tested in `docs/acceptance/<milestone>.md`.
- The owner performs the milestone's journeys without instructions. An agent's run is preparation, not acceptance.

## 8. Entry points

| Command | Runs |
| --- | --- |
| `tools/check` | Everything that needs no phone |
| `tools/check fast` | Pins, version lock, guards and measurement tools with their self-tests, debug build, Java and Blood host tests, SQL check |
| `tools/check guards` | Version lock, guards and measurement tools with their self-tests; needs only Python and Git |
| `tools/check golden` | Component and app frames, and the state of the image goldens |
| `tools/measure/size` | P-9 of the built `release` and `sample` APK, by part; needs no phone |
| `tools/measure/build [CASE]` | The sample app with the probes, for the next three. A measurement build, never a product build |
| `tools/measure/frames scroll\|idle\|tap` | P-5, P-7 or P-3 on the phone, through Agent Phone |
| `tools/measure/start` | P-1 on the phone; for information until M1 |
| `tools/measure/widget [open\|killed]` | P-13 on the phone, by default both with the app open and from a killed app; needs a placed Attention widget |

The measuring commands print a number only when its data is complete. Otherwise they print "not measured" with the reason and exit with 2; over target is 1.

The full `tools/check` adds the inspection of the built APK and the state of the image goldens to `fast`, which includes the component and app frames. Image goldens print "NOT RUN" with the reason. As soon as an image is in `fixtures/golden/`, the same step fails until `tools/check` compares it.

CI runs `tools/check` on every change. A skipped or flaky test is a failure until it is fixed or removed with a reason.
