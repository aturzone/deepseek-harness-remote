# Pi coverage

Inventory for D-24. Pi (`@earendil-works/pi-coding-agent` 1.12.0, the `earendil-works/pi` / pi-mono harness) has only stdio JSONL and RPC; OpenHub connects through **pi-web** (`@ygncode/pi-web` 0.0.1-beta.64, MIT), read at commit `61e0d01` and run locally on 2027-01-01 (D-147 to D-149). The host-side adapter is `core/adapter/pi/`; its recordings are `fixtures/pi/`; its tests are `core/test/pi_tests.blood`.

**Not accepted yet, and never run on a phone or with a real model turn.** The local pi-web server was built from source, run `--headless` with `PI_WEB_TOKEN` and a temp agent directory, and driven with a fake `pi` executable in the temp workspace (no JavaScript or TypeScript enters the repository). All recorded bodies in `fixtures/pi/` came from that server; host, ids, epoch and token were redacted. Pi's own docs (`json.md`, `rpc-commands.md`, `rpc-extension-ui.md`) and pi-web's Go source were read for the rest.

- **Adapter** says what `core/adapter/pi/` and the shared state do. The words used:
  - *Live*: worked against the local running pi-web server from a host test or capture.
  - *Recorded*: the adapter replays real traffic (`fixtures/pi/`).
  - *Tests*: unit tests with hand-written answers only.
  - *Read*: only read in the pi-web source at `61e0d01`; not run live and not implemented in the adapter.
- **Outcome** is one of D-24: **phone**, **view**, **computer**, **not offered**; a part the source has but this early adapter does not wire yet is **open, M6** as in the other inventories.
- The adapter declares exactly: `history`, `cancel`, `queue`, `create`, `rename`, `models`. No other flag is claimed.

## Conversation and work

| Row | Server (pi-web) | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-1 | `GET /api/session?id=&paginate=1`, `from=&count=`, `GET /events?id=<id>` (`reload`) | Live/Recorded: snapshot, older pages, reload replaces the transcript. Tests: malformed JSON, unknown entries, repeated and coalesced reloads, `run` state. Token-level streaming is **not** offered: `chat-preview` is ignored and answers appear when `reload` reads the saved transcript. No replay exists on the SSE stream, so a reconnect/first open reads again | Yes | phone |
| C-2 | Message entries: `toolCall`, `toolResult`, `bashExecution`, images | Live/Recorded: tool calls become steps (kind by tool name), results become full `Code` blocks with the tool name, thinking is a step, bash is a step plus output. Tests: unknown parts and failed tool results. Images become `Unknown` with their mime; no `media`, no `output` cut reference | Yes (steps and full text); images not shown | phone |
| C-3 | none for approvals/questions | Read: pi-web's RPC worker reads `extension_ui_request` only for `setStatus` and `setWidget` (`internal/rpc/worker.go`), exposes status lines on `/api/worker-status` and `POST /api/extension-status/dismiss`, and never sends `extension_ui_response`. There is no approval/question route | No | not offered by pi-web at `61e0d01` |
| C-4 | `POST /api/chat?id=` (multipart `message`, `sendId`), `POST /api/chat/cancel?id=`, `/api/chat/queue` | Live/Recorded: send multipart (202), stop (`ok/cancelled`), queue add/list/delete and `queue` SSE. Tests: duplicate client id not sent twice, refusal words (`409`/`400`), lost answer not resent. `steer` is not declared (no explicit steer command surface in pi-web; only sending while running has that effect in its web UI) | Yes for send, queue, stop | phone; steer not claimed |
| C-5 | Assistant `thinking` blocks; no task-list API | Live/Recorded: thinking becomes a `Step` of kind `Other` with its first line folded. Tests: reasoning present. There is no structured plan or task-list entry in pi-web | Yes for reasoning | phone for reasoning; plans/tasks not offered |
| C-6 | `POST /api/new-session {path}`, `POST /api/rename-session?id= {name}`, `POST /api/archive`, `/api/fork-session`, `/api/clone-session`, `/api/session/raw` | Live/Recorded: create and rename. Tests: empty path refusal, title rename follow-up. Archive, fork, rewind/checkpoints, delete and export are read in source but **not wired** | Yes for create and rename | phone; archive/fork/rewind/export open, M6 |
| C-7 | `GET /api/sessions?q=` (name, project, model, UUID) | Read: route exists and searches title/name/project/model/UUID, not text; adapter `search` is not claimed | No | open, M6 |
| C-8 | `POST /api/chat` accepts multipart `images`; no general file field | Tests: non-empty uploads are refused as unsupported; prompt is text plus `sendId` only | No | not offered by this adapter; images open, M6 |
| C-9 | `GET /api/project-files`, `/api/files`, `/api/shown-files`, `/api/project-file-actions`; file content read in source | Read only; not wired and no `files`/`edit_files` capability | No | open, M6 |
| C-10 | `GET /api/git/info`, `/api/git/diff`, `/api/diff/reviews`; `/api/scratchpad` | Read only; not wired. Commit/push/merge are not pi-web routes (the agent or shell does them) | No | open, M6 |

