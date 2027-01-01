# Ecosystem

What OpenHub must cover, what it connects to, and what it adds. Marks: **[V]** read in a source, **[I]** inferred, **[U]** not verified.

Sources: README files of OpenBot, OpenCode Console CLI, OpenCode Mobile, its notify relay and opencode-voice; the legacy OpenCode 2.6.7 research; the legacy plans. READMEs state what their authors claim; nothing was run.

## 1. Position

| | OpenBot | OpenHub |
| --- | --- | --- |
| Main place | Desktop workspace that runs agents, with mobile and web clients | Phone hub for agents that already run in their own harness |
| Runtime | Starts and manages provider CLIs | Connects to harnesses; `openhubd` starts only what the user enables |
| Reach | Accounts, Signal, WebRTC and encrypted relay | Direct HTTPS, private overlay or tunnel; no OpenHub account |
| Licence | PolyForm Noncommercial: ideas only, no code, asset or string | MIT (D-22) |

OpenHub covers harnesses, agents **and the tools on and around them** (O-11). §2 is measured against OpenBot, §7 against every kind of surface, §8 against each harness.

"Accepts and exceeds" (O-3) means every row in §2 is in scope, with an owner and a milestone. The last rows ship in M8; parity is claimed only after the audit there, by the ten daily tasks of [OPENBOT-PARITY](plans/OPENBOT-PARITY.md) §5 (D-90). Hosted servers, billing, a wallet, CRM, an app builder, an email client and a marketplace are kept as free work for quiet times, outside this matrix ([DEVELOPMENT.md](DEVELOPMENT.md) §7).

## 2. OpenBot parity matrix

All OpenBot entries are **[V]** from its README unless marked. **Phone**: OpenHub's own work. **Host**: depends on the harness or `openhubd`. M6–M8 are defined in [ROADMAP.md](ROADMAP.md) §9–§11 and ordered by D-25.

