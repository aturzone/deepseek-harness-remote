# Pi through pi-web: adapter report (early, before M6)

2027-01-01. Branch `team/pi-adapter` in `/home/atur/Workspace/openhub-teams/lead-pi`, from `main` at `6d966ee`. Version stays `0.0.15`. **Not run on a phone.** Decisions D-147, D-148 and D-149.

**Summary (Persian):** آداپتور Pi از طریق pi-web ساخته شد: اتصال با آدرس و توکن، خواندن فهرست پروژه‌ها و نشست‌ها، باز کردن رونوشت با تاریخچه، ارسال پیام، صف، توقف، ساخت و تغییر نام نشست و انتخاب مدل. تأییدها و پرسش‌ها از طریق pi-web عرضه نمی‌شوند و ادعا نشده‌اند. همه‌چیز روی میزبان آزموده شده؛ روی گوشی و با مدل واقعی آزموده نشده است.

## Result

Built a real Pi adapter in `core/adapter/pi/` that connects to **pi-web** (`@ygncode/pi-web` 0.0.1-beta.64, MIT, source `61e0d01`) as the host bridge for Pi, because Pi itself speaks only stdio JSONL/RPC. The adapter is wired into `core/adapter/registry.blood` (descriptor, recognise, read_code, runtime state, open/run/wake/receive) and uses only the existing generic Connect, Settings and Session screens/state (no screen/state changes; I-6).

Verified working paths (against a real local headless pi-web 0.0.1-beta.64 built from source, with a temp fake `pi`; real requests/SSE captured into `fixtures/pi/`):

- **Connect and sign-in:** HTTP/HTTPS address parsing and candidate-address rule (another address gets no token until `/api/version` answers like pi-web), probe `/api/version`, tokenless loopback acceptance, Secret token form on pi-web's `401 unauthorized`, `Authorization: Bearer` verification, wrong-token `ExpiredSignIn`, sealed credential via `Keep`, token never in URL/event/fixture.
- **Index and live state:** `/api/session-index` projects/sessions/folder/last activity/model; global SSE `/events?id=__all__` (`status-snapshot`, `status-delta`, `session-index`, `reload`) updates index and open transcripts; only `Working`/`Idle` because pi-web has no unread/needs-you state.
- **Session and history:** `/api/session?id=&paginate=1`, session SSE `/events?id=<session>` (`reload`, `queue`, `run`), `/api/chat/queue`; entry mapping for user/assistant text, thinking (step), toolCall (step with kind/state from result), toolResult (Code block with full text), bashExecution (step + output), compaction/branch/custom/model/thinking notices; unknown entries/parts/images become `Unknown`; older pages via `from=&count=50` (`HistoryPage`).
- **Prompt/queue/stop:** `POST /api/chat?id=` multipart `message` + `sendId`; `POST/GET/DELETE /api/chat/queue?id=` with monotonic positions and `queue` SSE; `POST /api/chat/cancel?id=`; duplicate client id not sent twice; `409/400` JSON `error` words become `Refused`; lost prompt answer is reported and not automatically retried (pi-web has no server-side idempotency).
- **Session actions and models:** `POST /api/new-session {path}` → `Created`, `POST /api/rename-session?id= {name}`, `GET /api/models` → `Choices`, `POST /api/set-model {provider, modelId}` → `Chosen`.
- **Errors and connection:** failure classes, refusal extraction, retry 1 s doubling to 60 s with spread, `Pause`/`Resume` (30 s), `Abort` cancels exchanges/calls once, capability gate refuses everything not declared.

Declared capabilities only: `history`, `cancel`, `queue`, `create`, `rename`, `models`.

