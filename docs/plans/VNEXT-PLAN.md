# DSH Remote 0.0.3 (vNext): engineering plan

Date: 2026-12-29. Inputs: `docs/research/01`–`06`, source at `4ca8382` (0.0.2), prototype in `/tmp/tinyasr-exp/`.

Tags: **[V]** read in a report or in source, **[U]** needs a phone spike (section E), **[E]** estimate. No report measured anything on a phone, so every number in section D is a target until the spike baselines exist.

## A. Executive decisions and scope

### A.1 Scope

| Tier | Items |
| --- | --- |
| **Must** | M1 overlay dock: Blood surface never `GONE`, panels above the page. M2 native left drawer: cached workspaces and sessions, state marks, filters, local search, freshness, offline and sign-in states, open and new session. M3 server switch and manage inside a page: add, scan, edit, remove, move up or down, image. M4 custom server images. M5 right quick panel. M6 SQLite store, page bridge, Book v2. M7 performance: loading pages survive Cancel and Retry, observer-based content gate, time-based breath that rests, `onTrimMemory`, adaptive warm pool, preload of the active server, `onNewIntent`. M8 durable asset store (intercept read, harvest fill) behind gate G3. M9 three widgets, snapshot file, deep links. M10 TinyASR dictation: JNI, model download and import, capture, strip, insertion, history. M11 GPL-3.0-or-later relicense and source availability. M12 motion set (section A.5). M13 tests, phone QA, signed APK, release. |
| **Should** (cut in this order if late) | Server-side search with the 0.3/0.4 fallback; pin, archive, rename, mark read, stop turn; Wi-Fi prefetch job; store for hashed `assets/*` files; health probe and three new failure classes (sign-in expired, link expired, not a DSH server); pan-and-zoom crop; last-frame screenshot placeholder; drag reorder; search across cached sessions of all servers. |
| **Defer** | Notifications and push; widget refresh while the app is dead; per-widget server choice; per-row combo synthesis (report 06 A2); cached index HTML and timed network fallback; `androidx.webkit`; several addresses per server; tablet docked sidebar; right-to-left mirroring; automatic language detection; sending prompts or answering approvals natively. |
| **Non-goals** | A Kotlin or Compose rewrite. A smaller first download: only DSH can do that (report 06 D0–D2), so file those upstream and claim nothing. Changes to DSH, the gateway or production. A private signing key. |

### A.2 The Blood stack stays

Every native pixel remains Blood on one `BloodView`: Home, forms, drawer, quick panel, server manager, voice strip, skeletons. Java adds no content views. Java owns what Blood cannot: the dock translation and its spring, one scrim `View`, touch arbitration, SQLite, the page bridge, WebView, widgets (`RemoteViews` cannot host Blood), audio and JNI.

### A.3 Overlay above the WebView

Fact that decides this [V `BloodView.java:154-156`, `WebLayer.java` header]: Blood draws on a `SurfaceView` whose surface lies **behind** the window and shows through a hole that erases earlier siblings. `SurfaceMode.TRANSLUCENT` only adds `setZOrderMediaOverlay(true)`, which is still behind the window. A translucent Blood surface therefore cannot blend over the WebView; inside its hole the page is erased.

| Option | Verdict |
| --- | --- |
| Second `BloodView`, `TRANSLUCENT` media overlay | **Rejected.** Cannot blend over the page (above). Needs a second Blood `State`, model, Vulkan renderer and font atlas. |
| **One opaque `BloodView`, docked by view translation** | **Primary.** The hole moves with the view, so the page shows wherever the view is not. The slide is a view property: no Blood frames, no page raster. Hit-testing, the native editor and accessibility bounds follow the view. Vendored Blood stays unchanged. |
| One `BloodView` with a translucent surface on top of the window | **Fallback.** Build with `SurfaceMode.TRANSLUCENT`, then call `setZOrderOnTop(true)` on `blood.getChildAt(0)` before attach. Blood draws panel and scrim and animates them itself. Costs: a blended full-screen layer, Blood frames during slides, custom touch pass-through, and the native editor is covered by the surface [U]. |
| Java or Android views for panel content | **Rejected.** Violates A.2. |
| Last resort | Panels become full-screen Blood screens through the 0.0.2 `GONE`/`VISIBLE` swap. All features work, without overlay or slide. |

`Settings.overlayMode = translate | ontop | swap` selects the mode; only `ShellDock.java` and one Blood flag differ.

Primary design:

- **Tree and order.** `ShellDock` (root `FrameLayout`) holds `WebLayer`, a scrim `View`, then `BloodView`. The order never changes. `MainActivity.onFrontChanged` calls `dock.set(PARKED | FULL)` and never `setVisibility(GONE)`.
- **Docks.** W is the window width, D the panel width `min(W − 56, 320)` dp (360 from 600 dp).

| Dock | Translation | Blood draws | Page input |
| --- | --- | --- | --- |
| `FULL` | 0 | Home, form, connecting, failure, help | off |
| `PARKED` | x = −W | left drawer, drawn once | on |
| `LEFT` | x = −(W − D) | drawer in the trailing D | off |
| `RIGHT` | x = +(W − D) | quick panel in the leading D | off |
| `VOICE` | y = H − bottom inset − strip | dictation strip in the top rows | on, no scrim |

- **Content swap.** Parked content is the left drawer, so `LEFT` opens with no Blood frame. For `RIGHT` and `VOICE`, `ShellDock` posts `ON_DOCK prepare:<dock>` on touch-down or tap and starts moving on `OP_DOCK_READY` or after 32 ms. Row changes while parked set a dirty flag; the frame is drawn at prepare.
- **Touch.** Parked: everything reaches the page, except two 20 dp edge regions in `ShellDock.onInterceptTouchEvent` that claim a drag after 8 dp with |dx| > 2|dy|. Open: the translated `BloodView` receives touches inside the panel; the scrim takes the rest (tap closes, drag tracks). `setSystemGestureExclusionRects` covers a 200 dp band per edge from API 29.
- **Animation.** Drag is 1:1. Release runs a critically damped spring (ω = 28 rad/s) on `Choreographer` in `DockSpring.java`; it opens when position + velocity × 150 ms passes D/2. Scrim alpha is 0.5 × open fraction. Reduced motion snaps.
- **Insets.** Blood keeps receiving window insets. The drawer pads its own leading edge with `insets.left`, the quick panel its trailing edge with `insets.right`. Starting dictation hides the keyboard.
- **Accessibility and Back.** An open panel sets the `WebLayer` to `NO_HIDE_DESCENDANTS`, focuses the `BloodView` and sets a pane title. Blood declares no nodes outside the panel. Back order: sheet → search text → panel page → panel → DSH history → Home.
- **Home.** Back from a page slides the surface from −W to 0 (200 ms, DSH curve). Presenting a page snaps to `PARKED` under the existing `WebLayer` reveal.

### A.4 Server switch, server management and images, inside a page

