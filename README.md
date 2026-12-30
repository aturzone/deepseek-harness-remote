# OpenHub

**Your agents, one place.** A native Android remote hub for every coding-agent harness, every agent, and the tools around them.

OpenHub shows what every agent on every computer needs from you, lets you decide in one tap, and gets out of the way. It is drawn entirely in [Blood](https://github.com/anomalyco/blood): no WebView, no JavaScript, no borrowed web UI.

> **Status: documentation only.** `main` is a clean start. No application code exists yet. The first milestone is M0 in [docs/ROADMAP.md](docs/ROADMAP.md). The previous app, DSH Remote, is preserved on branch `old` and is not maintained.

OpenHub is an independent project. It is not built by, affiliated with or endorsed by Anomaly, the OpenCode team, Anthropic, OpenAI, Google or any harness vendor.

## What it does

| | |
| --- | --- |
| **One hub** | All computers and all harnesses on one Home, sorted by what needs you, not by where it runs. |
| **Decide fast** | Approvals and questions show the exact action, source and folder, and are answered in place. |
| **Read and steer** | Native transcript with grouped tool steps, code, tables, images, history, search, model choice, queue and stop. |
| **Speak** | On-device dictation in Persian and English; spoken replies where the harness supports them. |
| **Stay informed** | Alerts while the app is closed, through a persistent link or end-to-end encrypted push. Launcher widgets fed from real state. |
| **Reach the tools** | MCP servers, plugins, connectors, skills, commands, hooks, subagents, automations, terminals, browsers and files of each harness, not only its chat. Every surface is listed and scheduled in [docs/ECOSYSTEM.md](docs/ECOSYSTEM.md) §7. |
| **Extend** | Host-side connectors add harnesses without an app update. Declarative plugins and MCP management add actions and cards without running code on the phone. |

## Harnesses

| Harness | Path | Milestone |
| --- | --- | --- |
| DSH | Direct adapter | M1 |
| OpenCode | Direct adapter (HTTP API, event stream, pairing links, push) | M4 |
| Claude Code, Codex, Gemini CLI and any ACP agent | Host-side gateway `openhubd` (ACP, then native stream, then PTY) | M5 |
| Anything else with a terminal | Gateway PTY connector | M5 |
| Grok CLI, Pi, OpenClaw | Gateway connectors | M6 |
| OpenBot | Its MCP server, through the gateway | M8 |

Screens never branch on a harness name. A harness supplies a mark, a mark colour, hints and a capability set; the layout is shared. See [docs/ADAPTERS.md](docs/ADAPTERS.md) and [docs/ECOSYSTEM.md](docs/ECOSYSTEM.md).

## How it is built

```text
Blood  core/     screens · components · tokens · hub/session/approval/outbox state · adapters · store schema
          ▲ frames (bytes, ops)        │
C      bridge.c  JNI marshalling only  │
          ▲                            ▼
Java   android/  Activity · TLS/HTTP/WebSocket/SSE · SQLite · Keystore · services · widgets host · audio
```

- **Blood owns all product state and every pixel.**
- **Java is a platform shim** with no product rules and no harness knowledge.
- **C is the JNI bridge only.**

Details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Design

Curved, notched squircle islands in black, white and neutral grey, with values from OpenCode's grey scale; actions dock into the notch; components morph instead of cutting. Dark by default, with light and system modes to choose. The accent colour is yours: any colour, set separately for light and dark, with a neutral near-black and near-white pair as the default. Persian and English with full RTL, set in Vazirmatn. Motion is precise and a little playful, and never costs a frame. See [docs/DESIGN.md](docs/DESIGN.md).

## Documentation

| Document | Contents |
| --- | --- |
| [AGENTS.md](AGENTS.md) | Hard invariants and coding rules. Read first. |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | System and app architecture, state ownership, bridge, threads, storage, background alerts |
| [docs/ADAPTERS.md](docs/ADAPTERS.md) | Neutral adapter contract, DSH, OpenCode, gateway, connectors, plugins, MCP, capability and error models |
| [docs/ECOSYSTEM.md](docs/ECOSYSTEM.md) | OpenBot parity matrix, Anomaly service integrations, harness matrix, surface coverage |
| [docs/DESIGN.md](docs/DESIGN.md) | Visual grammar, tokens, type, RTL, motion, accessibility, components |
| [docs/PERFORMANCE.md](docs/PERFORMANCE.md) | Budgets, techniques, measurement |
| [docs/SECURITY.md](docs/SECURITY.md) | Threat model, signing, secrets, transport, approvals |
| [docs/TESTING.md](docs/TESTING.md) | Test layers, fixtures, guards, device acceptance |
| [docs/ROADMAP.md](docs/ROADMAP.md) | M0–M8 with acceptance criteria and the M0 scaffold |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Resolved decisions with rationale, and open items |

## Requirements (planned)

| | |
| --- | --- |
| Android | 10 (API 29) or later, arm64-v8a, Vulkan 1.1 |
| Acceptance phone | Xiaomi 2209116AG (sweet), Android 13 |
| Build host | Linux x86-64, pinned Blood toolchain (`tools/toolchain.toml`), Clang, Android SDK and NDK |
| Build entry | `tools/build`, `tools/check` (arrive with M0) |

## Versioning and releases

- Versions stay on `0.0.x` (I-15). `main` starts at `0.0.14`, because tags `v0.0.1`–`v0.0.13` in this repository belong to the legacy app. No `0.1.0` until the owner explicitly approves the engineering, structure, UI/UX, scope and plan (D-29).
- The package is new and signed with a new private key. OpenHub installs beside the legacy app and does not read its data.
- Builds before M3 acceptance are pre-releases for the owner's device.

## Licence

[MIT](LICENSE), the licence Anomaly's own repositories use; see D-22 in [docs/DECISIONS.md](docs/DECISIONS.md). Vendored code and bundled fonts keep their own licences (Vazirmatn: SIL OFL 1.1). The legacy app on branch `old` keeps the licence it was released under.
