# OpenHub

**Your agents, one place.** A native Android remote hub for every coding-agent harness, every agent, and the tools around them.

OpenHub shows what every agent on every computer needs from you, lets you decide in one tap, and gets out of the way. It is drawn entirely in [Blood](https://github.com/anomalyco/blood): no WebView, no JavaScript, no borrowed web UI.

> **Status, version `0.0.15`: in development, not accepted, not released.** The app runs on a phone with real OpenCode and DSH servers. No milestone is accepted yet: M0 waits for steady scrolling and for the right order of mixed Persian and Latin text ([docs/ROADMAP.md](docs/ROADMAP.md)). What comes when: [docs/plans/CORE-TIMELINE.md](docs/plans/CORE-TIMELINE.md). The previous app, DSH Remote, is preserved on branch `old` and is not maintained.

OpenHub is an independent project. It is not built by, affiliated with or endorsed by Anomaly, the OpenCode team, Anthropic, OpenAI, Google or any harness vendor.

## What it does

This is the whole product. Alerts, speech and connectors do not exist yet. One widget, Attention, is built and was checked on the phone in dark/light and English/Persian; the full widget checklist is open.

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

Only the first two exist today. The others have their marks and nothing else.

| Harness | Path | Milestone |
| --- | --- | --- |
| DSH | Direct adapter. **Works, not accepted** | M1 |
| OpenCode | Direct adapter (HTTP API, event stream, pairing links, push). **Works without push, not accepted** | M4 |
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

### What is in the repository

| Language | Files | Lines | What it is |
| --- | --- | --- | --- |
| **Blood**, the app | 182 | 51,556 | Every screen, component, state and adapter |
| **Blood**, its tests | 52 | 20,597 | Not in the app |
| Java | 38 | 4,857 | Platform shim: network, storage, camera, files |
| Java, its tests | 11 | 1,742 | Not in the app |
| C | 2 | 73 | JNI bridge |
| Python | 20 | 2,188 | Build, rules and test data. Not in the app |
| JavaScript, TypeScript, HTML, CSS | 0 | 0 | None |

- **No JavaScript, TypeScript, HTML or CSS file exists.** CI refuses JavaScript, TypeScript and HTML (I-1, I-2). The Python runs on the build computer only: it checks the rules and makes test data. It is not in the app.
- **GitHub does not show the Blood code** in its language bar. The bar counts only languages that [Linguist](https://github.com/github-linguist/linguist) knows, and Blood is not one of them. So it shows the small Java, Python and shell parts as if they were everything. A setting could only label Blood as some other language, which would be false.
- Count again with `tools/count`.

## Design

**Living Machine** (branch `team/overkill-ui`): painted, inked plates and hardware in the aturzone studio palette (Paper Machine light, Night Machine dark), where each control is ordinary at rest and unfolds its machine on intent, then packs away faster. Ochre is the default interaction accent; it is still yours in any colour, separately for light and dark. Painted agent orb, send orb, connection map/flow, bounded halftone and print marks on hero objects only. Persian and English with full RTL, set in Vazirmatn. Motion is springy and drawn, and never costs an idle frame. Inspired in part by the MIT works Overkill UI and Sakuga VFX by Justin Finkelman; all code and art here are original. See [docs/DESIGN.md](docs/DESIGN.md) and [docs/plans/OVERKILL-UI.md](docs/plans/OVERKILL-UI.md).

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
| [docs/plans/CORE-TIMELINE.md](docs/plans/CORE-TIMELINE.md) | All work that is left, with dates, order and what blocks it |
| [docs/DECISIONS.md](docs/DECISIONS.md) | Resolved decisions with rationale, and open items |

## Requirements

| | |
| --- | --- |
| Android | 10 (API 29) or later, arm64-v8a, Vulkan 1.1 |
| Acceptance phone | Xiaomi 2209116AG (sweet), Android 13 |
| Build host | Linux x86-64, pinned Blood toolchain (`tools/toolchain.toml`), Clang, Android SDK and NDK |
| Build entry | `tools/build`, `tools/check` |

## Versioning and releases

- Versions stay on `0.0.x` (I-15). `main` started at `0.0.14` and is now at `0.0.15`. It started there because tags `v0.0.1`–`v0.0.13` in this repository belong to the legacy app. No `0.1.0` until the owner explicitly approves the engineering, structure, UI/UX, scope and plan (D-29).
- The package is new and signed with a new private key. OpenHub installs beside the legacy app and does not read its data.
- Builds before M3 acceptance are pre-releases for the owner's device.

## Licence

[MIT](LICENSE), the licence Anomaly's own repositories use; see D-22 in [docs/DECISIONS.md](docs/DECISIONS.md). Vendored code and bundled fonts keep their own licences (Vazirmatn: SIL OFL 1.1). The Living Machine design direction is inspired in part by Overkill UI and Sakuga VFX by Justin Finkelman (MIT); no code, art or audio from them is copied. The legacy app on branch `old` keeps the licence it was released under.