- The drawer header is the server switcher. Tapping it pushes the **Servers** page inside the same panel: every server with image or motif, health dot, **Add server**, **Scan QR code**. A row's **⋯** pushes **Edit server**: name, address, **Choose image**, **Remove image**, **Move up**, **Move down**, **Remove server**. The page behind never leaves the WebView. The quick panel lists servers for one-tap switching.
- **Warm target:** the page swaps behind the scrim at once and the drawer shows the target's cached rows in the same frame.
- **Cold target:** the drawer stays open on the target's cached rows with a `Connecting` chip. The new page loads beneath the old front page (M7) and swaps on content-ready. A sign-in page closes the panel and is presented. A failure shows one inline line with **Retry**; the old page stays.
- **Images:** one 256 × 256 JPEG per server, shown in color inside the squircle tile with the 1 dp edge, wherever the motif appears today. A missing or unreadable file falls back to the motif.

### A.5 Motion and visuals (original, DSH tokens only, no blue, no shadows)

| Motion | Specification |
| --- | --- |
| Panels | Spring of A.3; the page behind stays still |
| Motif to image | The 25 dots swell and cross-fade into the image over 280 ms when an image is set or its tile first appears |
| Server breath | Time-based 3.6 s wave, at most 30 fps, rests after 10 s, wakes on touch |
| Connect skeleton | DSH layout bars (header, three messages, composer), 1.2 s sweep that freezes after 3 s, loaded bytes underneath |
| Scanner | A hairline of motif dots sweeps the cutout once per 1.6 s; the corners tighten on a hit |
| Voice | 32-bar dot waveform from capture levels, mirrored around the center, partial text above |
| Press | In: same frame. Out: 100 ms fade |
| Row arrival | New rows fade from 40% in 120 ms; no reflow animation |

Reduced motion sets every item to its end state. Idle draws no frames. This is where the app goes beyond OpenCode, whose phone layout has no native motion, no widgets and no offline data [V report 01 §1.10].

### A.6 OpenCode features adopted (verified ones only)

| OpenCode feature [V report 01] | 0.0.3 |
| --- | --- |
| Service-worker shell cache | Asset store (B.7), Must behind G3 |
| Skeleton from remembered layout | Blood skeleton, cached drawer, saved `ui.*` state: Must |
| Multi-server switcher, per-server record | Drawer switcher and manager (A.4): Must |
| `?server=` and `?session=` deep links | `dshremote://` links (B.8): Must |
| Volatile stream, then re-read | Every baseline replaces the store (B.6): Must |
| Attention priority | Row, chip and widget state order (B.2): Must |
| Named failure classes, bounded retry, probe | Should |
| Web notifications, phone push, several addresses, timed cached-page fallback | Deferred |

Not copied: OpenCode's cookie behavior, its mobile app and its address-probe rule, all unverified in report 01.

## B. Architecture and data contracts

### B.1 Storage map (all app-private, backups already excluded)

| Data | Home | Notes |
| --- | --- | --- |
| Server list | `SharedPreferences("servers")/book`, Book v2 JSON | Blood stays the writer; Java mirrors each `OP_SAVE` into SQLite |
| Workspaces, sessions, sync, recents, assets index, voice, settings | `databases/dsh.db`, framework `SQLiteOpenHelper`, WAL, `foreign_keys=ON`, `user_version=1` | One writer thread `DshStore`. Blood never queries synchronously; pages are pushed |
| Server images | `noBackupFilesDir/server-images/<id>.<rev>.jpg` | |
| Asset bodies | `noBackupFilesDir/assets/<key>.gz` | Budget 150 MB, LRU |
| Voice models | `noBackupFilesDir/tinyasr/<name>` | |
| Widget snapshot | `filesDir/widget.json` via `AtomicFile` | The only file widgets read |
| Cookies, tokens | WebView `CookieManager` only | Never copied anywhere |

Room is rejected (AndroidX, Gradle). One JSON file per server is rejected (each stream delta rewrites it). Files are written as `.part`, `fsync`, rename.

### B.2 SQLite schema v1

```sql
CREATE TABLE servers(id INTEGER PRIMARY KEY, base TEXT NOT NULL, name TEXT NOT NULL, position INTEGER NOT NULL,
  image_rev INTEGER NOT NULL DEFAULT 0, health TEXT NOT NULL DEFAULT 'unknown', -- ok|offline|signin|error|unknown
  last_ok_at INTEGER NOT NULL DEFAULT 0, last_error TEXT NOT NULL DEFAULT '', dsh_version TEXT NOT NULL DEFAULT '',
  search_mode INTEGER NOT NULL DEFAULT -1,                                      -- -1 unknown, 0 unary, 1 stream
  boot_rev TEXT NOT NULL DEFAULT '', boot_bytes INTEGER NOT NULL DEFAULT 0,
  last_session_id TEXT, last_workspace_id TEXT, last_opened_at INTEGER NOT NULL DEFAULT 0);
CREATE TABLE workspaces(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, workspace_id TEXT NOT NULL,
  title TEXT NOT NULL, path TEXT NOT NULL, position INTEGER NOT NULL, updated_at TEXT NOT NULL,
  PRIMARY KEY(server_id, workspace_id));
CREATE TABLE sessions(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, session_id TEXT NOT NULL,
  workspace_id TEXT, position INTEGER NOT NULL DEFAULT 0, title TEXT NOT NULL DEFAULT '', title_as_of INTEGER NOT NULL DEFAULT 0,
  cwd TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL DEFAULT 0, running INTEGER NOT NULL DEFAULT 0,
  blank INTEGER NOT NULL DEFAULT 0, pending_input TEXT NOT NULL DEFAULT '', completed_turn INTEGER NOT NULL DEFAULT 0,
  read_turn INTEGER NOT NULL DEFAULT 0, manual_unread INTEGER NOT NULL DEFAULT 0, failed INTEGER NOT NULL DEFAULT 0,
  pinned INTEGER NOT NULL DEFAULT 0, archived INTEGER NOT NULL DEFAULT 0, parent_id TEXT, origin TEXT,
  PRIMARY KEY(server_id, session_id));
CREATE INDEX sessions_recent ON sessions(server_id, archived, updated_at DESC);
CREATE TABLE sync(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, stream TEXT NOT NULL,
  fetched_at INTEGER NOT NULL, generation INTEGER NOT NULL, PRIMARY KEY(server_id, stream));
CREATE TABLE recents(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, session_id TEXT NOT NULL,
  opened_at INTEGER NOT NULL, PRIMARY KEY(server_id, session_id));
CREATE TABLE assets(key TEXT PRIMARY KEY, origin TEXT NOT NULL, url TEXT NOT NULL, kind TEXT NOT NULL, -- plugin|dist
  rev TEXT NOT NULL, mime TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, state TEXT NOT NULL, -- ready|bad
  created_at INTEGER NOT NULL, last_used_at INTEGER NOT NULL);
CREATE TABLE voice_models(name TEXT PRIMARY KEY, lang TEXT NOT NULL, state TEXT NOT NULL, -- absent|partial|ready
  bytes INTEGER NOT NULL DEFAULT 0, sha256 TEXT NOT NULL, source TEXT NOT NULL DEFAULT '', installed_at INTEGER NOT NULL DEFAULT 0);
CREATE TABLE voice_history(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, server_id INTEGER,
  session_id TEXT, lang TEXT NOT NULL, model TEXT NOT NULL, duration_ms INTEGER NOT NULL, text TEXT NOT NULL,
  delivered TEXT NOT NULL);                                                     -- inserted|clipboard|none; newest 50 kept
CREATE TABLE kv(key TEXT PRIMARY KEY, value TEXT NOT NULL);  -- settings.*, ui.*, widget.token, voice.guard
```

