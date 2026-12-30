# Architecture

How OpenHub fits together. Invariants are in [AGENTS.md](../AGENTS.md) §2; reasons are in [DECISIONS.md](DECISIONS.md). No code exists yet: this describes what M0–M8 build.

Marks used in all documents: **[V]** read in a source, **[I]** inferred from a source, **[U]** not verified.

## 1. System

```text
 Computers                                   Phone
┌──────────────────────────┐   HTTPS / WSS  ┌──────────────────────────────┐
│ DSH ─────────────────────┼───────────────►│ core/adapter/dsh             │
│ OpenCode server ─────────┼── tunnel/LAN ─►│ core/adapter/opencode        │
│ openhubd (M5) ───────────┼───────────────►│ core/adapter/gateway         │
│  ├ ACP agents            │                │        │ neutral events      │
│  ├ native stream (Codex, │                │        ▼                     │
│  │  Claude Code)         │   push (E2EE)  │ core/state → screens         │
│  ├ PTY                   ├──► endpoint ──►│ notifications, widgets       │
│  └ MCP server            │                │ openhub.db (sealed bodies)   │
└──────────────────────────┘                └──────────────────────────────┘
```

- Agents run on computers. The phone never runs an agent, a tool call or server-supplied code.
- No OpenHub account and no OpenHub cloud service exist. The phone talks to the user's own computers and, for push, to an endpoint the user chooses.
- A **source** is one connected server: DSH, OpenCode or a gateway. One gateway source can carry several harnesses.
- A source brings its sessions **and its tools**: MCP servers, plugins, connectors, skills, commands, hooks, agents, automations, terminals, files and settings. They reach the phone as neutral `Item` values and streams (ADAPTERS §13); they keep running on the computer.

## 2. Ownership

| Concern | Owner | Never |
| --- | --- | --- |
| Pixels, layout, motion, navigation | Blood `core/ui`, `core/screen` | Java layouts, except the RemoteViews host |
| Hub, session, approval, outbox and alert state | Blood `core/state` | Java singletons with product meaning |
| Protocol decoding, sign-in flows, retry policy | Blood `core/adapter/<id>` | Java types named after a protocol |
| Schema, migrations, SQL text | Blood `core/store` | SQL in Java |
| TLS, HTTP, WebSocket, SSE bytes | Java `net/` | Knowledge of an endpoint path |
| Statement execution, Keystore, audio, camera, files | Java | Deciding what to store or when |
| Notification and widget posting | Java | Deciding content or timing |
| JNI marshalling | C `bridge.c` | Logic |

## 3. Paths

```text
core/
  app/        main.blood (root state, update, view), route.blood, headless.blood
  model/      source, project, session, block, request, capability, failure, mark,
              item and stream (M4)
  state/      hub, source, session, approval, outbox, compose, alert, settings, connect,
              items (M4), terminal (M5), files (M6), screen and voice (M7), channel (M8)
  adapter/    contract.blood, registry.blood, demo/, dsh/ (M1), opencode/ (M4), gateway/ (M5)
  store/      schema, migrate, queries
  port/       frame, net, db, vault, notify, widget, audio, camera, file, clock, system
  ui/         tokens, type, motion, shape, icon, components/
  screen/     hub, connect, sessions, session, new, settings, lock, share,
              source and tools (M4), terminal (M5), files and automations (M6),
              remote and voice (M7), channel (M8)
  surface/    displaylist, attention, hub, new (launcher widgets), notice
  text/       en, fa, format (digits, dates, plurals), markdown
  test/       reducer, decode, store, layout and golden tests
android/app/src/main/
  AndroidManifest.xml
  java/ir/aturzone/openhub/
    HubActivity.java
    bridge/   Bridge.java, Ops.java, Frame.java
    net/      Http.java, WebSocket.java, Sse.java, NetPolicy.java
    store/    Db.java
    vault/    Vault.java
    service/  HubLinkService.java, RefreshWorker.java, PushReceiver.java
    surface/  Notifier.java, WidgetPainter.java, WidgetHost.java
    media/    AudioIn.java, AudioOut.java, Camera.java, Files.java
  c/          bridge.c, bridge.h
  res/        launcher icon, widget host layouts, network security config
gateway/      openhubd (M5)
fixtures/     demo/, dsh/, opencode/, gateway/, golden/
tools/        build, check, guard/, toolchain.toml, fake/, measure/
vendor/       blood/, tinyasr/
assets/       fonts/, icons/
```

