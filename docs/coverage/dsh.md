# DeepSeek Harness coverage

Inventory for D-24. Read from the source of 0.4.1-alpha.1 (`c66d095128`) and the installed package of 0.3.0-rc.1, and checked against isolated servers of both versions with a scripted model on 2026-12-31. The owner's own server was not touched.

**Not accepted yet.** The completeness audit of the same day and what followed from it are D-53 to D-62. What was added then was run live against an isolated 0.3.0-rc.1 only; for 0.4 it follows the types of the package and the recordings, because no installed 0.4 was left to run. Rows say *Live 0.3* for it. None of it was seen on a phone.

Every Live word below comes from a host build of the app's own runner and adapter, except that the pairing sign-in was also run once on the phone against an isolated 0.3.0-rc.1 server (code approved on the server, source Connected, C-49). The screens are the shared ones.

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
| C-3 | `$events`, `$events/result`, `userQuestions/*` | Live: allow once, refuse, questions with choices and own words. Recorded: both. Tests: own words beside a choice, the time that is left, keeping a question open, an answer after the limit. The server has one scope, so "always" is not offered. An approval whose input is not known cannot be allowed. Who answered elsewhere is never claimed | Yes | phone |
| C-4 | `session/prompt`, `/updateQueue`, `/cancel`, `/resumeQueue` (0.4) | Live: send, queue, steer, take back, send now, stop. The same `requestId` twice starts one turn | Yes | phone |
| C-5 | Reasoning and the task list in the log | Live: reasoning as a step. Tests: the task list | Yes | phone |
| C-5 | `goals/create`, `/edit`, `/pause`, `/resume`, `/clear`, plan mode | Live 0.3: set, change, pause, resume, end. The goal, its rounds and whether the session only plans stand in the session, also when another client changed them | Yes | phone |
| C-6 | `session/create`, `/rename`, `/fork`, `workspace/archiveSession`, `/unarchiveSession`, `api/session.export` | Live: create, rename, archive and back, copy from a prompt, save as a file. G01: missing-workspace creation keeps the exact native preset, model and restricted rights; a created session is withheld from readiness and first prompt until `session/projections` verifies them; refusal, partial failure, lost acknowledgement and retry stay unready without duplicate creation. G01-R2: bounded creation/recovery records persist through existing `meta` and vault infrastructure, are reconciled after adapter/app restart against authoritative native state, reject conflicting or silently reallocated operation ids, keep only bounded completed receipts, expose explicit recovery/dismiss actions, and never resurrect removed or archived sessions. No path deletes, reverts or moves a session | Yes | phone; import **computer** |
| C-6 | `workspace/pinSession`, `/unpinSession`, `/create`, `/rename`, `/delete`, `/insertBefore`, `/archiveAllSessions`, `directoryPicker/list`, `/createDirectory` | Live 0.3: pin, add a folder by walking through the computer, name, order, take off the list. Not done: `insertSessionBefore`, because the Hub sorts by need and time (D-58) | Yes | phone |
| C-7 | `session/searchStream` (0.4), `session/search` (0.3) | Live: 0.4 searches titles and text at the server. 0.3 is asked once; as shipped its index is off, and the app searches the titles it has | Yes | phone |
| C-8 | `fileUploads/upload`, parts of a prompt | Live: pictures and files of the phone, up to 2.9 MB together. Tests: files of the computer by path | Yes | phone |
| C-9 | `workspaceFiles/*` | Live: folder, find by name, read text, read a picture, save any file up to 16 MiB. A file is read up to 5000 lines. There is no path for editing | Yes | phone |
| C-10 | `workspaceFiles/changes`, `forgePanel/*`, `worktreeUi/*` (0.4) | The changes of a step are part of C-2. `forgePanel` and `worktreeUi` answer 404 on both servers as shipped, so they are absent (D-55). `workspaceFiles/changes` only says that a file changed and is not followed | No | not offered by the server as shipped |

Text from another session (D-112) uses the prompt and the start of a session above; nothing new is asked of the server. **Not tried** between two real servers.