Derived: unread = `manual_unread OR completed_turn > read_turn`. Row state priority: input → running → unread → failed → idle. `updated_at` of a session is epoch ms; of a workspace, the ISO string DSH sends.

Migration from 0.0.2: none destructive. The `book` preference stays; the first launch mirrors it into `servers`. Removing a server deletes its row (cascade), image, screenshot, and its assets when no other server shares the origin, before `SiteData.clearHost`. Changing a server's address deletes its workspaces, sessions, sync and recents.

### B.3 Book v2 (`core/servers.blood`)

```
Server { id: u64, name: str, url: str, image: u64 = 0 }      // image = revision, 0 = motif
Book   { servers: Vec<Server>, active: u64, next_id: u64, schema: u64 = 2 }   // vector order = display order
```

New: `Book.move(id, to)`, `Book.set_image(id, rev)`. A Blood test decodes a literal 0.0.2 book. If `@derive(std.Json)` refuses missing fields, decode a `BookV1` and convert.

### B.4 Server images

- **Pick:** `MediaStore.ACTION_PICK_IMAGES` from API 33, otherwise `ACTION_GET_CONTENT` with `image/*`. Request code 104. No storage permission and no persisted URI grant.
- **Process (worker thread):** refuse streams over 25 MB or 40 megapixels; bounds pass; `inSampleSize` to a shortest side of at least 512; apply EXIF orientation; center-crop to a square; flatten transparency on `SURFACE`; scale to 256 × 256; JPEG quality 88 (target ≤ 40 KB). Re-encoding drops metadata. `OutOfMemoryError` and `RuntimeException` give a toast and keep the previous state. Bitmap formats only; no SVG.
- **Revision:** each change writes `<id>.<rev+1>.jpg`, deletes the older file and posts `ON_IMAGE`; Blood stores the revision in the Book.
- **Render:** Blood asks `Q_SERVER_IMAGE(id, px)` and uploads RGBA with `ui.WindowHost.image`. At most 16 images stay uploaded (LRU); `ON_TRIM` releases them. Widgets decode at 96 px.

### B.5 Blood ↔ Java contract (`Contract.java`, `app/host.blood`, `core/model.blood`)

Existing ops 1–11, events 1–9 and reads 1–3 keep their numbers. New FFI: `dsh_query(kind: u32, id: u64, arg: [u8], mut out: [u8]) -> u64` ↔ `NativeBridge.query(int, long, byte[]) → byte[]`.

| Ops, Blood → Java | Payload |
| --- | --- |
| 12 `DOCK` | a = `full\|parked\|left\|right\|voice` |
| 13 `DOCK_READY` | id = prepare sequence |
| 14 `OPEN_SESSION`, 15 `NEW_SESSION` | id = server; a = session id, or workspace id |
| 16 `SESSION_ACTION` (Should) | a = session id; b = `pin\|unpin\|archive\|unarchive\|read\|unread\|stop\|rename:<title>` |
| 17 `ROWS` | id = server; a = `filter\tquery\toffset\tlimit\texpandedIds` |
| 18 `SYNC` | a = `refresh\|start\|stop` |
| 19 `PICK_IMAGE`, 20 `CLEAR_IMAGE` | id = server |
| 21 `COPY` | a = text |
| 22 `PRESENT` | id = server whose background page is ready |
| 23 `VOICE` | a = `open\|start\|stop\|cancel\|lang:<code>\|download:<pack>\|import:<pack>\|delete:<pack>\|consent\|reuse:<historyId>\|clear-history` |
| 24 `SETTING` | a = key; b = value |
| 25 `SEARCH` (Should) | id = server; a = query |

| Events, Java → Blood | Text |
| --- | --- |
| 10 `ON_DOCK` | `prepare:<dock>:<seq>` or `settled:<dock>` |
| 11 `ON_ROWS` | rows page |
| 12 `ON_SYNC` | `server\nstate\nfreshnessLabel` |
| 13 `ON_SERVERS` | one line per server: `id\thealth\trunning\tunread\tinput\tloadPercent` |
| 14 `ON_SESSION_SHOWN`, 15 `ON_NAV_RESULT` | `server\nsession[\nclick\|reload\|fail]` |
| 16 `ON_IMAGE` | `server\nrev` |
| 17 `ON_VOICE`, 18 `ON_VOICE_LEVEL`, 19 `ON_VOICE_TEXT` | state line; 32 level bytes; `partial\|final\ntext` |
| 20 `ON_LINK` | `action\nserver\nsession\nworkspace` |
| 21 `ON_PAGE_PROGRESS`, 22 `ON_PAGE_READY` | `server\npercent\nloadedBytes\ntotalBytes`; `server` |
| 23 `ON_SEARCH` (Should), 24 `ON_TRIM` | rows page; empty |

Queries: 1 `Q_SERVER_IMAGE` (RGBA), 2 `Q_SETTINGS`, 3 `Q_UI_STATE`, 4 `Q_ROWS_CACHED` (the page Java pre-encoded for the active server; used at launch only).

Rows page v1: UTF-8 lines of tab-separated fields; Java replaces tabs and line breaks inside values with spaces. Line 1: `V1\tserver\tgeneration\tsyncState\tfreshness\ttotal\toffset\trunning\tunread\tinput`. Then `G\tlabel`, `W\tworkspaceId\ttitle\tcount\texpanded`, `S\tsessionId\tworkspaceId\tstate(i|r|u|f|-)\tflags\ttimeLabel\ttitle\tsubtitle`, `M\tworkspaceId\thiddenCount`. Java formats time labels (`now`, `14:02`, `Mon`, `12 Dec`). At most 200 rows per page. One fixture, `android/tests/fixtures/rows_page_v1.txt`, is produced byte for byte by a Java test; `scripts/gen_fixtures.py` turns it into `core/rows_fixture.blood` for the Blood decoding test. Rows never enter `Model.snapshot()`.

UI state lives in `kv` under `ui.*` (`ui.filter`, `ui.expanded.<server>`, `ui.drawerPage`), written through `OP_SETTING` and read once through `Q_UI_STATE`; opened sessions go to `recents`.

