# DSH Web loading: why the first payload is large and blocking, and what can change

Research date: 2026-12-29. Subject: DSH source at `/home/atur/Workspace/deepseek-harness` (master, 0.4.0-rc.1), the installed `@deepseek-ai/dsh` 0.3.0-rc.1 package, the `web` profile on this host, and DSH Remote 0.0.2 (`4ca8382`).

Method: source reading plus read-only size analysis of the installed package (per-file gzip and brotli, source-map byte attribution, an in-memory esbuild mangling trial). Nothing ran against production, no DSH process was started, and no device was measured. Production figures (4.32 MB page, 1.96 MB and 1.65 MB combos, 134 KB shell, 309 KB `session/list`) are the lead's headless-Chrome measurements. This report extends [04-performance-memory.md](04-performance-memory.md) without repeating its app architecture.

Legend: **[V]** read in source, **[M]** measured here, **[I]** inferred, **[E]** estimate, **[U]** unverified.

## 1. What the page waits for

Boot order [V]:

1. The index document, which needs the session cookie. The Host injects into `<head>`: an inline `__ModuleLoader__` queue, one `<link rel="preload" as="script">` per application combo, a parser-blocking `<script src>` for the bootstrap combo (only `dsh-client-modules`, 10 KB gzip), and the inline `__DSH_BOOT__` graph (`bootInjections`, `packages/client/modules/src/index.ts`).
2. The Vite shell `assets/index-*.js` (459,556 bytes raw, 134 KB gzip): Cordis, the Loader and static modules. It is content-hashed but served `no-cache` with a weak ETag (`packages/host/frontend-static/src/index.ts:100`), so every open sends a conditional request.
3. `AppWebEntry.run()` (`packages/client/web/src/boot.ts`) draws the framework-free `BootPage` ("HARNESS / Loading plugins…", `boot-page.ts:40`), awaits `prefetchImmediateTier()`, then `bootClient()`.
4. `bootClient()` (`boot-client.ts`) creates one Loader entry for **every** manifest row at once (`entries.ts`: `Promise.all(manifest.plugins…map(create))`), awaits `loader.await()`, then runs `assertEntriesActive`.
5. Only then does `mountClient(ctx, container)` give the mount point to the React renderer. React is not in the shell: it arrives as five chunks of `dsh-client-ui-react` (507 KB raw, 132 KB at gzip -1) requested after the combo registers that row.
6. After mount, the session controller fetches `session/list` (309 KB gzip).

So "Loading plugins…" ends only after every byte of both combos and the React chunks has arrived and every row has activated. Three properties make this worse on a slow link:

- **No tier renders early.** `immediately` (15 rows here) only orders execution; each such row's first URL is still its whole combo. Nothing paints from a partial roster.
- **The arc shows activation, not bytes.** `BootPage.updateProgress()` grows with `active.size / total` (`boot-page.ts:99`). Activation starts after the scripts arrive, so the arc is static for the whole download.
- **The wait is wider than the rule.** `assertEntriesActive` rejects boot only for eight required names (`requiredClientEntryNames`, `boot-client.ts:19`); other inactive rows are a console warning. Boot still waits for all of them.

What is already lazy [V]: executing a combo only registers factories; module bodies run at first import. `require.async` chunks stay out of the first load: 59 chunks in `ui-primitives`, mostly syntax grammars (2.99 MB raw), the PDF and spreadsheet viewers in `ui-sidebar-documentpreview` (4 chunks, 13.4 MB raw, 4.6 MB gzip), 3 inspector chunks. Source maps (about 42 MB on disk) are served only when a `.map` URL is requested. **Document previews, grammars and source maps are not the problem.**

## 2. Why 3.6 MB of combos

### 2.1 The roster is every enabled client plugin

The Host scans every enabled Loader entry whose package declares `dsh.client` and publishes all of them. `dsh.client` has four fields (`platform`, `inject`, `immediately`, `external`); none expresses "load later" [V `protocol.ts`]. All 113 client packages in the installed tree declare `platform: "web"`.

The two combos are **not** a core/optional split. `partitionComboRecords` cuts the graph-ordered list wherever the URL would pass `MAX_COMBO_URL_BYTES = 3 * 1024` (`modules/src/index.ts:193`). About 106 package names need two URLs.

Static reconstruction of this host's `web` profile (bundles listed in `~/.dsh/profiles/web/package.json`, package names scanned from each bundle's patch files) [M]:

