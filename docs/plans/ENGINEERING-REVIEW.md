# Engineering review: native transport and client plan

Reviewed at `a25ef2b` by reading only; no tests or app were run. "DSH" marks files in the DSH source tree.

## 1. Code review

### P0: fix before any UI uses these classes

1. **No TLS hostname check** (`DshSocket:72-75`). `SSLSocket` validates only the chain, so any publicly trusted certificate can impersonate the server and receive the cookie. Set `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")` before the handshake.
2. **Credentials cross origins** (`DshHttp:171-198`, `DshLogin:133`). Cookies go to any redirect target, including https→http; 307/308 also resends the password, and a form action may name another host. Restrict cookies and bodies to the base origin. Allow only a same-host http→https upgrade, adopted as the new base.
3. **Reconnect always fails** (`DshClient:56-68`). After a drop the old transport is reused and `DshSocket:59` throws. Create one socket per attempt with current cookies and a generation number that rejects late callbacks.
4. **Correct gateway password looks wrong** (`DshLogin:83-88`). If DSH still needs its own sign-in, it answers 401 `text/plain` (DSH `browser-auth.ts:584`), and the cached gateway form is returned. Return `DSH_LOGIN` instead.

### P1

5. `build-apk.sh:71` runs only `PolicyTest`; no script runs the transport tests.
6. `DshClient:38-39`: `streams` and `nextStream` are used from several threads without a lock.
7. `DshSocket:196`: listeners run on the reader thread. An unchecked exception kills the app; slow work delays pongs, and DSH pings every 2 s by default and terminates unresponsive sockets.
8. `DshHttp:133`: RPC follows redirects, so an expired gateway session returns login HTML and reports `rpc/bad-json`. Never redirect RPC; report sign-in.
9. `DshHttp:142`, `DshClient:92`: `Json.parse` stops at 1 Mi characters, while transports accept 16 MiB. Large lists fail as malformed.
10. `DshHttp:95,171`: a form action with a space or a redirect to `file:` throws an unchecked exception.
11. `DshLogin:112`: `assets/index-` matches any Vite site. Confirm `READY` with an authenticated `session/list`.
12. `DshSocket:66-102`: a failed handshake leaks the socket, and `close()` cannot abort a pending connect.
13. `DshSocket:106` hides the HTTP status; `DshHttp:203` does not say whether a failed POST may have arrived.
14. `DshSocket:230`: sending on the main thread throws an uncaught exception; stalled writes have no timeout.

### P2

- `DshSocket:266`: `closed` is set first, so the close frame is never sent; `close()` can then block for 500 ms.
- Invalid control frames, reserved bits and masked server frames are accepted. `DshSocketTest` itself sends ping and close with FIN=0; fix both together.
- `DshClient:105`: errors end a DSH stream, but its id stays mapped.
- `DshHttp:288-299`: a past `Expires` overrides a valid `Max-Age`. Line 343 deletes the jar before renaming.
- `DshSocket:67` tries one DNS address and ignores the system proxy.
- `DshClientTest` has a check ending in `|| true`.

No API-level problem found for minSdk 28.

**Missing tests:** wrong-host certificate, cross-origin redirect, http→https, RPC redirect, DSH 401 after gateway login, reconnect, concurrent open/cancel, refused upgrade, 16/64-bit frame lengths, bodies over 1 MiB, cookie expiry.

## 2. Engineering approach

**Layers.** Blood draws and sends intents. `HarnessHost` owns connections. Adapters turn wire data into normalized batches. `Store` is the only source for lists. Blood never sees wire frames or cookies.

**Testability.** Transport, decoders, reducers and codecs stay free of Android imports and run on the host JVM. Device tests cover SQLite, Keystore, lifecycle and Blood.

**Fake server.** Add `FakeDshServer.java` on `ServerSocket`, because the JDK `HttpServer` cannot upgrade. One port serves HTTP, WebSocket and TLS with a path prefix, gateway form, token, pairing, scripted streams and faults (delay, mid-frame drop, 401, redirect, oversized body). Inject the `SSLSocketFactory` for tests only. Replay fixtures recorded from real DSH, tagged by version.