### B.6 Page bridge (`res/raw/dsh_bridge.js`, `PageBridge.java`)

- **Injection.** Only when the committed main-frame URL passes `ServerAddress.isServerOrigin`; never on gateway or sign-in hosts. `evaluateJavascript` in `onPageStarted`, repeated idempotently in `onPageCommitVisible` and `onPageFinished`. The script is one closure with no globals.
- **Channel.** `WebView.createWebMessageChannel()`; the page port travels in `postWebMessage("dshr:<nonce>", origin)` with a 128-bit nonce per page load. No `addJavascriptInterface`. Messages are JSON strings of at most 1 MB, parsed by `Json.java`.
- **Envelope.** `{"v":1,"sid":<serverId>,"gen":<pageLoad>,"id":<n>,"t":"<type>",…}`. Java drops any message whose `sid` or `gen` does not match.

| Java → page | Page → Java |
| --- | --- |
| `hello {streams, tapFetch}` | `ready {signedIn, dshVersion, bootRev, bootBatches}`, `content {ready}` (replaces the 300 ms poll) |
| `sync.start {full}`, `sync.stop` | `sync.state {connecting\|live\|offline\|unauthorized\|error, code}` |
| | `workspaces {mode: baseline\|replace, items[{id,title,path,sessionIds,updatedAt}], pinned[], archived[]}`, `workspaces.delta {op: upsert\|remove\|order\|archived\|pinned, …}` |
| | `sessions {mode: full, part, last, items[{id,title,titleAsOf,cwd,updatedAt,running,blank,parentId,origin}]}`, `sessions.delta {items[], removed[]}` |
| | `status {mode: baseline\|changed, items[{id,completedTurn,readTurn,failed,manualUnread}]}` |
| `state.poll {ids}` (hot set) | `state {id, running, pendingInput[]}` |
| `rpc {endpoint, args}` | `rpc.ok {value}`, `rpc.err {code, status}` |
| `nav.open {sessionId}`, `nav.new {workspaceId}` | `nav.result {ok, method: click\|expand-click\|reload}`, `current {sessionId}` |
| `search {query}` (Should) | `search.results {items[{sessionId,title,snippet}], done}` |
| `composer.insert {text}` | `insert.result {ok, method: execCommand\|beforeinput\|paste}` |
| `asset.harvest {urls}` | `asset.chunk {url, seq, last, length, text}` (≤ 512 KB each) |
| `ping` | `pong`, `ui.opener`, `progress {loadedBytes, resources}`, `log {code}` |

- **Transport inside the page.** Unary calls are `POST api/<ns>/<method>` resolved against `document.baseURI` with the `client-request` envelope. Streams use one own WebSocket at `api/remote.mux`. Allow-lists, enforced in the script and again in Java: unary `session/list|state|create|search|rename|cancel`, `workspace/pinSession|unpinSession|archiveSession|unarchiveSession`, `sessionStatus/mark`; streams `workspace/follow`, `sessionStatus/follow`, `session/control`, `session/searchStream`. **Never `$events`** [V report 03 §1.2].
- **Refresh.** On commit: open the mux and read the three baselines. Every baseline and `replace` is a full replacement and raises `sync.generation`. `session/list` runs only when the store is empty, an unknown id appears, or the list is older than 24 h. If the fetch tap installs before DSH captures `fetch` [U], DSH's own `session/list` reply is cloned and no second request is made. Streams run only for the current server while the activity is started. Reconnect after 1, 2, 5, 15, 30 s.
- **Running and needs-input.** Those changes travel in `$events`, which the bridge must not open. The bridge polls `session/state` for a hot set (current session, sessions marked running, sessions whose `lastPromptAt` or `completedTurn` just changed; at most 8) on change and every 20 s while one is running.
- **Search.** The local title filter is instant. Server search tries unary `session/search`; HTTP 404 sets `search_mode = 1` and uses the `session/searchStream` stream from then on. The mode is tested again when `dsh_version` or `boot_rev` changes.
- **Open a session.** (1) Click `[data-row-key="session:<id>"]`. (2) If absent, click the collapsed `[data-row-key="workspace:<key>"]` and the group's show-more control, wait up to 500 ms through a `MutationObserver`, then click. (3) Otherwise write `localStorage["dsh.sessions.current"] = {"sessionId": id}` and reload behind the Blood skeleton. New session: `session/create`, then the same steps with the returned id.
- **Opener.** A capture-phase `click` listener on `document` matches `button[data-sidebar-opener]`, cancels the event and posts `ui.opener`. When the port is closed or two pings are missed, clicks pass through and DSH's own drawer opens.
- **Composer.** Focus the last focused `[contenteditable="true"]`; try `execCommand('insertText')`, then a `beforeinput` event, then a synthetic `paste`; confirm that the text grew. `ok: false` makes Java copy to the clipboard and say so.

### B.7 Asset store (M8)

- **Scope.** `GET` on the server origin under `<base>plugins/` with `rev=` in the query: anonymous and immutable [V report 06 §5]. Should: `<base>assets/` files with a content hash in the name. Never HTML, `/api/`, WebSocket, `POST`, range requests or other hosts.
- **Key.** SHA-256 of origin + path + `?` + query. A new `rev` is a new key. Entries that no boot graph named for 14 days are collected.
- **Read.** `shouldInterceptRequest` looks in an in-memory index (no SQLite on the IO thread). A hit returns `WebResourceResponse(mime, "utf-8", GZIPInputStream(file))` with `Cache-Control: public, max-age=31536000, immutable`. A miss, a size mismatch or an IO error returns `null` and marks the entry `bad`. The first load never passes through app code.
- **Fill, harvest.** After content-ready and 3 s of idle, the page reads each batch URL of `__DSH_BOOT__` with `fetch(url, {cache: 'force-cache'})` (0 network bytes when Chromium still has it) and posts the text in chunks. Java checks origin, scope and total length, gzips at level 6 and commits.
- **Fill, prefetch (Should).** A `JobScheduler` job on an unmetered network while charging reads the index with `CookieManager.getCookie`, parses `__DSH_BOOT__` (`BootGraph.java`) and fetches changed batches with `HttpURLConnection`. It skips servers that used HTTP Basic and stops when the reply is not the DSH index.
- **Format.** The app's own gzip of the decoded body, so storage does not depend on how the server encoded it.
- **Invalidation.** By `rev` only. A `boot_rev` change schedules a harvest. `Settings.assetsIntercept = on | metered-only | off`.

### B.8 Widgets and deep links

`widget.json` schema 1:

```json
{"schema":1,"generatedAt":0,"hideTitles":false,"voiceReady":false,"current":3,
 "servers":[{"id":3,"name":"","host":"","imageRev":0,"health":"ok","lastOkAt":0,
   "counts":{"running":0,"unread":0,"needsInput":0},"firstInputSessionId":"",
   "recent":[{"sessionId":"","title":"","workspace":"","updatedAt":0,"state":"input|running|unread|failed|idle"}]}]}
```