## Tools and extensions

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-11 | No list of single tools was found among the paths. A preset decides about them | – | No | open, M4: confirm |
| C-12 | `mcpManager/watch`, `/probe`, `/restart`; `connectors/*` | Live 0.3: list, check, start again, what a server offers and its last error. Adding, removing and switching exist only in `connectors/*`, which answers 404 as shipped | Yes | phone; adding a server **computer** |
| C-13 | No path was found | – | No | open, M4: confirm |
| C-15 | Panels of plugins | Not done. They are programs for a browser (I-1, I-2) | No | open, M4: name them, then **computer** |
| C-16 | `pluginManager/*` | Live 0.3: list, look at a package, install, versions, update, switch, remove. All behind D-50, installing after a warning of its own. What carries the connection has no act (D-56) | Yes | phone |
| C-17 | `llm/listProviders`, `credentials/describe`, `/set`, `/unset`, `connectorAccounts/*` | Live 0.3: whether a key is set and where it is from, set, replace, remove. Never the key itself. `connectorAccounts` is empty as shipped and has no view | Yes | phone; accounts of connectors not offered as shipped |
| C-18 | `skills/list` | Live 0.3: list, description, and asking for one with `/name` in a message. No path reads the file of a skill | Yes | phone |
| C-19 | `commands/list`, `commands/execute` | Live: list, run, and an unknown name is reported. What a command says stands in the transcript | Yes | phone |
| C-20 | No path for hooks was found | – | No | open, M4: confirm |
| C-21 | No path of its own | Files of the folder can be read (C-9) | No | open, M6 |
| C-22 | `permissionPresets/catalog`, `/set`, `/permission` | Live 0.3: what holds now, and choosing another. More rights take a second press that names the effect, also when typed (D-53) | Yes | phone |
| C-23 | `pluginMarket/*` | 404 on both servers as shipped (D-55) | No | not offered by the server as shipped |

## Agents and automation

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-24 | `subagents/*`, sessions with a parent | Live: as a block with its state, its transcript, a prompt to it, stop, its model. Its approvals show in the session above it. Recorded: 0.3 | Yes | phone |
| C-24 | `agentTeams/setEnabled` | Not done. The server says that it exists, and not what a team is or which one a session has | No | open, M5 |
| C-25 | `agentPresets/list`, `/select`, `/read`, `/composed` | Live: list and choose. A preset can be chosen only before the first prompt. Not done: reading the text of one | Yes | phone; reading and editing open, M5 |
| C-26 | `job/list`, `job/kill`, `job/follow` | Live 0.3: list, stop, and what a job wrote, its last 64 KiB, read again on a press | Yes | phone |
| C-29 | `schedule/*` | Live 0.3: list, details, create, change, pause, resume, run now, remove, tidy up, history. A schedule changed meanwhile is not overwritten (D-59) | Yes | phone |

## Computer, voice

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-32 | `terminal/*` | Live: list, new, watch, type, end. Live 0.3: name and size. Drawn from its codes as text without colours. Not done: colours and cursor, `handBack`, `shells`, `environment`, `watch` | Yes, after the opt-in of D-47 | phone; colours and cursor open, M6 |
| C-33, C-35 | `frameForwarding/*`, `appCast/*` | 404 on both servers as shipped (D-55) | No | not offered by the server as shipped |
| C-34 | `cuaAccess/*` | 404 on both servers as shipped (D-55) | No | not offered by the server as shipped |
| C-36 | No list of previews was found | – | No | open, M6: confirm |
| C-38 | `readAloud/*` | 404 on both servers as shipped (D-55) | No | not offered by the server as shipped |
| C-39 | `speech/*` | 404 on both servers as shipped (D-55). It would write down a recording; no live conversation was found | No | not offered by the server as shipped |

## Settings, accounts and reach

