# OpenCode remote, web and app features: findings for DSH Remote vNext

Research date: 2026-12-29. Subject: OpenCode CLI **2.6.7** (`@opencode/cli-linux-x64`) and its public docs.

Method: read the seven doc copies in `/tmp/opencode-docs/`; searched the CLI binary statically and decompressed its embedded web app in memory (the binary was never executed); fetched three public pages; read DSH's package docs for the mapping. Section 5 lists the evidence.

Legend: **[V]** read directly in a source, **[I]** inferred from a source, **[U]** not verified.

## Summary

1. OpenCode pairing is `POST /api/pair` → a 128-bit code that lives 5 minutes and is redeemed once at `/auth/connect/<code>` for a stateless HMAC token valid 400 days.
2. The 2.6.7 web client keeps that token in `localStorage` keyed by server URL and sends it as the Basic-auth password. The docs say "session cookie"; the binary deletes its legacy cookies.
3. The terminal QR is not the link. It is JSON `{code, urls[]}` with every non-loopback address, so the client can pick a reachable one.
4. OpenCode's first load is larger than DSH's (9.3 MB brotli for one WASM file). It is fast on reopen because a service worker precaches a digest-verified shell and falls back to the cached page after 3 s.
5. Before any code runs, `index.html` paints a skeleton that already matches the user's saved sidebar state.
6. The web client is multi-server: add, edit, remove and hide servers, one token per server, `?server=` and `?session=` deep links, and one search palette across servers.
7. Phone push exists as an experimental API (`android`/`ios`, levels `all|attention|none`, per-session bells, pauses, encrypted relay callbacks).
8. No home-screen widgets, no offline transcript cache and no "fanout" exist in OpenCode. Widgets would be DSH Remote's own feature.
9. DSH serves static files with `cache-control: no-cache` plus an ETag and has no service worker, so DSH Remote can supply the missing cache natively through `shouldInterceptRequest` without changing DSH.
10. DSH's web client does not put the active session in the URL (none found), so session memory and deep links need a page bridge, not a saved URL.

## 1. What OpenCode ships

### 1.1 Architecture [V]

One background server per user owns sessions, config, permissions and tool execution; the TUI, desktop app and web UI are its clients. The web UI is the desktop app's Rust code compiled to WebAssembly (paths such as `apps/desktop/src/workspace/servers/pairing.rs` appear inside the web chunks).

### 1.2 Pairing [V]

