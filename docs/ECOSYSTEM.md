# Ecosystem

What OpenHub must cover, what it connects to, and what it adds. Marks: **[V]** read in a source, **[I]** inferred, **[U]** not verified.

Sources: README files of OpenBot, OpenCode Console CLI, OpenCode Mobile, its notify relay and opencode-voice; the legacy OpenCode 2.6.7 research; the legacy plans. READMEs state what their authors claim; nothing was run.

## 1. Position

| | OpenBot | OpenHub |
| --- | --- | --- |
| Main place | Desktop workspace that runs agents, with mobile and web clients | Phone hub for agents that already run in their own harness |
| Runtime | Starts and manages provider CLIs | Connects to harnesses; `openhubd` starts only what the user enables |
| Reach | Accounts, Signal, WebRTC and encrypted relay | Direct HTTPS, private overlay or tunnel; no OpenHub account |
| Licence | PolyForm Noncommercial: ideas only, no code, asset or string | See DECISIONS §3 |

"Accepts and exceeds" (O-3) means every row in §2 has a named path. It does **not** mean every row ships by M5.

## 2. OpenBot parity matrix

All OpenBot entries are **[V]** from its README unless marked. **Phone**: OpenHub's own work. **Host**: depends on the harness or `openhubd`. **Later**: after M5, each with its own decision record.

| Capability | OpenBot | OpenHub path | Where | Milestone |
| --- | --- | --- | --- | --- |
| Proactivity, follow-ups | On by default; topics, attention limits, mailbox and calendar links | Phone shows, pauses and answers follow-ups (`follow_ups`). MCP `notify_user` and `ask_user` let any agent follow up. Off until enabled per source | Phone + host | M5 basic; mail and calendar Later |
| Agent creation and editing | Prompt-driven, with section review | Native editor with review before save (`agents_edit`) | Host | M5 where supported |
| Many providers, ACP | Codex, Claude Code, Grok, OpenCode, Gemini, Cursor, Cline, Kimi, Devin, Copilot, Mistral, Hermes; custom ACP | Direct adapters plus gateway connectors | Host | M4 OpenCode, M5 rest |
| Custom model endpoints | OpenAI-compatible, detects Ollama and LM Studio | Configured in the harness; the phone lists and selects models | Host | M2 select; editing Later |
| Context monitoring | Per agent, automatic compaction | Meter from `context_usage`; `compact` action. No estimate when unreported | Phone + host | M2 where reported |
| Message queues | FIFO, pause, resume, cancel, crash-safe | Durable phone outbox; host queue through `queue`, `queue_edit` | Phone + host | M1 outbox, M2 queue |
| Agent-to-agent | Messages, replies, reactions, images, files | Shown as attributed blocks (`agent_messages`); sending through the gateway | Host | M5 view; reactions and transfers Later |
| Google Meet | Agent joins as guest, transcribes, replies in chat | Needs a host browser agent. The phone offers join, leave and status, and states the consent duty | Host | Later |
| MCP server | Scoped keys, remote access, OAuth | `openhubd mcp` with phone tools | Host | M5 |
| MCP client | Through providers and plugins **[I]** | See and toggle a harness's servers | Phone + host | M4–M5 |
| Obsidian | Plugin: chat, attach note or selection | Android share of text into any session. A vault can be reached by an MCP server on the host | Phone / host | M3 share; plugin not planned |
| Shared channel | One task owner, delegation, Stop, Resume, Reassign | Channel view (`channels`) with owner and controls | Host | Later |
| Embedded browser | Persistent browser agents control | Browser stays on the host (Browse MCP, §4.6); the phone shows screenshots and steps. No browser in the app (I-1) | Host | M5 view |
| Glide, computer use | Voice overlay that controls apps; `cua-driver` | Runs on the computer. The phone starts, watches, approves and stops it | Host | Later |
| Screen questions | Mark an area, ask about it | Share a screenshot from Android, crop or hide parts, ask. Host screen by `screen_view` | Phone / host | M3 phone; host Later |
| Voice conversation, Smart Turn | Open microphone with end-of-turn detection | M2: on-device dictation. Then live voice through the source (§4.5). On-device end-of-turn detection needs a model choice | Phone + host | M2 dictation, M4 source voice, Smart Turn Later |
| Per-agent state | Model, reasoning, profile, notification, browser, panel | Per-session and per-source model, draft, scroll and alert level | Phone | M2–M3 |
| Notifications | Private alerts; phone alerts while away from the computer | Push, Link or Refresh; answered requests are removed | Phone | M3 Link, M4 push |
| Widgets, share, app lock | Present in its mobile app **[V, legacy review]** | Attention, Hub and New widgets; share target; app lock | Phone | M3 |
| Remote access, relay | WebRTC, coturn, end-to-end encrypted WebSocket relay | Any HTTPS address, private overlay, OpenTunnel. No WebRTC: it needs a third-party library (I-13) | Phone | M1, tunnel M4 |
| Remote desktop | Sunshine-based | Not planned; a video path needs its own design | Host | Later |
| Accounts | Optional email-code accounts | None. Sources are paired one by one | – | By design |
| Marketplace, skills | Catalogue, local skills, revisions | Phone lists and toggles what a harness reports | Host | Later |
| Routines, webhooks | Yes | Phone shows next run, pause, run now (`routines`) | Host | Later |
| Languages | 18, including right-to-left | English and Persian, complete RTL | Phone | M0–M3 |

