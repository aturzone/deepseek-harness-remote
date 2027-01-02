# OpenCode coverage

Inventory for D-24. Read from `packages/protocol/openapi.json` of the fork at `f1cddefc4f`: 219 operations on 178 paths. The released 2.7.0 has 216 on 175; it lacks the plugin GUI bundle and two calls of the browser tunnel. Checked against an isolated server of version 2.7.0 on 2026-12-31, without a network, a provider or a model.

**Not accepted yet.** Everything that a person needs and that the phone can do has a control. What is left out is named with its reason below. The changes of D-50 to D-52 were **not run on a phone**.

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
| C-1 | `/message`, `/api/event` | Live: snapshot, pages, streaming, repair after a gap. Tests: thinking and the output of a running command while they come, a retry with its time and link, an answer that was cut off. Newest 300 sessions that work for no other one | Yes. Links open after their address was shown | phone |
| C-2 | Tool parts of a message | Live: steps, full output. Recorded: patches, pictures, subagents. Tests: output while it runs | Yes. Steps, patch, tasks, subagents, table, retry, pictures (PNG, JPEG, WebP, GIF), any other file to save | phone; WebP and GIF to be seen on a phone |
| C-3 | `/permission`, `/form`, `/api/permission/request`, `/api/form` | Live: exact input, once, always, reject. Probed: questions of an MCP server in another folder, dismiss, reject with a reason | Yes. Every kind of field, optional ones, conditions, own words, Dismiss, a reason for a no | phone |
| C-4 | `/prompt`, `/inbox`, `/interrupt` | Live: send, queue, take back, stop. Probed: `resume=true`. Tests: steer, back to waiting, changes made elsewhere, mentions | Yes. Also "read what waits now"; a waiting message shows how it waits and its files | phone |
| C-5 | Reasoning parts, `todowrite` | Live: reasoning as a step. Recorded: the task list. Tests: thinking while it comes | Yes | phone |
| C-6 | `POST /api/session`, `PATCH`, `DELETE`, `/fork`, `/revert/*`, `/move`, `/export`, `/import`, `/environment` | Live: create, rename, archive, delete. Probed: create with an agent and permissions, change permissions, export and import back, variables. Recorded: revert and undo | Yes. Model, agent and what it may do before it starts | phone |
| C-7 | `search=`, `archived=true` on the list | Recorded: by title. Probed: archived. Tests: further pages. The server searches titles, not text | Yes | phone |
| C-8 | `/prompt` and `/command` take files | Tests: files of the phone up to 2.9 MB together, files of the computer by path | Yes | phone |
| C-9 | `/api/fs/*` | Recorded: folder, find. Probed: read, write | Yes. Browse, find, read, save, add, change. Writing needs "Allow changes" | phone |
| C-10 | `/diff`, `/api/vcs/*`, `/api/worktree` | Recorded: changes, branch, worktrees. Probed: a new repository is refused where there is one; a worktree made by hand appears after the refresh. Tests: add and remove a worktree | Yes. There is no path to commit, push or merge: the agent or the shell does that | phone |

## Tools and extensions

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-11 | No list of built-in tools was found among the paths | – | No | absent on the server |
| C-12 | `/api/mcp`, connect, disconnect, add, remove | Live: list with state. Probed: add and remove. Tests: switch, sign in | Yes. Changes last until the server starts again | phone |
| C-13 | `/api/mcp/resource` | Tests: names and addresses. Contents are not read | Yes | phone; contents open |
| C-15 | `/api/plugin/gui`, `/mcp/{server}/app/*` | Not done: HTML and JavaScript (I-1, I-2) | No | **computer** |
| C-16 | `/api/plugin`, `/check`, `/update` | Live: list. Probed: check. Tests: update | Yes | phone |
| C-17 | `/api/integration/*`, `/api/credential/{id}` | Tests only: key, browser, code, command, pasted page, accounts. No real provider was used | Yes. A key needs an encrypted way | phone; to be tried with a real provider |
| C-18 | `/api/skill`, `/session/{id}/skill` | Live: list. Tests: read. Probed: run | Yes. The other files of a skill cannot be listed | phone |
| C-19 | `/api/command`, `/session/{id}/command` | Live: list. Tests: run, with files and as an interruption | Yes | phone |
| C-20 | No path for hooks was found | – | No | absent on the server |
| C-21 | `/instructions/entries` | Recorded: read. Probed: add, change, remove | Yes | phone |
| C-22 | `/api/permission/saved` | Recorded: an empty list. Tests: list, change, forget | Yes. Also the rules of one session | phone |
| C-23 | No path for a catalogue was found | – | No | absent on the server |

