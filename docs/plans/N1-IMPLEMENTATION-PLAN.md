# N1 implementation plan: native connect, Home, sessions

Reviewed at `4f3e68d`, plus the uncommitted Store v2 work in the tree. **[R]** = reproduced on JDK 21 by running the real classes against local plain-HTTP servers. **[C]** = found by reading code only. TLS, Android and the UI were not run. Java files are in `android/java/ir/aturzone/dshremote/`; "DSH" marks the DSH source tree.

## 1. Languages and layers

| Language | Where | Role |
|---|---|---|
| Blood | `core/*.blood`, `app/host.blood` | Native screens, state, animation, JNI exports |
| C | `app/native/bridge.c`, `app/android/host/*.c`, `voice/native/` | JNI bridge, Vulkan/text host, TinyASR |
| Java | `android/java/…`, `app/android/java/org/bloodlang/ui/` | Activity, transport, SQLite, WebView, camera, IME |
| JS | `android/res/raw/*.js`, inline in `WebShell.java:367-434` | WebView fallback only |

**Keep transport in Java.** It provides the system trust store, TLS updates, Keystore, `CookieManager`, network callbacks and tests that need no phone. The vendored Blood packages (`abi color gpu motion ui`) have no network or TLS, so moving to C or Blood means shipping a TLS library. It would not improve frame rate: network work never runs on the Blood thread.

**The two scripts**

- `dsh_bridge.js` reads sessions out of the DSH web page. Only `PageBridge.java:185` loads it, and nothing constructs `PageBridge`, so it ships but never runs. Delete both, with their tests, once `DshDecode` covers their cases (commit 4).
- `page_downloads.js` saves blob downloads from the WebView (`Downloads.java:131`). It stays as long as the WebView fallback does.

**Rules**

1. Blood sees normalized rows, states and failure codes, never DSH frames or cookies.
2. These stay free of `android.*`: `Json`, `Dsh*`, `CookieJar`, `HarnessAdapter`, `HarnessSession`, `SessionMerge`, `RowsCodec`, `SessionSync`, `StoreSchema`.
3. Only `CookieBridge` connects native code to `android.webkit`.
4. `scripts/check.sh` fails if a rule 2 file, `HarnessHost` or `Store` contains `android.webkit`, `R.raw.` or `evaluateJavascript`.

## 2. Check of the P0 fixes

**Fixed:** WebSocket hostname verification, cookies limited to the base origin, no RPC redirects, a new socket per connect, locked stream maps, plain-text DSH 401. No test file changed, so none has a regression test.

### P0

1. **DSH's own sign-in page is taken for a gateway [R].** `DshLogin:83-88`. Current DSH answers 401 with HTML whose `token-form` has `<input type="password" name="token">` (DSH `login-page.ts:159`). The result was `GATEWAY_FORM`, so the app would ask for a password and post it to DSH as a token. Fix: detect `id="token-form"` or `<dsh-device-pairing` before `parseForm`, and return `DSH_LOGIN`.
2. **QR links cannot be redeemed [C].** The link is `/?login=qr#<43 characters>`. DSH expects `POST <base>?login=qr`, `text/plain`, body = the fragment: 204 sets the cookie, 410 means used or expired. `DshLogin.begin` only sends GET.
3. **A late close kills the new connection [R].** `DshClient:58-76, 89-93`. `connect()` neither closes the old socket nor tags callbacks. When the old socket dropped, `isOpen()` became false and the new streams were cleared. A network switch can trigger this. Fix: a generation number per attempt; close the old transport; ignore older generations.
4. **`close()` during connect is undone [R].** `DshSocket:138` resets `closed`; the socket still answered pings afterwards. Fix: publish the raw socket before connecting, never reset `closed`, and check it after the handshake.
5. **`close()` blocks for 500 ms [R].** `DshClient:211` holds its lock while `DshSocket:274` joins the reader, which needs that lock. On the main thread, TLS writes can also throw `NetworkOnMainThreadException` [C]. Fix: no join; close only on the server's executor.
6. **The https upgrade is forgotten [C].** `DshHttp:111-116` changes `base` in memory, and `CookieJar` drops `Secure`. After a restart the saved `http://` address sends the cookie in cleartext. Fix: persist `secure_base`; never send a `Secure` cookie over http; make `base` volatile.
7. **An `http://` link is refused after the upgrade [R].** `DshHttp:108-119` returns `network/cross-origin`. Fix: rewrite same-host http links to the upgraded base before the check.