## 3. What OpenHub adds

1. **One Home across vendors**, sorted by what needs a person, without an account.
2. **Exact approvals as the main task**: full action, source and folder; Allow stays off while text is cut.
3. **Phone tools over MCP** (`ask_user`, `request_approval`), so an agent with no remote protocol can reach the user.
4. **Connect to what already runs.** OpenHub does not replace the harness or move the conversation.
5. **Native drawing with idle cost zero**, and an instant cached start with visible age.
6. **Persian first-class**: layout, digits, mixed-direction code and on-device dictation.
7. **Alerts without a vendor cloud**: a user-chosen push endpoint or a direct link.
8. **No remote code on the phone**: extensions are data.

Items 1, 2 and 8 are design commitments, not measured advantages. OpenBot already has inline approvals, an offline outbox and an encrypted cache **[V, legacy review]**.

## 4. Anomaly integrations

### 4.1 Overview

| Service | Role for OpenHub | Evidence | Milestone |
| --- | --- | --- | --- |
| OpenCode server | Direct source | **[V]** | M4 |
| Pairing | Link, QR, password | **[V]** | M4 |
| OpenTunnel | Reachable HTTPS address | **[V]** use, **[U]** protocol | M4 |
| OpenCode Mobile push contract | Sealed closed-app alerts | **[V]** | M4 |
| Console, Go, Zen | Models, policies and event watches inside the harness | **[V]** CLI, **[U]** API | M4 display |
| opencode-voice | Spoken notices on the computer | **[V]** | None needed |
| OpenCode live voice | Voice conversation | **[I]** | M4 spike |
| Browse, Terminal Control | Host MCP servers | **[U]** | M5 |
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
| Direct Console source | Workspaces, usage and artifacts would need a public API and user sign-in **[U]**. Later |
| Schemas | May be used as a reference for fixtures. The TypeScript package is not a dependency (I-2) |

### 4.3 Remote, Pairing and OpenTunnel

- `opencode pair --remote` creates `<route>.<id>.opentunnel.xyz`. TLS ends at the client, so the relay does not see plaintext **[V]**. The route name is not authentication **[V]**.
- To the phone it is a normal HTTPS source. The app shows "Through a tunnel" and keeps LAN addresses as candidates.
- The tunnel is started and consented to on the computer. The phone does not expose a computer to the internet.
- `OPENTUNNEL_API` selects a self-hosted relay **[V]**; nothing changes on the phone.
- For DSH and `openhubd`, an OpenTunnel client on the host may work the same way **[U]**.

### 4.4 OpenCode Mobile push

Android app: Kotlin and Compose; relay: stateless Cloudflare Worker **[V]**. Full contract in [ADAPTERS.md](ADAPTERS.md) §5.4. Points that shape OpenHub:

- The hosted relay serves Anomaly's own app identities, so OpenHub uses its **own** endpoint with the same sealed format.
- A relay URL is a bearer capability for 30 days: a leak allows generic alerts or replays, not reading **[V]**. OpenHub ignores repeated boxes.
- Relay limits, useful as our own ceiling: 20 alerts per device per minute, box at most 2700 bytes **[V]**.
- Always show something for a non-silent push; Android may lower the priority of apps that do not **[V]**.

### 4.5 Voice

- **opencode-voice** is a plugin with a `speak` tool: ElevenLabs v3 text-to-speech, played with `afplay`, macOS only **[V]**. It speaks on the computer. It is **not** a realtime voice protocol and offers the phone no audio stream. OpenHub shows its call as a step.
- **Live voice.** OpenCode 2.6.7 has a WebSocket for voice **[V]**, and its mobile app is described as voice-first **[V, legacy review]**. The message format, provider and audio codec are **[U]**. M4 includes a spike; `voice_live` is declared only if it works.
- Default spoken reply without a source voice: Android's own text-to-speech, off until enabled, short notices only.
- Audio leaves the phone only in live voice, with a visible recording state and the destination named.

### 4.6 Browse and Terminal Control

Names come from the owner's list. The Browse README in the research folder was empty and no Terminal Control document was found, so tools, transport and licence are **[U]**.

Planned use: both run on the computer as MCP servers configured in the harness or in `openhubd`. Their calls appear as steps and their images as image blocks; approvals follow the harness. OpenHub needs no special code, which is the point of the neutral model. "Take over" opens on the computer.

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

Rules for connectors, plugins and MCP are in ADAPTERS §7–§9; threats are in SECURITY §11.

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
| Grok CLI, Pi, OpenClaw | Gateway; protocol **[U]** | **[U]** | Gateway push | After M5 acceptance |
| OpenBot | Its scoped MCP server **[V]** through `openhubd`; tool set not read | **[U]** | – | Later |
| Other terminal programs | Gateway PTY | None | Exit only | M5 |

A row moves from "planned" to "supported" only with a fixture, a passing contract suite and a recorded run on a phone.
