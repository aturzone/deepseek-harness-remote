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
| O-9 | 2026-12-30 | The licence is an open-source licence matching Anomaly's repositories (record D-22). |
| O-10 | 2026-12-30 | The acceptance phone is the existing test phone, Xiaomi 2209116AG (sweet), Android 13 (record D-23). |
| O-11 | 2026-12-30 | OpenHub is a hub for all harnesses, all agents **and** the tools and surfaces on and around them, not only chat and session control. Support must be 100%; nothing is missed (records D-24 and D-25). |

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

**Amended by D-150 (2026-01-01).** A hub is the hardware/server; one hub can carry several harness bindings and agents. Direct adapters are bindings under a hub, and the gateway manages harnesses/agents for a hub. The source-centric reading of this record and of ARCHITECTURE §1 is superseded by D-150 and `docs/plans/HUB-CORE.md`.

### D-04 One layout, per-harness mark, mark colour and hints

**Decision.** One shared layout and component set. A harness descriptor supplies: an original animated **mark**, a **mark colour** (a slot with a light/dark pair), **hints** (placeholder and empty-state wording) and **capabilities**. It never supplies a screen, a component or a palette.

**Why.** The owner asked both for harness personality (2026-12-29) and for a hub with its own identity, rejecting DSH styling (2026-12-30). The latest statement wins for identity; the mark and its animation carry personality. The mark colour appears only on the mark and never encodes state.

**Wording, 2026-12-30.** The mark colour was called "accent" until D-30 gave that word to the user's colour. The meaning is unchanged.

### D-05 Visual direction

**Decision.** Docked islands: notched squircle islands on neutral grey (D-32); light, dark and system modes; Persian and English with full RTL; Vazirmatn.

**Why.** It is the owner's stated direction (O-5), matches the "curved square" and island quality the owner asked for, and stays calm for both lists and long transcripts.

**Revised, 2026-12-30.** This record first made light the leading mode. D-31 makes dark the default. It also first named a cool grey; D-32 replaces that with OpenCode's neutral greys. The rest stands.

### D-06 Background alerts

**Decision.** Three transports, chosen per source, in this order of preference:

