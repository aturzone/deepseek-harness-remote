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

### D-35 Quality first while S-6 and S-4 are solved

**Decision.** 2026-12-30, from the owner directly, after S-6 and S-4 failed. Quality is not lowered to move forward: M0 is not accepted while S-6 or S-4 is open, their thresholds stay as written, and the failures are solved rather than hidden. The owner asked to keep moving, to wait for solvable blockers, and to use Blood's resources and examples where they help.

**How work continues.** Independent work that does not depend on the blocked results may continue while the blockers are solved through upstream reports and further diagnosis (for example S-5 accessibility, S-2 headless, tooling, and host-side or test work). The blocked parts stay blocked: no scrolling performance claim, no text-order workaround, and no milestone acceptance until the gates pass or the owner changes a gate in a new decision record. Both upstream drafts (reports/S-6/, reports/S-4/) are ready to post once GitHub access is re-authenticated.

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

## 3. Open items for the owner

None of these blocks M0 planning. Each has a default that applies unless the owner says otherwise. Q-1, Q-2 and Q-6 are resolved by D-22, D-23 and D-25; their numbers are not reused.

| # | Item | Default |
| --- | --- | --- |
| Q-3 | Name conflict: "OpenHub" may already be used by an Android GitHub client and a code-statistics site (unverified) | Keep the name; check before any store listing. |
| Q-4 | The owner's own UnifiedPush distributor or ntfy server for push alerts | Link mode until one is configured. |
| Q-5 | Harness personality: D-04 limits it to mark, mark colour and hints | Confirm at M0 acceptance, when marks can be seen moving. |

## 4. What these documents could not verify

| Item | State |
| --- | --- |
| `/tmp/opencode/anomaly-research/*.md` | **Partly read, 2026-12-30.** Read: the five READMEs named at the top of this file. `README-opentunnel.md` and `README-browse.md` exist but are empty. The directory could not be listed, so other files may exist unread. READMEs are their authors' claims; nothing was run. |
| OpenCode Mobile push | Contract v2 is **[V]** from the relay README. Open **[U]**: which pairing call a server version offers (`mobile-notifications.pair` or `PUT /api/experimental/push/device/:deviceID`), and delivery to a UnifiedPush endpoint (ADAPTERS §5.4). |
| Console, Go, Zen | What the Console CLI sets up is **[V]**. It exports wire schemas, which were not read; a public API for a phone client is **[U]**. |
| OpenTunnel | Use, address form and TLS ending at the client are **[V]** from the legacy research. The protocol is **[U]**; OpenHub needs only the HTTPS address. |
| OpenCode voice | The `opencode-voice` plugin is **[V]**: ElevenLabs speech played on macOS, not a realtime protocol. A voice WebSocket exists in OpenCode 2.6.7 **[V]**; its format is **[U]**. |
| Browse, Terminal Control, Hex, tear | No document was read in this pass; purpose and tools are **[U]**. The MIT licence of Browse, Hex and tear comes from the inspection in D-22 and was not re-checked here; Terminal Control's licence is **[U]**. Each licence file is checked again before code is used. Rune UI and models.dev are **[I]**. |
| Surfaces of each harness | The expectations in ECOSYSTEM §8 are **[U]** unless marked. Each inventory (D-24) settles them. |
| Acceptance phone | Model, codename and Android version are as the owner gave them; not read from the device in this pass. |
| ACP and native streams | Codex App Server over stdio JSONL, Claude Code stream JSON and several ACP launch commands are **[V]** second-hand from OpenBot's README. ACP method names and exact approval content are **[U]** until the M5 design gate. |
| Blood threads, clearing secrets from memory | **[U]**; threads are the M0 spike S-3, secrets clearing is in SECURITY §4. Blood accessibility nodes are verified at spike level by S-5/D-36 through the native `BloodView` path; human TalkBack speech, double-tap and focus-after-change checks remain open. |
| Blood on Android: headless run | Verified at spike level by S-2 (D-37). Text measured with the real font, thread safety beside a view and a start by broadcast remain **[U]**. |
| Blood on Android: notch rendering | Unproven; the M0 spike S-1 decides (ROADMAP §3). |
| Blood on Android: frame pacing | Measured 2026-12-30 and failed; the root cause is **[U]** (D-33). |
| Every performance number | A target. Only the S-6 spike has been measured (D-33), not the product. |
| DSH protocol facts | Taken from the legacy plan, which read DSH source. The deployed DSH (0.3.0-rc.1) differs from the local source (0.4.1-alpha.1); verified against the real server in M1. |
