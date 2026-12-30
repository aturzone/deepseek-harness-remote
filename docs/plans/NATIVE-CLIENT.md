# Native Blood DSH client and harness hub — architecture

Decision (2026-12-29): the remote UI itself must be native Blood. WebView is a temporary fallback for features not yet native, not the product surface. DSH is the first harness; the same shell becomes a remote hub for other harnesses through adapters.

## Why
WebView adds load time (DSH 4.32 MB gzip boot), WebView DOM/render lag in drawers/side panels, and inherits a second design system. Native Blood owns frames, input, motion, memory and state; data comes from DSH's own remote protocol rather than a scraped page.

## DSH protocol facts (verified in DSH source, docs/research/03)
- Unary: `POST <base>api/<ns>/<method>`, JSON envelope `{"type":"client-request","rpcId":"...","method":"ns/method","payload":{"args":{...}}}`; reply `server-response` with `result.ok/value|error`. `args` keyed by method parameter (`request` for session/workspace methods).
- Streams: one WebSocket `<base>api/remote.mux`; open `{"type":"open","streamId":"s1","endpoint":"workspace/follow","payload":{"args":{}}}`, frames `item|error|end`; cancel by `streamId`. Server pings; answer pongs.
- Auth: HttpOnly cookie `dsh-auth-*` (token link `/?token=...`) or `dsh-remote-*` (QR login/pairing), bound to scheme+host; same-origin checks on Host/Origin/Sec-Fetch-Site. Gateway in front (remote-access edge) may add its own cookie login form (currently only WebView).
- Data: `session/list` → summaries (`sessionId`, `updatedAt`, `running`, `blank`, `origin`, `cwd`, `projections.values.title`). `workspace/follow` stream → baseline items (workspaceId, path, title, sessionIds, pinned/archived) then deltas. `sessionStatus/follow` → read state (unread = manualUnread || completedTurn > readTurn). `session/control` → projections/titles. `session/follow {request:{address:{sessionId},maxMessages?,turnWindow?,activate?,assistantStream:true}}` → snapshot {header,cursor,records,projections,assistantStream} + event records + assistant-stream start/chunk/end. `session/events` for history pages. `session/state` passive state (running, queue, pendingInput approval/question/other). `session/create`, `session/prompt {requestId,sessionId,mode,content:[text]}`, `session/cancel`, `session/rename`, `workspace/*`, `sessionStatus/mark`, `session/search` (0.3) / `session/searchStream` (0.4). `$events` carries approvals/questions; never open it passively; answer via `api/$events/result` only when implementing native approval UI.
- Session is not in a URL; DSH Web stores `localStorage["dsh.sessions.current"]` and opens sidebar row clicks. Native client has no such limit; it tracks sessionId itself.

## Native layers
1. **Java transport** (`DshHttp`, `DshSocket`, `DshLogin`, `DshClient`):
   - Per-server cookie jar persisted app-private; no cookies/tokens in logs/widgets.
   - Native TLS (system trust, hostname verification), redirect handling, GET/POST JSON, Form posts for gateway login, token-link redemption; HttpOnly cookies captured from Set-Cookie.
   - Native RFC6455 WebSocket over TLS (no external deps): Upgrade with Cookie/Origin, text frames, fragmentation, ping/pong/close, max message cap; optional permessage-deflate not negotiated (server sends uncompressed without extension).
   - Native login flow: parse gateway login HTML form (username/password) → native Blood login screen; after gateway, token link/pairing flow; native Qr login link redemption; pairing request/status polling and native "waiting for approval" screen. Fallback: one-time hidden WebView auth bridge only for exotic SSO, never for normal use.
   - RPC client: envelope builder/parser using `Json`; stream mux manager with reconnect/backoff; typed event decoders into existing `SessionMerge`/`Store`.
