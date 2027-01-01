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
- **Model (D-150, `docs/plans/HUB-CORE.md`).** A **Hub** is the machine/server the user owns; it holds harness bindings, agents and sessions. A **source** in the current code is one connected server/endpoint (DSH, OpenCode, Pi through pi-web or a gateway); it migrates to a harness binding under a hub. One gateway can carry several harnesses, and one hub can have several bindings.
- A source can have several addresses (D-61). The adapter tries the next one when the usual one does not answer, asks what is there before it sends a credential, and tells the runner with `Keep` which one works.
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
  app/        main.blood (surface, editors, timers, view), runner.blood (state, adapters, bridge, store),
              route.blood, headless.blood
  model/      source, project, session, block, request, capability, failure, mark,
              approval_gate, item, wire (what an adapter asks of the network),
              change, file, terminal, form, standing (rights, goal and plan of a session)
  state/      hub, source, session, approval, outbox, compose, alert, settings, connect,
              catalog (choices, items, usage), workspace (files, changes, terminals and other looked-up data),
              screen and voice (M7), channel (M8)
  adapter/    contract.blood, registry.blood, demo/, dsh/ (M1), opencode/ (M4), gateway/ (M5)
  store/      schema, migrate, queries
  port/       frame, net, db, vault, notify, widget, audio, camera, file, clock, system
  ui/         tokens, type, motion, shape, look, icon, components/
  screen/     hub, connect, sessions, session, talk (which of its rows are laid out), new, settings, lock, share,
              source and tools (M4), terminal (M5), files and automations (M6),
              remote and voice (M7), channel (M8)
  surface/    displaylist, ruler (real text widths), summary (what a widget may know), attention;
              hub and new (launcher widgets, M3), notice
  text/       en, fa, format (digits, dates, plurals), markdown
  test/       reducer, decode, store, layout and golden tests
android/app/src/main/
  AndroidManifest.xml
  java/ir/aturzone/openhub/
    HubActivity.java, Network.java
    bridge/   Bridge.java, Router.java, Requests.java, Joiner.java, Message.java, Frame.java,
              Ops.java, Failures.java, Headless.java (Blood without a view)
    net/      Http.java, Wire.java, WebSocket.java, Sse.java, Window.java, NetCodec.java, NetPolicy.java
    store/    Db.java, DbCodec.java
    vault/    Vault.java, VaultCodec.java
    files/    Picker.java, PickCodec.java
    service/  HubLinkService.java, RefreshWorker.java, PushReceiver.java
    surface/  Notifier.java, WidgetPainter.java, WidgetHost.java, WidgetCodec.java, DisplayList.java, Fit.java
    media/    AudioIn.java, AudioOut.java, Camera.java, ScanCodec.java, PreviewFit.java, Luma.java,
              QrReader.java, QrMatrix.java, QrRepair.java, QrText.java
  c/          bridge.c, bridge.h
  res/        launcher icon, widget host layouts, network security config
gateway/      openhubd (M5)
fixtures/     bridge/, demo/, dsh/, opencode/, qr/, gateway/, golden/
tools/        build, check, demo_data.py, replay_data.py, guard/, toolchain.toml, fake/, measure/
vendor/       blood/, tinyasr/, patches/ (only for the staged copy, D-136)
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
| `ver` | u16 | Low 15 bits: payload version of that op. High bit (`0x8000`): more frames of this body follow |
| `id` | u64 | Request id; 0 for unsolicited events |
| payload | `len` | Little-endian fields, length-prefixed UTF-8 or bytes |

- Bodies above the limit are chunked with the same `id` and an end flag (§5.1). A frame that is too long, short or has an unknown version is rejected and counted, never guessed.
- Op numbers and failure codes live in `core/port/frame.blood` and in `bridge/Ops.java` and `bridge/Failures.java`. A guard fails when they differ.
- Every request ends in exactly one `done` or `fail`, and every request can be cancelled.