## Agents and automation

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-24 | Sessions with a parent, `/side` | Recorded: a subagent and its state. Probed: a question beside a session | Yes | phone |
| C-25 | `/api/agent`, `/session/{id}/agent` | Live: list and choose. Probed: the model of an agent | Yes | phone |
| C-26 | `/background`, `/api/experimental/job`, `/session/{id}/shell`, `/api/shell` | Recorded: an empty list. Probed: running shells, their output, ending one | Yes | phone |
| C-29 | `/api/experimental/automation` | Probed: add, remove. Tests: change, pause, resume, run now | Yes. No event triggers: the server refuses them over HTTP | phone |

## Computer, voice

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-32 | `/terminal`, `/persistent-pty/{id}`, `/api/pty` | Probed: list, create, picture, keys, exit, another size | Yes. Ctrl with any letter, arrows, home, end, pages, erase; size only by a form. Text without colour. A plain PTY can be seen in the list and ended, not opened | phone; colour open |
| C-33 | `/api/experimental/browser/tunnel` | Not done (I-1) | No | open, M7 |
| C-34, C-35 | No path was found | – | No | absent on the server |
| C-36 | No path was found | – | No | absent on the server |
| C-38 | `/api/experimental/generate/speech`, `/transcription` | Not done: needs audio in Java | No | open, M4 |
| C-39 | `/api/experimental/voice/*` | Not done | No | open, M4 spike, M7 |

## Settings, accounts and reach

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-40 | `/api/model`, `/session/{id}/model` | Live: list and choose. Probed: the usual model. G01: command acceptance is shown as accepted and only a session readback or native `session.model.selected` event makes the effective model; refusal never claims effective. G01-R2: fresh readback is tied to its exact selection operation, stale/fork/malformed/lost responses resolve honestly, and native model/agent events settle only their own kind without dropping an overlapping selection. | Yes. With its variants; the usual one has its name | phone |
| C-41 | `/api/provider`, `/api/credential` | Never read, because the answers hold keys. Accounts come from C-17 | Yes, through C-17 | phone |
| C-42 | `/api/experimental/usage/limits`, `/session/stats` | Recorded: no limits. Probed: the figures of 30 days and of all time | Yes. Times in the zone of the phone | phone |
| C-43 | `/compact`, `/context/usage`, `/context/raw` | Live: compact, how full. Probed: what fills it | Yes | phone |
| C-44 | `/api/info`, `/api/experimental/config`, `/api/location/reload` | Live: version. Probed: shell and agent model set and taken back, reload | Yes. Two named settings; the rest is never read | phone |
| C-45 | – | Not done | No | open, M4 and M8 |
| C-46 | `/api/experimental/push/*` | Off (D-52): no HTTPS address to deliver to | No | waits for the UnifiedPush receiver in M4 (D-114) |
| C-48 | Several addresses | Live: one address. Tests: moving to another one | Address entry | phone; tunnel state open, M4 |
| C-49 | `/auth/connect/{code}`, `/api/pair` | Live: pairing code and password. Probed: a link for another device | Yes | phone; list of devices open, M5 |
| C-51 | Unknown message parts | Tests: shown as `Unknown` with their name | Yes | phone |

C-14, C-27, C-28, C-30 and C-31 belong to the gateway, C-37, C-47 and C-50 to the phone.

## Without a row of ECOSYSTEM

| Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- |
| `/x/generate/image`, `/x/blob`, `/x/artifacts` | Probed: store, read, rename, remove a file; artifacts are refused while they are off. Tests: a picture and artifacts. Video: not done | Yes. Make a picture; look, save, rename, remove | phone; to be tried with a real model |
| `/api/websearch`, `/api/reference` | Probed: refused without a provider; an empty list. Tests: results | Yes, on the Source and Tools screens | phone; to be tried with a real provider |
| Text from another session (D-112): the prompt and create operations above | Nothing new | From the options of a session; the exact text first | phone; **not tried** between two real servers |
| `PATCH /api/project/{id}`, `/api/vcs/init` | Probed | Yes. Name and start command; begin a repository | phone |

