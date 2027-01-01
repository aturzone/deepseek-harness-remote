# Adapters

How a harness is connected. Marks: **[V]** read in a source, **[I]** inferred, **[U]** not verified.

## 1. Rules

1. An adapter owns sign-in, wire format and translation. It owns no screen, component, colour value or user-facing sentence.
2. Screens read capabilities. A missing capability removes the control; it is not shown disabled without a reason. A surface the harness **has** but the phone cannot operate is listed with that reason (§13).
3. Two implementations exist at all times: `demo` and at least one real adapter (D-08).
4. An adapter reaches the network only through `core/port/net.blood`.
5. A harness appears in the app only when its adapter path works (I-10).
6. **Hubs carry harnesses (D-150).** A Hub is the hardware/server; an adapter implements a harness kind or a gateway binding inside a hub. The adapter contract and screens must not assume one connection equals one machine; see `docs/plans/HUB-CORE.md` and #189–#193.

## 2. Contract

`core/adapter/contract.blood` holds the signatures (D-39). An adapter is a state machine without I/O:

```text
run(call, command, now) -> Reply      wake(now) -> Reply      receive(id, wire event, now) -> Reply
Reply { events, needs, wake_in }
```

- `call` is an id chosen by the app. Every call gets exactly one `Ended(call, end)`, after its results. `end` is `Done`, `Cancelled`, `Unsupported`, `Unavailable` or `Failed(failure)`. `abort(call)` gives up on one.
- `wake_in` asks for one `wake` after that time. Without it no timer runs (I-12).
- `needs` is what the adapter asks of the app, in order (D-44): `Start(id, request)` begins an HTTP exchange, an event stream or a WebSocket, `Send(id, text, bytes)` puts one message on an open WebSocket, `Stop(id)` gives up on one, `Random(id, size)` asks for random bytes for a secret of a pairing (D-49), and `Keep(setup)` says that signing in succeeded. What arrives comes back through `receive`: `Head`, then `Chunk`, `Events` or `Message`, then one `Done` or `Failed(why)`. `core/model/wire.blood` holds these types.
- `Setup` is name, addresses (the one that worked first), credential and last contact. The runner seals the credential before it is stored. An adapter gets it back when the source is opened and never puts it into an event.
- A command or event enters the code together with the first adapter that implements it. `core/adapter/contract.blood` is the exact list. With OpenCode came `steer`, `Create`, `Rename`, `Archive`, `Delete`, `Unqueue`, `ReadChoices`, `SetModel`, `SetAgent`, `ReadItems`, `SetItem`, `RunCommand`, `Compact`, `ReadUsage`, `Pause` and `Resume`; other names in the table below are reserved. D-46 added what surrounds a session; the table after this one lists it. `recognise` is a plain function that the registry calls.
- `Pause` and `Resume` say whether somebody looks. While paused, an adapter lets go of its stream after a short while.

| Command | Required | Purpose |
| --- | --- | --- |
| `recognise(text)` | yes | Is this link, QR payload or address mine? No network |
| `probe(address)` | yes | Confirm the server kind and version |
| `sign_in(step)` | yes | Drive a neutral sign-in flow |
| `watch_index` | yes | Projects, sessions and their states |
| `watch_requests` | if `approvals` or `questions` | Open requests of all sessions |
| `open_session(id)` / `close_session(id)` | yes | Snapshot, then live events |
| `read_history(id, cursor)` | if `history` | Older pages |
| `read_output(ref)` | if `output` | Full text of a cut tool result or request |
| `prompt(client_id, session, content, mode)` | yes | `mode`: send, queue or steer |
| `lookup(client_id)` | optional | Outcome of an unconfirmed prompt |
| `answer(request, decision)` | if `approvals` or `questions` | Exact answer to one request |
| `cancel`, `create`, `rename`, `archive`, `search`, `set_model`, `attach`, `mark_read` | by capability | Session actions |
| `list_items`, `read_item`, `set_enabled`, `run_item`, `change_item` | by capability | Tools and other managed things (§13) |
| `open_stream(kind, ref)` / `stream_input` / `close_stream` | by capability | Terminal, live voice, screen (§13) |
| `list_files`, `read_file`, `send_file` | if `files` | Files in folders the host allows |
| `register_push(route)` / `revoke_push(route)` | if `push` | Closed-app alerts |

Commands of D-46. Each needs its capability, and `contract.allows` refuses it without. `catalog.manages` names the ones that a screen may send with `Act`.

| Capability | Commands | Facts |
| --- | --- | --- |
| `archive` | `Unarchive` | `IndexDelta` |
| `search` | `FindSessions(Title, Archived)` | `Sessions` |
| `children`, `beside` | `FindSessions(Children, Beside)`, `AskBeside`; `OpenSession` works for these sessions too | `Sessions`, `Created` |
| `fork`, `revert`, `relocate` | `Fork`, `Revert`, `Unrevert`, `KeepRevert`, `Move` | `Created`, `Reverted` |
| `steer` | `SendNow` | `QueueState` |
| `jobs` | `ReadJobs`, `StopJob`; `Detach` needs `detach` | `Jobs` |
| `shell`, `skills` | `RunShell`, `RunSkill` | Blocks |
| `uploads` | `files` of `Prompt`: bytes of the phone, or a path below the session's folder | – |
| `files`, `media` | `FindFiles(Folder, Name)`, `ReadFile`, `ReadMedia` | `Files`, `FileRead`, `MediaRead` |
| `run_items` (with `items`) | `RunItem`: once and now, for an item that says `runnable` | `Items`, read again |
| `export` | `ExportSession` | `Exported` with a name, a type and the bytes, at most 16 MiB on a phone |
| `changes`, `worktrees` | `ReadChanges(Commit, Branch, Session)`, `ReadWorktrees` | `Changes`, `Worktrees` |
| `terminals` | `ReadTerminals`, `NewTerminal`, `WatchTerminal`, `LeaveTerminal`, `Type`, `EndTerminal` | `Terminals`, `TerminalShown`, `TerminalEnded` |
| `details`, `rules`, `instructions`, `limits` | `ReadDetail`, `CheckItems` (needs `updates`), `ReadRules`, `ForgetRule`, `ReadInstructions`, `ReadLimits` | `Detail`, `Rules`, `Instructions`, `Limits` |