| Family | Ops |
| --- | --- |
| net | `net.http`, `net.head`, `net.chunk`, `net.events`, `net.taken`, `net.socket`, `net.send`, `net.message` (§5.3) |
| db | `db.exec`, `db.query`, `db.tx`, `db.migrate`, `db.discard` |
| vault | `vault.seal`, `vault.open`, `vault.forget`, `vault.random` (§5.4); `vault.agree` with push |
| notify | `notify.post`, `notify.cancel`, `notify.permission` |
| surface | `widget.show`, `widget.measure`, `widget.paint`, `widget.changed`, `widget.open` (§5.7) |
| service | `link.start`, `link.stop`, `push.register`, `push.message`, `job.run` |
| media | `audio.start/chunk/stop`, `audio.play`, `audio.say` (M4), `camera.scan`, `camera.state`, `camera.text`, `camera.place`, `camera.torch` (§5.6) |
| file | `file.pick`, `file.decode`, `file.part`, `file.save` (§5.5) |
| system | `cancel`, `done`, `fail`, `clipboard`, `open_link`, `settings`, `zone`, `secure`, `haptic`, `insets`, `covered`, `network` (u8: 1 when the phone gets a network, 0 when it loses it; only while the app is in front), `locale`, `theme`, `bars`, `font.scale`, `lifecycle` |

Host-screen video (M7) would need a decoding op in Java. I-4 does not list one, so the M7 design gate must record that decision first.

### 5.1 Chunks and requests

Settled in D-38. The payload version of every op is 1 today.

**Chunks.** A body is sent as one or more frames with the same `op` and `id`.

- Every frame except the last has the high bit of `ver` set and a payload of exactly 256 KiB. The cleared bit is the end flag, so a body that fits in one frame is a plain frame.
- A body holds at most 4 MiB. An event (`id` 0) must fit in one frame.
- Bodies of different ids may interleave. At most 8 may be unfinished in one direction.

**Rejected frames.** Each one is counted once. Rejected are: a `len` that differs from the bytes received, `op` 0, an unknown version, a chunk that breaks the rules above, and a frame whose `op` differs from the unfinished body of its `id`.

- A frame that cannot be decoded may have belonged to any unfinished body, so all of them count as damaged.
- A damaged body is discarded. It is remembered until its last frame, so its tail is never read as a whole body, and its request then ends in `fail`.

**Requests.** Any `id` other than 0 is a request.

| Step | Frame |
| --- | --- |
| Start | The op, with a new id |
| Cancel | `system.cancel` with the id of the request and no payload. It has no answer of its own |
| End | `system.done` with the result, or `system.fail` with a code as u16 |

- The worker decides how a cancelled request ends, because the work may already be done. Blood waits for that end. Cancelling a request that has ended is harmless.
- An op that nobody serves is counted and ends in `fail`. A second request with an id that is still open is counted and not answered, because the id belongs to the first one.
- When the Activity's view goes away, open requests are cancelled. Their answers may be lost with it.

| Code | Name | Meaning |
| --- | --- | --- |
| 1 | `CANCELLED` | Stopped by a cancel |
| 2 | `BAD_REQUEST` | Payload unreadable, or a frame of it lost |
| 3 | `UNSUPPORTED` | Nobody serves the op |
| 4 | `TOO_LARGE` | The result does not fit in one body |
| 5 | `UNAVAILABLE` | The resource could not be opened |
| 6 | `CORRUPT` | The stored data is damaged |
| 7 | `FULL` | No space left |
| 8 | `CONSTRAINT` | A schema constraint was broken |
| 9 | `INTERNAL` | Anything else |
| 10 | `UNREACHABLE` | No connection, or it broke or stayed silent |
| 11 | `INSECURE` | Cleartext to an address that is not private. Nothing was sent |
| 12 | `CERTIFICATE` | TLS validation failed. Nothing was sent |
| 13 | `PROTOCOL` | The answer is not HTTP |
| 14 | `DENIED` | The user did not allow it, and may be asked again |
| 15 | `BLOCKED` | The user did not allow it, and the system may not ask again |
| 16 | `MISSING` | The phone has no such part |