## Every operation

*Used*: the adapter calls it. *Not needed*: another call gives the same, or it is not for a person. *Left out*: a person could want it, and the note says why it is not there. *Blocked*: it waits for something the owner has to provide. `/x/` stands for `/api/experimental/`, and `/` for `/api/`.

| Area | Used | Not needed | Left out | Blocked |
| --- | --- | --- | --- | --- |
| Server, pairing, location | 5 | 5 | 0 | 0 |
| Events | 1 | 0 | 0 | 0 |
| Session list and life | 21 | 0 | 0 | 0 |
| Conversation | 18 | 5 | 1 | 0 |
| Approvals and forms | 10 | 4 | 0 | 0 |
| Models, agents, generation, voice | 4 | 4 | 6 | 0 |
| Providers, sign-in, credentials | 15 | 4 | 0 | 0 |
| MCP, plugins, skills, commands | 11 | 1 | 7 | 0 |
| Files, git, projects | 16 | 3 | 0 | 0 |
| Automations and jobs | 9 | 1 | 0 | 0 |
| Terminal and shell | 12 | 8 | 3 | 0 |
| Media, blobs, artifacts, browser | 11 | 2 | 6 | 0 |
| Machines and spaces | 0 | 1 | 12 | 0 |
| Push | 0 | 0 | 0 | 9 |
| Usage and configuration | 3 | 1 | 0 | 0 |
| **All 219** | **136** | **39** | **35** | **9** |

### Server, pairing, location

| Operation | State | Note |
| --- | --- | --- |
| `GET /info` | used | Version, and whether terminals are there |
| `POST /pair` | used | A pairing link for another device, shown once with its end (5 minutes). The screen is kept out of pictures |
| `GET /auth/connect/{code}` | used | The link is pasted; there is no camera scan |
| `GET /location` | not needed | The folder comes with the session |
| `POST /location/reload` | used | Source screen. The server can answer `503` when a setting of the folder is broken; its words are shown |
| `GET /debug/location` | used | The only list of folders in which the server works now, needed to find every open question |
| `DELETE /debug/location` | not needed | For the people who make the server |
| `POST /debug/heap-dump` | not needed | Writes the memory of the server, with its secrets, to the disk |
| `GET /x/migration/v1` | not needed | One upgrade of the computer |
| `GET /x/flag` | not needed | It names four flags, none of which a phone uses. A switched-off feature is found by its own answer |

### Events

| Operation | State | Note |
| --- | --- | --- |
| `GET /event` | used | Asks for the 76 event types it reads. Asks for all when the server does not know a name |

### Session list and life

| Operation | State | Note |
| --- | --- | --- |
| `GET /session` | used | Newest 300 that work for no other one; found lists go on page by page |
| `POST /session` | used | Folder, title, agent, model, and what is allowed |
| `GET /session/active` | used |  |
| `GET /session/{sessionID}` | used | Also cost, tokens and permissions. `metadata` is free JSON and is not shown |
| `DELETE /session/{sessionID}` | used | Second press |
| `PATCH /session/{sessionID}` | used | Title, archived, permissions. Never `metadata`: free JSON has no form |
| `POST /session/{sessionID}/fork` | used |  |
| `POST /x/session/{sessionID}/side` | used |  |
| `GET /x/session/{sessionID}/side` | used |  |
| `GET /x/session/{sessionID}/side/metadata` | used | Tells a side session from a copy |
| `POST /session/{sessionID}/agent` | used |  |
| `POST /session/{sessionID}/model` | used | With its variant |
| `POST /session/{sessionID}/move` | used | `delivery` is not sent; the default of the server applies |
| `POST /session/{sessionID}/revert/stage` | used |  |
| `DELETE /session/{sessionID}/revert` | used |  |
| `POST /session/{sessionID}/revert/commit` | used | Second press |
| `POST /session/{sessionID}/view` | used |  |
| `GET /x/session/{sessionID}/export` | used | Not redacted, up to 16 MiB |
| `POST /x/session/import` | used | From a `.json` file in the folder of a session, up to 8 MiB. `409` when the session is already there |
| `GET /x/session/stats` | used | Last 30 days or everything |
| `PUT /session/{sessionID}/environment` | used | Replaces all variables. The server never tells them back. Needs "Allow changes" and an encrypted way |

