# DeepSeek Harness coverage

Inventory for D-24. Read from the source of 0.4.1-alpha.1 (`c66d095128`) and the installed package of 0.3.0-rc.1, and checked against isolated servers of both versions with a scripted model on 2026-12-31. The owner's own server was not touched.

**Not accepted yet.** Every Live word below comes from a host build of the app's own runner and adapter, except that the pairing sign-in was also run once on the phone against an isolated 0.3.0-rc.1 server (code approved on the server, source Connected, C-49). The screens are the shared ones; none was changed for this harness except the second way to sign in.

- **Adapter** says what `core/adapter/dsh/` and the shared state do. Three words say how it was checked:
  - *Live*: it worked against both running servers, unless a version is named.
  - *Recorded*: the adapter replays real traffic (`fixtures/dsh/`).
  - *Tests*: unit tests with hand-written answers only.
- **Screen** says whether a control for it exists today.
- **Outcome** is one of D-24, or *open* with the milestone of ECOSYSTEM §7.

## Conversation and work

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-1 | `session/list`, `workspace/follow`, `sessionStatus/follow`, `session/follow`, `session/events` | Live: list, snapshot, streaming, joining in the middle of an answer, a new connection. Recorded: the same. Tests: older pages, and a session whose start is too large for one message of the socket | Yes | phone; older pages to be seen live, M2 |
| C-2 | Tool calls and results in the log | Live: steps, nested calls of `run_code`, the change of a file, pictures, the full result on request. Recorded: steps, results | Yes | phone |
| C-3 | `$events`, `$events/result` | Live: allow once, refuse, questions with choices and own words. Recorded: both. The server has one scope, so "always" is not offered. An approval whose input is not known cannot be allowed | Yes. Own words beside given choices cannot be typed yet | phone; own words open, M4 |
| C-4 | `session/prompt`, `/updateQueue`, `/cancel`, `/resumeQueue` (0.4) | Live: send, queue, steer, take back, send now, stop. The same `requestId` twice starts one turn | Yes | phone |
| C-5 | Reasoning and the task list in the log | Live: reasoning as a step. Tests: the task list | Yes | phone |
| C-5 | `goals/*` | Not done | No | open, M4 |
| C-6 | `session/create`, `/rename`, `/fork`, `workspace/archiveSession`, `/unarchiveSession`, `api/session.export` | Live: create, rename, archive and back, copy from a prompt, save as a file. No path deletes, reverts or moves a session | Yes | phone; import **computer** |
| C-6 | `workspace/pinSession`, `/rename`, `/delete`, `/insertBefore` | Not done | No | open, M4 |
| C-7 | `session/searchStream` (0.4), `session/search` (0.3) | Live: 0.4 searches titles and text at the server; with 0.3 the app searches the titles it has | Yes | phone; text search with 0.3 open, M2 |
| C-8 | `fileUploads/upload`, parts of a prompt | Live: pictures and files of the phone, up to 2.9 MB together. Tests: files of the computer by path | Yes | phone |
| C-9 | `workspaceFiles/*` | Live: folder, find by name, read text, read a picture. A file is read up to 5000 lines. There is no path for editing | Yes | phone |
| C-10 | `workspaceFiles/changes`, `forgePanel/*`, `worktreeUi/*` (0.4) | Not done. The changes of a step are part of C-2. `forgePanel/localDiff` answered 404 on both servers as they come | No | open, M4: changes, worktrees and pull requests |

## Tools and extensions

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-11 | No list of single tools was found among the paths. A preset decides about them | – | No | open, M4: confirm |
| C-12 | `mcpManager/watch`, `/restart`; `connectors/*` | Live: the list, which was empty. Tests: state and last error. A switch exists only in `connectors/*`, which neither server exports as it comes | Yes. List and details | phone for the state; switch and restart open, M6 |
| C-13 | No path was found | – | No | open, M4: confirm |
| C-15 | Panels of plugins | Not done. They are programs for a browser (I-1, I-2) | No | open, M4: name them, then **computer** |
| C-16 | `pluginManager/*` | Live: list with version and parts. Switching, installing and removing stay on the **computer**: the connection of the phone is itself made of plugins, and an installation runs new code | Yes. List and details | phone; managing computer |
| C-17 | `llm/listProviders`, `credentials/*`, `connectorAccounts/*` | Live: providers and their state, no key. The other two are never read | Yes. Providers | phone; sign-in computer, M6 |
| C-18 | `skills/list` | Live: list and description. Only the text of the list; no path reads the file of a skill | Yes. List and details. A skill cannot be run by itself | phone; run open, M4 |
| C-19 | `commands/list`, `commands/execute` | Live: list, run, and an unknown name is reported. What a command says stands in the transcript | Yes | phone |
| C-20 | No path for hooks was found | – | No | open, M4: confirm |
| C-21 | No path of its own | Files of the folder can be read (C-9) | No | open, M6 |
| C-22 | `permissionPresets/catalog`, `/set` | Not done | No | open, M4 |
| C-23 | `pluginMarket/*` | Not done | No | open, M6 |