Commands of D-50 to D-52. A form is one screen for every subject; `contract.fills` says which subjects a source has.

| Capability | Commands | Facts |
| --- | --- | --- |
| `accounts`, `edit_items`, `edit_files`, `edit_worktrees`, `edit_instructions`, `edit_automations`, `edit_rules`, `edit_results`, `edit_project`, `edit_settings`, `environment`, `serve`, `import_sessions`, `web_search`, `make_pictures`, `resize` | `OpenForm(subject)`, `SendForm(answers)`, `CloseForm` | `FormShown` for the first and every further step, `FormEnded` |
| `start_with` | `ReadStart`; `model`, `agent` and `allowed` of `Create` | `Choices` for the session with the empty name |
| `mentions` | `mentions` of `Prompt` | – |
| `statistics` | `ReadDetail` of `Statistics` and `Context` | `Detail`, `Spending` |
| `save_files` | `TakeFile` | `Exported` |
| `pass_on` | `PassOn`: the step stops, what waits goes on | `QueueState` |
| `steer` | `SendLater`, the way back of `SendNow` | `QueueState` |
| `search`, `children` | `FindMore` | `Sessions` with a cursor |
| `rules` | `ReadSessionRules` | `SessionRules` |
| `deny_reasons` | The decision `DenyBecause` | – |

Commands of D-53 to D-62.

| Capability | Commands | Facts |
| --- | --- | --- |
| `rights` | Form `Rights`; `sure` of `RunCommand` for a typed command that gives more rights | `Standing` |
| `goals` | Form `Goal`: set, change, pause, resume, end | `Standing` |
| `pins` | `Pin` | `IndexDelta` with `pinned` |
| `keep_open` | `KeepOpen` | `RequestOpened` with `until`, `can_wait` and `late` |
| `retry` | `Retry` | `TurnState` |
| `folders`, `installs`, `probes`, `devices`, `addresses` | Forms for folders, plugins, tool servers, devices, and other addresses of the source | `FormShown`, `FormEnded` |
| `job_output` | `ReadDetail` of `Process` | `Detail` |
| `settings` | Form `Setting`. No adapter has it (D-60) | – |

- `Standing` tells what holds for a session until somebody changes it: rights, goal and whether it only plans. It comes when the session opens and after every change, also one of another client.
- `Item.acts` lists what one item can do now. An act that would be refused is not in it; `check_offers` of the contract suite opens every one.
- `Item.named` is the text that asks for an item when the source reads it out of the message. Without it a mention goes as a field.
- `Choices.allowed` lists the values of `Allowed` that the source has. Empty means all of them.
- `Archive` with `stop` stops what runs first. Without it a busy session ends in `Active`.
- A form that names the revision it was made from ends in `Changed` when there is a newer one.
- Capabilities follow the server (D-55): what answers 404 is taken away with `CapabilityChanged`.

- A form names its secret fields. Their answers go into one request and into no fact (I-9).
- A form is `bare` when the way to the source is not encrypted. Nothing hidden is sent then, whatever a screen asks for (D-51).
- `needs_access` (D-47) and `needs_changes` (D-50) are asked by the shared state, not by an adapter.

A result that a screen looked up goes to `core/state/workspace.blood`, which forgets it with its session or source.

Events in M0: `SourceState`, `Found(version, capabilities)`, `CapabilityChanged`, `SignIn(step)`, `IndexSnapshot`, `IndexDelta`, `RequestsSnapshot`, `RequestOpened`, `RequestClosed(by)`, `SessionSnapshot`, `HistoryPage`, `BlockAdded`, `BlockAppended`, `BlockReplaced`, `TurnState`, `QueueState`, `OutputText`, `Ended`, `Failed(failure)`. With OpenCode came `Created`, `Choices`, `Items` and `Usage`. Later, with their capability: `StreamData`, `StreamClosed`.

- Events carry the source id and a stable item id. A repeated event is harmless.
- `BlockAppended` carries `at`, the length in bytes of the text before it. A repeated piece is recognised, and a missing one shows as a gap; the session is then opened again.
- A snapshot replaces what was known. Watching or opening again always gives a new one, which is how a gap is repaired.
- `Failed` is a failure outside a call.
- `RequestClosed(by)` says whether this phone, another client or the harness closed it.

### Sign-in steps

`Address · Form(fields) · Code(display, expires, other) · Waiting(cancel) · Done`. One Connect screen renders all of them. Field types are `text`, `user`, `secret` and `code`; an adapter cannot add a control. `other` says that the source has a second way; the screen then offers "Sign in another way", which sends `Other`.

### Descriptor

| Field | Content |
| --- | --- |
| `id`, `name` | Stable id and proper name |
| `mark` | Original glyph as normalised geometry (`model/mark`), no colour |
| `mark_color` | A neutral slot, `mark.1`–`mark.8`, used on the mark only; the light/dark pair is in `tokens.blood`. `accent` is the user's colour (D-30), which an adapter can neither read nor set |
| `hints` | Keys of neutral entries in `core/text/` |
| `capabilities` | Default set, narrowed after `probe` |

Slots and keys, rather than values, let a descriptor follow D-04 without breaking I-6, I-7 and I-11.

## 3. Neutral model

| Type | Variants |
| --- | --- |
| `Block` | `Text`, `Code`, `Diff`, `Table`, `Image`, `File`, `Tasks`, `Child`, `Step`, `Request`, `Notice`, `Unknown(summary)` |
| `Step` | Title, kind (read, edit, run, search, web, tool, skill, hook, agent, browser, screen, other), origin, parent step, state, duration, output ref |
| `Item` | One managed thing; see §13 |
| `Request` | `Approval(action, folder, scopes, complete)` or `Question(fields)` |
| `SessionState` | `needs_you`, `working`, `queued(n)`, `new_reply`, `failed`, `idle` |