1. **Push** (`alerts = push`): end-to-end encrypted push through a UnifiedPush endpoint, for sources that can send it (OpenCode push v2; `openhubd`; DSH through the gateway's watcher). No persistent connection.
2. **Link** (`alerts = link`): the Hub Link foreground service keeps one light attention stream per source. Works with every adapter and no third party. Shows an ongoing notification.
3. **Refresh** (always on as a safety net): a periodic catch-up job at Android's minimum period, through the platform `JobScheduler` (AndroidX WorkManager would break I-13). Never the only path for approvals.

**Why.** Legacy alerts stopped 30 s after leaving the app. Periodic work (15 min floor) is too slow for approvals. Firebase needs Google services and a relay with our server key, which adds an account, an operator and a single point of failure, and is unreliable on the owner's networks; it is not built. UnifiedPush accepts any https endpoint, which is exactly what OpenCode's push contract asks for ("the callback URL can be on any relay").

**Correction, 2026-12-30.** The relay README shows that the current contract is v2 (ADAPTERS §5.4) and that Anomaly's hosted relay sends through its own Firebase project, so it cannot deliver to OpenHub **[I]**. Only the sealed format is shared; the endpoint is ours. Delivery from an OpenCode server straight to a UnifiedPush endpoint is **[U]** and is tested in M4. An HTTP-only OpenCode server can send generic alerts only **[V]**.

**Safety.** A notification can open or deny. Allow-from-notification is off by default and has three conditions (SECURITY §7).

**Changed 2026-12-31** by D-106, D-114 and D-115: Link comes first, push is an option from M4, and a notification answers nothing.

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

### D-22 MIT licence

**Decision.** New code on `main` is MIT, copyright "OpenHub contributors". `LICENSE` is in the repository from now on. Resolves Q-1 and replaces its GPL default.

**Why.** O-9. An inspection reported with that decision found opencode, hex, blood, tear, opentui, rune, browse and opentunnel under MIT. One licence across the ecosystem lets ideas and code move both ways.

**Consequences.** Third-party notices ship with the app and are readable in Settings → About. The legacy releases were GPL: their code is not copied to `main` unless its copyright holders relicense it. Protocol facts and test data may be used. OpenBot stays ideas only.

### D-23 Acceptance phone

**Decision.** Xiaomi 2209116AG (sweet), Android 13 (API 33), is the reference device for acceptance and for every budget in PERFORMANCE. Resolves Q-2.

**Limits of one phone.** These paths cannot be proven on it, and an acceptance record says "not run" for them unless another device or an emulator is used:

- the API 29–30 push key path (SECURITY §9);
- the `specialUse` foreground-service type (D-11), which exists from Android 14;
- tablet layouts;
- any refresh rate its display does not offer. M0 records the rates it does offer.

### D-24 Coverage is a list, and every surface has an outcome

**Decision.** "100%" (O-11) is measured, not claimed:

1. ECOSYSTEM §7 lists every kind of surface a harness or agent can have, with an owner and a milestone for each step.
2. Each harness has an inventory, `docs/coverage/<id>.md`, written from the pinned version before its adapter is accepted. Every surface found gets exactly one outcome: **phone** (operated natively), **view** (shown natively, changed on the computer), **computer** (named on the phone, opened on the computer) or **not offered** (the harness does not have it).
3. **view** and **computer** need a written reason: an invariant, a safety rule or a missing harness API. "Not done yet" is not a reason; it is an open row with a milestone.
4. A surface nobody foresaw reaches the phone as an `other` item with its name. It is never hidden.
5. The inventory is repeated when a harness's pinned version changes.

**Contract.** Tools and other managed things share one neutral `Item` type and one set of commands (ADAPTERS §13), so a new kind of tool does not need a new screen.

**Why.** Chat and approvals are the visible part of a harness; the rest is easy to forget. A list with outcomes makes a gap visible in review.

**Limit.** 100% does not mean drawing HTML (I-1), running server code on the phone (I-2, D-13) or inventing a feature a harness lacks (I-10). MCP Apps and GUI plugins therefore show their data natively and open their own interface on the computer.

### D-25 Order after M5

**Decision.** Three milestones follow M5. Each has a design gate and owner acceptance. Resolves Q-6; no OpenBot parity row is "Later" any more.

| Order | Milestone | Content |
| --- | --- | --- |
| 1 | M6 Tools and automations | Managing MCP, plugins, connectors, skills, commands, hooks, permission rules, providers and accounts; routines and webhooks; mail and calendar follow-ups; files and terminals; Grok CLI, Pi and OpenClaw |
| 2 | M7 Voice and screens | Live voice, Smart Turn, browser take-over, host screen, computer use, remote desktop |
| 3 | M8 Together | Shared channels, agent reactions and transfers, Google Meet, OpenBot and Console as sources, device transfer, more languages |

**Why.** M6 comes first because it is what O-11 stresses and it needs only the gateway. M7 needs video, audio and remote-input designs. M8 depends on both. OpenBot parity (O-3) is claimed only after the audit at the end of M8.

**Differences from OpenBot that stay.** The result is matched by another route:

| OpenBot | OpenHub | Reason |
| --- | --- | --- |
| Optional accounts | Encrypted transfer of sources between the user's own devices (M8) | No OpenHub cloud service (ARCHITECTURE §1) |
| WebRTC and its own relay | HTTPS, overlay or tunnel | I-13, D-12 |
| Obsidian plugin | Vault access through the host (M6) | An Obsidian plugin is JavaScript (I-2) |
| Embedded browser | Host browser, seen and steered from the phone (M5, M7) | I-1 |

### D-26 A `sample` build variant

**Decision.** 2026-12-30, delegated by the owner. `tools/build` has three variants: `debug`, `sample` and `release`. `sample` has the release optimisations plus the `demo` adapter and goes to the owner's phone only. `release` never contains `demo`; `tools/check` verifies this in the built APK. Replaces the sentence in D-08 that limits `demo` to debug builds; the rest of D-08 stands.

**Why.** PERFORMANCE §7 accepts measurements from release builds only, and `demo` is the only adapter in M0. Without this variant, M0 could not be measured or accepted with data on screen.

### D-27 Languages for host tools

**Decision.** 2026-12-30, delegated by the owner. Entry scripts under `tools/` are Bash. Guards under `tools/guard/` are Python 3 using the standard library only. Both run on the host and in CI; neither ships in the app.

**Why.** I-2 rules out JavaScript. Bash is enough to call the SDK tools (D-21), and Python handles parsing and comparison. With no packages to install, the tools add no supply chain.

### D-28 Java host tests without JUnit

**Decision.** 2026-12-30, delegated by the owner. Java host tests live under `android/app/src/test/` and run on the host JVM through a plain `main` runner, called by `tools/check`. JUnit and other test libraries are not allowed. Test classes are never packaged in an APK.

**Why.** AGENTS §5 asks for transport and storage tests on the host JVM. A plain runner keeps Java free of third-party code in tests as well as at runtime (I-13).

### D-29 Version lock: stay on 0.0.1x, no 0.1.0 without owner approval

**Decision.** 2026-12-30, from the owner directly. Every OpenHub build stays on `0.0.1x`: `0.0.14`, `0.0.15`, `0.0.16`, and so on. The version does not reach `0.1.0` until the owner has explicitly approved the engineering, structure, UI/UX, scope and plan in the conversation. After that approval, any move to `0.1.0` is recorded as a new decision before the version changes. `tools/check` enforces the `0.0.x` range and `tools/build` refuses `versionName` at or above `0.1.0` without that decision in this file. Recorded as invariant I-15.

**How the lock reads an approval.** `tools/guard/_version.py`, called by `tools/build` and `tools/check`, accepts any `0.0.x`. It refuses every higher version unless a decision record in this file has one line of exactly this form, with a real date and series:

```text
**Version approval.** YYYY-MM-DD, from the owner directly: series `X.Y.x`.
```

One line approves one series. It is added only after the owner has said so in the conversation. No such line exists today.

**Why.** The owner is not satisfied with the engineering, structure, UI/UX, scope and plan yet and wants the `0.0.x` line to stay clearly pre-release until they are. Reserving `0.1.0` as an explicit satisfaction gate prevents a silent semantic jump.

### D-30 The third colour is the user's (default revised by D-31)

**Revised, 2026-12-30.** D-31 replaces the default pair, its source, the two `on_accent` candidates and the launcher icon colour below. They stay here as a record of the first choice and are not used. Ownership, customisation, warnings, persistence and the separation from state still stand.

**Decision.** 2026-12-30, from the owner directly. Beside the neutral surfaces and the text colours, the interface has one third colour, `accent`, and the user owns it. Recorded as invariant I-16.

| First default, replaced by D-31 | Light | Dark |
| --- | --- | --- |
| Default `accent` | `#3B5CF6` | `#6B8FFF` |
| `on_accent` for the default | `#FFFFFF`, 5.19:1 | `#121416`, 6.15:1 |
| Default `accent` on `island` | 5.19:1 | 5.17:1 |

**Source.** Anomaly's official link blue, the only accent in its brand, from `opencode.ai/brand` and `brand-content.ts` in `anomalyco/opencode`, checked 2026-12-30. Anomaly's own primary button is normally ink; using the blue as the fill of our main action is our choice. Only the colour value is used: no logo, no asset and no suggestion of affiliation (I-7).

**Customisation.** Any sRGB colour, not a preset list. Light and dark are set separately, and changing one never changes the other. A valid change shows at once on every screen and widget without a restart. Each value can be reset to its default.

**Contrast.** The chosen colour is drawn exactly as chosen; it is never refused or corrected.

- `on_accent` is `#FFFFFF` or `#121416`, whichever contrasts more. For a few middle tones even the better one falls short of 4.5:1, down to about 4.3:1.
- `accent_text`, for links and words, is the accent moved towards `ink` only as far as 4.5:1 on `ground`, `island` and `well` needs.
- Settings shows a warning when the accent is below 3:1 on `island`, or `on_accent` is below 4.5:1. The warning informs and does not block.

**Persistence.** Only values the user has set are stored, in the settings of `meta` in `openhub.db`. A missing value means the default. The pair is read with the first query, so the first frame already has the right colour.

**State stays separate.** The mint `#2FDAA9` is no longer the action colour. It remains a state colour under the role `live`. `live`, `needs` and `failed` do not follow the accent. A user may choose a colour close to one of them; states stay clear because each also has a shape and a word (DESIGN §6).

**Limit.** Android draws the launcher icon from fixed resources, so it keeps the default blue.

**Why.** On seeing the green button of the first build, the owner asked for full control of this colour, with a default from the Anomaly design team. One accent with derived companions gives that freedom without letting a choice hide a label or change the meaning of a state.

### D-31 Neutral default accent, dark by default

**Decision.** 2026-12-30, from the owner directly, after seeing the B0 build. Revises the default colour of D-30 and the leading mode of D-05.

**1. The default accent is neutral.** No default is blue.

| | Light | Dark |
| --- | --- | --- |
| Default `accent` | `#161616` | `#FAFAFA` |
| `on_accent` for the default | `#FBFBFB`, 17.49:1 | `#0C0C0C`, 18.74:1 |
| Default `accent` on `ground` | 17.49:1 | 18.74:1 |
| Default `accent` on `island` | 18.10:1 | 17.34:1 |
| Default `accent` on `well` | 16.60:1 | 16.67:1 |

The last three rows were recomputed on 2026-12-30 for the surfaces of D-32. Ratios follow the WCAG 2 formula, worked out by hand for this record; the golden suite computes them again (TESTING §4).

**Source.** OpenCode's official neutral pair from `opencode.ai/brand`: its primary button (step 11) on its page background (step 1), checked 2026-12-30. Only the colour values are used: no logo, no asset and no suggestion of affiliation (I-7).

**Derivation.** The rule of D-30 is unchanged, but its two candidates for `on_accent` are now `#FBFBFB` and `#0C0C0C`. One rule therefore gives the exact default pair and serves custom colours, with no special case. For the least favourable middle tones the better candidate reaches about 4.35:1, and the warning below 4.5:1 still says so. `accent_text` equals `accent` for both defaults.

**Reset** removes the stored value and returns to this pair.

**2. The default appearance is dark.** A new install starts in dark, whatever the phone's own setting is. Light and System are explicit choices in Settings → Look; only System follows the phone. The choice is stored in `meta`, and a missing value means dark. Widgets use the same mode.

**B0.** The build is always dark. Java still reports the system appearance; Blood does not act on it until the choice exists in B6.

**Consequence.** A neutral accent is close to `ink`, so colour alone no longer marks a link, a selection or a switched-on toggle. Each also has a shape: an underline, a filled ground, a position (DESIGN §3.1).

**Limit.** Android draws the launch window and the launcher icon from fixed resources before any setting is read. The launch window is dark for everyone, including a user who chose Light, and the icon uses the dark default accent.

**Why.** The owner did not want a blue default or a light first impression. A neutral default leaves colour to the user and to state.

### D-32 Neutral palette from OpenCode

**Decision.** 2026-12-30, from the owner directly, after seeing the B0 build. The dark palette is taken from OpenCode's black, white and grey system. Light uses the same scale, so both modes are one system. No neutral is tinted cool or warm.

| Role | OpenCode step | Light, before → after | Dark, before → after |
| --- | --- | --- | --- |
| `ground` | 1, page background | `#F3F4F6` → `#FBFBFB` | `#0E141B` → `#0C0C0C` |
| `island` | 2, cards and panels | `#FFFFFF`, unchanged | `#1B2530` → `#161616` |
| `well` | 3, subtle fill, fields | `#EEF0F2` → `#F5F5F5` | `#253240` → `#1A1A1A` |
| `raised`, before `navy` | 4, chips, selected tab | `#1E2A38` → `#EEEEEE` | `#2F4054` → `#242424` |
| `quiet` | 8, muted text | `#5C6167` → `#6B6B6B` | `#A3AEBA` → `#8F8F8F` |
| `ink` | 11, headings, strong text | `#121416` → `#161616` | `#EEF2F6` → `#FAFAFA` |
| `on_raised`, before `on_navy` | 11 | `#FFFFFF` → `#161616` | `#EEF2F6` → `#FAFAFA` |
| `on_live` | 11 of light, in both modes | `#121416` → `#161616` | `#121416` → `#161616` |

`navy` is renamed because it no longer names a colour. No code used it.

**Steps without a role.** 5 `#E0E0E0` / `#2E2E2E` (borders), 6 `#D2D2D2` / `#4B4B4B` (strong borders), 7 `#888888` / `#6A6A6A` (icons, disabled), 9 `#5C5C5C` / `#AEAEAE` (body text) and 10 `#3A3A3A` / `#DBDBDB` (emphasis). Islands have no border (DESIGN §2) and all primary text is `ink`, so none is needed now. A later neutral role takes one of these.

**Source.** The table "Making it look like OpenCode" in `services/site/src/lib/brand-content.ts`, lines 549–563, in the local checkout of `anomalyco/opencode`, read 2026-12-30. It says: "Use no other greys, and no warm or tinted greys." The interface tokens in `packages/ui/src/styles/tokens/colors.css`, lines 4–16, are a separate, equally untinted scale that shares some of these values. The brand table is the one we follow. Only colour values are used: no logo, no asset and no suggestion of affiliation (I-7).

**Contrast.** Every text pair reaches 4.5:1; the lowest is `quiet` on `raised` in light, 4.59:1. All ratios are in DESIGN §3.

**Relation to D-31 and I-16.** This record revises surface and text values only. The user still owns `accent`; its default pair, derivation, warnings, storage and reset are unchanged, and dark stays the default mode. The default accent now has exactly the value of `ink`, so the rule of D-31 that a link, a selection and a toggle also have a shape matters more. `live`, `needs`, `failed` and their tints are unchanged.

**B0 icon.** The placeholder draws its quiet islands in step 8, `#8F8F8F`, and the one that asks for attention in `#FAFAFA`, on `#0C0C0C`. The two differ by 3.10:1.

**Risk.** Surfaces are closer together than before: in dark, `island` on `ground` goes from 1.19:1 to 1.08:1, and `well` on `island` from 1.19:1 to 1.04:1. OpenCode adds hairline borders, which our islands do not have. The owner judges this on the phone. If fields are too faint, `well` moves to step 4; borders would need a change to DESIGN §2.

**Why.** The owner rejected the cool blue-grey dark palette. OpenCode's neutral monochrome reads cleaner and more professional, and leaves colour to the user's accent and to state.

### D-33 Spike S-6, frame pacing: failed, M0 stops

**Result.** 2026-12-30. **S-6 fails.** Idle and background drawing pass, but scrolling misses its gate at both refresh rates. By the rule of ROADMAP §3, this blocks M0. M0 is not accepted.

**Question.** Does Blood draw zero idle frames and scroll a virtual list of 1,000 rows steadily on the reference phone?

**Setup.**

| | |
| --- | --- |
| Blood | 0.0.25, commit `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd` |
| Device | Xiaomi 2209116AG (sweet), Android 13 (API 33) |
| Refresh rates | 60.000004 and 120.00001 Hz at the same size; both were run. The rate in force was checked with `rate_mhz` and `coast_vsync_us` |
| Phone state | Battery 100%, `plugged=true`, 44.0–45.4 °C, `thermal=0`, battery saver off, animators on, accessibility off |
| Swapchain | 3 images (surface minimum 3), 1080 × 2400 |

**What was run.** The four phases of M0-EXECUTION §5 at both rates on the original build, then phase (b) once at 120 Hz on each of three diagnostic builds. The spike is in the ignored `tmp/spikes/S-6/`, the raw reports in the ignored `reports/S-6/`.

| Build | Difference | APK SHA-256 |
| --- | --- | --- |
| Original | Rows with text, squircle cards | `2a140de0f861fda299a08ed4aa20f9bb7b2fa82fd4e48d68a4c56f09ac677743` |
| Diagnostic | The same, with a timer on each blocking Vulkan call | `71260d1aa43209b17c9dcf8785ac39dad4f87051b2cb341e7d16b0ce98c9a137` |
| Geometry | Diagnostic without row text | `139c8131c30de9a9d24531dd634ad0558cad48c774a39ece1603b47bda6c1009` |
| Plain | Geometry with `squircle: false`; the 20 dp corner radius stays | `5a0a161f1114cc38657a4af33431ba57351820d66f89c97678fb013414907274` |

**Gates, original build.**

| Phase | Gate | 60 Hz | 120 Hz | Result |
| --- | --- | --- | --- | --- |
| (a) Still | 0 frames | 0 in 10,005 ms | 0 in 10,005 ms | Pass |
| (b) Fling | ≤ 1% over budget | **63.56%** | **89.29%** | **Fail** |
| (c) Tap to present, 20 taps | Median ≤ 50 ms | 27.1 ms | 22.1 ms | Pass, with the warning below |
| (d) Background | 0 frames | 0 in 12,901 ms | 0 in 14,040 ms | Pass |

**Numbers, original build.** Times in µs as median / p95 / worst.

| Measure | 60 Hz | 120 Hz |
| --- | --- | --- |
| (b) window, presents, ticks | 44,990 ms, 414, 420 | 47,271 ms, 421, 430 |
| (b) scrolling presents, flings, lost | 414, 10, 0 | 420, 10, 0 |
| (b) `interval_us` | 37,415 / 43,001 / 53,621 | 37,190 / 43,626 / 58,953 |
| (b) `total_us` | 46,260 / 56,036 / 93,201 | 41,779 / 50,172 / 88,096 |
| (b) `work_us` | 11,800 / 22,027 / 29,019 | 8,667 / 15,382 / 25,639 |
| (b) `coast_vsync_us` | 33,350 / 50,040 / 66,830 | 33,445 / 41,728 / 58,330 |
| (b) `work_late`, `total_late`, `missed_vsync` | 93, 406, 467 | 234, 420, 1,317 |
| (c) window, presents | 36,847 ms, 23 | 51,809 ms, 28 |
| (c) finger up to present; finger down is the same | 27,132 / 92,020 / 93,849 | 22,105 / 95,710 / 98,319 |
| (d) return: presents in 2,000 ms, first after | 1, 976,584 µs | 1, 1,579,294 µs |

**Numbers, diagnostic builds.** Phase (b) at 120 Hz, 10 flings each. "–" means the value is only in the raw report.

| Measure | Diagnostic | Geometry | Plain |
| --- | --- | --- | --- |
| Window, presents, ticks | 44,206 ms, 401, 413 | 44,191 ms, 438, 446 | 44,275 ms, 456, 463 |
| Scrolling presents | 400 | 436 | 455 |
| `interval_mean_us` | 37,567 | 35,734 | 34,408 |
| `missed_pct`, `over_pct` | 77.87, 86.75 | 76.74, 84.56 | 75.77, 84.72 |
| `work_late`, `missed_vsync` | 180, 1,260 | 169, 1,293 | – |
| `cpu_us` | 2,342 / 3,497 / 6,395 | 1,736 / 2,908 / 5,938 | 1,739 / 2,945 / 4,990 |
| `wait_image_us` | 31,684 / 39,598 / 78,553 | 30,345 / 35,549 / 75,511 | 28,997 / 35,345 / 69,699 |
| `wait_present_us` | 1,899 / 3,144 / 4,722 | 1,993 / 3,545 / 8,548 | 1,991 / 3,105 / 11,837 |

The rest of the diagnostic build's report:

- `wait_us` 33,682 / 41,647 / 80,059, of which `wait_release_us` 2 / 3 / 22, `wait_in_flight_us` 0 / 1 / 4, `wait_acquire_fence_us` 1 / 1 / 192 and `wait_acquire_us` 143 / 263 / 3,454.
- `submit_us` 203 / 502 / 4,845 and `age_us` 5,554 / 9,841 / 11,261.
- `interval_us` 37,331 / 41,295 / 49,365, `total_us` 41,961 / 48,514 / 87,327, `work_us` 7,964 / 12,513 / 15,803, `coast_vsync_us` 33,482 / 41,703 / 50,006, `total_late` 395, lost 0.
- 0 frames each for `gpu_busy`, `gpu_done_in_present`, `image_held`, `atlas_uploads` and `cpu_late`.

**What the numbers support.**

1. A new frame comes about every 34–38 ms, or 26–29 frames per second. The original build has nearly the same median interval at 60 and 120 Hz, so the pace hardly depends on the refresh rate.
2. Row text and squircle corners are not the main cause. Without both, the mean interval falls only from 37.6 to 34.4 ms; 120 Hz allows 8.3 ms. No scrolling frame uploaded to the glyph atlas.
3. CPU work is not the limit: its median is 1.7–2.3 ms, and no scrolling frame of the diagnostic build exceeded one refresh period.
4. Nearly all the time goes into one wait, `wait_image_us`: the fence in `images_in_flight[img_idx]`, waited on after `vkAcquireNextImageKHR` returns.

**What is still open.** The root cause in Blood, the driver or the display path is **not known**.

- From reading `vulkan_android.c` **[V]**: with two frame slots and the test `!= f->in_flight`, that fence is always the other slot's. Fences are reused, so the wait is for the most recently submitted frame, not for the last use of the acquired image.
- `gpu_busy` and `image_held` are sampled after that wait, so 0 is expected **[I]**. They do **not** show that the GPU was idle or that the display released its image on time. The near-zero waits on the frame's own slot have the same limit.
- The submitted frame also waits for its image to become available. `wait_image_us` can therefore hold GPU execution, a late release by the display, or both. Separating them needs GPU timestamps, or a timer on the previous frame's `acquire_fence` before this wait.
- Rounded corners in general, fill rate and the GPU clock were not tested. The status line and the control labels kept their text in every build.

**Caveats.**

- **Validity.** PERFORMANCE §7 asks for a phone that is cooled and not charging. These runs had USB power, which Agent Phone needed, and a battery at 44–45 °C. Android reported the battery as full and not charging, no thermal throttling and no battery saver, but a lower GPU clock is not excluded. The passes are therefore provisional. The miss in (b) is too large to dismiss for this reason. A run after any fix should be unplugged and cool if possible.
- **`over_pct` errs towards failing.** `work_us` includes the age of the vsync (`age_us`), and a slow frame can count twice. `missed_pct`, which cannot, is still 76–78%.
- **(c).** The p95 of 92–96 ms is far above the median. The time also ends when the display queue accepts the frame. With the two refresh periods the spike's own instructions add for the display, 60 Hz comes to about 60 ms. P-3 on screen is open at 60 Hz.
- **Return from background.** The first frame came 1.0 s and 1.6 s after the return. S-6 has no gate for this, but P-2 (≤ 200 ms) will apply in M1.
- **Sample size.** One run of each phase per rate and build. The diagnostic builds were not run at 60 Hz.

**Consequence.** M0 stops here (M0-EXECUTION §5 and §13). No budget changes, and a lower frame rate is not a pass. `vendor/blood` is not patched (I-14).

| Work | State |
| --- | --- |
| S-3 Threads | Blocked: it uses the S-6 list and its gate is S-6 (b) |
| S-1 Notch | Its animation gate (≤ 1% over budget) is blocked; edges and mirroring could be checked alone |
| S-4 Text, S-5 Accessibility, S-2 Headless | Technically independent of this result |
| B2 and B3 | Technically independent, but behind the gate after the spikes |
| B4, B5, B6 and B7 | Blocked: they need the spike results and, from B5, the thread model |
| B8 and M0 acceptance | Blocked: P-5 cannot pass |

"Independent" is not permission: none of this starts until the owner decides.

**Owner decision needed.** Whether to send the upstream issue; whether the independent spikes may continue meanwhile; and whether to spend one more diagnostic run on the open question above. Recommended: yes to all three, with M0 still blocked until (b) passes.

**Upstream issue.** None opened yet. A draft is in the ignored `reports/S-6/upstream-issue.md`. Its link is added here once it is posted.

#### D-33 addendum, 2026-12-30: the stall follows the row-card fills

Added after the record above, which is unchanged. **S-6 still fails and M0 stays blocked.** Where the two differ on the cause, this addendum is the newer reading.

**Result.** The stall of about 30 ms a frame appears when the row cards have a filled background and disappears when they do not. Text, corner shape, blending mode and swapchain image count are not the cause. Why these fills are so slow in Blood's renderer or the driver is **not proven**.

**What was run.** Phase (b), 10 flings, one run per build, all at 60.000004 Hz on the same phone. Phone state as above: `plugged=true`, battery 100% at about 44–45 °C, `thermal=0`, battery saver off, animators on, accessibility off. Every build drew the row text, the status line and the control labels. In builds 3 and 4 the shared card-style helper returned an empty style, so the fills of both the row cards and the control buttons were gone; only the ground background and text remained. Changes to the host were made only in the spike's staged copy (I-14).

| # | Build | Images | Report |
| --- | --- | --- | --- |
| 1 | `BloodView.Blending.SRGB` instead of the default | 3 | APK SHA-256 `a12b5d1f627fbd49127032eaabba522968df3c0f4455e8a1fd99a9ab6abe4c34` |
| 2 | Host asks for 4 swapchain images; squircle cards | 4 | `1798642707-1-b.json` |
| 3 | As 2, without the ground and row-card backgrounds | 4 | `1798642847-1-b.json` |
| 4 | Ground kept, row-card backgrounds removed | 3 | `1798642970-1-b.json` |
| 5 | Ground kept, row cards filled with `radius: 0.0` | 3 | `1798643091-1-b.json` |

Times in µs; the two waits are medians. "–" means not recorded here.

| Measure | 1 SRGB | 2 Four images | 3 No fills | 4 No card fills | 5 Square cards |
| --- | --- | --- | --- | --- | --- |
| Row cards filled | Yes | Yes | **No** | **No** | Yes |
| Window | 46,527 ms | 44,307 ms | 44,432 ms | 44,736 ms | 44,196 ms |
| Scrolling presents | 418 | 435 | 936 | 929 | 437 |
| `interval_mean_us` | 37,583 | 36,165 | **16,676** | **16,616** | 35,931 |
| `over_pct` | 64.21 | 62.30 | 0.21 | 1.72 | 63.20 |
| `missed_pct` | – | 53.94 | 0.00 | 0.12 | 53.70 |
| `wait_image_us` | 30,898 | 0 | 0 | 8,481 | 29,351 |
| `wait_present_us` | – | 31,916 | 1,730 | 1,811 | 2,077 |

**What the numbers support.**

1. **The row-card fills trigger the stall.** Builds 4 and 5 differ only in those fills: 60 against 28 frames per second. Builds 2 and 3 show the same with four images, although 3 also drops the ground.
2. **Text, layout and scrolling can run at 60 frames per second** on this phone.
3. **Corner shape is not the cause.** Cards with radius 0 and no squircle are as slow as squircle cards.
4. **The blending mode is not the cause.** SRGB is no faster than the default.
5. **The image count is not the cause.** With four images the wait moves from `wait_image_us` to `vkQueuePresentKHR` (31,916 / 37,788 / 74,591) and the pace stays the same.
6. **The previous frame's GPU work finishes late.** In build 2 it was unfinished just before the present in 426 of 435 scrolling frames, and finished during the present in all 426. `image_held` was 0, so its image had already been released. This points away from a late release by the display. The zeros for `gpu_busy` in builds with three images say nothing, as explained above.

**What is still open.**

- Fragment shader cost, pipeline state, memory bandwidth, the draw path, the driver and the GPU clock are not separated. No GPU timestamps were taken.
- The finding does not separate row-card fills from control-button fills: builds 3 and 4 removed the backgrounds of both through their shared card-style helper. Whether the number, area, overlap or the kind of filled style matters was not tested; only the ground and text remained in those fast builds.
- Build 4 kept the ground and was fast. The host's Vulkan clear is always black **[V]**, so the ground is probably a full-screen quad, but how Blood encodes it was not traced **[I]**.
- 120 Hz was not run on these builds.

**Limits.** Build 4 is slightly above the 1% gate (`work_late` 15, one missed vsync). Builds 3 and 4 are diagnostics without the card design, so neither is a pass of S-6. The caveats above on USB power, the warm battery and single runs apply here too.

**Consequence.** Nothing changes in the gates, the budgets or the table of blocked work. Removing card backgrounds is not adopted as a workaround: that would change the design (D-05) and needs the owner. The upstream draft now leads with this finding and is still not posted.

### D-34 Spike S-4, text: failed on mixed-direction order

**Result.** 2026-12-30. **S-4 fails** on rendering. Wrapped Persian text with Latin paths, and a code line with a Persian comment, are drawn in a different order from Android. M0 stays blocked, now by S-6 (D-33) and S-4.

**Question.** Does Blood paint and edit Persian and mixed-direction text as Android does, at 100% and 200%?

**Setup.**

| | |
| --- | --- |
| Blood | 0.0.25, commit `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd` |
| Device | Xiaomi 2209116AG (sweet), Android 13 (API 33), display at 60 Hz |
| Build | `ir.aturzone.openhub.spike.s4`, APK SHA-256 `a4bd74096483d23773161f3cbc75bb7b6cbf0257658c0f94b9f2b908e4355b76` |
| Scale | System font scale 1.0; the spike's own factor at 100% and 200% |
| Locale | en-US |

**What was run.** Seven rows painted by Blood and by an Android `TextView`, both from the strings in one `Samples.java`, compared by eye in screenshots. The reference takes its direction from the first strong letter of the paragraph; the code row is fixed to left-to-right. The spike is in the ignored `tmp/spikes/S-4/`. The screenshots are local evidence in the ignored `reports/S-4/` and are not committed.

**Strings that fail.** Row 3 is Row 2 with each Latin part inside LRI/PDI isolates. The code line is one line of Row 7.

```text
Row 2:  فایل core/app/main.blood تغییر کرد. پیش از ادامه، دستور tools/check fast را در پوشهٔ ~/Workspace/openhub اجرا کنید و نتیجه را بفرستید.
Row 7:  # توضیح: run tools/check --fast
```

**Results at 100%.** Line breaks are the same in every row.

| Row | Content | Joining | Order | Result |
| --- | --- | --- | --- | --- |
| 1 | Persian paragraph | Matches | Matches | Pass |
| 2 | Persian with paths and a command | Matches | **Last line differs** | **Fail** |
| 3 | Row 2 with isolates | Matches | **Last line differs** | **Fail** |
| 4 | Latin with «سلام دنیا» | Matches | Matches | Pass |
| 5 | `0.0.14`, `1,024`, `۷۵٪`, `۱۴:۳۰` | Matches | Matches | Pass |
| 6 | ZWNJ words such as «می‌شود» | Matches | Matches | Pass |
| 7 | Code block | Matches | **Comment line differs**; the other lines match | **Fail** |

**Results at 200%.** The saved screenshots cover less.

| Row | What was captured | Result |
| --- | --- | --- |
| 1 | All of it in Blood; only the last line in Android | That line matches |
| 2 | The first three lines in Blood; all of it in Android | **Fail**: lines 1 and 2 differ |
| 3 | Nothing in Blood; the first lines in Android | Not compared |
| 4–7 | Nothing | Not compared |

No text was cut in the captured part. The rest was not fully inspected.

**Exact differences.** Positions are as seen on the screen.

| Where | Android | Blood |
| --- | --- | --- |
| Rows 2 and 3, 100%, last line, which starts with `Workspace/openhub` | The path is at the right, the Persian follows to its left, the full stop is at the far left | The path is at the **left**, the Persian is to its right, the full stop is at the **far right** |
| Row 2, 200%, line 1, which ends after `core/app/` | The last slash is at the right of `app` | The last slash is at the **left** of `core`, so it reads `/core/app` |
| Row 2, 200%, line 2, which starts with `main.blood` | The file name is at the right, the full stop at the far left | The file name is at the **left**, the full stop at the **far right** |
| Row 7, 100%, comment line | From the left: `#`, the Persian word, the colon, `run tools/check --fast` | From the left: `run tools/check --fast`, the colon, the Persian word, `#` |

**What is not a fault.** At 100% the path breaks after `~/`. In Row 2 this piece appears with the slash at the left of the tilde in **both** renderers; in Row 3 it appears as `~/` in **both**. The isolates therefore work for this piece, but do not repair the last line.

**Evidence.** All names are in `reports/S-4/`.

| Rows | Screenshots |
| --- | --- |
| 1–4 at 100%, start of 5 | `s4-blood-100.png`, `s4-android-100.png` |
| 2 and start of 3 at 100%, cropped | `s4-blood-100-rows23.png`, `s4-android-100-rows23.png` |
| End of 3, 4–7 at 100% | `s4-blood-100-bottom.png`, `s4-android-100-bottom.png` |
| 200% | `s4-blood-200.png`, `s4-android-200.png` |

**Likely reason, not proven.** From reading the source **[V]**: Blood breaks the text itself and paints each line separately, and the direction set by the app mirrors layout and alignment but does not reach the painter. The differences fit a direction chosen again for each line instead of once for the paragraph **[I]**. The root cause is for upstream to confirm.

**Not run.**

- All input checks: field, focus, caret, selection handles, copy and paste, IME composing in Persian and English, field above the keyboard.
- Selecting and copying painted text. No support for it was found in the source **[V]**; it was not tried.
- The system font scale at 200%, and 120 Hz.

**Consequence.** This is a rendering fault, so M0-EXECUTION §5 asks for an upstream issue and an owner decision on scope. The exception for input faults does not apply, and input remains unknown. Isolates (DESIGN §5) are not enough on their own. Paths and commands inside Persian text are ordinary content for OpenHub, and an approval must show the exact action (I-8). `vendor/blood` is not patched (I-14).

**Owner decision needed.** Whether to send the upstream issue, and what M0 does about mixed-direction text until it is fixed. Recommended: send it, keep the gate as it is, and complete the 200% and input checks before S-4 is judged again.

**Upstream issue.** None opened yet. A draft is in the ignored `reports/S-4/upstream-issue.md`. Its link is added here once it is posted.

**Since 2026-12-31.** The cause is known and our code works around it (D-130). The phone has not been checked, so this record stays a fail.

### D-35 Quality first while S-6 and S-4 are solved

**Decision.** 2026-12-30, from the owner directly, after S-6 and S-4 failed. Quality is not lowered to move forward: M0 is not accepted while S-6 or S-4 is open, their thresholds stay as written, and the failures are solved rather than hidden. The owner asked to keep moving, to wait for solvable blockers, and to use Blood's resources and examples where they help.

**How work continues.** Independent work that does not depend on the blocked results may continue while the blockers are solved through upstream reports and further diagnosis (for example S-5 accessibility, S-2 headless, tooling, and host-side or test work). The blocked parts stay blocked: no scrolling performance claim, no text-order workaround (changed by D-130), and no milestone acceptance until the gates pass or the owner changes a gate in a new decision record. Both upstream drafts (reports/S-6/, reports/S-4/) are ready to post once GitHub access is re-authenticated.

**Why.** The owner wants a high-quality app; a failing spike is a problem to solve, not a reason to lower the bar. Independent progress keeps the project moving without pretending the blocked gates passed.

### D-36 Spike S-5, accessibility: native path passes, human TalkBack checks open

**Result.** 2026-12-30. **Pass for the native path and the measured bridge and unchanged-tree criteria. Human TalkBack speech, the double-tap gesture and focus after a change were not run and are not verified.** This is a spike result, not owner acceptance. M0 stays blocked by S-6 (D-33) and S-4 (D-34).

**Question.** Can TalkBack read and operate a Blood surface, and does an unchanged tree stay off the bridge?

**Setup.**

| | |
| --- | --- |
| Blood | 0.0.25, commit `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd` |
| Device | Xiaomi 2209116AG (sweet), Android 13 (API 33), display at 60 Hz |
| Build | `ir.aturzone.openhub.spike.s5`, APK SHA-256 `40d11054545b04c5ab40a8fdd01160c2db1362ad8b3a874858fe9f6038dee67b` |
| Screen reader | TalkBack, `com.google.android.marvin.talkback`; version not captured |
| Scale | System font scale 0.86 |

**Path used.** Blood's own accessibility path, with the vendored host unmodified (I-14). `BloodView` already contains the `AccessibilityNodeProvider`, so the Java fallback in ROADMAP §3 is not needed.

| Step | API |
| --- | --- |
| A service comes or goes, or the tree is paused | `EV_ACCESS` → `surface.reader_enabled(ev)` |
| After a drawn frame, while a reader is on | `surface.project_reader(actions)` |
| Java asks for the tree | Export `blood_android_reader`: size first, then bytes |
| The reader presses a node | `EV_A11Y_ACTION` through `ui.android.route` |
| Semantics | `describe_heading`, `describe_label`, `describe(ui.DISABLED, "")`, `describe_live_polite`, `decorative`, `button_box` |

**What was run.** One approval card, with TalkBack and touch exploration on, operated by fast taps injected through Agent Phone. The spike is in the ignored `tmp/spikes/S-5/`, the log in the ignored `reports/S-5/logcat.txt`.

**Reading order.** The tree Android received while TalkBack was on has 7 nodes, in the order of DESIGN §12. The decorative dot is left out. This is the order of the tree, not an order heard by a person.

| # | Label | Class | State |
| --- | --- | --- | --- |
| 1 | Approve command? | `TextView` | Heading; had the focus |
| 2 | echo hello from the sample | `TextView` | |
| 3 | Source: Sample agent one | `TextView` | |
| 4 | Folder: /home/sample/project | `TextView` | |
| 5 | Deny | `Button` | Clickable, enabled |
| 6 | Allow | `Button` | Clickable, `enabled=false` |
| 7 | No decision yet | `TextView` | |

**Activation and disabled Allow.** Injected taps may bypass TalkBack's gestures, so this shows that a press reaches the app while TalkBack is on. It does not show that a double tap activates a button exactly once.

| Action | Outcome |
| --- | --- |
| Two taps on Deny | `press deny` twice; TalkBack's focus moved to Deny |
| Tap on Allow while disabled | The executor reported no effect. The log has neither `press allow` nor `press allow-refused-while-disabled`, but does not record the tap itself |
| Tap on Allow after enabling it | `press allow` once; TalkBack's focus moved to Allow |

The executor also reported `enabled=true` for Allow after the change. The saved log has only the tree from before it, so that value is not backed by the log.

**Focus after a content change.** Not run.

**Bridge and cost.** Four windows. Times in µs as median / worst. "Changes" holds an equal tree back in the spike's own code; "always" is Blood's plain recipe.

| Measure | A | B | C | D |
| --- | --- | --- | --- | --- |
| Service | TalkBack | TalkBack | TalkBack | All off |
| Send | Changes | Changes | Always | Changes |
| Window | Idle 10 s | Redraw 100 | Redraw 100 | Redraw 100 |
| Frames | 0 | 100 | 100 | 100 |
| `frames_us` | – | 3,716.511 / 6,141.615 | 3,502.448 / 6,033.906 | 3,415.781 / 6,293.333 |
| Projections | 0 | 100 | 100 | 0 |
| `project_us` | – | 62.396 / 122.031 | 62.135 / 167.448 | – |
| `tree_changed` | 0 | 0 | 0 | 0 |
| `size_queries` | 0 | 100 | 100 | 0 |
| `suppressed` | 0 | 100 | 0 | 0 |
| `empty` | 0 | 0 | 0 | 0 |
| **Trees sent, bytes** | **0, 0** | **0, 0** | **100, 48,700** | **0, 0** |
| `card_events` | 0 | 0 | 0 | 0 |

A first attempt at D still reported a service on (`service=true`) and was discarded. The table has the valid second run.

**What the numbers support.**

1. Idle stays free with TalkBack on: no frame, projection or query in 10 s (I-12).
2. An unchanged tree sends no tree data, **but only because the app holds it back**. Blood's plain recipe sent the same 487-byte tree 100 times.
3. Java still asks for the size once per drawn frame. That is one small native call with no tree data.
4. Building the tree took about 0.06 ms a frame. The frame times of B, C and D are too close, with one run each, to give a total cost for accessibility.
5. With all services off, nothing is projected or queried.

**Not run.**

- By a person: swiping through the card, listening to the speech, including "heading", "button" and "disabled", and the double tap.
- Focus stability with `Change in 8 s`, and whether changed text is spoken.
- Persian labels and RTL, lists, Switch Access and 200% text.

**Phone state.** Before the run, `enabled_accessibility_services` held only Bitwarden's service, with `accessibility_enabled=0` and `touch_exploration_enabled=0`. The executor restored all three afterwards. Android Accessibility Suite was granted `POST_NOTIFICATIONS` to pass its prompt; the executor revoked it afterwards (`granted=false`).

**Consequence.** S-5 is solved at spike level, and components can rely on Blood's semantics. The product must adopt these rules:

1. **Hold equal trees back:** compare with the last tree sent, and forget it on `EV_ACCESS` with `mods == 0`.
2. **Request no frame** after `EV_ACCESS` with `mods != 0`.
3. **Project only** after a drawn frame or on resume.
4. **Use `button_box`** for a labelled button, so that it is one node.

The reducer must also refuse a disabled action, because the flag only describes it (I-8). The open human checks must be done before M0 acceptance; M0-EXECUTION §11 already asks for a TalkBack pass over Hub and an approval.

**Upstream issue.** None; the path works.

### D-37 Spike S-2, headless: passed, widget layout still open

**Result.** 2026-12-30. **S-2 passes.** Blood ran without a surface in 20 of 20 runs in both batches and always returned the same display list. The killed-app processes had no GPU context, and nothing crashed with the Activity open. Headless text uses fallback widths, not Vazirmatn, so this proves the runtime path and not a finished widget layout. M0 stays blocked by S-6 (D-33) and S-4 (D-34).

**Question.** Can Blood run a reducer and return a display list from a service, with no Activity, surface or GPU context, also while a `BloodView` runs in the same process?

**Setup.**

| | |
| --- | --- |
| Blood | 0.0.25, commit `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd` |
| Device | Xiaomi 2209116AG (sweet), Android 13 (API 33), display at 60 Hz |
| Build | `ir.aturzone.openhub.spike.s2`, APK SHA-256 `ce4f25e981c13c107fd7fc8f4f6f515b65a2d06c72a29fcaf10ad0eee9c9a02a` |
| Scale | System font scale 0.86 |

**Path used.** An export in the spike's own Blood code, with `vendor/blood` unmodified (I-14).

| Step | API |
| --- | --- |
| Run the fixture | The same reducer as the view |
| Surface without a host | `ui.android.Surface.new<Msg>(64, Theme.Dark)`, which holds a `ui.Scene` and `Window.headless` |
| Size and time | Fixed `EV_RESIZE` (360 × 280 pt) and `EV_TICK` |
| Layout | `surface.step(model, 0)`; handle 0 means no host, Activity, surface or renderer |
| Display list | `surface.inner.shell.core.fb` (quads, runs, clips, text), copied to bytes; Java compares SHA-256 values |

**What was run.** `Show list` once, then two batches of 20 runs, one after another. The spike is in the ignored `tmp/spikes/S-2/`. The raw records are in the ignored `reports/S-2/`: `open-1798645434.jsonl`, `killed-1798645457.jsonl` and `logcat.txt`.

- **Open:** in the app's process, while the Activity was open and `BloodView` was redrawing.
- **Killed:** each run in a new process that never had an Activity, chained through the services `:cold_a` and `:cold_b`. The app's process ended itself; no force stop was used.

**Display list.** `Show list` and all 40 runs gave one hash, `fb5feea69eff480ae10fbcaebd662ba98cc26f32a50c389db039465f8e0194ef`. The list has 5 quads, 7 runs, 0 clips and 0 others. It shows the title "2 waiting for you", sessions 1 and 2 as "Needs you" and session 3 as "Done".

**Numbers.** Triples are first / median / worst.

| Measure | Open | Killed |
| --- | --- | --- |
| Runs, different lists, own check | 20/20, 1, OK | 20/20, 1, OK |
| `process_ms`, process start until Java holds the list | – | **132 / 129 / 144** |
| `entry_us`, service entry until Java holds the list | 4,396 / 1,358 / 4,396 | 15,183 / 13,854 / 28,028 |
| `load_us`, loading the library | 1 / 1 / 2 | 15 / 15 / 80 |
| `reduced_us`, reducer done | 112 / 11 / 112 | 889 / 976 / 2,450 |
| `stepped_us`, layout done | 2,196 / 477 / 2,196 | 3,655 / 4,262 / 9,921 |
| `blood_us`, list copied | 2,325 / 549 / 2,325 | 3,827 / 4,466 / 10,153 |
| PSS before, KB | 76,577 | 9,388 |
| PSS after each run, KB | 77,601 / 81,829 / 86,171 | 9,751 / 9,748 / 9,850 |
| `vulkan_loads` | 1 | **0** |
| `gpu_files`, before and after | 1, 1 | **0, 0** |
| Vulkan libraries mapped before | `libvulkan.so`, `vulkan.adreno.so` | `libvulkan.so` |
| `view_ticks` | 175 | – |

`reduced_us`, `stepped_us` and `blood_us` count from the start of the same Blood call, so they are not added together.

**No GPU context.**

- **Killed batch: direct evidence.** The build stops if the library links or imports Vulkan, EGL or OpenGL, which leaves the host's `dlopen` as its only way in. That way was not taken (`vulkan_loads` 0), and the process held no GPU driver file (`gpu_files` 0). Both detectors work, because both read 1 in the open batch. `libvulkan.so` was already mapped before the run; a mapped library is not a context.
- **Open batch: implied only.** `BloodView` has its own Vulkan instance there. The evidence is that the counter did not grow.

**Two entry points in one process.** The headless runs and the redrawing view worked side by side without a crash. The log has no match for `fatal`, `headless trap` or `refused`. Whether the card still reacted to touch after the open batch was not recorded.

**Comparison with P-13** (widget repaint ≤ 100 ms, a gate from M3). From a killed app, the median of 129 ms and the worst of 144 ms are **already above 100 ms**, and they are a lower limit because P-13 also includes painting in Java. Blood's own share is small, with a median of 4.5 ms; most of the time passes before the service is entered. With the process alive, the median is 1.4 ms before painting. S-2 does not fail on this, but P-13 is at risk for a cold start.

**Not proven or not run.**

- That headless and view threads may safely share the runtime. One clean batch does not show it; S-3 owns that question.
- Two headless runs at the same time.
- A start by broadcast, as a real widget gets, instead of a started service.
- Painting the list.
- Real font measurement and text layout. With handle 0, Blood uses fixed fallback widths, so widths, wrapping and cut-offs are not those of Vazirmatn.
- A start after a reboot, low memory, Persian text and light mode.

**Consequence.**

1. The fallback in M0-EXECUTION §5, painting the widget only while the app is open and keeping the last bitmap, is **not needed**. D-10 stands, and headless Blood is available to widgets and background work.
2. B7 must settle how widget text is measured before its layout is final.
3. P-13 must be measured with painting, from a killed app, before M3. The budget does not change here.
4. S-2 and S-5 are solved at spike level. Of the spikes run so far, only S-6 and S-4 block M0. S-3 and S-1 still have no result, and M0 acceptance needs all six.

**Upstream issue.** None; the path works.

### D-38 Bridge chunks, requests and DB payloads

**Decision.** 2026-12-30, architect, in batch B2. Settles what ARCHITECTURE §5 left open. The layouts are in ARCHITECTURE §5.1 and §5.2.

| Question | Choice | Why |
| --- | --- | --- |
| Where the end flag is | The high bit of `ver` means "more frames follow"; cleared is the end | The header stays 16 bytes, and the single frames of B0 stay valid |
| Size of a chunk | Every frame but the last is full | One body has exactly one encoding, and a short frame in the middle is an error |
| Limits | 4 MiB for a body, 8 unfinished bodies | A damaged peer cannot fill the memory. Larger transfers need a streaming op |
| Damaged body | Discarded, but remembered until its last frame | Its request still ends, and its tail is not taken for a new body |
| End of a request | Shared ops `system.done` and `system.fail` | One rule for every family |
| Cancel | `system.cancel` without an answer; the worker ends the request | An answer to the cancel would be a second end |
| Migration | An op of its own, `db.migrate` | Only Java can copy and replace the file; Blood keeps the statements and the version |
| Numbers | Integers only in DB payloads | The schema has no floating-point column |

**Limits.**

- Writing a frame back into Blood goes through `BloodView.postEvent`, so answers reach Blood only while the view is attached. Headless use (B7, M3) needs its own path.
- No op sets a damaged database aside yet, as ARCHITECTURE §12 requires. Java reports `CORRUPT` and never deletes the file. **Settled in B5 by D-41:** `db.discard` (op 20) moves the damaged file and its sidecars aside; the app asks for it once when boot cannot read the file.
- `Db.java` was not run when this record was written. Its behaviour on a phone is **[U]**.

**Verification, 2026-12-30.** Executor ran the full `tools/check` on the host: guards and their self-tests pass, Java host tests 43/43 pass, Blood tests 33/33 pass under the VM engine (no host `clang`; `--engine vm`), SQL of `core/store` prepares 20 statements on SQLite 3.46.1, debug APK builds (3,228,709 bytes) and passes APK inspection. The debug APK was installed and the B0 screen opens on the phone. `Db.java` on Android (WAL, migration rename, query cancel, error mapping) has not yet been exercised on the phone. The 4 MiB body limit test is covered by the Java hosts tests because the Blood VM byte cap is below it.

**Relation to the gates.** B2 does not depend on S-6 or S-4 and continues under D-35. No gate changes.

### D-39 Contract signatures and sample data

**Decision.** 2026-12-30, architect, in batch B3. Settles the signatures that ADAPTERS §2 left to M0.

| Question | Choice | Why |
| --- | --- | --- |
| Shape of an adapter | A state machine: `run(call, command, now)` and `wake(now)` give events and an optional `wake_in` | No I/O, no clock of its own and no thread, so every adapter can be replayed on the host. No timer runs when nothing waits (I-12) |
| End of a command | One `Ended` per call id; `Abort(call)` gives up on one | The bridge has the same rule (D-38). The contract suite can count ends |
| Open requests | `RequestsSnapshot`, then changes | After a gap, a request that was answered elsewhere must disappear |
| Streamed text | `BlockAppended` has the byte length of the text before it | A repeated piece is harmless, and a lost piece is visible |
| Stale | A time, not an age | An age in the state would have to change every second |
| Block kinds | Text, Code, Step, Request, Notice, Unknown. Diff, Table, Image, File and Tasks come later | Nothing draws or sends them in M0; `Unknown` with a summary keeps them visible |
| `steer`, `lookup`, items, streams | Not in the code yet | ADAPTERS §10: a flag enters with the first adapter that implements it |
| Text tables | One struct `Words`; `en` and `fa` each fill it | A missing key does not compile. The guard still compares the placeholders |
| Persian dates | Solar Hijri calendar, Persian digits | It is the calendar in daily use in Iran |
| Sample data | `fixtures/demo/` only. `tools/demo_data.py` writes it as Blood into the staged copy | The app and the replay tests cannot differ, and nothing generated is committed |
| Release without `demo` (D-26) | `tools/build release` removes the adapter, the tests and the registry lines that end in "demo only" | The code is absent rather than switched off |

**Limits.**

- Sending requests and receiving bytes is not part of the contract yet. It is added in M1 with the first network adapter.
- The app uses the registry from B5 on. Until then no APK contains the adapter, so the `demo` check of the APK is shown by its self-test only.
- The Solar Hijri conversion uses arithmetic, not a table of official calendars.

**Verification, 2026-12-30.** Executor ran `tools/check`: guards and self-tests pass, Java host tests 43/43, Blood tests 87/87 under `--engine vm`, SQL of `core/store` 20 statements ok, debug APK builds (3,232,805 bytes) and passes APK inspection. The first run found only `.to_owned()` on `str`; changed to `.clone()` in `markdown.blood`, `format.blood` and `demo_tests.blood`. `tools/build sample` and `tools/build release` also build (both 1,651,749 bytes; release removes the demo files and the app does not reference the demo adapter until B5, so the binaries match today). No phone UI test for B3 yet (screens arrive in B6).

**Relation to the gates.** B3 does not depend on S-6 or S-4 and continues under D-35. No gate changes.

### D-40 Design system: values, components and what tests can show

**Decision.** 2026-12-30, architect, in batch B4. Settles what DESIGN left to M0. The owner still judges shape, colour and motion on the phone.

| Question | Choice | Why |
| --- | --- | --- |
| `mark.1`–`mark.8` | The values in DESIGN §3: 3:1 on `island`, at least 25° of hue from `needs`, `failed` and `live` | A mark must be visible and must not look like a state |
| `accent_text` | The accent moved towards `ink` in steps of 1/256, by the smallest step found that gives 4.5:1 on all three surfaces | The user's colour stays recognisable |
| Look of a component | One value `Look`: colours, scaled type sizes, direction, reduced motion. It is in an extra file, `core/ui/look.blood` | Tokens, type, motion and shape stay plain numbers and can be tested without the UI toolkit |
| Buttons | One file, `components/action.blood`, makes them all. A button without a message is the disabled one | A disabled button has nothing to send. The reducer still refuses (D-36) |
| Approval | `model/approval_gate.blood` decides; the card ignores a message the gate does not allow | I-8 holds even if a screen passes the wrong message |
| Full text unavailable | Allow is absent | M0-EXECUTION §6: only Deny is offered |
| Notch | A shape in the colour of `ground` over the corner | The first fallback order of DESIGN §2 that needs no upstream change. S-1 has no result, so the edges are unproven |
| Body of the Hub mark | `quiet`, not `ink` | The default accent equals `ink`, and the tile would not stand out |
| Motion | Springs of the durations in DESIGN §7; only docking bounces | Blood has no easing curves |
| Android resources | The launcher icon and launch window keep literal colours that repeat the dark defaults | Android draws them before Blood runs |
| `tokens` guard | The B0 exception is removed | `core/ui/tokens.blood` exists |

**Limits.**

- **No image golden exists.** The off-screen renderer needs host clang 19 or later, `wgpu-native` 29 and font development files. The B4 line "goldens stable across two runs" is therefore **not met** for images. Component frames are compared across two runs instead, without paint and with fixed text widths.
- The components were written before S-1 had a result, which M0-EXECUTION §1 rule 3 does not allow, and while S-4 has failed. They continue under D-35. A failed S-1 changes `notch_island.blood` and `look.cut`; S-4 affects every component with mixed Persian and Latin text.
- Pressing dims a control; the scale of 0.97 is not implemented.
- `Field` and `Composer` have one line.

**Verification.** 2026-12-30, executor.

- `tools/check`: passed. 14 guards and their self-tests passed; Java host tests 43/43; Blood VM tests 104/104; component frames 9/9; SQL 20 statements; APK inspection passed for the debug and release APKs. Image goldens were not run, with the reason above.
- `tools/build debug`: 3,253,285 bytes, SHA-256 `ba100764bbf13811545492d09d1123e98575cf11e2b8c9600f6a10c19fc857d7`. `tools/build sample` and `tools/build release`: 1,664,037 bytes, SHA-256 `70a1e8b529003767cfb3819542e107c2d2d2e73a878d9a8c861bd89d4a81b4e9`.
- Phone (Xiaomi 2209116AG `sweet`, Android 13, serial `f4a68da10013`): the debug APK was installed through File Manager. The B0 screen, now built from `Island`, `action`, typography and the default dark palette, showed the title, counter and Tap button; one tap changed the counter to 11. Light, Persian, RTL and a custom accent were not shown on the phone because the mode, language and accent controls arrive in B6; the component frames cover those layouts without paint or real fonts.

**Relation to the gates.** S-6 and S-4 stay open and block M0 as before. No gate changes.

### D-41 State tree, app flow and stored appearance

**Decision.** 2026-12-30, architect, in batch B5. Settles the state layout and the start path that B6 screens use.

| Question | Choice | Why |
| --- | --- | --- |
| Tree and reducers | `core/state/hub.blood` owns the root `State` and its `on(mut s, move msg, now, steady) -> Vec<Command>`. Domain reducers (`settings`, `source`, `session`, `approval`, `compose`, `connect`) are pure helpers that append asks or setting changes and return whether visible state changed | One pure tree, one revision that rises only for a visible change, and no I/O in state. `now` is Unix milliseconds for data times; `steady` is monotonic milliseconds for tap waits |
| Commands | `Command.Ask` carries a source id and one contract command; `Command.Setting` carries one settings change | The app allocates call ids and turns a setting change into `meta` statements; state never touches ports or storage |
| Approval gate file | `approval_gate.blood` moves from `ui/components/` to `core/model/` | State may use model, and UI may use model; state cannot import UI and UI must not import state. The card and the reducer share one gate |
| Approval memory | Each card keeps the source’s original request, its stage, closed-by, load state, optional fetched full text, whether the card appeared, whether the end was shown, steady `changed_at`, and question draft. `Appeared` starts the 400 ms wait; showing the end resets it; a covered window blocks Show all, `Shown` and answers; a missing request closes with `Gone` | Allow requires complete text, a live source, an open request, and the end actually shown (I-8). Taps wait 400 ms after the card appears or changes; the steady clock cannot be moved by the user. Comparing the original request keeps duplicate events and snapshots harmless after loading |
| Cut approvals | Show all (after the card appeared and 400 ms) asks `ReadOutput`; `OutputLoaded` stores the full text apart from the original request and marks the card complete; a failed or unavailable read leaves only Deny | A loaded text is not yet a shown text. No path can allow before the full end was on screen, and a repeated cut request cannot erase `full_text` |
| Settings | Appearance `Dark`/`Light`/`System`, language `en`/`fa`, and an optional accent per mode. `None` is the neutral default in `tokens.blood` | Defaults stay out of state and no colour literal enters `state/settings.blood` (I-11, I-16). A reset clears the key |
| Storage | One query, `store/queries.read_look`, returns the four `meta` keys. Writable keys are `appearance`, `language`, `accent.light`, `accent.dark`; a reset uses `clear_meta` | The mode and colours are read before the first frame; only user-set values are stored (D-30, D-31) |
| Start | `app/headless.blood` runs `has_meta` → `version` → `migrate` if needed → `read_look` → `Ready`. `main.blood` draws no frame before `Ready`; the first frame uses the stored palette. Other host events, including the surface resize, are still routed while booting, so the first frame has the real viewport | A replaced mode or colour is never shown first. A bad or newer file ends in `Boot.Failed` instead of a default screen |
| Damaged file | New op `db.discard` = 20 moves `openhub.db` and its `-wal`/`-shm` sidecars aside under `.damaged[.n]`. Only a `CORRUPT` read during `has_meta`/`version`/`look`, or an unreadable look value, asks for one discard; then the app migrates a fresh file and `App.recovered` records that the user must be told. A temporary open failure (`UNAVAILABLE`), a failed migration, a newer schema or a second failure ends in `Boot.Failed` without moving the file | Satisfies ARCHITECTURE §12 and the limit D-38 left to B5: the old file is kept, never deleted; healthy data is not discarded for an I/O error; Blood decides when and Java only moves files. B6 draws the notice |
| Clock | `port/clock.blood` declares the `HostClock` extern service; `bridge.c` implements `openhub_clock_wall_ms` with `clock_gettime`. The view samples it once at start and advances `wall_ms` by steady host elapsed time; tap waits use the steady host nanoseconds directly | Exported Blood functions may not require `std.sys.Clock`; the C function is a platform time read with no product logic or allocation. A user clock change cannot stall adapters or shorten the 400 ms wait |
| Sample adapter in the app | `registry.blood` exposes `sample_fixture`, `sample_sources`, `runtime` and a `Runtime` wrapper; every demo line ends in `// demo only`. `main.blood` never names the demo adapter | `tools/build release` strips the same lines and the app compiles and runs empty in release. The default sample fixture is `needs_you` |
| Adapter scheduling | Adapter calls run on the view thread. `wake_in` becomes one `ui.Cmds.after` timer per source with a generation; a late or replaced timer does nothing. A failed/aborted open, history read or prompt maps back to `OpenFailed`, `HistoryFailed` (retryable) or `ComposeRestore`; an unavailable answer becomes `RequestGone` | No polling and no timer when nothing waits (I-12). Failures unlock retry instead of leaving loading flags or losing the draft. The bridge's next wake delay is reported by `Surface.view_requests` |
| Bridge traffic | `Model` builds DB frames into an outbox; `blood_android_event` drains it with `Bridge.send`. Every DB request is tracked by call id and job. A failed send during boot ends in `Boot.Failed`; a failed save sets `Model.save_failed`. A single-frame save answer takes a direct path that never enters `ui.dispatch` or marks the scene. Hub checks `contract.allows` before every adapter command and only invalidates/draws for an external frame that changed the revision | The same frame codec and DB protocol as B2; boot, migration, recovery and saves use one path. No unoffered command is sent and a save reply causes no frame (I-12) |
| B5 screen | A temporary list of up to eight sessions on `ground` with title, Sample data and state words; B6 replaces it | Proves boot, DB, adapter, state and drawing on the phone without pretending it is a finished screen |

**Limits.**

- No Settings UI exists yet; the phone run never wrote `meta`. Host tests prove the write, reset and reload statements and the stored settings restore. Accent messages are saved on every `SetAccent`; B6's slider must send `SetAccent` on release, not on every drag tick.
- A `Boot.Failed` or recovered state is not drawn with a notice yet; `main.blood` leaves the launch window or the fresh Hub. B6 adds the notice using `App.recovered` and `Boot.Failed`. Both are tested in the state machine; `db.discard` is not exercised on the phone.
- `core/app/main.blood` (outbox, call matching, wake generations and end mapping) is not in the host test package; host tests cover the state, bridge codecs and demo adapter separately, and the phone run covers boot and drawing. A failed settings save is remembered in `Model.save_failed` for the B6 notice.
- Removing a source clears its rows, requests, transcripts and drafts in `hub.State` and later facts from it are ignored; the runtime list in `main.blood` is only populated for the seeded sample and will need removal wiring when B6/M1 adds source management.
- `blood_android_snapshot` returns 0. Activity recreation reboots to Hub and re-reads DB; an open session is not kept across recreation until B6. A process restart starts at Hub and is valid.
- Accessibility tree (`blood_android_reader`) returns 0; B6 uses the S-5 path. No text input exists in B5.
- App startup reads look settings only. Sources/projects/sessions in `openhub.db` are not loaded into the app in M0; the sample sources come from the registry and real DSH persistence starts in M1. The schema, statements and SQL checks exist.
- S-3 threads was not run; reducers, adapters and drawing share the view thread for now, as the architecture fallback allows.
- Image goldens remain not run, as in D-40.

**Verification.** 2026-12-30, executor.

- `tools/check`: passed. 14 guards and their self-tests, Java host tests 43/43, Blood VM tests 131/131 (including the B5 state/app tests and the sample fixture loaded through `hub`), component frames 9/9, SQL 21 statements, APK inspection for debug and release. Image goldens not run, with the reason in D-40.
- `tools/build debug`: 4,211,749 bytes, SHA-256 `e7b6522b5457dcb90a1717930b36e937822ed3da3b197b26f8f069d1b3d7adc3`.
- `tools/build sample`: 2,061,349 bytes, SHA-256 `9f10418750c58efc9f2a383a53a02d79823fe37f2352ad3f7e82cc164b00411f`. `tools/build release`: 1,885,221 bytes, SHA-256 `d0351ea50db9294849b8e0890ce53f1764d14af5677cc4c61e8ae618e4bfc460`.
- Demo check: a copy of the sample APK named `openhub-0.0.14-release.apk` was passed to `tools/guard/_apk.py`; it failed with `D-26 the demo adapter is in a release build: lib/arm64-v8a/libopenhub.so` (exit 1). The real release has no demo files and passed inspection.
- Phone (Xiaomi 2209116AG `sweet`, Android 13, serial `f4a68da10013`): debug APK installed through File Manager. With app data cleared, a fresh start created `openhub.db` through `has_meta` → migration → `read_look` and drew the temporary list in dark mode while the phone's own appearance is light: title, `Sample data`, sessions in needs-you → working → new-reply → failed order with source names and state words. `force-stop` and reopen drew the same list from the existing database. No phone run has written a custom mode or accent yet; that needs the B6 Settings screen. The first frame waits for the look query; host tests cover stored mode, language and accent values, their writes and resets. `db.discard` and the recovery notice were not run on the phone; host tests cover the recovery flow.

**Relation to the gates.** S-6, S-4 and S-1 stay open and block M0 as before. B5 continues under D-35; no gate changes.

### D-42 B6 screens, platform editors and system inputs

**Decision.** 2026-12-30/31, architect and executor, in batch B6. Settles the screen layer, the platform field bridge and the Android inputs that arrive as system ops. The owner approves the shape language on the phone; design refinements continue under D-43.

| Question | Choice | Why |
| --- | --- | --- |
| Screen set | `core/screen/{hub,session,settings,connect,request_card,fields,common}.blood`; the app draws Hub, Connect, Session and Settings from `Route` | One Blood screen per route; no Java draws product UI (I-3) |
| Stable field ids | `core/screen/fields.blood` holds the formulas for `request_card`, `request_action`, `hub_question`, `session_question`, `settings_hex`, `connect_address`, `connect_form`, `composer` | `main.blood` routes native editor events to `FieldTarget`s with the same ids; frame tests assert them |
| Platform editors | `ui.android.Editor` per live field slot (hex, address, composer, form, question) inside `Model`; Connect secrets display as bullets (U+2022) while the draft holds the real value | The Android IME edits through the platform editor path (S-5); secrets stay masked in the view tree |
| System ops | Ops 6–10: `SYSTEM_LOCALE` (BCP-47 tag), `SYSTEM_CLIPBOARD`, `SYSTEM_HAPTIC`, `SYSTEM_COVERED`, `SYSTEM_POWER_SAVE`; Blood decodes theme, locale, covered, power-save, font curve and edges; `App` stores `system_locale` and `power_save`; `Look.reduced = reduce_motion || power_save` | Locale, visibility, haptics and battery saver are platform facts; only the look/behaviour in Blood reacts (I-4) |
| Covered windows | `HubActivity` reports covered from `onPause`/`onResume` only; `onWindowFocusChanged` is not used | A focus callback froze taps; pausing is the reliable signal |
| Battery saver | `SYSTEM_POWER_SAVE` is read in `onResume`, on battery-saver broadcasts, and when the view attaches; `App` changes revision when it changes; reduced motion/battery saver stops motion | DESIGN §7; the first report was lost before the view attached (fixed by D-42 follow-up, frames) |
| Visibility gate | `ViewState.card_seen` uses the presented node and its clip from `slab.shown`; `mark_presented` records `Appeared` when the card is visible and `Shown { end: true }` only when the end of action text is inside the visible clip; cards that fade in count only after opacity settles | I-8 exact approval text; tests cover end clips, scroll clipping and held Allow |
| Fresh-launch timing | Every `EV_TICK` routes the event to `ui.android.route` before stepping the surface; `EV_EXTERNAL` and `EV_SUBMIT` dispatch with routed time; frame ticks drive `Shown`, timers and springs | Without the routed tick the scene clock stood still, so animations and `Shown` waited for a touch; fixed in B6 with app-frame tests |
| Settings editing | `settings.State.editing` selects which mode's accent the picker edits (not stored in `meta`); hex applies/saves on complete valid `#RRGGBB`; slider drag previews via `Model.preview_scheme/preview_rgb`; release commits `SetAccent`; reset clears; HSV syncs from effective accent | I-16/D-30/D-31; the stored value is only written on the deliberate commit/reset |
| Connect flow | A temporary source id `"connect"` (not in sources) carries Found/SignIn/Failed facts; `registry.connect_fixture(address)` picks `connect_steps`/`connect_failures` for demo; Done resets connect state and returns back; CopyReport uses the typed address | The Connect screen drives the same state machine as real adapters without inventing a source (I-10) |
| Snapshot | `Route.encode/decode` round-trips the route stack (Hub, Connect, Session, Settings) for Activity recreation; secrets and closed requests are not in snapshots; drafts/focus are not persisted | A recreated Activity returns to a valid screen; process death starts at Hub; limits recorded below |
| Screen state | `Route` + `Hub` state own all screen data; `fields.blood` and `Box` ids are the contract | No screen imports adapters or ports (I-6) |

**Limits.**

- Snapshots keep only the route stack; open drafts, scroll positions, focus and closed-request details after process death are not restored. Secrets never enter snapshots or logs.
- `HubActivity` reports locale/covered/power-save; real system language is stored in `App.system_locale` but the app language remains the stored English/Persian choice in M0.
- `ViewState.node_area`/`card_seen` uses the toolkit's presented tree; if the toolkit leaf positions are clipped, the screen gates `Shown` conservatively.
- Image goldens remain NOT RUN on this host (renderer headers/toolchain missing). Component and screen frames are layout/behaviour checks only, not painted pixels.
- Gap with platform editors: cursor/IME handling is verified by frame and phone tests; a field scrolled under the keyboard needs device confirmation.
- At 200% a long Connect address can run past the end of its single-line field; follow-up.
- No real OpenCode adapter yet in this B6 snapshot; M1/M4 networking and the OpenCode adapter are tracked separately.

**Verification.** 2026-12-31, executor.
- `tools/check fast`: 14 guards + self-tests pass; Java host tests 43/43; Blood VM tests 144/144; component frames 38/38; app frames 6/6; SQL 21 statements; debug APK built (5,211,173 bytes; SHA-256 `9bd5ffc93d01121c5e90fc025ede5597a9549f8618edbf128674bd6ee3eefb3a` at that checkpoint).
- `tools/check golden`: component frames 38/38; image goldens NOT RUN.
- Phone (Xiaomi `sweet`, Android 13, `f4a68da10013`): fresh launch now enables the first Allow without touching; Settings renders immediately and Light/Dark selection follows taps; Persian RTL labels render; new Hub mark/launcher and the sample harness tiles render; earlier phone runs verified approvals, question choices, typing, Send, composer, Settings sources/Connect steps/Code/Done, secret masking (`••`), force-stop reload and theme switching. Full acceptance/performance gates remain open (S-1, S-4, S-6, S-3, image goldens).

**Relation to the gates.** S-6, S-4, S-1 and S-3 stay open. B6 continues under D-35; no gate changes.

### D-43 Owner design direction: monochrome identity, harness marks and motion language

**Decision.** 2026-12-31, owner, recorded by the architect. The owner sets the product's visual direction and authorises the identity-system work.

| Topic | Choice | Why |
| --- | --- | --- |
| Surface palette | Strictly monochrome in the OpenCode spirit: page/island/well/raised/ink/quiet are black, white and neutral greys only; states differ by shape, icon, fill inversion, weight, outline and words, never by fixed hue; the only optional hue is the user's accent (I-16/D-30/D-31) | Owner asked repeatedly for a black/white/grey OpenCode-like look, with no rainbow marks or amber/red/mint state colours |
| Hub mark | The approved Brand mark: a 16-unit square body with a rounded cut-away corner seat and a 7-unit tile docked in it; 16-unit grid (gap 1, body corner 4, tile side 7, seat 8; tile and notch corners amended to 3 and 4 by D-126). States live in the tile/body: Docked = calm/live, Travelling = working (tile turns; rests at 45° when motion is off), Detached = needs you (ink + window in tile), Offline = outline. The launcher icon uses the same geometry | Owner picked the earlier square-with-small-square-in-cut-corner idea and called the new mark/launcher better; the mark stays one logo in every state |
| Connected-source marks | Every harness/agent is represented as the small rounded-square tile (the Hub mark's tile) carrying its own mark; `harness_mark.draw` keeps its signature, new `harness_mark.docked` is available for 64 dp+ contexts. Original monochrome redraws of the official harness/agent marks (e.g. DeepSeek whale, Claude starburst, OpenAI knot, Gemini spark, OpenCode frame and 13 others plus neutral/demo) live only as Blood vector geometry in `core/adapter/<id>/mark.blood`, never copied files or colours | Owner asked for every harness/agent official logo to be artistically redesigned with motion inside that small tile; I-6 keeps shared UI free of harness names |
| I-7 revision | I-7 keeps "No DSH product identity outside its adapter" and adds: a harness mark may redraw the vendor's mark by hand as one-ink geometry in `core/adapter/<id>/mark.blood` only; no vendor file, colour or logo enters `assets/` or `android/`, and no affiliation is claimed. Hermes uses a winged staff interpretation and OpenBot is original because of its licence | Owner's explicit direction supersedes the old "original glyph only" reading; marks remain trademarks of their owners, legal review is out of scope |
| Design system | `core/ui/system/` is the owned foundation (surface, signal, tile, line, moving, layout + catalogue `README.md`); components/screens use its primitives; motion uses springs only, settles, draws zero frames at rest, respects reduced motion/battery saver, never animates multiple large marks, and request cards never scale | Owner asked for a complete design system folder with assets/animations and precise motion rules |
| DamDast / OpenCode references | OpenCode (`/home/atur/Workspace/Anomaly/forks/opencode`) is the quality bar for monochrome restraint, spacing, typography and craft; DamDast `/tmp/damdast-ref` is reference for squircle/tile/cube shape and motion ideas only. No copied colours, fonts, brands, assets, code or layout | Original Blood art only; no web/JS leaks (I-1/I-2/I-7) |
| Design ownership | Claude Code design teams own component/design/screen/art work; the orchestrator only merges, tests, builds and runs phone QA. Rejected experiments are not kept in the product | Owner asked for Claude Code designer teams and rejected an earlier wholesale replacement; r4+Brand is the approved base |

**Three drawings per harness/agent (owner follow-up, 2026-12-31).** Every one of the 17 harness exports plus the neutral fallback has three Blood geometry drawings: `mark()` tile (16 dp+, app tile with states and working light), `emblem()` standalone two-tone mark (24 dp+, no tile), and `poster()` square art composition in one-ink plates (96 dp+, gesture only). `registry.emblem_for` / `poster_for` resolve them; `MarkArt` draws them; `mark_art` tests cover size, tones, layer order, one gesture then rest. Three weak tiles (Hermes, OpenClaw, Mistral) were redrawn. Boards are external reference art, not shipped assets.

**Limits and open items.** Marks of Hermes/OpenBot are interpretations/original per above; trademarks are not legally reviewed. Fine detail of some marks softens at 16–20 dp; prefer 24 dp+ where space allows. The design-system/motion refinement and full phone acceptance are tracked in the B6 design follow-up. S-1/S-4/S-6 remain open.

### D-44 Network, vault and the runner

2026-12-31. The owner asked on this date for a version that fully supports OpenCode and prepares the base for every other harness, before M0 was accepted. This is the written decision that lets M1 transport and the M4 adapter for OpenCode start now. It opens no other milestone, accepts no gate (S-1, S-4 and S-6 stay open) and allows no release.

| Topic | Decision | Reason |
| --- | --- | --- |
| Permission | `android.permission.INTERNET`, the only one | The app talks to the user's own servers, at addresses the user gave. `tools/build` refuses any permission that the manifest does not name |
| HTTP client | Our own HTTP/1.1 client over `java.net.Socket` and `SSLSocket` in `android/.../net/` | `HttpURLConnection` resolves a name again after it was checked, follows redirects and hides the address it uses. D-17 needs the connection to go to exactly the address that was checked |
| Cleartext | Only to loopback, RFC 1918, 100.64/10, link-local and unique-local addresses, decided on the resolved address | D-17. The network security config allows none at all to platform clients |
| TLS | System authorities only, host name checked by the platform | A user-added authority can read everything. A self-signed server is refused as `Certificate` |
| Redirects | Reported as an answer, never followed | A redirect would carry a credential to another computer |
| Flow control | 1 MiB in flight for each request. Blood answers every piece with `net.taken` | A fast server cannot fill the memory of the phone or the queue of the main thread |
| Server-sent events | Split in Java; comments and heartbeats never reach Blood | A heartbeat every 15 seconds must not wake the view (I-12) |
| Connections | One for each request, closed after it | Simplest correct client. Keeping connections open is a later measurement |
| Failure codes | `UNREACHABLE` 10, `INSECURE` 11, `CERTIFICATE` 12, `PROTOCOL` 13 | The classes of ADAPTERS §11 that only the transport can tell apart |
| Vault | One Android Keystore key for each source, a random AES-256-GCM data key for each value, and the place `table.column.row` as associated data | Removing a source destroys its key. A sealed value copied to another row does not open. The data key also keeps the slow Keystore operation small |
| Vault, next to SECURITY §4 | The random data key is one for each value, not one for each source | One damaged or exposed data key then concerns one value |
| Adapter network | An adapter asks with `Need.Start` and `Need.Stop` and gets `wire.Event` through `receive` | It stays a state machine without I/O, so every protocol test runs on the host |
| Keeping a source | An adapter asks with `Need.Keep`. A source reached at a known address of the same adapter keeps its id | Signing in again must not make a second source |
| Runner | `core/app/runner.blood` joins state, adapters, bridge frames, database and vault. `main.blood` keeps the surface, the editors and the timers | The limit of D-41, that this part had no host test, is gone |
| Frames of the bridge | They are carried out outside `ui.dispatch`. Only a changed revision or a new timer enters it | Network pieces that change nothing visible draw nothing (I-12) |
| Database | Version 2 adds `sources.credential` and `addresses`. The first frame waits until the kept sources are read | A phone with sources never shows an empty Hub first |

### D-45 OpenCode adapter

2026-12-31. `core/adapter/opencode/` speaks the HTTP API and event stream of OpenCode 2.x. The facts and what was checked against a running server are in ADAPTERS §5, the inventory is `docs/coverage/opencode.md`.

| Topic | Decision | Reason |
| --- | --- | --- |
| Major version | Only `2.x`. Anything else ends in `Incompatible` | The paths of another major version are not known |
| After a connection | Index, running sessions, requests and open transcripts are read again while events wait | The stream is volatile and has no replay |
| Approval text | The exact input of the tool is read from its message. `resources` alone is never shown as the whole action | For a shell command `resources` holds the parsed parts, not the command (I-8) |
| Approval without its input | `complete: false`; Allow stays off | I-8 |
| Prompt sent twice | The id is made on the phone and the prompt is repeated once after a lost connection | The server returns the same record for the same id |
| An answer to a request | Sent once, never repeated. The next reading says whether it is still open | I-8 |
| Another address | It gets the credential only after it answered like an OpenCode server | The address may belong to another computer today |
| In the background | The stream is closed 30 seconds after the app is covered and opened again at once when it is back | I-12. Alerts while the app is closed need push, which is off |
| Push | Off | The server part is experimental, and it could not be proven end to end here |

### D-46 The phone keeps what it has seen, and the full OpenCode surface

2026-12-31. Schema version 3, the contract additions of ADAPTERS §2, and two system inputs. What each part does for OpenCode, and what was checked against a running server, is in `docs/coverage/opencode.md`.

| Topic | Decision | Reason |
| --- | --- | --- |
| Transcripts, drafts and requests | One sealed body for each session or source, in `transcripts`, `drafts` and `requests`. No table of single blocks, no `outbox` | A transcript is always shown and replaced as a whole. The bodies are sealed, so SQL could not search blocks anyway |
| How much is kept | The newest 30 transcripts of a source, each with at most 200 blocks and 400 KB | A start needs the end of a conversation, not its history |
| When it is saved | 2 seconds after a change, 15 seconds while an answer runs, and at once when the app is covered. No timer runs without a change | I-12, and Android may end a covered app at any time |
| Kept data on the screen | A kept transcript has `cached` with its time and never replaces what the source has said. A kept request cannot be answered | I-8, I-10 |
| A prompt that is on its way | Its draft stays until the source has it. There is no queue of unsent prompts | Nothing is sent later without the user (I-8) |
| Files of a draft | Not kept over a restart | They can be large, and the user can choose them again |
| Files for a prompt | Inside the prompt, together at most 2.9 MB. The system's document chooser, no storage permission | The bridge carries 4 MB, and base64 adds a third |
| Paths on the computer | Only below the folder of the session. The phone refuses `..`, absolute paths and `~` itself | The server lists a folder outside when it is asked to |
| Pictures and files in a transcript | A name, a type and a reference. The bytes come on request, at most 8 MB each, and 16 MB stay in memory | A snapshot of 50 messages could hold many megabytes |
| Terminal | The picture that the server draws as text, at most 4 times a second. The socket says when to read it and carries the keys | The phone needs no terminal emulator. Colours are lost |
| The size of a terminal | Never changed by the phone (**changed by D-52**: only through a form). It joins as an observer; the first key makes it the controller, which is what the server does | Somebody may be sitting at it |
| A terminal that can be typed in | Built in the adapter and gated by D-47: per-source phone opt-in, default off, refused in state | A password of the server already gives all of this, but SECURITY §14.7 asks for an explicit switch |
| Editing files, updating plugins, adding MCP servers, credentials | Not offered. **Replaced by D-50** | They change the computer or need a secret or a browser there |
| `ACCESS_NETWORK_STATE` | Asked for. A default-network callback runs only while the app is in front | Without it a phone that is back in reach waits up to a minute |
| Waiting times | From the second try on, up to a quarter shorter by a value from source and time | Phones must not all return at the same moment |
| Push | Still off | Nobody could prove it here end to end; ADAPTERS §5.4 has the facts |

### D-47 Terminal and shell access on the phone

2026-12-31. SECURITY §14.7 wants terminal access off per source until enabled; OpenCode has no switch on the computer and its password already grants terminals and shell commands. Resolves the open question in D-46.

| Topic | Decision | Reason |
| --- | --- | --- |
| Default | Off per source. The Source screen offers "Allow terminal and shell on this phone"; turning it on needs a second press after the warning, turning it off takes one | A borrowed or unlocked phone should not silently type into a computer; the owner can choose per source |
| Enforcement | `state/hub` refuses the six terminal/shell commands while the opt-in is off, both from `Act` and in the final filter before any command leaves the app; capability bits must also allow them | Hiding buttons alone is not a security boundary |
| Scope | Applies to the OpenCode adapter path where the server has `persistentPty`; a server without it does not show terminals. Shell commands need the same opt-in | Nothing fake is shown; OpenCode's experimental endpoints vary by server |
| Persistence | `terminal_access` table (schema version 3 → 4), keyed by source id, holds no secret; removing the source removes the row; turning it off leaves watched terminals and forgets their text | Remembers the choice across restarts without weakening source removal |
| Limits | Text-only terminal (no colours/cursor); size is never changed by the phone; the first key makes the phone the controller; Not a defence against someone who knows the server password; a computer-side control is still preferred when a harness offers one | Honest limits of the server protocol and of phone-side consent |
| Verification | 14 guards, Java 97/97, Blood 246/246, component/screen frames 102/102, app frames 21/21, SQL 51 statements, debug/sample/release builds. Phone (Xiaomi `sweet`, Android 13): opt-in toggle flipped off→on with warning, `terminal_access` persisted through restart, Session options showed Terminal, New terminal created a real `/usr/bin/bash` session (Running) on isolated OpenCode 2.7.0. Typing in the terminal/TalkBack and image-pixel decoding remain to be tested | Single-source phone run; details in `docs/coverage/opencode.md` |

### D-48 Pictures, full outputs, running an automation and saving a session

2026-12-31. Finishes rows that D-46 left open. Changes the bridge (three FILE ops) and the contract (`RunItem`, `ExportSession`, `Exported`).

| Topic | Decision | Reason |
| --- | --- | --- |
| Who decodes | Java, with `ImageDecoder` of the system. It gets bytes and limits and returns pixels | I-4 allows files as a platform job, I-13 allows no library, and Blood has no decoder. This also covers the question of ARCHITECTURE §5 for still pictures; video stays open |
| Which pictures | Only those on the screen, two at a time | A long transcript must not load everything (I-12) |
| Limits | ARCHITECTURE §5.5. 786,432 pixels, so that five of the largest fit into what the toolkit holds | The toolkit takes 16 MiB for one view |
| No room | A picture on the screen is never taken away. One that finds no room becomes a card with "Try again" | Otherwise two pictures would take turns for ever |
| Without pixels | An empty seat that stands still, then the picture or a card that says why not | I-10, I-12 |
| Full output | A screen of its own from a step that names one. The text is exact and grows in pages of 12,000 bytes. Up to 200,000 bytes can be copied | It is not an approval and has no control that looks like one (I-8). Android refuses a much larger clipboard |
| Run now | A plain press, beside pause. Only for an active automation that does not wait for an event | The server refuses the others |
| Saving a session | After a second press, to a place the user chooses. The server's own file, not redacted | The server can redact, but then nearly all text is gone. The words say what is inside |
| Too large | Above 16 MiB the app says so. Nothing is cut | Half a file would look whole |
| Bottom edge | Screens that end in a scrolling part run on below the navigation bar. Not the Hub and not a session | There a request can be on the screen, and what the bar covers must not count as shown (I-8) |
| Sample data | A screen about one source says it only for that source. Connect does not say it | Another source beside it proves nothing |
| Push | Still off, with no new permission and no service | Nobody can prove a delivery without an HTTPS endpoint (ADAPTERS §5.4, Q-4) |

Verification: guards, Java 108/108, Blood 259/259, component frames 114/114, app frames 27/27, SQL 51 statements, debug, sample and release builds. Against an isolated OpenCode 2.7.0: the export of an empty session, and running an automation the server does not know. Phone (Xiaomi `sweet`, Android 13, release APK): fresh start with no demo data, password sign-in to real server through ADB reverse, real sessions listed/opened, new session created, Files view decoded and displayed a real PNG through the Java/Blood image pipeline, Session options/Files/Changes/Related/Terminal screens opened, terminal opt-in and terminal creation verified. Still untested on phone: the system file chooser, TalkBack on pictures/steps, image-heavy scrolling, image zoom (not implemented), and frame-time/perf measurements.

### D-49 DeepSeek Harness as the second real adapter

2026-12-31. `core/adapter/dsh/` with its fixtures. Changes the contract and the bridge a little, for all adapters. What is covered is in `docs/coverage/dsh.md`, the facts are in ADAPTERS §4.

| Topic | Decision | Reason |
| --- | --- | --- |
| Which adapter answers an address | A link with a secret goes only to the adapter that makes such links. A plain address is asked by each adapter in turn, and the one that recognises its server takes over the sign-in | A plain address does not say what lives there, and a user should not have to choose. A secret must not reach an adapter that did not make it |
| Random bytes | A new need `Random` and the op `vault.random` (51), at most 64 bytes | The phone makes the secret of a pairing. An adapter has no I/O, and a guess from the clock would be no secret |
| Second way to sign in | `Code` carries `other`, and `SignInAnswer` has `Other`. One neutral button | Pairing comes first because nothing has to be typed. The token stays for a server that nobody sits at |
| Two flags split off | `detach` from `jobs`, `updates` from `details` | DSH has background work and details, but neither of these two (I-10) |
| A prompt with a lost answer | Sent once more with the same `requestId`, only after a connection that broke. Then the app says that it does not know | Both versions start one turn for the same id; this was tried on both |
| Large sessions | A stream whose first message is larger than 1 MiB is replaced by reading pages | Java refuses such a message, and a larger limit would fill the memory of the phone |
| Approvals | Once or no. The input comes from the log, also for a call made by code. Without it Allow stays off | The server has no other scope (I-8) |
| Plugins | Shown, not switched | The connection of the phone is made of plugins, and one press could cut it off |
| Schedules | Pause, resume and run now with the controls that exist | They change nothing that the server cannot take back, apart from the run that is asked for |
| Terminals | Drawn in the adapter from raw codes to plain text; the opt-in of D-47 applies | The server has no picture of the screen to ask for |
| Versions | 0.3 and 0.4. Another one is refused with both versions shown | Method names and arguments differ between the two already |
| Guard `brand` | `core/test/dsh_tests.blood` is exempt beside the adapter and the registry | Its recorded answers have the server's own names. No other test or screen may |

Verification: guards, Java 109/109, Blood 320/320 (58 of them for this adapter, 9 of those are replays of recorded traffic), component frames 114/114, app frames 27/27, SQL 51 statements, debug, sample and release builds. Image goldens were not run, because this host has no renderer for them. Against isolated servers of 0.3.0-rc.1 and 0.4.1-alpha.1 with a scripted model: what `docs/coverage/dsh.md` calls Live. Phone (Xiaomi `sweet`, Android 13, debug build): Connect to isolated 0.3.0-rc.1 at 127.0.0.1:47200 through reverse port showed pairing code RWKBYU4G, server approved it, app showed "The source is ready", Done returned to Settings with the source Connected; not tested against the owner's server or a QR ticket.

### D-50 The phone may change the computer, after an opt-in

2026-12-31. The owner: "Nothing from OpenCode may remain that the remote does not let the user control and work with." This replaces the row "Editing files, updating plugins, adding MCP servers, credentials: not offered" of D-46, and "Read only by decision" for worktrees. Schema version 5.

| Topic | Decision | Reason |
| --- | --- | --- |
| Opt-in | "Allow changes on this computer" on the Source screen, for one source, off until a second press after a warning; one press turns it off | An MCP server, a plugin or a file can be code on the computer |
| Apart from D-47 | A switch of its own, not a wider "Allow terminal and shell" | Editing a file and having a shell are not the same trust. An automation that runs a shell command needs both to be made or changed, and the terminal switch to be started or resumed. Pausing it is always allowed. Changes the plain "Run now" of D-48 for these |
| Apart from approvals | It never answers an approval, and no approval turns it on | I-8 |
| What it covers | MCP servers, plugin updates, automations, worktrees, files, variables of a session's shell, project settings, a new repository, the shell and agent models of the server | Everything that writes to the computer or decides what runs there. Turning on an MCP server or a plugin that the computer already has stays a plain press, as before |
| What it does not cover | Sign-in and accounts, instructions, saved rules, permissions of a session, reload, pairing, import, search, generated pictures, ending what runs | They concern the harness or one session, as the actions of D-46 do. Each is a deliberate press, and what removes something asks twice |
| Enforcement | `state/catalog.needs_changes` and `needs_access`, asked by `state/hub` when a form is opened, when it is sent, and in the last filter before a command leaves the app | A hidden button is no boundary |
| Kept as | `change_access`, one row for each source, no secret; it goes with its source | As D-47 |

### D-51 One form for everything that is filled in

2026-12-31. The contract gets `OpenForm`, `SendForm`, `CloseForm` with `FormShown` and `FormEnded`. The adapter says which fields there are; one screen draws them for every subject.

| Topic | Decision | Reason |
| --- | --- | --- |
| Shape | `model/form`: a neutral thing and act, fields of the question card, and marks for secret, exact, long and "asks first" | Seventeen kinds of change need no screen of their own, and the next harness needs none either |
| Second press | The adapter marks a form that takes something away or lets something run | It knows what the server does with it |
| Secrets | What is typed lives in `state/editor` and in the one request. No draft, table, log, event or snapshot has it. The command has no text form. The screen is kept out of screenshots and recents, and one-line fields are drawn as dots | I-9 |
| Unencrypted way | Nothing hidden is sent to an `http` address other than this phone itself (`127.0.0.1`, `localhost`, `[::1]`). The form says so, the state does not offer the button, and the adapter checks again | SECURITY §14.6 already asked for it. **It means that keys cannot be typed on a plain home-network address.** A private overlay is refused too, because its addresses do not prove that it encrypts |
| Files | The file is read when it opens and again right before it is written. When a byte differs, nothing is written. A new file is refused when one is there. UTF-8 up to 64 KiB; line ends stay as they were | The server has no revision to compare. Between the second reading and the writing a gap of one request remains |
| Paths | Only below the folder of the session, checked by the adapter. For a new file the folder is listed first, because the server writes through a link that leads out but says that nothing is there. A single file that is itself such a link is not listed, so it is not seen | The server writes wherever it is told |
| Configuration | Only two named settings, sent alone. `/api/config` is never read | It can hold keys |
| A pairing link for another device | It comes from the server over the same way as everything else, also over `http` | The credential of the source travels there with every request already |
| A page of a sign-in | Its full address is shown, then it opens in the browser through `system.open_link`: only `http` and `https`, without hidden characters. An `http` page says that it is not encrypted | I-1 |

### D-52 What OpenCode shows and does on the phone beyond D-46

2026-12-31. Schema version 6. Contract, capabilities 40 to 61 and `docs/coverage/opencode.md` have the details.

| Topic | Decision | Reason |
| --- | --- | --- |
| Open questions | Read for every folder in which the server works, also of sessions that rest and of none. "Answered on another device" is said only when that is known. An answer of this phone can end other requests, which are then only called closed; and when another device was faster with another answer, the card says that | A question that nobody sees holds a tool for ever (I-10) |
| Question card | Title, description, limits and conditions of the server; optional fields can stay empty; own words where they are allowed; Dismiss | The card can answer every form of the server |
| Errors | The words of the server are shown, at most 300 bytes of its `message`. They are not searched for secrets, and they are not stored. A list that fails does not empty the others | "Did not answer" was not true |
| Events | Only the types that the adapter reads. All of them when the server does not know a name | Every other piece costs power |
| Size of a terminal | Only through a form with a second press; never by turning, zooming or opening. Replaces the row of D-46 | Somebody may be sitting at it |
| A new session | Model, agent and what it may do can be chosen first, and stay chosen while the folder stays | |
| Mentions | Sent as places in the text. After a restart of the app they are only text | The draft keeps no places |
| Cost | The figures of the server, never sums of the phone | I-10 |
| Pictures | WebP and GIF (its first picture) besides PNG and JPEG. Changes D-48 | The decoder of the phone has them |
| Any other file | Can be saved, up to 8 MiB, at a place the user chooses | It cannot be shown |
| Kept rows | `sessions` has folder, parent and origin | A start without a network knew too little |
| Dictation, reading aloud, video, realtime voice | Not built | They need audio or video ops in Java and cost money at a provider. Nothing could be proven here |
| Push | Still off. No registration code either | Without an HTTPS address the server refuses it, so it could only be a switch that does nothing (Q-4, ADAPTERS §5.4) |
| Machines, spaces, calls of plugins, the phone as a tool | Left out by the owner | Switched off on the server, or without a form that could be drawn |

Verification (merged with D-49 DSH and 3-drawing marks): guards, Java 111/111, Blood 419/419, component frames 138/138, app frames 36/36, 57 SQL statements, debug, sample and release builds; the release has nothing of the sample adapter. Against an isolated OpenCode 2.7.0 without a network, a provider or a model: see `docs/coverage/opencode.md`. Image goldens were not run. Phone (Xiaomi `sweet`, Android 13, release APK): fresh no-demo start, password sign-in to isolated 2.7.0 through reverse port, real sessions listed, Source screen shows "On the computer" actions and both opt-ins ("Allow changes on this computer" and "Allow terminal and shell on this phone", both off). Still untested on phone: the new forms, key entry, file editing, worktree/automation flows, link opening, and full field typing.

### D-53 More rights for an agent always take a second press

2026-12-31. The owner decided Q-1 of the DSH audit: the phone may give a session more rights, never with one press.

| Topic | Decision | Reason |
| --- | --- | --- |
| Rule | A subject of `Thing.Rights` asks twice whatever the adapter says (`form.gives_rights`, `Form.asks_twice`), and the question names the effect in the words of the source for what was chosen | An adapter that forgets the mark cannot take the question away |
| A typed command | An item whose `does` is `RIGHTS` (`/permission` of DSH) with text runs only with `sure`, which the state sets after its second press. The adapter refuses it otherwise with `Unsupported` | The rule held only for buttons before, so one line of text gave full access |
| What is shown | `Fact.Standing` says which rights, goal and plan a session has. It is told when the session opens and whenever they change, also from another device | Rights that nobody sees cannot be judged |
| For the next harness | `check_unproven`, `check_refusal` and `check_offers` in `core/test/contract_suite.blood`, used by both adapters | See D-54 |

### D-54 What did not work is said as it was

2026-12-31. Three lessons of the DSH audit became shared contract checks.

| Lesson | Decision |
| --- | --- |
| A refusal keeps the words of the server | `Refused(words)`: one line, shortened, never stored. An answer that says "ok" and holds an error code (`schedule_not_found`) or a command of kind `error` is no success. A 5xx of the server is `Broken`, not a lost connection |
| "Answered on another device" needs proof | `ClosedBy.Unknown` ("closed") when only an end was seen. DSH never says who answered, so it never claims it |
| Every press that is offered works | `Item.acts` lists what one thing can do now, instead of a rule for its kind. `check_offers` opens the form of every offered act. A plugin that cannot be removed has no Remove, a goal whose rounds are used up has no Resume |
| Send later | A capability of its own (`send_later`). DSH can send now but cannot take a message back into the queue |
| Something still runs | `Failure.Active`; the archive then offers "Stop and archive" as a second press |

### D-55 Capabilities follow the server

2026-12-31. `about.capabilities()` says what the adapter can do; the running source says what is there.

- A method that answers `404` is remembered for the connection. What depends on it goes from the capabilities, and `CapabilityChanged` tells the app. The control disappears; it does not fail.
- Features that need an extra plugin (Q-5) are built only when a server as shipped answers. None of Git and worktree panels, connectors, plugin market, voice, computer use, app cast, live share and office preview does; all answer `404`. They are absent, not greyed out.
- A stream that DSH does not have ends with `gateway/invocation-unavailable` and counts the same.

### D-56 Plugins and servers from the phone

2026-12-31. Q-2: switch and update behind D-50, install only with a warning of its own.

| Topic | Decision | Reason |
| --- | --- | --- |
| Opt-in | Every form for a plugin needs "Allow changes on this computer" (D-50), checked in the shared state | It is code on the computer |
| What carries the connection | Offered is only what the server itself calls optional or removable and does not give a reason to leave alone. The base bundle has no act at all, and a form asked for it is refused with the words of the server | The phone would saw off its branch |
| Install | Two forms: the package, which the server only looks at, then what was found with name and version. Only the second one installs, after a second press that says that it runs new code | SECURITY §14.4 |
| Silence | Install and update may take 300 seconds without a byte | npm is slow |
| MCP | `Check` and `Reload` have a capability of their own (`probes`). Adding a server is absent: only the `connectors` plugin can | D-55 |

### D-57 Keys and accounts of DSH

2026-12-31. Q-3 adopts D-51 without a change: a key goes from the field into one request, over an encrypted way or to this phone itself.

- `credentials/describe` is read for one thing only: whether a key is set and where it is from (`file`, `environment`). No key and no part of one ever comes to the phone.
- A key in the environment of the server cannot be removed from the phone, so Remove is not offered for it.
- The DeepSeek account: state, balance and signing out. **Signing in is not possible from the phone:** the page returns to a loopback address of the computer.
- `connectorAccounts/*` is empty as shipped and has no view.

### D-58 Folders, order and the start of a session

2026-12-31. Capability `folders`.

- A folder of the server is an item (`Kind.Folder`) with Rename, Move, Archive all and Remove. Remove takes it off the list and deletes nothing.
- Adding one walks through the folders of the computer and can make one. This needs D-50; giving a listed folder another name or place does not, because only the list changes.
- `Fact.Choices` names the values of `Allowed` that this source has (`allowed`; empty means all). DSH has "as usual" and "read only".
- Rights and model of a new session are set before the phone goes there. If that fails, the user is told and does not land in a session that may do more than was chosen.
- Not built: moving one session to another place in its folder. The Hub sorts by need and time, so the order would not be seen.

### D-59 Schedules, goals and questions with a limit

2026-12-31.

- A schedule is written with words such as "90 minutes" or a time and a zone. What cannot be read goes to the server as it is, because its reason is better than a guess. The time zone is never assumed: the phone does not send its own.
- A change carries `expectedUpdatedAt`; a schedule changed meanwhile ends in `Changed`, and nothing is written. Goals carry `revision` the same way.
- A question that waits only for a while shows the time left. "Keep open" takes the limit away. After the limit the answer still reaches the agent, as a message, and the card says so.

### D-60 Settings of DSH stay on the computer

2026-12-31. **Not built, against the plan P2-6.** The owner's DSH audit answer (Q-4 of that audit) allows only a fixed list of safe names and forbids reading raw settings. The only way to read one is `settings/describe`, which returns every namespace at once, with the values of plugins that may hold keys. A list on the phone would hide them on the screen after they had already travelled. Rights, models, presets and plugins are managed through methods of their own. Owner question: open item Q-7 below.

### D-61 More than one address for a source

2026-12-31. Capability `addresses` (DSH audit Q-7), subject `Source, Change`, in the Source screen as "Other addresses".

| Topic | Decision | Reason |
| --- | --- | --- |
| Adding | The sign-in link of the server at the other address | **DSH signs a phone in for one address:** its cookie is refused at any other one (seen live) |
| Proof | The page of the server first, without a credential. Then the link once. Then the list of sessions there must have one that is known here | Two computers look the same from outside, and an approval must never reach the wrong one. A server without any session cannot be proven and is refused |
| Taking over | When the usual address does not answer, the next one is asked what it is, without a credential, and gets only its own cookie. The one that worked becomes the usual one | A stranger may have the address today |
| End of a sign-in | Only the usual address can end it | Otherwise a stranger could |
| Which source | A source that is kept already says itself where else it is; the runner does not merge it with another one | An address may belong to two entries |
| Limits | It works while the source is connected. Signing in again keeps only the address of that sign-in | |

OpenCode takes several addresses from its pairing code and has no such form yet.

### D-62 Output, files and usage of DSH

2026-12-31.

- `job_output`: what a background job wrote is read up to now, its last 64 KiB, with "Read again". It does not follow by itself, so that nothing runs while nobody reads.
- `Spent.priced` is false when the source knows no price. The phone then shows tokens and no cost, never "0" (I-10).
- `Item.named` is what a message says to ask for a thing, when the server reads it out of the text. For DSH this is `/name` of a skill (seen live: anywhere in the message).
- The size and name of a terminal change through the form of D-52. The size goes through a stream of its own, so it works without the picture. A terminal that another client controls refuses it.
- A file or export above 16 MiB is stopped there and called too large, instead of being loaded and then lost.
- Text search: 0.4 always; 0.3 only when its index is on, which it is not as shipped. The titles are searched either way.
### D-70 The mark of the product once in a view

2026-12-31. The owner saw the logo twice on one screen and no order between the pages. D-53 to D-62 belong to DSH, and D-80 to D-84 to scanning a code. The earlier D-49 numbering of the DSH plan is D-50 onwards on main.

| Topic | Decision | Reason |
| --- | --- | --- |
| Hub mark | Once on a page at most: in the title bar of the Hub, in the island of the first run, in the colour preview of Settings, and around the source at the end of Connect | Twice it is decoration; once it is a sign. A test counts it |
| Whose page | The emblem of the source on its own page and on Connect, once the server is recognised; its tile in the title bar of a session; none elsewhere | DESIGN §6.1 |
| Poster | On no page | The largest filled square would compete with "needs you" |
| Drawings | Hub mark, launcher icon and every harness mark are unchanged | Only where they stand was wrong |

### D-71 Seven kinds of page, one order

2026-12-31. Every screen is one of decision, conversation, connection, subject, list, form or canvas (DESIGN §9.1). Each kind fixes the order, the place of the one main action, the lines on which words start and what an empty or a waiting page looks like.

| Topic | Decision | Reason |
| --- | --- | --- |
| Main action | One for a page, filled, docked in the island that it belongs to. Fields that belong to one Send share one island with it | Two filled buttons are no order |
| Type | Title 20/28 only in the title bar; a new Heading 17/24 for the subject inside an island. Changes D-40 | A title in an island was as loud as the name of the page |
| Section labels | Quiet notes | They were as loud as the rows below them |
| State words | Only where they are news. The word "Quiet" became the age of the last activity | Seven times the same word says nothing |
| Ring of shares | From five sessions on, and only when they differ | Otherwise the rows have said it |
| Free seat with a plus | Removed, with `tile.vacancy` | It was a second logo on the first run |
| Not brought back | Tiles with large numbers, tallies and plates for the mode | The owner rejected them |

### D-72 A message is sent only to a source that can be heard

2026-12-31. While the source of a session cannot be heard, Send and Stop are empty seats, what was typed stays, and one line says why. The buttons of an approval are 56 dp high for every scope.

### D-73 A character for the work of a session

**How it looks was changed by D-120.**

2026-12-31. The owner wants sessions to feel like somebody works on them. One figure, drawn from the tile and the line of the product, shows what the source says: working, queued, needs you, new reply, failed, quiet, or nobody can be heard (DESIGN §6.2).

| Topic | Decision | Reason |
| --- | --- | --- |
| One figure for all | No name, portrait or character for each agent | No source reports one, and an invented one breaks I-10. The mark says whose it is |
| What it takes over | The states that the tile of a source had in session rows and in the title bar of a session | One sign for one thing: the tile is whose, the figure is what |
| A silent source | Its sessions are never shown at work | I-10 |
| Where | Session rows of the Hub, title bar of a session, page of a source (five at most, the numbers in words) | On every page it would be decoration |
| Origin | Drawn for this product. Nothing was taken from OpenBot, which has portraits of its own | Its licence allows ideas only (AGENTS §7) |

### D-74 What may loop

**The figure reads now instead of writing, one step a second (D-120).**

2026-12-31. Replaces "the working mark only, at most one large instance" of DESIGN §7. Only work loops: the Hub mark in its title bar with the figure of the first session at work, and the figure in the title bar of a session. One figure on a page moves at most, until more has been measured on a phone; the research on OpenBot proposes the same (its D-91). Nothing loops while a request waits, with reduced motion or in battery saver.

The figure in a row costs no further frame: it moves only while the mark in the title bar does, and the toolkit draws both in the same pass. The figure in the title bar of a session replaces the turning tile there. On the page of a source the figures stand. How much power it takes was **not measured**.

### D-75 Where a page is, and coming back

2026-12-31. A new screen starts at its top. Back returns to the place that the user left, in the first frame, and does not play the opening again. A conversation opens at its end, because the newest is what the user comes for; when a request waits it opens at the request, and a request that arrives brings the page to it. Text that streams in never moves the page. Replaces "opens at the first unread block": no source says what was read on another device.

### D-76 Connect is a column of ways

2026-12-31. The deck of Connect holds `ways`, `step`, `another` and `leave`. `ways` does not exist while there is none, and nothing announces it (I-10). The step owns the address, and every way ends in the message that typing ends in, so that what a code holds is shown and checked like a typed address. DESIGN §9.3. After D-81 the scanner is its first way; when a code has run out, the scanner is the docked action and signing in stays in `ways`.

### D-77 to D-79

Not used.

Verification of D-70 to D-76: see `reports/ui-ux/REPORT.md` beside this repository. Nothing of it was seen on a phone, and no image was compared.

### D-80 The camera and its permission

2026-12-31. The owner: the page that connects a hub had no way to scan a code. D-53 to D-79 belong to other work.

| Topic | Decision | Reason |
| --- | --- | --- |
| When it is asked for | Only after a press on "Scan code" or "Allow camera". Coming back to the app starts the camera again only without asking | SECURITY §10: at first use |
| Without a camera | `android.hardware.camera` is not required. The scanner says that there is none, and the address can be typed | Everything else works without one |
| Refused | `DENIED` when the system will explain and ask again, `BLOCKED` when it may not. The screen then offers the settings of the phone and also asking again | Android does not tell for certain whether it will ask: a question that was only dismissed looks the same |
| Back from the settings | Tried once without a word; without a permission nothing on the screen changes | No press is needed after the user has already decided |
| Running | One scan at a time, while its screen is in front. Leaving, a found code, a covered or paused app and a closed view end the camera, its thread and its view | I-12, and nobody is filmed without seeing it |

### D-81 What a scanned code may do

2026-12-31.

| Topic | Decision | Reason |
| --- | --- | --- |
| What counts | Text that starts with `http://` or `https://`, or the JSON of a pairing code, and that an adapter can read. At most 4,096 bytes | A typed word may be the name of a computer; the text of any other code may not |
| Never by itself | The screen first shows the kind of source, when the code proves it, and scheme, host and port. Only a press goes on, and not in the first moment | A code can come from anybody, and it appears at any time |
| The secret in it | Said, never shown. It is in `state/scan` until the press, then in the one command that connects. It is in no field, snapshot, log or table, and it goes when the app is covered | I-9 |
| Sent once | Connect keeps only the address. "Try now" asks there without the code | Pairing codes and tickets work once |
| Same way as typing | `connect.Msg.Read` runs the same `Probe` as a typed address, so every rule of the transport and of D-51 holds | One way in, one set of rules |
| Another code | One sentence, and the camera keeps looking | I-10 |
| Pictures of the screen | `system.secure` is on while the scanner is open | The picture can hold the code of the computer |

### D-82 A decoder of our own

2026-12-31. `media/QrReader`, `QrMatrix`, `QrRepair` and `QrText`: plain Java without Android classes, written for OpenHub from ISO/IEC 18004. No code was copied, so there is no notice to keep.

| Topic | Decision | Reason |
| --- | --- | --- |
| Why | No library: I-13. No service of the phone vendor: not on every phone, and it would see the code | |
| In Java | It turns pixels into text, as the picture decoder does, and knows nothing of what the text means (I-4) | A full picture several times a second is too much to pass over the bridge |
| Reads | QR model 2, versions 1 to 40, all levels and masks; numbers, letters, bytes, Kanji, ECI for UTF-8 and the usual code pages; turned, tilted, mirrored, light on dark | |
| Does not read | Micro QR, QR model 1, codes split over several symbols, and every other kind of barcode | No source makes one |
| When in doubt | Nothing. Versions 1 to 3 repair less than they could, as the standard says, because a wrong text is worse than another picture | |
| Proof | `fixtures/qr/codes.txt`: codes of three independent encoders for all 40 versions | An own encoder would share our mistakes |

### D-83 The picture of the camera

2026-12-31.

| Topic | Decision | Reason |
| --- | --- | --- |
| Where | A `TextureView` above the one view of the app, only while a scan is open. Blood gives the rectangle and the corner (`camera.place`), and draws nothing on it | Blood's surface lies below the window, so a view can stand on it without a change of the vendored host. I-3: place, size, frame and words are Blood |
| Touch and TalkBack | The view takes no touch and is hidden from TalkBack; Blood describes the place | One owner of input |
| What is searched | Only what is seen, and a little around it, about eight times a second on a thread of its own | Nothing outside the frame is read, and the preview stays smooth |
| Pictures | In memory until the next one. Never written, sent or logged, and no text either | I-9 |

### D-84 Limits of scanning

2026-12-31. No making of codes, no scanning from a saved picture, no other camera than the one at the back (or a plugged-in one), no zoom. The light is offered only when the camera has one and is off at first. None of this has been run on a phone yet: the camera, the question of the system, the orientation of the preview and the light need the owner's phone.

### D-90 What parity with OpenBot includes, and what waits

2026-12-31, owner's answer; changes the proposal of the same number. Parity means that the ten daily tasks of [OPENBOT-PARITY](plans/OPENBOT-PARITY.md) §5 work on a phone.

| Topic | Decision | Reason |
| --- | --- | --- |
| Parts outside that test | Hosted servers, billing, wallet, CRM, app builder, email client and marketplace are **not dropped**. They stay wanted work | Owner: "We keep them in development for free, but have a flow so they are not forgotten" |
| Free | No paywall, paid tier, fee or advertising. OpenHub runs no paid cloud for them; D-25 stands | Owner |
| Flow | An issue for each, with the label `priority/when-idle` and no milestone. One is picked when nothing else is ready ([DEVELOPMENT](DEVELOPMENT.md) §7) | They are visible, and hold nothing up |
| Milestones | A recorded pick is the one narrow exception to "only the current milestone is implemented" (AGENTS §7). It covers that issue only | Otherwise the flow could never start |
| Invariants | I-1 to I-16 hold. A part that cannot be built within them waits for a decision of its own | A label changes no rule |

This refines O-3. The ten tasks, not the idle parts, decide whether parity is claimed after M8.

### D-91 Figures show facts only

2026-12-31. In force already through D-73 and D-74: a source that cannot be heard always gives "Away", and one figure on a page moves at most.

### D-92 Agents differ, and the user shapes them

2026-12-31, owner's answer; changes the proposal of the same number and D-73. Figures differ in shape by a stable hash, the user may choose another look and give a name, and **a figure may have a colour that the user chose**. The default is white. Details: D-108 to D-110. This answers Q-5 for agents; harness marks stay in one ink (D-43).

### D-93 The gateway is designed now and built in M5

2026-12-31, accepted by the owner. Agent messages, spaces, flows and links between computers will live in `openhubd`. Its specifications, threat model and throwaway spikes may be worked on before M4 is accepted. **No product code for the gateway before M5.** Spikes stay outside the repository. The draft protocol is [OGP-V1](plans/OGP-V1.md); D-118 says what the first spike showed. The exception to AGENTS §7 covers texts and spikes only.

### D-94 to D-99, D-102 to D-105: still proposals

They are worked out in [DECISION-PROPOSALS](research/openbot/DECISION-PROPOSALS.md) and are not in force. D-96 (grants), D-102 (run rules of flows) and D-105 (remote video) need the owner's word before their milestone; the others follow at the design gate of the gateway. The numbers are reserved.

### D-100 Links between computers come in M6

2026-12-31, accepted by the owner; moves the row from M8 to M6. Two gateways pair by a one-use code and comparison of a word code. Envelopes are sealed for the receiver on every path: direct, tunnel or relay. The user runs any relay; OpenHub runs none. Before release: test vectors, a second implementation in the tests, and a reading by a second person.

### D-101 Handover by the phone before the gateway

2026-12-31, accepted by the owner. The phone may put a text, chosen blocks and a diff of one session into a prompt for another. The user sees exactly what is sent and presses once per message. Nothing is sent later or by itself (D-46). What was built is D-112.

### D-106 Link mode first, UnifiedPush as an option

2026-12-31, accepted by the owner; answers Q-4. M3 ships Link mode; from M4 the user may add a UnifiedPush route. No Google service is required. Details: D-114 and D-115.

### D-107 A message from another agent shows its origin

2026-12-31, in force for the handover of D-101 only: the message begins with a line that names where it came from, and both sessions keep a link on the phone. `Author.Peer` and `via` wait for the gateway.

### D-108 A family of characters

**The bodies, eyes, materials and things beside them are replaced by D-120. The rule that a look says nothing, and that nothing is claimed about the agent, stays.**

2026-12-31, on the owner's order. It changes "One figure for all" and "No name" of D-73; the rest of D-73 and all of D-74 stay. **Revised the same day:** the owner rejected the first figures (white shapes drawn with lines, crossed eyes, a desk) as cheap, and they were thrown away. Simple moulded bodies whose eyes sit on a ball and follow something are the art direction of "Eye Tracker" by Bencho (MIT). Bodies, light, materials, eyes, poses and code are our own and are Blood.

| Topic | Decision | Reason |
| --- | --- | --- |
| The family | Six bodies (cube, pill, hexagon, dome, drop, tile), four kinds of eyes, three materials: solid (matte), soft (gel with a gleam), outline (a round wire with a pane) | Sessions can be told apart at the size of a row |
| Volume | Every body is a lit mesh (D-119), in a row too | Owner |
| Eyes | Both lie on one ball. Each point of an eye is turned with the ball, so the far eye gets narrower and stays on the body. Closed eyes are drawn of their own | A pair of flat dots that slides looks like a sticker |
| State | Told by pose, gaze and one thing beside the body: a slate at work, a dock in the queue, a raised hand when it needs you, a page with a new reply, a broken corner when it failed, a hollow when nobody can be heard. The word stands beside it | I-10, DESIGN §3.3. No crossed eyes and no faces: a session has no mood |
| What it claims | Nothing about the agent. No thoughts. A source that cannot be heard always gives "Away" | I-10 |
| Where the eyes look | Down at the work, up while waiting, at the user when it needs them. In the preview they follow the finger | Something happens only for a reason |
| Movement | Only the line on the slate runs without an end, for one figure on a page (D-74). Pose, gaze and shape go over by springs that may pass their mark once, and end within a second | I-12 |
| Untouched | Hub mark, launcher icon, marks of harnesses | They say whose, not what |

A figure in a row has at most 448 triangles, one from 64 dp on at most 2,534. On the build host, twelve figures in a row took 0.26 ms in a frame, a large one 0.08 ms, in one run by hand. On a phone this was **not measured**.

### D-109 The colour of a character

**The surface is gone and the edge is thinner since D-120.**

2026-12-31, owner: the user may choose it, and white is the default.

| Topic | Decision | Reason |
| --- | --- | --- |
| Default | `#FFFFFF` in both modes | Owner |
| Choice | Six ready colours, and any sRGB colour with the picker of the accent. It is never refused or altered | The rule of I-16 |
| Light and shade | Worked out from the chosen colour. A light one is shaded, a dark one gets light on its edges | One rule for every colour |
| Contrast | Eyes are derived. A body below 3:1 on what is behind it gets a thin edge of its own hue, lighter or darker, and the screen says the ratio | White on a white island would be invisible |
| Meaning | None. It never says a state, a harness or a source | I-10, I-16 |
| Accent | Independent of it. Changing one does not change the other | One is for the app, one for a figure |

### D-110 Whose look it is, and where it is kept

**The surface is gone since D-120. Names, colours, shapes and eyes are kept as described here.**

2026-12-31.

| Topic | Decision | Reason |
| --- | --- | --- |
| Without a choice | Body and eyes come from a fixed hash of the id of the session; surface solid, colour white, no name | The same session has the same face after a restart and on another phone. The id of a source is not used, because each phone makes its own |
| The hash | Never changes. Tests hold vectors | Known faces would change |
| A choice | For one session, or for all from one source. Each part counts alone: session, then source, then hash | A colour for a source leaves the bodies different |
| Name | Up to 24 characters, one line, without hidden signs and signs that turn the text. It stands before the source and never replaces the title | A name cannot pose as something else |
| Where it is set | "Appearance", from the options of a session and the page of a source. Stored while it is changed; "Use default" forgets it | Nothing to save |
| Kept | Table `looks`, schema 7, on this phone only. It goes with its source | No source has such a thing, and nothing is sent |

### D-111 The donut of the Hub

2026-12-31, on the owner's order. It replaces the square ring of D-71. **Revised the same day:** the owner rejected the first donut (a small flat ring told apart by textures) as cheap, and it was thrown away. The art direction, a chunky ring that can lie on a table, slices that are picked up, and a legend with numbers, follows "Budget Donut" by Bencho (MIT). Geometry, shading, movement and code are our own and are Blood (I-1 to I-3).

| Topic | Decision | Reason |
| --- | --- | --- |
| Groups | Needs you, failed, new reply, working, offline, quiet, always in this order | Every session is in exactly one, so the numbers add up |
| Offline | A session that was working or queued when its source was last heard counts as offline, not as working | I-10 |
| Form | Plot 304 x 204, ring 130 in radius in 3D and 92 when flat, hole 68%, air of 5 between slices, soft corners, walls of 24. On a page with less room all of it shrinks together | Owner; the first one was too small and thin to be read as a body |
| Told apart by | Six steps of ink, the air between slices, swatch, word and number. No textures, never a colour | Textures looked like printing. The user's colour says no state (I-16) |
| 3D and flat | A switch with both words in the head of the island. 3D is the default. Kept as `hub.depth` in `meta`, no change of schema | Owner |
| Tiny slices | Drawn as at least 4.5% of the ring. The order and the printed numbers stay exact | Below that nobody can see or press them |
| Percentages | Each is rounded by itself, so equal counts say equal percentages. The sum may be 99 or 101 | 13, 13 and 12 for three equal counts looks like a mistake |
| Choosing | A press on a slice, on its wall or on its line in the legend. Again, or on the middle, lets go. The slice comes out, the others go dim, and the number rolls to its count. It filters nothing | The rows below keep their order |
| Legend | Swatch, word, count and percentage; three columns, two on a narrow page, one with large text. It is the way for TalkBack | The ring itself cannot be read aloud |
| When | From five sessions on, and only when they differ, as before | Otherwise the rows have said it |

It takes fewer than 4,000 triangles, while it arrives and at rest; a test holds that. At rest it is not built again: its body is kept with a stamp of everything it depends on. One run by hand on the build host gave 0.1 to 0.2 ms for it in a frame. On a phone the time of a frame, and whether a scroll that starts on the ring feels right, were **not measured**.

### D-112 "Send to another agent" as built

2026-12-31, revised after an audit the same day. Carries out D-101 with the commands `Prompt` and `Create` that every adapter has. No adapter and no screen knows the other harness.

| Topic | Decision | Reason |
| --- | --- | --- |
| Way in | Options of a session, "Between sessions". Absent when no session and no source could take a text now | I-10: no button that leads nowhere |
| What can go | A text, and parts that this phone has loaded: messages, code, steps with their output, tables, task lists, and changed files after "Changes" was opened. Not pictures and files | They are bytes and need a way of their own |
| Where to | A session of any connected source, or a new one where the source can start one. A session at work says whether it reads the text now or later. The target shows its source and folder, and its age where two would look alike. A new session that arrives late never changes the target | The words follow the capabilities |
| Exact text | The whole message is shown, with its line of origin, and that text is sent. If a chosen part, the target or the way of delivery (now, or after the present work) changes meanwhile, the user goes back and looks again | I-8 in spirit: no difference between seen and sent |
| One press | It sends once. A text that may hold a secret asks a second time and names the kind and the line; a press on it goes to that line | It is a help and misses some; the screen says so |
| Never by itself | No outbox, no draft on disk, no second try. If the text may have arrived, also after a first try that broke off, the end is "not known" and never "not sent". The user looks there first. Removing the source meanwhile gives "not known" too | D-46 |
| Size | At most 65,536 bytes, refused and never cut | No source states a limit |
| Foreign text | Each part is fenced so that nothing in it ends the fence. Names in the line of origin are one line without hidden signs. Hidden signs in the text are shown as codes | A session title or an answer may be written by somebody else |
| Links | Both sessions show the other one. Table `links`, schema 8: where, when and how it ended, never the text. Kept as "not known" until the source has answered. The latest 500 are kept | One way back, also after a restart |

A suspected secret sets `FLAG_SECURE` for that screen, already while it is typed. Tried on a phone between two sessions of one server; **not run** between two servers.

### D-113 OpenTunnel is an optional path, not a lock

2026-12-31. Research on the source at `240657e`; nothing was run. The owner's report of the evidence is `reports/wave1/OPENTUNNEL.md` beside this repository.

| Topic | Decision | Reason |
| --- | --- | --- |
| Use | An optional way from the phone to `openhubd`, off until the user turns it on **at the computer**. Tried for links between computers in M6 | It needs no account and no OpenHub server, and the phone needs only an HTTPS address |
| Never | The only path, or a reason to skip a check. Other addresses stay | Users reported outages on several days in December 2026 while the tunnel said "online" |
| How | The external `opentunnel` program, run by `openhubd` as a child. Not bundled, not downloaded, no Rust library and no TypeScript SDK | D-12, I-2 |
| Trust | The operator cannot read passively, but it controls the domain, so it **could get a second certificate** and stand in the middle | So the phone pins the key of the gateway at pairing, and OGP is sealed on every path. The tunnel is not offered before both exist |
| Address | A random route only. It is visible in DNS and in the TLS greeting, and is no password | Every request needs a paired device |
| Port | A loopback port for the tunnel alone, without anything that is meant for local programs | Tunnel traffic arrives from `127.0.0.1` with any `Host` |
| Notice | Before it is turned on: the operator sees when, from where and how much | I-10 |

An open question for the design gate: how `openhubd` makes outgoing TLS connections. Push and links between computers both need it.

### D-114 How alerts reach a closed app

2026-12-31. Settles D-106 in detail. Evidence: `reports/wave1/PUSH.md` beside this repository. Nothing was run on a phone and nothing is built yet.

| Topic | Decision | Reason |
| --- | --- | --- |
| Order | Changes D-06: Link first, a refresh job as the safety net, push as an option | Link works with every adapter and adds no party |
| Service | D-11 stands: `specialUse`. The user turns it on while the app is visible | `dataSync` ends after 6 h in a day on Android 15 |
| Milestones | M3: Link mode, refresh job, notifications. **M4: the UnifiedPush receiver**, moved from M3. M5: `openhubd` sends, with RFC 8291 and VAPID | A receiver without a sender would be an exported part that does nothing |
| Library | None. The receiver is our own Java code | I-13 |
| Google | Firebase is not built. A user may choose a distributor that uses it | It needs a third-party library and a relay of ours |
| "Connected" | Needs an open stream **and** a finished comparison of the open requests. A gap is shown with its time | I-10 |
| Promise | None that an alert always arrives. A push is a hint; the source is read before a decision is offered | The phone, its maker, the network and the computer can each prevent it |
| Endpoint | One token, key pair and endpoint for a source. The sender takes `https` only, checks every resolved address, follows no redirect and refuses private addresses, unless the user made an exception at the computer | The phone gives the host an address to send to |
| First step | A measurement of the battery with a throwaway app. DSH 0.4 sends a ping every 2 s, so P-12 may not hold | A budget nobody measured is no budget |
| Now | No permission, receiver, service or setting is added | M0 is open, and an empty setting would be a lie |

### D-115 A notification never decides

2026-12-31. No notification has Allow, Deny or another control that answers a request, on the lock screen or anywhere else, and none contains a command, a path or an output. A tap opens the request in the app. Replaces "Allow from a notification" in SECURITY §7 and "can open or deny" in D-06.

**Why.** I-8 asks for the exact action, source and folder. A notification can cut a text, and the settings of the phone decide what its lock screen shows. One rule is also easier to test than three conditions.

### D-116 No secrets on a way that is not encrypted

2026-12-31. The owner left this to the technical lead. **D-51 stays:** a key or password for a provider, a tool server or an account that is typed into a form is sent only over `https`, or to this phone itself.

| Topic | Decision | Reason |
| --- | --- | --- |
| No "send anyway" | None is offered | On a shared Wi-Fi one device can read what another sends over `http`. A stolen provider key costs money long after, and nobody notices |
| What still works on `http` | Everything else on a private address (D-17), with the mark "not encrypted" | The harm there ends with the connection; a key that leaks is used elsewhere |
| The sign-in of the source itself | Unchanged: it travels with every request, also on a private `http` address | Without it such a source could not be used at all. This is a real weakness, so the mark stays and `https` is recommended |
| Private overlays | Still refused for keys | Their addresses do not prove that they encrypt |
| Ways out | An `https` address, a tunnel, an SSH forward, or typing it at the computer. The sentence in the form now says the reason in plain words | People should know what to do next |

### D-117 Settings of DSH stay on the computer; Q-7 is closed

2026-12-31. The owner left this to the technical lead. **D-60 stays.** The phone does not call `settings/describe`.

- The answer holds every setting at once, also those of plugins, which may be keys. Hiding them on the screen would come too late: they would already have travelled, on some sources over `http`.
- A list of safe names in the app cannot help, because the server chooses what it sends.
- What people change often has methods of its own and works: rights, models, presets, plugins, keys and schedules (D-53, D-56 to D-59).
- **When it opens again:** the server offers a method that returns named settings only, or `openhubd` reads them on the computer and passes on a fixed list, so that nothing else leaves it. The second is a candidate for M6, "Harness: settings". Either way the list holds names whose values cannot be a secret, and an unknown name is refused.

### D-118 First spike for the gateway: Blood is enough so far

2026-12-31. D-12 asks for proof before M5. A throwaway program outside the repository was run with Blood 0.0.25 on Linux. The evidence is `reports/wave1/GATEWAY-SPIKE.md` beside this repository.

| Part | Result |
| --- | --- |
| Child process with pipes, ending its whole group | Works |
| PTY | Works, but only through C, by `pkg/pty` of Blood |
| Loopback socket, WebSocket, refusal of a wrong `Host` or any `Origin`, clean stop | Works |
| Sealed handshake (Noise IK) | Works and matches a second program. Both are by the same author, and no published vectors were checked |
| macOS, a run of 24 h, a real agent, a phone | **Not tried** |

Nothing calls for the fallback to Rust. The design gate stays closed until the missing rows, the outgoing TLS connections and the open questions of [OGP-V1](plans/OGP-V1.md) are settled and the owner approves.

### D-119 Bodies with light: a mesh of our own

**Holds for the donut only since D-120. Characters are flat.**

2026-12-31. The owner wants bodies that look modelled, not lines and flat shapes. The toolkit has no gradient on a path, no 3D and no smoothing of triangles, but it paints triangles whose corners each have a tone. `core/ui/mesh.blood` builds bodies from them.

| Topic | Decision | Reason |
| --- | --- | --- |
| Who may use it | The donut (D-111) and the characters (D-108). Islands, tiles, buttons and icons stay flat | DESIGN §2 rule 2 stays the rule. Volume means "a thing", and there are only two |
| Light | One light for all, from above and the leading side. It turns with the direction of the text and does not move with a body | Two lights on one page look wrong |
| Tones | Worked out from the user's colour or from ink. No picture and no texture file | I-11, I-16 |
| Edges | A band of 0.5 dp that fades out, the token `FEATHER` | The toolkit does not smooth triangles |
| Dark mode | A thing gets a small pool of light under it, because a shadow cannot be seen on a dark island | It would float |
| Cost | A mesh is built only when something about it changes, and kept otherwise. **While it moves, it allocates**: an exception to PERFORMANCE §5, for these two bodies only | The toolkit takes a list of triangles for each frame |
| Without 3D | No engine, no shader of our own, no vendored change, no Java or C | I-3 to I-5, I-13, I-14 |

The time of a frame on a phone was **not measured**. If P-5 is missed because of it, the number of points is reduced first.

### D-120 The characters are the block "Eye tracker"

2026-12-31, on the owner's order: "exactly this one", and anything of our own only as a change of it. It replaces the look of the characters in D-108 and D-119, and the surface and the edge in D-109 and D-110. The donut keeps D-119. The design is "Eye tracker" by Bencho (MIT). Its measures are used; its code is not. Everything is Blood.

| Topic | Decision | Reason |
| --- | --- | --- |
| Body | Flat, in one colour: cube, pill, hexagon, ball, hexagon on its side. All five are outlines of the block. No light, shade, shadow, limb or thing beside it | Owner |
| Eyes | Slanted 9 × 15, dots 11 × 11, squares 12 × 12 of 100. Two points of one ball, 0.19 of its half to each side, turned by one yaw and pitch. The far one gets narrower and smaller; the pair leans by 64° · x · y. They are cut off where the body ends | The formulas of the block. Tests hold numbers that were worked out outside of Blood |
| Small sizes | Eyes are 1.45 times as large in a row and 1.12 times in a tile | The block has the same knob for a small mark |
| States | Only gaze, lids, size and lean of the same eyes, the lean and fading of the same body, and the speech bubble of the block. The bubble has a caret and no words | I-10: a figure has no thoughts. The word stands beside it |
| At work | It reads: four places on a line, one a second, then the next line. The toolkit moves the eyes between two steps, so nothing is built again. While it reads, the pair stands level, because a turned node costs a picture of its own. The clock runs only while such a figure is shown, and not with reduced motion | I-12 |
| Without a choice | Cube, pill or hexagon and one of three eyes, from the same hash as before. Ball and flat hexagon are only a choice | The hash stays; the lists got shorter, so faces change once with 0.0.15 |
| Surface | Gone, with dome, drop, tile and lenses. A stored one counts as never chosen; colour and name stay. The column stays in schema 8 and is written empty | They are not of the block |
| Edge | Only below 2:1 on what is behind it, a hairline of its own hue at 2:1. It was 3:1 | At 3:1 it was an outline and changed the design. Eyes have at least 3:1 on the body, and the word at least 4.5:1 |
| Appearance | The figure stands on a plain ground. A finger leads the eyes with the follow, reach, spring and blink of the block, and the body gives by 4% | It is the block |

Small differences: the body goes over with a spring instead of the curve of the block, so it starts up to 17% later and passes its mark by as much. The caret stands still. The bubble has a gap in the colour of the page, because it can have the colour of the body.

Not taken over: the lines that the block says when it is poked, and its glances and blinks without a reason. They would claim a mood, and cost frames while nothing happens.

### D-121 A step is a card with its controls in the corner

2026-12-31, on the owner's order: "Action node" by Bencho (MIT), without a visible difference, where it is useful in the chat. Rebuilt in Blood; no code of it is used.

| Topic | Decision | Reason |
| --- | --- | --- |
| Shape | Every size, the path along the outline, the hiding place, the order and the spring are those of the reference. `core/test/ui/action_node_tests.blood` compares 27 places with numbers worked out from its formulas in another language | Owner |
| Corners | Circular on this card, not a squircle | The controls ride along the circle of the corner |
| Where | One card for each group of steps in a conversation, for every harness | A step of an automation and a step of an agent are the same thing |
| Controls | Only what the source can do: show the steps, what a step wrote (failed first, then running, then the last), the session a step started, the picture a step made. Two to four of them | I-10. Nothing was added so that there is something to show |
| Only one thing to do | There are no controls, and the press of the card does it | A drawer with one thing in it is one press too many |
| Press instead of hover | A press brings them out and the next one puts them back. One card at a time has them out, and anything else that is done in the session puts them back | A phone has no hover |
| Room | The card keeps 54 dp free at its end always, and above it while it has controls | Nothing is covered, nothing moves when they come out. The reference keeps the same air |
| Requests | Unchanged. They are never a step card | I-8 |
| Hairline | In light mode card and controls have the hairline of an island. The reference has it as an option | White on `#FBFBFB` cannot be seen without it |
| Spring | 0.30 s, bounce 0.26, the closest to the whole path of the reference (at most 2.3% apart at 60 frames). It passes its mark by 3.2% instead of 5.1%. The same for the search field | The toolkit knows duration and bounce only |
| Type | The letter spacing of the product, not the −0.01 em of the block | DESIGN §4 |
| Not taken over | The growth to 1.12 under the pointer. Blood 0.0.25 has no pressed scale; the control dims to 85% like every other one. The coloured discs are neutral with the sign of the kind of the step | DESIGN §3, §7 |

**Exception to PERFORMANCE §5.** The controls start one after the other, and the toolkit's own transitions cannot wait. So four springs redraw the screen while they travel: 36 frames after a press, none before and none after.

### D-122 The liquid switch

2026-12-31, owner: the switch is "Liquid toggle" by Bencho (MIT), as a curved square. The code is our own and is Blood.

| Topic | Decision | Reason |
| --- | --- | --- |
| Shape | Track and drop are squircles. The one change of shape that the owner asked for | Owner |
| Size | 64 × 32 with a drop of 25: the 92 × 46 × 36 of the reference at 32/46 | It stands at the end of a row |
| Liquid | One drop. It gets longer with its speed and thinner by the same factor, so its area stays; 1.11 times as long in a full crossing. There is no goo filter: the current reference removed its own, because one body has nothing to merge with | Same as the reference |
| Crossing | Stiffness 170, damping 21.5, mass 0.9. A test compares each frame with that spring: never more than 3% of the way apart | Same as the reference |
| Colour | Off: `well` with 19% ink in the drop. On: the accent with `on_accent`. They go over in 420 ms | I-16 replaces the black of the reference |
| Edge | A hairline in `quiet` while it is off. The reference has it as an option | Without it a light track on a white island cannot be told from the island |
| Finger | Sideways the drop follows one to one, from where it is; the middle decides when it is let go. One that is taken on its way goes on from there. If the change waits for an answer, the drop goes back until the source says it is so. A tap turns it over. A finger that goes up or down scrolls | A phone. Unlike the reference the state changes on release and not in the middle of the push, because a change can go to a computer or ask a question. The colour does change in the middle |
| Swell | 1.035 while it is touched | A finger does not hover |
| TalkBack | The whole line stays the one target with its words and state | Unchanged |

### D-123 Search is one object

2026-12-31, on the owner's order: "Seek" by Bencho (MIT) without a visible difference, rebuilt in Blood. Geometry and behaviour are taken from it; the code is our own.

| Topic | Decision | Reason |
| --- | --- | --- |
| Shape | A circle of 48 with a lens of 20, 14 from its edge. It grows from its middle into the field; the lens keeps its distance. Fully round at every width, flat, no line | The reference. Nothing is swapped for something else |
| Width | The room of the column, 360 at most | 360 is the widest setting of the reference; its usual 240 leaves too little for a file name on a phone |
| Movement | Yields to 0.93, a beat of 90 ms, then opens and takes the keyboard. 0.30 s with bounce 0.26. The words come from 55% of the way on and slide 6. The lens goes from 1.5 to 1.8 until nothing was typed for 340 ms | The reference |
| Leaning | Up to 4.5 dp, only while a finger is on it | A phone has no pointer that hovers. The hover size 1.045 is absent for the same reason |
| Colour | `raised`, with the lens in ink and the hint in `quiet` | I-11 |
| Added | A cross that clears, once something is written. The lens of an open search that the source carries out can be pressed to search | A phone has no Escape key, and TalkBack needs a way without the Search key of the keyboard |
| Closing | Empty and without the keyboard it closes. Back closes it and forgets the search; in "Search sessions" Back leaves the screen, because there is nothing else on it | Escape and blur of the reference |
| Text field of the phone | Waits (`hold_ime`, `show_ime_while_held`) until its place lies inside the grown shape for the first time. Until then the drawn words move with the shape, and the keyboard already comes | It is placed by a rectangle and would float |

### D-124 What moves is not drawn again

2026-12-31, owner: the choice of the colour mode lags while it slides.

**Measured** on the build host, release build, one change of the mode: every one of its 19 frames drew the whole screen again and allocated (139 allocations, 37.7 KB a frame). The pill crossed in about 0.18 s with steps of up to 21.7 dp.
**Not proven:** that this is what the owner sees. A frame took about 0.2 ms on the host, which is short. D-33 found about 30 ms a frame for filled cards on the reference phone, cause unknown. If that holds in Settings, a slide of 0.18 s had about five frames. Nothing was measured on a phone.

| Topic | Decision | Reason |
| --- | --- | --- |
| Choice, small choice, filter | The toolkit moves the pill and fades the words. The app is drawn once, for the change itself | No work per frame that can be left out |
| Words | Each stands there twice: as it reads on the ground, below the pill, and as it reads on the pill, above it. The upper one shows while the pill is under it | A word cannot change its colour without a new draw |
| Time | The spring of the switch, 0.457 s, steps of up to 9.6 dp | More frames for the same way, also when each is slow |
| A new colour mode | Every colour changes in the first frame, that of the pill too. Only its place moves | Text cannot fade between two modes, so a slow change would be unreadable on the way |
| Every frame | Requests that wait are read in place, and only where they can be seen. They were copied in every frame on every screen | Found while measuring |
| Switch | It is drawn again while it moves, about 0.8 s. Its length depends on its speed, and the toolkit has no such movement | Recorded exception |

### D-125 Version 0.0.15

2026-12-31, owner: wave 3 goes into the next version.

| Topic | Decision | Reason |
| --- | --- | --- |
| Name | `0.0.15`, and `version_code` 2 | I-15. Android does not count a build with the same code as newer |
| From now on | Each new `0.0.1x` that leaves the build computer raises `version_code` by 1. It never goes back | An update installs over the old one and keeps the data |
| Release | None. `0.0.15` goes only to the owner's phone | D-18, ROADMAP §1 |
| Old records | Acceptance records, reports and earlier decisions keep `0.0.14` | They say what was tested then |
| Plan | [CORE-TIMELINE](plans/CORE-TIMELINE.md) holds the dates; ROADMAP keeps the conditions | One place for each |

### D-126 The Hub mark's tile keeps the body's curve

2026-12-31, owner: the small square's curve did not look right against the curved body around it; handle it in the design system. The owner picked the rounder tile variant (corner 3 of 7) shown in the comparison sheet.

| Topic | Decision | Reason |
| --- | --- | --- |
| Rule | The tile sits one gap inside the body's outer curve: `tile.corner = inner_radius(body.corner, gap) = 4 − 1 = 3` (was 2). The notch corner is one gap larger = 4 (was 3), equal to the body corner; tile, notch and body outer curve share the centre of the cut corner | Owner chose the rounder tile; the three curves are now one concentric family through `shape.inner_radius` instead of arbitrary radii |
| Turned tile | The travelling tile is 6 units wide at corner `tile.corner × 6/7` (`shape.scaled_corner`, 18/7 ≈ 2.57) so it keeps the same curvature share and still fits inside the 7-unit seat when turned | Rotation remains visible and the seat constraint of D-43 holds |
| Everywhere | `core/ui/shape.blood`, `hub_mark.blood`/`harness_mark.blood` through the shape, `assets/icons/mark.svg`, `assets/icons/hub.svg`, `Icon.Hub`, and the adaptive launcher foreground carry the same geometry | App mark, SVG, icon and launcher are one drawing |
| Tests | `core/test/design_tests.blood` checks `inner_radius`, notch = tile + gap, notch = body corner, and the scaled turning corner | A later edit cannot break the family relation |

### D-127 The ground is a triangle and not a box

2026-12-31. A first answer to D-33 in our own code. **D-33 stays open and M0 stays blocked until the phone has been measured.**

**Found.** The Vulkan renderer of Blood draws every box, triangle, image and line with one long fragment shader **[V]**. A box runs its whole main path; a triangle leaves after the clip. On 2026-12-30 the ground and the cards covered the screen about twice. The CSV files of those runs show 35.5 ms from submit to the end of the frame on the GPU, equal to the time between two frames, and at most 16.3 ms with the ground alone. So the GPU set the pace, and the cost followed the filled area, not the shape of a corner. That the long shader is the whole reason on this phone is **[I]**: GPU clock and memory were not measured.

| Topic | Decision | Reason |
| --- | --- | --- |
| Ground | `system.surface.ground`: one triangle that reaches past the far corner | It is the largest box. Drawn off screen with the shaders of Blood, every pixel is the same, dark and light, on three Vulkan drivers |
| Gain | Off screen on an Intel GPU, fastest of 200 frames: 3.4 → 2.7 ms for ground and cards. None on an NVIDIA card. **Unknown on the phone** | Said as measured. If the phone gains nothing, it is taken out again |
| Islands | Still boxes. The design does not change | A triangle needs the size of an island before it is laid out, and its edges differ by up to 3 of 255. Worth it only if the phone says so: variant 2 of the spike |
| Limit | `core/test/app/fill_tests.blood`: on every screen, boxes cover the display at most 1.25 times. The Hub had 2.1 and has 1.1 | A later full-screen box fails a test and not a phone |
| Upstream | A patch with a short shader for plain fills (3.4 → 1.9 ms off screen, equal pixels) and an issue are drafted, not sent. `vendor/` is unchanged | I-14 |
| Next | Spike S-6b: one APK, six variants, GPU timestamps. **Built, not run** | It tells which of these is right |

**Phone S-6b, 2027-01-01.** True 60 Hz (`hz=60.000004`) and 120 Hz (`hz=120.00001`): median GPU µs / missed % — 60 Hz: as-is 30,049/50.18, ground triangle 18,390/2.71, cards triangles 8,757/0.98, upstream patch 9,197/1.01, no cards 4,067/1.32; 120 Hz: 30,053/75.03, 18,417/57.56, 7,310/22.25, 7,658/7.17, 4,046/6.90. The ground triangle is a real gain and stays, but P-5 still misses; at 120 Hz even no cards misses 6.90% (interval 8.408 ms vs 8.333 ms, wait 4.96 ms). Full table and caveats: `docs/acceptance/2027-01-01-wave4-qa.md`; S-6/D-33 remains open.

**Corrected by D-132:** the missed % above are rounded gap by gap. By time, the product of today loses 19% of the refreshes at 60 Hz, not 2.71%.

### D-128 Small debts of wave 3

| Topic | Decision | Reason |
| --- | --- | --- |
| TalkBack at a step card | The card is read first, then its controls. While they travel the controls are drawn before the card, as until now; once all of them rest they are drawn after it. Same nodes, same places | The toolkit reads in the order of drawing. A traversal index sorts everything on the page and cannot say "right after this card". At rest no disc touches the card, so the picture is the same |
| Press at the corner of the card | At rest the 48 dp square of a control lies over the card instead of under it. With three controls the middle one takes about 9 × 9 dp of the corner square, of which the round corner shows only the inner tip | Follows from the order above |
| Frames that only move | They allocate nothing on the Hub, in Settings and in a conversation. Requests, the words of a colour and the keys of question fields are read where they are | PERFORMANCE §5. Ids of any script are compared without cutting inside a letter |
| Clock of the reading figure on the Hub | It runs only while the row of the figure is in view. One step that was already set may still come after it left | I-12 |
| Switch and controls of a step | Still draw the screen while they travel. The exceptions of D-121 and D-122 stay | Blood 0.0.25 has no delay for a transition, no scale along one axis, and nothing that follows a speed. Without them the movement would change |

Allocations in one frame, build host, development test build, sample data with three waiting requests, `std.perf.heap_allocs` around the whole event:

| Frame | Before | After |
| --- | --- | --- |
| Settings, the pill slides (34 frames each) | 26 | 0 |
| Hub, scrolling | 14 | 0 |
| Conversation, scrolling | 15 | 0 |
| Settings, the one frame that draws the change of mode | 134 | 108 |
| Switch on its way back (mean of 48 drawn frames) | 120 | 106 |

All 26 came from our code in `core/app/main.blood`; the toolkit allocated none. Time per frame was not measured, on the host or on a phone.

Limit: while a question field has the keyboard, or holds a typed answer or a reason, a frame still copies that text.

### D-129 How M0 is measured

`tools/measure/` measures P-1, P-3, P-5, P-7 and P-9. Frames are counted by a probe that exists only in a separate build. The product has no counter.

| Point | Choice | Reason |
| --- | --- | --- |
| Where frames are counted | In Blood's Android host, where a frame was accepted by `vkQueuePresentKHR` | Android's own counters are out of reach: Agent Phone opens neither `gfxinfo` nor SurfaceFlinger, and `gfxinfo` describes HWUI views, not a surface Blood presents itself |
| How it gets there | `tools/measure/build` copies the tree, patches the copy and writes the pin of the copy again | `vendor/blood` stays as it is (I-14); `debug`, `sample` and `release` never hold it; no Java and no bridge op was needed |
| Way out of the phone | One log line a second with numbers only, also when nothing was drawn | A line that does not move proves an idle second. A missing line is a hole and gives "not measured" |
| P-5 | (late + missed) / (frames + missed), as in S-6 | Results can be compared with D-33. It errs towards failing |
| P-3 | Android's input time to the return of the present call | The panel adds up to two refresh periods, which the report must say |
| P-9 | 6 MB is 6,000,000 bytes, for `release` and `sample` each | The stricter reading |
| No data | "not measured" with the reason, exit code 2 | I-10 |

**Limits.** The measured app is `sample` plus the probe, about 4 kB larger, not the release APK. The probe takes a lock and writes a record per event; its cost on the phone was not measured. If a new Blood moves the patched places, `tools/check guards` fails and the probe has to be fitted again.

**Not proven.** Nothing here has run on a phone. The parser was tested on made-up input, the probe's C code on the host, and the commands against a stand-in for Agent Phone.

### D-130 Mixed text carries its direction to every line

**Decision.** Text that can mix scripts from the right and from the left is drawn with `openhub.ui.bidi.text`. It adds unseen direction marks to what is drawn, so that a wrapped line keeps the order of its paragraph. `vendor/blood` stays as it is (I-14). This replaces "no text-order workaround" in D-35 for this one method, on the owner's order of 2026-12-31 to clear the blockers. **S-4 stays failed until rows 2, 3 and 7 have been seen on the phone.**

**Cause [V].** Blood breaks a paragraph itself (`pkg/ui/host/text.blood`, `emit_wrapped_line`) and sends each line as a run of its own. `pkg/ui/android/host/text_android.c` draws each run with `Canvas.drawText`, which takes the direction from the first strong letter of that string. `ui.Style.direction` never reaches the painter. The same steps in ICU give exactly the faults of D-34.

**Method.** The app cannot know where a line breaks, but it knows where one can start: behind a space, "/" or "?". Each such word begins with a mark of the paragraph's direction, and a run of the other direction is embedded again at each of its words. Within one line the extra marks change nothing.

| Point | Choice | Reason |
| --- | --- | --- |
| Isolates | Not enough | An isolate that is cut by a break loses its effect (D-34, row 3) |
| Breaking lines in our code | Not done | It would measure text twice and drift from the toolkit |
| Direction | First strong letter of each paragraph; code, commands and paths are fixed to the left | DESIGN §5, SECURITY §7 |
| Copy, send, search, TalkBack | The text without marks | I-8 |
| Hidden characters in a command | `reveal` runs first, so they are already visible. Text with embeddings of its own gets no marks | I-8 |
| Text of one script | Drawn as it is | No cost beyond a look at its characters |

**Cost.** On the development computer, per call: 0.1 µs for 104 bytes of Latin, 0.9 µs for 159 bytes of Persian, 3.2 µs for row 2, 25 µs for ten times row 2. Mixed text allocates each time its part of the screen is built; at rest nothing is built. Not measured on a phone.

**Stays as before.**

- A word wider than a whole line, which breaks at any letter: long hashes or file names at 200%.
- Links or words with "@", which break at more places, and numbers broken behind "/".
- Text with embeddings of its own, or with nested, open or mixed isolates.
- Text fields: caret and selection work on the text itself.

In a Persian paragraph a link now breaks only behind "/" or "?", which differs a little from Android.

**Not proven.** Nothing ran on a phone. That the marks have no width and draw nothing in Vazirmatn and the system monospace is inferred from their Unicode class. TalkBack was tested only as the label that is handed over.

**Phone, 2027-01-01.** In a QA sample build (dark/light, English/Persian, 100% and 200%) rows 2, 3 and 7 matched Android/ICU order: no boxes, no extra gaps, letters joined; row 3 with U+2066/U+2069 kept `~/Workspace/` intact, and the un-isolated row 2 showed Android's own neutral order (`/~`, `Workspace//~`); hidden-character approval showed `⟨U+202E⟩`, `⏎`, `⟨U+200B⟩` and Allow closed it. Input checks (caret, selection, IME) and copy/TalkBack remain open. Details: `docs/acceptance/2027-01-01-wave4-qa.md`.

### D-131 The Attention widget: one way to paint, measured by the phone

**Decision.** 2027-01-01, lead of wave 5, for #171. A widget is always painted by a headless run of Blood, whether the app is open or not. The app saves what the widget may know; the run reads it, has its words measured by Java in the real fonts, and hands over display lists, which Java rasterises. Built and tested on the host. **It has not run on a phone.** Payloads: ARCHITECTURE §5.7.

| Question | Choice | Why |
| --- | --- | --- |
| Who paints while the app is open | The same headless run | One picture and one path to test. The view and the run share only the database |
| Where the facts come from | One row of `meta`, `surface.attention`, written by the app: names of sources, titles and states of at most 12 sessions, counts, times | Reading `sessions` would make a second set of rules for what needs the user. It holds no command, address or secret (I-9) |
| When it is saved | When the app is left, before its sources are let go; again when something still arrives in the seconds after; and at once when a source is removed | Nobody sees a widget behind the app, so no timer is needed (I-12). After the pause sources look lost, and that would be said of a connection that was fine |
| Real text widths | `widget.measure`: Blood lays out, writes down each text whose width it does not know, asks Java for all of them at once, and lays out again until none is missing | Without a window Blood uses a fixed guess (D-37). Java measures with the paint it draws with. A table of widths in Blood would be a second copy of Vazirmatn, and wrong where letters join |
| Time | The time at which it was true, never "5 minutes ago" | A picture cannot grow older |
| "Nothing needs you" | Only when every source was live and the facts are at most 30 minutes old at the time of painting; else "Not up to date" | I-10, as on the Hub |
| System mode | Two pictures, from Android 12. Before that the picture of the phone's appearance at the last painting | RemoteViews can switch between two images only since API 31 |
| Press | Every place holds `openhub://open` or the same with a source and a session. Blood reads it strictly and only goes there | I-8. Any app can start the activity, so the text is a wish and not an order |
| Something fails | No picture is sent, and the launcher keeps the one it has | The old one says its time |
| The receiver | Not exported. The system sends its broadcasts | Smaller than what SECURITY §10 allowed |
| A release over a sample build | The run leaves out sources whose adapter it does not have | Made-up facts must not outlive the samples (D-26) |

**Limits.**

- While the app is closed nothing new is heard, so the widget does not change until M3 brings the link and the refresh job. "Nothing needs you" then stays with its time, also after 30 minutes, because nothing paints it again.
- It shows titles of sessions on the home screen. A setting that hides them belongs with the app lock (M3).
- The font scale is a factor. Android 14 grows large letters less; that curve is not used, so large letters are at most larger than elsewhere.
- From Android 16 on, as far as we know, the user can also put home screen widgets on the lock screen unless the widget refuses it. The attribute that refuses is not in the pinned SDK 35, so titles could be read there (**[U]**). It is set with the next SDK.
- Another time zone, and before Android 12 another appearance in System mode, reach the widget at its next painting.
- **P-13 is at risk.** S-2 took 129 ms at the median from a killed app, before any measuring or painting (D-37). The budget stays; it is a gate of M3.
- Two threads of Blood, that of the view and that of the widget, are only covered by the clean batch of S-2; S-3 owns the question.

**Upstream need.** Blood without a window should measure text with the platform's fonts (`text_metrics` with handle 0). Then `widget.measure` can go.

**Phone, 2027-01-01.** Partial real-launcher run on Xiaomi 2209116AG: added through MIUI's widget picker; fresh install unknown state; sample needs-you dark/light with count, time, Sample-data badge and rows; head opens Hub; row opens its session and Back returns Hub; Persian mirrored with Persian digits/date/badge; release over sample repainted to clean empty state; no crash. Remaining checklist items (calm/stale, System/accent, resize, 200%, TalkBack, P-13, S-3) open. Details: `docs/acceptance/2027-01-01-wave5-qa.md`.

### D-132 What is left at 120 Hz: the GPU waits between frames

2027-01-01. Read from the code, from the phone runs of S-6 and S-6b counted again, and from tests on the host. **Nothing here has run on the phone. D-33 stays open, M0 stays blocked, no gate changes.**

**S-6b counted too well.** It rounded each gap between frames to whole refreshes, so a steady 20.3 ms at 60 Hz counted as on time. By time over the whole run:

| Refreshes without a new frame | 60 Hz, as reported | 60 Hz, by time | 120 Hz, as reported | 120 Hz, by time |
| --- | ---: | ---: | ---: | ---: |
| As it was | 50.18% | 49.1% | 75.03% | 74.5% |
| **Ground as a triangle, the product (D-127)** | **2.71%** | **19.2%** | 57.56% | 59.6% |
| Ground and cards as triangles | 0.98% | 0.4% | 22.25% | 24.7% |
| Short shader (upstream patch) | 1.01% | 0.7% | **7.17%** | **14.4%** |
| Ground as a triangle, no cards | 1.32% | 1.2% | 6.90% | 5.0% |
| Box ground, no cards | 0.39% | 0.3% | 49.63% | 41.5% |

P-5 in `tools/measure` takes its gaps from vsync to vsync and does not have this fault.

**Cause of the floor for heavy frames [V in the code, [I] for its size on the phone].** Blood has two fences for three images. The image of a frame was last used three frames ago, but its fence has moved on and belongs to the frame just before. So the CPU waits until the GPU has finished, and only then hands over the next frame; the GPU has nothing to do in between. In every S-6b row where the GPU sets the pace, a frame lasts its GPU time plus 1.6 to 2.5 ms. A test with Blood's own code and stubs shows the wait with 3 images and not with 2 or 4.

**The 5% without cards are not explained.** S-6b also counted the finger, the pauses between flings and one gap of 98 ms. How much is left without them only S-6c can say.

| Topic | Decision | Reason |
| --- | --- | --- |
| Product | No change | Image count, present mode and fences are fixed inside Blood's host. Its Java already asks for the peak rate, a hint session and a high thread priority. No setting of ours reaches the wait (I-14) |
| Upstream | Three patches in order: short shader; no wait for the frame before; an opaque ground as the clear colour. Drafted with tests, not posted | The first alone is not enough for 120 Hz: 7.7 ms on the GPU plus the gap is 9.2 ms. Pixels of the third are equal on three host drivers, for all 256 greys |
| Spike S-6c | One APK, twelve ways, each patch by itself and together, other image count and present mode, real times of the display. Counts only running flings. **Built, not run** | Says whether the patches are enough and whether there is a floor beyond the GPU |
| Cards as triangles in our code | Not built | They would bring 60 Hz within reach now (8.8 ms instead of 18.4), but edges differ by up to 3 of 255. That is a change of the drawing, so the owner decides (D-05) |
| Carrying the patches ourselves | Not done | It needs a change of I-14, which only the owner can make |

**Phone S-6c, 2027-01-01.** Xiaomi 2209116AG, 120 Hz (`hz=120.00001`) and 60 Hz (`hz=60.000004`), 3 valid runs, battery 100% on cable, 43.0–43.9 °C, thermal 0, rate_changes 0. At 120 Hz (`lost% / shown_lost% / over%`; GPU median µs): a product 59.35 / 59.43 / 78.24 (18,420, wait_image 15,687); b patch 2 only 58.08 / 58.11 / 79.34 (18,483, wait_image 0); c patch 1 10.84 / 11.02 / 34.15 (7,659); d patches 1+2 **0.50 / 0.64 / 6.41** (7,663, wait_image 0); e patches 1+2+3 **0.85 / 1.41 / 6.69** (6,249, cleared_pct 100); h no cards 0.57 / 1.19 / 4.93 (4,040); i no cards + patch 2 0.29 / 0.50 / 1.14 (4,043); l mailbox shown_lost 4.49. At 60 Hz: a 21.35 / 34.38; c/d/e all 0 lost / 0 over (c GPU 9,189; e GPU 6,394). So patch 2 removes the wait-image floor, patches 1+2 cut lost refreshes from 59% to 0.5%, patch 3 works on the phone and cuts GPU time, but strict P-5 `over%` at 120 Hz remains 6.4–6.7% (and 1.14% no cards) — a residual to name in the upstream issue. Details: `docs/acceptance/2027-01-01-wave6-qa.md`; S-6/D-33 remains open.

### D-133 P-13 is measured from the broadcast to the last `updateAppWidget`

2027-01-01. Built and tested on the host. **Not run on a phone, so there is no P-13 number yet.**

| Topic | Decision | Reason |
| --- | --- | --- |
| Tool | `tools/measure/widget`, in the build of `tools/measure/build`. The product has neither clock nor trigger | As D-129 |
| Trigger | A small screen of that build, in a process of its own, sends the widget the same explicit broadcast as Android's widget service | Neither the shell nor Agent Phone may send `APPWIDGET_UPDATE` |
| What counts | From just before the broadcast is sent; so Android's queue and the start of the process count. What the launcher does with the picture does not | It is what we cause and can measure |
| Judged | The median of 20 from a killed app, and of 20 with the app open; each at most 100 ms | P-1 and P-3 use the median too |
| Killed | A plain end of the process, and a new process each time. Not a force stop | After a force stop no widget is updated |
| No GPU context | A killed app holds no open file of the GPU driver after painting, while the trigger finds one in its own process | A zero alone could be a search that fails |
| Anything missing, doubled, damaged or mixed | "Not measured" | As D-129 |

**Risk.** In S-2 about 115 of 129 ms passed before our code was entered. If the phone confirms that, faster painting cannot bring a killed app to 100 ms. The parts the tool prints will say so; then the owner decides.

**Phone, 2027-01-01 (provisional: on cable, warm).** 20 runs each with `needs_you` probe and the Attention widget placed: app open **32.2 ms** median (p95 47.2, worst 50.1) → within target; killed app **402.3 ms** median (p95 507.3, worst 539.5) → OVER 100 ms, no GPU files (0). Killed parts median: to_process 37.7, to_receiver 155.1, load 4.9, blood 6.4, data 16.5, text 128.5, paint 33.5, update 3.6 ms. P-13 is an M3 gate; the cold-start number is dominated by Android process start/receiver and font loading/measuring. Report: `reports/wave6/measure-phone/*widget.json`, summary `docs/acceptance/2027-01-01-wave6-qa.md` §2.

### D-134 The widget's run beside the view

2027-01-01. The view and the headless run of the widget (D-131) can run Blood at the same time. Read from the code: each has its own thread and its own state in Blood, the run reaches neither window, fonts nor GPU, and one run at a time is let in. On the host, with the real library, bridge and Java of the app and a stand-in for the database: 277,822 runs beside 60,000 frames, none wrong. **Open on the phone:** spike S-3w, which does the same while a list scrolls.

Spike S-3 does not answer this. It asks whether the hub may live on a thread of its own, and waits for S-6 (b).

Phone, 2027-01-01 (`docs/acceptance/2027-01-01-wave7-qa.md`): no wrong run. The median `over%` of the list went from 45.4 to 51.1 with a widget run every 100 ms, but the five runs without the widget reach from 36.9 to 56.6 and cover all five with it (49.0 to 53.2), and order and heat were not controlled. So no cost is shown. The app never repaints so often. The thread `widget` keeps its normal priority: the view already has a much higher one, and P-13 is over its budget from a killed app, which a lower priority could only make worse.

Found on the way: the selection in a hidden field counted the bytes of the real text and not of its dots. Fixed, with a test.

### D-135 Cards stay boxes; no triangle cards

2027-01-01, decided by Claude under the owner's delegation of the open wave 6 questions, after S-6c. **Not planned.** Cards keep their approved rounded boxes (D-05); #178 is closed as not planned.

| Evidence | 60 Hz over% | 120 Hz over% |
| --- | ---: | ---: |
| S-6c f: triangle cards, Blood as-is | 2.13 | 69.54 |
| S-6c j: triangle cards, ground given to the window | 1.85 | 45.07 (translucent 37.32) |
| S-6c g: triangle cards + patch 2 | 0.43 | 33.78 |
| S-6c d: box cards + patches 1+2 | 0.00 | 6.41 |

Triangle cards fail strict P-5 at both rates without patches and are still worse than box cards with patches 1+2 at 120 Hz. Changing edges (up to 3 of 255) for a path that would later be removed is not accepted. The D-127 triangle ground stays. Reopen only if both upstream and D-136 fail.

### D-136 Carrying Blood patches 1 and 2 (amends I-14)

2027-01-01, decided by Claude under the owner's delegation. **Build the mechanism on a branch now; merge only if no usable upstream fix exists by 22 January (CORE-TIMELINE §7) and the product measurement shows the gain.** One patch series, no fork, no features.

| Topic | Decision |
| --- | --- |
| New I-14 | Vendored trees are byte-identical to their pinned commit and never edited in place. A build may apply patches listed in `tools/toolchain.toml` to its staged copy, only with a decision record and an upstream issue link. Each patch is removed when the pin contains its fix. |
| Which patches | Only upstream patches 1 (short shader for plain fills) and 2 (do not wait for the frame before). Patch 3 (clear-colour ground) is offered upstream but not carried: it acts only when the first quad is an opaque box ground, while our ground is a triangle (D-127), so it would do nothing in the product. |
| Location | `vendor/patches/blood/`, never `vendor/blood` in place. `vendor/blood`, `UPSTREAM-COMMIT` and `tree_sha256` stay the clean pin. Upstream issue: https://github.com/anomalyco/blood/issues/14387 (D-137). |
| Pins | `tools/toolchain.toml`: order, SHA-256, upstream issue URL and decision number of each patch, plus the hash of the patched tree. |
| Build | Verify the clean tree, copy it to the staged build, apply with no fuzz, then verify the patched hash. `tools/build` must compile Blood and the Android C host, shaders and Java from the staged patched copy. `tools/check` and `tools/measure/build` use the same patched tree. |
| Guard | Fail on an unlisted, missing, changed or reordered patch, a missing issue link, or any path outside `pkg/ui/android/host/` (or the paths the decision lists); each case has a self-test. |
| Files | `0001-android-vulkan-short-shader-for-plain-fills.patch` and `0002-android-vulkan-do-not-wait-for-the-frame-before.patch`, byte for byte as offered upstream. The guard accepts only files that a decision record names, so a third patch needs its own record. Their part for `vulkan_android_test.c` is left out: upstream's tests are not vendored. |
| State | Built on branch `team/blood-patches`. The wait for 22 January was lifted by D-139. Patches 3 to 6: D-140 to D-142 |
| Limits | No product code workaround may duplicate the patch; no vendored fork; upstream licence notices stay; a new patch needs a new decision. The upstream issue (D-137) is linked in #22. |

**Phone P-5 of the product, 2027-01-01 (provisional: cable, 42.8–44.2 °C).** `team/blood-patches` vs main probe, `session_1000`, 3 runs each: at 60 Hz unpatched `over%` 45.7–55.4 (missed 6.9–8.4%) → patched **20.5–27.3%** (missed 1.6–2.5%); at 120 Hz unpatched 99.8–100% (missed 53.8–54.3%) → patched **98.7–99.2%** (missed 32.9–34.4%). The gain is real at both rates, but P-5 (≤1%) still fails by a wide margin at both; at 120 Hz the product needs ~13 ms work/frame against 8.33 ms. The branch stays unmerged until the 22 Jan upstream condition and a passing/understood P-5; logs were not saved for the late-frame split. Details: `docs/acceptance/2027-01-01-wave7-qa.md`. Fixes #184–#186 (`fix/small`) were cherry-picked to `main` as `65c3dd0`.

### D-137 Post the Blood upstream issue now

2027-01-01, decided by Claude under the owner's delegation. **Authorized now**, after the corrections below; one issue, no pull request, posted from the owner's GitHub account by the lead agent; send the owner the link.

Corrections before posting: remove the "DRAFT, not posted" banner; section 3 must say patch 3 ran on the Adreno in S-6c (`cleared_pct` 100, GPU 7.66 → 6.25 ms) while D-127's triangle ground means it does not act in the product; state that way a has triangle ground and way d box ground so 59.35 → 0.50 is not patch-only, and c → d (10.84 → 0.50) isolates patch 2; add the open question about the residual strict `over%` 6.4–6.7% at 120 Hz and the 1.14% no-cards floor; define `over%`; attach the three patches and the 120 Hz CSV (via a gist if the tracker accepts no files); search upstream duplicates; check for private paths or names. Leave the `Editor.declare` suspicion out until confirmed. **Posted:** https://github.com/anomalyco/blood/issues/14387 (with gist https://gist.github.com/aturzone/30b482306db95164f4b7ffa1153e6538).

### D-138 A long transcript lays out only the rows near the screen

2027-01-01, wave 8, #22. Within D-05 and D-127: nothing looks different.

**Found.** The transcript built every message. `session_1000` was a tree of 5,888 nodes with about 30 things on the screen. Blood walks the whole tree in every frame, also when only the scroll offset changes: 1,388 µs for each frame on the build host, against 57 µs with few nodes.

| Topic | Decision |
| --- | --- |
| Rule | Rows further than `TALK_AHEAD` from the screen are left out. One gap of exactly their measured height stands for them, above and below |
| Heights | Never guessed. A row is drawn until it was laid out once. Its height holds while its content, what is unfolded in it, the width, the text sizes and the language stay the same |
| Always drawn | Running steps and images: their height can change by itself |
| Not `v.list` | It needs the height of rows it has not seen, or moves the page when a guess was wrong; and the transcript shares its scroll area with the parts around it. AGENTS §5 asks for a virtual list with stable keys, and this is one |
| Opening | The first frame of a session still lays out everything once, to measure it |
| Probe | The measurement copy records start, Blood and hand-over for each frame. The formula and the gate of P-5 are unchanged |

**Not shown yet.** All numbers are from the build host. How much P-5 gains on the phone is open, with and without the patches of D-136. TalkBack sees only the rows that are laid out; that it moves on smoothly past them needs the phone too.

**Phone P-5, 2027-01-01 (provisional: cable, 43.5 °C; fixed #183 probe; three runs each).** After D-138 vs before (wave 7): 60 Hz unpatched over 45.7–55.4 → 10.8–12.9%; 60 Hz + patches 1+2 over 20.5–27.3 → **0.00–0.36% (P-5 PASS at 60 Hz with patches, missed 0%)**; 120 Hz unpatched 99.8–100 → 69.8–71.9%; 120 Hz + patches 98.7–99.2 → **51.3–52.1% over / 26.0–26.3% missed**. At 120 Hz + patches the split shows 409–422 late starts and 409–417 `late_behind` of 412–425 late frames, own work only 1–3 frames; work median ~7.0 ms (<8.33 ms period) and wait ~8.1 ms; interval median 8.35 ms. So D-138 removes the product's own cost; 60 Hz now needs the patches; 120 Hz still fails because frames start behind the previous frame's present/display (`late_behind`), matching the upstream residual question. **Corrected by D-140:** the GPU needs longer than a refresh, and the frames start late because of that. Formula/gate unchanged; patches branch stays unmerged until D-136 conditions. Details: `docs/acceptance/2027-01-01-wave8-qa.md`.

### D-139 Owner: improve Blood and use it now

2027-01-01, owner's direction: because we have Blood and can make changes to it, apply fixes during development and use the improved Blood; fix the issues encountered; performance and quality are important.

| Topic | Decision |
| --- | --- |
| Timing | The 22 January wait of D-136 is lifted for bringing the tested staged patches into `main` and extending them. The product may use the improved Blood now. |
| Form | Keep the D-136 staged-patch mechanism and I-14: `vendor/blood` stays the clean upstream pin, patches live in `vendor/patches/blood/`, are listed with order/hash/issue/decision in `tools/toolchain.toml`, are verified by guards, and are built into every build. New Blood fixes get a patch file and a decision record (D-140+); keep the upstream issue informed. |
| Priorities | (1) Make 120 Hz P-5 pass without lowering gates/formulas: remaining late starts behind `present()`/display must be fixed in Blood's Android host/renderer (patch series), while keeping visuals identical. (2) Keep the 60 Hz P-5 pass with patches 1+2 and D-138 windowing. (3) Fix quality/performance issues found (e.g. widget thread contention, other long lists not windowed where safely testable). |
| Evidence | Every Blood change keeps upstream tests (with sanitizers where available) and our checks green; phone results remain explicitly provisional/owner-accepted separately. |

### D-140 The ground costs no fragments (patches 3 and 4)

2027-01-01, wave 9, under D-139. Upstream issue: https://github.com/anomalyco/blood/issues/14387.

**Found: the GPU is too slow for 120 Hz, and that is why the host waits.** Waves 7 and 8 read the late starts as blocking in `present()`. The blocking is the effect. With D-138 and patches 1 and 2, the time from one hand-over to the next is about 10.8 ms (median; 9.8–12.5 for the middle half) against 8.33, in almost every frame, whatever the phase to the vsync, and it follows the content. The costs that S-6c measured (short shader 2.04 ns for a pixel, long shader 8.10, ground triangle 1.7 ms) predict about 10.0 ms for the product's real frames. So the fix is fewer and cheaper pixels, not another wait.

| Topic | Decision |
| --- | --- |
| Patches | `0003-android-vulkan-opaque-ground-as-clear-colour.patch`, byte for byte as offered upstream: a full, opaque, plain box at the bottom becomes the clear colour. `0004-android-vulkan-triangle-ground-as-clear-colour.patch`: the same for the triangle of D-127, which is what our product draws |
| When not | Cards, a clip, a quad below it, more than one colour, an edge inside a corner pixel, or the encoded colour mode: then it is drawn as before |
| D-127 | Stays. With the patches a box would do too, but the triangle is correct without them |
| D-136 | Said patch 3 is not carried because it would do nothing for us. It is the base of patch 4, so it is carried now |

Expected on the phone from the numbers of S-6c: about 1.7 ms less in every frame. **Not measured there.**

### D-141 The inside of a large card is not blended (patch 5)

2027-01-01, wave 9, under D-139. Upstream issue: https://github.com/anomalyco/blood/issues/14387.

Patch 1 gave plain fills a short shader, but the product's cards have a border, and one border sends the whole card through the long shader.

| Topic | Decision |
| --- | --- |
| Patch | `0005-android-vulkan-inside-of-large-quads-without-blending.patch`: a large opaque quad is drawn as its four edge strips, with the shader it always had, and its inside, with a shader that only writes the colour, without blending |
| Same pixels | The inside is taken only where the long shader gives exactly the fill colour: behind border, corners and inner edges, with a margin. Nothing moves to another shader at an edge. That is why this is allowed where the triangle cards of D-135 were not |
| Limits | From 16,384 pixels of inside, at most 32 in a frame, none in a frame with card markers |
| Tried and dropped | Borders in the short shader: one pixel in 21 frames differed on one driver |

Together with D-140 the same model expects a median of about 5.5 ms of GPU time for a scrolled frame instead of 10. It prices text like a short shader, which is a guess. **Not measured on the phone.**

### D-142 A full display queue may drain (patch 6)

2027-01-01, wave 9, under D-139. Upstream issue: https://github.com/anomalyco/blood/issues/14387.

**Found.** After one missed refresh the view starts the next frame at once for the vsync it missed. So the queue of the display stays one buffer deeper, every later frame blocks on it and starts late, and this lasts for 10 to 150 frames although each frame is fast enough. In the 120 Hz log of S-6c almost all late frames of the product-like ways are of this kind (way d 80 of 84, e 78 of 83, h 59 of 62).

| Topic | Decision |
| --- | --- |
| Patch | `0006-android-view-let-a-full-display-queue-drain.patch`: after two starts in a row that are more than 2/3 of a refresh late, each after a frame that waited more than 1/5 of one, `BloodView` leaves one vsync out. At most once in 250 ms |
| What is seen | The display still has a frame to show for that refresh; the content moves by two steps once |
| P-5 | A vsync left out counts as `missed`, as the formula says. Formula and gate are unchanged |
| Guard | Patches may now also change `pkg/ui/android/java/org/bloodlang/ui/`. Tests of upstream in `pkg/ui/android/tests/` are left out like its C tests |

Scored offline on the recorded frames of S-6c at 120 Hz, as if every right skip healed the queue: way d 6.4 → 2.5%, e 6.7 → 3.1%, h 4.9 → 1.5%, k 4.1 → 1.6%, i 1.1 → 1.1%. At 60 Hz the rule hardly ever acts on frames that fit. **This does not show that P-5 passes at 120 Hz; only the phone can.**

**Phone P-5, 2027-01-01 (provisional: cable, 43.5 °C; fixed #183 probe; `session_1000`; logs saved):** at **60 Hz** patches 1+2 over 0.00% and patches 1–6 over 0.48% (one run each so far), both pause P-5 (missed 0%). At **120 Hz** patches 1+2: 52.65 / 57.75% over (?missed 26.48 / 26.30); patches 1–5: 8.81 / 8.96% over (missed 2.37 / 1.94); patches 1–6: 7.49 / 14.84% over (missed 1.89 / 2.81). So D-140/D-141 cut 120 Hz from ~52–58% to ~9%, a real gain, and patch 6's extra gain is small and confounded by heat/order; P-5 at 120 Hz **still fails** (gate ≤1%). Work median 3.7–5.3 ms, p95 8.5–10.8 ms; wait median 3.1–4.2 ms, p95 7.0 ms; GPU remains occasionally slower than 8.33 ms and the remaining tail is text/remaining long shader plus present queue. Details: `docs/acceptance/2027-01-01-wave9-qa.md`. **Corrected by D-143:** most of these waits are probably for an image that the display still shows, not for a slow GPU.

**Wave 11 phone note (2027-01-01).** The first wave 11 `patches1-8` phone runs raised `missed_vsyncs` from the wave 10 patches 1–7 range of 31–43 to 75–76 at 120 Hz, and failed 60 Hz at 3.54% over with 29 missed (late 0) where patches 1–7 passed at 0.12–0.48%. Patch 6's `FrameBacklog.skip` was not the cause: in the saved logs it matched at most 0–2 of the 75 missed frames; the misses are mostly single omitted refreshes (2.0-period gaps) during the drags. The fix is in patch 8 (D-145); patch 6 is unchanged and its rule stays. A wave 11 probe with the skip rule disabled (`reports/wave11/measure/…-patches1-8-fix3-noskip.apk`, and its earlier fix2 counterpart kept in `measure/`) was built to compare on the phone; it is a diagnostic variant, not a change to the series. The `fix4` probe leaves patch 6 unchanged. Candidate gaps stayed 0–6 across all four rounds and 0 in every 60 Hz log.

### D-143 A fourth image, so that the GPU need not wait for the display (patch 7)

2027-01-01, wave 10, under D-139. Upstream issue: https://github.com/anomalyco/blood/issues/14387.

**The most likely cause, from the recordings of the phone.** With patches 1–5 or 1–6 at 120 Hz, 58 to 67% of the scrolled frames wait for more than 1.5 ms, mostly 4.5 to 7 ms, although free ones are done 4 to 5 ms after their vsync. S-6c recorded the GPU and each wait by itself:

- `vkQueuePresentKHR` of this phone hardly ever returns before the GPU is done with the frame before, with 3 images and with 4: in 0 to 5.5% of the frames of the ways with patch 2 or 4 images. The two clocks are matched by an estimate.
- With a light picture and 3 images (way i) the GPU begins 3.7 ms after it got the work and stands still for 4.3 ms before. It waits for the display to let go of the image. With 4 images (way l, which also uses mailbox) it begins after 0.4 ms.

So with 3 images a frame waits for the display by way of the GPU, and the next one starts late. In the logs of wave 9 one vsync without a new frame usually ends it. Those logs have no GPU times, so that their waits are of this kind is inferred; `images`, `held` and `present_us` of the new probe test it.

| Topic | Decision |
| --- | --- |
| Patch | `0007-android-vulkan-one-image-more-than-the-driver-needs.patch`: `vk_pick_image_count` asks for `minImageCount` + 1, at least 3, and never more than the surface allows. On the reference phone 4 instead of 3. One function; its tests of upstream say the new numbers |
| Already seen on the phone | 4 images in FIFO are way k of S-6c, with the heavier picture of then: `over` 4.08% against 6.41% with 3 images (way d), refreshes lost on the display 0.71 against 0.64%, the same 31 ms from vsync to display. One run each. There the GPU had no time to spare, and the waits stayed |
| Pixels | No shader, blend state or drawing order changes |
| Cost | One more full image: 1080 × 2400 × 4 bytes, 10.4 MB of graphics memory on the reference phone. It counts for P-8. Several slow frames in one fling can leave the display one refresh further behind than before |
| Patch 6 | Stays. Its rule acted 3 and 6 times in the two runs of wave 9, and the queue was free afterwards 0 times in the first and 5 in the second. A build without it is ready to compare |
| Mailbox | Not taken. Way l has 0.21% in P-5, because frames that the display never shows count as shown: it lost 4.49% of the refreshes on the display |

**Not enough for P-5 at 120 Hz.** A replay of the recorded frames gives back the four results of wave 9 within 0.3 points. The same replay without any waiting gives the best that this patch can do:

| Run of wave 9 | Measured | Replay | Without waiting | And without the rests at the end of a fling |
| --- | ---: | ---: | ---: | ---: |
| Patches 1–5, run 1 | 8.81% | 8.94% | 4.50% | 3.68% |
| Patches 1–5, run 2 | 8.96% | 9.02% | 4.30% | 3.25% |
| Patches 1–6, run 1 | 7.49% | 7.73% | 3.41% | 2.64% |
| Patches 1–6, run 2 | 14.84% | 14.96% | 6.47% | 5.67% |

What remains then:

- **Single slow frames.** Making a frame takes more than 3 ms of processor time in 50 to 94 of about 1,600 frames, mostly where rows enter the window of D-138, and in 26 to 42 the thread does not get a processor for more than 2 ms.
- **Starting late**: 1.65 ms from the vsync to Blood in a free frame, over two threads, and 1.0 ms from a late frame to the next.
- **The rests at the end of a fling**, 13 to 18 `missed` in a run. At 120 Hz the curve of Android moves less than a pixel in a refresh there, so the picture rests for one or two refreshes and then moves once more. Taking the last pixels one a refresh removes them, but it changes the motion, and D-139 asks for the same visuals. So it is **not** in the series: `reports/wave10/patches/optional/` has it, tested, for the owner to decide.

So 1% at 120 Hz on a warm phone is **not** in reach of the patches so far, and of no change that wave 10 could prove on a host.

The probe of `tools/measure/build` now also records, for each frame, the processor time in Vulkan, each wait by itself, the time without a processor, when the main thread began, and the number of images (PERFORMANCE §7). **Not run on a phone.**

**Phone P-5, 2027-01-01 (provisional: cable, 43.5 °C warm; new probe; `session_1000`; logs saved):** at **120 Hz** patches 1–6 (3 images) over 13.89, 14.32% (missed 3.17, 2.83; `held` 1059, 1112; `display_us` median ~2.6–3.0 ms p95 ~5.3 ms; wait median 4.1–4.3 ms); **patches 1–7 (4 images)** over **8.75, 8.79, 11.11%** (missed 2.01, 1.95, 2.08; `held` 118, 109, 173; `display_us` median 95 µs p95 174–455 µs; wait median 0.33–0.46 ms p95 ~2.0–3.6 ms; work median 3.8–4.0 ms p95 9.3–10.3 ms; start median 1.9–2.0 ms p95 5.1–5.8 ms; blood p95 3.8–4.1 ms; host p95 1.3–1.4 ms; main p95 3.2–4.5 ms; ready p95 1.9–2.1 ms; late_own 14–20, late_start 94–128, late_behind 48–82). Patches 1–5+7 (no patch 6) 8.11% (one run, held 117). **60 Hz patches 1–7: 0.12% (pass, missed 0).** So patch 7 removes the display/image wait (`held` ~90% lower) and cuts 120 Hz from ~14% to ~9%, but P-5 still far fails ≤1%; remaining tail is CPU/work and frame start (main thread ~1 ms + ready ~2 ms), not display/GPU wait. Optional patch 8 run: 9.82% (one run, not separated). Details: `docs/acceptance/2027-01-01-wave10-qa.md`.

### D-145 Frames start on the render thread's own Choreographer (patch 8)

2027-01-01, wave 11, under D-139. Upstream issue: https://github.com/anomalyco/blood/issues/14387. **Built and proved on the host
after three phone rounds; `fix4` not run on a phone; P-5 at 120 Hz remains open.**

**Found.** The wave 10 phone logs (`reports/wave10/phone/`, new probe) separate the parts of every scrolled frame. With patches
1–7 at 120 Hz, `start` (vsync to Blood) was 1.90–2.00 ms at the median and 5.1–5.8 ms at p95; `main_us` (vsync to the main thread
calling `drawFrame`) was 1.05–1.08 ms median and 3.2–4.5 ms p95, and the Handler hop to the render thread added another ~0.6 ms.
`late_start` (94–128 of ~1,610 frames) was much larger than `late_own` (14–20). The main thread's Choreographer callback, its
work and the `Handler` hop were on the start of every frame, while the render thread owns the Blood VM, the Vulkan surface and the
frame itself.

| Topic | Decision |
| --- | --- |
| Patch | `0008-android-view-start-frames-on-the-render-thread.patch`: `BloodView` creates a `Choreographer` on its `BloodView` render thread (`HandlerThread`) and arms normal frames there. The vsync callback runs on the render thread, which runs the tick and schedules the next frame without waking the main thread first |
| State | `pending`, `scheduled`, `inFlight`, the `FrameBacklog`, wake timers and the request counter are owned by the render thread. A request from the main thread bumps a counter and posts a task, so a vsync at the same boundary still sees it. `scheduleWakeOnWorker` and `delayedWake` run on the render thread. `dispatch` no longer hops through `main` to request a frame |
| Main thread | Keeps the Activity/View lifecycle, touch/key collection, editor sync, rate voting, accessibility updates and the IME `WindowInsetsAnimation` callbacks. After a frame is presented, the render thread posts one runnable for that UI work; the next frame no longer waits for it |
| Input order | Coalesced touch moves still stay on the main thread. If one is waiting when a vsync arrives, the render thread lets the main thread flush it (`flushMove`) and only then starts the tick, preserving the old `flushMove` → `handleTouch` → tick order. `dispatch` and `handleTouch` run on the render thread as before |
| IME | Frames while an IME animation or IME step is active keep the main-thread `Choreographer` callback ordering (`postVsyncCallback` before the insets callback, `flushDeferred` after `doFrame`, `advanceImeStep` on the main thread). `drawInsetsFrame` still waits a bounded time for the worker and commits the editor. Rare-path behavior is preserved on paper but was not run on a phone |
| Pre-arm and backlog | A frame arms the next vsync before it does its work, so a refresh that passes during a slow frame is not lost. A callback that arrives after the previous frame ended is the catch-up frame; `FrameBacklog.skip` still decides whether to leave one vsync out (D-142). While a drag is moving, a handled touch event keeps the next frame pending and defers its flush to main so a move arriving just after the vsync is drawn at that refresh, not dropped |
| Pixels | No drawing code changes. The view presents the same frames and keeps the same idle behavior: after a frame with no input, movement, timer or wake, no vsync callback remains |
| Upstream | `pkg/ui/android/java/org/bloodlang/ui/BloodView.java` only; upstream tests and the Java build stay green. The change is ready to offer with the earlier patches |

**Proved on the host.** The real `BloodView` runs on a JVM against instrumented Android stubs (`reports/wave11/proof/view/`): one
synthetic fling matches the old view frame for frame (163 frames, same pages, `[0, 2, 163, 2]` late/missed), `Lifecycle` checks
idle queues, hide/show, re-show and detach, and the recorded wave 10 scrolls replayed through the real view and the phone's frame
costs give `over%` 3.21 / 3.39 / 4.24 against 6.19 / 5.94 / 7.03 with the old view (`reports/wave11/proof/`). The replay is a
limit, not a forecast. **Not proved:** the result on the phone, the IME paths, and a real Adreno swapchain. Even the replay stays
above 1%; CPU tail and the rests at the end of a fling remain.

**Correction after the first phone runs (2027-01-01).** The probe built from the first patch 8 cut late frames at 120 Hz
(patches 1–7: late 53/126, over 5.09/10.29% → patches 1–8: late 51/54, over 7.69/8.15%) but doubled missed refreshes
(31/43 → 76/75), and at 60 Hz it failed with over 3.54%, late 0, missed 29 where the wave 10 view passed at 0.12–0.48%.
The misses cluster as 2.0-period gaps at the start of each drag (at 120 Hz 48/57 of the 76/75 missed refreshes fall in the
120 ms drag; at 60 Hz all 29 do), while the frames themselves are not late (60 Hz work median 3.2 ms, p95 7.3 ms). The cause
is the interaction of a new touch move with the move deferral: a new MOVE event set `moveWaiting` again between the main
thread's one `flushMove` and the render thread's `startFrameOnWorker`, which saw `moveWaiting` again and called `deferForMove`
again; the frame could skip another refresh. The fix claims the frame's request at the vsync (`claimFrameRequest`) and, after
the one main-thread flush, continues to `finishClaimedFrame` without testing `moveWaiting` again; a newer move keeps its own
request for the next frame. `flushMove → handleTouch → tick` order and the pre-arm/backlog path are unchanged.

**Phone after four fixes (2027-01-01, provisional, cable/warm):** at **60 Hz** `patches1-8-fix4` P-5 **passes: over 0.24%, late 2, missed 0** (827 frames; wave 10 baseline 0.12–0.48% pass), after `fix3` 1.57% (11 missed), `fix2` 1.95% (14), first patch 8 3.39% (26). At **120 Hz** the fix4 run was at 45.5 °C throttled: fix4 35.88% (late 412, missed 170) against adjacent baseline 47.99% (late 571, missed 206) — both far above the cool-ish 8.8–11% rounds and not comparable; a cool 120 Hz pair is still needed and 120 Hz P-5 remains open. No gate/formula change. Logs: `reports/wave11/phone/`, `docs/acceptance/2027-01-01-wave11-qa.md`.

Proved on the JVM view harness after the fix: the new 60 Hz synthetic drag with a move every 1 ms and 1 ms / 0.5 ms thread
wake costs now draws every refresh like the old view (7 frames, `[0, 0, 7, 0]`), where the first patch 8 drew 4 frames at
refreshes 0, 1, 4, 6 (`[3, 3, 4, 3]`); the synthetic fling is frame-for-frame identical to the old view and to the first
patch 8 (163 frames, `[0, 2, 163, 2]`); `Lifecycle` passes; the three recorded replays are unchanged (3.21 / 3.39 / 4.24%).
The corrected probe (`reports/wave11/measure/…-patches1-8-fix.apk`) is ready for a phone run; the phone result and the P-5
at 120 Hz verdict remain open.

**Second correction after the fix probe's phone runs (2027-01-01).** The fix probe (`patches1-8-fix`, SHA-256
`38aa23e8…`) still missed 85 refreshes at 120 Hz (adjacent patches 1–7 baseline: 35) and 26 at 60 Hz (baseline pass at
0.12–0.48%). Its 120 Hz gap histogram was 71 gaps of 2 periods and 7 of 3; 63 of 85 missed refreshed were in the first
second after a touch-down. At 60 Hz the first drag frames were at +21.8 ms (flags 2), +38.5 ms (flags 1), then +71.8,
+105.1, +138.5 ms — every second refresh while the finger moved, with 2–4 misses per fling. This was not the `FrameBacklog`
rule either: only 3 of 78 missed gaps had a preceding frame with `done > 5/3` periods and `wait > 1/5` period, and 0 at
60 Hz. The cause is the deferred move flush itself. The render thread claims the vsync, sees `moveWaiting`, sets the frame
to be deferred, and posts `deferForMove` to main. A MOVE that arrives on main before that task runs merges into
`latestMove` (same pointer), so the deferred `flushMove()` sends it into the current frame; it leaves no request for the
next frame. At the end of `drawFrameOnWorker`, `wantsMore` is false but `activeInput` is true, so the next vsync is armed
without `pending=true`; `onRenderVsync` then sees `consumeRequests()` has nothing new and returns at `if (!pending)`, dropping
that refresh without re-arming. The next MOVE after the drop requests a frame for the following vsync, so every other
refresh is drawn.

The fix in patch 8 keeps a second move buffer: `onRenderVsync` sets `moveFlushPending` before posting the deferred flush;
`queueTouch` sends MOVEs seen while it is set to `nextMove` (one request for the next frame) instead of merging them into
`latestMove`; the deferred main task clears the flag, flushes only `latestMove` (the moves waiting at that vsync), then
promotes `nextMove` to `latestMove` for the next frame. Non-MOVE events and insets flush both buffers in order via
`flushMoves`. Moves about to be drawn keep `flushMove → handleTouch → tick` order; no move is lost or doubled.

Proved on the JVM view harness: a drag with one MOVE per refresh and 1 ms main / 0.5 ms render wake costs now matches the
old view at both rates: 60 Hz base 6 frames every refresh vs old patch 8 and first fix 4 frames `[0, 3, 4, 3]`, fixed 6
frames `[0, 0, 6, 0]`; 120 Hz base 13 frames vs old/first fix 8 frames `[0, 6, 8, 6]`, fixed 13 frames `[0, 0, 13, 0]`,
with the same page sequence; idle stays 0 frames after the drag. Fling, Lifecycle and the three replays (3.21 / 3.39 /
4.24%) are unchanged. Corrected probes: `…-patches1-8-fix2.apk` (SHA-256 `5ee6669b…`) and, for the skip question,
`…-patches1-8-fix2-noskip.apk` (`35a6eb0d…`, patch 6's `skip` returns false). The phone result of `fix2` remains open.

**Third correction after the `fix2` phone runs (2027-01-01).** `fix2` (`patches1-8-fix2`, SHA-256 `5ee6669b…`) cut the
misses but did not remove the drag gaps: at 60 Hz it was still **1.95%** over (late 2, missed **14** of 808 scrolled
frames; 13 in the first 140 ms, 1–2 gaps of exactly 2 periods per fling at 0.05–0.15 s after touch-down). At 120 Hz
the adjacent patches 1–7 baseline (run 4) was 9.11% (late 112, missed 38, 1,608 frames) and `fix2` was 10.54% (late
101, missed **70**, 1,552 frames); its 70 misses were 56 gaps of 2 periods and 7 of 3, 38 in the first 140 ms and 53
within 1 s. The remaining mechanism was the drop gate and missing requests: `onRenderVsync` (and
`startFrameOnWorker`) returned at `if (!pending)` without looking at `moveWaiting`; `deferForMove` promoted
`nextMove` to `latestMove` and set `moveWaiting=true` without requesting a frame; and `queueTouch`'s `addBatch` merge
set `moveWaiting=true` without a request. `startFrameOnWorker` also deferred without setting `moveFlushPending`.

`fix3` in patch 8: `onRenderVsync` and `startFrameOnWorker` treat `moveWaiting` as a reason to draw even when
`pending` is false; `startFrameOnWorker` sets `moveFlushPending` before `deferForMove`; the deferred task recycles a
stale `nextMove` if the worker changed and calls `requestFrame()` when it promotes `nextMove`; `queueTouch` requests a
frame on an `addBatch` merge (and still when it creates a `nextMove`). This keeps idle at 0 while a waiting move always
gets its flush and the following frame has a request.

JVM proof after `fix3`: `Drag 60/120` (one MOVE per refresh, wake 1/0.5 ms) gives 6/13 frames every refresh like
patches 1–7 and 0 idle frames; `DragRender 60/120` (extra MOVEs injected on main while the render thread is inside
frame work) gives the same 6/13 frames, same page and 0 idle; `HeldMove 60/120` (a move waiting at a vsync with
`pending=false`) draws 0 frames and stays at page 0 on `fix2`, and draws 1 frame moving to page 640 on `fix3`. Fling,
Lifecycle and the three replays (3.21 / 3.39 / 4.24%) are unchanged. Corrected probes: `…-fix3.apk` (SHA-256
`3ec61ddc…`) and `…-fix3-noskip.apk` (`9e5598d6…`, patch 6's `skip` returns false); both 5,547,406 bytes. Their phone
result remains open.

**Fourth correction after the `fix3` phone runs (2027-01-01).** `fix3` (`patches1-8-fix3`, SHA-256 `3ec61ddc…`) still
showed one or two 2-period gaps per fling in the 120 ms drag: at 60 Hz **1.57%** over (late 2, missed **11** of 816
scrolled frames; baseline patches 1–7 passed at 0.12–0.48%) and at 120 Hz **11.05%** (late 108, missed **72** of 1,557
frames) against the adjacent baseline run 5 at 10.41% (late 126, missed 45 of 1,597). In the first 60 Hz fling the
frames came at +13.1 (flags 2), +29.7, +46.4 (work 7.3 ms), then +79.7: the +62.9 refresh had `pending=false` and
`moveWaiting=false` because the next MOVE reached main just after the render-thread vsync. `onRenderVsync` returned
without drawing or re-arming, and the MOVE then requested +79.7. The old main-thread view drew that refresh because
input dispatch and the frame callback shared main; `fix3` had armed the next vsync on `activeInput` but without a
pending frame, and its callback either found a move or dropped the refresh. A pending tick alone is not enough either:
Blood presents only when the tick has an unshown frame, so the refresh must include the move that arrives just after
the vsync.

`fix4` in patch 8: `handleTouch` marks `dragInputSinceTick` for a DOWN or MOVE while touching; `drawFrameOnWorker`
consumes it and, at the frame end, when `hadDragInput && activeInput` sets `pending=true` and `dragFrameWaiting=true`.
`onRenderVsync` consumes that flag: if `moveWaiting` is set it keeps the existing `deferForMove` path; otherwise, for
the drag frame it calls `deferForDragFrame`, which posts `flushDragFrame` to main. Main flushes `latestMove` (waiting
one 1 ms main-loop turn once if none has arrived yet), then the render thread continues to `finishClaimedFrame` with
that move in the tick. `dragInputSinceTick` is cleared on ACTION_UP, cancel and stop, so a stationary hold draws
nothing after the last move and idle stays 0 frames; `moveFlushPending`/`nextMove` and the other fixes stay.

JVM proof after `fix4`: `DragAfterVsync 60/120` (the third move reaches main just after the render-thread vsync)
fails `fix3` with one dropped refresh (`[0, 1, 7, 1]` gaps `0 1 2 1 1 1 1` at 60 Hz; `[0, 1, 14, 1]` gaps `0 1 2 1 …`
at 120 Hz) and passes `fix4` with every refresh (`[0, 0, 8, 0]` / `[0, 0, 15, 0]`, gaps all 1, page 2968, idle 0).
`Hold 60/120` draws 0 frames during a stationary hold after four moves, resumes on the next move and stays idle
after lift. `Drag 60/120`, `DragRender 60/120`, `HeldMove 60/120`, `Lifecycle` and frame-for-frame `Fling` are
unchanged; the three replays are 3.33 / 3.39 / 4.24% (the first +2 late frames from the one 1 ms retry against
3.21% before; missed unchanged). New probe: `…-patches1-8-fix4.apk`, SHA-256
`f616d44252c4e9e1fe4c566b48cf9fe0ef8853af806ecd1bba988feda3b86268`, 5,547,406 bytes. Its phone result remains open.


**Dropped from main after five phone rounds (2027-01-01).** Even after the drag fixes, patch 8 did not hold up on the phone: `fix4` passed 60 Hz (0.24%, missed 0) but at 120 Hz made every run much worse (18.24–20.63% vs adjacent baseline 4.81–9.63%; work p95 11.2–14.0 ms vs 7.3–9.4, missed 71–170 vs 28–45) because its per-drag-frame main round trip and 1 ms retry wrecked the 120 Hz budget; `fix5` removed that round trip but the pending empty drag tick does not present on Android, so 60 Hz still missed 13 refreshes (1.92%) and 120 Hz was 11.36% against baseline 9.17%. Host replay predicted a gain, the phone did not confirm it. The D-145 patch 8 and its fixes were therefore removed from the series on main (`tools/toolchain.toml` now lists patches 1–7; `vendor/patches/blood/0008…` removed); D-146 stays because it is a product-side window/settling improvement with passing tests. 60 Hz keeps the wave 10 pass (p1–7 0.12–0.48%), 120 Hz stays open at ~4.8–10% with p1–7 + D-146. Patch 8 evidence/probes remain under `reports/wave11/` for reference.
### D-146 A narrower trailing transcript window, and indexed row settling

2027-01-01, wave 11, under D-138 and D-139. **Host measurements only; not run on a phone. Pixels unchanged in the app tests.**

**Found.** The wave 10 logs show two CPU tails: `blood` over 2 ms in 284–351 of ~1,600 frames (mostly where rows enter or leave
the D-138 window and the screen rebuilds) and `host` over 2 ms in 37–46 frames (mostly paint frames where new visible text is
rasterized). The D-138 window kept 640 dp beyond both edges of the screen even though only the edge being scrolled towards needs
that lead. On the host, `session_1000` paint frames walk all declared nodes and window-change frames cost about six times a paint
frame; the settling pass also scanned the whole 1,000-row list for every declared non-row child and `strays` scanned it whenever
layout ran.

| Topic | Decision |
| --- | --- |
| Window | `TALK_AHEAD` stays 640 dp in the leading direction; new `TALK_BEHIND` is 160 dp on the trailing side. `Talk.aim` keeps the existing 64 dp hysteresis and chooses the room per side from which edge needs rows |
| Behind 96 was rejected | With 96 the out-of-sight-change pixel test (`talk_tests.blood`) showed two fewer primitives after a row grew above the screen; 160 passes. 640 (symmetric) is the old behavior |
| Settling | `Talk.take` records each row id's index and the count of unmeasured non-loose rows. `settle_talk` looks a declared node up in O(1) and decrements the count as heights become known; `Talk.strays` returns 0 at once when every row is measured |
| Host result | `session_1000` app bench, release: nodes 138–171 → 114–143, paint tick median 55–66 → 51–61 µs, window-change tick median 330–406 → 300–349 µs in three runs; window-change count unchanged (5/9/19/28/35). All 82 app tests pass, including the whole-vs-windowed picture comparisons |
| Not taken | A wider ahead margin (host: nodes and median paint grow faster than refills fall), row memos (declaration building is small compared with layout and encoding), and the optional fling tail (D-144) |
| Limits | Not measured on the phone. The host tail is noisy (tens of percent run to run), and the phone's host spikes still need profiling (text rasterization versus Vulkan command recording) |

### D-150 A hub is the machine: harnesses, agents and sessions live inside it

2027-01-01. Owner direction. **A Hub is the hardware/server that runs agents and harnesses, not a connected
endpoint or a single adapter.** Connecting a harness (for example through a barcode) creates a hub that has
at least that harness/agent available; existing agents run and are set up through it. On the same hub the user
must be able to create/use other agents and, when other harnesses exist there, add those harnesses too. Hubs
are the user's servers/hardware; harnesses, agents, sessions and their relationships are managed inside them,
and it must be easy to see and manage **which harness an agent or session belongs to even inside one hub**.
When a computer is connected with one agent/harness, OpenHub is set up on that system through that harness and
manages the hub; through that remote connection the user must be able to add other kinds of harnesses for
other agents. OpenHub's Blood core is the professional integration layer for this.

| Topic | Decision |
| --- | --- |
| Model | First-class **Hub** (machine identity, addresses, connection/gateway, state, permissions), **HarnessBinding** (harness kind, connection, sealed credential, capabilities, health, manage mode, agents), **Agent** qualified by `(hub, binding, agent)`, and **Session** with hub/binding/agent/model attribution. Existing `Source` becomes a binding; existing sources migrate to one hub with one binding. |
| UI/UX | Hub-first Hub screen and Hub detail (harnesses, agents, add/manage, states), session attribution and filtering by hub/harness/agent, `Hub → Harness → Agent → Folder/Model/Allowed → Name` new session flow, distinct Add hub vs Add harness, Settings grouped by hub; strict monochrome, tokens, RTL/Persian, 200%, TalkBack, honest states, decisions before visual changes. |
| Multi-harness / remote | A hub may carry several bindings of the same or different harness kinds; direct endpoints can attach to a hub with verified identity confirmation (no silent merge). Installing/adding a harness that is not already running goes through the hub gateway `openhubd` with explicit consent/scopes, or a user-run setup; no silent installs, no secrets in logs/QR. |
| Multi-agent | Agents are owned by a harness binding; the hub view aggregates them with qualified ids and user aliases/defaults without collapsing same-named agents. Sessions record harness/agent/model; agent/model changes only within harness; cross-harness handoff is explicit; concurrent agents/harnesses and approvals remain attributed. |
| Engineering | Blood owns model/state/store/adapters/screens; Java/C stay shims/transport; SQLite migration from v8 preserves sources as bindings and links/personas/drafts/cache/requests; OGP extended for hub/harness/agent/install management; existing DSH/OpenCode/Pi (D-147) adapters wrapped as bindings; no JS, no vendor changes beyond staged Blood patches, all gates/performance budgets unchanged. |
| Tracking | Epic #189; children #190 (HUB-MODEL), #191 (HUB-UI), #192 (HUB-MULTI), #193 (HUB-REMOTE). Full audit, target architecture, UX, security and acceptance matrix: `docs/plans/HUB-CORE.md`. |
| Status | **Design and review recorded; no behaviour changed yet.** Do not add further harness adapters in the old source-centric shape. #190 can start first; #191/#192/#193 follow as in the plan. |

### D-152 Hub model and local gateway in the app (early, owner direction)

2027-01-02, under D-150 and the owner's direct request to finish the hub model, UI, multi-agent and remote
setup in one pass. The core, UI and a local hub gateway are implemented together before the original M5
milestone gate; D-93's "no product gateway code before M5" is lifted only for this private-address gateway.

| Topic | Decision |
| --- | --- |
| Hub/binding model | `hubs`, `hub_agents`, binding columns on `sources`, attribution columns on `sessions` (schema v9); existing sources keep their ids as binding ids and get one `h:<source>` hub. Hub names are insert-only on binding saves; forgetting the last binding removes the hub; removing a binding under a shared hub keeps the hub. |
| Agent attribution | A session records binding, agent and model where its harness reports them (OpenCode, DSH; Pi model only). Sessions without a report keep them empty; nothing is guessed. Hub views aggregate agents across bindings with qualified ids and never merge equal names from different bindings. |
| UI | Hub screen lists Hubs (with harness count and aggregate state) and filterable sessions with `Hub · Harness · Agent` attribution; hub detail lists harnesses, agents and the gateway; Add harness is a separate consented screen; new session chooses Hub → Harness → Agent (Hub collapsed when there is one); Settings groups hubs and harnesses. Strict monochrome/tokens/RTL/Persian/200%/TalkBack rules and existing gates stay unchanged. |
| Gateway transport | `openhubd` is a Blood host program under `gateway/`; the phone browser-style adapter is `core/adapter/gateway/`. It uses private-address HTTP/1.1 on the computer with a random 256-bit bearer token in the pairing code, refuses Origin/Sec-Fetch/CORS requests, and never prints the token in `serve` output. The pairing JSON can be scanned as a QR or pasted into Connect; the token is sent only to the adapter and never kept in the visible address. |
| Harness lifecycle | Provider descriptors live with each adapter (`core/adapter/<id>/host-provider.json`) and are joined into `dist/gateway-providers.json` by `tools/build-gateway`. `GET /v1/hub`/`/v1/harnesses` report installed/running offers (including harness processes left by an earlier gateway process through their pid files); `POST /v1/harnesses/add` starts a configured harness (pi-web bearer token, OpenCode password, DSH cookie; the token_url credential's address is the phone-facing address) and returns a binding setup; the phone seals the credential and opens the real adapter. `POST /v1/harnesses/remove` stops it, also by pid file after a gateway restart. `Hub detail` has **Remove harness** (gateway stop + forget binding, with confirmation), **Attach an existing harness** (confirmed move of a live direct binding to this hub; sessions follow; empty old hub removed) and, without a gateway, **Set up hub on this computer**. No harness names live in shared screens/state; the gateway binary names no harness. |
| Remote setup scope | The gateway runs on loopback/LAN and may be reached through a **user-run gated path tunnel** (the host's own reverse tunnel with a login gate and a path port gateway): `--public-base` makes the pairing URL and harness addresses `<base>/<port>`. The phone signs in at the edge with the normal Connect form, keeps the `ra_session` cookie sealed, refreshes it when it expires, and sends it only to that host for every binding under the hub. The gateway bearer token is still required and browser-origin requests are refused. Relay and the OGP v1 Noise channel are still not implemented; never expose the port without a gate. |
| Harness-run bootstrap | `tools/install-gateway.sh` (published with `hub-gateway-0.1.0`: prebuilt Linux x86_64 `openhubd`, provider descriptors, script) installs under `~/.local/share/openhub-gateway`, starts the gateway and prints the pairing JSON. From a hub with a live direct harness, **Set up hub on this computer** confirms once, asks that harness to run the install command, watches the session answer between `<<<OPENHUB-PAIRING` markers, then goes through the normal Connect flow and attaches the gateway to the **same** hub. The harness agent executes the command under its own permissions; the binary is not transported by the phone. |

### D-153 OpenTunnel as an optional hub path with certificate pinning

2027-01-02, under D-113 and D-152, owner direction to integrate OpenTunnel as the communication path between hubs and the phone if architecturally sound.

| Topic | Decision |
| --- | --- |
| Program | The external `opentunnel` CLI (0.7.0 tested) is installed and provisioned by the user; `openhubd` never bundles, downloads or embeds it. The path is off unless `--opentunnel-profile` is given (or `OPENHUB_OPENTUNNEL_PROFILE` in `tools/install-gateway.sh`); it is mutually exclusive with `--public-base`. `--opentunnel-bin` and `--opentunnel-data` are test/deployment overrides. |
| Routes | At `serve` startup the gateway runs `opentunnel --profile <name> route add 127.0.0.1:<port>` for the gateway port and for every configured provider port (`base+10+i`), before it starts listening. Routes stay fixed while the gateway serves: editing a route reconnects the tunnel and would drop a request being answered, so add/remove only starts/stops the local harness and reuses its prepared route. The gateway startup line names the profile, not the route secrets. |
| Pairing and pin | The pairing JSON adds `pin` (lower-case SHA-256 of the leaf certificate DER from `<data>/opentunnel/<profile>/certificate.pem`) and `pin_host` (the tunnel hostname suffix from the gateway route URL). The parser accepts both only together and validates the hex digest and host syntax. The phone keeps both in the sealed gateway credential (`OHEDGE2` vault envelope, backward compatible with `OHEDGE1`) and injects the pin on every request whose host is `pin_host` or a subdomain of it, covering the gateway and all harness routes; the `ra_session` edge cookie remains scoped separately to the gateway host. TLS still checks the hostname; the Java `Wire` socket then checks the SHA-256 of the established leaf certificate and fails with `CERTIFICATE` before sending request bytes when it differs. |
| Evidence and limits | Host-side evidence: real provisioned profile and real `openhubd` — pairing carried the https URL, pin and `pin_host`; the pin matched `openssl` SHA-256 of the certificate; `GET /v1/hub` over the public route returned 200; harness add returned a public `https://<route>.<tunnel-host>` address, a request reached the local harness, and remove stopped the local port. Fake-CLI tests covered route add/remove/errors; Java host tests covered pin match/mismatch; Blood tests covered pairing validation, sealed `OHEDGE2` and pin injection under the tunnel suffix. A real phone over the public tunnel was not run because the test phone Wi-Fi has no internet egress. The OGP Noise sealed channel of D-113 is still not implemented: certificate pinning closes the operator-certificate gap for TLS but is not a replacement for OGP end-to-end sealing. |

### D-154 G01 authorized: first-release five-harness scope and G00–G13 stage order

2027-01-02. Owner approval after independent G00 review passed candidate
`openhub-g00-472723960458ffb7d04630e5738836a074a7182c-clean-G00-R2` and authorized G01. This records
ENG-01 and the architectural direction accepted in G00-R2.

| Topic | Decision |
| --- | --- |
| Scope and direction | The first product release requires complete applicable support for **OpenCode, DeepSeek Harness, Codex, Pi and Claude Code**. A Hub is a physical computer/server; OpenHub Agent identity belongs persistently to the Hub, independent of native harness preset. Harness, native preset, provider, model, execution and conversation are distinct concepts; agent identity, character and history survive execution-configuration changes. |
| Delivery and review order | Owner-approved order: G00 baseline/architecture (PASSED), G01 immediate lifecycle and selection correctness, G02 persistent domain and migration, G03 catalogs/capabilities/command contracts, G04 gateway/OGP design proof, G05 managed gateway and enrollment, G06 persistent agent services/agent-first UI/OpenCode, G07 DeepSeek Harness, G08 Codex, G09 Atlas continuity proof, G10 native Pi RPC, G11 Claude Code, G12 five-harness integration acceptance, G13 independent final audit. Every later stage still requires its own independent review stop and authorization. |
| Milestone and version rules | This approval permits G01 work and records the expanded direction without claiming **M0** has passed. Existing milestone acceptance requirements and outstanding M0 obligations remain. Version policy stays in `0.0.1x`; no release, merge or publication is authorized by this record. Build the architecture in the five-harness order above, not the older `HARNESS-ROLLOUT` order; that document and the roadmap, timeline and hub plan are reconciled to this record. |
| G01 only | G01 implements only the six bounded correction areas of issues #194–#199. It does not implement schema v10, the full persistent agent/execution domain (G02), contextual catalogs/resolver (G03), OGP/gateway proofs (G04), managed gateway/device enrollment (G05), agent-first redesign/complete harness stages (G06–G11), cross-harness transitions/Atlas proof (G09), or release publication (G13). |

### D-155 Lifecycle semantics: stop, disconnect, detach, remove, forget, uninstall and uncertain outcome

2027-01-02. Owner approval of ENG-02. A requested remote action must never implicitly destroy local
credentials, history, bindings or recovery information.

| Operation | Meaning and required boundary |
| --- | --- |
| Stop managed harness | Ask the managed process/instance to stop; keep local binding, credential, history and recovery information until an outcome is verified. A stop success does not imply local forget. |
| Disconnect this phone | Stop using the connection locally without deleting remote configuration or local history. |
| Detach external instance | Stop managing an externally owned instance while preserving local history and making clear the external process is unaffected. |
| Remove configuration | Remove a binding/configuration only where supported and explicitly confirmed; no hidden credential/history destruction. |
| Explicit local forget | A separate, deliberate confirmation that clearly states local deletions and remaining remote state; this is the only path that destroys the local sealed credential/history as specified. |
| Uninstall | Only where genuinely supported; never show a non-functional control. |
| Pending / uncertain outcome | Show pending, refused, offline, unavailable or unknown truthfully; retain management/recovery information until established; keep ambiguous operations unavailable. |
| G01 scope | G01 may correct the existing private management gateway under bounded D-152/D-153 implementation scope. This does **not** authorize expanded gateway functionality, production remote exposure, new trust architecture or G05 infrastructure. |

### D-156 Truthful model/agent selection and DSH default-mutation policy

2027-01-02. Owner approval of ENG-04. Selection state must distinguish requested, pending, accepted,
normalized, effective, observed, reported default and durable default persistence instead of treating
HTTP/command acceptance as effective configuration.

| Topic | Decision |
| --- | --- |
| States | Maintain distinct states for requested selection, pending operation, accepted selection, server-normalized selection, effective session configuration, observed turn configuration, current reported harness default, durable default persistence when independently verifiable, and partial/refused/unavailable/unknown outcomes. |
| Default side effect | Before any operation that may modify a harness-wide default, disclose the affected scope and obtain additional explicit confirmation. This applies to an existing-session model change and to creating a new session with an explicit model. Prefer a session-only operation if one exists; if only a default-changing operation exists, explain that consequence and require consent before dispatch. Cancellation before submission causes no mutation. |
| Evidence and readback | Never claim durable default persistence merely because session selection succeeded or a catalog returned a matching value. Use safe observable readback (for DSH, `models/catalog` default and session projections); never retrieve broad secret-bearing settings documents to determine selection state. |
| Scope | Implement the bounded selection/readback behavior in G01-D3 (issue #196); full contextual catalogs, capability descriptors and cross-harness resolver remain G03; full DSH version parity remains G07. Preserve unrelated existing sessions and existing direct OpenCode/DSH/pi-web flows. |

### D-157 G01 issue authority, branch and bounded gateway corrections

2027-01-02. Owner approval of ENG-03 after G00-R2 PASS.

| Authority | Scope |
| --- | --- |
| GitHub actions | Authorized to create the six G01 child issues (#194–#199), apply existing repository labels, update those newly created issues with progress/evidence/review references, create an isolated G01 branch/worktree, make coherent local commits referencing the issues, push the dedicated G01 review branch and open a non-merging draft pull request targeting the authorized integration branch. |
| Prohibitions | Do not push to `main`, force-push, merge, publish releases, modify tags/published artifacts, or close/relabel existing deep-review or blocked issues. New G01 issues are not automatically closed; use non-closing `Refs #N`. Keep the accepted `team/hub-model` baseline intact. |
| Holds | #189–#193 remain open with current `status/deep-review` holds. #193 remains blocked; #97, #98 and #112 remain blocked. An epic or blocked issue does not authorize implementation. ENG-05–ENG-12 remain for their future gates and are not G01 prerequisites. |
| Bounded gateway scope | G01-D5 may correct false termination acknowledgement inside the existing private management gateway under D-152/D-153. No G05 instance registry, device enrollment, OGP, durable multi-instance supervision, new transport privilege or production remote access enters G01. |

## 3. Open items for the owner

None of these blocks M0 planning. Each has a default that applies unless the owner says otherwise. Q-1, Q-2 and Q-6 are resolved by D-22, D-23 and D-25, Q-4 by D-106 and D-114, Q-7 by D-117; their numbers are not reused.

| # | Item | Default |
| --- | --- | --- |
| Q-3 | Name conflict: "OpenHub" may already be used by an Android GitHub client and a code-statistics site (unverified) | Keep the name; check before any store listing. |
| Q-5 | Personality of a **harness**: D-04 limits it to mark and hints. For agents it is answered by D-92 | Confirm at M0 acceptance, when marks can be seen moving. |
| Q-8 | OpenTunnel (D-113): may M5 include it as an optional path, once OGP is sealed and the key of the gateway is pinned? | Yes, off until the user turns it on. The external OpenTunnel path with certificate pinning is implemented under D-153; OGP sealing is still open. |

## 4. What these documents could not verify

| Item | State |
| --- | --- |
| `/tmp/opencode/anomaly-research/*.md` | **Partly read, 2026-12-30.** Read: the five READMEs named at the top of this file. `README-opentunnel.md` and `README-browse.md` exist but are empty. The directory could not be listed, so other files may exist unread. READMEs are their authors' claims; nothing was run. |
| OpenCode Mobile push | Contract v2 is **[V]** from the relay README. Open **[U]**: which pairing call a server version offers (`mobile-notifications.pair` or `PUT /api/experimental/push/device/:deviceID`), and delivery to a UnifiedPush endpoint (ADAPTERS §5.4). |
| Console, Go, Zen | What the Console CLI sets up is **[V]**. It exports wire schemas, which were not read; a public API for a phone client is **[U]**. |
| OpenTunnel | Protocol, trust boundary, limits and licence are **[V]** from its documents and source at `240657e` (D-113). Host-side real profile run and certificate pinning were verified on 2027-01-02 (D-153). Speed, uptime, what its operator logs, its certificate chain on Android 10, a real phone over the public tunnel, and hosting it oneself remain **[U]**. |
| OpenCode voice | The `opencode-voice` plugin is **[V]**: ElevenLabs speech played on macOS, not a realtime protocol. A voice WebSocket exists in OpenCode 2.6.7 **[V]**; its format is **[U]**. |
| Browse, Terminal Control, Hex, tear | No document was read in this pass; purpose and tools are **[U]**. The MIT licence of Browse, Hex and tear comes from the inspection in D-22 and was not re-checked here; Terminal Control's licence is **[U]**. Each licence file is checked again before code is used. Rune UI and models.dev are **[I]**. |
| Surfaces of each harness | The expectations in ECOSYSTEM §8 are **[U]** unless marked. Each inventory (D-24) settles them. |
| Acceptance phone | Model, codename and Android version are as the owner gave them; not read from the device in this pass. |
| ACP and native streams | Codex App Server over stdio JSONL, Claude Code stream JSON and several ACP launch commands are **[V]** second-hand from OpenBot's README. ACP method names and exact approval content are **[U]** until the M5 design gate. |
| Blood threads, clearing secrets from memory | **[U]**; threads are the M0 spike S-3, secrets clearing is in SECURITY §4. Blood accessibility nodes are verified at spike level by S-5/D-36 through the native `BloodView` path; human TalkBack speech, double-tap and focus-after-change checks remain open. |
| Blood on Android: headless run | Verified at spike level by S-2 (D-37). The widget measures its text through Java (D-131), proven on the host only. Thread safety beside a view and a start by broadcast remain **[U]**. |
| Blood on Android: notch rendering | Unproven; the M0 spike S-1 decides (ROADMAP §3). |
| Blood on Android: frame pacing | Measured 2026-12-30 and failed (D-33). The GPU sets the pace and stands still between frames; that these two and the shader are the whole cause is **[I]** until S-6c has run (D-127, D-132). |
| Every performance number | A target. Only the S-6 spike has been measured (D-33), not the product. |
| DSH protocol facts | **[V]** for both versions against isolated servers since D-49. The owner's own server and a QR ticket stay **[U]** (ADAPTERS §4). |

### D-147 Pi connects through pi-web (early, before M6)

2027-01-01. The owner asked for Pi (`@earendil-works/pi-coding-agent` 1.12.0, the `earendil-works/pi` / pi-mono harness) in OpenHub hubs before M6. Pi itself speaks only stdio JSONL and RPC (`pi --mode rpc`); a phone cannot reach stdio. The host side therefore uses **pi-web** (`@ygncode/pi-web` 0.0.1-beta.64, MIT, source read at commit `61e0d01`): it runs on the computer next to Pi, reads Pi's session files, drives `pi --mode rpc` for chat, and exposes an HTTP API plus SSE with a bearer token (`PI_WEB_TOKEN`) on port 31415 by default.

| Topic | Decision |
| --- | --- |
| Connector | `core/adapter/pi/` is a direct HTTP + SSE adapter for a pi-web server. The phone connects to pi-web by address and token; Pi itself is not started by the phone. Nothing from pi-web is copied or vendored, and no JavaScript or TypeScript enters the repository (I-2). The protocol facts come from the MIT source at `61e0d01` and from live local traffic. |
| Sign-in | Probe `GET <address>/api/version` without a token. A tokenless loopback pi-web answers `200` with the version body and is kept without a credential. A protected pi-web answers `401` plain text `unauthorized...`; the Connect screen shows a single Secret field (`token`). The token is sent as `Authorization: Bearer <token>`, is kept sealed in the credential (I-9), and never appears in an address, event or fixture. |
| Version | The body must carry a non-empty `current` and identify pi-web (`package` contains `pi-web`, or the version snapshot fields `hasUpdate` / `isDev`). The recorded version is `0.0.1-beta.64`; no other version is refused by number yet. |
| Live streams | `GET /events?id=__all__` for `status-snapshot`, `status-delta`, `session-index` and unnamed `reload` / `new-session`; `GET /events?id=<session>` for `reload`, `queue` and `run`. `chat-preview` is read as data but not drawn as transcript text, because it is not persisted; a `reload` reads the canonical transcript. pi-web has no event replay: every reconnect reads the index and open transcripts again. |
| Reach | LAN HTTPS, a reverse proxy or an SSH forward; a plain `http` address away from the phone is refused by the transport (D-17). The token is required by pi-web on any non-loopback address. No tunnel code is added. |
| Push | pi-web's browser push routes are not used. No closed-app alert is claimed; Link mode remains the shared path (D-06, D-114). |
| Licence | pi-web is MIT (`LICENSE` of `61e0d01`); Pi is MIT. Only protocol facts were used. The local test server and fake `pi` lived in the temp workspace, not in the repository. |

### D-148 The Pi adapter claims only what pi-web exposes and this adapter reads

2027-01-01, under D-147. The adapter declares exactly these capabilities: `history`, `cancel`, `queue`, `create`, `rename`, `models`. Everything else is absent from `about.capabilities()`.

| Topic | Fact and mapping |
| --- | --- |
| Index | `GET /api/session-index` (projects and sessions with name, cwd/project, last activity, message count, model). Session state is `Working` while the running list or `status-delta` says it runs, otherwise `Idle`. pi-web has no unread or needs-you flag, so the adapter invents none. `status-snapshot` and `status-delta` update the index and open transcripts. A `session-index` event other than `hello` reads the index again. |
| Transcript | `GET /api/session?id=<id>&paginate=1`; the tail window has `from` / `total` / `hash`; older pages use `from=<start>&count=50`. Entries map as follows: user/assistant `text` → `Block.Text`; `thinking` → `Block.Step` of kind `Other` (first line as title, done); `toolCall` → `Block.Step` (name and main argument as title, kind by tool name, state `Done`/`Failed` from its `toolResult`, otherwise `Running`); `toolResult` → `Block.Code` per text part with the tool name as language; `bashExecution` → a `Step` of kind `Run` plus its output `Code`; `compaction`, `branch_summary`, `custom_message`, `model_change`, `thinking_level_change` → `Notice`; `session`, `session_info`, `label`, `custom` are metadata and skipped; every unknown entry, content part or image becomes `Block.Unknown` with a readable summary. No image bytes are kept and `media` is not claimed. |
| History | Initial open uses the paginated tail; `ReadHistory(session, cursor)` sends `from=cursor-50&count=50` and emits `HistoryPage` with the next earlier cursor, or None at the start. |
| Prompt | `POST /api/chat?id=<session>` as `multipart/form-data` with `message` and `sendId` (the phone's client id); JSON is not accepted by pi-web (internal/chat). `202` ends the call as `Done`. The same client id is not sent twice. pi-web has no server-side idempotency for `sendId`, so a prompt whose answer was lost is not retried automatically; the failure is reported and the client id stays remembered, so a second tap does not duplicate it. |
| Queue and stop | `POST /api/chat/queue?id=` JSON `{message, displayText}` (201 item with monotonic `position`), `GET /api/chat/queue?id=`, `DELETE /api/chat/queue?id=&position=` and the `queue` SSE event. Queue items from elsewhere get the stable stand-in client id `position:<n>`; the phone's own items keep their client id. `POST /api/chat/cancel?id=` stops the run; a session running outside pi-web answers `409` and its words become `Refused`. `steer` and `send_later` are not claimed: pi-web has no explicit steer endpoint command surface (its browser client steers by messaging while running, which the adapter does not distinguish). |
| Session actions | `POST /api/new-session {path}` → `Created`; `POST /api/rename-session?id= {name}`; `/api/models` → `Choices` (choice id `provider/model`); `/api/set-model?id= {provider, modelId}` → `Chosen`. `Create` with a title sends a follow-up rename. |
| Refusals and errors | JSON `error` words become `Failure.Refused` (D-52). `401` plain `unauthorized...` is `ExpiredSignIn`; another `401` or redirect is `GatewaySignIn`; `404/410` are `Unavailable`; `429` reads `Retry-After`; `5xx` is `Broken`/`Unreachable`; an unreadable JSON answer is `Protocol("json")`. |
| Not claimed | Approvals, questions, agents, items/commands/skills/plugins/MCP, files, media, uploads, terminals, jobs, shell, compact, usage, archive, delete, search, fork/rewind/move, notes/pins, `output` and `steer`. pi-web exposes no approval or question route: its RPC worker reads `extension_ui_request` only to pick up `setStatus`/`setWidget` and never sends `extension_ui_response`. Approval and question surfaces are therefore **not offered** by this bridge, not hidden. Routes that pi-web does expose but this adapter does not wire (archive, search, commands, compact, terminals, schedules, files, git, MCP settings, project files, previews, push) are listed as open in `docs/coverage/pi.md`. |

### D-149 What was run for Pi, and what stays open

2027-01-01, under D-147 and D-148. The adapter is tested on the host without a phone.

| Evidence | Result |
| --- | --- |
| Real server | Built `cmd/pi-web` from the MIT source at `61e0d01` with `-X main.version=0.0.1-beta.64` in a temp directory and ran it `--headless` with `PI_WEB_TOKEN=TEST-ONLY-token-1`, a temp agent dir and a fake `pi` executable (Python, temp only). Captured `GET /api/version` (authorized, unauthorized, wrong token), `GET /api/session-index`, `GET /api/sessions`, `GET /api/session?id=&paginate=1` (small and 206-entry session), `GET /api/models`, `GET /api/worker-status`, `GET/POST/PATCH/DELETE /api/chat/queue`, `POST /api/chat` (multipart, 202 and empty 400), `POST /api/chat/cancel`, `POST /api/set-model`, `POST /api/new-session`, `POST /api/rename-session`, `POST /api/archive` (archive/unarchive/delete), `/api/commands` and the SSE streams `/events?id=__all__` and `/events?id=<session>` including `status-snapshot`, `status-delta`, `session-index`, `run`, `queue`, `reload`, `chat-preview`. Responses were redacted and saved in `fixtures/pi/`. |
| Fixtures | `fixtures/pi/{connect,index,session,prompt,queue,actions,history}` replay real recorded bodies into neutral events; `tools/check` now runs `tools/replay_data.py pi`. |
| Blood tests | `core/test/pi_tests.blood`: sign-in (protected, tokenless, wrong token, each failure class, abort/stop), address parsing, connection and backoff, index and status events, transcript mapping including unknown/malformed data, reload and coalescing, history cursors, multipart prompt and duplicate client ids, refusal words, queue add/read/delete/queue event, cancel/rename/create/choices/model, pause/resume, multi-address credential rule and capability refusal. Run with the replay tests by `tools/check`. |
| Checks | `tools/check fast` and full `tools/check` passed: 14 guards, Java 159/159, Blood 640/640 (32 for Pi: 25 unit tests and 7 recorded replays), component frames 275/275, app frames 82/82, SQL 66 statements; debug, sample and release builds; APK inspection of debug, sample and release (`release` and `sample` are within the P-9 size target). Image goldens were not run (renderer tools absent, as before). |
| Phone (partial, 2027-01-01) | **Xiaomi 2209116AG `sweet`, Android 13, release build from `team/pi-adapter`**, local headless pi-web 0.0.1-beta.64 on the host reached by `adb reverse` (`http://127.0.0.1:31460`), fake `pi` with three fixture sessions: Connect from Hub: address -> Pi descriptor / Sign in screen -> wrong token -> `Sign-in stopped.` / `Your sign-in ... has ended.` -> right token -> `The source is ready.` / `Pi - Version 0.0.1-beta.64` -> Done -> Hub lists sessions with the Pi mark (source title shows the address `127.0.0.1`); open `Project tour`: thinking step, text, `bash: ls -la` step and its code output, answer; prompt `Phone test from OpenHub` sent, pi-web saved it and fake answer, app received SSE reload/run/queue and showed both after scrolling (new blocks appended below the viewport were not auto-scrolled); phone screenshots `reports/pi/phone/pi-hub.png`, `pi-session.png`. Not tested on phone: wrong address/refusal, >200-entry history paging, queue/unqueue/stop, new session, rename, models, light/Persian/200%, TalkBack, network loss/reconnect; a real Pi model turn or real HTTPS tunnel. Token not shown on screen or logs. |
| Open in coverage | `docs/coverage/pi.md` names every surface C-1..C-51 with its outcome. Routes read in source but not verified live are marked as such. There is no approval or question path through pi-web as shipped at `61e0d01`, so C-3 is not offered. Thinking level is exposed by `/api/set-thinking-level` but has no neutral contract field, so effort is open (M6). |