## Tools and extensions

| Row | Server (pi-web) | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-11 | no list of built-in tools | – | No | not offered (no route in pi-web) |
| C-12 | `GET/POST /api/mcp-servers` (settings file on the computer) | Read only; not wired; no `items` capability | No | open, M6 |
| C-13 | no route for MCP tools, resources or prompts | – | No | not offered |
| C-14 | none (gateway work) | – | No | not offered by this adapter (gateway M5) |
| C-15 | none; pi-web has web pages, not MCP Apps | – | No | not offered (I-1, I-2) |
| C-16 | Pi extensions/packages are installed with `pi install` on the computer; pi-web has no list/toggle plugin API (commands from extensions appear only through `/api/commands`) | – | No | computer |
| C-17 | none (no connector API) | – | No | not offered |
| C-18 | Skills load in Pi as slash commands and appear through `GET /api/commands?id=` | Read only; not wired; no `skills`/`items` capability | No | open, M6 |
| C-19 | `GET /api/commands?id=` (`commands`, `workerReady`) | Read only; not wired | No | open, M6 |
| C-20 | no hook list or run API | – | No | not offered |
| C-21 | Pi reads `AGENTS.md` and context files on the computer; no API | – | No | computer |
| C-22 | no permission mode or policy route in pi-web; approvals are extension dialogs and are not bridged (C-3) | – | No | not offered through pi-web |
| C-23 | no catalogue route | – | No | not offered |

## Agents and automation

| Row | Server (pi-web) | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-24 | pi-web has swarm routes (`/api/swarm`, `/api/swarm-rules`) and `startedBy`/`lead` fields in the index, but no subagent session relation is mapped and the routes are not verified live | Read: index fields seen; not wired | No | open, M6 |
| C-25 | Pi has no agent preset list in pi-web; thinking levels exist only on worker status and `/api/set-thinking-level` | Read; not wired (see C-40) | No | not offered |
| C-26 | `/api/bash`, `/api/bash/stop`, `/api/worker-status` (`bash`, `bashOnly`, `steering`, `jobLeft`), SSE `bash`/`compaction` events | Read; worker-status was probed live only for `state/model/thinkingLevel`; bash runs are not wired | No | open, M6 |
| C-27 | none (gateway work) | – | No | not offered (gateway M5) |
| C-28 | none for channels; pi-web swarms are not shared channels | – | No | not offered |
| C-29 | `/api/schedules`, `/api/schedule`, `/api/schedule/run`, `/api/schedule/runs` | Read only; not wired | No | open, M6 |
| C-30 | none (gateway work) | – | No | not offered (gateway M5) |
| C-31 | none | – | No | not offered |

## Computer, voice