| Op | Number | Direction |
| --- | --- | --- |
| `system.theme` | 1 | Event to Blood: 1 when the system appearance is dark |
| `system.bars` | 2 | Event to Java: 1 when the status bar needs dark icons |
| `system.cancel` | 3 | To Java |
| `system.done`, `system.fail` | 4, 5 | To Blood |
| `system.locale` | 6 | Event to Blood: the BCP-47 system language tag, UTF-8 |
| `system.clipboard` | 7 | Event to Java: UTF-8 text for the clipboard |
| `system.haptic` | 8 | Event to Java: one byte, 0 light or 1 strong |
| `system.covered` | 9 | Event to Blood: 1 while the Activity is paused, else 0 |
| `system.open_link` | 12 | Request to Java: an `http` or `https` address, at most 8 KiB, checked in Blood and again in Java. The browser of the user opens. `UNAVAILABLE` when there is none |
| `system.zone` | 13 | Event to Blood: minutes that the phone is ahead of UTC, plus 1,440, u32 |
| `system.secure` | 14 | Event to Java: 1 while the screen shows a secret, so that it stays out of screenshots and recents |
| `system.settings` | 15 | Request to Java: opens the page of this app in the settings of the phone |
| `db.exec`, `db.query`, `db.tx`, `db.migrate` | 16, 17, 18, 19 | Request to Java |
| `db.discard` | 20 | Request to Java: moves a damaged file and its sidecars aside |
| `net.http`, `net.socket` | 32, 37 | Request to Java: one exchange, or one WebSocket |
| `net.head`, `net.chunk`, `net.events`, `net.message` | 33, 34, 35, 39 | To Blood, with the id of the request, before its end |
| `net.taken`, `net.send` | 36, 38 | To Java, with the id of an open request. No answer of their own |
| `vault.seal`, `vault.open`, `vault.forget`, `vault.random` | 48, 49, 50, 51 | Request to Java |
| `camera.scan` | 80 | Request to Java: runs until it is cancelled |
| `camera.state`, `camera.text` | 81, 82 | To Blood, with the id of the scan |
| `camera.place`, `camera.torch` | 83, 84 | To Java, with the id of the scan. No answer of their own |

Font scale (`EV_TEXT_SCALE`), insets (`EV_EDGES`) and the platform text editor events (`EV_EDIT`, `EV_SUBMIT`, `EV_EDITOR_HEIGHT`, `EV_ACCESS`, `EV_ACCESS_ACTION`) arrive through `blood_android_event`; `core/port/system.blood` decodes the first two into typed values and `core/app/main.blood` owns the editor and reader projections.

### 5.2 Payloads of the DB ops

| Part | Layout |
| --- | --- |
| Text, bytes | Length u32, then UTF-8 or bytes |
| Value | Tag u8, then: 0 null, nothing; 1 integer, i64; 2 text; 3 bytes |
| Statement | SQL as text, number of values u16, values |

| Op | Request | Result |
| --- | --- | --- |
| `db.exec` | One statement | Changed rows, u64 |
| `db.query` | One statement | Columns u16, rows u32, then the values row by row |
| `db.tx` | Number of statements u16, statements | Changed rows, u64 |
| `db.migrate` | As `db.tx` | As `db.tx` |
| `db.discard` | Empty | Empty; the damaged file and sidecars are moved aside |

There is no floating-point value: a query that returns one ends in `fail`. The number of changed rows means something only after insert, update and delete.

### 5.3 Payloads of the NET ops

`core/port/net.blood` and `net/NetCodec.java` (D-44). Text and bytes are laid out as in §5.2.

| Op | Payload |
| --- | --- |
| `net.http`, `net.socket` | Flags u8 (1: hand over server-sent events), silence allowed in milliseconds u32, method, URL, number of headers u16, name and value of each, body. A socket has the method `GET` and no body |
| `net.head` | Status u16, number of headers u16, name in lower case and value of each |
| `net.chunk` | Bytes of the body |
| `net.events` | Number of events u16; id, name and data of each |
| `net.taken` | Bytes of payload that Blood has taken, u32 |
| `net.send`, `net.message` | Kind u8 (1 text, 2 binary, 8 close), then the bytes |

An exchange is `net.head`, then `net.chunk` or `net.events`, then `system.done` or `system.fail`. Java stops reading from the server while 1 MiB waits for `net.taken`. A redirect arrives as an answer and is not followed. Comments and heartbeats of a stream never reach Blood.

### 5.4 Payloads of the VAULT ops

`core/port/vault.blood` and `vault/VaultCodec.java`. The first three have the same layout: key name, place, value.