### Conversation

| Operation | State | Note |
| --- | --- | --- |
| `POST /session/{sessionID}/prompt` | used | Files, mentioned agents and skills, delivery |
| `POST /session/{sessionID}/command` | used | Text, files, delivery |
| `POST /x/session/{sessionID}/skill` | used |  |
| `POST /session/{sessionID}/shell` | used | Needs "Allow terminal and shell" |
| `POST /session/{sessionID}/compact` | used |  |
| `POST /session/{sessionID}/interrupt` | used | Stop, and `resume=true` to stop the step and go on with what waits |
| `POST /session/{sessionID}/background` | used |  |
| `GET /session/{sessionID}/message` | used | Pages of 50 |
| `GET /session/{sessionID}/message/{messageID}` | used | Exact input, full output, pictures |
| `GET /session/{sessionID}/inbox` | used | Also delivery, files and kinds that nobody typed |
| `DELETE /session/{sessionID}/inbox/{inboxID}` | used |  |
| `PATCH /session/{sessionID}/inbox/{inboxID}` | used | Now, or at the end of the turn again |
| `GET /session/{sessionID}/diff` | used |  |
| `GET /x/session/{sessionID}/context/usage` | used |  |
| `GET /x/session/{sessionID}/context/raw` | used | What the model sees, as figures and text. Long text is cut and says so |
| `GET /session/{sessionID}/context` | not needed | The transcript is read from `/message` |
| `GET /x/session/{sessionID}/instructions/entries` | used |  |
| `PUT /x/session/{sessionID}/instructions/entries/{key}` | used |  |
| `DELETE /x/session/{sessionID}/instructions/entries/{key}` | used | Second press |
| `GET /x/session/{sessionID}/log` | not needed | After a gap the session is read again |
| `POST /session/{sessionID}/synthetic` | not needed | For integrations, not for a person |
| `POST /x/session/{sessionID}/wait` | not needed | The events say it |
| `POST /session/{sessionID}/generate` | not needed | Costs tokens and does less than a question beside the session |
| `GET /x/session/{sessionID}/asset` | left out | `503` until the flag `session_asset` is on; nothing could be tested |

### Approvals and forms

| Operation | State | Note |
| --- | --- | --- |
| `GET /session/{sessionID}/permission` | used |  |
| `POST /session/{sessionID}/permission` | not needed | For a client that asks, not for a person |
| `GET /session/{sessionID}/permission/{requestID}` | not needed | The list has it |
| `POST /session/{sessionID}/permission/{requestID}/reply` | used | Once, always, no, and no with a reason |
| `GET /permission/request` | used | For every folder in which the server works |
| `GET /permission/saved` | used |  |
| `PATCH /permission/saved/{id}` | used |  |
| `DELETE /permission/saved/{id}` | used | Second press |
| `GET /form` | used | For every folder, with those of `global` |
| `GET /session/{sessionID}/form` | used |  |
| `POST /session/{sessionID}/form` | not needed | Made by tools |
| `GET /session/{sessionID}/form/{formID}` | not needed | The list has it |
| `DELETE /session/{sessionID}/form/{formID}` | used | Dismiss |
| `POST /session/{sessionID}/form/{formID}/reply` | used | With the folder for `global` |

### Models, agents, generation, voice

| Operation | State | Note |
| --- | --- | --- |
| `GET /model` | used |  |
| `GET /model/default` | used | Names what "usual" means |
| `GET /agent` | used |  |
| `GET /agent/{agentID}` | not needed | The list has it |
| `POST /x/generate/text` | not needed | A session does it |
| `POST /x/generate` | not needed | A session does it |
| `POST /x/generate/decisions` | not needed | For programs |
| `POST /x/generate/image` | used | Source screen; the first picture is kept in the store of the server. Not tried with a real model |
| `POST /x/generate/speech` | left out | Needs sound out of Java, which has no op yet (M4) |
| `POST /x/generate/transcription` | left out | Needs the microphone, its permission and an op (M4) |
| `POST /x/generate/video` | left out | Costs money, could not be tried, and the app cannot show a video |
| `GET /x/generate/video/{id}` | left out | The same |
| `GET /x/voice/models` | left out | Realtime voice is M7 |
| `POST /x/voice/session` | left out | The same. WebRTC would need a library (I-13) |