`RefreshWorker` stands for Android's periodic background job. AndroidX WorkManager is a third-party runtime dependency under I-13, so the platform `JobScheduler` is used; D-06's "WorkManager catch-up" means this job.

## 4. Layers

AGENTS §4 gives the allowed imports. In practice:

1. `screen` reads `state` and builds components from plain values. It sends `Msg`; it never calls a port.
2. `state` reducers take a `Msg` and return commands. They are pure and replayable.
3. `adapter/<id>` turns wire bytes into neutral `Event` values and neutral `Command` values into requests.
4. `port` is the only code that knows bridge op numbers.

## 5. Bridge

One versioned frame format in both directions:

| Field | Size | Meaning |
| --- | --- | --- |
| `len` | u32 | Payload length, at most 256 KiB |
| `op` | u16 | Operation number |
| `ver` | u16 | Payload version of that op |
| `id` | u64 | Request id; 0 for unsolicited events |
| payload | `len` | Little-endian fields, length-prefixed UTF-8 or bytes |

- Bodies above the limit are chunked with the same `id` and an end flag. A frame that is too long, short or has an unknown version is rejected and counted, never guessed.
- Op numbers live in `core/port/frame.blood` and `bridge/Ops.java`. A guard fails when they differ.
- Every request ends in exactly one `done` or `fail`, and every request can be cancelled.

| Family | Ops |
| --- | --- |
| net | `http.start/chunk/done`, `ws.open/send/recv/close`, `sse.open/event/close`, `net.status` |
| db | `db.exec`, `db.query`, `db.tx` |
| vault | `vault.wrap`, `vault.unwrap`, `vault.random`, `vault.agree`, `vault.seal`, `vault.open` |
| notify | `notify.post`, `notify.cancel`, `notify.permission` |
| surface | `widget.paint`, `widget.size` |
| service | `link.start`, `link.stop`, `push.register`, `push.message`, `job.run` |
| media | `audio.start/chunk/stop`, `audio.play`, `audio.say` (M4), `camera.scan`, `file.pick`, `file.read`, `file.save` (M5) |
| system | `clipboard`, `open.external`, `haptic`, `insets`, `locale`, `theme`, `font.scale`, `lifecycle` |

Host-screen video (M7) would need a decoding op in Java. I-4 does not list one, so the M7 design gate must record that decision first.

## 6. Threads

| Thread | Work | Must not |
| --- | --- | --- |
| `main` | Activity, input, system callbacks | Block, parse, touch SQLite |
| `hub-ui` | Blood layout and drawing | Decode protocols |
| `hub-core` | Reducers, adapters, store commands | Draw or wait for I/O |
| `net-<n>` | Sockets and TLS | Interpret bodies |
| `db` | All SQLite, one writer | Network |
| `asr` | Speech recognition | Run without an active recording |

`hub-core` publishes immutable snapshots with revision counters; `hub-ui` reads the newest one. Whether the pinned Blood version supports this split is **[U]** and is an M0 spike. The fallback is one Blood thread with decoding cut into slices of at most 2 ms.

## 7. State and data flow

```text
input ──► Msg ──► reducer ──► new state ──► frame (only if a visible revision changed)
                     └─────► commands ──► adapter / store / port ──► Event ──► Msg
```

**Start.** Open the database → read sources, open requests and session index → draw the cached Hub with its age → connect sources in parallel. No screen waits for the network.

**Source state.** `idle · connecting · live · stale(age) · needs_sign_in · refused(reason)`. Sources are independent; one failure never blocks Home. The first reconnect stays quiet for 5 s. Backoff runs from 1 s to 60 s with jitter and restarts at once when the network returns.

**Stream gap.** Event streams are treated as volatile. After any gap the adapter re-reads state and merges by stable id. It never assumes that missed events will arrive.

