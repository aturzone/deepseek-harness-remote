# Adapters

How a harness is connected. Marks: **[V]** read in a source, **[I]** inferred, **[U]** not verified.

## 1. Rules

1. An adapter owns sign-in, wire format and translation. It owns no screen, component, colour value or user-facing sentence.
2. Screens read capabilities. A missing capability removes the control; it is not shown disabled without a reason. A surface the harness **has** but the phone cannot operate is listed with that reason (§13).
3. Two implementations exist at all times: `demo` and at least one real adapter (D-08).
4. An adapter reaches the network only through `core/port/net.blood`.
5. A harness appears in the app only when its adapter path works (I-10).

## 2. Contract

`core/adapter/contract.blood` holds the signatures (D-39). An adapter is a state machine without I/O:

```text
run(call, command, now) -> Reply      wake(now) -> Reply      Reply { events, wake_in }
```

- `call` is an id chosen by the app. Every call gets exactly one `Ended(call, end)`, after its results. `end` is `Done`, `Cancelled`, `Unsupported`, `Unavailable` or `Failed(failure)`. `abort(call)` gives up on one.
- `wake_in` asks for one `wake` after that time. Without it no timer runs (I-12).
- A command or event enters the code together with the first adapter that implements it. In M0 these are the commands from `probe` to `answer` below except `lookup`, and `cancel`; `mode` is send or queue. `recognise` is a plain function that the registry calls.
- How an adapter hands requests to `core/port/net.blood` and receives bytes is added in M1.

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

Events in M0: `SourceState`, `Found(version, capabilities)`, `CapabilityChanged`, `SignIn(step)`, `IndexSnapshot`, `IndexDelta`, `RequestsSnapshot`, `RequestOpened`, `RequestClosed(by)`, `SessionSnapshot`, `HistoryPage`, `BlockAdded`, `BlockAppended`, `BlockReplaced`, `TurnState`, `QueueState`, `OutputText`, `Ended`, `Failed(failure)`. Later, with their capability: `ContextUsage`, `ItemsSnapshot`, `ItemChanged`, `StreamData`, `StreamClosed`.

- Events carry the source id and a stable item id. A repeated event is harmless.
- `BlockAppended` carries `at`, the length in bytes of the text before it. A repeated piece is recognised, and a missing one shows as a gap; the session is then opened again.
- A snapshot replaces what was known. Watching or opening again always gives a new one, which is how a gap is repaired.
- `Failed` is a failure outside a call.
- `RequestClosed(by)` says whether this phone, another client or the harness closed it.

### Sign-in steps

`Address · Form(fields) · Code(display, expires) · Waiting(cancel) · Done`. One Connect screen renders all of them. Field types are `text`, `user`, `secret` and `code`; an adapter cannot add a control.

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
| `Block` | `Text`, `Code`, `Diff`, `Table`, `Image`, `File`, `Tasks`, `Step`, `Request`, `Notice`, `Unknown(summary)` |
| `Step` | Title, kind (read, edit, run, search, web, tool, skill, hook, agent, browser, screen, other), origin, parent step, state, duration, output ref |
| `Item` | One managed thing; see §13 |
| `Request` | `Approval(action, folder, scopes, complete)` or `Question(fields)` |
| `SessionState` | `needs_you`, `working`, `queued(n)`, `new_reply`, `failed`, `idle` |

`Diff`, `Table`, `Image`, `File` and `Tasks` enter `core/model/block.blood` with the milestone that draws them. Until then an adapter sends `Unknown` with a readable summary (D-39).

`Approval.complete` is false when any part of the action was cut. The card then loads `read_output` and keeps Allow disabled until the full text has been shown (I-8). If the full text cannot be loaded, only Deny is offered.

## 4. DSH (M1)

Taken from the legacy plan, which read DSH source **[V, 0.4.1-alpha.1]**. The deployed 0.3.0-rc.1 may differ **[U]** and is checked first in M1.