### Providers, sign-in, credentials

| Operation | State | Note |
| --- | --- | --- |
| `GET /provider` | not needed | The answer can hold keys. `/api/integration` and `/api/model` have the rest |
| `GET /provider/{providerID}` | not needed | The same |
| `GET /integration` | used |  |
| `GET /integration/{integrationID}` | used |  |
| `POST /x/integration/wellknown` | used |  |
| `POST /integration/{integrationID}/connect/key` | used | Only on an encrypted way |
| `POST /integration/{integrationID}/connect/external` | used |  |
| `POST /integration/{integrationID}/connect/oauth` | used |  |
| `GET /integration/{integrationID}/connect/oauth/{attemptID}` | used | Every 2 seconds, only while its screen is open |
| `DELETE /integration/{integrationID}/connect/oauth/{attemptID}` | used | When the screen is left |
| `POST /integration/{integrationID}/connect/oauth/{attemptID}/complete` | used | Only on an encrypted way |
| `POST /integration/{integrationID}/connect/command` | used |  |
| `GET /integration/{integrationID}/connect/command/{attemptID}` | used |  |
| `DELETE /integration/{integrationID}/connect/command/{attemptID}` | used |  |
| `GET /credential` | not needed | The answer is every secret. Never called (I-9) |
| `POST /credential` | not needed | `connect/key` does it and checks the key |
| `PATCH /credential/{credentialID}` | used | Rename an account |
| `DELETE /credential/{credentialID}` | used | Second press |
| `POST /credential/{credentialID}/activate` | used |  |

### MCP, plugins, skills, commands

| Operation | State | Note |
| --- | --- | --- |
| `GET /mcp` | used |  |
| `PUT /x/mcp/{server}` | used | Needs "Allow changes" and a second press. Gone when the server starts again |
| `DELETE /x/mcp/{server}` | used | The same. One of the configuration comes back when the server starts again |
| `POST /x/mcp/{server}/connect` | used |  |
| `POST /x/mcp/{server}/disconnect` | used |  |
| `GET /mcp/resource` | used | Names and addresses |
| `POST /x/mcp/{server}/app/resource` | left out | HTML (I-1) |
| `POST /x/mcp/{server}/app/call` | left out | Only for calls out of that HTML |
| `POST /x/client-mcp/token` | not needed | For browsers |
| `GET /x/client-mcp` | left out | The phone as a tool of the agent. The owner left it out |
| `GET /plugin` | used |  |
| `GET /plugin/gui` | left out | HTML and JavaScript (I-1, I-2) |
| `GET /x/plugin/{pluginID}/gui/bundle` | left out | The same. Not in the released 2.7.0 |
| `POST /plugin/check` | used |  |
| `POST /plugin/update` | used | Needs "Allow changes" and a second press |
| `POST /rpc/{rpcID}/{method}` | left out | Calls of any form without a schema. The owner left it out |
| `GET /skill` | used | With the text of the skill |
| `GET /x/skill/{skillID}/file/*` | left out | The server does not tell which files a skill has, so there is nothing to choose from |
| `GET /command` | used |  |

### Files, git, projects

| Operation | State | Note |
| --- | --- | --- |
| `GET /fs/list` | used | Also before a new file is written |
| `GET /fs/find` | used | First 100 |
| `GET /fs/read/*` | used | 1 MB as text, 8 MB as a picture or to save |
| `POST /x/fs/write` | used | Needs "Allow changes" and a second press. UTF-8 up to 64 KiB, read again right before it is written |
| `POST /x/fs/watch` | not needed | A file is read when it is opened, and again before it is written |
| `DELETE /x/fs/watch` | not needed | The same |
| `GET /vcs` | used |  |
| `GET /vcs/base` | used |  |
| `GET /vcs/diff` | used |  |
| `GET /vcs/status` | not needed | The diff has the same files |
| `GET /vcs/branch` | used | For a new worktree |
| `POST /vcs/init` | used | Needs "Allow changes" and a second press. `409` when there already is a repository |
| `GET /worktree` | used |  |
| `POST /worktree` | used | Needs "Allow changes" and a second press. The setup script of the project may run |
| `DELETE /worktree` | used | The same. `force` only after the server has said why it refused |
| `POST /worktree/refresh` | used | Before each list, so that folders made by hand are there |
| `GET /project` | used |  |
| `PATCH /project/{projectID}` | used | Name and start command. Needs "Allow changes". Icons are not changed |
| `GET /reference` | used |  |