`Diff`, `Tasks`, `Child`, `Image` and `File` name the `step` that produced them, and follow it in the transcript. `Child` is a session that works for this one. `Image` and `File` hold a reference for `ReadMedia`, never the bytes. `block.summary` gives one readable line for every kind, for a screen that does not draw it. No adapter sends `Table` yet.

`Approval.complete` is false when any part of the action was cut. The card then loads `read_output` and keeps Allow disabled until the full text has been shown (I-8). If the full text cannot be loaded, only Deny is offered.

## 4. DSH (M1)

Read in the source of 0.4.1-alpha.1 (`c66d095128`) and in the package of 0.3.0-rc.1, and checked on 2026-12-31 against isolated servers of both versions with a scripted model **[V]**. What differs is named; what was only read is marked **[I]**. What the adapter covers is in [coverage/dsh.md](coverage/dsh.md).

### 4.1 Sign-in

| Topic | Fact |
| --- | --- |
| Which server | `GET <base>` without a cookie answers `401` with a page that has `id="token-form"` and, where pairing is on, `<dsh-device-pairing>`. With a cookie the page names the version in `__DSH_BOOT__` |
| Token link | `<base>?token=<43 characters>` answers `303` and sets a cookie for 30 days. A wrong token is `401`. Nothing renews the cookie |
| Pairing | `POST <base>pairing/request`, `status`, `cancel`. The phone makes the secret, so the adapter asks for random bytes (`Random`). A code lives 5 minutes; asking more often than every 2 seconds is `429`. A signed-in client decides with `remoteConnection/decidePairing` |
| QR ticket | `<root>/?login=qr#<43 characters>`; the ticket goes as text to `POST ?login=qr`, which answers `204` with the cookie. `403`, `410` and `503` refuse it. One use, so it is never sent twice **[I]**: a server on a loopback address does not make one |
| The cookie | Belongs to scheme, host and port: a server refuses the cookie of its other address. It is kept in the vault, and only a cookie whose name begins with `dsh-` is taken. A source with several addresses keeps one for each, as lines of address, tab and cookie in the one sealed credential (D-61) |

There is no browser fallback, because a browser sign-in cannot be shared with the app. A gateway in front that asks for its own sign-in is refused as another server.

### 4.2 Calls, streams and state

| Topic | Fact |
| --- | --- |
| Calls | `POST <base>api/<ns>/<method>` with the envelope `client-request`; the reply has `result.ok` with `value` or `error`. An unknown method is `404`; without a cookie the answer is `401` |
| Streams | One WebSocket `<base>api/remote.mux`: `open`, `item`, `error`, `end`, `cancel`. 0.4 pings every 2 seconds; for 0.3 this was not found. A stream that a server does not have ends with `gateway/invocation-unavailable` |
| Index | `session/list`, `workspace/follow`, `sessionStatus/follow`. `api-session/removed` means only that the session left the memory of the server; the list still has it |
| Session | `session/follow` begins with a snapshot and goes on live; `session/events` reads older pages by a cursor. One message can be larger than the 1 MiB that the phone takes; the adapter then reads pages |
| Prompt | `session/prompt` with `requestId` and `mode`. The same `requestId` is accepted again and starts one turn. A subagent is prompted with `subagents/prompt` |
| Queue | `session/updateQueue`. A stop leaves what waits; only 0.4 has `session/resumeQueue` |
| Requests | `$events` sends approvals and questions and repeats the open ones on a new connection. Answers go to `$events/result`: `allowed-once`, `rejected`, or `{answers: [{id, selected, custom?}]}`. `$events` is opened only while the app can answer |
| Nested calls | A call made by code has the id `<parent>:ptc:<n>`; its input is in the log |
| Files | `workspaceFiles/list`, `search`, `read`, `readBytes`. 0.3 names a file by `path`, 0.4 by `location: {path}`. `readBytes` without a range gives the whole file |
| Search | 0.4 `session/searchStream` searches titles and text. 0.3 `session/search` answers `gateway/internal` as shipped, because its index is off; it is asked once, and then the app searches the titles that it has |
| What is not there | A server as shipped answers 404 for groups that need another plugin. The adapter remembers it for the connection and takes the capability away. A stream ends with `gateway/invocation-unavailable` |
| Results | A call can answer `ok` and still carry a refusal, such as `schedule_not_found`, or a command of kind `error`. Both are failures here (D-54) |
| Rights | `permissionPresets/catalog` and `set`; what holds is in the projections of the session. `/permission <name>` does the same as a command |
| Goals | `goals/create`, `edit`, `pause`, `resume`, `clear`, each with the revision it was made from |
| Questions with a limit | `userQuestions/attachWait` and `watchTimeout` tell the end, `holdTimeout` takes it away, `answer` still works afterwards |
| Jobs | `job/follow` gives what was written, then goes on. The adapter reads up to the present and closes it |
| Skills | `skills/list`; `/name` anywhere in a message loads one. There is no field for it |
| Folders | `workspace/create`, `rename`, `delete`, `insertBefore`, `archiveAllSessions`, `pinSession`; `directoryPicker/list` and `createDirectory` to find or make one |
| Plugins | `pluginManager/*`. An installation or update is silent for minutes, so its request may wait 300 seconds |
| Keys | `credentials/describe` says set or not, and where from. `set` and `unset` carry the key once |
| Devices | `deviceHub/list`, `requestLogout`; `remoteConnection/create`, `pairingRequests`, `decidePairing` |
| Copy | `session/fork` with `atSeq`, the place before the prompt that the copy must not have |
| Terminals | `terminal/list`, `create`, `attach`, `close`, `rename`. The size is a message of `attach`. The stream carries raw codes, which the adapter draws into a grid |
| Schedules | `schedule/catalog`, `create`, `run`, `history`, `deleteInactive`, and `edit` with `action: "update"`, a `patch` and `expectedUpdatedAt` |