| Source | Client rows | Raw | gzip -1 | gzip -6 |
| --- | --- | --- | --- | --- |
| `dsh-web-app` + `dsh-base` | 95 | 10.29 MB | 2.87 MB | 2.37 MB |
| `dsh-experimental-forge-bundle` | 1 | 1.41 MB | 0.34 MB | 0.27 MB |
| `dsh-experimental-inspector-profile` | 4 | 0.50 MB | 0.15 MB | 0.13 MB |
| timeline, connectors, voice input, plugin market, CoT translation, auto-resume | 6 | 0.79 MB | 0.23 MB | 0.19 MB |
| **Total** | **106** | **12.99 MB** | **3.59 MB** | **2.95 MB** |

The gzip -1 total is within 1% of the 3.61 MB measured in production, so the production roster is this profile or one very close to it [I]. The linked `@atur/*` and `@dsh-local/*` plugins contribute no client rows. No package named `pandora` exists in the installed tree or the profile; forge is the largest optional row.

### 2.2 Where the bytes are [M]

| Entry `client.js` | Raw | gzip -6 | Largest contents (generated bytes, from the source map) |
| --- | --- | --- | --- |
| `ui-primitives` (`immediately`) | 1,615 KB | 373 KB | own 581 KB; KaTeX 319 KB; Shiki core, TextMate and Oniguruma 172 KB; micromark about 80 KB; 281 KB unmapped (CSS text, chunks moved into the entry) |
| `experimental-client-ui-forge` | 1,439 KB | 272 KB | own 825 KB; 490 KB other own sources |
| `ui-conversation` | 718 KB | 193 KB | own 422 KB; Lexical about 200 KB |
| `ui-schedule` | 634 KB | 161 KB | own 296 KB; `@js-temporal/polyfill` 129 KB; time utilities 63 KB |
| `ui-chat` | 518 KB | 121 KB | own 456 KB |
| `api-remotes` (`immediately`) | 1,228 KB | 106 KB | generated Typert descriptors for 14+ services (schedule 312 KB, session controller 211 KB, plugin manager 113 KB) |
| `ui-plugin-manager`, `ui-trajectory`, `ui-settings-models`, `cordis-client-runner` | 1,560 KB | 319 KB | settings-class surfaces; `cordis-client-runner` is 91% unmapped generated content |

Three build facts:

- **Whitespace-only minification.** `minify: { compress: false, mangle: false }` (`packages/client/tsdown.client.ts:1361`); the comment says names stay readable on purpose. Trial on all 113 entries: mangling cuts raw size 11.5% but gzip -6 only 7% (3.13 → 2.90 MB) and brotli -5 under 1%. A small lever.
- **Shared code is copied, not shared.** The `INLINE_SAFE` rule in the same file inlines wire and utility layers into each bundle: `dsh-util-values` appears in 32 bundles (about 12 KB each), `fuzzysort` in 9 (38 KB each), Typert protocol in 24, workspace-path in 17, `schemastery` + `cosmokit` in 5, `mime` in 3. Roughly 1 MB of 13 MB raw is duplicate [E]. gzip's 32 KB window cannot remove copies that sit megabytes apart; brotli's large window can, which is part of brotli's advantage below.
- **React, KaTeX and Shiki are single copies** (module-table externals or `provides`). There is no duplicated framework.

### 2.3 Compression

`dsh-web-app`'s patch sets the web server row to `compression: gzip`, `compressionLevel: 1` (`packages/bundle/web-app/cordis.patch.yml:212-213`; schema defaults in `packages/host/webserver/src/index.ts:188-198`). Negotiation is gzip or identity only; there is no brotli path and no stored compressed body. All 113 entries, 13.89 MB raw [M]:

| Encoding | Size | Against gzip -1 |
| --- | --- | --- |
| gzip -1 (shipped) | 3.71 MB | — |
| gzip -6 / -9 | 3.13 / 3.12 MB | −16% |
| brotli -5 | 2.45 MB | −34% |
| zstd -19 | 2.12 MB | −43% |
| brotli -11 | 2.04 MB (17.6 s once) | −45% |

### 2.4 What chat actually needs

The dependency closure of the eight required entries plus the `immediately` tier, following `dsh.client.inject` and `external`, is **32 packages: 5.30 MB raw, 1.36 MB gzip -1, 1.11 MB gzip -6** [M]. The other 74 rows of this profile (7.69 MB raw, 2.23 MB gzip -1, **62% of combo bytes**) are surfaces a user reaches later: settings pages, plugin manager and market, schedule, trajectory, forge, inspectors, connectors, terminal, document preview entry, timeline. This is a declared-dependency bound, not a tested boot.

## 3. Configuration that exists today

Checked in source and the installed package; nothing below is invented.

