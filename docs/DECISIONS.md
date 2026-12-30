# Decisions

Resolved decisions with their rationale. A decision changes only by adding a new record that names the one it replaces. Dates are absolute.

Sources used: the read-only audit of legacy `main` at `0fdf7b6`, the legacy plans `HUB-REDESIGN.md`, `HARNESS-PROFILES.md` and `NATIVE-CLIENT.md`, the owner's session of 2026-12-28 to 2026-12-30, files read in the local Anomaly workspace, the legacy research `01-opencode-deep.md`, and the README files of OpenBot, OpenCode Console CLI, OpenCode Mobile, its notify relay and opencode-voice. What could not be verified is listed in §4.

## 1. Owner decisions (given, not open)

| # | Date | Decision |
| --- | --- | --- |
| O-1 | 2026-12-30 | The repository is `aturzone/openhub`. Branch `old` preserves DSH Remote. `main` is new and clean. |
| O-2 | 2026-12-30 | All UI and product state are native Blood. No WebView, no JavaScript, no DSH branding. |
| O-3 | 2026-12-30 | The product is a universal remote hub for all harnesses and agents. It accepts and exceeds all OpenBot capabilities and supports plugins, connectors and MCP. |
| O-4 | 2026-12-30 | Full compatibility with Anomaly's services and ecosystem: OpenCode Console/Go/Zen, OpenCode Remote and Pairing, OpenTunnel, OpenCode Mobile notification relay, Browse, Terminal Control, Hex and OpenCode voice. |
| O-5 | 2026-12-30 | The design language moves toward Anomaly's own: curved notched squircle islands, morphing and docking components, professional, precise, playful motion. |
| O-6 | 2026-12-30 | Excellent performance: no lag, fast connections, the user waits nowhere. |
| O-7 | 2026-12-29 | Versions stay on `0.0.x`. |
| O-8 | 2026-12-30 | Audit questions 1–6 are delegated to the architect (records D-01 to D-06). |

## 2. Architect decisions

### D-01 New package, private signing key

**Decision.** Application id `ir.aturzone.openhub`, signed with a new key that never enters the repository. versionCode restarts at 1; versionName continues at `0.0.14`.

**Why.** The legacy signing key and its password are public, so anyone can ship an update Android accepts for `ir.aturzone.dshremote`. A leaked key cannot be made private again. A new package is the only clean break.

**Cost.** Servers, drafts and sign-ins are not carried over; the user adds computers again. No importer is written: it would need the legacy cookie path and `android.webkit`, which I-1 forbids.

**Version.** `0.0.14` avoids colliding with legacy tags `v0.0.1`–`v0.0.13` in the same repository.

### D-02 State ownership: Blood owns the product, Java the platform, C the bridge

**Decision.** Blood owns screens, components, navigation, hub/session/approval/outbox/alert state, **adapters and protocol decoding**, and the store schema and queries. Java provides byte transport (TLS, HTTP, WebSocket, SSE), SQLite execution, Keystore, Android services, notification and widget hosting, audio, camera and files. C is the JNI bridge.

**Why.** The legacy `HUB-REDESIGN.md` kept a `HubEngine` in Java; that leaves product rules in two languages and lets DSH shapes leak through Java types (`HarnessAdapter` returned a DSH decoder type). Putting adapters in Blood makes "Java has no harness knowledge" checkable by CI and gives one place for every rule.

**TLS stays in Java.** Blood's TLS is documented upstream as pre-alpha and unaudited. Android's TLS stack, trust store and hostname verification are used.

**Risk.** Largest regression risk of the project. Mitigation: port one reducer and one decoder at a time, reusing the legacy Java test cases as fixtures (`fixtures/dsh/`); the `demo` adapter keeps the contract honest from M0.

### D-03 Harness strategy

**Decision.** Direct adapters for harnesses with a network API: **DSH** (M1) and **OpenCode** (M4). Everything else (Claude Code, Codex, Gemini CLI, any ACP agent, any terminal program) goes through one host-side gateway, `openhubd` (M5), with one phone adapter for all of them.

