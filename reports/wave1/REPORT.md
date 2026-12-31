# OpenHub wave 1: report

2026-12-31. Tree: `/home/atur/Workspace/openhub-teams/lead-wave1`, base `a9f5ef0`, **nothing committed**. Nothing was pushed, no GitHub issue was touched, **nothing was run on a phone**.

## 1. Summary

- All eight owner answers are carried out. Three of them brought product code: the donut, the characters, and "Send to another agent". All of it is Blood; no Java, C or vendored file was changed.
- `tools/check` and all three builds pass. Tests were added for everything new.
- What is missing before a release: the phone. No picture, touch, frame time, TalkBack or Persian line was checked on a device. Pictures were looked at only through an approximate renderer on this host.

## 2. The eight answers

| # | Decided | Done | Remains |
| --- | --- | --- | --- |
| 1 Deferred OpenBot parts | D-90. Free, label `priority/when-idle`, no milestone | Flow in `DEVELOPMENT.md` §7, AGENTS §7 exception, 10 issue texts and an epic in `DEFERRED.md` | Create the label and issues. Six need an owner decision before code |
| 2 Gateway design now | D-93, D-118 | `docs/plans/OGP-V1.md` (draft), throwaway spike, `GATEWAY-SPIKE.md` | Second reader for the sealed channel. macOS, 24 h and a real agent were not tried. No product code before M5 |
| 3 Handoff by the phone | D-101, D-107, D-112 | Core flow complete, see §3 | Shortcut from the Changes page, pictures and files, two real servers |
| 4 Links in M6 | D-100, D-113 | Roadmap and texts changed; `OPENTUNNEL.md` (source read, nothing run) | Q-8: OpenTunnel in M5? Only after our own sealing works |
| 5 Push | D-106, D-114, D-115 | `PUSH.md`, SECURITY, ROADMAP. No push screen was made | Battery measurement on the owner's phone, then code in M3 and M4 |
| 6 Donut and characters | D-108 to D-111 | Built, see §3 | Phone QA |
| 7 Secrets over `http` | D-116: D-51 stays | The message in the app says the reason in plain words, both languages | – |
| 8 DSH settings | D-117: D-60 stays, Q-7 closed | Coverage and issue notes | Opens again with single settings from DSH, or the gateway |

`OWNER-SUMMARY.md` explains 7 and 8 in plain English and Persian.

## 3. What was built

**Donut** (`core/ui/components/donut.blood`, `donut_shape.blood`, `core/state/tally.blood`). Replaces the square ring on the Hub. Six groups told apart by ink, edge and texture. A press on a slice or its legend line brings it forward. A button tilts the disc; the choice is kept. Slices arrive one after the other. A session at work on a source that cannot be heard counts as offline. `shares.blood` was deleted.

**Characters** (`core/ui/figure.blood`, `character.blood`, `persona_choice.blood`, `core/{model,state,screen}/persona.blood`). Six bodies, four kinds of eyes, three surfaces, any colour with white as default, a name. Default face from a fixed hash of the session id. New screen "Appearance", from a session or a source. State is shown by pose only.

**Send to another agent** (`core/{model,state,screen}/handoff.blood`). Text, chosen parts and diffs, to a session or a new one; exact text, one press; second press when something looks like a secret; true end after a lost connection; links on both sessions, kept over a restart.

**Inspiration.** The ideas come from "Budget Donut" and "Eye Tracker" by Bencho (MIT), named in D-108 and D-111. Their pages could not be opened from here, so the work follows the owner's description. No code or asset was used.

## 4. Checks

Run last, one after the other, on the tree as it stands:

| Command | Result |
| --- | --- |
| `tools/check fast` | passed |
| `tools/check golden` | component and app frames passed; **image goldens not run** |
| `tools/check` | passed |
| `tools/build release` | built, throwaway key, 5,059,695 bytes |
| `tools/build sample` | built, throwaway key, 5,182,575 bytes |

| Suite | Before | Now |
| --- | --- | --- |
| Java | 133 | 133 |
| Blood | 504 | 548 |
| Component frames | 170 | 208 |
| App frames | 41 | 51 |
| SQL statements | 57 | 64 |

- **Image goldens cannot run on this host.** The renderer needs clang 19, wgpu-native 29 and font headers. Frame tests check layout, not looks.
- By hand on SQLite 3.46.1: a version 6 database was lifted to version 8, rows were kept, looks and links went with their source. Android 10 has SQLite 3.22, which was not tried.

## 5. Merge notes

- **Schema goes from 6 to 8**: 7 is `looks`, 8 is `links`. Another branch with a step 7 must renumber.
- Route and place numbers: 31 Appearance, 32 Send to another agent. The next free one is 33.
- `hub.Command` has a new `Link`, `settings.Change` has `Depth` and `Persona`, `item_row.Act` has `Pick`. Every exhaustive match needs them.
- `queries.read_look` takes five keys and also returns the looks.
- Text keys were added at the end of `en`, `fa` and `format` (`hub_*`, `persona_*`, `hand_*`, `session_away`); `form_key_bare` was reworded.
- Tokens `SHARES`, `LINE_*`, `DASH*` and `shape.Loop` are gone.
- The sample adapter can now start a session, so line 13 of `fixtures/demo/connect_failures/expect.jsonl` changed.
- Existing tests whose expected values changed on purpose: schema version and step counts in `store_tests`, the ring tests in `component_tests`, the order of the source page in `manage_tests`.
- Old D-53 to D-84 were not rewritten. D-06 has a dated note; Q-4 and Q-7 were closed, Q-8 is new.

Changed files: 58 tracked and 21 new. See `git status`; `git add -A` takes exactly these, because `build/` and `dist/` are ignored.

`build/lead/` and `build/ws/` hold my helpers and the clones of the three implementers. They can be deleted after the merge.

## 6. Risks, and what to look at on the phone

1. **Donut and scrolling.** A slice is pressed through a drag handler. Check that a scroll that starts on the donut still scrolls.
2. **Height.** Six groups make the chart about 336 dp tall.
3. **Hexagon and tile.** Fine lines in the body appear in our pictures. They may come from our renderer; check at 96 dp.
4. **Frame time.** A Hub with many faces, and a handoff text of 64 KB: its preview is not a virtual list. Neither was measured. A large face uses up to 48 strokes and triangles, more than the 40 aimed for.
5. **Handoff between two real servers**, both ways, with a new session and with one at work. Pull the network while it sends.
6. **Secret check.** It knows common forms only. It misses some and is wrong at times; the screen says so.
7. **Persian texts** of the new screens need a native reader. Also look at centred words, 200% text, TalkBack and reduced motion.
8. **Migration** from an installed 0.0.14 with real data.

## 7. Questions for the owner

- The three in `OWNER-SUMMARY.md`: OpenTunnel in M5, nights with the phone for the battery, and the six idle parts.
- From the protocol draft (`OGP-V1.md`, O-1 to O-5): four digits to confirm a pairing, whether a paired phone may approve at once, the "not encrypted" mark on a sealed home address, what stopping the gateway may end, and who reads the sealed channel a second time. Each has a proposal; none blocks work now.

To settle at the gateway gate: a row for the device key in SECURITY, the error `wrong_key` in ADAPTERS §11, the round trips against P-10, and whether the vendored `pty.c` fits I-5.

## 8. Files in this folder

`OWNER-SUMMARY.md`, `ISSUE-CHANGES.md`, `DEFERRED.md`, `OPENTUNNEL.md`, `PUSH.md`, `GATEWAY-SPIKE.md`.