| Capability | OpenBot | OpenHub path | Where | Milestone |
| --- | --- | --- | --- | --- |
| Proactivity, follow-ups | On by default; topics, attention limits, mailbox and calendar links | Phone shows, pauses and answers follow-ups (`follow_ups`). MCP `notify_user` and `ask_user` let any agent follow up. Off until enabled per source | Phone + host | M5 basic; mail, calendar, topics and attention limits M6 |
| Agent creation and editing | Prompt-driven, with section review | Native editor with review before save (`agents_edit`) | Host | M5 where supported |
| Many providers, ACP | Codex, Claude Code, Grok, OpenCode, Gemini, Cursor, Cline, Kimi, Devin, Copilot, Mistral, Hermes; custom ACP | Direct adapters plus gateway connectors | Host | M4 OpenCode, M5 ACP and native, M6 Grok |
| Custom model endpoints | OpenAI-compatible, detects Ollama and LM Studio | The phone lists and selects models, then adds and edits endpoints through the harness | Host | M2 select; editing M6 |
| Context monitoring | Per agent, automatic compaction | Meter from `context_usage`; `compact` action. No estimate when unreported | Phone + host | M2 where reported |
| Message queues | FIFO, pause, resume, cancel, crash-safe | Durable phone outbox; host queue through `queue`, `queue_edit` | Phone + host | M1 outbox, M2 queue |
| Agent-to-agent | Messages, replies, reactions, images, files | Shown as attributed blocks (`agent_messages`); sending through the gateway | Host | M5 view and send; reactions and transfers M8 |
| Google Meet | Agent joins as guest, transcribes, replies in chat | Needs a host browser agent. The phone offers join, leave and status, and states the consent duty | Host | M8 |
| MCP server | Scoped keys, remote access, OAuth | `openhubd mcp` with phone tools | Host | M5 |
| MCP client | Through providers and plugins **[I]** | See and toggle a harness's servers, their tools and prompts; then add, edit and sign in | Phone + host | M4 see and toggle, M6 manage |
| Obsidian | Plugin: chat, attach note or selection | Android share of text into any session; then pick a note from a vault folder on the host and attach it. No Obsidian plugin (I-2) | Phone / host | M3 share, M6 vault |
| Shared channel | One task owner, delegation, Stop, Resume, Reassign | Channel view (`channels`) with owner and controls | Host | M8 |
| Embedded browser | Persistent browser agents control | Browser stays on the host (Browse MCP, §4.6); the phone shows screenshots and steps. No browser in the app (I-1) | Host | M5 view, M7 take over |
| Glide, computer use | Voice overlay that controls apps; `cua-driver` | Runs on the computer. The phone starts, watches, approves and stops it | Host | M7 |
| Screen questions | Mark an area, ask about it | Share a screenshot from Android, crop or hide parts, ask. Host screen by `screen_view` | Phone / host | M3 phone; host M7 |
| Voice conversation, Smart Turn | Open microphone with end-of-turn detection | M2: on-device dictation. Then live voice through the source (§4.5). On-device end-of-turn detection needs a model choice | Phone + host | M2 dictation, M4 source voice (spike), M7 live voice and Smart Turn |
| Per-agent state | Model, reasoning, profile, notification, browser, panel | Per-session and per-source model, draft, scroll and alert level | Phone | M2–M3 |
| Notifications | Private alerts; phone alerts while away from the computer | Link, Refresh, or push as an option (D-114); answered requests are removed | Phone | M3 Link, M4 push |
| Widgets, share, app lock | Present in its mobile app **[V, legacy review]** | Attention, Hub and New widgets; share target; app lock | Phone | M3 |
| Remote access, relay | WebRTC, coturn, end-to-end encrypted WebSocket relay | Any HTTPS address, private overlay, OpenTunnel. No WebRTC: it needs a third-party library (I-13) | Phone | M1, tunnel M4 |
| Remote desktop | Sunshine-based | View and control the host screen. The video path is settled at the M7 design gate without a third-party library (I-13) | Phone + host | M7 |
| Accounts | Optional email-code accounts | No OpenHub account (ARCHITECTURE §1). The same result, one set of sources on every device, comes from encrypted device-to-device transfer | Phone | M8 |
| Marketplace, skills | Catalogue, local skills, revisions | Phone lists, runs and toggles skills; then browses catalogues, installs, updates and edits through the harness | Phone + host | M4 list, M6 manage |
| Routines, webhooks | Yes | Phone shows next and past runs, pause, run now, create and edit (`routines`); webhook addresses stay on the host | Phone + host | M6 |
| Languages | 18, including right-to-left | English and Persian, complete RTL; then further languages, each reviewed by a speaker | Phone | M0–M3, more M8 |

## 3. What OpenHub adds

1. **One Home across vendors**, sorted by what needs a person, without an account.
2. **Exact approvals as the main task**: full action, source and folder; Allow stays off while text is cut.
3. **Phone tools over MCP** (`ask_user`, `request_approval`), so an agent with no remote protocol can reach the user.
4. **Connect to what already runs.** OpenHub does not replace the harness or move the conversation.
5. **Native drawing with idle cost zero**, and an instant cached start with visible age.
6. **Persian first-class**: layout, digits, mixed-direction code and on-device dictation.
7. **Alerts without a vendor cloud**: a user-chosen push endpoint or a direct link.
8. **No remote code on the phone**: extensions are data.
9. **One Tools view for every harness**: MCP, plugins, skills, commands, hooks and automations of all sources in one shape, with the reason stated when something must be done on the computer.

Items 1, 2, 8 and 9 are design commitments, not measured advantages. OpenBot already has inline approvals, an offline outbox and an encrypted cache **[V, legacy review]**.

## 4. Anomaly integrations

### 4.1 Overview