### P1

8. **The scanned token is lost after gateway login [R].** `DshLogin:69` reopens the link only if the result is still a gateway form. When the gateway redirected to `/`, the token was never sent. Fix: open the pending link exactly once after the gateway accepts.
9. **Wrong password is not distinct [R].** `DshLogin` has no code for it. On the JDK, a 401 form reply to the POST became `DSH_LOGIN`, because `setFixedLengthStreamingMode` (`DshHttp:223`) loses the error body; Android is unverified. Fix: buffer the form POST and return `WRONG_PASSWORD`. Keep streaming for RPC, since the platform may silently resend a buffered POST.
10. **RPC sign-in detection cannot run [R].** `DshHttp:164-171` throws `http/302` first. Map 401 and login redirects to `auth/sign-in`.
11. **Frames over 1 Mi characters are dropped [R].** `DshClient:100` uses the default `Json.parse` limit, and the connection still looks healthy. Match the 16 MiB transport limit; on a parse failure, close and resync.
12. **Silent stream loss [C].** `DshClient:84-86` ignores a null from `openStream`; `:113` keeps failed ids mapped. Reconnect when a baseline stream is lost.
13. **Callbacks run on the reader thread under the client lock [C].** Slow work delays pongs; an unchecked exception ends the app.
14. **Failed handshakes leak the socket [C].** `DshSocket:67-106` needs `try/finally`.
15. **403 and HTTP Basic look like DSH sign-in [C].** Check `WWW-Authenticate` and separate 403.
16. **`assets/index-` accepts any Vite site [C].** `DshLogin:114`. Declare `READY` only after an authenticated `session/list`.

P2: the close frame is never sent (`DshSocket:271`); a past `Expires` overrides `Max-Age`; the jar is deleted before the rename (`DshHttp:397`); `DshClientTest` has `|| true`; `DshSocketTest` sends control frames with FIN=0.

## 3. Implementation

### 3.1 `android/tests/FakeDshServer.java`

Built on `ServerSocket(0, 50, loopback)`, because the JDK `HttpServer` cannot upgrade to WebSocket. One port serves HTTP, WebSocket and optional TLS.

```java
final class FakeDshServer implements AutoCloseable {
  static Builder builder();  // prefix("/dsh/") gateway(user, pass, formStatus) token("T") qr("Q") pairing() tls(SSLContext)
  URI base();
  void onRpc(String method, Function<Map<?, ?>, Object> reply);
  void emit(String endpoint, Object value);
  void failStream(String endpoint, String code);
  void fault(String route, Fault fault);           // one-shot, FIFO per route
  Request await(String route); List<Request> requests();
  Peer awaitPeer(int index); int openPeers();
}
// Fault: status(n) redirect(url) hold(CountDownLatch) dropAfter(bytes) body(size) refuseUpgrade(n)
```

- **Sign-in:** `GET /?token=` gives 303, `Location: ./` and a `dsh-auth-*` cookie; `POST /?login=qr` gives 204 or 410. Without a cookie, `/` gives 401 with DSH's real page or, as an option, `text/plain`.
- **API:** `POST api/<ns>/<method>` and `api/remote.mux` require the cookie.
- **Pairing:** `POST pairing/request|status|cancel`, JSON `{id, secret}` (UUID v4; 32 random bytes, base64url). The ticket adds `{code, authority, sourceIp, expiresInMs, pollIntervalMs}`. Status is `pending|denied|cancelled|expired|completed`; `completed` sets the cookie; 429 means slow down.
- **Deterministic:** latches and an injected clock and scheduler, no `sleep`. Every wait has a limit that fails the test.
- **TLS:** `keytool` makes `localhost` and `wrong.test` certificates in a temp directory. `DshHttp` and `DshSocket` accept an `SSLSocketFactory` but no hostname verifier, so production cannot disable the check.

### 3.2 Store v2