**Why.** One phone adapter per CLI harness would mean an app release for each harness change and would put process control on the wrong side of the network. A gateway on the computer can speak ACP over stdio, drive native stream modes and, last, a PTY.

**Order inside the gateway.** ACP first, native stream second, PTY last. PTY cannot give exact approvals, so PTY sessions are labelled and limited (ADAPTERS §6).

### D-04 One layout, per-harness mark, accent and hints

**Decision.** One shared layout and component set. A harness descriptor supplies: an original animated **mark**, an **accent** pair (light/dark), **hints** (placeholder and empty-state wording) and **capabilities**. It never supplies a screen, a component or a palette.

**Why.** The owner asked both for harness personality (2026-12-29) and for a hub with its own identity, rejecting DSH styling (2026-12-30). The latest statement wins for identity; the mark and its animation carry personality. Accent never encodes state.

### D-05 Visual direction

**Decision.** Docked islands: notched squircle islands on cool grey; light, dark and system modes; designed light-first; Persian and English with full RTL; Vazirmatn.

**Why.** It is the owner's stated direction (O-5), matches the "curved square" and island quality the owner asked for, and stays calm for both lists and long transcripts.

### D-06 Background alerts

**Decision.** Three transports, chosen per source, in this order of preference:

1. **Push** (`alerts = push`): end-to-end encrypted push through a UnifiedPush endpoint, for sources that can send it (OpenCode push v2; `openhubd`; DSH through the gateway's watcher). No persistent connection.
2. **Link** (`alerts = link`): the Hub Link foreground service keeps one light attention stream per source. Works with every adapter and no third party. Shows an ongoing notification.
3. **Refresh** (always on as a safety net): a periodic catch-up job at Android's minimum period, through the platform `JobScheduler` (AndroidX WorkManager would break I-13). Never the only path for approvals.

**Why.** Legacy alerts stopped 30 s after leaving the app. Periodic work (15 min floor) is too slow for approvals. Firebase needs Google services and a relay with our server key, which adds an account, an operator and a single point of failure, and is unreliable on the owner's networks; it is not built. UnifiedPush accepts any https endpoint, which is exactly what OpenCode's push contract asks for ("the callback URL can be on any relay").

**Correction, 2026-12-30.** The relay README shows that the current contract is v2 (ADAPTERS §5.4) and that Anomaly's hosted relay sends through its own Firebase project, so it cannot deliver to OpenHub **[I]**. Only the sealed format is shared; the endpoint is ours. Delivery from an OpenCode server straight to a UnifiedPush endpoint is **[U]** and is tested in M4. An HTTP-only OpenCode server can send generic alerts only **[V]**.

**Safety.** A notification can open or deny. Allow-from-notification is off by default and has three conditions (SECURITY §7).

### D-07 Adapters are Blood modules; Java carries bytes

**Decision.** Adapters live in `core/adapter/<id>/` and reach the network only through `core/port/net.blood`. Java's `net/` offers generic ops: HTTP request, WebSocket, SSE, with bytes in and out.

**Why.** Follows D-02. It also means a second adapter costs no Java change, which M4 proves.

### D-08 A `demo` adapter exists from M0

**Decision.** `core/adapter/demo/` replays recorded fixtures through the full contract. It is compiled into debug builds only.

**Why.** The legacy "neutral" types were shaped by DSH because DSH was the only implementation. Two implementations from the first day prevent that. It also gives M0 its sample data and gives tests a deterministic source.

### D-09 Storage: schema in Blood, one SQLite file, sealed bodies

**Decision.** `openhub.db`; schema, migrations and every statement are defined in `core/store/`; Java executes prepared statements. Credentials, transcript bodies and request bodies are sealed with a per-source key wrapped by Android Keystore.

**Why.** Follows D-02. The audit found no Keystore use in the legacy app. Sealing bodies gives at-rest protection equal to or better than the encrypted per-server cache OpenBot ships.

### D-10 Widgets and notifications are painted from Blood display lists

**Decision.** Blood, running headless, produces a display list (rounded shapes, text runs, images, hit regions). Java's `WidgetPainter` rasterises it into a bitmap for RemoteViews. Notification text arrives from Blood as strings.

**Why.** RemoteViews cannot host the Blood surface, and creating a GPU context for a widget update is too heavy. A display list keeps every design value in Blood and Java generic. Running Blood headless on Android is unproven; M0 includes the spike.

### D-11 Hub Link uses a foreground service of type `specialUse`

**Decision.** `HubLinkService` declares `foregroundServiceType="specialUse"` with the subtype "persistent connection for agent approval requests". It is started only by the user turning on "Stay connected".

**Why.** `dataSync` is time-limited on current Android and `remoteMessaging` describes device-to-device message continuity, not this. The app is distributed outside Play for now; a Play listing would need the declaration reviewed.

### D-12 Gateway: Blood, loopback only, TLS delegated

**Decision.** `openhubd` is written in Blood, binds to loopback by default and never terminates TLS itself. Remote reach is through a tunnel or reverse proxy (OpenTunnel, Tailscale, SSH, a TLS proxy). Its own design gate precedes M5 implementation.

**Why.** Keeps one language. Avoids shipping Blood's unaudited TLS. Tunnels already solve reachability and encryption. If the M5 gate finds Blood's process, PTY or socket support insufficient on the pinned version, the fallback is Rust behind the same protocol; the phone is unaffected.

### D-13 Plugins are data, not code

**Decision.** Phone-side extensions are declarative manifests rendered with the built-in component set. No code from a server runs on the phone. OpenCode GUI plugins (JavaScript) and MCP Apps (HTML UI) are not rendered; their presence is stated with "Open on computer".

**Why.** I-1 and I-2. It also removes the largest attack surface a remote-control app can have.

### D-14 OpenHub reaches agents through MCP

**Decision.** `openhubd mcp` exposes an MCP server with phone tools (`ask_user`, `notify_user`, `request_approval`, `send_to_phone`). Any MCP-capable agent can reach the phone even when its harness has no remote protocol.

**Why.** It is the cheapest universal path to "all harnesses". OpenBot also has an MCP server, with scoped keys and remote access **[V]**; its README does not list phone tools of this kind, but its tool set was not read **[U]**.

### D-15 Code font

**Decision.** Commit Mono for code if its licence check passes at M0; otherwise the system monospace. UI text is Vazirmatn.

**Why.** OpenCode ships Commit Mono, so code looks familiar next to the ecosystem. The licence is believed to be SIL OFL and must be verified before bundling.

### D-16 Platform floor

**Decision.** minSdk 29 (Android 10), target the latest stable SDK at each release, ABI `arm64-v8a` (plus `x86_64` in debug builds for CI emulators), Vulkan 1.1.

**Why.** Blood's Android host renders through Vulkan. Android 10 gives reliable Vulkan 1.1, scoped storage and modern TLS defaults.

### D-17 Cleartext only on private networks

**Decision.** `http://` is accepted only for loopback, RFC 1918, CGNAT (100.64.0.0/10), link-local and unique-local addresses, with a visible "not encrypted" mark. Public addresses require TLS.

**Why.** OpenCode's local server and tunnels over private overlays are commonly plain HTTP; refusing them would break real setups. Public cleartext would expose tokens.

### D-18 Release gating

**Decision.** M0–M2 produce pre-release builds for the owner's device. The first public release of OpenHub is after M3 acceptance. Every milestone is accepted by the owner on their phone.

**Why.** Six legacy releases were reported complete without being run on a phone; the owner rejected the result on first open.

### D-19 Names

| Thing | Name |
| --- | --- |
| App | OpenHub |
| Package | `ir.aturzone.openhub` |
| Native libraries | `libopenhub.so`, `libopenhub_asr.so` |
| Database | `openhub.db` |
| Link scheme | `openhub://` |
| Gateway | `openhubd`; protocol "OGP v1" |
| Threads | `main`, `hub-ui`, `hub-core`, `net-<n>`, `db`, `asr` |

The working name "Bandar" from the legacy plan is dropped.

### D-20 What is not carried over

Deleted with the legacy app and not rebuilt: the web shell and everything under it, the three legacy appearances, per-server themes, the whale and leap art, side drawers, the three legacy widgets, `Contract.java` leftovers, the `assets` table, and the "Open web view" action in every form.

### D-21 Build with SDK tools; CI in `.github/`

**Decision.** `tools/build` calls the Blood toolchain, Clang and the Android SDK command-line tools directly; Gradle is not used. `.github/` is added as a top-level directory and contains CI workflows only, which run `tools/check`.

**Why.** With no Java dependency (I-13) Gradle adds a plugin supply chain and slow starts for little benefit. AGENTS §3 requires a record for a new top-level directory. If a required Android step cannot be done reasonably without Gradle, this record is replaced in M0.

## 3. Open items for the owner

None of these blocks M0 planning. Each has a default that applies unless the owner says otherwise.

| # | Item | Default |
| --- | --- | --- |
| Q-1 | Licence of the new code | GPL-3.0-or-later, as the legacy releases were GPL. A `LICENSE` file is added with the first code commit. |
| Q-2 | Acceptance device model and Android version | Asked at M0 start; budgets are measured on that device. |
| Q-3 | Name conflict: "OpenHub" may already be used by an Android GitHub client and a code-statistics site (unverified) | Keep the name; check before any store listing. |
| Q-4 | The owner's own UnifiedPush distributor or ntfy server for push alerts | Link mode until one is configured. |
| Q-5 | Harness personality: D-04 limits it to mark, accent and hints | Confirm at M0 acceptance, when marks can be seen moving. |
| Q-6 | OpenBot parity rows marked "Later" (ECOSYSTEM §2): which come first after M5 | None is scheduled; full parity (O-3) is not reached at M5. |

## 4. What these documents could not verify

| Item | State |
| --- | --- |
| `/tmp/opencode/anomaly-research/*.md` | **Partly read, 2026-12-30.** Read: the five READMEs named at the top of this file. `README-opentunnel.md` and `README-browse.md` exist but are empty. The directory could not be listed, so other files may exist unread. READMEs are their authors' claims; nothing was run. |
| OpenCode Mobile push | Contract v2 is **[V]** from the relay README. Open **[U]**: which pairing call a server version offers (`mobile-notifications.pair` or `PUT /api/experimental/push/device/:deviceID`), and delivery to a UnifiedPush endpoint (ADAPTERS §5.4). |
| Console, Go, Zen | What the Console CLI sets up is **[V]**. It exports wire schemas, which were not read; a public API for a phone client is **[U]**. |
| OpenTunnel | Use, address form and TLS ending at the client are **[V]** from the legacy research. The protocol is **[U]**; OpenHub needs only the HTTPS address. |
| OpenCode voice | The `opencode-voice` plugin is **[V]**: ElevenLabs speech played on macOS, not a realtime protocol. A voice WebSocket exists in OpenCode 2.6.7 **[V]**; its format is **[U]**. |
| Browse, Terminal Control, Hex, tear | No document was read in this pass; purpose, tools and licence are **[U]**. Rune UI and models.dev are **[I]**. |
| ACP and native streams | Codex App Server over stdio JSONL, Claude Code stream JSON and several ACP launch commands are **[V]** second-hand from OpenBot's README. ACP method names and exact approval content are **[U]** until the M5 design gate. |
| Blood threads, accessibility nodes, clearing secrets from memory | **[U]**; the first two are M0 spikes, the third is in SECURITY §4. |
| Blood on Android: headless run, notch rendering, frame pacing | Unproven; M0 spikes decide (ROADMAP §M0). |
| Every performance number | A target. Nothing has been measured. |
| DSH protocol facts | Taken from the legacy plan, which read DSH source. The deployed DSH (0.3.0-rc.1) differs from the local source (0.4.1-alpha.1); verified against the real server in M1. |