At most 4 servers and 8 recent rows each. No address path, cookie or token.

| Widget | Final behavior |
| --- | --- |
| **DSH server**, 2×2 (2×1 to 4×2) | Image or motif, name, health, needs-input, running and unread counts, `Updated 14:32`. Tap opens the server; the needs-input line opens that session. 4×2 adds the last session title and **+**. |
| **DSH recent sessions**, 4×2 (3×2 to 5×4) | Header (mark, name, updated time) and 3 to 6 **static** rows chosen by size. Tap a row to open that session. No `RemoteViewsService`: every intent stays immutable and the widget does not depend on a collection service under MIUI. No refresh button, because 0.0.3 cannot refresh while the app is dead. |
| **DSH quick actions**, 4×1 (2×1 to 5×1) | New session, Search, Dictate (replaced by Scan until a voice pack is ready), Scan QR code. |

- All three follow the current server. Per-widget choice is deferred: a configure activity cannot return a result from the `singleTask` `MainActivity`.
- Links: `dshremote://open|new|search|dictate|scan?server=<id>&session=<id>&ws=<id>` as explicit-component immutable `PendingIntent`s with unique data URIs. There is no intent filter for the scheme. `MainActivity` is exported for the launcher, so `Links.java` treats every intent as untrusted: the server id must exist, ids must match `^[A-Za-z0-9_.:-]{1,128}$`, and `new` and `dictate` need the extra `widget.token` (random per install); without it the link only opens the app.
- Updates: after a store transaction the snapshot is rebuilt (2 s debounce); when its hash changed, widgets are updated at most every 30 s, and at once on a server switch or health change. `updatePeriodMillis="0"`. Providers load neither WebView, Blood nor `libdshremote`.

### B.9 Voice

- **Engine.** `libdshasr.so`: C JNI over `libtinyasr.a` from `vendor/tinyasr/` at `39021c5372df`, built with pinned Rust 1.101.0 and `--offline --locked`. Loaded lazily inside `try/catch (UnsatisfiedLinkError)`. One `DshAsr` thread makes every call.
- **Models.** Two packs. فارسی is `fa.tzf` with `lang=fa` (35.8 MB download): it keeps English technical words in Latin letters, which dictation to a coding agent needs. English is `en-ru-uk.tzf` with `lang=en` (33.4 MB): same accuracy as `en-fa` on the test clips and faster. Each needs `silero_vad.onnx` (1.9 MB). `en-fa.tzf` is not offered: it drops English speech inside Persian [V report 02 §1]. The SHA-256 values of the unpacked files are pinned from report 02.
- **Download.** A consent sheet shows size, GPL-3.0-or-later, the source link and the two hosts. Then `HttpURLConnection` with `Range` resume to `.part`, `GZIPInputStream` plus hashing, atomic rename. Sources: GitHub raw at the pinned commit, then Hugging Face at `7a22af6ecb5b`. **Import from file** (`.tzf` or `.tzf.gz`, same hash check) is Must: both hosts can be unreachable.
- **Capture.** `AudioRecord(VOICE_RECOGNITION, 16000, CHANNEL_IN_MONO, ENCODING_PCM_16BIT)`, 40 ms reads, conversion to float in C, 5 minute limit, stop in `onPause`. Report "no sound" when the peak stays under 0.001 for 2 s. Refuse to start while `AudioManager.getActiveRecordingConfigurations()` is not empty; `MicrophoneGate` denies page requests while native capture runs. Both use one `PromptQueue`; the native request code is 105.
- **Recognition.** A live session with `beam=1`, `low_cpu=1`. If summed push time passes 70% of audio time, buffer and decode with the file API at stop.
- **Entry points.** Quick panel **Dictate**, drawer footer microphone, widget link. All open the `VOICE` dock over the live page. Stop inserts through `composer.insert`, else the clipboard.
- **Safety.** `kv["voice.guard"]` is set before load and first push and cleared after. If it is found set at launch, voice is disabled with a notice, because a Rust panic aborts the process. Models are freed after 3 idle minutes and on `TRIM_MEMORY_RUNNING_CRITICAL`.

### B.10 Security rules that hold everywhere

- Bridge and intercept act on the server origin only. The nonce, target origin, allow-lists and size caps of B.6 apply. Page messages are untrusted input: types, lengths (title ≤ 512), id pattern and counts (≤ 5,000 sessions per server) are validated.
- Logs carry codes, counts and durations only: never titles, URLs, message text or exception text from page data.
- No cookie, token, login link, HTTP Basic credential or microphone audio is written to SQLite, `kv`, `widget.json`, logs or screenshots. Dictation text is kept only in `voice_history`, which has a setting and a clear action.
- A certificate error stays fatal in WebView and in every native request.

## C. Work breakdown and write scopes

A workstream edits only its own files. Shared files belong to WS8, which lands the stubs of checkpoint C0 first; other workstreams send WS8 a patch for a shared file instead of editing it. String resources are split per owner (`values/strings_<ws>.xml`). Every class stays in the package `ir.aturzone.dshremote`.