| Row | Server | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-40 | `models/catalog`, `session/selectModel`, `agentPresets/select`, `session/projections` | Live: list and choose, with each effort as a choice of its own. G01: requested, accepted, normalized, effective and refused selection states are distinct; `session/projections` readback confirms effective session model/preset, and `models/catalog` reports the current default without claiming durable default persistence. G01-R2: selection facts are correlated by source, session, kind, operation id and connection generation; agent-only readback never emits model/default facts; projection `next` is authoritative and historical `lastUsed` is kept separate; missing, malformed, normalized-effort and provider/model substitution outcomes remain explicit and restricted permissions must match exactly. Both session model changes and create-with-model disclose the harness-default side effect and require an additional explicit confirmation; no broad `settings/*` read | Yes | phone |
| C-41 | `llm/listConfigurableProviders`, `credentials/*` | Live 0.3: see C-17. A key goes only over https or to this phone itself (D-57) | Yes | phone |
| C-42 | `account/getState`, `/getBalance`, `/signOut` | Live 0.3: signed out. Tests: name, balance, signing out. Signing in returns to a loopback address of the computer | Yes | phone; signing in **computer** |
| C-43 | `session/projections`, the command `/compact` | Live. Recorded. Live 0.3: tokens and context. DSH knows no price, so none is shown | Yes | phone |
| C-44 | The page of the server, `settings/*` | Live: version. `settings/describe` returns every setting at once, also those that may hold keys, so it is never read (D-60, D-117) | Yes. Version in Source | phone; settings **computer** |
| C-46 | `accountNotifications/*` are messages of the vendor, not alerts for a phone | Off. The server sends no push | No | open: Link mode, or the gateway's watcher, M4–M5 |
| C-48 | One address with any path before it, and others beside it | Live 0.3: a second address by its own sign-in link; a wrong token and another server are refused. Tests: a path, taking over, a stranger at the old address (D-61) | Yes | phone |
| C-49 | `pairing/*`, `?token=`, `?login=qr`, `deviceHub/list`, `/requestLogout`, `remoteConnection/*` | Live: pairing with yes and no, token, link. Live 0.3: the list of devices, signing one out, letting another one in. Tests: the QR ticket, because a server on a loopback address refuses to make one | Yes | phone |
| C-51 | Unknown parts of the log | Tests: shown as `Unknown` with their name | Yes | phone for messages |
| C-51 | `messageFeedback/*`, `sessionFeedback/*`, `actionCards/act`, `officeKit/*`, `settings/openSettingsDocument`, `desktopFiles/*` | Feedback goes to the vendor and the server does not say what goes with it, so it is left out (Q-6). A card needs the parts of a plugin. The others open or draw something on the desktop | No | not on the phone; the desktop ones **computer** |
| C-51 | `liveshareShares/*`, `officePreview/*` | 404 on both servers as shipped (D-55) | No | not offered by the server as shipped |

C-45 does not apply. C-14, C-27, C-28, C-30 and C-31 belong to the gateway, C-37, C-47 and C-50 to the phone.

## Every path, by group

The two servers export 349 paths together. "404" was measured on 2026-12-31 on servers as shipped; a plugin could add them.

