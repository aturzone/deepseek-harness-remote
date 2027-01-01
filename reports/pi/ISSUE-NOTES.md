# Pi through pi-web: issue notes

**Nothing was posted to GitHub.** The owner or lead decides.

## Suggested issue/PR text

Title: `feat(adapter): Pi through pi-web (early, D-147)`

Summary: Adds `core/adapter/pi/` and registry wiring for Pi through pi-web (`@ygncode/pi-web` 0.0.1-beta.64, MIT, `61e0d01`) because Pi has only stdio JSONL/RPC. Declares only `history`, `cancel`, `queue`, `create`, `rename`, `models`. Connect with address and token (plus tokenless loopback), index/status SSE, session snapshot/history, transcript mapping, multipart prompt, queue, cancel, new session, rename, model list/choose. Real local pi-web recordings in `fixtures/pi/`, host tests in `core/test/pi_tests.blood`, coverage `docs/coverage/pi.md`, setup guide `docs/guides/pi-web.md`, decisions D-147..D-149. No phone or real model run yet.

Verification: `tools/check guards`, `tools/check fast`, full `tools/check`, `tools/build sample`, `tools/build release`, `_apk.py` release/sample, P-9 size (release 5,563,790 B; sample 5,686,670 B). Blood 640/640 (32 Pi), Java 159/159, frames 275/275, app frames 82/82, SQL 66. Image goldens not run.

## Known limitations to link or follow up

| Area | State | Next |
| --- | --- | --- |
| Approvals and questions (C-3) | **Not offered by pi-web at `61e0d01`**: `internal/rpc/worker.go` only reads `extension_ui_request` `setStatus`/`setWidget`, never sends `extension_ui_response`; no approval/question route. C-3 outcome is not offered, not hidden | Propose upstream pi-web extension dialog bridging/API (MIT) or use `openhubd` MCP `ask_user`/`request_approval` on the computer; do not invent an approval card |
| Steer, send-later | Not claimed: no explicit steer/send-later endpoint surface in pi-web API; browser UI steers by sending while running | Check pi-web API/issue; add conflict-free `steer`/`send_later` only if verified |
| Thinking level/effort (C-40) | `/api/set-thinking-level` and `thinkingLevel` exist live; contract has no field | Add neutral effort command/field together with an adapter and tests, or leave open |
| Token-level streaming | `chat-preview` SSE is not drawn (not persisted); transcript appears on `reload` | Could show ephemeral preview text if contract supports it safely |
| Prompt idempotency | No server idempotency for `sendId`; ambiguous failures are not retried; same client id remembered locally | Upstream pi-web could dedupe `sendId`; until then keep no automatic retry |
| Archive/search/fork/delete (C-6/C-7) | pi-web routes exist (`/api/archive`, `/api/sessions?q=`, `/api/fork-session`, `/api/clone-session`, `/api/session/raw`); not wired | Implement with fixtures and capability gates; read source/live verify |
| Commands/skills/compact/items/MCP (C-12/C-18/C-19/C-43) | Routes exist for `/api/commands`, `/api/mcp-servers`, `/api/compact`; not wired | Implement later with coverage updates |
| Files/media/uploads/output (C-2/C-8/C-9) | Not claimed; images become Unknown blocks; tool results inline Code blocks only | Add `media`/`read_output`/`files` with byte limits and tests |
| Terminals/schedules/previews (C-32/C-29/C-36) | Routes/WebSocket read in source only | Implement later or mark computer/not offered after verification |
| Push / closed-app alerts (C-46) | pi-web push routes are Web Push for browsers; adapter does not register; no claim | Link mode shared path; do not claim push |
| Real Pi / real model | Only fake `pi` in temp workspace; no npm install or real model turn was run | Run once with real Pi and a model on the computer; record in coverage/acceptance |
| Phone run | **Not run**; exact steps in `PHONE.md` | Run on Xiaomi `sweet` Android 13; record device/build/date/results and Persian/English/light/dark/200%/TalkBack checks |
| Version gate | `/api/version` accepts any non-empty `current` with pi-web identity; only `0.0.1-beta.64` recorded | Add explicit compatibility policy once pi-web declares one |

## Upstream note (do not post without owner)

pi-web is MIT (`ygncode/pi-web`, source `61e0d01`). Only protocol facts were used; no code, JS/TS or assets were copied into OpenHub. If an upstream issue is opened, ask whether pi-web can expose extension UI dialogs (`select`/`confirm`/`input`/`editor`) with a response route, and whether `sendId` can dedupe prompts; both would unlock C-3 and safer prompt retry.