The shipped 0.0.3 app never opens `Store`, so public users have no `dsh.db`; development installs may.

The working tree already sets `VERSION = 2` and adds `harness` (`'dsh'`), `adapter_id` (`''`, meaning the harness default) and `capabilities` (`''`, sorted and space-separated). I ran its SQL in memory on SQLite 3.46: a v1 row survived, and the migrated `servers` table equals a fresh one. API 28 has an older SQLite, so check a device.

**Add before committing v2**, in both `CREATE_SERVERS` and `migrate1To2()`, in this order (after release they would need v3):

```sql
ALTER TABLE servers ADD COLUMN secure_base TEXT NOT NULL DEFAULT ''
ALTER TABLE servers ADD COLUMN open_mode TEXT NOT NULL DEFAULT 'auto'  -- auto | native | web
```

- **Recovery:** if opening fails, `initialLoad` renames the file to `dsh.db.broken`, creates a new one, and mirrors the Book again. A throw there still crashes every start.
- **`mirrorBook`:** call it at startup and in the `NativeBridge` SAVE branch (`:73`); `apply` silently does nothing without a server row. It must not write the new columns, except to reset `secure_base` and `capabilities` when `base` changes.
- **Upgrades:** leave the Book URL alone, because a changed base deletes cached children.

```java
void updateServerAdapter(long id, String harness, String adapterId, Set<String> capabilities);
void setSecureBase(long id, String httpsBase);
void setOpenMode(long id, String mode);
String effectiveBase(long id); // secure_base, else base
```

**Test:** `android/tests/store_schema_test.py` reads the SQL from the Java file, fills v1, migrates, compares `PRAGMA table_info` with a fresh v2, and checks cascades.

### 3.3 Cookies

Move `DshHttp.CookieJar` to `CookieJar.java`. Record: `{name, value, path, secure, httpOnly, expiresAt, source: native|webview}`.

```java
String header(URI target, long nowMs);     // applies scheme, path and expiry
interface Sealer { byte[] seal(byte[] plain, byte[] aad); byte[] open(byte[] sealed, byte[] aad); }
final class CookieBridge {
  static boolean importOnce(String base, CookieJar jar);
  static void exportForWebView(String base, CookieJar jar, Runnable done);
  static void clear(String base);
}
```

- **Storage:** `files/jar/<serverId>.bin`, AES-GCM with a Keystore key, server id as `aad`, atomic rename. A lost key means signing in again, not a crash.
- **Import:** when the native jar is empty, or once after a native 401. `CookieManager.getCookie` returns only names and values, so take `secure` from the base scheme and drop the cookie on a 401. Cap at 8 KiB; Node limits headers to 16 KiB.
- **Export:** only when the user opens Web view, and only `native` cookies. Wait for the `setCookie` callbacks, then `flush()`.
- **Clear:** always delete the native jar on server removal or address change. Clear WebView cookies under the existing `.Remove` rule, which keeps them when another server shares the host.

### 3.4 Connection classes

```java
interface HarnessAdapter {
  String id(); Set<String> capabilities();       // sessions workspaces create
  AuthStep open(String link) throws DshHttp.DshException;
  AuthStep login(String user, String password) throws DshHttp.DshException;
  void follow(long generation, Sink sink) throws IOException, DshHttp.DshException;
  void refresh() throws DshHttp.DshException;
  String create(String groupId) throws DshHttp.DshException;
  void close();
  interface Sink { void batch(long gen, SessionMerge.Batch b); void lost(long gen, DshFailure why); }
}
final class DshDecode {                          // null = ignored
  static SessionMerge.Batch sessions(long serverId, Object value, long now);
  static SessionMerge.Batch item(long serverId, String endpoint, Object value, long now);
}
```

- `HarnessSession` (pure) is the state machine for one server, with injected executor, clock and `SessionSync` backoff.
- `HarnessHost.get(appContext)` (Android) owns the sessions, network callback and Keystore. `MainActivity` only attaches a listener.
- `DshPairing` runs pairing. A request alerts the server owner, so send it only when the user taps **Request access**.