2. **Native data/memory**: extend `Store` (SQLite) as the single source of truth for servers, workspaces, sessions, read/unread/running/pending states, transcripts (optional bounded cache), widgets snapshot. Draw immediately from cache, then stale-while-revalidate from network. Server switch isolation; no second session/list unless stale/unknown.
3. **Blood UI (new native remote app shell)**:
   - **Connect** screen: server type (DSH first, hub-ready), address/link, QR scan, native gateway sign-in form, native pairing/token screens with clear error classes (expired link, wrong gateway password, certificate, offline, not a DSH server), remember session.
   - **Home/Workspaces**: workspace groups, pinned/recent sessions, running/unread/needs-input badges; native search; new session; server switcher/manage; quick actions. Opens instantly from Store cache.
   - **Session (chat)**: native transcript renderer for DSH wire events: user/assistant text, thinking blocks, tool call/result cards, errors/status; streaming assistant frame merge; composer with multiline input, send/queue/steer, stop, model/preset pickers (native API later); approvals/questions native cards via `$events` (guarded); markdown/rich text subset; copy/select; attachments later. Until parity, an explicit "Open Web view" fallback per session/server.
   - **Motion/design**: DSH dark monochrome tokens, native drawer/quick panels already shipped in 0.0.3; native session transitions; no WebView timings.
4. **Harness abstraction (future hub)**: `HarnessAdapter` interface (connect/auth, workspaces/sessions, transcript stream, prompt/stop, approvals, capabilities), DSH adapter first; adapters for OpenCode (`pair` link/localStorage token + API), Claude Code (claude.ai/code Remote Control/cloud or gateway via terminal), Codex (cloud/CLI app-server), Gemini/Aider/Cursor via ACP/PTY gateway; profile registry in Add/Connect with harness icon, capabilities, login flow, fallback URL. The Blood shell and Store are harness-agnostic (`harness` column in servers, adapter id); widgets/voice shared.

## Delivery phases
- N1 (next): Java native transport + DSH auth/login (gateway form + token link) + native Blood Connect screen; fetch `session/list` + `workspace/follow` + status/control; native workspace/session list and open session; existing 0.0.3 drawer gains workspace/session sections. WebView remains optional fallback button.
- N2 (N2a is implemented, see `NATIVE-CHAT.md`; approvals, questions, saved transcripts and the outbox are too, see `N2B.md`): native session chat: `session/follow` snapshot/stream, prompt/cancel/new/rename, native transcript rendering, native approvals/questions (`$events` + result), model picker, search, unread handling.
- N3: widgets fed from Store, TinyASR voice dictation into native composer (done, see [VOICE.md](VOICE.md)), durable asset cache optional (WebView fallback), harness adapter abstraction + OpenCode adapter, multi-harness Connect UI.
- N4: parity polish, background sync, notifications, tests/QA/low-speed matrix, release.

## Start and notifications

**Early connection.** The first screen comes from the saved list. After the first frame Blood sends `OP_PREWARM` (40) with the current server when the server list is shown, the server is native and `prewarm` is on; id 0 cancels. With a native server open at launch, Blood connects as before and no early connection is made. `HarnessHost` then reads the saved rows and the last transcript and makes a quiet `Connection`, which `HarnessWarm` keeps from posting to Blood. `connect` for the same server and address takes that connection over and replays its last state, so there is never a second socket. Without saved cookies nothing is requested. A quiet connection never takes the sign-in of the web view, is over at the first sign-in question or connection failure, and is closed when the app is hidden or a page opens. After a failure to reach the server it is made again only when the app comes back; after a sign-in question, not until the user opens the server.

**No false loading state.** Home draws nothing until the saved rows are read, and a session shows placeholders only after the Store has answered that there is no transcript. `adb shell setprop log.tag.DshStart DEBUG` turns on one log line for the first saved rows and one for the first connection, with the time since the start and no names.

**Notifications.** `HarnessNotices` reads the batches of the open connection and decides; `HarnessNotifier` shows the result. It asks the server for nothing and `$events` is not opened for it.