| Question | Answer |
| --- | --- |
| URL parameter, header or User-Agent that shrinks the roster (`?minimal`, mobile) | **None.** `apps/web/src/main.ts` and `packages/client/web/src/*` read no query or UA. `webserver/index-inject` varies per Peer only in synced config values. |
| A lite client profile | **None.** `presets/minimal.patch.yml` is an *agent* preset (tools and persona); it changes no client row. |
| Web flags | `--host`, `--port`, `--tls-cert`, `--tls-key`, `--public-url`, `--trusted-host`, `--no-open`. None affects payload. |
| Compression level | **Yes.** `compressionLevel` is a validated field of the `webserver` row; a profile patch can set 6. −16% [M]. Needs a DSH restart. |
| Fewer bundles | **Yes.** Removing optional bundles from `dsh.profile.bundles` removes their rows: −0.72 MB gzip -1 (−20% of combos) for all eleven optional rows. It removes those features for every client, since the roster is per Host, not per browser. The client-modules README describes live enable and disable from the Plugins page; not exercised here [U]. |
| Disabling single UI rows | `disabled: true` is ordinary patch syntax, but each removal must keep other rows' `inject` satisfied. Untested [U]. |

MCP servers and agent tools do not add client bytes; only packages with `dsh.client` do.

## 4. DSH-side fixes (design only; each needs a restart window, none applied)

| # | Change | Where | Expected gain | Effort / risk |
| --- | --- | --- | --- | --- |
| D0 | `compressionLevel: 6` in the profile patch | profile `cordis.patch.yml` | Combos 3.61 → about 2.97 MB | Trivial / low; about 0.2 s CPU per combo response [E] |
| D1 | Precompress each combo and chunk once per `rev` (brotli -11 on HTTPS, gzip -9 otherwise), store the encoded body, send `Content-Length` and a strong `ETag` | `packages/client/modules/src/index.ts` (`lazyBody`, `bundleResource`), `packages/host/webserver` negotiation | Combos 3.61 → about 1.99 MB; stored bodies also make `Range` possible | Medium / low |
| D2 | **Tiered roster.** Add an activation tier to `dsh.client`; `compose()` emits a `critical` batch phase (required closure) and a `deferred` phase; `bootClient` mounts after the critical tier, then creates deferred entries in the background | `modules/src/protocol.ts`, `index.ts` `compose()`, `client/entries.ts` `start()`, `web/src/boot.ts`, `boot-client.ts` | First paint needs about 38% of script bytes: 1.36 MB gzip -1, about 0.78 MB at brotli -11 [E] | High / medium. Late entries already work (live plugin composition) and the audit tolerates inactive optional rows; risks are late slot contributions and first use of a surface that has not arrived |
| D3 | Split heavy libraries behind `require.async`: KaTeX, Shiki core, the Temporal polyfill, Lexical extras | `ui-primitives`, `ui-schedule`, `ui-conversation` | About 0.2 MB gzip off the critical tier [E] | Medium / low |
| D4 | Content-hash revisions | `modules/src/index.ts:229,441` | No re-download after a reinstall with identical bytes | Low / low |
| D5 | Hashed shell with `immutable`; cut the boot page's dependency on a 134 KB shell | `host/frontend-static`, `apps/web` | One conditional request less per open | Low / low |
| D6 | Paged or summary `session/list`; brotli for API JSON | `packages/api/session-controller/src/list.ts` | 309 KB → tens of KB per open [E] | Medium / medium |
| D7 | Service Worker owned by DSH (precache by `rev`, durable, per-file) | `apps/web`, `host/frontend-static` | Durable assets on every client | High / medium |
| D8 | Byte progress on the boot page | `web/src/boot-page.ts`, module system | Perceived only | Low / low |
| D9 | Share `INLINE_SAFE` layers through the module table; mangle identifiers | `packages/client/tsdown.client.ts` | About −7% gzip; near zero under brotli | Medium / medium. Low priority |

A gateway alternative to D0/D1 needs no DSH restart but is still a production change: the proxy requests identity from DSH, compresses with brotli, and caches by full URL (the URLs are immutable). The gateway configuration was not inspected [U].

HTTP/2 and parallel requests do not help here: the link is bandwidth-bound, and two combos already download in parallel.

## 5. App-side mitigations (possible now, no DSH change)

The limit first: **the app cannot make the first cold load smaller.** At 5 KB/s the first open stays about 14 minutes until D0, D1 or D2 ships. The app can make that load happen once, lose less on interruption, and keep later updates out of the foreground.

Facts the app can rely on [V]: `/plugins` is registered `auth: 'anonymous'` (`modules/src/index.ts:620`), so DSH needs no cookie for scripts (a gateway may still require its own). Responses are `public, max-age=31536000, immutable`. `__DSH_BOOT__` in the index lists every batch (`url`, `rev`, `entries`) and every row with its own single-resource URL (`plugins/??<id>/client.js&rev=<rev>`). A combo body is the row sources joined with `;\n` (`buildComboScript`, `index.ts:449`). Revisions survive Host restarts.