DSH sends no push itself. Closed-app alerts use Link mode, or the gateway's watcher from M5.

**[U]**: a QR ticket against a server that is reachable from outside, a server behind the owner's proxy, connectors with content, whatever D-53 to D-62 added on 0.4, and everything that coverage/dsh.md calls *Tests*.

## 5. OpenCode (M4)

Facts are from OpenCode CLI 2.6.7 and its docs **[V]** unless marked. On 2026-12-31 the parts under §5.1 and §5.2 were checked against the source of the fork at `7445d272a4`, its `openapi.json`, and an isolated server of version 2.7.0 with a scripted model. What the adapter covers is in [coverage/opencode.md](coverage/opencode.md).

### 5.1 Pairing and sign-in

- `opencode pair` prints links `<url>/auth/connect/<code>` and a QR with JSON `{code, urls[]}`. The code lives 5 minutes and works once.
- Redeem with `GET /auth/connect/<code>` and `Accept: application/json`; the reply is `{token}`. A `text/html` request does not consume the code.
- With several `urls`, addresses are checked with a call that does not carry the code, then the code is sent to one address only.
- The token is valid for 400 days and is the Basic password for user `opencode`. Changing the server password signs every device out.
- Password sign-in is also supported. `?auth_token=` is never used, because it puts a secret in a URL.
- Failure classes: expired (401/410), forbidden (403), retryable (408/429/5xx), not this server, insecure, unreachable.

### 5.2 State and stream

**[V, 2.7.0]** unless marked. Signed-in calls carry `Authorization: Basic` for user `opencode`; a wrong or missing one gets `401` with `{"_tag": "UnauthorizedError"}`.

| Topic | Fact |
| --- | --- |
| Version | `GET /api/info`. Only `2.x` is accepted (D-45) |
| Live stream | `GET /api/event`, server-sent events with a heartbeat every 15 s. There is no replay: after every connection the adapter reads everything again and holds back events until it has |
| Index | `GET /api/session?limit&order=desc&archived=false&cursor`, `GET /api/session/active`, `GET /api/project` |
| Session | `GET /api/session/{id}/message?limit&order=desc&cursor` for pages, `/inbox` for prompts that wait |
| Prompt | `POST /api/session/{id}/prompt`. The id is chosen by the client and starts with `msg_`; the same id twice returns the same record |
| Everything that waits | `GET /api/debug/location` names the folders in which the server works. For each: `GET /api/form` and `GET /api/permission/request` with `location[directory]`. Questions of an MCP server belong to the session `global`, and a reply without the folder gets `404` |
| Approvals | `GET /api/session/{id}/permission`; `POST …/{request}/reply` with `once`, `always` or `reject` and an optional `message` gives `204`, a second reply `404` |
| Exact action | For a shell command `resources` holds the parsed parts, not the command. The exact input is read from the tool call in `GET …/message/{message}` |
| Questions | `GET /api/session/{id}/form`; `DELETE …/{form}` dismisses it; `POST …/{form}/reply` gives `204`, `400` for a wrong answer, `409` when it is closed |
| Session actions | `PATCH` and `DELETE` on the session; `/interrupt`, `/view`, `/model`, `/agent`, `/command`, `/compact` |
| Lists | `GET /api/model`, `/agent`, `/command`, `/skill`, `/mcp`, `/plugin` with `location[directory]` |
| Never read | `GET /api/credential`, `/api/config` and `/api/provider` contain keys, and an agent has the headers of its requests. Providers are read from `/api/integration`, only those that are connected |
| Tool results | `metadata` of a tool: `files` (path, patch, counts) for edits, `todos` for the task list, `sessionID` for a subagent. Its status stays `running` for ever, so the state comes from the child itself. Pictures are `content` parts with a `data:` address |
| Files in a prompt | `files: [{uri, name}]` with `data:` or `file://`. The event of the prompt does not have them; the message does |
| Finding sessions | `search=`, `archived=true` and `parentID=` on the list; `GET /api/experimental/session/{id}/side` for questions beside a session |
| Copy, revert, move | `POST …/fork {before?}`; `POST …/revert/stage {messageID, files}`, `DELETE …/revert`, `POST …/revert/commit`; `POST …/move {directory}`. A side session looks like a copy; only `…/side/metadata` tells them apart |
| Files | `GET /api/fs/list?path=`, `/fs/find?query=&limit=`, `/fs/read/{path}` with `Range`. The list accepts `..`, so the adapter refuses it |
| Changes | `GET /api/vcs`, `/vcs/base`, `/vcs/diff?mode=working\|branch`; `GET /api/session/{id}/diff?from=` needs the first prompt, or it tells only the last turn |
| Terminals | `GET` and `POST /api/experimental/session/{id}/terminal` (`title`, `args` and `env` are required, and without `cwd` it starts in `/`); `GET /api/experimental/persistent-pty/{id}/snapshot` is the screen as text; WebSocket `…/connect?role=observer&cursor=`. An offset past the end closes with 4404, `exited` arrives as text. Only when `/api/info` says `capabilities.persistentPty` |
| The rest | `/api/experimental/job`, `/api/permission/saved`, `/api/experimental/session/{id}/instructions/entries`, `/api/experimental/usage/limits`, `/api/experimental/automation`, `/api/mcp/resource`, `/api/plugin/check`, `/api/worktree` |
| Sign-in | `GET /api/integration/{id}` has the methods. `…/connect/key`, `/connect/external`, `/connect/oauth` with `/{attempt}` and `/complete`, `/connect/command`. An attempt is asked about every 2 s while its screen is open and is deleted when it is left. Accounts: `PATCH`, `DELETE /api/credential/{id}`, `POST …/activate` |
| MCP servers | `PUT` and `DELETE /api/experimental/mcp/{server}` change what runs, not the configuration: they are gone when the server starts again |
| Files, writing | `POST /api/experimental/fs/write?path=` with the bytes. No revision, and no limit to a folder |
| Worktrees | `POST` and `DELETE /api/worktree`; the latter answers `400` with `forceRequired` when work would be lost. The list knows a folder made by hand only after `POST /api/worktree/refresh` |
| Automations | `POST`, `PATCH`, `DELETE /api/experimental/automation`. A shell action needs a session. Event triggers cannot be made over HTTP |
| Permissions of a session | `permissions` of `PATCH /api/session/{id}` replaces all. The last rule that fits decides |
| Shells | `GET /api/shell`, `…/{id}/output?cursor=` also while it runs, `DELETE` ends it |
| Variables | `PUT /api/session/{id}/environment` replaces all and is never told back |
| Import | `POST /api/experimental/session/import` with an export; `409` when the session is there |
| Mentions | `mention: {start, end, text}` counts UTF-16 units |
| Settings | `PATCH /api/experimental/config` with `shell` or `agents`; `null` takes a setting back |
| Switched off | Artifacts answer `403`, others `503`, each with a message |
| Experimental | `POST /api/experimental/mcp/{server}/connect` and `/disconnect`, `GET /api/experimental/session/{id}/context/usage`. The server may change these without notice |