| DSH | Store |
|---|---|
| `session/list` `items[]` | `SessionsUpdate full`; title is `projections.values.title` |
| `workspace/follow` | same-named `WorkspacesUpdate` ops; the only source of workspaces |
| `sessionStatus/follow` | unread = `manualUnread \|\| completedTurn > readTurn`; `failed` |
| `session/control` | live titles from `projection` changes |
| rows with `origin: "subagent"` | hidden from Home |

Running changes and approvals arrive on `$events`, which N1 does not open. Call `session/list` on foreground and pull to refresh, and show the age of the data.

### 3.5 Contract

Reuse `OP_ROWS 17` (`a` = `RowsCodec` query), `OP_SYNC 18` (refresh), `OP_NEW_SESSION 15` (`a` = workspace id), `ON_ROWS 11`, `ON_SYNC 12`, `ON_NAV_RESULT 15`.

| New code | Payload |
|---|---|
| `OP_CONNECT 26` | id, `a` = scanned link or empty |
| `OP_LOGIN 27` | id, `a` = user, `b` = password |
| `OP_PAIR 28` | id, `a` = `start` or `cancel` |
| `OP_DISCONNECT 29` | id |
| `OP_OPEN_WEB 30` | id, `a` = `once` or `always` |
| `ON_AUTH 25` | `id\nstep\nfailure\ndetail` (at most 200 characters) |

`Q_SERVER_IMAGE`, `Q_SETTINGS` and `Q_UI_STATE` (1–3) collide with `NativeBridge` reads 1–3; renumber them from 5. `Q_ROWS_CACHED = 4` is free. Blood calls `read` twice (size, then copy), so both calls must use the same bytes.

`DshFailure.java` and `Failure` (`core/model.blood:18`) share append-only codes:

| Code | Failure | Action |
|---|---|---|
| 0–8 | existing | unchanged |
| 9, 10 | gateway sign-in, wrong password | password form; keep the user name |
| 11, 12 | DSH sign-in, link used or expired | scan a new link or request access |
| 13, 14 | pairing pending, pairing ended | show code; request again |
| 15, 16 | access refused (403), unsupported sign-in (Basic) | open Web view |
| 17, 18 | not DSH, unsupported version | edit address or open Web view |
| 19 | server error (5xx) | keep cache, retry |
| 20, 21 | rejected, not confirmed | show message; refresh before retry |

### 3.6 Blood

- **`core/rows.blood`:** `parse(text) -> Option<Page>` for the V1 format; no Blood parser exists yet. Reject a page with a bad header; skip unknown row tags.
- **`core/model.blood`:**
  - `Screen` gains `SignIn, Remote`.
  - `Model.remote` holds server id, step, failure, sync state, last-ok time, page, expanded ids, selected session, user, password, pairing code.
  - `Request` gains `Connect, Login, Pair, Disconnect, OpenWeb, Rows, Sync, NewSession`; `Msg` gains `Auth, RowsPage, SyncState, Created` and the taps.
  - `event_msg` (`:527`) decodes the new events; `update` drops those for another server id.
  - `Saved` (`:555`) gains only the server id. Clear the password as soon as `Login` is queued.
- **`core/connect.blood`:** gateway form, DSH sign-in choices, pairing code. Over `http://`, warn before sending the password.
- **`core/remote_home.blood`:** sync state, workspace groups, rows, **New session**, pull to refresh. A row opens a sheet with details and **Open Web view**.
- **`core/panel.blood`:** the left drawer shows the active server's rows below the server list.
- **`app/host.blood`:** send the new requests; extend `has_editor`, `EV_SUBMIT`, `EV_ACCESS_ACTION`, `EV_EDIT` and `editor()` for two fields. `Keyboard.Password` already exists.

**Loading:** cached page first; skeleton only without a cache. Stay quiet for the first 5 s of a reconnect, then show "Offline, updated <age>". Keep row order fixed while a finger is down.

**Session taps:** DSH keeps the open session in `localStorage`, not the URL, so N1 cannot open an exact session in Web view. Say so in the sheet.

### 3.7 Java wiring