| WS | Owns: modify (M), add (A) |
| --- | --- |
| **WS1 Blood shell** | M `core/model.blood`, `screens.blood`, `widgets.blood`, `servers.blood`, `model_tests.blood`. A `core/dock.blood`, `drawer.blood`, `switcher.blood`, `panel.blood`, `rows.blood`, `editors.blood`, `links.blood`, `drawer_tests.blood` |
| **WS2 Blood art and motion** | M `core/tokens.blood`, `fx.blood`, `art.blood`, `art_data.blood` (generated), `scripts/gen_art.py`, `scripts/make_icons.py`, `assets/art/*`. A `core/motion.blood`, `skeleton.blood`, `server_face.blood`, `android/res/drawable/ic_dsh_*.xml` (generated) |
| **WS3 Dock and server media** | A `ShellDock.java`, `DockSpring.java`, `EdgeGesture.java`, `ServerImages.java`, `CropMath.java`, `ImagePicker.java`, `Links.java`, tests `DockSpringTest`, `CropMathTest`, `LinksTest` |
| **WS4 Store and bridge** | A `Store.java`, `StoreSchema.java`, `Json.java`, `SessionMerge.java`, `RowsCodec.java`, `PageBridge.java`, `BridgeProtocol.java`, `SessionSync.java`, `SessionNav.java`, `WidgetSnapshot.java`, `Settings.java`, `res/raw/dsh_bridge.js`, tests `JsonTest`, `SessionMergeTest`, `RowsCodecTest`, `BridgeProtocolTest`, `WidgetSnapshotTest`, `android/tests/dsh_bridge_test.py`, `android/tests/fixtures/*` |
| **WS5 WebView performance and cache** | M `WebPages.java`, `WebShell.java`, `WebLayer.java`, `SiteData.java`. A `AssetStore.java`, `AssetIndex.java`, `AssetHarvest.java`, `BootGraph.java`, `PrefetchJob.java`, `MemoryPolicy.java`, `Perf.java`, tests `BootGraphTest`, `AssetIndexTest`, `MemoryPolicyTest` |
| **WS6 Voice** | A `vendor/tinyasr/**` with `UPSTREAM-COMMIT`, `voice/native/dshasr_jni.c`, `voice/tests/asr_cli.c`, `scripts/build-voice.sh`, `scripts/test-voice-host.sh`, `TinyAsr.java`, `VoiceModels.java`, `VoiceCapture.java`, `VoiceController.java`, `VoiceEvents.java`, `core/voice.blood`, `res/values/strings_voice.xml`, `licenses/GPL-3.0.txt`, `licenses/tinyasr.txt`, `licenses/Silero-VAD.txt`, tests `VoiceEventsTest`, `VoiceModelsTest`. M `MicrophoneGate.java`, `PromptQueue.java` |
| **WS7 Widgets** | A `WidgetServer.java`, `WidgetRecent.java`, `WidgetActions.java`, `WidgetRenderer.java`, `WidgetIntents.java`, `MarkBitmap.java`, `res/layout/widget_*.xml`, `res/xml/widget_*_info.xml`, `res/drawable/widget_*.xml`, `res/drawable-nodpi/widget_preview_*.png`, `res/values/strings_widgets.xml`, `res/values/widget_dimens.xml`, `res/values-v31/widget_dimens.xml`, `scripts/make_widget_previews.py`, tests `MarkBitmapTest`, `WidgetRendererTest` |
| **WS8 Integration, build, QA, docs** (root agent or one dedicated agent) | M `app/host.blood`, `app/native/bridge.c`, `app/package.blood`, `MainActivity.java`, `NativeBridge.java`, `AndroidManifest.xml`, `res/values/{strings,colors,ids,styles}.xml`, `scripts/{build-apk,check,check-apk,toolchain}.sh`, `scripts/check_api_levels.py`, `.github/workflows/ci.yml`, `version.properties`, `README.md`, `NOTICE.md`, `docs/DESIGN.md`, `.gitignore`, `android/tests/PolicyTest.java`. A `Contract.java`, `PageHooks.java`, `LICENSE`, `android/selftest/java/**`, `scripts/qa/*`, `scripts/gen_fixtures.py`, `core/rows_fixture.blood` (generated), `docs/ARCHITECTURE.md`, `docs/QA-0.0.3.md` |

Interfaces that WS8 lands as compiling stubs at C0, so that the others can work in parallel:

- `Contract.java` with the op, event and query numbers of B.5; the same constants in `app/host.blood` and `core/model.blood`.
- Blood sub-states and sub-messages. `Model` gains `dock: DockState`, `drawer: DrawerState`, `panel: PanelState`, `voice: VoiceState`. `Msg` gains `.Dock(DockMsg)`, `.Drawer(DrawerMsg)`, `.Servers(ServersMsg)`, `.Panel(PanelMsg)`, `.Voice(VoiceMsg)`, `.Link(LinkMsg)`. `Model.on` only delegates to `fn <State>.on(...)` in the owner's file. `core/editors.blood` exposes `Model.editor_ids()` and per-id `write` and `receive`, so `host.blood` never names a field.
- WS2 → WS1 and WS6: `spring_step(pos, vel, target, dt)`, `Breath`, `skeleton_row`, `waveform(levels, phase)`, `server_face(v, key, server, size, state, backdrop)`, `scan_sweep`, twelve new `Icon` variants, tokens `DRAWER`, `STATE_DONE`, `STATE_INPUT`, `STATE_IDLE`, `A_SKELETON`, `panel_width(w)`.
- `PageHooks { onDocumentStart(web, serverId, server, url); onCommitted(…); onFinished(…); WebResourceResponse intercept(serverId, server, request); onClosed(serverId) }`. WS5 calls it from `WebShell.PageClient`; `PageBridge` (WS4) and `AssetStore` (WS5) implement it.
- `ShellDock { enum Dock { FULL, PARKED, LEFT, RIGHT, VOICE }  attach(WebLayer, BloodView)  set(Dock, animate)  dock()  onBack()  ready(seq)  Listener { onPrepare(dock, seq); onSettled(dock) } }`.
- `Store { get(ctx)  mirrorBook(json)  apply(serverId, SessionMerge.Batch)  deleteServer(id)  requestRows(serverId, RowsCodec.Query, callback)  cachedRows(serverId)  addListener(…) }`, and `WidgetSnapshot { build(store)  write(ctx)  read(ctx) }`.
- `WebPages` additions: `present(id)`, `frontId()`, `loadingIds()`, `preload(id)`, `trim(level)`, `frontShell()`. `WebShell` additions: `evaluate(js)`, `postMessage(…)`, `hooks`.
- `VoiceController { handle(command)  onTrim(level)  onPause()  Listener { onState; onLevel; onText } }`.

Integration order (WS8 merges): C0 stubs → WS2 tokens and primitives → WS4 store and `Json` → WS3 dock → WS5 page lifecycle → WS1 panels → WS7 widgets → WS6 voice → `host.blood`, `MainActivity`, manifest and scripts last at each checkpoint.

Test rules: pure logic goes into classes without Android types and runs on the host JVM. `org.json` is a stub in `android.jar`, hence `Json.java`. `scripts/build-apk.sh` runs every `android/tests/*Test.java` main class. SQLite, WebView, JNI and image code run in the debug-only self-test of `android/selftest/` (`scripts/build-apk.sh --debug`, never released; `check-apk.sh` keeps refusing a debuggable release). Phone control goes through the Agent Phone CLI, never raw adb.

## D. Sequence, checkpoints and acceptance

### D.1 Checkpoints

| # | Content | Exit condition |
| --- | --- | --- |
| C0 | Stubs and contracts; debug variant; `Perf`; 0.0.2 baseline on the phone; spikes S1–S6 | Both scripts green; each spike has a written verdict; `overlayMode` and `assetsIntercept` defaults chosen |
| C1 | Store and Book v2; dock with Home ↔ page; M7; `libdshasr.so` built in CI; tokens, icons, motion primitives | No `surfaceDestroyed` across 20 Home ↔ page moves; Cancel keeps a load; 0 idle frames after 10 s |
| C2 | Bridge sync; read-only drawer; open and new session; server switcher and manager; images | Drawer rows without network after a cold start; warm switch inside a page; image visible on Home and in the drawer |
| C3 | Quick panel; widgets and deep links; asset store; voice end to end; Should items by priority | Gates G3–G5 measured; reference clips transcribed on the phone; three widgets live |
| C4 | Motion polish, accessibility, reduced motion, regression matrix, low-speed matrix, docs, license, release | Section D.2 met or the deviation documented; tag `v0.0.3` |

### D.2 Acceptance targets