- Told are: requests that waited when the user left, a new pending input, and a run that stops or fails. Lists and baselines are the state of before and are never told.
- Changes are collected for 1.5 s. A session gets one notification of each kind per absence, at most 8 sessions get any, and the id of an approval or question is told once while the process lives, so a repeated `$events` item is silent.
- What was answered, read or started again in the meantime is left out, as are child sessions.
- Two channels, **A session needs you** and **A session has finished**, grouped by server. The link has only ids and goes through `Links`. Returning to the native screens of the server removes its notifications.
- `OP_NOTIFY` (41) asks Android for the permission after the user turned the switch on; `ON_NOTIFY` (29) answers `on` or `off`, and `off` turns the switch back.

**Limits.** The connection closes 30 s after the app is hidden, and nothing is told after that. Android can freeze or end the process earlier. A background service or periodic work is not used: Android runs the latter at most every 15 minutes, so an approval would come too late. Real push needs a relay on the computer. Opening the QR scanner of the app also counts as leaving it.

**Other harnesses.** See [HARNESS-PROFILES.md](HARNESS-PROFILES.md).

## Constraints/tests
- Keep Blood for every native pixel; Java only transport/persistence/platform (WebSocket/audio/widgets).
- Security: server-origin checks, no secrets in logs/widgets, TLS fatal errors, untrusted page-free API input validation.
- Tests: pure protocol/JSON/merge/login parsing on host JVM; end-to-end against a local fake DSH HTTP+WS server; real DSH device test via Agent Phone; regression for 0.0.3 native panels, QR scan, voice, widgets.

## OpenBot and OpenCode remote UI/UX review — plan update (2026-12-29)

Legend: **[V]** read in source or official page, **[I]** inferred, **[U]** not verified. No app was run; store pages returned no readable content, so screenshots and ratings are **[U]**.

### 1. Findings

**OpenBot.** The name is ambiguous. The closest match is `openbot-hub/openbot` (commit `78ec5b91`, v0.96.9): a local-first desktop workspace for Codex, Claude Code, Gemini, Grok and others, with a mobile app (`run.openbot.mobile`). `CopilotKit/OpenBot` is a different product and was not reviewed.

- **Type [V]:** Expo/React Native with native navigation, not a WebView. Providers run on the host; the phone speaks one Team API over WebRTC (`rpc`, `events`, `files` channels) with an end-to-end encrypted WebSocket relay as fallback.
- **License [V]:** PolyForm Noncommercial 1.0.0. Take ideas only; copy no code, assets or strings.
- **Start and offline [V]:** encrypted per-server cache, small index read first, chat pages second. The list shows at once and the first reconnect stays quiet for 5 s. Then one status line shows the retry countdown, "Saved copy" and "Try now"; the list stays.
- **Outbox [V]:** the composer works offline. Messages persist, send in order, and carry a client ID against duplicates. "Not sent" and "Not confirmed" are separate states.
- **Lists [V]:** needs the user → working → new replies → failed → waiting. Order is held while the screen is open, so a row cannot move under the finger.
- **Chat [V]:** inline approval cards (allow, deny, allow for this request), inline question forms, grouped activity rows, queue, context usage. Word reveal stops above 2,000 characters.
- **Motion [V]:** one drawer progress value follows the finger and settles on a critically damped spring without bounce; only transform and opacity animate. State sheets: 120 ms in, 80 ms out. Search: 220 ms in, 160 ms out. Reduced motion is honored.
- **Platform [V]:** widgets, quick actions, share target, app lock, WorkManager refresh, dictation, voice calls, Android assistant panel.

**OpenCode.** Details are in `docs/research/01-opencode-deep.md`; this review adds:

- **An official mobile app exists [V]** (`opencode.ai/mobile`; App Store, Google Play `ai.opencode.mobilecode`). This replaces the [U] entry in research 01 §1.10. It controls sessions on the computer and is voice-first: call a session and hear the answer.
- **Implementation [U]:** native or web rendering, widgets, tablet layout and motion values.
- **Still relevant [V]:** multi-address QR, named failure classes, in-place sign-in repair, one search across servers, skeleton from the saved layout, state re-read after a stream gap.

