# Performance and persistent memory: findings and vNext architecture

Research date: 2026-12-29. Subject: DSH Remote 0.0.2 (`4ca8382`), DSH master 0.4.0-rc.1 at `/home/atur/Workspace/deepseek-harness`, and Chromium `HEAD` for WebView cache rules.

Method: source reading of the app and of DSH's web server, plus one compression experiment on the 110 client bundles of the DSH 0.2.2-rc.5 installed on this host (`/tmp/dsh-perf-exp/measure.mjs`, volatile). No phone was connected (`agent-phone doctor`: `devices: []`), so **nothing here was measured on a device**; device numbers come from `README.md` and `docs/DESIGN.md`. This report builds on [03-dsh-workspaces-api.md](03-dsh-workspaces-api.md) (bridge, store fields) and [02-tinyasr-voice.md](02-tinyasr-voice.md) and does not repeat them.

Legend: **[V]** read in source, **[M]** measured here, **[I]** inferred, **[E]** estimate to confirm on the phone, **[U]** unverified.

## 1. Where time and memory go today

### 1.1 Network and cache

| # | Finding | Evidence | Effect |
| --- | --- | --- | --- |
| N1 | **An interrupted script download restarts from byte 0.** Combos are gzipped on the fly with no `ETag`, `Content-Length` or `Range`. Chromium keeps a truncated entry only with `Content-Length`, a strong validator and **no `Content-Encoding`**. | [V] DSH `packages/client/modules/src/index.ts:1225`, `packages/host/webserver/src/index.ts:308`; Chromium `net/http/http_cache_writers.cc` `ShouldTruncate()` | The 1.96 MB combo is one 392 s transfer at 5 KB/s. A drop inside it discards it. A compressed response can never resume in WebView's cache, whatever headers DSH adds. |
| N2 | **Cancel and Retry destroy the download.** Back on the connecting screen runs `cancel()` → `close()` → `WebShell.destroy()`; Retry runs `loadUrl` again. The notice after 5 s invites both. | [V] `WebPages.java:191-196`, `WebShell.java:130-132` | With N1, leaving at minute 6 of 6.5 loses every unfinished file. Possibly why 20 KB/s took 6.5 min against 3.6 min of pure transfer [I]. |
| N3 | **DSH ships gzip level 1.** | [V] DSH `packages/bundle/web-app/cordis.patch.yml:212-214` | 16–45% of script bytes are avoidable (table below). |
| N4 | **`rev` is not a content hash.** It hashes mtime, ctime and size; a combo's `rev` hashes its members' `rev`s. | [V] `modules/src/index.ts:229,441` | A DSH reinstall, update or one rebuilt plugin re-downloads whole combos. |
| N5 | **The WebView cache is small and purgeable.** 20 MiB by default; on current WebView 0.1 × the app's cache quota, clamped to 20–320 MiB. One entry may use max(limit/8, 5 MiB). It lives in `cacheDir`. | [V] Chromium `android_webview/common/aw_features.cc`, `net/disk_cache/simple/simple_backend_impl.cc` | Three servers × 3.6 MB fill 54% of 20 MiB. Eviction, "Clear cache" or storage pressure brings back the 14-minute load. The phone's limit is [U]. |
| N6 | **`session/list` is a 309 KB POST on every boot**; DSH Web opens the saved session only after both lists arrive. | [V] report 03 §3–5 | 62 s at 5 KB/s on every cold open. `shouldInterceptRequest` cannot serve it: request bodies are not exposed. |
| N7 | `/plugins` is anonymous; dist files are `no-cache` with a weak ETag; HTTP/1.1 only; no Service Worker. | [V] `modules/src/index.ts:620`, `frontend-static/src/index.ts:100` | A native downloader needs no DSH cookie for scripts; a gateway in front still needs its own. |

Compression of the 110 installed client bundles, 9,810,433 bytes raw [M]:

| Encoding | Bytes | Against gzip -1 | Time |
| --- | --- | --- | --- |
| gzip -1 (shipped) | 2,631,468 | — | 71 ms |
| gzip -9 | 2,217,189 | −15.7% | 189 ms |
| brotli -5 | 1,761,365 | −33.1% | 160 ms |
| brotli -11 | 1,460,807 | −44.5% | 11.7 s, once per `rev` |

Applied to the 3.91 MB of scripts, brotli -11 gives about 2.17 MB: the first load falls from 4.32 MB to about 2.6 MB, 14.4 → 8.6 min at 5 KB/s [E]. Brotli needs HTTPS. Whether the access gateway recompresses is [U].