| Op | Request | Result |
| --- | --- | --- |
| `vault.seal` | Key name (the source id), place `table.column.row`, plain bytes | Sealed bytes |
| `vault.open` | The same with sealed bytes | Plain bytes, or `CORRUPT` |
| `vault.forget` | Key name; place and value empty | Empty; what the key sealed can never be opened again |
| `vault.random` | No common layout: 4 bytes, little endian, how many bytes are wanted, 1 to 64 | That many bytes from the secure generator of the system |

### 5.5 Payloads of the FILE ops

`core/port/file.blood` and `files/PickCodec.java` (D-46). `file.pick` carries the most bytes that Blood takes, u32. The system's document chooser opens. `done` has the name, the type and the bytes of the file, or nothing when the user chose none. A larger file ends in `TOO_LARGE` and is not read to its end. The app is covered meanwhile.

`files/ImageCodec.java`, `files/SaveCodec.java` and `files/Parts.java` (D-48). Numbers are u32.

| Op | Number | Payload | `done` |
| --- | --- | --- | --- |
| `file.decode` | 65 | Bytes of the picture, longest side, most pixels | Width, height, then red, green, blue and alpha of every pixel, not premultiplied |
| `file.part` | 66 | Bytes that belong to the open request with this id. No answer of its own | – |
| `file.save` | 67 | Bytes of the file, then its name and its type, each with its length | `1` when it was written, nothing when the user chose no place |

The bytes follow the request in `file.part`, because one body holds 4 MiB. More bytes than announced end the request. A damaged part ends it too.

**From a source to the screen.** Blood decides which pictures are needed, Java only decodes.

1. After each frame `core/app/main.blood` compares the pictures that the frame has shown with `state/picture`. Only a difference leads to work, so a screen at rest does nothing.
2. `state/picture` asks for at most two at a time (`ReadMedia`). The runner takes the bytes from the adapter, passes them to `file.decode` and keeps the pixels until the end of the event. Neither bytes nor pixels enter the state, which is copied for every frame.
3. The app gives the pixels to the toolkit and holds the number it gets. When the state lets go of a picture, the app gives the number back.

| Limit | Value | Enforced in |
| --- | --- | --- |
| Types | PNG, JPEG, WebP and GIF (its first picture), by their first bytes and not by their name | Java |
| Encoded | 8 MiB | Blood and Java |
| Source size | 40,000,000 pixels; more is refused before decoding | Java |
| Decoded | 786,432 pixels (3 MiB) and 2,048 on the longer side; a larger picture is scaled down | Asked by Blood, done by Java, checked again by Blood |
| Held at once | 15 MiB of the 16 MiB of the toolkit. What was seen longest ago goes first, what is on the screen never does | `state/picture` |

### 5.6 Payloads of the CAMERA ops

`core/port/camera.blood` and `media/ScanCodec.java` (D-80 to D-84).

| Op | Payload |
| --- | --- |
| `camera.scan` | u8: 1 when the user may be asked for the camera, else 0. It has no good end: it ends in `CANCELLED`, `DENIED`, `BLOCKED`, `MISSING` or `UNAVAILABLE` |
| `camera.state` | u8: 0 while the system asks the user, 1 when the picture is on the screen, 2 when the camera also has a light |
| `camera.text` | The text of a code, UTF-8, at most 4,096 bytes. Empty for a code without a text of use. The same text is not sent twice in a row |
| `camera.place` | Left, top, width, height and corner in sixteenths of a dp, u32. Without width or height the picture is hidden |
| `camera.torch` | u8: 1 to switch the light on, else 0 |

`state/scan.wants_camera` alone decides whether a scan is open; the runner starts or cancels it after each message. After each frame `core/app/main.blood` tells the place of `fields.scan_picture`, and only when it has changed.

### 5.7 Payloads of the WIDGET ops

`core/port/widget.blood` and `surface/WidgetCodec.java` (D-131). Lengths are u32 in 64ths of a dp. `widget.changed` and `widget.open` belong to the bridge of the app; the others to a headless run, which has frames, requests and limits of its own of the same form.