| Step | Behavior |
| --- | --- |
| Create | `POST /api/pair` returns `{code, expires_in}`. The code is `randomBytes(16)` in base64url, held in an in-process cache (capacity 1000, 5-minute lifetime) and consumed once. |
| Links | `opencode pair` prints one `<url>/auth/connect/<code>` link per server URL (loopback plus each network interface). `--url` substitutes an external URL. `--remote` uses only the tunnel URL and cannot be combined with `--url`. |
| QR | Encodes `JSON.stringify({code, urls})`. `urls` omits loopback hosts **[I]** (the filter's name is minified); with no other URL, no QR is printed. |
| Browser open | A `text/html` GET does not consume the code. It redirects to `/#pair=<code>` with `cache-control: no-store`. |
| Redeem | `boot.js` removes `#pair` from the address bar with `history.replaceState`, checks the code against `^[A-Za-z0-9_-]+$`, then sends `GET /auth/connect/<code>` with `Accept: application/json` (10 s timeout, 64 KB body cap, redirects refused). The reply is `{token}`. |
| Failure classes | `expired` (401/410), `forbidden` (403), `retryable` (408/429/5xx), `notServer`, `insecure` (HTTPS page to a non-loopback HTTP server), `unreachable`. Each has its own UI copy. |
| SSH hint | For a loopback-only server the CLI prints the exact `ssh -L` command. |

Pairing needs the shared background service; it is unavailable while `disabled` is set.

### 1.3 Authentication and persistence [V]

- HTTP Basic auth, username fixed to `opencode`. The service password defaults to 32 random bytes; `opencode serve` reads `OPENCODE_PASSWORD` or generates a new password on each start.
- The paired token is `<expiryEpochSeconds>.<HMAC-SHA256>` keyed by the password with the label `opencode-session-v1`. Expiry is now + 34,560,000 s (400 days). The server stores no session record, so changing the password signs every device out.
- The server accepts the password or a valid token as the Basic password, or `?auth_token=<base64 user:pass>` for URLs that cannot carry headers. It sends `WWW-Authenticate` only on navigations.
- The web client stores tokens in `localStorage["opencode-rune.signin"]` (a map keyed by normalized server URL) and `sessionStorage["opencode-rune.session-token"]`, and deletes the legacy cookies `opencode-rune-signin` and `opencode-rune-server`.
- Discrepancy: the docs and the route description say browsers "receive a session cookie". The 2.6.7 handler sets no cookie. Treat cookie behavior as **[U]**.
- Terminal WebSockets use single-use tickets and file links use signed 1-hour tickets instead of credentials.
- Built-in CORS allow-list: `http://localhost:*`, `http://127.0.0.1:*`, `oc://renderer`, `tauri://localhost`, `https://*.opencode.ai`, plus the `cors` setting.

### 1.4 Remote access [V]

`opencode pair --remote` creates an OpenTunnel address. OpenTunnel is a "blind TLS tunnel": the client terminates TLS locally, so the relay never sees plaintext. Hostnames are `<route>.<id>.opentunnel.xyz`; the route name is random and, per its README, "is not authentication". The default relay is `https://opentunnel.xyz`; `OPENTUNNEL_API` selects a self-hosted relay and must be set for both the shell and the service. First use asks for consent ("This will expose your OpenCode server to the internet"); non-interactive use needs `--yes`. The CLI waits up to 3 minutes for the tunnel. A device keeps one tunnel on one relay.

### 1.5 Server configuration [V]

`opencode service set|get|unset` with keys `disabled`, `remote`, `hostname`, `port`, `password`, `cors`, `env`. Changing a setting stops the service. Default bind is `127.0.0.1`, port 49374 (28894 on Windows). `opencode service status` prints the URL. `opencode serve --hostname --port --cors` runs a foreground server; `--standalone` uses a private server and `--server <url>` targets a specific one. `GET /api/info` returns `version`, `pid`, `hostname`, `urls`, `paths` and `capabilities` and is the documented readiness check. A Docker image is published per release.

### 1.6 API and live updates [V]

- Roughly 180 REST route patterns under `/api` (the binary holds a few more from bundled libraries), an OpenAPI document at `/openapi.json`, and `opencode api <operationId>` as a client.
- `GET /api/event` is the live stream, with an optional `types` filter and an initial `server.connected` event carrying a stream ID. Its contract: "Volatile by contract: a slow consumer overflows and fails the stream, and events during disconnection are missed." Clients must re-read state after every reconnect.
- State reads are separate: `session.list` uses cursors (`cursor.next`, `cursor.previous`), `GET /api/session/active` lists running sessions, and `…/view` marks an idle transition as seen, which drives unread markers.
- An experimental `space` API syncs keyed client state as snapshot and delta pages with revisions.
- WebSockets are used for terminals (replay `cursor`, `controller`/`observer` roles, `takeover`), machine links, voice and the tunnel bridge. Chat does not use them.

### 1.7 Web client loading [V]

- 286 embedded files, 20.5 MB brotli. `app_bg.wasm` alone is 9.3 MB brotli (29.4 MB raw). About 90 feature chunks load on demand through `split-manifest.json`, for example `connect_qr` (82 KB) and `switcher` (90 KB).
- The server sends `cache-control: no-cache` with an ETag and answers 304; it serves brotli and a strict CSP.
- `sw.js` precaches the shell and main WASM, verifying each file against a SHA-256 table. Caches are named per build; an upgrade fills a staging cache and switches only after a completion marker is written.
- Navigation races the network against a 3 s timer and then serves the cached page. 401, 403 and redirects always pass through.
- Old builds are pruned only when no open tab still uses them. Update checks run when the page becomes visible or the network returns, at most once a minute.
- `index.html` preloads every shell file and inlines a skeleton (sidebar, panel, composer). `boot.js` reads the saved sidebar state and width from `localStorage` so the skeleton matches the last layout.
- `warm.js` workers pre-compile WASM functions.

### 1.8 Multi-server, navigation and mobile [V]

- Server dialog: address, optional name, password or pairing link; **Edit**, **Remove**, **Hide from project list**. Expired sign-in is repaired in place: "Your sign-in for this server is no longer valid. Paste a new pairing link, or enter the server password."
- Per-server states have their own views: signed out, unreachable, incompatible ("This server is running OpenCode {{version}}, which isn't compatible with this app"), recover.
- Deep links: `?server=<url>`, `?session=ses_…`, `?settings`. The service worker rewrites `/session/<id>` paths to them.
- The switcher is one search palette over sessions, projects and servers (`/api/session?parentID=null&archived=…&limit=50&search=`), with previous/next unread actions.
- A `narrow` chunk supplies the phone layout: a tabs drawer with new, home, search and settings, a "more" sheet, pin and draft badges, and a top or bottom title bar setting.
- The connect screen scans QR codes in the browser and needs HTTPS for the camera ("This page cannot use the camera over HTTP. Paste the pairing link above."). It rejects foreign codes: "This is not an OpenCode pairing code."
- The UI offers "Continue on your phone — Access OpenCode on your phone from anywhere in the world."
- The PWA manifest is `standalone` with one shortcut, **New session**.

### 1.9 Notifications [V]

- Web: the service worker shows notifications for `permission.asked`, `form.created`, `session.execution.succeeded` and `session.execution.failed`. Settings toggle four categories: agent, errors, permissions, questions. A click focuses the matching tab or opens `?server=…&session=…`.
- Phone push (experimental): `PUT /api/experimental/push/device/:deviceID` registers a phone with an HTTPS relay callback URL, expiry, public key, `platform` (`android` or `ios`) and name; the server answers with its own public key. Levels are `all`, `attention`, `none`, per device and per session, with timed pauses.
- TUI: `attention.notifications` plus sounds per event. Terminal badges follow a priority: requests for input and ongoing work outrank `done` and `error`.

### 1.10 Not found or not verified

- Home-screen widgets: none. The only launcher integration is the manifest shortcut. **[V]**
- Offline data: none. The service worker caches the app shell, not API responses; client storage holds tokens, settings, layout and prompt history. **[V]**
- "fanout": zero occurrences in the binary. **[V]**
- A store-published native mobile app: docs say "the OpenCode app" and the push API names phones, but no public mobile docs page exists. **[U]**
- V1 docs: `v1_docs_web.md` is the V2 `/docs/cli/web/` page (see its canonical link), so V1-only features were not reviewed. **[U]**
- How the client chooses among the QR's URLs: a `servers/probe.rs` path exists; the rule was not read. **[I]**

## 2. Patterns worth copying

1. **Cache the shell, do not shrink it.** OpenCode accepts a large first download and makes every later open independent of the network.
2. **Timed fallback.** Give the network 3 s, then show the cached page and update afterwards.
3. **Skeleton from remembered layout.** Paint the last known layout at once instead of a spinner.
4. **Build-pinned updates.** Stage a new version completely, then switch; never mix files from two builds.
5. **Server record keyed by normalized URL** (origin + path, no user info, query or fragment), with the credential stored per server.
6. **Several candidate addresses per server**, chosen by reachability.
7. **Named failure classes** with one specific message and action each; one-use credentials are never retried automatically.
8. **Bounded automatic recovery.** Re-authentication is limited to 2 attempts per 60 s with a 15 s cooldown, and only during the first 30 s after start.
9. **Repair in place.** An expired sign-in keeps the server entry and asks for a new link.
10. **Volatile stream plus re-read.** After any gap, fetch state again instead of trusting the stream.
11. **Attention priority.** Input needed, then working, then done or failed, then idle. Use it for badges, lists and notifications.
12. **Deep links carry server and session**, so a notification or shortcut lands in the right place.
13. **One search across servers and sessions**, with recent items first.
14. **Secrets leave the URL immediately** and are validated before any request.

## 3. Feature-adoption map for DSH Remote vNext

DSH facts used here come from the DSH repository docs; the production deployment may differ **[U]**: QR login is `?login=qr` with a 256-bit credential in the fragment, exchanged by a same-origin POST, one use, `ticketLifetimeMs` default 120000; the Remote cookie lasts `cookieMaxAgeDays` (default 30) and is renewed by a later exchange; pairing uses public POST routes `pairing/request`, `pairing/status`, `pairing/cancel`; static files are anonymous and served with `no-cache` plus a weak ETag; a PWA manifest exists and no service worker was found.

| Priority | OpenCode feature | DSH Remote vNext |
| --- | --- | --- |
| P0 speed | Service-worker shell cache | App-owned asset cache in `shouldInterceptRequest` (section 4.1). Removes the 4.3 MB download from every open after the first. |
| P0 speed | Preload list and warm workers | Remember each server's asset list; revalidate all entries in parallel when the user taps the server, while the WebView starts. |
| P0 speed | Skeleton with saved sidebar state | Native Blood skeleton of the DSH layout with byte progress ("2.1 of 4.3 MB") instead of the timed **Loading DSH…** text. |
| P0 memory | Per-server record and token map | Extend the server record: `addresses[]`, `lastGoodAddress`, `pairedAt`, `lastOpenedAt`, `lastSessionTitle`, layout hints, cached asset version. |
| P0 connection | Failure classes and in-place repair | Classify: phone offline, server unreachable, gateway sign-in, DSH sign-in expired, link expired or used, not a DSH server, plain HTTP on a public host, renderer crash. Each gets one message and one primary action. |
| P0 connection | Bounded re-authentication | Two automatic retries with backoff, then a manual **Retry**. Never resubmit a scanned credential. |
| P1 navigation | Narrow tabs drawer and switcher | Native left drawer: servers with status, recent sessions of the current server, **New session**, **Scan QR code**, search over the cached titles. |
| P1 navigation | `?server=` and `?session=` deep links | App intents `dshremote://open?server=<id>&session=<key>`. The session part depends on the page bridge (section 4.3). |
| P1 status | Probe, `/api/info`, attention priority | Native reachability and latency probe per server; status chip using the same priority order. |
| P1 pairing | QR with several URLs | Accept more than one address per server and fall back automatically. Each host needs its own sign-in because cookies are per host. |
| P1 pairing | 5-minute expiry copy | DSH codes last about 2 minutes: connect at once after a scan and say so when a code is rejected. Show days since pairing against the 30-day default. |
| P2 widgets | Manifest shortcut **New session** | Android app shortcuts (Scan QR code, Continue last session, New session), a server widget (mark, name, status, last session), a Quick Settings tile for the scanner. |
| P2 notifications | Web notifications and phone push | Forward page notifications to Android while the app is alive (section 4.5). Background push needs a DSH-side relay and is out of scope. |
| P2 offline | None in OpenCode | Own feature: cached server list, recent session titles and a last screenshot per server, marked "Offline — last opened <time>". |

Not applicable: password and Basic auth, `?auth_token`, the OpenTunnel relay (the DSH deployment owns its gateway), `opencode service` settings, Docker, CORS settings (the WebView loads same-origin), machine links, terminal tickets, the desktop shell.

## 4. Protocol ideas for a WebView app, with no DSH change

**4.1 Asset cache.** Intercept GET requests for anonymous static files of a saved server and store body, headers and ETag on disk, keyed by URL.
- When the cached entry was revalidated in this app session, or the file name contains a content hash, answer from disk.
- Otherwise send `If-None-Match` and answer from disk on 304.
- Never cache the index page or any authenticated response.
- If an ETag changes while a page is open, show **DSH was updated — reload** instead of mixing versions.
- Check first whether the two large plugin scripts have content-hashed names **[U]**: `docs/DESIGN.md` calls DSH scripts immutable, but DSH's `frontend-static` README says every file is `no-cache` with an ETag.

**4.2 Prepare a server.** After the first successful load, record the asset list. Offer **Download for slow networks** on Wi-Fi, and revalidate in the background when a server has not been opened for a day.

**4.3 Page bridge.** Use the framework `WebView.createWebMessageChannel` and `postWebMessage` with the server origin as target; this needs no AndroidX and is scoped to one origin. A small versioned script reports the document title, the visible session title, sidebar state and a liveness ping. Reading session rows from the DOM is fragile; keep it feature-detected and optional. No URL-based session routing was found in `packages/client/**/src`, so opening a specific session needs either this bridge or a future DSH route **[U]**.

**4.4 Probe [I].** A conditional `GET /manifest.webmanifest` costs one round trip, needs no credentials, measures latency and confirms the host serves DSH. A GET of the root with the WebView's cookies tells the app page from the login page, which detects an expired sign-in before the WebView is shown.

**4.5 Notifications.** Android WebView has no Web Notifications API. A shim that defines `window.Notification` and forwards to the bridge would surface DSH's own notifications as Android notifications while the page is alive. Verify first that DSH's web client uses that API **[U]**.

**4.6 Resume.** After a long background period, dispatch `online` and `visibilitychange` to the page and send a bridge ping. With no reply in 2 s, show the reconnect state and reload on request. This applies OpenCode's rule that state must be re-read after a gap.

**4.7 Pairing input.** Before any request: accept only `http` and `https`, reject user info, cap the length, and name foreign codes ("This is not a DSH code"). Keep the fragment credential out of logs, history and storage.

## 5. Evidence

Binary: `/home/atur/.local/opt/opencode-cli/package/bin/opencode`; version from `package/package.json` (`"version": "2.6.7"`, repository `anomalyco/opencode`).

| Claim | Evidence |
| --- | --- |
| Pair code and lifetime | `h0(16).toString("base64url")`, `CB=Ms(5)`, `TT({capacity:1000,…timeToLive:CB})`; CLI text "Links work once and expire in ${Math.round(c.expires_in/60)} minutes." |
| QR payload | `jK(JSON.stringify({code:c.code,urls:p}),{border:2})` in the `cli.pair` module |
| Redirect, then token | `fZ(\`/#pair=${…}\`).pipe(hD("cache-control","no-store"))`; "Pairing link expired or already used"; `return{token:i}` |
| Token format, 400 days | Byte offset 184114241: `var D1=34560000,o1=3600`; `f1="opencode-session-v1"`; `B1` returns `${I}.${gA(_,I)}` |
| Basic auth and query token | `username:"opencode"`; `z_="auth_token"`; `bo='Basic realm="Secure Area"'` |
| Client token storage | `boot.js`: `SIGNIN_KEY='opencode-rune.signin'`, `SESSION_TOKEN_KEY`, `clearLegacyCookies`, `REDEEM_TIMEOUT_MS=10000`, `VALID_PAIR_CODE` |
| Bounded re-authentication | `boot.js`: `PROXY_REAUTH_MAX_ATTEMPTS=2`, `PROXY_REAUTH_WINDOW_MS=60000`, `PROXY_REAUTH_COOLDOWN_MS=15000`, `PROXY_REAUTH_STARTUP_MS=30000` (exact semantics **[I]**) |
| CORS list | `y_`: `oc://renderer`, `tauri://localhost`, `/^https:\/\/([a-z0-9-]+\.)*opencode\.ai$/` |
| Service keys | `H=["disabled","remote","hostname","port","password","cors","env"]` |
| Tunnel | `@opentunnel/client` 0.6.2, "expose local services through a blind TLS tunnel"; `https://opentunnel.xyz`; README at `github.com/anomalyco/opentunnel` (branch `dev`) |
| Event stream | `event.subscribe` description, quoted in 1.6 |
| Web archive | Byte offset 205185969: 12,963-byte index, 286 files; handler `cli.web-ui.handler` at 175838606 with `"cache-control":"no-cache"` and `etag` |
| Service worker | `sw.js`: `NAV_NETWORK_TIMEOUT_MS=3000`, `DIGESTS`, `STAGE_CACHE`, `.rune-complete`, `notificationclick`; `boot.js`: `SW_CHECK_SPACING_MS=60_000` |
| Multi-server UI | Strings in `app_bg.wasm` and `connect_servers.*.wasm`: "Add server", "Server name (optional)", "Hide from project list", `expiredinsecureforbiddenunreachableretryable` |
| Mobile layout | `narrow.*.wasm`: `narrow-tabs-drawer`, `narrow-more-sheet`; `boot.js`: `mobileTitlebarPosition` |
| Push | Near byte offset 176411813: `K(["android","ios"])`, `K(["all","attention","none"])`, "Register a phone" |
| Docs | `/tmp/opencode-docs/docs_cli_web.md` (pairing, 400 days, ports, remote, Docker), `docs_cli_commands.md` (`pair`, `service`, `serve`, `api`), `docs_cli.md` (background service), `docs_cli_config.md` (alerts, badges), `docs_cli_tui.md` (sessions, tabs) |
| Public pages | `https://opencode.ai/docs/troubleshooting.md` (CORS, desktop `servers.json`), `https://api.github.com/repos/anomalyco/opencode` |
| DSH facts | In the DSH repo: `packages/client/remote-connection/README.md`, `packages/host/frontend-static/README.md` ("cache-control: no-cache and a weak ETag"), `packages/host/device-hub/README.md`, `apps/web/index.html` |