### 1.2 App

| # | Finding | Evidence | Effect |
| --- | --- | --- | --- |
| A1 | **Showing a page destroys the Blood surface; leaving rebuilds it.** `onFrontChanged` sets the BloodView `GONE`; `surfaceDestroyed` may block the main thread up to 400 ms; the return builds a new Vulkan swapchain. | [V] `MainActivity.java:220-232`, `BloodView.java:549-576` | A dark gap on every list ↔ page move; no native drawer can sit over a page. |
| A2 | **Content readiness is polled every 300 ms** with `innerText`, which forces layout. | [V] `WebShell.java:365-381` | Up to 300 ms on every cold open. |
| A3 | Performance CSS is injected only in `onPageFinished`. | [V] `WebShell.java:341-357` | On a slow link it arrives minutes late. |
| A4 | **Home draws every vsync forever** while a current server exists, and its phase counts frames, so it runs twice as fast at 120 Hz. | [V] `core/fx.blood:14,103-119`, `app/host.blood:91,110` | Continuous 60–120 fps Vulkan work at `URGENT_DISPLAY` priority: battery, heat, CPU taken from a loading page. |
| A5 | The first WebView is created on the tap, on the main thread; nothing is preloaded; no `onTrimMemory`; `MAX_WARM = 3` is fixed. | [V] `WebPages.java:24,246-267` | Start-up cost on the first tap [E 150–400 ms]. All WebViews share one renderer [I]: one kill drops three pages. |
| A6 | Process death keeps only the front server id. | [V] `MainActivity.java:63-64,110-113` | Every background kill reloads from the network, N6 included. |
| A7 | Launch reads three values over JNI twice each, one being `WebView.getCurrentWebViewPackage()`, used only by Help. Every non-move input encodes the snapshot to JSON. The server list is one unversioned `SharedPreferences` string. | [V] `app/host.blood:65-72,99-105`, `NativeBridge.java` | Small today [E 10–40 ms at launch]; O(state) per touch if drawer data enters `Model`. |
| A8 | `MainActivity` is `singleTask` without `onNewIntent`. | [V] manifest | Widget taps cannot reach a running app. |

## 2. Target architecture

### 2.1 Composition: no surface churn

Spike first [U]: replace `setVisibility(GONE)` with `blood.setTranslationX(-width)`. From Android 7 a SurfaceView's position follows the render thread, so hole and swapchain move without reallocation. The same property animates the drawer: the Blood surface slides over the page under a Java animator, with a scrim `View` between the layers. Blood draws the drawer once; the slide costs no Blood frames and no WebView raster. Check Android 9–11 and MIUI for one-frame lag. Cost: one retained swapchain, about 30 MB [E]; release it at `TRIM_MEMORY_UI_HIDDEN`.

### 2.2 Persistent store

| Option | Verdict |
| --- | --- |
| Room | Rejected: needs AndroidX, annotation processing and Gradle; the build is `javac` + `d8`. |
| JSON file per server | Fine for a first read-only drawer; every stream delta rewrites the file. |
| **Framework SQLite** | **Recommended**: no dependency, transactions, incremental upserts, paged reads, per-server delete. |

- `databases/dsh.db`, `PRAGMA user_version`, WAL; one single-thread executor, never the main or Blood thread.
- Tables keyed by `server_id`: `servers`, `workspaces`, `sessions` (fields of report 03 §7 plus `position`, `pinned`, `archived`), `sync(stream, fetched_at, generation)`, `assets(key, url, rev, bytes, sha256, state, last_used_at)`, `pending_actions`. Index `sessions(server_id, archived, updated_at DESC)`.
- Migration: keep the `servers` preference and Blood's `Book` JSON for one release; `NativeBridge` mirrors every `SAVE` into `servers`. Later `READ_SERVERS` is generated from the table.
- Server switch: Blood holds one page of rows (about 200) for one server; switching is one indexed `SELECT` [E < 5 ms].
- Removing a server deletes its rows, asset files and screenshot in the step before `SiteData.clearHost`.
- Widgets read one `files/widget.json` written with `android.util.AtomicFile`, so a widget broadcast opens neither the database nor WebView.
- Cookies stay only in WebView's `CookieManager`, read at call time and never copied to the database, widget file, logs or screenshots. Optional: one androidx.webkit profile per server isolates cookies, storage and cache, and would remove both README cookie limitations [U on the phone's WebView].

