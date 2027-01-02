# Roadmap

Current milestone: **M0, blocked by spikes S-6 and S-4 and not accepted.** On 2026-12-30 scrolling failed its frame-pacing gate (D-33) and mixed Persian and Latin text failed its order check (D-34). S-5 passed for Blood's native accessibility path, with the human TalkBack checks still open (D-36). S-2 passed: Blood runs headless from a service without a GPU context, with widget text measurement still open then (D-37). The Attention widget is built since 2027-01-01 and measures its text through Java; it was seen on the phone on 2027-01-01 in dark/light, English/Persian, sample needs-you and empty release states (partial, `docs/acceptance/2027-01-01-wave5-qa.md`; remaining checklist open) (D-131). Neither pass unblocks M0. On 2026-12-31 both faults got an answer in our own code (D-127, D-130), tested on the host only: **both spikes stay failed until they pass on the phone.** Quality is not lowered: independent work continues while the blockers are solved (D-35). Only the current milestone is implemented (AGENTS §7).

**Owner-approved direction (D-154, 2027-01-02).** G00 passed independent review on candidate `G00-R2`; the owner authorized G01 only. The first product release requires complete applicable support for **OpenCode, DeepSeek Harness, Codex, Pi and Claude Code**, with a persistent hub-owned OpenHub Agent identity distinct from harness/native preset/provider/model/execution. The G00–G13 checkpoint sequence (see D-154) is the approved delivery and review path; each later stage still stops for independent review. This authorization **does not claim M0 passed** and preserves all M0 acceptance obligations, milestone gates and `0.0.1x` version policy. G01 covers only issues #194–#199; existing deep-review holds on #189–#193 and blocked issues remain.

When each milestone is expected, what blocks it and what runs beside it: [CORE-TIMELINE](plans/CORE-TIMELINE.md).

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
| M6 Tools and automations | Everything around the agents, managed from the phone; links between computers | M5 and its design gate |
| M7 Voice and screens | Talk to agents; see and steer browser and desktop | M6 and its design gate |
| M8 Together | Channels, meetings, remaining sources; parity audit | M7 and its design gate |

Which surface arrives when is fixed row by row in [ECOSYSTEM.md](ECOSYSTEM.md) §7. A milestone's scope includes every row that names it. If a row cannot be met, a decision record moves it; it is never dropped.

Issues with the label `priority/when-idle` are in no milestone. They gate nothing and are not in the audit of M8 (D-90, [DEVELOPMENT.md](DEVELOPMENT.md) §7).

## 3. M0 — Design on the phone

**Scope.** Scaffold, design system, and Hub, Connect, Session with approval, Settings and one widget, all driven by the `demo` adapter. Settings includes the full customiser for the user's colour (D-30) and the mode, dark by default (D-31). No network connection to a real harness.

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
LICENSE                                   present (MIT, D-22)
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
android/app/src/test/                     Java host tests, plain main runner (D-28)
fixtures/demo/  fixtures/golden/
docs/acceptance/M0.md
```

Files not in this list arrive with the milestone that uses them. `net.blood` and `vault.blood` contain only the interface the contract needs; their Java side comes in M1.

### Acceptance

- [ ] `tools/build` makes an installable APK from a clean clone; `tools/check` passes and every guard fails on its forbidden example.
- [ ] The APK contains no WebView use, JavaScript, DSH identity or third-party Java library.
- [ ] Hub, Connect, Session with approval, Settings and the Attention widget are visible on the owner's phone, clearly labelled as sample data.
- [ ] The owner has seen light, dark, English and Persian, and approves shape, colour, type and motion.
- [ ] A new install opens in dark while the phone is set to light. Light and System can be chosen in Settings, apply at once and survive an app restart (D-31).
- [ ] The accent is neutral by default (`#161616` light, `#FAFAFA` dark). A custom colour set by the owner for each mode appears at once on every M0 screen and the widget, survives an app restart, and resets to the default.
- [ ] A cut approval keeps Allow disabled until its full text is shown.
- [ ] Harness marks move in all states; the owner confirms Q-5.
- [ ] P-3, P-5, P-7 and P-9 are measured and within target.
- [ ] All six spikes have a recorded result.
- [ ] The record names the acceptance phone (D-23) with the display rates it offers.

## 4. M1 — Hub

**Scope.** DSH adapter, native QR, pairing and sign-in, several sources at once, session list, transcript with text, code and grouped steps, history, streaming, prompt, stop, approvals, questions, store with sealed secrets, drafts and outbox.