**Conclusion.** Both products keep execution on the host and treat the phone as a fast, cached control surface. Our openings are widgets fed from real state, one hub without a vendor account, and approvals as the primary phone task.

### 2. Plan changes

| Phase | Change | Priority |
| --- | --- | --- |
| N1 | **Keep** Java transport, gateway form, token link, native lists | P0 |
| N1 | **Add** failure classes, each with one message and one action; repair an expired sign-in without deleting the server | P0 |
| N1 | **Add** cache-first start: server, workspace and session index first, transcripts later; quiet reconnect for 5 s | P0 |
| N1 | **Move from N3** the `harness`, `adapterId` and `capabilities` columns and the `HarnessAdapter` interface, with DSH as the only implementation; this avoids a later Store migration | P0 |
| N1 | **Add** Keystore-encrypted cookie jar and `dshremote://open?server=&session=` routing | P1 |
| N1 | **Change** the hidden WebView auth bridge to a visible sign-in page, used only when the gateway form is not recognized | P1 |
| N2a | **Split** N2. First: transcript, streaming, prompt, stop, new session, drafts, unread | P0 |
| N2b | **Then:** approvals and questions, queue/steer, model picker, search, rename | P0 for approvals, P1 for the rest |
| N2b | **Add** persistent outbox. First verify that DSH deduplicates `session/prompt` by `requestId`; until then never resend automatically after an unknown outcome | P1 |
| N3 | **Keep** widgets, TinyASR dictation, OpenCode adapter | P1 |
| N3 | **Change** the hub: direct adapters only for harnesses with a network API (DSH, OpenCode). Reach Claude Code, Codex, Gemini and others through one host-side gateway (ACP first, PTY last), not one phone adapter each | P1 |
| N3 | **Add** notifications while connected and WorkManager refresh (moved from N4) | P1 |
| N3 | **Drop** the durable WebView asset cache; native screens remove its purpose | – |
| N4 | **Add** app lock, share target, app shortcuts, wide-window two-pane layout, reduced motion and TalkBack passes | P2 |
| N4 | **Decide** background push, which needs a host-side relay, and spoken replies. Voice calls stay out of scope | P2 |

Exit checks: N1 shows cached Home with networking off. N2a survives a socket drop mid-stream without lost or repeated text. N2b answers an approval natively and DSH Web shows it resolved. N3 runs the same screens on two harnesses with no harness checks in Blood code.

### 3. Native UX flow

**Connect.** First run offers **Scan QR code**, **Paste link** and **Enter address**. Probe, then show only the step needed: gateway sign-in, token redemption, or "Waiting for approval" with cancel. DSH QR tickets are single-use and last about 2 minutes by default, so redeem immediately and never retry a used one. Success opens Home directly.

**Home.** Top: server name with harness mark and one status line. Body: **Needs you**, **Running**, **Pinned**, then workspaces with recent sessions. Bottom, in thumb reach: search and **New session**. Hold row order while the screen is visible; re-sort on return. Cold start without cache uses a skeleton of this layout; "No sessions yet" appears only after a successful load.

**Session.** Open from cache at the last read position, then merge the live snapshot. Consecutive tool calls fold into one activity row; errors and pending requests never fold. Follow the stream only when already at the bottom, otherwise show **Jump to latest**. Composer: multiline field, attach and microphone slots, model chip, and one primary button that changes between Send, Queue and Stop. Drafts are saved per session. **Open Web view** stays in the overflow menu until parity.

**Approvals.** `session/state` drives badges passively; open `$events` only for a visible session that can answer. The card names the tool, exact command or path, working directory and server. **Allow** and **Deny** are separate, equal-size buttons; never swipe to approve. Broader scopes appear only when DSH offers them. If the text is truncated, require the full view before Allow. Disable the card while sending, offline, or once answered elsewhere. Notifications open the card; they do not approve.

**Switching.** The left drawer lists servers with harness mark, status and attention count. Each server restores its own last session, scroll and draft. `capabilities` hides unsupported features; an unavailable server stays listed with its cause and **Try now**. Cross-server search reads the Store and labels results by server.