| Service | Role for OpenHub | Evidence | Milestone |
| --- | --- | --- | --- |
| OpenCode server | Direct source | **[V]** | M4 |
| Pairing | Link, QR, password | **[V]** | M4 |
| OpenTunnel | Reachable HTTPS address | **[V]** from its documents and source; not run | M4; for `openhubd` M5 (D-113) |
| OpenCode Mobile push contract | Sealed closed-app alerts | **[V]** | M4 |
| Console, Go, Zen | Models, policies and event watches inside the harness; later a direct source | **[V]** CLI, **[U]** API | M4 display, M8 direct |
| opencode-voice | Spoken notices on the computer | **[V]** | None needed |
| OpenCode live voice | Voice conversation | **[I]** | M4 spike, M7 |
| Browse, Terminal Control | Host MCP servers | **[U]** | M5 view, M7 take over |
| TinyASR | On-device dictation | **[I]** | M2 |
| Hex | Speech reference | **[U]** | None planned |
| Blood | Language and renderer | **[V]** use | M0 |
| Rune UI | Name found in OpenCode's web client | **[I]** | None |
| models.dev | Model names and limits | **[I]** | Optional |
| tear | Role not established | **[U]** | None |

### 4.2 Console, Go and Zen

**[V]**, from the Console CLI README:

- `@opencode/console` connects Claude Code, Pi, Codex, DeepSeek Harness, Hermes Agent and OpenClaw to a Console workspace: models, MCP servers, skills, instructions and tool-call policies. OpenCode connects by itself.
- `--go` uses Go's models; `--keep-provider` keeps the user's own Claude or ChatGPT sign-in and still applies policies.
- Event watches wake idle Pi, Claude Code and DeepSeek Harness sessions; Codex receives updates only during a turn or with the next prompt. Wakes are limited to 5 in 10 minutes and 20 since the last prompt.
- "A reply you write yourself, such as from your phone, wakes the session either way."
- The package exports its wire schemas (`event-watch`, `event-watch-tool`, `contract`). Licence MIT.
- From OpenBot's README: Go models use the `opencode-go/` prefix; keys come from `opencode.ai/auth`; free models need no sign-in.

What this means:

| Point | Decision |
| --- | --- |
| Setup | Done on the computer by the Console CLI. OpenHub does not repeat it and holds no Console or Go key |
| Model picker | Shows the model list the source reports, with its Go, Zen or free label |
| Policy result | A call blocked by policy is a `Notice` naming the workspace policy, not an approval |
| Event watch | An update is an attributed `Notice`; its text is untrusted |
| Direct Console source | Workspaces, usage and artifacts need a public API and user sign-in **[U]**. M8; if no API exists by then, the outcome is "computer" with that reason |
| Schemas | May be used as a reference for fixtures. The TypeScript package is not a dependency (I-2) |

### 4.3 Remote, Pairing and OpenTunnel

- `opencode pair --remote` creates `<route>.<id>.opentunnel.xyz`. TLS ends at the client, so the relay does not see plaintext **[V]**. The route name is not authentication **[V]**, and it is visible in DNS and in the TLS greeting **[I]**. The operator controls the domain, so it could obtain a second certificate **[I]**; a TLS check proves the name, not the computer.
- To the phone it is a normal HTTPS source. The app shows "Through a tunnel" and keeps LAN addresses as candidates.
- The tunnel is started and consented to on the computer. The phone does not expose a computer to the internet.
- `OPENTUNNEL_API` selects a self-hosted relay **[V]**; nothing changes on the phone.
- For `openhubd` it is an optional path from M5, after sealing and key pinning (D-113). For DSH it may work the same way **[U]**.

### 4.4 OpenCode Mobile push

Android app: Kotlin and Compose; relay: stateless Cloudflare Worker **[V]**. Full contract in [ADAPTERS.md](ADAPTERS.md) §5.4. Points that shape OpenHub:

- The hosted relay serves Anomaly's own app identities, so OpenHub uses its **own** endpoint with the same sealed format.
- A relay URL is a bearer capability for 30 days: a leak allows generic alerts or replays, not reading **[V]**. OpenHub ignores repeated boxes.
- Relay limits, useful as our own ceiling: 20 alerts per device per minute, box at most 2700 bytes **[V]**.
- Always show something for a non-silent push; Android may lower the priority of apps that do not **[V]**.

### 4.5 Voice