**Threading.** One serial executor per server owns client state and writes; a small pool runs blocking HTTP. The reader only answers pings and enqueues. If the bounded queue overflows, close and resync from a snapshot; never drop deltas silently. `Store` keeps its single writer. Coalesce updates to one per frame before posting to Blood.

**Failure classes**, each with one action:

- Offline, DNS, timeout, server 5xx: keep cache, retry with backoff.
- Certificate: stop; no bypass.
- Gateway sign-in, wrong password, DSH sign-in, expired link, pairing pending or denied: repair in place.
- Not a DSH server, unsupported version: edit address or open Web view.
- Request rejected: show DSH's bounded message.
- Outcome unknown: "Not confirmed".

**Security.** Encrypt the jar with Keystore. Warn before sending a password over http. Keep passwords and token links out of `Model.snapshot`, `Store`, logs and widgets. Bound every id, string, list and depth. Log codes only.

**Budgets (proposed, measure on device).** Cached Home within 300 ms of the first surface; no main-thread I/O; 64 KiB per Blood event; close the mux 30 s after backgrounding, since 2 s pings keep the radio awake.

**Conventions.** Append-only op and event codes, one failure enum shared by Java and Blood, a regression test per fix.

**Other harnesses.** `HarnessAdapter` exposes connect, list, follow, prompt, stop, answer and `capabilities`. Unknown events become a generic row. Every adapter passes one contract test. `check.sh` rejects harness names in `core/*.blood` outside a label/icon table.

## 3. Development plan

### N1: connect, Home, sessions

1. Fix items 1–14. Run every `*Test` in `build-apk.sh`. Add `FakeDshServer`.
2. `StoreSchema` v2: `harness`, `adapter_id`, `capabilities`. `Store.onUpgrade` currently **throws**, so write the migration first and test v1→v2 with Python `sqlite3`.
3. Add `HarnessAdapter`, `DshAdapter`, `HarnessHost` and `DshDecode`. `SessionMerge.parseMessage` expects page-bridge messages, not DSH frames; `DshDecode` converts them. Reuse `SessionSync` backoff.
4. Add `CookieBridge`: import existing WebView cookies so 0.0.3 users stay signed in, and export native cookies for the fallback. The jar must keep cookie attributes. Clear both jars on removal.
5. Blood: extend `Screen`, `Failure`, `Request` and `Msg` in `core/model.blood`; add `core/connect.blood` and `core/remote_home.blood`; extend `app/host.blood`, `NativeBridge` and `MainActivity`.

**Accept:** gateway plus token login without WebView; cached Home offline; recovery after a network switch; 0.0.3 upgrade keeps servers and sign-in; wrong-host certificate refused. Sessions may still open in Web view.

### N2: chat, then approvals

1. `DshTranscript` (pure reducer), `TranscriptCodec`, schema v3 for bounded transcripts, drafts and outbox.
2. `core/chat.blood`, `core/composer.blood`, `core/markdown.blood`: stream, send, stop, new session.
3. Outbox: DSH already deduplicates by `requestId` (DSH `commands.ts:355`). Persist the id before sending and reuse it on retry.
4. `core/approval.blood`: open `$events` only for a visible session; close it on pause; drop cards on cancel or a new `clientId`.

**Accept:** a mid-stream drop loses and repeats nothing; a retried prompt appears once; a native approval shows as resolved in DSH Web.

### N3: widgets, voice, hub

1. Feed `WidgetSnapshot` from `Store`; send `VoiceController` text to the composer.
2. Add `OpenCodeAdapter` and the shared contract test.

**Accept:** two harnesses use the same screens; widgets work with the app closed.

**Defer:** attachments, model picker, push, Claude Code/Codex gateway, tablet layout.

## 4. Top 5 risks and changes

1. Transport is not ready for UI; fix it first.
2. New Store columns crash upgrades without a migration.
3. Native and WebView sign-in are separate, and QR tickets are single-use; add `CookieBridge`.
4. The build skips most Java tests; run them all.
5. N2 is the largest risk; ship chat before approvals and keep Web view until parity.
