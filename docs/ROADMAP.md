# Roadmap

Current milestone: **M0, not started.** Only the current milestone is implemented (AGENTS §7).

## 1. Rules

1. **No code is released without the owner's acceptance on their phone.** This includes pre-releases handed to anyone else, hotfixes and "small" builds.
2. M0–M2 builds go to the owner's device only. The first public release follows M3 acceptance (D-18).
3. Acceptance is a dated record in `docs/acceptance/<milestone>.md`: device, Android version, build id, result per criterion, open defects. Passing tests or an agent's phone run do not replace it.
4. A feature that is not finished is absent.
5. A rejected milestone is repaired; the next one does not start.
6. A gate that cannot be met changes only through a decision record.

## 2. Overview

| Milestone | The owner can see | Depends on |
| --- | --- | --- |
| M0 Design on the phone | Real Blood screens with sample data | – |
| M1 Hub | Real DSH servers, approvals, readable sessions | M0 |
| M2 Session | Full daily use of a session, with dictation | M1 |
| M3 Everywhere | Alerts, widgets, share, lock, tablet; first public release | M2 |
| M4 Second harness | OpenCode with no screen change | M3 |
| M5 Gateway | Claude Code, Codex and ACP agents | M4 and its own design gate |

## 3. M0 — Design on the phone

**Scope.** Scaffold, design system, and Hub, Connect, Session with approval, Settings and one widget, all driven by the `demo` adapter. No network connection to a real harness.

### Spikes, first

| Spike | Question | If it fails |
| --- | --- | --- |
| S-1 Notch | Clean edges at 60 and 120 Hz? | Fallbacks in DESIGN §2 |
| S-2 Headless | Can Blood run without a surface from a service? | Decision before M3 (ARCHITECTURE §9) |
| S-3 Threads | Can reducers run apart from drawing? | One thread, sliced work (ARCHITECTURE §6) |
| S-4 Text | Persian shaping, mixed direction, 200%, text input and selection | Upstream issue; scope decision by the owner |
| S-5 Accessibility | Can Android read a Blood surface? | Java virtual nodes fed by a Blood tree |
| S-6 Frame pacing | Zero idle frames, steady scroll? | Upstream issue; blocks M0 |

Each result is written into [DECISIONS.md](DECISIONS.md) with what was run and on which device.

### Scaffold files

```text
LICENSE                                   after Q-1
.github/workflows/check.yml               D-21
tools/toolchain.toml  tools/build  tools/check
tools/guard/<one file per guard in TESTING §6>
tools/measure/start  tools/measure/frames
vendor/blood/                             pinned
assets/fonts/  assets/icons/
core/app/main.blood  route.blood  headless.blood
core/model/source.blood  project.blood  session.blood  block.blood
core/model/request.blood  capability.blood  failure.blood  mark.blood
core/state/hub.blood  source.blood  session.blood  approval.blood
core/state/compose.blood  connect.blood  settings.blood
core/adapter/contract.blood  registry.blood  demo/
core/port/frame.blood  net.blood  db.blood  vault.blood  widget.blood  clock.blood  system.blood
core/store/schema.blood  migrate.blood  queries.blood
core/ui/tokens.blood  type.blood  motion.blood  shape.blood  icon.blood  components/
core/screen/hub.blood  connect.blood  session.blood  settings.blood
core/surface/displaylist.blood  attention.blood
core/text/en.blood  fa.blood  format.blood  markdown.blood
core/test/
android/app/src/main/AndroidManifest.xml
android/app/src/main/java/ir/aturzone/openhub/HubActivity.java
android/app/src/main/java/ir/aturzone/openhub/bridge/{Bridge,Ops,Frame}.java
android/app/src/main/java/ir/aturzone/openhub/store/Db.java
android/app/src/main/java/ir/aturzone/openhub/surface/{WidgetHost,WidgetPainter}.java
android/app/src/main/c/bridge.c  bridge.h
android/app/src/main/res/
fixtures/demo/  fixtures/golden/
docs/acceptance/M0.md
```

Files not in this list arrive with the milestone that uses them. `net.blood` and `vault.blood` contain only the interface the contract needs; their Java side comes in M1.

### Acceptance

- [ ] `tools/build` makes an installable APK from a clean clone; `tools/check` passes and every guard fails on its forbidden example.
- [ ] The APK contains no WebView use, JavaScript, DSH identity or third-party Java library.
- [ ] Hub, Connect, Session with approval, Settings and the Attention widget are visible on the owner's phone, clearly labelled as sample data.
- [ ] The owner has seen light, dark, English and Persian, and approves shape, colour, type and motion.
- [ ] A cut approval keeps Allow disabled until its full text is shown.
- [ ] Harness marks move in all states; the owner confirms Q-5.
- [ ] P-3, P-5, P-7 and P-9 are measured and within target.
- [ ] All six spikes have a recorded result.

## 4. M1 — Hub

**Scope.** DSH adapter, native QR, pairing and sign-in, several sources at once, session list, transcript with text, code and grouped steps, history, streaming, prompt, stop, approvals, questions, store with sealed secrets, drafts and outbox.

**First task.** Check pairing, history, approvals and prompt de-duplication against the owner's deployed DSH, with permission, and record fixtures.

### Acceptance