Retries wait 1 s, then twice as long up to 60 s, from the second on up to a quarter shorter (D-46). A network that returns, or the app coming to the front, ends the wait. At most 64 exchanges are open for a source; one more ends in `rate_limited`. `404`, `409` and `410` mean that the thing is gone or already done, `5xx` that the server does not answer now.

### 5.3 Reach

LAN, a private overlay, an SSH forward, or OpenTunnel (`opencode pair --remote`), which gives an ordinary HTTPS address to the phone. OpenHub needs no tunnel code; see ECOSYSTEM §4.3.

### 5.4 Push, version 2

Read in the relay README of OpenCode Mobile **[V]**.

1. Phone and server exchange P-256 public keys (standard base64, uncompressed X9.63) over the existing **HTTPS** connection. Server call: `mobile-notifications.pair` with callback URL, `ref` and device key.
2. Both derive 32 bytes with HKDF-SHA256 over the ECDH secret. Salt: `ref` in UTF-8. Info: `OpenCode mobile notifications v2`.
3. The server seals JSON `{title, body, sessionID, status}` with AES-256-GCM, a random 12-byte nonce and associated data `OpenCode mobile notifications v2:<ref>`.
4. It POSTs exactly one of `{"box": …}`, `{"box": …, "silent": true}` or `{}` to the callback URL. The decoded box layout is nonce, ciphertext, 16-byte tag; the size is 29 to 2700 bytes.
5. `silent` means: act without alerting, for example remove a notification answered on the computer. `{}` means a generic alert.

How OpenHub uses it:

- **Anomaly's hosted relay cannot deliver to OpenHub.** It sends FCM messages for its own Firebase project, and an FCM token belongs to the project that issued it **[I]**. OpenHub gives the server a UnifiedPush endpoint as the callback URL instead (D-06).
- The relay adds `ref` from its sealed URL. A direct endpoint cannot, because the server's POST contains only the box. OpenHub therefore registers **one UnifiedPush instance per source** and maps instance → `ref`.
- An HTTP-only server can send generic alerts but not sealed previews **[V]**. Such a source uses Link mode for details.
- Labels and field names are OpenCode knowledge and stay in `core/adapter/opencode/`; Java's vault receives them as bytes.

To settle in M4 **[U]**:

- Settled by the source of the fork **[V, 2.7.0]**: `PUT /api/experimental/push/device/{deviceID}` takes `callbackURL` (HTTPS, no user info), `expiresAt`, `publicKey`, `platform`, `name` and optional `settings`, and answers with the `publicKey` of the server. The salt is the device id.
- Settled in the same way: any status below 300 is success; `404` and `410` forget the route; anything else is tried three times and then dropped. The plain text is at most 2600 bytes.
- What a direct endpoint would have to do **[V, 2.7.0]**: accept a sealed JSON message of up to 2,600 bytes by HTTPS, within three attempts. Without an HTTPS callback the server refuses the registration (tried: `400`, "callbackURL must be an https URL"), so an address in the home network does not do.
- Not proven: a delivery end to end. It needs an HTTPS distributor that this environment does not have, so push stays off.
- The nine calls that would be needed: `GET /push`, `PUT`, `PATCH` and `DELETE /push/device/{deviceID}`, `PUT` and `DELETE /push/device/{deviceID}/session/{sessionID}`, `PUT` and `DELETE /push/session/{sessionID}`, `PUT /push/settings`, all below `/api/experimental`. None is called, and no capability claims them (D-52).
- On the phone it would need the connector of a UnifiedPush distributor, a receiver in the manifest, `POST_NOTIFICATIONS`, and `vault.agree` for the keys.
- Whether the chosen distributor accepts a plain JSON body rather than requiring Web Push encryption.

If the last one or the delivery fails, the fallback is a self-hosted forwarder in `openhubd` (M5), and OpenCode sources use Link mode until then.

## 5.5 Pi through pi-web (early, D-147)

Pi (`@earendil-works/pi-coding-agent` 1.12.0, `earendil-works/pi`) speaks only stdio JSONL and RPC (`pi --mode rpc`); it has no network server a phone can reach. OpenHub therefore connects to **pi-web** (`@ygncode/pi-web` 0.0.1-beta.64, MIT, source at `61e0d01`), the host-side HTTP + SSE bridge that runs next to Pi on the computer. The facts below are from that source and from live requests to a local headless pi-web built from it; the inventory is [coverage/pi.md](coverage/pi.md). What differs is named; what was only read in source is marked **[S]**.

### 5.5.1 Pairing and sign-in