- **opencode-voice** is a plugin with a `speak` tool: ElevenLabs v3 text-to-speech, played with `afplay`, macOS only **[V]**. It speaks on the computer. It is **not** a realtime voice protocol and offers the phone no audio stream. OpenHub shows its call as a step.
- **Live voice.** OpenCode 2.6.7 has a WebSocket for voice **[V]**, and its mobile app is described as voice-first **[V, legacy review]**. The message format, provider and audio codec are **[U]**. M4 includes a spike; `voice_live` is declared only if it works. M7 completes live voice, including sources without their own, and on-device end-of-turn detection.
- From M4, default spoken reply without a source voice: Android's own text-to-speech, off until enabled, short notices only.
- Audio leaves the phone only in live voice, with a visible recording state and the destination named.

### 4.6 Browse and Terminal Control

Names come from the owner's list. The Browse README in the research folder was empty and no Terminal Control document was found, so tools and transport are **[U]**. Browse is MIT according to the inspection in D-22; Terminal Control's licence is **[U]**.

Planned use: both run on the computer as MCP servers configured in the harness or in `openhubd`. Their calls appear as steps and their images as image blocks; approvals follow the harness. OpenHub needs no special code, which is the point of the neutral model. Until M7, "Take over" opens on the computer; M7 adds it on the phone where the server allows it.

### 4.7 Speech, language and UI projects

| Project | Use | Limit |
| --- | --- | --- |
| Blood | All of `core/`, pinned in `vendor/blood` | Issues only upstream; pre-alpha |
| TinyASR | `vendor/tinyasr`, Persian and English dictation | Passed with real models on a computer in the legacy app; untested on a phone |
| Hex | Possible reference for dictation behaviour | Issues only upstream; not a dependency |
| Rune UI | The name appears in OpenCode's web client, which is Rust compiled to WebAssembly **[V]** | No code use: it targets the web |
| models.dev | Could supply display names and context limits when a source omits them **[I]** | Fetching would be a new outside request; needs a decision. The source's own data always wins |
| tear | No source read | Not used until its purpose is known |

## 5. Extension architecture

```text
                    ┌──────────── phone ────────────┐
 Adapter (Blood) ───┤ neutral model · capabilities  │
 Plugin (data) ─────┤ actions · cards · replies     │
                    └───────────────▲───────────────┘
                                    │ OGP v1
                    ┌──────── openhubd (host) ──────┐
 Connector ─────────┤ ACP · native stream · PTY     │
 MCP server ────────┤ ask_user · notify_user · …    │
 Push sender ───────┤ sealed box → user's endpoint  │
                    └───────────────────────────────┘
```

| Extension point | Who writes it | Needs an app release |
| --- | --- | --- |
| Adapter | This repository | Yes |
| Connector | Anyone, on their host | No |
| Plugin manifest | A source or gateway | No |
| MCP tools towards the phone | Any MCP client | No |
| Harness's own MCP servers and plugins | Harness ecosystem | No |

Rules for connectors, plugins and MCP are in ADAPTERS §7–§9; threats are in SECURITY §11 and §14.

## 6. Harness matrix

"Planned" describes the intended result; nothing works today.

| Harness | Path | Approvals | Closed-app alerts | Milestone |
| --- | --- | --- | --- | --- |
| DSH | Direct | Planned, exact | Link; push through `openhubd` | M1 |
| OpenCode | Direct | Planned, exact | Push v2 or Link | M4 |
| Codex | Gateway, App Server over stdio **[V]** | Planned **[U]** | Gateway push | M5 |
| Claude Code | Gateway, stream JSON **[V]** or MCP approval tool | Planned **[U]** | Gateway push | M5 |
| Gemini | Gateway, ACP **[U]**; OpenBot uses Google's Antigravity CLI **[V]** | **[U]** | Gateway push | M5 |
| Cursor, Cline, Kimi, Devin, Copilot, Mistral Vibe, Hermes | Gateway, ACP **[V, via OpenBot]** | Per agent **[U]** | Gateway push | M5, one by one |
| Grok CLI, OpenClaw | Gateway; protocol **[U]** | **[U]** | Gateway push | M6 |
| Pi | Direct through **pi-web**, the host-side HTTP + SSE bridge for Pi (D-147). Early subset: history, serving snapshots, prompt, queue, stop, create, rename, model list and choose | Not offered through pi-web at `61e0d01`: its RPC worker does not answer extension dialogs and exposes no approval route (D-148) | Link only; pi-web push routes are not wired | Early, before M6 (D-147); full M6 open |
| OpenBot | Its scoped MCP server **[V]** through `openhubd`; tool set not read | **[U]** | – | M8 |
| Other terminal programs | Gateway PTY | None | Exit only | M5 |