| Group | Status |
| --- | --- |
| `session/*` | Used: list, create, rename, fork, prompt, cancel, updateQueue, resumeQueue, selectModel, projections, search, searchStream, follow, events, attachment. Trying a failed turn again is an empty prompt, compacting is a command, and saving one is `api/session.export`. Not needed: `control`, `observe*`, `page`, `state`, `wait`, which `follow` and `events` replace |
| `workspace/*` | Used: follow, create, rename, delete, order, pin, archive one and all. Not done: `insertSessionBefore` (no effect in the Hub), `updateEnvironment` and `checkResources` (0.4, not run) |
| `workspaceFiles/*` | Used: list, search, read, readBytes. Not done: `changes`, `stat` |
| `terminal/*` | Used: list, create, attach, close, rename, and the size through attach. Not done: `handBack`, `shells`, `environment`, `watch` |
| `schedule/*` | Used: catalog, create, edit, run, history, deleteInactive. `list`, `view`, `deliveryLimits` say nothing that the catalog does not |
| `goals/*` | Used: create, edit, pause, resume, clear. `get` is replaced by the projections. Not done: `complete`, because the agent decides it |
| `permissionPresets/*`, `userQuestions/*`, `credentials/*`, `job/*`, `commands/*`, `skills/*`, `subagents/*`, `sessionStatus/*` | Used whole |
| `pluginManager/*` | Used: bundles, versions, inspect, install, update, switch, remove. Not done: single parts of a bundle (`setPluginEnabled`), version exemptions, `cancelInstall`, `registries`: exceptions for an expert at the computer |
| `mcpManager/*` | Used: watch, probe, restart |
| `llm/*`, `models/*` | Used: providers, configurable providers, catalog. Not done: `discoverModels`, `initializeDefaultModel` |
| `account/*` | Used: getState, getBalance, signOut. Not possible: signing in. Left out: messages of the vendor (Q-6) |
| `deviceHub/*`, `remoteConnection/*`, `remoteAccess/*` | Used: list, requestLogout, create, pairingRequests, decidePairing. Not done: `presence` and `follow` (would run while nobody looks), `loginUrl`, `status`, `cancel` |
| `directoryPicker/*` | Used: list, createDirectory. `pick` opens a window on the desktop |
| `agentPresets/*` | Used: list, select. Not done: `read`, `composed` |
| `settings/*` | Used: `mutate`, only to name the key of a provider after it was set. Never read (D-60) |
| `connectorAccounts/*`, `pluginRecommendations/*`, `web/listProviders`, `toolResults/watch`, `sessionReferenceResolver/*`, `fileReferences/*` | Answer, and are not used: empty as shipped, or an aid for typing; a file of the computer is attached by its path instead (C-8) |
| `agentTeams/*`, `actionCards/*`, `messageFeedback/*`, `sessionFeedback/*` | Answer, and are not used: see C-24 and C-51 |
| `dynamicCordisRunner/*`, `pluginEvents/*`, `officeKit/*`, `desktopFiles/*`, `productAnalytics/*`, `accountNotifications/*`, `pluginInventory/*`, `pluginRegistryProbe/*`, `deepseekChatImport/*` | Not for a phone: parts of the browser page, windows of the desktop, measurements and messages of the vendor |
| `forgePanel/*`, `worktreeUi/*`, `connectors/*`, `pluginMarket/*`, `readAloud/*`, `speech/*`, `liveshareShares/*`, `officePreview/*`, `cuaAccess/*`, `appCast/*`, `frameForwarding/*`, `execHostOption/*`, `sessionAutoResume/*`, `cotTranslation/*` | 404 on the shipped servers that have them in their types. Absent on the phone |

## Limits worth knowing

- Versions 0.3 and 0.4 are accepted. Another one is refused with both versions shown, before a credential is kept.
- A cookie lasts 30 days and is not renewed. Afterwards the user signs in again.
- Pairing needs somebody at the computer, or a client that is signed in, to say yes within 5 minutes. A server that does not pair asks for its token instead.
- A gateway in front of the server that has its own sign-in page is not supported and is reported as another server.
- One message of the socket holds at most 1 MiB. A session that begins with more is read page by page and not word by word.
- A prompt whose answer got lost is sent once more with the same `requestId`, which the server recognises. If that fails too, the app says that it does not know.
- An older page of a search or of the archive is not asked for: the title search shows what the index holds, and archived sessions are found in the archive.
- A file or an export above 16 MiB is stopped and called too large.
- Nothing tells the user before the 30 days of a sign-in are over.
- An additional address needs its own sign-in link and a session that both sides know. Signing in again keeps only that address.
- When the phone signed in with a token, the server does not say which device it is, so the list offers to sign out every one.
- After a stop the waiting prompts stay. With 0.4 "send now" starts them; with 0.3 the next prompt does.
- Choosing a preset also makes it the choice for new sessions, which is what the server does.
- `session/selectModel` records the session model and starts a background default save; a catalog default matching the choice is reported as the current reported default, while durable default persistence remains unknown because the server does not acknowledge the background write. Model changes and creation with a model therefore ask once more."

- With the preset `ptc` of 0.4 nearly all tools are called by code. Their approvals show the input of the inner call.
- A list of items with a part that failed says so instead of looking complete.
- "Run now" says only whether the server took it.
