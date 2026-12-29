# DSH workspaces and sessions API: findings for a native DSH Remote shell

Research date: 2026-12-29. Subject: DeepSeek Harness (DSH) source at `/home/atur/Workspace/deepseek-harness` (master, 0.4.0-rc.1), compared with git tag `dsh-v0.3.0-rc.1`, the version installed on this host. DSH Remote 0.0.2 sources were read for the Android side.

Method: source reading only; no login, no change to DSH. The research shell could not reach `127.0.0.1:3080`, so every status code below comes from source, not from an observed response.

Legend: **[V]** read directly in source, **[I]** inferred from source, **[U]** not verified. Paths are relative to the DSH repository unless they start with `android/`.

## 1. Transport

DSH has no REST resources and no SSE. All data moves through one RPC layer ("Remote") with two carriers. [V] `docs/api-gateway.md`, `packages/client/connection/README.md`

### 1.1 Unary calls

`POST <base>/api/<namespace>/<method>`, `content-type: application/json`. [V] `packages/client/connection/src/client/rpc.ts`, `rpc-schema.ts`

```json
{"type":"client-request","rpcId":"<uuid>","method":"session/list","payload":{"args":{"request":{}}}}
```

```json
{"type":"server-response","rpcId":"<same>","result":{"ok":true,"value":{}}}
{"type":"server-response","rpcId":"<same>","result":{"ok":false,"error":{"code":"session/not-found","message":"…","details":{}}}}
```

- `args` is keyed by the Host method's parameter names. Almost every Session and Workspace method has one parameter named `request`. [V] generated `packages/api/session-controller/lib/typert.remote-client.js`
- A business failure is HTTP 200 with `ok:false`. A non-2xx status is a transport failure: 401 not signed in, 403 source refused, 503 authentication provider failed, 404 unknown endpoint, 413 body too large. [V] Connection README
- DSH's client posts the document-relative path `api/…` and resolves it against `document.baseURI`. The app must do the same, because a server address can carry a path prefix that a reverse proxy removes. [V] `rpc.ts`, `stream-client.ts:540`
- A reply is `multipart/form-data` only when the result holds bytes. None of the calls below do.

### 1.2 Streams

One WebSocket at `<base>/api/remote.mux` carries every stream as JSON text frames. [V] `packages/api/gateway/src/stream-protocol.ts`

| Direction | Frame |
| --- | --- |
| Client → Host | `{"type":"open","streamId":"s1","endpoint":"workspace/follow","payload":{"args":{}}}` |
| Client → Host | `{"type":"cancel","streamId":"s1"}` |
| Host → Client | `{"type":"item","streamId":"s1","value":{}}` |
| Host → Client | `{"type":"error","streamId":"s1","error":{"code":"…","message":"…","details":{}}}` |
| Host → Client | `{"type":"end","streamId":"s1"}` |

The Host sends WebSocket pings and drops a socket after two missed ones; `permessage-deflate` is on by default. [V] `stream-server.ts`

The stream `$events` is special. It forwards Host events (`api-session/added|removed|status|activity|error`) and the waterfalls `approval/request` and `user-questions/request`, which that client must answer through `POST api/$events/result`. [V] `packages/api/remotes/src/remote-events.ts` A native bridge must not open it; the effect of a consumer that never answers is **[U]**.

## 2. Authentication and request checks

- Two cookie issuers. A login link (`/?token=…`) sets `dsh-auth-<43 chars>`; QR login and approved pairing set `dsh-remote-<…>`. Both are `HttpOnly; SameSite=Strict; Path=/`, last 30 days by default, add `Secure` on HTTPS, and are bound to scheme and host. [V] `packages/host/authentication-token/src/browser-auth.ts:254`, `packages/client/remote-connection/src/remote-auth.ts:250`
- Page JavaScript cannot read the cookie, but a same-origin `fetch` or `WebSocket` sends it.
- There is no CSRF token. Each request is checked instead: `Host` must be loopback, the bind address, or a configured trusted host; `Sec-Fetch-Site: cross-site` is refused; an `Origin` header, when present, must name the same authority; `Origin: null` is refused. A request with no `Origin` passes. [V] `packages/client/connection/src/api-request-trust.ts`
- A browser login can hold several sockets, like several tabs, so a second mux socket from the same page is allowed. The one-socket rule (HTTP 409) applies only to `/connect` API peers. [V] authentication-token README Do not use `/connect`: it needs the launch token.
- Pairing routes are public: `POST pairing/request|status|cancel` with `{id, secret}`. Approval is the owner-only pair `remoteConnection/pairingRequests` and `remoteConnection/decidePairing`. [V] `packages/client/remote-connection/src/index.ts`
- A remote-access gateway can sit in front of DSH with its own cookie or HTTP Basic sign-in (`android/…/WebShell.java`, `HttpAuthPrompt.java`). Any caller must pass that layer too.