A row moves from "planned" to "supported" only with a fixture, a passing contract suite, a complete inventory (§8) and a recorded run on a phone.

**Pi (D-147, D-148).** Pi itself has only stdio RPC/JSONL, so OpenHub connects to pi-web on the computer by address and token. The adapter lives in `core/adapter/pi/`, has real local recordings in `fixtures/pi/`, host tests in `core/test/pi_tests.blood`, and the complete surface inventory in [coverage/pi.md](coverage/pi.md). Partial phone QA was run on 2027-01-01 against a local headless pi-web with fixture sessions (Connect/sign-in, Hub, transcript, prompt, live SSE; `docs/acceptance/2027-01-01-pi-qa.md`); a real model turn, real tunnel, history paging/queue/actions UI, light/Persian/200% and TalkBack are still open; approvals and questions are not offered by pi-web.

## 7. Surface coverage

Every kind of surface a harness or agent can have (D-24). A row is delivered when the first source supports it; further sources follow with their own adapter or connector. "Manage" means add, edit, install or remove through an operation the harness offers, under SECURITY §14. Flags are defined in ADAPTERS §10.

**Owners.** The phone side of every row belongs to `core/` (shared screens and state). The source side belongs to:

| Rows | Source-side owner |
| --- | --- |
| C-1 to C-13, C-15, C-16, C-18 to C-25, C-29, C-38 to C-45 | The harness's direct adapter, or its `openhubd` connector |
| C-14, C-17 (gateway connectors), C-26 to C-28, C-30 to C-36 | `openhubd`, or the harness where it has its own |
| C-17 (apps) | The harness |
| C-37, C-46 to C-50 | The phone alone, apart from push sending and pairing at the source |
| C-51 | Every adapter and connector |

### 7.1 Conversation and work

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-1 | Transcript, history, streaming | Read natively, from cache first | `history` | M1 |
| C-2 | Tool steps and full output | Grouped steps; full text on demand | `output` | M1 steps, M2 output |
| C-3 | Approvals and questions | Exact card, answered in place | `approvals`, `approval_scopes`, `questions` | M1 |
| C-4 | Prompt, queue, steer, stop | Composer and queue view | `queue`, `queue_edit`, `steer`, `cancel` | M1 send and stop, M2 rest |
| C-5 | Plans, task lists, reasoning summaries | Live checklist; reasoning folded, only as reported | `tasks`, `reasoning` | M2 |
| C-6 | Create, rename, archive; fork, rewind, checkpoints, export | Session menu; rewind states what it undoes | `create`, `rename`, `archive`, `fork`, `rewind`, `export` | M1–M2 basics, M4 rest |
| C-7 | Search | Titles locally, full text at the source | `search` | M2 |
| C-8 | Attachments to the agent | Images, camera, shared files and text | `attach_image`, `attach_file` | M2 images, M3 share and files |
| C-9 | Files from the computer | Receive; then browse, preview, download and upload in allowed folders | `files` | M5 receive, M6 browse |
| C-10 | Diffs, git state, worktrees, pull requests | Read diffs; then commit, branch and worktree actions the harness offers | `diffs`, `vcs` | M4 read, M6 act |