### Automations and jobs

| Operation | State | Note |
| --- | --- | --- |
| `GET /x/automation` | used |  |
| `POST /x/automation` | used | Needs "Allow changes", and for a shell command also "Allow terminal and shell". The server takes no event triggers over HTTP |
| `GET /x/automation/{automationID}` | not needed | The list has it |
| `PATCH /x/automation/{automationID}` | used | As for a new one |
| `DELETE /x/automation/{automationID}` | used | Second press |
| `POST /x/automation/{automationID}/pause` | used |  |
| `POST /x/automation/{automationID}/resume` | used |  |
| `POST /x/automation/{automationID}/run` | used | A shell command needs "Allow terminal and shell" |
| `GET /x/job` | used |  |
| `POST /x/job/{id}/cancel` | used |  |

### Terminal and shell

| Operation | State | Note |
| --- | --- | --- |
| `GET /x/session/{sessionID}/terminal` | used |  |
| `POST /x/session/{sessionID}/terminal` | used | The shell of the computer, in the folder of the session |
| `GET /x/session/{sessionID}/terminal/read` | not needed | The snapshot has it |
| `GET /x/persistent-pty/{ptyID}` | not needed | The list has it |
| `PUT /x/persistent-pty/{ptyID}` | used | Size, only by its form and a second press |
| `DELETE /x/persistent-pty/{ptyID}` | used | Second press |
| `GET /x/persistent-pty/{ptyID}/snapshot` | used | Text without colour |
| `GET /x/persistent-pty/{ptyID}/connect` | used |  |
| `POST /x/persistent-pty/{ptyID}/connect-token` | not needed | For browsers |
| `POST /x/persistent-pty/shutdown` | not needed | Ends every terminal of the computer |
| `POST /x/persistent-pty/handoff` | not needed | For an upgrade of the server |
| `GET /pty` | used | Listed among what runs |
| `POST /pty` | left out | Without a picture it would be a terminal nobody can see |
| `GET /pty/{ptyID}` | used |  |
| `PUT /pty/{ptyID}` | left out | As for a new one |
| `DELETE /pty/{ptyID}` | used | Second press |
| `GET /pty/{ptyID}/connect` | left out | Raw bytes. They need a terminal emulator in Blood |
| `POST /pty/{ptyID}/connect-token` | not needed | For browsers |
| `GET /shell` | used |  |
| `POST /shell` | not needed | The shell of the session does it |
| `GET /shell/{id}` | not needed | The list has it |
| `DELETE /shell/{id}` | used | Second press |
| `GET /shell/{id}/output` | used | Also while a step runs |

### Media, blobs, artifacts, browser

| Operation | State | Note |
| --- | --- | --- |
| `GET /x/media/{hash}` | left out | Works only when a setting of the server and a flag of the client are both on; then every message has another form |
| `GET /x/blob` | used | First 100 |
| `POST /x/blob` | used | Only for a picture that was made from the phone |
| `GET /x/blob/{blobID}` | used |  |
| `PATCH /x/blob/{blobID}` | used |  |
| `DELETE /x/blob/{blobID}` | used | Second press |
| `GET /x/blob/{blobID}/content` | used |  |
| `GET /x/artifacts/providers` | not needed | Only for publishing |
| `GET /x/artifacts` | used | Absent while the server answers `403` |
| `POST /x/artifacts` | left out | Agents publish; a phone has no page to publish |
| `GET /x/artifacts/{artifactID}` | not needed | The list has it |
| `PATCH /x/artifacts/{artifactID}` | used | Title |
| `DELETE /x/artifacts/{artifactID}` | used | Second press |
| `GET /x/artifacts/{artifactID}/view/*` | left out | HTML (I-1). A published address opens in the browser |
| `POST /x/browser/tunnel/token` | left out | For a browser inside the app (I-1). Not in the released 2.7.0 |
| `POST /x/browser/tunnel/grant` | left out | The same |
| `GET /x/browser/tunnel` | left out | The same |
| `GET /websearch/provider` | used |  |
| `POST /websearch` | used |  |

### Machines and spaces