### 2.3 Durable assets and prefetch

| Option | Verdict |
| --- | --- |
| A. Chromium cache, used well (P0-1, quota) | **First.** Keeps the V8 code cache. N1 and N5 remain. |
| B. Prefetch in a hidden WebView | **First.** Same cookies, HTTP Basic cache and trust store; fills HTTP and code cache. |
| C. `shouldInterceptRequest` + app disk store | **Second, behind a measurement gate.** Intercepted scripts may lose code-cache eligibility [U]. |
| D. In-app proxy (`ProxyController`) | Rejected: HTTPS is an opaque `CONNECT` tunnel; caching needs an app CA, against the certificate rule. |
| E. Service Worker | Best fit (large, durable, sees `POST`), but DSH ships none; an injected one needs HTTPS and couples to DSH internals. Propose to DSH. |

Design of C (`AssetStore`):

- **Scope.** Only `GET` under `<base>/plugins/` whose query has `rev=`; immutable by DSH's rule, so never revalidated. Never `/api/`, the WebSocket, HTML, `POST` or sign-in hosts. Leave `no-cache` dist files and un-versioned plugin assets to Chromium; their 304s are cheap.
- **Key.** SHA-256 of origin + path + query; a new `rev` is a new key. Keep two generations per server; collect entries the latest boot graph no longer names after 14 days.
- **Storage.** `noBackupFilesDir/assets/`, not `cacheDir`. Store the gzip stream as received and serve through `GZIPInputStream`; its CRC trailer detects truncation. Write `.part`, `fsync`, rename. Budget 150 MB, LRU, configurable.
- **Auth and TLS.** `HttpURLConnection` with the platform trust store; gateway cookie from `CookieManager.getCookie`; after HTTP Basic sign-in return `null` and let WebView load. Follow redirects natively; apply `Set-Cookie` through `CookieManager`.
- **Streaming.** The `WebResourceResponse` stream is a pipe fed by the downloader, so first load is not delayed. Downloads outlive pages. Resuming a partial file needs D3.
- **Gate.** Ship only if cold-process script compile time stays within 15% of Chromium's cached path. Otherwise keep A + B and raise the quota (`androidx.webkit.HttpCache.setQuotaBytes`; version support [U]).

Prefetch: once after the first successful load and after pairing; then a `JobScheduler` job on unmetered network + charging + idle that reads the index document with the WebView cookie, compares batch `rev`s with `assets`, and fetches only changed combos.

| Case | Today | vNext |
| --- | --- | --- |
| First open | 4.32 MB, 14.4 min at 5 KB/s | **Same bytes** without a DSH change. No lost progress; byte progress; native drawer after HTML + list, about 70 s. |
| Warm page | Instant, minus A1 | Instant |
| Cold process, cache intact | About 0.35 MB, 70 s at 5 KB/s before sessions show [E] | Drawer from SQLite in under 150 ms, 0 bytes; page boots behind a screenshot. |
| Cold process, cache lost | 4.32 MB again | 0 script bytes; saves 12 min at 5 KB/s, 3 min at 20 KB/s. |
| After a DSH update | 3.6 MB on next open | No wait if the job ran on Wi-Fi |

### 2.4 WebView

- **Preload the active server** on an idle handler after the first Blood frame; "Continue" then shows a ready page. Skip on metered networks unless the cache is complete.
- **Presentation gate.** One document-start script (vendor `androidx.webkit` for `addDocumentStartJavaScript`; `evaluateJavascript` in `onPageStarted` is a racy fallback) sets the dark base and performance CSS, watches `body` with a `MutationObserver`, and posts "content-ready" on a `WebMessageChannel`. Java then swaps layers inside `postVisualStateCallback`. No polling.
- **Tap DSH's own data.** The script can wrap `fetch` and clone the `api/session/list` reply, so the store fills without a second 309 KB download [U].
- **Session target.** Write `localStorage["dsh.sessions.current"]` before DSH boots (report 03 §5).
- **Settings.** `setOffscreenPreRaster(true)` only on the page about to be revealed. Never `clearCache`. `pauseTimers()` is process-wide; do not use it. With one renderer, priority cannot rank pages; hold fewer pages instead.
- **Memory.** `MAX_WARM` of 1–3 from `getMemoryClass()`. `onTrimMemory`: `UI_HIDDEN` frees the swapchain, `RUNNING_LOW` destroys hidden shells, `RUNNING_CRITICAL` keeps the front page only and frees the voice model.
- **Process death.** A DOM cannot be saved (`saveState()` holds history only). On `onStop`, `PixelCopy` the page to `noBackupFilesDir/shots/<server>.webp`. On restart Blood shows the drawer and that image with a "Reconnecting…" chip until content-ready. The image holds conversation text: private, deleted with the server, optional.