### 7.2 Tools and extensions

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-11 | Built-in tools | List with state and policy | `tools_list` | M4 |
| C-12 | MCP servers the harness uses (client) | Health, sign-in state, toggle; then manage and sign in | `mcp_manage` | M4, manage M6 |
| C-13 | MCP tools, resources and prompts | List per server; attach a resource; run a prompt as a command | `mcp_manage` | M4 |
| C-14 | MCP server towards the phone | `ask_user`, `notify_user`, `request_approval`, `send_to_phone` | gateway | M5 |
| C-15 | MCP Apps and GUI plugins | Data as native blocks; the interface opens on the computer (D-13) | `plugins` | M4 |
| C-16 | Plugins and extensions | List, contents, toggle; then manage | `plugins` | M4, manage M6 |
| C-17 | Connectors: apps linked to a harness (mail, chat, trackers, drives) and gateway connectors | State, toggle, reconnect; app sign-in finishes in the user's browser | `connectors` | M5 gateway, M6 apps |
| C-18 | Skills | List, read, run; then manage and see revisions | `skills` | M4, manage M6 |
| C-19 | Commands | Picker in the composer with arguments; then manage | `commands` | M4, manage M6 |
| C-20 | Hooks | Hook runs and blocks shown as attributed notices; then list, toggle, edit | `hooks` | M4 runs, M6 manage |
| C-21 | Instructions and memory files | Read; then edit with a diff | `instructions` | M6 |
| C-22 | Permission modes, rules, sandbox, workspace policy | Show and switch mode; then edit rules, with their reach stated | `permission_mode`, `permission_rules` | M4 mode, M6 rules |
| C-23 | Marketplaces and catalogues | Browse, install, update, with source and requested rights shown | `catalogue` | M6 |

### 7.3 Agents and automation

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-24 | Subagents and teams | Nested, attributed work; open, message or stop one | `subagents` | M4 view, M5 control |
| C-25 | Agent definitions | List and choose; edit with review | `agents_list`, `agents_edit` | M4 list, M5 edit |
| C-26 | Background tasks | Running and finished tasks, output, stop | `background` | M5 |
| C-27 | Agent-to-agent messages | Attributed blocks, sending; then reactions and transfers | `agent_messages` | M5, rest M8 |
| C-28 | Shared channels | Owner, delegate, Stop, Resume, Reassign | `channels` | M8 |
| C-29 | Automations: schedules, routines, loops, webhooks, event watches | Watch notices; then next run, history, pause, run now, create | `routines` | M4 notices, M6 manage |
| C-30 | Proactivity and follow-ups | See, answer, pause, limit; mail and calendar sources | `follow_ups` | M5, sources M6 |
| C-31 | Meetings (Google Meet) | Join, leave, status, transcript; consent duty stated | `meetings` | M8 |

### 7.4 Computer

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-32 | Terminals | Gateway PTY; then a harness's own terminals: view, type, stop | `terminal` | M5, M6 |
| C-33 | Browser control | Steps and screenshots; then take over and hand back | `browser` | M5 view, M7 |
| C-34 | Computer use, Glide-like control | Start, watch, approve, stop | `computer_use` | M7 |
| C-35 | Host screen and remote desktop | Ask about a screen area; view; control | `screen_view`, `screen_control` | M7 |
| C-36 | Local servers and previews | List; open in the user's browser when an address is reachable | `previews` | M6 |

### 7.5 Voice

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-37 | Speech to text | On-device dictation, Persian and English | – | M2 |
| C-38 | Text to speech | Android's own voice, or the source's | `voice_out` | M4 |
| C-39 | Live conversation, Smart Turn | Open microphone with visible state and named destination | `voice_live` | M4 spike, M7 |

### 7.6 Settings and accounts

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-40 | Model and effort | Choose per session | `set_model`, `set_effort` | M2 |
| C-41 | Providers and custom endpoints | List, test, manage; keys go to the computer and are not kept | `providers` | M6 |
| C-42 | Harness accounts, plan, limits, cost | Which account, what is left, as reported; then sign in, switch, sign out | `accounts`, `cost` | M4 view, M6 manage |
| C-43 | Context and compaction | Meter and compact | `context_usage`, `compact` | M2 |
| C-44 | Harness settings, version, updates, diagnosis | Version; then settings with a diff, update, run diagnosis | `harness_settings` | M4 version, M6 |
| C-45 | Console, Go, Zen | Labels and policy notices; then a direct source | – | M4, M8 |

### 7.7 The phone and its reach