- [ ] Journeys 1, 2 and 5 (TESTING §7) pass on the owner's phone with the owner's server.
- [ ] Two sources are live together; stopping one does not delay the other.
- [ ] Every approval DSH sends can be read in full and answered natively, and the computer shows the result.
- [ ] A drop during a stream loses and repeats nothing.
- [ ] A message with an unknown result is never sent twice.
- [ ] Credentials are sealed; the logcat capture in SECURITY §13 is clean.
- [ ] Each failure class shows its own message and one action.
- [ ] P-1 to P-7 and P-9 to P-11 are within target.
- [ ] No file in `core/screen`, `core/ui`, `core/state` or `android/` names DSH.

## 5. M2 — Session

**Scope.** Full Markdown and tables, tool output, images, model choice, rename, search, queue, context meter where reported, New flow, on-device dictation.

### Acceptance

- [ ] Journeys 3 and 4 pass, in Persian and English.
- [ ] The owner uses OpenHub for one full working day without needing a browser for DSH.
- [ ] Dictation works offline in both languages on the phone and never sends by itself.
- [ ] Unsupported content states what it is; nothing disappears.
- [ ] Mixed Persian and code text is readable and copies correctly.
- [ ] P-1 to P-11 are within target.

## 6. M3 — Everywhere

**Scope.** Link mode, refresh job, notifications, three widgets, share target, screenshot questions, app lock, app shortcuts, tablet layouts, complete Persian, accessibility pass. Push receiving is built and tested against a fake sender; the first real sender is M4.

### Acceptance

- [ ] With the app closed and the screen off for an hour, a new approval alerts within 10 s in Link mode.
- [ ] A request answered on the computer removes its notification.
- [ ] Allow-from-notification follows SECURITY §7 in every failing case.
- [ ] Widgets show true data with its time and never approve.
- [ ] The five journeys pass with TalkBack, at 200% text and with reduced motion.
- [ ] Tablet and landscape layouts pass on a device, or the record says they were not run on one.
- [ ] All budgets P-1 to P-13 are measured and within target.
- [ ] Release checklist (SECURITY §13) is complete.
- [ ] The owner accepts, and only then the first public release is made.

## 7. M4 — Second harness

**Scope.** OpenCode adapter: pairing link and QR, password, several addresses, OpenTunnel address, sessions, stream, permissions, forms, models, push v2, live-voice spike.

**First tasks.** Record fixtures from a throwaway server; settle the **[U]** items in ADAPTERS §5; read the OpenTunnel documentation.

### Acceptance

- [ ] The M4 change touches no file in `core/ui`, `core/screen`, `core/state`, `core/surface` or `android/`, apart from contract fixes made separately first.
- [ ] The five journeys pass against a real OpenCode server.
- [ ] DSH and OpenCode sessions appear together on Hub, sorted by need.
- [ ] A sealed push arrives while the app is closed and opens the right session; a replay does not alert twice. If the server cannot send to our endpoint, this is recorded, Link mode covers it, and the owner decides whether that is acceptable.
- [ ] Reach through a tunnel works from a mobile network.
- [ ] No budget got worse than its target.

## 8. M5 — Gateway

**Design gate.** Before code: OGP v1 specification, threat model, verified ACP and native-stream facts, proof that Blood can run processes, PTYs and sockets on the host (otherwise Rust, D-12), and the owner's approval.

**Scope.** `openhubd` with pairing, Claude Code, Codex and one ACP agent; then further connectors, PTY, the MCP server, push sender, DSH watcher, connector and plugin manifests, basic follow-ups.

### Acceptance

- [ ] Claude Code, Codex and one ACP agent pass journeys 1, 3 and 4.
- [ ] A new ACP connector works without an app update.
- [ ] An exact approval on the phone results in exactly that action on the computer.
- [ ] A PTY session is labelled and offers no approval.
- [ ] An MCP client gets an answer through `ask_user`, and "no answer" after a timeout.
- [ ] `openhubd` refuses a public bind without the explicit setting; a revoked device is refused at once.
- [ ] Stopping `openhubd` leaves the user's agents and files intact.
- [ ] Push reaches a closed app from DSH through the watcher.

## 9. After M5

Not scheduled. Each item needs a decision record and its own acceptance: shared channels, Google Meet, host screen view and computer use, Smart Turn, mail and calendar follow-ups, agent transfers, routines, skills, a direct Console source, and OpenBot as a source. These rows are "Later" in [ECOSYSTEM.md](ECOSYSTEM.md) §2, so full OpenBot parity (O-3) is **not** reached at M5.

## 10. Gates per milestone

| Gate | M0 | M1 | M2 | M3 | M4 | M5 |
| --- | --- | --- | --- | --- | --- | --- |
| Guards and `tools/check` | ● | ● | ● | ● | ● | ● |
| Design gate (DESIGN §13) | ● | ● | ● | ● | ● | ● |
| Performance budgets | P-3, 5, 7, 9 | P-1–7, 9–11 | P-1–11 | all | all | all |
| Security checklist | – | logs, approvals | logs, approvals | full | full | full + gateway |
| Owner phone acceptance | ● | ● | ● | ● | ● | ● |
| Public release allowed | no | no | no | after acceptance | after acceptance | after acceptance |
