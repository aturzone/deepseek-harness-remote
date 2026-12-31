# OpenCode coverage

Inventory for D-24. Read from the fork at `7445d272a4` (its `packages/protocol/openapi.json`, 176 paths) and checked against an isolated server of version 2.7.0 on 2026-12-31.

**Not accepted yet.** OpenCode is operationally usable on the phone (password/pairing sign-in, real sessions, prompt/approval/question paths, options, tools, new session, terminal opt-in tested against an isolated 2.7.0 server) and most adapter rows now have screen controls. Rows marked open need either a screen-less limitation, an explicit limit (push), or real-server/phone confirmation; no legal or full acceptance review has been done.

- **Adapter** says what `core/adapter/opencode/` and the shared state do. Four words say how it was checked:
  - *Live*: it worked against the running server from a host build of the app.
  - *Recorded*: the adapter replays real traffic of the running server (`fixtures/opencode/`).
  - *Probed*: the server accepted exactly this request from a script, and the adapter's side has unit tests.
  - *Tests*: unit tests with hand-written answers only.
- **Screen** says whether a control for it exists today. The adapter can do more than the screens offer.
- **Outcome** is one of D-24, or *open* with the milestone of ECOSYSTEM §7.

## Conversation and work

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-1 | `/message`, `/api/event` | Live: snapshot, pages, streaming, repair after a gap. Newest 300 sessions. Tests: kept on the phone and shown with its age before the server answers | Yes. The age of a kept transcript is not shown yet | phone |
| C-2 | Tool parts of a message | Live: steps, full output on demand. Recorded: the patch of an edit, pictures of a tool, subagents. Tests: a retry of the provider as a notice | Yes. Steps, patch, tasks, subagents, table, retry. Pictures (PNG, JPEG) are drawn and open alone. A step opens its full output. Not run on a phone yet | phone; pictures to be seen on a phone, M4 |
| C-3 | `/permission`, `/form` | Live: exact input, once, always for a pattern, reject; questions with one or several answers | Yes. Own words beside given choices cannot be typed, and every field needs an answer | phone; own words open, M4 |
| C-4 | `/prompt`, `/inbox`, `/interrupt` | Live: send, queue, take back, stop. Tests: steer, and sending a queued prompt now | Yes. Send, queue, steer, stop, take back, send waiting prompt now | phone |
| C-5 | Reasoning parts, `todowrite` | Live: reasoning as a step. Recorded: the task list | Yes. Reasoning as step; task list drawn | phone; tasks open, M2 |
| C-6 | `POST /api/session`, `PATCH`, `DELETE`, `/fork`, `/revert/*`, `/move`, `/export` | Live: create, rename, archive, delete. Recorded: revert and its undo. Probed: copy, unarchive, move, keep a revert. Probed: export of an empty session | Yes. Create, rename, archive, delete, unarchive, fork, revert with undo/keep, move; save as a file up to 16 MiB | phone; import **computer** |
| C-7 | `search=`, `archived=true` on the list | Recorded: by title. Probed: archived. The server searches titles, not text | Yes. Search sessions by title; archived list and bring back | phone |
| C-8 | `/prompt` takes files | Tests: files of the phone up to 2.9 MB together, files of the computer by path. Both forms were probed. Recorded: pictures on request | Yes. Attach files from phone up to 2.9 MB, or computer paths; remove/refuse shown | phone |
| C-9 | `/api/fs/*` | Recorded: folder, find by name. Probed: read, up to 1 MB as text and 8 MB as a picture. No editing: the server has no path for it | Yes. Files browser, find, read text, show a PNG or JPEG | phone |
| C-10 | `/diff`, `/api/vcs/*`, `/api/worktree` | Recorded: changes against the commit and of the session, branch, worktrees. Probed: against the base branch. Read only by decision (D-46) | Yes. Read-only changes: uncommitted, branch, session; worktrees; no write actions | phone; write stays on computer |

## Tools and extensions

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-11 | No list of built-in tools was found among the paths | – | No | open, M4: confirm |
| C-12 | `/api/mcp`, connect, disconnect; add and remove are experimental | Live: list with state. Tests: switch. Adding needs a command line or a secret: **computer** | Yes. List, details, MCP resources names/addresses, switch MCP on/off; add/remove on computer | phone; add/remove computer, M4 |
| C-13 | `/api/mcp/resource` | Tests: names and addresses. The server had none to show. Contents are not read | Yes. Names and addresses shown; contents not read | phone; contents open, M4 |
| C-15 | `/api/plugin/gui`, `/mcp/{server}/app/*` | Not done. Its interface is HTML (I-1) | No | open, M4: name it, then **computer** |
| C-16 | `/api/plugin`, `/check`, `/update` | Live: list. Probed: check. Tests: source and version. Updating runs new code: **computer** | Yes. List, details, check for updates; updating stays on computer | phone; update computer, M4 |
| C-17 | `/api/integration/*` | Tests: connected providers and their state, no key. Signing in: **computer** | Yes. Connected providers view; sign-in stays on computer | phone; sign-in computer, M6 |
| C-18 | `/api/skill`, `/session/{id}/skill` | Live: list. Tests: read. Probed: run | Yes. List, details, give a skill to a session | phone |
| C-19 | `/api/command`, `/session/{id}/command` | Live: list, and an unknown name is reported. Tests: run | Yes. List and run a command with optional text | phone |
| C-20 | No path for hooks was found | – | No | open, M4: confirm |
| C-21 | `/instructions/entries` | Recorded: read | Yes. Instructions read-only | phone |
| C-22 | `/api/permission/saved` | Recorded: an empty list. Tests: list and forget | Yes. Saved permissions list and forget (confirm) | phone |
| C-23 | No path for a catalogue was found | – | No | open, M6: confirm |