| # | Surface | On the phone | Flags | Milestone |
| --- | --- | --- | --- | --- |
| C-46 | Notifications | Link, push, refresh; per-source level | `push` | M3, push M4 |
| C-47 | Widgets, share target, shortcuts, app lock | Three widgets, share from any app, system lock | – | M3 (first widget M0) |
| C-48 | Remote access and tunnels | Candidate addresses, tunnel and encryption state. A tunnel is started on the computer | – | M1, tunnel M4 |
| C-49 | Pairing, devices and transfer | Pair, revoke; then move sources between the user's devices | – | M1 pair, M5 revoke list, M8 transfer |
| C-50 | Languages | English and Persian, then more | – | M0–M3, M8 |
| C-51 | Anything else a source reports | An `other` item with its name, and "On the computer" | any | M4 |
| C-52 | Hub harnesses and agents (D-150): installed/detected/available harnesses on a hub, add/install/configure/stop/update/remove, hub agent catalog | Hub list/detail; add harness with consent; manage and remove with confirmation; direct link vs gateway-managed stated honestly | `hub_manage`, `agents` (planned with first hub/gateway implementation) | M6 / hub core (#189–#193) |

A new kind of surface gets a row here, with an owner and a milestone, in the change that discovers it.

## 8. Coverage per harness

The first task for each harness is its inventory in `docs/coverage/<id>.md`: every surface of the pinned version against every row of §7, with one outcome from D-24 and the evidence. A blank cell fails the milestone.

The table below only says what to look for. **● expected, ? to be found out, – impossible on that path.** Every cell is **[U]** unless noted: it is general knowledge or a guess, not a source read for these documents.

| Rows | DSH | OpenCode | Claude Code | Codex | Gemini CLI | Other ACP agents | PTY |
| --- | --- | --- | --- | --- | --- | --- | --- |
| C-1 to C-4 conversation, decisions | ● | ● | ● | ● | ● | ● | output, input and stop only |
| C-5, C-6 plans, session actions | ? | ● | ● | ● | ? | ? | – |
| C-7, C-8 search, attachments | ● | ● | ● | ● | ? | ? | – |
| C-9, C-10 files, diffs, git | ? | ● | ● | ● | ? | ? | files through `openhubd` |
| C-11 to C-15 tools, MCP | ● MCP **[V]** ¹ | ● | ● **[V]** ¹ | ● **[V]** ¹ | ● | ? | – |
| C-16, C-17, C-23 plugins, connectors, catalogues | ? | ● plugins | ● | ? | ● extensions | ? | – |
| C-18, C-21 skills, instructions | ● **[V]** ¹ | ● | ● **[V]** ¹ | ● **[V]** ¹ | ● | ? | – |
| C-19 commands | ? | ● | ● | ● | ● | ? | typed by the user |
| C-20 hooks | ? | ? | ● | ? | ? | ? | – |
| C-22 permissions, policy | ● policy **[V]** ¹ | ● | ● **[V]** ¹ | ● **[V]** ¹ | ● | ? | – |
| C-24 to C-26 subagents, agents, tasks | ? | ● | ● | ? | ? | ? | – |
| C-29 automations, watches | ● watch **[V]** ¹ | ? | ● watch **[V]** ¹ | ● watch **[V]** ¹ | ? | ? | – |
| C-32 terminals | ? | ● | ? | ? | ? | ? | ● |
| C-33 to C-36 browser, screen, previews | ? | ? | ? | ? | ? | ? | – |
| C-38, C-39 voice | ? | ● **[I]** §4.5 | ? | ? | ? | ? | – |
| C-40 to C-44 models, accounts, settings | ● models | ● | ● | ● | ● | ? | – |

¹ From the Console CLI README (§4.2): it sets up models, MCP servers, skills, instructions and tool-call policies for this harness, and delivers event watches. That the harness's own API lets a phone see or change them is **[U]**.

- Rows not in the table are the phone's or the gateway's own work: C-14, C-27, C-28, C-30, C-31, C-37 and C-45 to C-51.
- Hermes Agent, OpenClaw and Grok CLI get their own inventories with their connectors.
- **Pi** has its inventory in [coverage/pi.md](coverage/pi.md) (D-147, D-148): it connects directly through pi-web, with only the subset the adapter and pi-web actually implement; the rest is listed there as open, computer, not offered, or outside this bridge.
- Where a harness has a surface but no API for it, `openhubd` may read the harness's documented files on the host. It writes them only through the harness, or with the diff and confirmation in SECURITY §14.