**Order.** Needs you → working → new replies → failed → idle. Row order is held while a list is visible and re-sorted on return.

**Outbox.** `draft → queued → sending → sent | not_sent | unconfirmed`. Each prompt has a client id. `unconfirmed` is checked against the source before any resend; with no way to check, the user decides. Approvals never enter the outbox (I-8), and neither do changes to tools, terminal input or remote control.

## 8. Storage

One file, `openhub.db`, WAL mode, schema version in `meta` (D-09).

| Table | Content | Sealed |
| --- | --- | --- |
| `meta` | Schema version, settings, including the appearance mode (dark when not set, D-31) and the user's accent for light and dark when set (D-30) | – |
| `sources` | Name, adapter id, capabilities, alert mode, last contact | Credential column |
| `addresses` | Candidate URLs per source, last good one, encrypted-transport flag | – |
| `projects`, `sessions` | Neutral rows: title, state, unread, last activity | – |
| `requests` | Open approvals and questions | Body |
| `blocks` | Transcript pages, newest 30 sessions by default | Body |
| `items` (M4) | Tools and other managed things: kind, name, state, revision | Details |
| `outbox`, `drafts` | Unsent text | Body |
| `activity_days` | Finished and failed turns seen by this phone | – |
| `push_routes` | Push instance, `ref`, peer key, expiry | Keys |

- Terminal, voice and screen streams are not stored.
- Titles, folder names and item names are app-private but not sealed, because lists and widgets need them before the vault opens. Sealed bodies cannot be searched in SQL: local search covers titles; full-text search is asked of the source.
- Migrations run in one transaction on a copy; the old file is replaced only on success.
- Removing a source deletes its rows, its vault key and its push route.

## 9. Background and system surfaces

| Mode | Runs | Used when |
| --- | --- | --- |
| Push | Nothing persistent. A push event starts headless Blood, which opens it and posts a notification | The source can send it and an endpoint is configured |
| Link | `HubLinkService` holds one light attention stream per source | The user turned on "Stay connected" |
| Refresh | Periodic job, 15-minute platform minimum | Always, as a safety net |

- The push wire format and its limits are in [ADAPTERS.md](ADAPTERS.md) §5.4.
- Headless Blood (`core/app/headless.blood`) uses the same reducers without a surface. Spike S-2 verified this path from a service, without a GPU context (D-37); text measurement with the real font is still open. Rules must not move silently into Java.
- Generic text for a push that cannot be opened is prepared by Blood in advance and stored, so Java still invents no wording.
- Widgets: Blood produces a display list, `WidgetPainter` rasterises it, RemoteViews hosts the bitmap and tap regions (D-10). Every widget shows the time of its data and only opens the app.

## 10. Voice

- Dictation is on the device through TinyASR (`libopenhub_asr.so`), Persian and English. Models are downloaded after consent, checked against a pinned SHA-256, and never tracked in git (`/models/`).
- Recognised text enters the composer as editable text. It is never sent automatically.
- Spoken replies and live voice depend on the source capability and are described in [ECOSYSTEM.md](ECOSYSTEM.md) §4.5.

## 11. Navigation and links

```text
Hub ─► Session            Dock: Hub · Sessions · New
Hub ─► Source ─► Sessions Back: always one level up
             └─► Tools    MCP, plugins, skills, hooks, automations, files, terminals
Session ─► its tools      Same screens, filtered to the session
Hub ─► Settings           At most three levels from Hub to a session
```

- `openhub://open?source=<id>&session=<id>&request=<id>` carries local ids only: no address, title or token. An unknown id opens Hub with a notice.
- Pairing links and QR codes are parsed by adapters. The registry asks each adapter whether it recognises the text; two matches ask the user.

## 12. Failure behaviour

| Event | Result |
| --- | --- |
| Process killed | State is rebuilt from the store; `sending` rows become `unconfirmed` |
| Database unreadable | The file is kept aside, a fresh one is created, and the user is told |
| Vault key lost | Affected sources need sign-in; sealed cache is dropped |
| GPU surface lost | Surface is recreated; state is untouched |
| Unknown block or field | `Block.Unknown` with a readable summary; the field is dropped |