## 3. Workspace and session endpoints

Present in both 0.3.0-rc.1 and 0.4.0-rc.1 unless marked. Types: `packages/api/session-controller/src/types.ts`, `packages/api/workspace-controller/src/types.ts`, `packages/client/ui-session-status/src/types.ts`. [V]

| Endpoint | Kind | Request (`args`) | Result |
| --- | --- | --- | --- |
| `session/list` | unary | `{request:{}}` | `{items: SessionSummary[]}`: every session in one reply, no paging; cold sessions come from stored headers and a projection cache, and no agent starts |
| `workspace/follow` | stream | `{}` | one `baseline`, then `upsert`, `remove`, `order`, `archived`, `pinned`, `replace` |
| `session/control` | stream | `{}` | `baseline {projections: {[sessionId]: {asOfSeq, values}}}`, then `{type:"projection", sessionId, seq, changes:[{key,val}]}` |
| `sessionStatus/follow` | stream | `{}` | `baseline {items: SessionReadState[]}`, then `changed` |
| `sessionStatus/mark` | unary | `{sessionId, action}` | none; `action` is `{type:"unread"}` or `{type:"read", throughTurn}` |
| `session/state` | unary | `{request:{sessionId}}` | `{cursor, active, running, queue, pendingInput: ("approval"\|"question"\|"other")[]}`; passive read |
| `session/create` | unary | `{request:{workspaceId? \| cwd?, sessionId?, agentPreset?}}` | `{sessionId}`; may return an existing blank session |
| `session/rename` | unary | `{request:{sessionId, title}}` | `{title, seq}`; may start the session's agent |
| `session/prompt` | unary | `{request:{requestId, sessionId, mode:"queue"\|"steer", content:[{type:"text",text}]}}` | `{accepted:true}`; a retry with the same `requestId` is not duplicated |
| `session/cancel` | unary | `{request:{sessionId}}` | `{accepted:true}` |
| `workspace/pinSession`, `unpinSession`, `archiveSession`, `unarchiveSession` | unary | `{request:{sessionId}}` | complete pinned or archived id list |
| `session/search` (0.3 only) | unary | `{request:{query}}` | `{items:[{sessionId, snippet}], hasMore}`, at most 20 |
| `session/searchStream` (0.4 only) | stream | `{request:{query, archived?, expanded?}}` | `matches` frames with `{sessionId, title?, field, snippet, highlights}`, then `done` |

Other namespaces exist: `models/catalog`, `session/selectModel`, `settings/*`, `pluginInventory/list`, `terminal/*`, `workspaceFiles/*`, `job/*`, `session/events` (history pages), `session/follow` (live transcript).

Key types:

```ts
interface SessionSummary {            // session/list row
  sessionId: string; updatedAt: number /* ms */; running: boolean; blank: boolean
  agentAvailable: boolean; formatStatus?: 'current' | 'migration-required'
  parentSessionId?: string; origin?: string /* 'subagent' rows are children */; cwd?: string
  projections?: { kind: 'cached' | 'sequenced'; asOfSeq: number; values: { title?: string | null,
    sessionListMetadata?: { blank: boolean; lastPromptAt: number | null } /* plus other keys */ } }
}
interface WorkspaceView {             // workspace/follow
  workspaceId: string; path: string; title: string; sessionIds: string[] /* manual order */
  createdAt: string; updatedAt: string /* ISO-8601 */; defaultEnvironmentId?: string /* 0.4 only */
}
interface WorkspaceBaseline { items: WorkspaceView[]; archivedSessionIds: string[]; pinnedSessionIds: string[] }
interface SessionReadState { sessionId: string; completedTurn: number; failed: boolean; readTurn: number; manualUnread: boolean }
```

Three consequences:

1. The session title is not a top-level field. It is `projections.values.title`.
2. No unary call lists workspaces. The `baseline` frame of `workspace/follow` is the only read, so workspaces need the WebSocket.
3. Unread is `manualUnread || completedTurn > readTurn`. **[I]** `packages/client/ui-session-status/src/client/model.ts`

## 4. How DSH Web keeps its lists

- Sessions: `remote.session.list({})` at connect, merged into `ctx.sessions.list` (`ids` and `byId`). [V] `packages/api/session-controller/src/client/sessions/manager.ts:402` Titles then arrive on `session/control`; additions, removals and running changes arrive as `api-session/*` events. **[I]**
- Workspaces: `ClientWorkspaceModel` over `workspace/follow`. A reconnect replaces everything with a new baseline; there is no cursor. [V] workspace-controller README
- Status dots: `UiSessionStatus` joins `running`, the pending approval or question, and the read records. [V] `packages/client/ui-session-status/src/client/status.ts`