**Not implemented / not claimed:** approvals or questions (pi-web at `61e0d01` reads `extension_ui_request` only for `setStatus`/`setWidget` and never sends `extension_ui_response`; no approval route exists), `steer`, `send_later`, uploads/files/media/output/usage/compact/archive/delete/search/fork/rewind/move, terminals, commands, items/MCP/plugins/skills, schedules, agents, push, thinking level (route `/api/set-thinking-level` exists but contract has no field). All are listed with evidence in `docs/coverage/pi.md`. Token-level streaming is not offered: `chat-preview` is ignored and transcript updates arrive on `reload`.

## What was run vs read

- **Live local server:** built `cmd/pi-web` from the MIT source at `61e0d01` in a temp directory with `-X main.version=0.0.1-beta.64`; ran `--headless` on port 31460 with `PI_WEB_TOKEN=TEST-ONLY-token-1`, temp `PI_CODING_AGENT_DIR`, and a fake `pi` executable written in Python in the temp workspace. Captured real HTTP responses and SSE events for `/api/version` (tokenless/wrong/right), `/api/session-index`, `/api/sessions`, `/api/session` (small and 206-entry), `/api/models`, `/api/worker-status`, `/api/chat/queue` (GET/POST/PATCH/DELETE), `/api/chat` (202 and empty 400), `/api/chat/cancel`, `/api/set-model`, `/api/set-thinking-level`, `/api/new-session`, `/api/rename-session`, `/api/archive`, `/api/commands`, `/events?id=__all__`, `/events?id=<session>`. Redacted responses are in `fixtures/pi/`.
- **Read in source only (not implemented):** pi-web routes and code for archive/search/fork/clone/commands/compact/files/project files/git/terminals/schedules/MCP/previews/push/settings, and Pi docs for JSON/RPC/extension UI. No JavaScript or TypeScript entered the repository (I-2); the fake `pi` lived outside the repo.
- **Not run:** real `pi`/npm install, a real model turn, real HTTPS reverse proxy or tunnel, any phone, TalkBack, performance measurement (no UI change).

## Commits

| Commit | What |
| --- | --- |
| `b1547b1` | `feat(adapter): add Pi adapter through pi-web (D-147)` — `core/adapter/pi/{about,api,pi,reach,read}.blood`, registry wiring, `core/test/pi_tests.blood`, `fixtures/pi/`, `tools/check` replay hook, count updates in existing tests for the third real adapter |
| `0775594` | `docs(adapter): record Pi through pi-web, its coverage and setup guide` — D-147..D-149, ADAPTERS §5.5, ECOSYSTEM matrix/coverage notes, `docs/coverage/pi.md`, `docs/guides/pi-web.md` |

`main` of the copy stays at `6d966ee`; `vendor/blood` untouched.

## Checks

| Check | Result |
| --- | --- |
| `tools/check guards` | Passed (14 guards + self-tests, measurement tools) |
| `tools/check fast` | Passed: Java 159/159, Blood 640/640 (32 Pi: 25 unit + 7 replay), component frames 275/275, app frames 82/82, SQL 66 statements |
| `tools/check` (full) | Passed; APK inspection ok for debug (`release` was not built yet at that run) |
| `tools/build sample` and `tools/build release` | Passed; APKs built; `_apk.py` ok for release and sample; `tools/measure/size` P-9 within target (release 5,563,790 bytes; sample 5,686,670 bytes) |
| Image goldens | **Not run** (renderer tools absent on this host, as before) |
| Phone | **Not run** (`PHONE.md`) |

## Files

- Adapter: `core/adapter/pi/{about,api,pi,reach,read}.blood` (+ existing `mark.blood`).
- Registry: `core/adapter/registry.blood`.
- Tests: `core/test/pi_tests.blood`, updated `core/test/{dsh_tests,mark_catalog_tests,runner_tests}.blood`.
- Fixtures: `fixtures/pi/{connect,index,session,prompt,queue,actions,history}/`.
- Docs: D-147..D-149 in `docs/DECISIONS.md`; ADAPTERS §5.5; ECOSYSTEM §6/§8; `docs/coverage/pi.md`; `docs/guides/pi-web.md`.
- Tool: `tools/check` (replay_data pi).