| # | Change | Classes | Gain | Effort / risk |
| --- | --- | --- | --- | --- |
| A1 | Never destroy a loading page; keep the Chromium cache; `LOAD_DEFAULT` is already set (`WebShell.java:223`) | `WebPages.cancel()`, `WebShell` | Repeat opens transfer 0 script bytes while the cache lives | Low / low |
| A2 | **Per-row asset store with local combo synthesis.** Read `__DSH_BOOT__` from the loaded page, download each row's single-resource URL natively into `noBackupFilesDir`, and answer a batch URL in `shouldInterceptRequest` by concatenating stored rows in `entries` order | new `AssetStore.java`, `BootGraph.java`; `WebShell.PageClient` (no interceptor exists today) | (a) An interruption costs one file (largest about 0.44 MB [E]) instead of a 1.96 MB combo. (b) A changed plugin re-downloads only its row; today any row change gives the whole combo a new `rev`. (c) Storage is not purgeable cache. (d) Real byte progress | Medium-high / medium. Depends on the graph format: gate on `release.version`, pass through on any mismatch. Intercepted scripts may lose V8 code caching [U]; measure first (report 04 gate). 106 requests add about 0.1 MB of headers [E] |
| A3 | Background prefetch on unmetered network after first load and after a `rev` change: hidden WebView (reuses cookies) or the A2 downloader | new `PrefetchJob.java`, `WebPages` | A DSH or plugin update never blocks the next open | Medium / low |
| A4 | Native byte-progress and "first setup" screen instead of DSH's static arc | `core/screens.blood`, `WebPages` | Perceived; fewer cancels | Low / low |
| A5 | Native session drawer from a local store, filled by tapping the page's `session/list` reply | report 04 P1-3 | Sessions visible at 0 bytes; the 309 KB POST cannot be intercepted | Medium / medium |
| A6 | Keep one page warm; adapt `MAX_WARM` (3, `WebPages.java:24`) to memory | `WebPages` | A warm page costs 0 bytes | Low / low |

Rejected: an injected Service Worker (it must track DSH internals; A2 gives the same durability natively) and a local HTTPS proxy (needs an app CA).

Not available: resuming a partial combo. The body is gzipped on the fly without `Content-Length`, `ETag` or `Range`; A2's file granularity is the substitute until D1.

## 6. Expected results at 5 KB/s (about 3.4 min per MB)

| Scenario | Bytes before chat is usable | Time |
| --- | --- | --- |
| Today, first open | 4.32 MB | about 14.5 min |
| A1–A6 only, first open | 4.32 MB | about 14.5 min, resumable per file, with progress |
| Repeat open, cache or store intact | about 0.33 MB (index, 304s, `session/list`) | shell in seconds; sessions after about 65 s, or at once with A5 |
| D0 (gzip -6) | about 3.68 MB | about 12.5 min |
| D0 + optional bundles removed | about 3.06 MB | about 10.4 min |
| D1 (brotli -11) | about 2.6–2.7 MB | about 9 min |
| D1 + D2 (tiers) | about 1.35 MB [E] | about 4.6 min; the rest loads behind the UI |
| D1 + D2 + D6 | about 1.05 MB [E] | about 3.6 min |

At the 120 kbps throttle (15 KB/s) divide by three: 4.8 min today, about 1.5 min with D1 + D2.

## Executive summary

1. "Loading plugins…" waits for all 106 client plugins: both combos, five React chunks and every activation; nothing renders from a partial roster.
2. The two combos are a 3 KiB URL-length split, not a core/optional split; `immediately` orders execution only.
3. This profile ships 12.99 MB of script as 3.59 MB at gzip level 1, matching production within 1%; DSH's own config sets level 1.
4. Only 32 packages (1.36 MB gzip -1, 38%) are needed for chat by declared dependencies; 62% is settings-class and optional surfaces.
5. Document previews, grammars and source maps are already lazy; KaTeX, Shiki core, Lexical and a Temporal polyfill are not.
6. No URL parameter, header or lite profile reduces the client payload; the real knobs are `compressionLevel` and the profile's bundle list, both needing a restart.
7. Best DSH fixes: precompressed brotli (−45%) and a tiered roster (first paint at about a third of today's bytes); together about 4.6 min instead of 14.5 at 5 KB/s.
8. Mangling and de-duplicating shared code are worth about 7% under gzip and almost nothing under brotli.
9. The app cannot shrink the first load; it can make it one-time: keep pages alive, store rows durably, synthesize combos locally, prefetch on Wi-Fi, and show sessions natively.
10. Next steps: ship A1 and A4 now, spike A2 behind the code-cache measurement, and take D0 at the next restart window while proposing D1 and D2 upstream.