| Area | Target | Tool |
| --- | --- | --- |
| Surface churn | 0 `surfaceDestroyed` while the activity is started | `Perf`, logcat |
| Cold start | First Blood frame ≤ 400 ms; drawer rows ≤ 150 ms later, 0 bytes | `am start -W`, proxy log |
| Drawer | First moving frame ≤ 2 frames after tap or drag; at rest ≤ 300 ms; ≤ 1% janky frames | Perfetto FrameTimeline |
| Idle | 0 Blood frames from 10 s after the last input on Home (0.0.2: 60–120 per second) | `Perf` frame counter |
| Warm server switch in a page | ≤ 100 ms, 0 bytes | `Perf`, proxy log |
| Repeat open, Chromium cache intact | 0 bytes under `/plugins/` (no regression) | proxy log |
| Repeat open after Android "Clear cache" | 0 bytes under `/plugins/` (0.0.2: about 3.6 MB, 3 min at 20 KB/s, 12 min at 5 KB/s) | proxy log |
| Cancel then reopen during a first load at 20 KB/s | Total ≤ 4.32 MB + 5% (0.0.2: up to +3.6 MB per cancel) | proxy log |
| First cold load | **Unchanged: 4.32 MB.** Only DSH can reduce it | proxy log |
| Session list | No second `session/list` when the fetch tap works; otherwise at most one per 24 h per server | proxy log |
| Voice | Airplane mode: both reference clips exact; file mode ≥ 3× real time; first partial ≤ 2 s; added peak RSS ≤ 120 MB; ZWNJ and line breaks survive insertion | self-test, `dumpsys meminfo` |
| Widgets | Updated ≤ 35 s after a state change while the app is alive; a row tap reaches the session ≤ 1 s when warm; correct after reboot | phone QA |
| Image | A 12-megapixel photo becomes a 256 × 256 JPEG of ≤ 40 KB; survives restart; removed with the server | self-test |
| APK | ≤ 4.0 MB; two stored, 16 KB aligned libraries; same five permissions | `check-apk.sh` |

### D.3 Low-speed plan

The existing USB-reverse throttling proxy against a local DSH or a replay server, never production. Profiles: 5, 20 and 50 KB/s; 400 ms latency; 1% loss; a forced disconnect at 50% and 90% of the largest combo.

Scenarios, each before (0.0.2) and after: first open; Cancel at 50% then reopen; Retry after a disconnect; repeat cold open; repeat after "Clear cache"; force-stop mid-load; reboot; three servers in turn; switch servers inside a page; open a session from the drawer by click, by expand-click and by reload; a widget link while the app is dead; airplane mode (Home and drawer from the store, `Offline · updated` line, page failure screen).

### D.4 Regression matrix (0.0.2 behavior that must hold)

QR scan and torch; add, edit and remove; login link used once and never stored; gateway sign-in restyle; HTTP Basic prompt; downloads; file upload; DSH's own voice input through `MicrophoneGate`; external links; Back through DSH history; rotation and landscape; font scale 1.3 and 2.0; TalkBack on every new panel; renderer crash recovery; reopen after process death; certificate error refusal.

### D.5 Gates and rollback

| Gate | Pass | Otherwise |
| --- | --- | --- |
| G1 dock by translation (S1) | No visible lag between hole and surface on the QA phone; the editor works while translated | `overlayMode = ontop`; if that fails too, `swap` |
| G2 bridge (S2) | Opener cancelled; a scripted click opens a session; insertion works | Opener: edge drag plus a native handle. Click: storage and reload only. Insertion: clipboard |
| G3 asset store (S3) | (a) V8 code cache: cold boot with intercepted scripts within 15% or 300 ms of the Chromium path, median of 5. (b) Encoding: a decoded body without `Content-Encoding` executes, and the harvest returns complete text. (c) Revision: a changed `rev` misses the store and loads from the network. (d) Cookies: the native index request sends only what `CookieManager` returns for that URL, and a login-page reply stops the job. (e) Offline: store hits are served in airplane mode and the drawer shows cached rows | (a) fails: `assetsIntercept = metered-only`, which intercepts only when the Chromium cache directory is nearly empty and the network is metered. (b) or (c) fails: `off`. (d) fails: no prefetch job |
| G4 TinyASR (S4) | Reference clip exact, ≥ 3× real time, no abort in 20 runs | Voice ships off by default behind a setting, or moves to 0.0.4; licensing still lands |
| G5 widgets under MIUI (S5) | Static widgets update while alive and survive a recents swipe | Documented limitation; keep the last snapshot with its time |

Every fallback is a default of `Settings`, not a code removal.

## E. Risks, unknowns and first spikes

| # | Spike or risk | Mitigation |
| --- | --- | --- |
| S1 | Translated `SurfaceView` on MIUI 14 and Android 9–11: hole lag, the parked surface, the native editor, the IME follower | Two days at most; the fallbacks of A.3 are already designed |
| S2 | Cancelling the opener click, scripted row clicks, expanding workspaces, `localStorage` timing at cold start, the `fetch` tap, Lexical insertion, which keys `session/control` carries | Every step is feature-detected with a fallback; record key names only, never content |
| S3 | V8 code cache for intercepted responses; native index fetch with cookies; whether the gateway returns the DSH index or a login page | Gate G3; skip prefetch on any non-index reply |
| S4 | TinyASR on ARM hardware: speed, `VmHWM`, aborts | `voice.guard`; the file-mode fallback; hash check before every load |
| S5 | MIUI: widget updates, autostart limits, preview rendering | Static `RemoteViews`; no service; honest captions |
| S6 | GPL: app relicense, model redistribution by download, Rust build reproducibility | Not legal advice. Vendored source, pinned commit, in-app license and source link, tag equals source. Build twice and compare; if the bytes differ, weaken the README's byte-for-byte claim |
| R7 | Live running and needs-input state without `$events` | Hot-set polling (B.6); otherwise the state is as old as the freshness line says |
| R8 | The DSH DOM changes (`data-row-key`, `data-sidebar-opener`, the storage key) | Feature detection and pass-through. Ask DSH upstream for a session deep link and an `openSession` hook |
| R9 | One renderer for all pages plus a 50–105 MB voice model | `MemoryPolicy`: at most one hidden page while a model is loaded; free on trim |
| R10 | No phone was connected during research (`agent-phone devices` was empty) | C0 cannot close without the phone; WS8 checks `agent-phone doctor --json` first |
| R11 | Model hosts unreachable on the user's network | Import from file is Must |
| R12 | Blood 0.0.25 limits: image corner clipping, list paging, editors inside a panel | WS2 checks clipping in week one (fallback: Java bakes the squircle alpha); WS1 keeps row heights fixed |

## F. Workstream briefs (paste one per agent)

**All agents.** Read this plan and the reports named in your brief. Edit only your files (section C). Do not touch `app/android/**` or `vendor/blood/**`. No new dependencies, no Gradle, no AndroidX. No secrets, titles or URLs in logs. Run `scripts/check.sh` and `scripts/build-apk.sh` before handing off. Send WS8 a patch for any shared file.