| Row | Server (pi-web) | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-32 | `/api/terminals` and WebSocket `/api/terminals/socket` | Read only; not wired; no `terminals` capability | No | open, M6 |
| C-33 | no browser control route | – | No | not offered |
| C-34 | no computer-use route | – | No | not offered |
| C-35 | `/page-preview` and `/preview-frame` are web page previews, not remote desktop | Read; not wired | No | not offered (remote desktop); previews open below |
| C-36 | `/api/previews`, `/api/page-preview`, `/page/` | Read only; not wired. Any HTML page would open on the computer/browser, never in the app (I-1) | No | open, M6 |
| C-37 | none in adapter | – | Shared app dictation | phone (shared app, not Pi) |
| C-38 | no Pi source voice | – | Shared Android TTS | phone (Android voice; no source voice) |
| C-39 | no voice route | – | No | not offered |

## Settings and accounts

| Row | Server (pi-web) | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-40 | `GET /api/models` (`models` with `id`, `name`, `provider`, `reasoning`, `thinkingLevelMap`), `POST /api/set-model {provider, modelId}`, `GET /api/session-index`; `POST /api/set-thinking-level {level}` | Live/Recorded: model list and choose. G01: POST acceptance is followed by index readback before the effective model is claimed; refusal never claims effective. G01-R2: each selection requires a fresh index request started after acceptance; older in-flight, malformed, disconnected and cancelled readbacks resolve Unknown instead of settling or leaving the operation accepted. Tests: `provider/model` parse and refusal. Thinking level is live on the server but has no neutral contract field, so it is not mapped | Yes for model | phone for model; thinking/effort open, M6 |
| C-41 | Pi providers are configured on the computer; pi-web lists their models and has `/api/settings` and `/api/default-model` | Read; not wired; no key entry, and keys never go through the adapter | No | computer |
| C-42 | no account/plan/limits route; message `usage` exists in session entries but is not mapped to `Spending` | – | No | not offered |
| C-43 | `/api/compact`; compaction entries and `compaction` SSE events | Read; a saved `compaction` entry becomes a `Notice`, but `compact` and `usage` are not claimed | Partial view | open, M6 for compact/usage |
| C-44 | `GET /api/version` (live), `/api/settings`, `/api/update`, `/api/check-update`, `/api/restart`, `/api/system-usage` | Live/Recorded: version probe and Found. Never reads `/api/settings`. Updates/restarts/usage routes are read only | Version shown in Source | phone for version; settings/update open, M6 |
| C-45 | none (Console CLI is a separate computer setup) | – | No | not offered |

## The phone and its reach

| Row | Server (pi-web) | Adapter | Screen | Outcome |
| --- | --- | --- | --- | --- |
| C-46 | `/api/push/vapid`, `/api/push/subscribe`, `/api/push/unsubscribe` (Web Push for browsers) | Read only; not wired. No closed-app alert is claimed; Link mode is the shared phone path | No | not offered by this adapter |
| C-47 | none in adapter | – | Shared app widgets, share target, shortcuts, lock | phone (shared app) |
| C-48 | Address in, HTTPS/LAN/reverse proxy/SSH/Tailscale on the computer; another address is checked without a credential first (`Greet`) | Tests: candidate addresses and credential rule; Live: one address and token | Address entry | phone |
| C-49 | Single shared `PI_WEB_TOKEN`; no pairing code, device list or transfer route | – | Token form in Connect | not offered (only the token form; no device pairing/list) |
| C-50 | none in adapter | – | Shared app English/Persian | phone (shared app) |
| C-51 | Session entries and parts of unknown kinds | Tests: unknown entry type, unknown part, malformed JSON → `Unknown`/`Protocol("json")`; unknown paths are not called | Yes for transcript | phone for transcript; other unknown surfaces not offered |

Rows C-14, C-27, C-28 and C-30 belong to the gateway (M5/M8), C-37, C-47 and C-50 to the phone itself, and C-3/C-4/C-40 have parts this bridge does not offer as stated above.

## Routes used, read and refused

