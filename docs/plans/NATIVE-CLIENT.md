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
- N2: native session chat: `session/follow` snapshot/stream, prompt/cancel/new/rename, native transcript rendering, native approvals/questions (`$events` + result), model picker, search, unread handling.
- N3: widgets fed from Store, TinyASR voice dictation into native composer, durable asset cache optional (WebView fallback), harness adapter abstraction + OpenCode adapter, multi-harness Connect UI.
- N4: parity polish, background sync, notifications, tests/QA/low-speed matrix, release.

## Constraints/tests
- Keep Blood for every native pixel; Java only transport/persistence/platform (WebSocket/audio/widgets).
- Security: server-origin checks, no secrets in logs/widgets, TLS fatal errors, untrusted page-free API input validation.
- Tests: pure protocol/JSON/merge/login parsing on host JVM; end-to-end against a local fake DSH HTTP+WS server; real DSH device test via Agent Phone; regression for 0.0.3 native panels, QR scan, voice, widgets.