- **`MainActivity.onRequest` (`:167`):** one case per new op, calling `HarnessHost`. Unknown ops throw, so change Java and Blood in one commit.
- **Lifecycle:** `onCreate` attaches, `onDestroy` detaches, `onStart`/`onStop` call `foreground(true|false)`.
- **Fallback:** the 0.0.3 `.Open` path and drawer stay unchanged. A `native_home` flag in `Settings`, default off, selects the tap target until commit 8. `open_mode = web` always uses the old path.

## 4. Commits

| # | Change | Accept when |
|---|---|---|
| 1 | `FakeDshServer`; a test per earlier fix; items 1–16 | New tests for items 1–16 fail on `4f3e68d`; wrong-host certificate refused; `build-apk.sh` also runs the `RowsCodec`, `SessionMerge`, `BridgeProtocol`, `CropMath` and `VoiceEvents` tests |
| 2 | Store v2, recovery, `mirrorBook` wiring | Schema test passes; v1 and damaged files both open on a device |
| 3 | `CookieJar`, `Sealer`, `CookieBridge` | `Secure` never sent over http; a tampered file reads as empty; a 0.0.3 sign-in is imported |
| 4 | `DshDecode`, `HarnessAdapter`, `HarnessSession`; delete `PageBridge` and its script | Fixture frames give the expected rows, also after a mid-frame drop; `check.sh` rejects a planted import |
| 5 | Contract, `HarnessHost`, `NativeBridge`, `MainActivity`, Blood stubs; flag off | 0.0.3 behavior unchanged; no token or password in Book, `Saved`, `Store` or logs |
| 6 | `core/connect.blood` | Gateway plus token, QR, wrong password, used link, and pairing approve/deny work without WebView |
| 7 | `core/rows.blood`, `core/remote_home.blood`, drawer rows | Cached Home in airplane mode; Java-encoded pages parse in Blood tests |
| 8 | Device run through the Agent Phone skill, then flag on | Network switch, rotation, background, upgrade from 0.0.3 and Web view fallback pass |

**N2:** transcript, composer, prompt and stop, `$events` approvals, outbox, search, model picker, exact session opening, schema v3.

## 5. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Callback races | One serial executor per server owns state and socket writes. The reader only answers pings and fills a bounded queue; on overflow, close and resync. |
| Events before Blood attaches | `postEvent` returns false; keep the newest event per code and server, and send it on attach. |
| A stalled write blocks the executor | A watchdog closes the raw socket after 10 s. |
| Background battery use | Close the mux 30 s after `onStop`; reconnect on foreground. No service in N1. |
| Login outlives the Activity | `HarnessHost` keeps the step and replays `ON_AUTH` on attach. Never keep passwords for retry. |
| Single-use link sent twice | Mark it used before sending. If the reply is lost, check `session/list` before reporting failure. |
| 60 fps | Collect stream changes for 100–250 ms before `Store.apply`, which reloads the server's merge state. One `ON_ROWS` per batch, at most 200 rows and 64 KiB. |
| No lazy list found in Blood UI | Measure 200 rows on the slowest target phone. Above 16.6 ms per frame, use 60-row pages. |

**Unverified:** Android's handling of a 401 POST body; gateways that change `Host` or strip a path prefix; whether the tests for `DockSpring`, `Links`, `MarkBitmap`, `VoiceModels` and `Widget*`, which import Android classes, can run on the JVM.

## 6. Summary

1. Keep transport in Java, UI in Blood, C as a thin bridge; JS only inside the WebView fallback.
2. Start with `FakeDshServer`; the last P0 commit has no regression tests.
3. Recognize DSH's own sign-in page before looking for a gateway form, and redeem QR links by POST.
4. Add a generation number per connection; a late close currently kills the new one.
5. Make `close()` abort a pending connect and never join the reader.
6. Persist the https upgrade, and never send `Secure` cookies over http.
7. Send a scanned link exactly once after gateway login, and report a wrong password separately.
8. Add `secure_base`, `open_mode` and open-failure recovery to Store v2 before committing it.
9. Encrypt one jar per server; import WebView cookies once, export only on **Open Web view**.
10. Port decoding to `DshDecode`, then delete `PageBridge` and `dsh_bridge.js`.
11. Add ops 26–30, event 25 and failures 9–21 in one commit; draw Home from cache first.
12. Keep `native_home` off and the 0.0.3 path intact until the device run in commit 8 passes.