| Group | Status |
| --- | --- |
| Used live and recorded | `GET /api/version` (with and without token, wrong token), `GET /api/session-index`, `GET /api/session?id=&paginate=1`, `GET /api/session?id=&from=&count=`, `GET /api/chat/queue`, `POST /api/chat/queue`, `DELETE /api/chat/queue`, `POST /api/chat` (multipart; 202 and empty 400), `POST /api/chat/cancel`, `POST /api/new-session`, `POST /api/rename-session`, `GET /api/models`, `POST /api/set-model`, `GET /events?id=__all__`, `GET /events?id=<session>` (SSE events `status-snapshot`, `status-delta`, `session-index`, `reload`, `run`, `chat-preview`, `queue`) |
| Probed live but not used by the adapter | `GET /api/sessions`, `GET /api/worker-status`, `GET /api/commands`, `POST /api/set-thinking-level`, `PATCH /api/chat/queue`, `POST /api/archive` (archive/unarchive/delete), `GET /api/archive`, `GET /api/session/raw` (not called) |
| Read in source only, not called | `/api/bash`, `/api/bash/stop`, `/api/compact`, `/api/fork-session`, `/api/clone-session`, `/api/mcp-servers`, `/api/project-files`, `/api/project-file-actions`, `/api/files`, `/api/shown-files`, `/api/git/*`, `/api/diff/*`, `/api/terminals`, `/api/terminals/socket`, `/api/schedules`, `/api/schedule*`, `/api/system-usage`, `/api/metrics`, `/api/previews`, `/api/page-preview`, `/api/scratchpad`, `/api/settings`, `/api/default-model`, `/api/machines*`, `/api/push/*`, `/api/extension-status/dismiss` |
| Never read | `/api/settings` (may hold keys), `/api/session/raw` (keeps stripped diagnostics), `/api/provider`-like or config files on disk, `/api/debug/pprof/*`, `/api/restart`/`/api/update` (would change the computer), `/m/*` (machines) |

## Limits worth knowing

- No approvals or questions: pi-web as shipped does not bridge Pi's RPC extension dialogs. C-3 is honestly unsupported; a hub needing approvals needs a different host bridge (for example `openhubd` MCP tools on the computer).
- No token streaming: answers appear when the saved session is read after `reload`; a long answer shows at completion, not word by word.
- Session state is only `Working` or `Idle`. pi-web has no unread or needs-you flag; the adapter invents none.
- `steer`, `send_later`, `files`, `output`, `media`, `usage`, `compact`, `archive`, `delete`, `search`, `fork`, `rewind`, `move`, `items`, `agents`, `terminals`, `jobs`, `shell`, `rules`, `instructions`, `limits`, forms and push are not declared. Where pi-web has a route, it is listed above as open M6; where it does not, it is not offered.
- A prompt is not retried after a network failure: pi-web has no server-side idempotency for `sendId`. The phone's client id is remembered locally so the same tap is not sent twice; a definite `4xx` refusal frees the id, an uncertain failure does not resend it.
- Queue items created elsewhere have the stand-in client id `position:<n>` because pi-web queue rows carry no client id. The adapter still shows them and can remove them by position.
- A session reload re-reads the paginated tail (last 150 entries over 200); older pages already opened are replaced by a later `SessionSnapshot`. Loading an older page again is one `ReadHistory` call.
- Images in prompts or tool results are `Unknown` blocks with their mime type; bytes are not kept. Nothing is shown as an image.
- `POST /api/chat` accepts only multipart/form-data; JSON is refused by pi-web (`internal/chat`). The adapter builds multipart with a boundary absent from the text and client id.
- Versions: the probe accepts any non-empty `current` from pi-web's `/api/version`; it does not compare version numbers. `0.0.1-beta.64` is the only version recorded.
- All pi-web traffic is cleartext HTTP unless the computer puts it behind an HTTPS reverse proxy/Tailscale Serve; the transport refuses cleartext to public addresses (D-17). The token is a bearer secret for everything pi-web can do on the computer, including running commands.