| Operation | State | Note |
| --- | --- | --- |
| `GET /x/machine/link` | left out | `403` until `experimental.machines` is on. The owner left machines out |
| `GET /x/machine` | left out | The same |
| `POST /x/machine` | left out | The same |
| `DELETE /x/machine/{name}` | left out | The same |
| `POST /x/machine/{name}/update` | left out | The same |
| `POST /x/machine/file/ticket` | not needed | For browsers |
| `GET /x/machine/file/read` | left out | As the other machines |
| `GET /x/machine/file/list` | left out | The same |
| `POST /x/space/write` | left out | Values that clients of the vendor share, in no documented form. The owner left spaces out |
| `POST /x/space/sync` | left out | The same |
| `POST /x/space/subscribe` | left out | The same |
| `POST /x/space/unsubscribe` | left out | The same |
| `POST /x/space/reset` | left out | The same |

### Push

| Operation | State | Note |
| --- | --- | --- |
| `GET /x/push` | blocked | All nine wait for the UnifiedPush receiver in M4 (D-114). The exact interface is in ADAPTERS §5.4 |
| `PUT /x/push/device/{deviceID}` | blocked | `400` without an `https` address |
| `DELETE /x/push/device/{deviceID}` | blocked |  |
| `PATCH /x/push/device/{deviceID}` | blocked |  |
| `PUT /x/push/device/{deviceID}/session/{sessionID}` | blocked |  |
| `DELETE /x/push/device/{deviceID}/session/{sessionID}` | blocked |  |
| `PUT /x/push/session/{sessionID}` | blocked |  |
| `DELETE /x/push/session/{sessionID}` | blocked |  |
| `PUT /x/push/settings` | blocked |  |

### Usage and configuration

| Operation | State | Note |
| --- | --- | --- |
| `GET /x/usage/limits` | used | Times in the zone of the phone |
| `GET /config` | not needed | Can hold keys. Never read |
| `GET /config/shell` | used |  |
| `PATCH /x/config` | used | Two named settings: the shell, and the model of an agent. Needs "Allow changes" |

## Limits worth knowing

- Every request opens its own connection.
- A wrong password and an expired one look the same (`401`), so both say that the sign-in is no longer valid.
- A lost connection is tried again after 1 s, then after twice as long up to 60 s, a little earlier at random. The return of the network or of the app ends the wait.
- Sessions of subagents and questions beside a session are hidden from the list; their approvals show in the session above them.
- The server never sends a table as such. A table inside an answer is Markdown.
- A subagent that starts in the background is shown as running until its session is known.
- The bytes of a picture are read with its whole message. `/media/{hash}` gives one part only when a setting of the server and a flag of the client are on, and then every message has another form.
- A terminal joins at the size it has. A program that needs another size looks wrong until the user changes the size by its form.
- A picture is PNG, JPEG, WebP or GIF, up to 8 MiB and 40 million pixels, and is shown with at most 786,432 pixels. Of an animated one the first picture is shown. An SVG stays a card; it can be saved. Small print in a large screenshot can be hard to read; it cannot be zoomed.
- At most four full outputs stay in memory. Another one is read again.
- "Run now" says only whether the server took it. The session that comes of it appears in the list like any other.
- A saved session is the server's own export with everything in it. Above 16 MiB the app says that it is too large. Above 25 MiB the answer is not read to its end, and the screen says that the source could not do it.
- No alert reaches a closed app. The server wants an HTTPS address that takes its sealed message. That needs a UnifiedPush distributor of the owner (planned for M4, D-114), a push receiver and the permission to notify; none of them is in the app.
- Paths under `/api/experimental/` may change without notice.
- An `http` address other than the phone itself gets no key, no header and no variable (D-51). For keys the server needs an `https` address or an SSH forward to the phone.
- An MCP server that was added is gone when the server starts again. `/api/experimental/mcp` changes what runs, not the configuration.
- A file is compared right before it is written, but the server cannot be told to write only then. Whoever writes in that moment is overwritten. A file that is itself a link out of the folder is not seen; one below a linked folder is.
- The keyboard of the phone may correct what is typed. Fields for a computer ask it not to; some keyboards do so all the same.
- Mentions of a draft are only text after the app was started again.
- Of several generated pictures the first is kept.
- Long tables of figures show their first 60 lines.
- The words of a refusal are those of the server. They are not translated.