- **WS1 Blood shell** (reports 03, 05). Build `DockState` and the drawer pages Sessions, Servers, Edit server and Add server; the quick panel; Home recents and status chips; Book v2 with `move` and `set_image`; rows page decoding from the fixture; back order; accessibility labels. Render from `ON_ROWS` only. Keep rows out of `snapshot()`. Tests: every transition in `drawer_tests.blood`, the 0.0.2 book literal, the rows fixture.
- **WS2 Blood art and motion** (report 05 §1, §4, §5). Add the five tokens and twelve icons; `motion.blood` (spring, time-based breath with rest, skeleton sweep, dissolve, waveform, scan sweep) with tests for rest, reduced motion and stalled clocks; `server_face` with image and motif; the connect skeleton; generated widget drawables. Extend the contrast and no-blue tests.
- **WS3 Dock and server media** (reports 04 §2.1, 05 §2). Run spike S1 first. Build `ShellDock` with all three overlay modes, the edge gesture, the spring, gesture exclusion and accessibility focus; `ImagePicker` and `ServerImages` (B.4); `Links` (B.8). JVM tests for the spring, crop math and link validation.
- **WS4 Store and bridge** (reports 03, 04 §2.2, §2.5). Run spike S2 with WS5. Build `Json`, the schema, `SessionMerge` (pure), `Store`, `RowsCodec`, `dsh_bridge.js`, `PageBridge`, `SessionSync`, `SessionNav`, `WidgetSnapshot`, `Settings`. Chrome test for the script against a fake page with stub `fetch` and `WebSocket`.
- **WS5 WebView performance and cache** (reports 04, 06 §5). Run spike S3. Rework `WebPages` so that a load survives Cancel, Retry and a server switch (front page versus loading pages), with preload (skipped on a metered network unless that server's assets are stored), an adaptive pool and trim levels. Replace the content poll with the bridge signal, keeping the poll for non-DSH pages. Build `AssetStore`, `AssetHarvest`, `BootGraph`, `PrefetchJob`, `Perf`. Never call `clearCache`.
- **WS6 Voice** (report 02). Run spike S4. Vendor tinyasr at the pinned commit; write the production JNI (PCM16 input, `byte[]` JSON output) and `build-voice.sh`; build `TinyAsr`, `VoiceModels` (consent, resume, unpack, hash, import, delete), `VoiceCapture`, `VoiceController`, `VoiceEvents`, `core/voice.blood` (strip, packs page, history page) and the shared `PromptQueue`. Add the license files. Host test with the two reference clips when `TINYASR_MODELS` is set.
- **WS7 Widgets** (report 05 §3). Run spike S5. Build three providers on static `RemoteViews`; `WidgetRenderer` (pure view model plus binding); `MarkBitmap`, equal to Blood's `mark_dots` on shared vectors; size buckets; previews; content descriptions; the hide-titles mode.
- **WS8 Integration** (all reports). Land C0. Own the shared files, the FFI `dsh_query`, the manifest (three receivers, the job service, `onNewIntent`), two-library packaging, the Rust toolchain lookup and CI step, the debug variant and self-test, the QA scripts, baselines, gate verdicts, docs, license and release.

## G. Documentation, versioning and release

| File | Change |
| --- | --- |
| `version.properties` | `versionName=0.0.3`, `versionCode=3` |
| `LICENSE` (new), `licenses/GPL-3.0.txt`, `NOTICE.md` | App code under GPL-3.0-or-later. Rows for tinyasr (pinned commit), the models, Silero VAD (MIT) and YODAS (CC BY 3.0), and for the test clips if they are committed |
| `README.md` | Features, install, permissions (unchanged list, new uses), privacy (model hosts, dictation history, widget titles, stored images), known limits (first load still 4.32 MB, widgets refresh only while the app is alive), build needs (Rust 1.101.0 and the Android target), license section, source link for each release |
| `docs/DESIGN.md` | Dock, panels, new tokens, motion table, image treatment, widgets |
| `docs/ARCHITECTURE.md` (new) | Layers, store, bridge protocol, asset store, contract numbers |
| `docs/QA-0.0.3.md` (new) | Baselines, gate verdicts, matrices, measured results against D.2 |
| `scripts/check-apk.sh` | Two libraries, `assets/licenses/GPL-3.0.txt`, same five permissions, not debuggable |
| `scripts/toolchain.sh`, `scripts/build-apk.sh`, `ci.yml` | Find `cargo`; build, link and strip `libdshasr.so`; pinned `rustup` install with the Android target; cached model download with SHA-256 for the host voice test |

Release steps:

1. All checkpoints closed and `docs/QA-0.0.3.md` complete.
2. `scripts/check.sh` and `scripts/build-apk.sh` green locally and in CI on `main`.
3. Install `dist/dsh-remote-0.0.3.apk` over 0.0.2 on the QA phone; confirm that servers and sign-ins survive the upgrade.
4. Check that the tag's tree holds the complete corresponding source, including `vendor/tinyasr/`.
5. On the owner's go-ahead, push `main` and the tag `v0.0.3`; CI attaches the APK and checksum to a pre-release whose notes name the license and link the source tag.
6. File upstream DSH issues for D0–D2 and for a session deep link.

## Summary: decisions and first steps

1. The native app stays Blood on one `BloodView`; Java adds only the dock, scrim, storage, bridge, widgets and audio.
2. Overlay: the opaque Blood surface is docked by view translation and never `GONE`; the fallback is an on-top translucent surface, then full-screen swap.
3. Blood's `TRANSLUCENT` mode is a media overlay behind the window, so a second translucent `BloodView` cannot work.
4. Server switching and management live inside the drawer; a cold target loads beneath the current page.
5. Custom images: picker → center crop → 256 px JPEG → Blood RGBA upload and widget bitmap; the motif is the fallback.
6. Memory: framework SQLite for everything except the Book, which stays Blood-written JSON mirrored into SQLite.
7. Data: an in-page bridge over a WebMessage channel with three streams, a hot-set state poll, and never `$events`.
8. Opening a session: click, then expand and click, then storage write and reload; search falls back from unary to stream on 404.
9. Assets: intercept reads from a durable store filled by harvesting Chromium's cache; the first load is untouched and stays 4.32 MB.
10. Widgets: server, recent sessions (static rows) and quick actions, from one `widget.json`, with token-guarded links.
11. Voice: a native TinyASR JNI library, packs `fa.tzf` and `en-ru-uk.tzf`, import from file, a Blood strip, insertion with clipboard fallback.
12. The app becomes GPL-3.0-or-later with vendored tinyasr source and an in-app license notice.
13. Eight write scopes with no overlap; WS8 owns every shared file and lands the stubs first.
14. First steps: WS8 lands C0 and records the 0.0.2 baseline; spikes S1–S5 run on the QA phone; S6 is a license review.
15. Gates G1–G5 choose defaults through `Settings`; nothing is claimed in the release notes that section D did not measure.