## Agents and automation

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-24 | `subagents/*`, sessions with a parent | Live: as a block with its state, its transcript, a prompt to it, stop, its model. Its approvals show in the session above it. Recorded: 0.3 | Yes | phone |
| C-24 | `agentTeams/*` | Not done | No | open, M5 |
| C-25 | `agentPresets/list`, `/select` | Live: list and choose. A preset can be chosen only before the first prompt | Yes | phone; editing open, M5 |
| C-26 | `job/list`, `job/kill`, `job/follow` | Live: list and stop. The output is not read | Yes | phone; output open, M5 |
| C-29 | `schedule/*` | Live: list, details, pause, resume, run now. Recorded: 0.3. Not done: create, change, history | Yes | phone; create open, M6 |

## Computer, voice

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-32 | `terminal/*` | Live: list, new, watch, type, end. Drawn from its codes as text, no colours, at the size it has | Yes, after the opt-in of D-47 | phone; colours, cursor, rename and hand back open, M6 |
| C-33, C-35 | `frameForwarding/*`, `appCast/*` | Not done | No | open, M7 |
| C-34 | `cuaAccess/*` | Not done | No | open, M7 |
| C-36 | No list of previews was found | – | No | open, M6: confirm |
| C-38 | `readAloud/*` | Not done | No | open, M4 |
| C-39 | `speech/transcribe` | Not done. It writes down a recording; no live conversation was found | No | open, M4 spike, M7 |

## Settings, accounts and reach

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-40 | `models/catalog`, `session/selectModel` | Live: list and choose, with each effort as a choice of its own | Yes | phone |
| C-41 | `llm/listConfigurableProviders`, `credentials/*` | Never read, because the answers are about keys | No | **computer**; view open, M6 |
| C-42 | `account/*` | Not done | No | open, M4 |
| C-43 | `session/projections`, `/compact` | Live. Recorded | Yes | phone |
| C-44 | The page of the server, `settings/*` | Live: version. The settings are never read, because they can hold keys | Yes. Version in Source | phone; settings open, M6 |
| C-46 | `accountNotifications/*` are messages of the vendor, not alerts for a phone | Off. The server sends no push | No | open: Link mode, or the gateway's watcher, M4–M5 |
| C-48 | One address with any path before it | Live: one address. Tests: a path, moving to another address | Address entry | phone; several addresses open, M4 |
| C-49 | `pairing/*`, `?token=`, `?login=qr` | Live: pairing with yes and no, token, link. Tests: the QR ticket, because a server on a loopback address refuses to make one | Yes | phone; list of devices (`deviceHub/*`) open, M5 |
| C-51 | Unknown parts of the log | Tests: shown as `Unknown` with their name | Yes | phone for messages |
| C-51 | `messageFeedback/*`, `liveshareShares/*`, `officePreview/*`, `settings/openSettingsDocument`, `desktopFiles/*` | Not done | No | open, M8; opening something on the desktop **computer** |

C-45 does not apply. C-14, C-27, C-28, C-30 and C-31 belong to the gateway, C-37, C-47 and C-50 to the phone.

## Limits worth knowing

- Versions 0.3 and 0.4 are accepted. Another one is refused with both versions shown, before a credential is kept.
- A cookie lasts 30 days and is not renewed. Afterwards the user signs in again.
- Pairing needs somebody at the computer, or a client that is signed in, to say yes within 5 minutes. A server that does not pair asks for its token instead.
- A gateway in front of the server that has its own sign-in page is not supported and is reported as another server.
- One message of the socket holds at most 1 MiB. A session that begins with more is read page by page and not word by word.
- A prompt whose answer got lost is sent once more with the same `requestId`, which the server recognises. If that fails too, the app says that it does not know.
- After a stop the waiting prompts stay. With 0.4 "send now" starts them; with 0.3 the next prompt does.
- Choosing a preset also makes it the choice for new sessions, which is what the server does.
- With the preset `ptc` of 0.4 nearly all tools are called by code. Their approvals show the input of the inner call.
- A list of items with a part that failed says so instead of looking complete.
- "Run now" says only whether the server took it.