### 2.5 Native workspace and session cache

Stale-while-revalidate as in report 03 §7, with these rules:

- The drawer reads SQLite only and shows the age of its data; it never waits for WebView or network.
- The bridge reduces rows in the page; Java writes a batch in one transaction, coalesces deltas for 250 ms, and posts Blood one sorted page.
- Messages carry server id and page-load number; mismatches are dropped.
- Optimistic pin, archive, rename, mark read and new session: write `pending_actions`, update the row, send the RPC, roll back with a toast on `ok:false`.
- On a slow link, request the list before the combos start.

### 2.6 Three widgets

Glance needs Compose; use `AppWidgetProvider` + `RemoteViews`.

| Widget | Content |
| --- | --- |
| Recent sessions | 4–6 rows from `widget.json.recent` (`RemoteViewsService`; `RemoteCollectionItems` from Android 12) |
| Status | Server, health, running / unread / needs-input counts |
| Quick actions | New session, voice, scan; no data |

- **Push while alive:** after a store transaction rebuild `widget.json`; call `updateAppWidget` only when its hash changed, at most every 30 s.
- **Pull when dead:** `updatePeriodMillis=0`; a `JobScheduler` job every 30–60 min (network, battery not low) calls `session/list` natively. It is 309 KB: unmetered only, or every 6 h on metered, active server only.
- **Taps:** immutable `PendingIntent` to `MainActivity` with `dshremote://open?server=&session=`; add `onNewIntent`.
- The broadcast path must load neither WebView, Blood nor `libdshremote`. Offer a setting that hides titles.

### 2.7 Voice model

Per report 02 §3, plus: download packs with the constrained, resumable downloader; never load or decode during a first-load download or page boot; use big cores minus one, below display priority, and `low_cpu=1` while a reply streams; free after 3 idle minutes and on `RUNNING_CRITICAL`; hold at most one hidden page while a model (50–105 MB RSS) is loaded.

## 3. Measurement plan

Add first: `Perf.java` with `android.os.Trace` sections (`open`, `webview.create`, `commit`, `contentReady`, `present`, `drawer.open`) and duration-only log lines; `reportFullyDrawn()` at the first Blood frame; a debug APK with WebView debugging on.

| Metric | Tool | Target |
| --- | --- | --- |
| Cold start to first Blood frame | `am start -W`, "Fully drawn" | ≤ 400 ms |
| Native drawer, cached | `Perf` | ≤ 150 ms after first frame |
| Drawer and list ↔ page jank | Perfetto FrameTimeline on the SurfaceView layer (`gfxinfo` misses Vulkan frames) | ≤ 1% janky frames at 120 Hz |
| Warm present / cold repeat open on Wi-Fi | `Perf` | ≤ 100 ms / ≤ 2.5 s [E] |
| Bytes, first and repeat | Proxy log; `performance.getEntriesByType('resource')` (`transferSize == 0` is cached) | Repeat: 0 under `/plugins/` |
| JS heap, long tasks, input latency | `performance.memory`, `longtask`, Event Timing | Input p95 ≤ 100 ms while streaming |
| Memory | `dumpsys meminfo` for app and `sandboxed_process` renderer with 1–3 pages | Set after baseline |

Low-speed method: the existing USB-reverse throttling proxy, driven through Agent Phone's typed network commands, against a local DSH or a replay server, not production. Profiles: 5, 20, 50 KB/s; 400 ms latency; 1% loss; and **a forced disconnect at 50% and 90% of the largest combo**, which tests N1 and N2.

Cache-survival matrix, counting re-downloaded bytes after each: Back; swipe from recents; force-stop mid-download and after load; reboot; "Clear cache"; three servers in turn; a WebView update. Run it before and after each phase.

## 4. Roadmap