| Op | Direction | Payload |
| --- | --- | --- |
| `widget.show` | Event to the run; starts it | u8 flags: 1 the phone is dark, 2 two pictures are possible. Minutes east of UTC + 1,440, u32. Font scale in 64ths, u32. u8 count of sizes, 1 to 4; width and height of each |
| `widget.measure` | Request to Java | u16 count, at most 256. Of each: font file (empty: the monospace face), size, text, tail, room (`0xFFFFFFFF`: no limit) |
| its `done` | Answer | u16 count. Of each: width, characters kept, ascent, descent. When the text is wider than its room, the longest beginning that fits with the tail |
| `widget.paint` | Event to Java; ends the run | u8 count. Of each picture: u8 place in the sizes, u8 shown (0 always, 1 while the phone is light, 2 dark), u32 length and display list. No picture: keep the old one. One frame, so at most 256 KiB |
| `widget.changed` | Event from the app | Empty. What the widgets read has been saved |
| `widget.open` | Event to the app | The place that was pressed, UTF-8 (§11) |

The display list has a version of its own and is described in `core/surface/displaylist.blood`: fonts, filled and stroked paths, lines of text, and places that can be pressed, each with a label for TalkBack and a target. Both sides refuse a list that breaks a limit.

A run is `WIDGET_SHOW` → read `meta` → lay out and measure, in one to four rounds → `WIDGET_PAINT`. `core/app/widget.blood` holds it, and `bridge/Headless.java` drives it on the thread `widget`, for at most 8 s.

## 6. Threads

| Thread | Work | Must not |
| --- | --- | --- |
| `main` | Activity, input, system callbacks | Block, parse, touch SQLite |
| `hub-ui` | Blood layout and drawing | Decode protocols |
| `hub-core` | Reducers, adapters, store commands | Draw or wait for I/O |
| `net-<n>` | Sockets and TLS | Interpret bodies |
| `db` | All SQLite, one writer | Network |
| `files` | Reading one chosen file, then it ends | Keep a copy |
| `widget` | A headless run of Blood and the painting of its lists; it ends when nothing waits | Touch the state of the app |
| `asr` | Speech recognition | Run without an active recording |

`hub-core` publishes immutable snapshots with revision counters; `hub-ui` reads the newest one. Whether the pinned Blood version supports this split is **[U]** and is an M0 spike. The fallback is one Blood thread with decoding cut into slices of at most 2 ms.

## 7. State and data flow

```text
input ──► Msg ──► reducer ──► new state ──► frame (only if a visible revision changed)
                     └─────► commands ──► adapter / store / port ──► Event ──► Msg
```

**Runner.** `core/app/runner.blood` is the only place that carries out commands. It hands adapter needs to the network, seals and keeps credentials, stores the index and collects frames for Java in an outbox. It has no surface, so host tests run it whole. A sign-in at an address that a source of the same adapter has already becomes that source; one that is kept and only tells its addresses again stays itself (D-61). Bridge frames reach it outside the frame loop; the view is asked to draw only when a visible revision changed or a timer is new.

**Start.** Open the database → read sources, open requests and session index → draw the cached Hub with its age → connect sources in parallel. No screen waits for the network.

**Source state.** `idle · connecting · live · stale(age) · needs_sign_in · refused(reason)`. `stale` stores the time of the last contact, and the age is computed when it is shown. Sources are independent; one failure never blocks Home. The first reconnect stays quiet for 5 s. Backoff runs from 1 s to 60 s with jitter and restarts at once when the network returns.

**Stream gap.** Event streams are treated as volatile. After any gap the adapter re-reads state and merges by stable id. It never assumes that missed events will arrive.

**Order.** Needs you → working → new replies → failed → idle. Row order is held while a list is visible and re-sorted on return.

**Outbox.** Not built as a table (D-46): a draft is kept until its source has the prompt, and nothing is sent later by itself. The plan was: `draft → queued → sending → sent | not_sent | unconfirmed`. Each prompt has a client id. `unconfirmed` is checked against the source before any resend; with no way to check, the user decides. Approvals never enter the outbox (I-8), and neither do changes to tools, terminal input or remote control.

## 8. Storage

One file, `openhub.db`, WAL mode, schema version in `meta` (D-09).