## 5. Opening a session in the WebView

- DSH Web has no router. The session is not in the path, query or hash; a search of `packages/client` for `pushState`, `location.hash` and `searchParams` found only unrelated uses. [V]
- The open session is saved in `localStorage["dsh.sessions.current"]` as `{"sessionId":"<id>"}`. DSH reads it once when the page boots (no `storage` listener) and opens that session after both lists arrive. [V, both versions] `packages/client/ui-workspace/src/client/navigation.ts:187,551`, `packages/client/store/src/client/index.ts:175`
- The in-page function `ctx.uiWorkspace.openSession(id)` is not reachable from injected script: the client `Context` is a local variable in `packages/client/web/src/boot.ts`. [V]
- Sidebar rows are `role="treeitem"` elements with `data-row-key="session:<id>"` whose click handler opens the session; workspace rows use `data-row-key="workspace:<key>"`. [V, both versions] `packages/client/ui-workspace/src/client/rows/Rows.tsx` Rows of a collapsed workspace and rows folded into "show more" are not in the DOM. A closed phone drawer keeps its content. [V]

Recommended order:

1. Page loaded: `document.querySelector('[data-row-key="session:<id>"]')?.click()`. No reload. Whether a script-made click reaches the handler is **[U]**; test it.
2. Row missing: write the `localStorage` key, then `location.reload()`. Scripts come from the HTTP cache.
3. Page not yet loaded: write the key in `onPageStarted`, before DSH's bundles run. Timing is **[I]**; test it.

New session: call `session/create` with the `workspaceId`, then apply the same order to the returned id.

## 6. Calling the API from Android

| | A. In-page bridge | B. Native HTTP with WebView cookies |
| --- | --- | --- |
| How | Inject a script as `android/res/raw/page_downloads.js` is injected today; it calls `fetch` and opens its own `WebSocket`, both relative to `document.baseURI` | `HttpURLConnection` with `CookieManager.getCookie(url)`, which also returns `HttpOnly` cookies (`android/…/Downloads.java:103` already does this) |
| Auth | Automatic: DSH cookie, gateway cookie, HTTP Basic cache, same TLS | DSH and gateway cookies only; HTTP Basic sign-in cannot be replayed |
| Request checks | Same-origin, passes | Passes if no `Origin` header is sent |
| Streams | Yes, no library needed | No: Android has no WebSocket client and the app has no dependencies, so no workspaces |
| Runs when | A document of the server's origin is loaded, even while DSH's 4 MB of scripts are still downloading | Any time, including a widget refresh while the app is closed |
| Large replies | Cross the bridge as strings; the script must reduce the list (309 KB measured in `docs/DESIGN.md`) to slim rows first | Streamed and parsed on a worker thread |
| Failure signals | `fetch` rejects (offline), 401 (expired), 403 | Same codes; must also follow the same certificate policy |

Return channel for A, in order of preference:

1. `WebView.createWebMessageChannel()` with `postWebMessage(message, targetOrigin)`. It is a framework API (Android 6+, no AndroidX), pushes both ways, and only the named origin receives the port.
2. `evaluateJavascript` polling, as `PageDownload.java` does.
3. `addJavascriptInterface`. Avoid it: every frame, including third-party iframes inside DSH, can call the object.

**Recommendation.** Use A for everything while the app is open. Use B only for `session/list` and `session/state` when a widget refreshes with no page alive, and skip B for a server that used HTTP Basic. Whether `/api` replies are compressed is **[U]**.

## 7. What to persist and how to refresh

Persist per server:

- ordered workspaces: id, title, path, ordered `sessionIds`;
- pinned and archived id lists;
- session rows: id, title, `cwd`, `updatedAt`, `running`, `blank`, unread, failed, `pendingInput`, parent id;
- last open session and workspace;
- server health: last success time, last error class, sign-in state;
- recent actions.

Do not persist transcripts, cookies, tokens or login links.

Refresh (stale-while-revalidate):

1. Start: draw the drawer and widgets from the store at once, with a "last updated" time.
2. As soon as a same-origin document commits: open the mux and read three baselines: `workspace/follow`, `sessionStatus/follow`, `session/control`. They are small and give order, membership, unread state and live titles.
3. Call `session/list` only when the store is empty, an unknown session id appears, or the list is older than a set age. It is the one large reply.
4. Keep the three streams open only while the app is in front. Apply increments. Treat `replace` and every new `baseline` as a full replacement.
5. On 401: mark the server "sign-in needed", keep the rows marked stale, stop refreshing. Offline: keep the rows, show their age.

Pitfalls when servers switch:

- Key all data by server id. Three WebViews stay warm, so tag every bridge message with server id and page-load number and drop mismatches.
- Inject the bridge only on the server's origin (`server.isServerOrigin` exists), never on the gateway or sign-in host.
- Delete a server's cached data where its cookies are deleted today (`android/…/SiteData.java`), and when its address changes.
- Widgets show titles on the home screen. Offer a setting that hides them.

## 8. Native store model

One JSON file per server in app-private storage, plus one small widget file.

```json
{
  "schema": 1,
  "server": { "id": "srv_1", "base": "https://host/prefix/", "name": "Workstation", "dshFeatures": { "searchStream": false },
    "health": { "state": "ok|offline|signin|error", "lastOkAt": 0, "lastError": "" } },
  "workspaces": { "fetchedAt": 0, "order": ["w1"],
    "byId": { "w1": { "title": "", "path": "", "sessionIds": ["s1"], "updatedAt": "" } },
    "pinned": ["s1"], "archived": [] },
  "sessions": { "fetchedAt": 0,
    "byId": { "s1": { "title": "", "cwd": "", "updatedAt": 0, "running": false, "blank": false,
      "unread": false, "failed": false, "pendingInput": [], "parentId": null, "titleAsOf": 0 } } },
  "last": { "sessionId": "s1", "workspaceId": "w1", "at": 0 },
  "recentActions": [ { "type": "open|new|search|pin|archive", "sessionId": "s1", "at": 0 } ]
}
```

```json
{ "schema": 1, "generatedAt": 0, "serverId": "srv_1", "serverName": "", "health": "ok",
  "counts": { "running": 0, "unread": 0, "needsInput": 0 },
  "recent": [ { "sessionId": "s1", "title": "", "workspace": "", "updatedAt": 0, "state": "running|unread|input|idle" } ] }
```

Widgets read only the second file: recent sessions (`recent`), status (`health`, `counts`), and quick actions (no data; they start the app with a server id and an action).

## 9. Quick actions: native or WebView

| Action | Endpoint | Verdict |
| --- | --- | --- |
| New session in a workspace | `session/create` | Native |
| Search sessions | `session/search` (0.3) or `session/searchStream` (0.4); try one, and on 404 use the other | Native |
| Pin, archive, rename, mark read | `workspace/*`, `session/rename`, `sessionStatus/mark` | Native |
| Stop a running turn | `session/cancel` | Native, with confirmation |
| Send a text prompt | `session/prompt` | Native later; attachments need DSH's upload flow |
| Approvals and questions | `$events` waterfalls | WebView only; native shows a "needs input" badge from `session/state` |
| Model choice | `models/catalog`, `session/selectModel` | Possible later |
| Files, terminal, plugins, settings, pairing approval | `workspaceFiles/*`, `terminal/*`, `pluginManager/*`, `settings/*`, `remoteConnection/*` | WebView only. No URL opens these panels, so a native shortcut to them is **[U]** |

## 10. Recommended minimal architecture

1. `dsh_bridge.js`, injected on the server origin: `call(endpoint, args)`, `follow(endpoint)` and `open(sessionId)`. It reduces replies to the store's row fields before posting them.
2. A Java `DshData` class per server owns the message channel, the store file, the merge rules and the widget file.
3. Blood draws the drawer and right panel from that store through `NativeBridge`.
4. A `JobScheduler` job refreshes widgets through path B when no page is alive.
5. Order of work: read-only drawer → open a session → native actions → widgets.

## Summary

1. DSH has no REST or SSE: unary calls are `POST api/<namespace>/<method>` with a `client-request` envelope, and streams share one WebSocket at `api/remote.mux`.
2. Sign-in is an `HttpOnly; SameSite=Strict` cookie (`dsh-auth-…` or `dsh-remote-…`); there is no CSRF token, only Host, Origin and `Sec-Fetch-Site` checks.
3. `session/list` returns every session in one reply; the title is at `projections.values.title`.
4. Workspaces exist only as the `workspace/follow` stream, so they need the WebSocket; unread state is `sessionStatus/follow`, live titles are `session/control`.
5. The session is not in the URL. DSH saves it in `localStorage["dsh.sessions.current"]`, read once at boot.
6. To open a session: click `[data-row-key="session:<id>"]`, or write that key and reload.
7. Use an in-page bridge (same-origin `fetch` and `WebSocket`, results over a WebMessage channel); it reuses every cookie and works before DSH finishes loading.
8. Native HTTP with `CookieManager` cookies works for unary calls only; keep it for widget refresh.
9. Search differs by version (`session/search` in 0.3, `session/searchStream` in 0.4); approvals, files, terminal, plugins and settings stay in the WebView.
10. Not verified on a device or a live server: script-made row clicks, `localStorage` timing at cold start, reply compression, and a passive `$events` consumer.