**State, 2026-12-31.** The DSH adapter and its inventory exist ([coverage/dsh.md](coverage/dsh.md), D-49), proven against isolated servers of 0.3.0-rc.1 and 0.4.1-alpha.1. Nothing below is ticked: the owner's own server and a phone have not been tried.

**First task.** Check pairing, history, approvals and prompt de-duplication against the owner's deployed DSH, with permission, and record fixtures. Write the DSH inventory (D-24), covering its tools as well as its sessions.

### Acceptance

- [ ] The DSH inventory has an outcome or an open row with a milestone for every surface.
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

**Scope.** Full Markdown and tables, tool output, images, model choice, rename, search, queue, task lists, context meter where reported, New flow, on-device dictation.

### Acceptance

- [ ] Journeys 3 and 4 pass, in Persian and English.
- [ ] The owner uses OpenHub for one full working day without needing a browser for DSH.
- [ ] Dictation works offline in both languages on the phone and never sends by itself.
- [ ] Unsupported content states what it is; nothing disappears.
- [ ] Mixed Persian and code text is readable and copies correctly.
- [ ] P-1 to P-11 are within target.

## 6. M3 — Everywhere

**Scope.** Link mode, refresh job, notifications, three widgets, share target, screenshot questions, app lock, app shortcuts, tablet layouts, complete Persian, accessibility pass. Push receiving comes with its first sender in M4 (D-114).

### Acceptance

- [ ] With the app closed and the screen off for an hour, a new approval alerts within 10 s in Link mode.
- [ ] A request answered on the computer removes its notification.
- [ ] No notification has a control that answers a request, and none shows a command, path or output (D-115).
- [ ] Widgets show true data with its time and never approve.
- [ ] The five journeys pass with TalkBack, at 200% text and with reduced motion.
- [ ] Tablet and landscape layouts pass on a device, or the record says they were not run on one.
- [ ] All budgets P-1 to P-13 are measured and within target.
- [ ] Release checklist (SECURITY §13) is complete.
- [ ] The owner accepts, and only then the first public release is made.

## 7. M4 — Second harness

**Scope, in this order.**

1. **Shared surfaces**, built against `demo` and DSH before the new adapter: the `Item` contract (ADAPTERS §13), the Source and Tools screens, command picker, diffs, nested subagent steps, account and usage view, spoken replies.
2. **OpenCode adapter:** pairing link and QR, password, several addresses, OpenTunnel address, sessions, stream, permissions, forms, models, a UnifiedPush receiver with push v2, live-voice spike, and its tools: MCP, plugins, skills, commands, agents.

**Engineering path.** Detailed ordered slices, checklists and done criteria: [OPENCODE-REMOTE.md](OPENCODE-REMOTE.md).

**First tasks.** Write the OpenCode inventory; record fixtures from a throwaway server; settle the **[U]** items in ADAPTERS §5; read the OpenTunnel documentation.

### Acceptance

- [ ] The OpenCode inventory is complete, and every surface marked for M4 works or is listed with its reason.
- [ ] MCP servers, plugins, skills, commands and agents of DSH and OpenCode appear in one Tools view, as far as each source reports them; an MCP server can be switched off and on where the source allows it.
- [ ] The OpenCode adapter change touches no file in `core/ui`, `core/screen`, `core/state`, `core/surface` or `android/`, apart from contract fixes made separately first.
- [ ] The five journeys pass against a real OpenCode server.
- [ ] DSH and OpenCode sessions appear together on Hub, sorted by need.
- [ ] A sealed push arrives while the app is closed and opens the right session; a replay does not alert twice. If the server cannot send to our endpoint, this is recorded, Link mode covers it, and the owner decides whether that is acceptable.
- [ ] Reach through a tunnel works from a mobile network.
- [ ] No budget got worse than its target.

## 8. M5 — Gateway

**Design gate.** Before code: OGP v1 specification, threat model, verified ACP and native-stream facts, proof that Blood can run processes, PTYs and sockets on the host (otherwise Rust, D-12), and the owner's approval. Its texts and throwaway spikes may be worked on now (D-93): the draft is [OGP-V1](plans/OGP-V1.md). Product code may not.

**Scope.** `openhubd` with pairing, Claude Code, Codex and one ACP agent; then further connectors, PTY, the MCP server, push sender, DSH watcher, connector and plugin manifests, basic follow-ups, agent definitions, subagent control, background tasks, agent messages, files sent to the phone, browser steps.

### Acceptance