| Table | Content | Sealed |
| --- | --- | --- |
| `meta` | Schema version, settings, including the appearance mode (dark when not set, D-31) and the user's accent for light and dark when set (D-30), and what the Attention widget shows, `surface.attention` (D-131) | – |
| `sources` | Name, adapter id, capabilities, alert mode, last contact | Credential column |
| `addresses` | Candidate URLs per source, last good one, encrypted-transport flag | – |
| `projects`, `sessions` | Neutral rows: title, state, unread, last activity | – |
| `requests` | Open approvals and questions of a source, as one body | Body |
| `transcripts` | The end of a transcript and its queue, as one body: newest 30 sessions of a source, 200 blocks, 400 KB | Body |
| `items` (M4) | Tools and other managed things: kind, name, state, revision | Details |
| `drafts` | Unsent text, without its files. Never what is typed into a form (D-51) | Body |
| `terminal_access`, `change_access` | Ids of the sources the user allowed that for | – |
| `looks` | How a session, or all from one source, look on this phone: body, eyes, surface, colour, name | – |
| `links` | A text went from one session to another: both ids, time, how it ended. Never the text | – |
| `activity_days` | Finished and failed turns seen by this phone | – |
| `push_routes` | Push instance, `ref`, peer key, expiry | Keys |

- Terminal, voice and screen streams are not stored.
- Titles, folder names and item names are app-private but not sealed, because lists and widgets need them before the vault opens. Sealed bodies cannot be searched in SQL: local search covers titles; full-text search is asked of the source.
- Migrations run in one transaction on a copy; the old file is replaced only on success. `db.migrate` closes the database, which empties its write-ahead log, copies the file, runs the statements on the copy, syncs it and renames it over the old file.
- Schema version 1 (M0) has `meta`, `sources`, `projects` and `sessions`. Version 2 (D-44) adds `sources.credential`, which is sealed and belongs to the adapter, and `addresses` with the source, a position and the URL. Version 3 (D-46) adds `transcripts`, `drafts` and `requests`, all removed with their source. Version 4 (D-47) adds `terminal_access` and version 5 (D-50) `change_access`: the sources whose terminals this phone may use, and those where it may change the computer. Version 6 (D-52) adds folder, parent and origin to `sessions`. Version 7 (D-110) adds `looks` and version 8 (D-112) `links`, both removed with their source. The other tables come as later versions.
- SQL is limited to the SQLite of Android 10 (3.22): no upsert, `RETURNING`, `STRICT` or `DROP COLUMN`.
- Removing a source deletes its rows, its vault key and its push route.

## 9. Background and system surfaces

| Mode | Runs | Used when |
| --- | --- | --- |
| Link (M3) | `HubLinkService` holds one light attention stream per source | The user turned on "Stay connected" |
| Push (M4) | Nothing persistent. A push event starts headless Blood, which opens it and posts a notification | The source can send it, and a test message has arrived at the endpoint |
| Refresh | Periodic job, 15-minute platform minimum | Always, as a safety net |

- None of the three is built yet. Link comes first and push is an option (D-114). A notification opens the app and never answers a request (D-115).
- The push wire format and its limits are in [ADAPTERS.md](ADAPTERS.md) §5.4.
- Headless Blood (`core/app/headless.blood`) uses the same reducers without a surface. Spike S-2 verified this path from a service, without a GPU context (D-37); a widget has its text measured by Java (D-131). Rules must not move silently into Java.
- Generic text for a push that cannot be opened is prepared by Blood in advance and stored, so Java still invents no wording.
- Widgets: Blood produces a display list, `WidgetPainter` rasterises it, RemoteViews hosts the bitmap and tap regions (D-10). Every widget shows the time of its data and only opens the app. The app saves the facts when it is left; a headless run paints them (D-131). Nothing paints on a clock (`updatePeriodMillis` is 0).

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

- `openhub://open?source=<id>&session=<id>&request=<id>` carries local ids only: no address, title or token. An unknown id opens Hub with a notice. Today `core/model/place.blood` reads two forms, `openhub://open` and the one with a source and a session, and refuses every other text; an unknown session opens the Hub, still without the notice (D-131).
- Pairing links and QR codes are parsed by adapters. The registry asks each adapter whether it recognises the text; two matches ask the user.

## 12. Failure behaviour

| Event | Result |
| --- | --- |
| Process killed | State is rebuilt from the store; `sending` rows become `unconfirmed` |
| Database unreadable | The file is kept aside, a fresh one is created, and the user is told |
| Vault key lost | Affected sources need sign-in; sealed cache is dropped |
| GPU surface lost | Surface is recreated; state is untouched |
| Unknown block or field | `Block.Unknown` with a readable summary; the field is dropped |