| # | Change | Files | Saving | Risk |
| --- | --- | --- | --- | --- |
| P0-1 | Cancel backgrounds a loading page instead of destroying it; home card shows progress | `WebPages.java`, `core/model.blood`, `core/screens.blood` | Up to 3.6 MB per cancel | Low |
| P0-2 | Instrumentation and baseline | `Perf.java`, `scripts/build-apk.sh` | Decides the rest | Low |
| P0-3 | Document-start script, observer, visual-state gate | `WebShell.java`, `res/raw/dsh_boot.js` | ≤ 300 ms per open | Low |
| P0-4 | Time-based home animation, ≤ 30 fps, stops after 10 s | `core/fx.blood`, `app/host.blood` | Idle GPU near zero | Low |
| P0-5 | `onTrimMemory`, adaptive pool, lazy version read, `onNewIntent` | `MainActivity.java`, `WebPages.java`, `NativeBridge.java` | Fewer renderer kills | Low |
| P1-1 | Preload the active server | `WebPages.java` | Page boot on "Continue" [E 1–3 s] | Medium |
| P1-2 | Live surfaces, translation drawer (spike) | `MainActivity.java`, `WebLayer.java` | Removes A1 | Medium |
| P1-3 | SQLite store, bridge, `widget.json` | new `DshStore.java`, `DshData.java`, `res/raw/dsh_bridge.js`; `core/*.blood` | Drawer at 0 bytes | Medium |
| P1-4 | Prefetch job, cache quota | new `PrefetchJob.java`, manifest | Updates without waiting | Medium |
| P2-1 | `AssetStore`, behind the gate | new `AssetStore.java`, `WebShell.PageClient` | 3.6 MB per cache loss | Medium-high |
| P2-2 | Widgets and refresh job | new `widgets/*.java`, `res/layout/widget_*.xml`, manifest | — | Medium |
| P2-3 | Screenshot restore | new `PageShots.java` | Perceived instant restore | Low |
| P2-4 | Voice | report 02 §5 | — | Medium |

DSH changes, the only route to a smaller first download:

| # | Change | Saving |
| --- | --- | --- |
| D1 | Precompress combos once per `rev`: brotli -11 on HTTPS, else gzip -9 (`packages/host/webserver`, `packages/client/modules`) | −44% or −16% of script bytes [M] |
| D2 | Load only bootstrap and chat plugins before first paint | Largest; needs DSH design work |
| D3 | Content-hash `rev`; strong `ETag`, `Content-Length`, `Range` over stored encoded bytes | No re-download after reinstall; native resume |
| D4 | Paged or summary `session/list` | 309 KB per boot and widget refresh |
| D5 | A DSH-owned Service Worker | Durable assets on every client |

## Executive summary

1. App code cannot shrink the 4.32 MB first download; only DSH can (D1–D4).
2. DSH ships gzip level 1; on its real bundles brotli -11 is 44.5% smaller, gzip -9 15.7% [M].
3. An interrupted script download restarts from zero: Chromium never keeps a truncated compressed response [V].
4. The app makes it worse: Cancel and Retry destroy the WebView and its unfinished transfers [V].
5. WebView's cache defaults to 20 MiB, is purgeable, and holds about five copies of DSH's scripts [V; phone value U].
6. Every cold open also pays a 309 KB `session/list` that no cache or interceptor can serve [V].
7. Showing or leaving a page destroys and rebuilds the Blood Vulkan surface, with up to 400 ms on the main thread [V].
8. The home screen renders every vsync forever while a current server exists [V].
9. Only the server list survives process death; sessions, workspaces and the last screen are refetched [V].
10. vNext memory: a framework SQLite store, a widget snapshot file, a durable asset store, a saved screenshot.
11. The asset interceptor depends on one phone measurement: V8 code caching of intercepted scripts [U].
12. No device was available; every [E] figure needs the section 3 baseline first.

## Top 10 recommendations, by impact

1. Ask DSH for precompressed combos (D1): about 40% off first-load bytes.
2. Stop destroying loading pages on Cancel and Retry (P0-1).
3. SQLite store and bridge, so drawer and widgets never wait for the network (P1-3).
4. Preload the active server after the first frame (P1-1).
5. Keep both surfaces alive and animate by translation (P1-2), after a spike.
6. Prefetch on Wi-Fi and charging, after pairing and DSH updates (P1-4).
7. Durable asset store behind the code-cache gate (P2-1).
8. Document-start script and `postVisualStateCallback` instead of polling (P0-3).
9. Stop the perpetual home animation; add `onTrimMemory` and an adaptive pool (P0-4, P0-5).
10. Ask DSH for lazy plugins, content-hash revisions with `Range`, and a paged session list (D2–D4).