**Motion and interaction.** Starting values, to be tuned on device:

- Drawer and back gesture follow the finger, reversible at any point, no bounce.
- Screen change 220 ms in, 160 ms out; sheets 120 ms in, 80 ms out; offline dimming 280 ms.
- Animate transform and opacity only; no blur over moving content.
- Batch streamed text per frame; stop loops off-screen and in battery saver.
- Haptics for send, approval result and failure only.
- Dark monochrome from `core/tokens.blood`, no blue. State uses shape, weight and a label, never color alone.

**Top 8 ideas to adopt**

1. Cache-first Home with a quiet reconnect.
2. **Needs you** first, shared by Home, drawer, widgets and notifications.
3. Row order held while visible.
4. Inline approvals with exact command and server.
5. Outbox with distinct "Not sent" and "Not confirmed".
6. Failure classes with in-place repair.
7. Capability-driven screens plus one host gateway for non-network harnesses.
8. Finger-driven, interruptible motion with short exits.

**Do not copy:** OpenBot code or assets, mascots, backdrops, colored accents, glass effects, vendor accounts, WebRTC/TURN infrastructure or its large settings tree; OpenCode's WASM shell, `localStorage` tokens or voice-first home.

**Sources:** [OpenBot](https://github.com/openbot-hub/openbot) (`apps/mobile/DESIGN.md`, `apps/mobile/README.md`, `remote/README.md`), [OpenCode Mobile](https://opencode.ai/mobile), research 01.

## Harness-agnostic core — root architecture (2026-12-29)

The product is a **native harness hub**, not a WebView wrapper around any harness's own web UI.

- **No product JavaScript or embedded harness UI.** DSH's own web client is not part of the native path. `dsh_bridge.js`, `PageBridge`, `BridgeProtocol`, `PageHooks` and `SessionNav` were removed in 0.0.13 now that the native DSH client replaced that path; only `page_downloads.js` remains for file downloads in the optional WebView fallback. No JavaScript engine, DOM, or injectable bridge is allowed in a native adapter or native screen.
- **Blood owns the shared core.** Design tokens, motion, components, screen scaffolding, navigation, connect/error/loading states, workspace/session/transcript models, cache-first state machines, outbox/approvals UX, server/harness switcher, voice composer and accessibility live in one harness-agnostic Blood core. Every harness reuses this visual/functional core; harness-specific differences are adapter data (capabilities, login schema, icon/profile metadata, optional brand-free visual tweak in tokens), never a separate UI implementation or a second engine.
- **Adapters are protocol-only.** A `HarnessAdapter` turns a harness's native protocol (DSH RPC/WebSocket first; OpenCode, ACP/PTY gateway and others later) into one shared event/command model (`servers`, `workspaces`, `sessions`, `messages`, `status`, `approvals`, `capabilities`) and owns only authentication/transport mapping. Blood screens never branch on `if harness == ...`; they read capability flags. Adapters may share transport primitives (HTTP/TLS/WebSocket/cookies) but not UI.
- **Platform shim stays thin and logic-free.** Java remains only for Android platform APIs (Activity lifecycle, permissions, Keystore/secrets, SQLite binding, notifications, widgets RemoteViews host, audio capture, network/TLS/WebSocket primitives where Android provides them); C remains only for Blood's runtime/toolchain, its Android/Vulkan host and the tiny JNI bridge. Neither Java nor C contains product UI or harness domain workflows; all native pixels and state transitions are Blood. Moving protocol *logic* into Blood services is allowed as Blood's stdlib matures; keeping Android bindings in Java/C is an implementation detail, not an architecture exception.
- **C is not the app language.** "C + Blood" means Blood source compiled to native code through its C-based toolchain/runtime plus a small C FFI host; business logic is written in Blood. JS is not part of the product core at all.
- **Performance contract:** no multi-megabyte web app download to show a session list; cache-first SQLite renders immediately; network refreshes stale-while-revalidate; frames run only while motion is active; native screens have no DOM/JS/WebView dependency.