## Agents and automation

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-24 | Sessions with a parent, `/side` | Recorded: a subagent as a block with its state, children of a session. Probed: a question beside a session; it is kept out of the list | Yes. Related sessions: ask beside, children, origin | phone |
| C-25 | `/api/agent`, `/session/{id}/agent` | Live: list and choose. Tests: mode, model and permissions of one | Yes. List and choose agent | phone |
| C-26 | `/background`, `/api/experimental/job`, `/session/{id}/shell` | Recorded: an empty list. Tests: stop. Probed: send to the background, run a shell command | Yes. Background jobs list/stop, send running step, shell after opt-in (D-47); no job creation | phone; create open, M5 |
| C-29 | `/api/experimental/automation` | Tests: list, details, pause, resume and run now. The server had none to show; the path to run one was probed with an id it does not know. Not done: create | Yes. List, details, pause/resume, run now for an active one without an event; create not built | phone; create open, M4/M6 |

## Computer, voice

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-32 | `/api/experimental/session/{id}/terminal`, `/persistent-pty/{id}` | Probed: list, create, picture, and the WebSocket with keys and exit through the app's own Java client. Text only, no colours. Not on servers without `persistentPty` | Yes. Terminal list/new/watch/type/end, text only, after per-source opt-in (D-47); needs persistentPty | phone; colours/cursor open |
| C-33 | `/api/experimental/browser/tunnel` | Not done | No | open, M7 |
| C-34, C-35 | No path was found | – | No | open, M7: confirm |
| C-36 | No path was found | – | No | open, M6: confirm |
| C-38 | `/api/experimental/generate/speech` | Not done | No | open, M4 |
| C-39 | `/api/experimental/voice/*` | Not done | No | open, M4 spike, M7 |

## Settings, accounts and reach

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-40 | `/api/model`, `/session/{id}/model` | Live: list and choose a model. Tests: its variants, such as the effort, as choices of their own | Yes. Model list/choose; variants (effort) in the choices | phone |
| C-41 | `/api/provider`, `/api/credential` | Never read, because the answers hold keys. Connected providers come from C-17 | No | **computer**; view open, M6 |
| C-42 | `/api/experimental/usage/limits` | Recorded: no limits set. Tests: windows and budgets | Yes. Account limits in session options (reset times UTC) | phone; time zone open |
| C-43 | `/compact`, `/context/usage` | Live | Yes. Context meter in session options and Compact | phone |
| C-44 | `/api/info`, `/api/config` | Live: version. The configuration is never read, because it can hold keys | Yes. Version in Source; configuration not read | phone; config open, M6 |
| C-45 | – | Not done | No | open, M4 and M8 |
| C-46 | `/api/experimental/push/*` | Off (D-45, D-46). The format is known (ADAPTERS §5.4), but no delivery could be proven. No alert while the app is closed | No | open, M4; without push the Link mode of M4 |
| C-48 | Several addresses | Live: one address. Tests: moving to another one | Address entry | phone; tunnel state open, M4 |
| C-49 | `/auth/connect/{code}` | Live: pairing code and password | Yes | phone; list of devices open, M5 |
| C-51 | Unknown message parts | Tests: shown as `Unknown` with their name | Yes | phone for messages; other surfaces open, M4 |

C-14, C-27, C-28, C-30 and C-31 belong to the gateway, C-37, C-47 and C-50 to the phone.

## Limits worth knowing

- Every request opens its own connection.
- A wrong password and an expired one look the same (`401`), so both say that the sign-in is no longer valid.
- A lost connection is tried again after 1 s, then after twice as long up to 60 s, a little earlier at random. The return of the network or of the app ends the wait.
- Sessions of subagents and questions beside a session are hidden from the list; their approvals show in the session above them.
- The server never sends a table as such. A table inside an answer is Markdown.
- A subagent that starts in the background is shown as running until its session is known.
- The bytes of a picture are read with its whole message, because the server has no path for one part.
- A terminal joins at the size it has. A program that needs another size looks wrong on the phone.
- A picture is PNG or JPEG, up to 8 MiB and 40 million pixels, and is shown with at most 786,432 pixels. Animated, SVG and WebP pictures stay a card. Small print in a large screenshot can be hard to read; it cannot be zoomed.
- At most four full outputs stay in memory. Another one is read again.
- "Run now" says only whether the server took it. The session that comes of it appears in the list like any other.
- A saved session is the server's own export with everything in it. Above 16 MiB the app says that it is too large. Above 25 MiB the answer is not read to its end, and the screen says that the source could not do it.
- No alert reaches a closed app. The server wants an HTTPS address that takes its sealed message. That needs a UnifiedPush distributor of the owner (Q-4), a push receiver and the permission to notify; none of them is in the app.
- Paths under `/api/experimental/` may change without notice.