| Topic | Fact |
| --- | --- |
| Calls | `POST <base>api/<ns>/<method>`, JSON envelope `client-request`; reply `result.ok` with `value` or `error` |
| Streams | One WebSocket `<base>api/remote.mux`; `open` by `streamId` and `endpoint`; frames `item`, `error`, `end` |
| Sign-in | HttpOnly cookie from a token link or from QR/pairing (`pairing/request`, `status`, `cancel`); an outer gateway may add its own form |
| QR ticket | One use, about 2 minutes by default. Redeem at once; never retry a used ticket |
| Index | `session/list`, `workspace/follow`, `sessionStatus/follow` |
| Session | `session/follow` for snapshot and stream; `session/events` for history |
| Prompt | `session/prompt` with `requestId`. De-duplication by `requestId` is **[U]**: no automatic resend until proven |
| Requests | `session/state` drives badges passively. `$events` is opened only by a client able to answer; answer through `$events/result` |
| Search | `session/search` (0.3) or `session/searchStream` (0.4) |

Cookies are kept in the vault and bound to scheme and host. An unrecognised sign-in page is named and refused; there is no browser fallback, because a browser sign-in cannot be shared with the app.

DSH sends no push itself. Closed-app alerts use Link mode, or the gateway's watcher from M5.

## 5. OpenCode (M4)

Facts are from OpenCode CLI 2.6.7 and its docs **[V]** unless marked.

### 5.1 Pairing and sign-in

- `opencode pair` prints links `<url>/auth/connect/<code>` and a QR with JSON `{code, urls[]}`. The code lives 5 minutes and works once.
- Redeem with `GET /auth/connect/<code>` and `Accept: application/json`; the reply is `{token}`. A `text/html` request does not consume the code.
- With several `urls`, addresses are checked with a call that does not carry the code, then the code is sent to one address only.
- The token is valid for 400 days and is the Basic password for user `opencode`. Changing the server password signs every device out.
- Password sign-in is also supported. `?auth_token=` is never used, because it puts a secret in a URL.
- Failure classes: expired (401/410), forbidden (403), retryable (408/429/5xx), not this server, insecure, unreachable.

### 5.2 State and stream

- `GET /api/info` returns version and capabilities. The contract is read from `/openapi.json` of the pinned version and recorded as a fixture.
- `GET /api/event` is the live stream. It is volatile by contract: re-read `session.list` (cursor paged) and `/api/session/active` after every reconnect.
- Permission and form events are known (`permission.asked`, `form.created`). The exact reply operations are **[U]** and are taken from `/openapi.json` in M4.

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

- The relay README names `mobile-notifications.pair`; CLI 2.6.7 exposes `PUT /api/experimental/push/device/:deviceID` with levels `all`, `attention`, `none`. Which one a given server version offers must be probed.
- Whether the server accepts a UnifiedPush server's success code (the relay answers `202`) and forgets a route only on `410`.
- Whether the chosen distributor accepts a plain JSON body rather than requiring Web Push encryption.

If the last two fail, the fallback is a self-hosted forwarder in `openhubd` (M5), and OpenCode sources use Link mode until then.

## 6. Gateway `openhubd` (M5)

One host program, one phone adapter, protocol **OGP v1** (D-03, D-12). A design gate precedes implementation.

| Item | Design |
| --- | --- |
| Transport | One WebSocket for events and commands, HTTP for files. Loopback by default |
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

Capabilities come from `probe` and can change while connected. The names above are reserved so that documents agree; a flag enters the code only together with the first adapter that implements it. Flags in the Tools, Agents, Computer and Harness groups carry a level: `view`, `toggle`, `run` or `manage`. ECOSYSTEM §7 maps each flag to its surface and milestone.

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

Failures keep the source, its cache and its drafts.

## 12. Adding an adapter

1. Write the inventory `docs/coverage/<id>.md`: every surface of the pinned version, one outcome each (D-24).
2. Record real traffic into `fixtures/<id>/`, redacted (TESTING §3).
3. Write the decoder and make the fixtures pass.
4. Implement the contract; declare only capabilities that work.
5. Add the descriptor, an original mark and one line in `registry.blood`.
6. Run the shared contract suite and both guard sets.
7. Change no file in `core/ui`, `core/screen`, `core/state`, `core/surface` or `android/`. If one must change, the contract is wrong: fix it for all adapters in a separate change.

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
