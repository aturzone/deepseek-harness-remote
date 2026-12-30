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
| Blood threads, accessibility nodes, clearing secrets from memory | **[U]**; the first two are M0 spikes, the third is in SECURITY §4. |
| Blood on Android: headless run, notch rendering, frame pacing | Unproven; M0 spikes decide (ROADMAP §M0). |
| Every performance number | A target. Nothing has been measured. |
| DSH protocol facts | Taken from the legacy plan, which read DSH source. The deployed DSH (0.3.0-rc.1) differs from the local source (0.4.1-alpha.1); verified against the real server in M1. |