- [ ] Claude Code, Codex and each ACP agent that ships has a complete inventory, including its MCP servers, plugins, skills, commands, hooks and subagents.
- [ ] Claude Code, Codex and one ACP agent pass journeys 1, 3 and 4.
- [ ] A new ACP connector works without an app update.
- [ ] An exact approval on the phone results in exactly that action on the computer.
- [ ] A PTY session is labelled and offers no approval.
- [ ] An MCP client gets an answer through `ask_user`, and "no answer" after a timeout.
- [ ] `openhubd` refuses a public bind without the explicit setting; a revoked device is refused at once.
- [ ] Stopping `openhubd` leaves the user's agents and files intact.
- [ ] Push reaches a closed app from DSH through the watcher.

## 9. M6 — Tools and automations

The order of M6–M8 and its reasons are in D-25. OpenBot parity (O-3) is not reached before the audit in M8.

**Design gate.** Before code: which management operations each harness really offers, the change and confirmation flow (SECURITY §14), file and terminal limits, and the owner's approval.

**Scope.**

- **Manage**, not only see: MCP servers, plugins, app connectors, skills, commands, hooks, instructions, permission rules, catalogues.
- **Automations:** schedules, routines, webhooks, event watches. Follow-ups from mail and calendar, with topics and attention limits.
- **Harness:** providers and custom endpoints, accounts, settings, updates, diagnosis.
- **Computer:** file browsing and transfer, vault notes, git and worktree actions, harness terminals, previews.
- **Connectors:** Grok CLI, Pi, OpenClaw.
- **Links between computers** (D-100, moved from M8): two gateways pair, and sealed messages of agents wait for a computer that sleeps. The path is direct, a tunnel or a relay that the user runs.

### Acceptance

- [ ] For Claude Code, Codex, OpenCode and DSH, every surface marked for M6 works on the phone, or its inventory names the invariant, safety rule or missing API that prevents it.
- [ ] Adding an MCP server and editing a hook show the exact change first; a change made meanwhile on the computer is not overwritten.
- [ ] A routine can be created, paused, run now and read back; the computer shows the same state.
- [ ] A file goes both ways; a path outside the allowed folders is refused.
- [ ] A terminal is off until enabled on the computer, and closes when revoked.
- [ ] No provider key is found in the phone's storage or logs.
- [ ] A question to an agent on a sleeping computer is answered after it wakes, once, and neither a tunnel nor a relay learns what it says (D-100).

## 10. M7 — Voice and screens

**Design gate.** Before code: live-voice protocol, model and licence for end-of-turn detection, video and input path without a third-party Java library and any change to I-4, threat model for remote control, new performance budgets, and the owner's approval.

**Scope.** Live voice, Smart Turn, browser take-over, questions about the host screen, screen view and control, computer use and Glide-like control.

### Acceptance

- [ ] A spoken conversation works in English and Persian; the destination of the audio is always visible.
- [ ] End of turn is detected on the phone; nothing is approved by voice.
- [ ] The user can take over a host browser and hand it back to the agent.
- [ ] Computer use can be watched and is stopped at once from the phone.
- [ ] Remote control needs consent on the computer, shows there while active and ends with the screen.

## 11. M8 — Together

**Design gate.** Before code: channel ownership rules, meeting consent duties, transfer encryption, facts about the OpenBot MCP server and a Console API, and the owner's approval.

**Scope.** Shared channels, agent reactions and transfers, Google Meet, OpenBot as a source, a direct Console source, encrypted transfer of sources between devices, further languages.

### Acceptance

- [ ] A channel shows its task owner; Stop, Resume and Reassign work from the phone.
- [ ] An agent joins a meeting only after the user confirms, and the transcript reaches the session.
- [ ] Sources move to a second device without a server that can read them.
- [ ] **Coverage audit:** every row of ECOSYSTEM §2 and §7 has a fixture and a phone run, or a recorded reason under D-24; every inventory is current. Only then may O-3 and O-11 be called met.

## 12. Gates per milestone

| Gate | M0 | M1 | M2 | M3 | M4 | M5 | M6–M8 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Guards and `tools/check` | ● | ● | ● | ● | ● | ● | ● |
| Design gate (DESIGN §13) | ● | ● | ● | ● | ● | ● | ● |
| Performance budgets | P-3, 5, 7, 9 | P-1–7, 9–11 | P-1–11 | all | all | all | all + those set at the design gate |
| Security checklist | – | logs, approvals | logs, approvals | full | full + tools | full + gateway | full + tools and gateway |
| Harness inventories (D-24) | – | DSH | DSH | DSH | + OpenCode | + gateway harnesses | all, audited in M8 |
| Owner phone acceptance | ● | ● | ● | ● | ● | ● | ● |
| Public release allowed | no | no | no | after acceptance | after acceptance | after acceptance | after acceptance |