| Topic | Fact |
| --- | --- |
| Server identity | `GET <base>/api/version` answers JSON with `current`, `package`, `isDev`, `hasUpdate` and related fields. The adapter accepts a body with non-empty `current` and pi-web's package/version fields. Any other `200` JSON is `NotThisServer`. |
| Token | pi-web reads `PI_WEB_TOKEN` on the computer. Requests carry `Authorization: Bearer <token>`. Without a token, API clients (`Accept: application/json`) get `401` plain text `unauthorized` (headless adds `: this pi-web is headless...`). The adapter shows one Secret field named `token`; it never puts the token in a URL, header of a fixture, event or log. |
| Tokenless loopback | A pi-web without `PI_WEB_TOKEN` accepts only its own computer (loopback). Probing such a server returns `200` on `/api/version` and the adapter keeps the address with an empty credential. Any non-loopback address requires the token. |
| First contact and other addresses | The first stored address is asked with the credential. Another address is first asked `GET /api/version` without a credential (`Greet`); only after it answers like pi-web (version body or pi-web's `401 unauthorized`) does the credential go there. |
| Failure classes | `401` with pi-web's plain unauthorized text is `ExpiredSignIn`; another `401` or a redirect is `GatewaySignIn(false)`; `403` `Forbidden`; `404`/`410` `NotThisServer` on probe and `Unavailable` on an operation; `408`/`502`–`504` `Unreachable`; other `5xx` `Broken`; `429` reads `Retry-After`; JSON `error` words become `Refused`; an answer that is not JSON is `Protocol("json")`. |

### 5.5.2 Calls, streams and state

| Topic | Fact |
| --- | --- |
| Live streams | Two SSE connections: `GET /events?id=__all__` and `GET /events?id=<session>`. Both send a `:ok` comment first. pi-web has no replay: after every connect the index and open transcripts are fetched again. `status-snapshot` replaces the running set; `status-delta` changes one session; `session-index` (`hello`, `upsert`, `removed`, `archive`, `reset`) and unnamed `reload`/`new-session` read the index again; session `reload` reads the transcript again; session `queue` reads the queue; session `run` updates the running state. `chat-preview` is ignored for the transcript because it is not persisted. A silence of 40 s is treated as a dead stream (pi-web sends a hello at least every 25 s). |
| Index | `GET /api/session-index` returns `{epoch, seq, sessions, projects, filterEnabled}`. A session has `id`, `sessionUUID`, `project` (the cwd path), `name`, `lastActivity` (RFC 3339 or a local-offset time), `messageCount`, `model`, `modelProvider`. The adapter maps `project` to the session folder and project id, parses `lastActivity` to Unix milliseconds, and reports `Working` only while the running set has the session; otherwise `Idle`. pi-web sends no unread or needs-you flag, so none is invented. |
| Session | `GET /api/session?id=<id>&paginate=1` returns `{header, entries, name, total, from, hash, chatAvailable, chatDisabledReason, model, modelProvider}`. Over 200 entries, `entries` is the last 150 from `from`; older pages use `GET /api/session?id=<id>&from=<start>&count=50`. The session stream `reload` triggers a fresh paginated read; a snapshot replaces the transcript. |
| Entry mapping | `message` of role `user`: text parts → `Text`; image/unknown parts → `Unknown`. Role `assistant`: `text` → `Text`, `thinking` → `Step` kind `Other` (title first line, `Done`), `toolCall` → `Step` (kind by tool name, title `name: main argument`, state from the matching `toolResult` else `Running`), other parts → `Unknown`; `stopReason: "error"` or `errorMessage` → `Notice` failed; `"aborted"` with no content → `Notice`; `"length"` → `Stopped(Length)`. Role `toolResult`: text parts → `Code` per part with the tool name as language; `isError` with no parts → failed `Notice`. Role `bashExecution` → `Step` kind `Run` plus output `Code`. `compaction`, `branch_summary`, `custom_message`, `model_change`, `thinking_level_change` → `Notice`. `session` header, `session_info`, `label`, `custom` → skipped metadata. Any unknown entry type or content part → `Unknown` with a readable summary. |
| Prompt | `POST /api/chat?id=<id>` accepts **multipart/form-data** (not JSON) with `message` and optional `images` files; OpenHub sends `message` and `sendId` (the phone's client id) and no files because `uploads` is not claimed. `202 {"ok":true,"status":"queued"}` ends the call `Done`; the new messages arrive through `reload` and a transcript read. The same client id is not sent twice. pi-web has no server-side idempotency for `sendId`, so a prompt whose answer was lost is reported failed and not retried automatically. |
| Queue | `GET /api/chat/queue?id=` → `{items:[{position,message,displayText,imageCount,...}], paused}`; `POST` JSON `{message, displayText}` → `201` item; `DELETE ?id=&position=` → `200`; `PATCH` pauses/unpauses. A queue item from elsewhere is shown with the stable stand-in client id `position:<n>`; an item sent by this phone keeps its client id and position. `Unqueue` deletes by position. Queue changes are announced by the session `queue` SSE event. There is no explicit steer or send-later endpoint command in this adapter. |
| Stop | `POST /api/chat/cancel?id=<id>` (no body). `200` ends the call `Done`. A session running outside pi-web answers `409` with its own words (`Refused`). |
| Create and rename | `POST /api/new-session` JSON `{path}` → `{ok:true,id}`; `Created` names it. `POST /api/rename-session?id=<id>` JSON `{name}` → `{ok:true,name}`. `Create` with a title sends a follow-up rename. |
| Models | `GET /api/models` → `{models:[{id,name,provider,reasoning,thinkingLevelMap,...}]}`; a choice id is `provider/id`. `POST /api/set-model?id=<id>` JSON `{provider, modelId}` → `{ok:true}`; `Chosen` reports the choice. `POST /api/set-thinking-level` exists on the server, but the contract has no thinking-level field or command, so effort is not offered yet. |
| Approvals and questions | None. pi-web reads `extension_ui_request` from Pi's RPC only for `setStatus` and `setWidget` (`internal/rpc/worker.go`), exposes extension status lines on `/api/worker-status` and lets a browser dismiss one with `/api/extension-status/dismiss`; it never sends `extension_ui_response` and has no approval or question route. C-3 is therefore **not offered** by this bridge. |
| Not implemented yet | pi-web has routes for archive (`/api/archive`), search (`/api/sessions?q=`), fork/clone (`/api/fork-session`, `/api/clone-session`), commands (`/api/commands`), compact (`/api/compact`), files and project files, git diff, terminals (WebSocket), schedules, MCP server settings, previews and push. The adapter does not call them; they are open in `coverage/pi.md`. |
| Retries and reach | A lost connection is tried after 1 s, then twice as long up to 60 s, up to a quarter earlier at random from the second try on (D-46). `Pause` lets go after 30 s; `Resume` connects and reads open transcripts again. LAN, HTTPS reverse proxy, SSH forward or Tailscale Serve; no tunnel code and no push in this adapter. |

## 6. Gateway `openhubd` (M5)

One host program, one phone adapter, protocol **OGP v1** (D-03, D-12). A design gate precedes implementation. The draft is [OGP-V1](plans/OGP-V1.md); where it says more than this table, it is a proposal until the gate (D-93).

| Item | Design |
| --- | --- |
| Transport | One WebSocket for events and commands, HTTP for files. Loopback by default, with a port of its own for a tunnel. Sealed on every path, with the key of the gateway pinned at pairing (D-113) |
| Encoding | JSON with a version, message id and per-session sequence number |
| Resume | Client sends its last sequence; the gateway replays from a bounded log or sends a snapshot |
| Pairing | One-use code, 5 minutes, shown as QR; per-device token, listed and revocable on the host |
| Discovery | Finds installed agents; the user enables each one |

**Connector order**

| Tier | Use | Approvals |
| --- | --- | --- |
| 1. ACP over stdio | Agents that speak ACP | Exact, if the agent sends the full action |
| 2. Native stream | Codex App Server (stdio JSONL), Claude Code (stream JSON) | Exact, where the stream reports them |
| 3. PTY | Any terminal program | **None** |

**PTY limits.** A PTY cannot tell a prompt from ordinary output. PTY sessions are labelled "Terminal", have no approval card, no needs-you state derived from guessed text, no Allow in notifications and no structured steps. They offer output, input and stop only.

ACP launch commands reported by OpenBot's README **[V, second-hand]**: `cursor-agent acp`, `cline --acp`, `kimi acp`, `devin acp`, `copilot --acp`, `vibe-acp`, `hermes acp`. ACP message names and the behaviour of each agent are **[U]** until the gate.

**Where the gateway plugs in.** The phone has no stdio and starts no program, so an ACP agent is always reached through `openhubd`. For the app the gateway is one more adapter, and everything below exists since D-44:

| Part | State |
| --- | --- |
| Contract, registry, sign-in steps, sealed credential, addresses, cached index | Used by `opencode`; nothing in them names a harness |
| HTTP exchange and event stream through `Need.Start` | In use |
| WebSocket (`net.socket`, `net.send`, `net.message`) | Works in Java and is tested there. The contract has no need for it yet: add `Need.Open` and `Need.Send` and a `Message` arm in `wire.Event` with the first adapter that uses them, and carry them in `runner.blood` |
| Replay tests | `tools/replay_data.py <id>` turns recordings into tests |

## 7. Connectors

A connector is a host-side definition that adds a harness without an app update:

```text
id, name, tier, command, args, environment keys (names only), working-folder rule,
capability overrides, mark colour slot, mark id
```

- Connectors live on the host and are installed by the user there. The phone can list, enable and disable them; it cannot upload a command line.
- A new harness gets a neutral mark until an original one ships with the app.

## 8. Plugins

Phone-side plugins are data (D-13): a signed-in source may offer a manifest with `actions` (label, command id, confirmation), `cards` (built from built-in components) and `quick replies`.

- Manifests have a size limit, a schema version and no expressions, URLs to fetch, HTML or styling.
- Text is untrusted content and is labelled with its source.
- An action runs on the host under the host's own approval rules; a plugin cannot answer an approval.
- OpenCode GUI plugins and MCP Apps are listed as present, with "Open on computer".

## 9. MCP

| Direction | What | Milestone |
| --- | --- | --- |
| Agents → phone | `openhubd mcp` offers `ask_user`, `notify_user`, `request_approval`, `send_to_phone` (D-14) | M5 |
| Phone → host's MCP servers | See, enable, disable and check servers a harness exposes, with their tools, resources and prompts, by capability `mcp_manage` | M4 where the source supports it |
| Phone → host's MCP servers | Add, edit, remove and sign in, through the harness (§13) | M6 |
| MCP Apps | Result data as neutral blocks; the HTML interface is named and opens on the computer | M4 |
| MCP results | Text, images and structured data become neutral blocks | M2 onward |

- `request_approval` states which agent asks and marks the text as the agent's own claim. It is not a harness approval and cannot unlock one.
- The phone never runs an MCP server and never stores its secrets.
- Tool calls have a timeout and return "no answer" explicitly. Silence is never consent.

## 10. Capabilities

| Group | Flags |
| --- | --- |
| Session | `history`, `output`, `create`, `rename`, `archive`, `fork`, `rewind`, `export`, `search`, `mark_read`, `attach_image`, `attach_file` |
| Control | `cancel`, `queue`, `queue_edit`, `steer`, `set_model`, `set_effort`, `compact`, `permission_mode` |
| Decisions | `approvals`, `approval_scopes`, `questions` |
| Insight | `context_usage`, `cost`, `tasks`, `reasoning`, `diffs` |
| Tools | `tools_list`, `mcp_manage`, `plugins`, `connectors`, `skills`, `commands`, `hooks`, `instructions`, `permission_rules`, `catalogue` |
| Agents | `agents_list`, `agents_edit`, `subagents`, `background`, `agent_messages`, `channels`, `follow_ups`, `routines`, `meetings` |
| Computer | `terminal`, `files`, `vcs`, `previews`, `browser`, `computer_use`, `screen_view`, `screen_control` |
| Harness | `providers`, `accounts`, `harness_settings` |
| Platform | `push`, `voice_out`, `voice_live` |

Capabilities come from `probe` and can change while connected. The names above are reserved so that documents agree. In `core/model/capability.blood` some are one flag for now: `models` for `set_model`, `agents` for `agents_list` and choosing one, `items` for the lists of MCP servers, plugins, skills, commands and agents, `usage` for `context_usage`, and `delete`. D-46 added `search`, `fork`, `revert` (for `rewind`), `relocate`, `beside`, `children` (for `subagents`), `jobs` (for `background`), `shell`, `skills`, `files`, `media`, `uploads` (for `attach_image` and `attach_file`), `changes` (for `diffs` and reading `vcs`), `worktrees`, `terminals`, `details`, `rules`, `instructions` and `limits`. D-48 added `run_items` and `export`. D-49 added `detach` (sending a running step to the background) and `updates` (asking whether plugins have a newer version). D-50 to D-52 added `deny_reasons`, `accounts`, `edit_items` (with it `mcp_manage` and `plugins`), `edit_files`, `edit_worktrees`, `edit_instructions`, `edit_automations`, `edit_rules`, `serve`, `start_with`, `mentions`, `statistics` (for `cost`), `edit_results`, `environment`, `edit_project`, `import_sessions`, `web_search`, `edit_settings`, `resize`, `make_pictures`, `save_files` and `pass_on`. D-53 to D-62 added `send_later`, `rights` (for `permission_mode`), `goals`, `devices`, `pins`, `keep_open`, `retry`, `settings`, `installs`, `folders`, `probes`, `job_output` and `addresses`. A flag enters the code only together with the first adapter that implements it. Flags in the Tools, Agents, Computer and Harness groups carry a level: `view`, `toggle`, `run` or `manage`. ECOSYSTEM §7 maps each flag to its surface and milestone.
## 11. Failures

| Class | Meaning | One action |
| --- | --- | --- |
| `offline` | Phone has no network | Wait; retries by itself |
| `unreachable` | Address does not answer | Try now / Edit address |
| `insecure` | Cleartext to a public address | Explain; use HTTPS |
| `certificate` | TLS validation failed | Show the reason; no bypass |
| `not_this_server` | Another kind of server answered | Edit address |
| `gateway_sign_in` | An outer gateway asks for sign-in | Sign in, or unsupported |
| `expired_sign_in` | Credential no longer valid | Sign in again, in place |
| `expired_code` | Pairing code used or old | Scan a new code |
| `forbidden` | Signed in, not allowed | Explain |
| `incompatible` | Version not supported | Show both versions |
| `rate_limited` | Asked to slow down | Wait with countdown |
| `protocol` | Reply could not be read | Copy a redacted report |
| `refused` | This one request was refused; in the words of the source, one short line | Explain |
| `switched_off` | The feature is not on there | Explain |
| `broken` | The source had a fault of its own (5xx) | Try now |
| `changed` | Changed by somebody else since it was read; nothing was written | Explain |
| `active` | Something still runs there | Explain; the archive offers to stop it |
| `taken` | The name is in use; nothing was written | Explain |

Failures keep the source, its cache and its drafts.

## 12. Adding an adapter

1. Write the inventory `docs/coverage/<id>.md`: every surface of the pinned version, one outcome each (D-24).
2. Record real traffic into `fixtures/<id>/`, redacted (TESTING §3 and below).
3. Write the decoder and make the fixtures pass.
4. Implement the contract; declare only capabilities that work.
5. Add the descriptor, an original mark and one line in `registry.blood`.
6. Run the shared contract suite and both guard sets.
7. Change no file in `core/ui`, `core/screen`, `core/state`, `core/surface` or `android/`. If one must change, the contract is wrong: fix it for all adapters in a separate change.

**Recorded cases.** One JSON object per line of `in.jsonl`, each of one of these forms:

| Line | Meaning |
| --- | --- |
| `{"do": …}` | A command of the app |
| `{"answer": "GET /path", "status": n, "body": …}` | The server's answer to that open request. Without `body` a stream has opened. A `body` that is a string is the text of a page |
| `{"event": …}` | One event of the live stream, or one message of the socket |
| `{"lost": …}` | The connection broke |
| `{"wait": ms}` | Time passes |

`expect.jsonl` holds the neutral events in order. No header is recorded, so no credential can be. `tools/check` replays every folder.

## 13. Tools and other surfaces

A harness is more than its chat. Everything it lets a user manage is an `Item`, so one Tools screen serves every kind and every harness (D-24).

| Field | Content |
| --- | --- |
| `ref`, `revision` | Stable id and the version that was read |
| `kind` | `tool`, `mcp_server`, `mcp_resource`, `mcp_prompt`, `plugin`, `connector`, `skill`, `command`, `hook`, `instructions`, `permission_rule`, `catalogue_entry`, `agent`, `task`, `automation`, `provider`, `account`, `setting`, `preview`, `other` |
| `name`, `summary` | Untrusted text from the source |
| `origin`, `scope` | What supplied it (for example a plugin); session, project, user or managed by an organisation |
| `state` | on, off, needs sign-in, failed(reason), running, next run |
| `actions` | Subset of read, toggle, run, change and remove that this source allows for this item |
| `on_computer` | Reason, when the phone cannot operate it |

**Commands**

- `list_items(kind, scope)` and `read_item(ref)` are read-only.
- `set_enabled(ref, revision, on)` and `run_item(ref, arguments)` act on something that already exists on the host.
- `change_item(ref, revision, change)` adds, edits, installs, updates or removes. The source must offer the operation itself, and a changed `revision` is refused instead of overwritten. The confirmation rules are in SECURITY §14.
- None of these enters the outbox. Offline, items are readable with their age.

**Streams.** Terminal, live voice and screen use `open_stream` with a kind, a size limit and explicit close. A stream ends when its screen closes, unless the user keeps it with a visible notice. Terminal text is a character grid (SECURITY §8). Formats for voice and screen are fixed at the M7 design gate.

**Relations.** A subagent's steps carry their parent step; a tool call names its server, plugin or skill as origin; a hook that blocks a call is a `Notice`, not an approval.

**Unknown kinds** become `other` with their name. They are never dropped.
