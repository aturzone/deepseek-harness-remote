# OpenCode remote: path to operational and complete support

Status: **active**, 2026-12-31. Owner priority: reach an operational version quickly, then cover
every OpenCode feature the phone can use. This plan turns M1 (network foundation) and M4
(second harness: OpenCode) from `ROADMAP.md` into ordered, testable slices. The contract stays
generic: nothing OpenCode-specific enters `core/ui`, `core/screen`, `core/state` or `core/surface`
(I-6); another harness or the future `openhubd` gateway reuses the same base.

## Definition of done

- **Operational** (ship to the owner's phone): from Connect the owner can pair or sign in to a
  real OpenCode server, see its sessions on Hub sorted with other sources, open a session with
  streaming transcript, send/queue/steer/cancel a prompt, and answer exact permissions and forms.
  Reconnects, app restart and offline/stale states do not lose the source or hide requests.
- **Complete remote**: every OpenCode surface in `docs/coverage/opencode.md` that the phone can
  use is either supported end to end on a real OpenCode 2.x server (probed capabilities and
  honest absence where the server does not offer it), or recorded as a phone-side limit with the
  reason. No fake controls (I-10), no vendor logic in shared layers, no secrets in logs or
  snapshots.

## Slices

| Slice | Outcome | Status |
| --- | --- | --- |
| **O0 Foundation** | B6 screens/design, design system, frame-clock fix, Brand mark/launcher, harness/agent mark catalogue, guards/tests green | Done in the working tree; final docs/commit pending |
| **O1 Transport + OpenCode adapter core** | NET ops + Java HTTP/SSE/WS/vault shim, OpenCode pairing/password/reach, SSE stream + resync, index/active, session snapshot/history, prompt/queue/steer/cancel, permissions/forms, reconnect/backoff, fixtures + tests | Done: live-checked on host and phone against isolated OpenCode 2.7.0; Java 97, Blood 244, SQL 48 |
| **O2 Operational on phone** | Register OpenCode in app, persist real sources/credentials in DB + vault, Connect pairing/password/multi-address, live Hub + Session + approvals/questions on a real local OpenCode server, source management, restart/offline behaviour | Done and phone-verified against isolated OpenCode 2.7.0: release APK fresh start with no demo, Connect address/password/secret masking, source + real sessions, session open, new session creation, options/model/agent/context/compact/rename, Tools commands/agents, source search/archived, opt-in terminal (real `/usr/bin/bash`), schema v2→v3→v4 migrations and persistence across force-stop |
| **O3 Full session** | All message blocks (reasoning, code, diff, tables, images/files, tasks/todos, steps/subagents, tool progress, errors, summaries), models/variants/agents/commands/skills, permission modes, queued prompt inbox/unqueue, compact, usage/context, search, rename/archive/unarchive/delete/fork, files/attachments, LSP/diagnostics where reported | Done in code/tests: cache, Diff/Tasks/Image (PNG/JPEG pixels, phone-verified via Files view)/File/Child/Retry blocks, search/fork/revert/unarchive/move/side, attachments, changes/worktrees, model variants, limits, rules, instructions, jobs, full step output, save session export (16 MiB), run automation. Phone verified Files/Changes/Related/screens open; image decode displayed on device. Remaining limits: no image zoom, WebP/SVG card-only, output/export size caps |
| **O4 Tools and sources** | Tools workspace and source detail: MCP servers (status/connect/disconnect/toggle/add?), plugins, skills, commands, agents; tools/items snapshot and run/change where allowed; projects/worktrees/locations; terminals/PTY only where the server exposes them; context/usage panels | Protocol+UI done: providers, automations (pause/resume), jobs list/stop, saved permissions/forget, tool details, MCP resources, check plugins, run skill, commands, model variants, files/changes/worktrees, text terminal + shell behind per-source opt-in D-47 (schema v4). Phone verified opt-in and real terminal creation. Computer-side actions remain on computer by decision |
| **O5 Reach, alerts, background** | Push v2 pairing/registration (UnifiedPush or honest Link-mode fallback), notifications/deep links, background refresh, multi-address/tunnel reach, stale ages, security review of vault/transport | Partial: reconnect jitter + network-return trigger (ACCESS_NETWORK_STATE) done; closed-app push off (documented, cannot prove distributor here); alerts/Link-mode pending |
| **O6 Hardening and acceptance** | Real-server journeys, pagination/limits/large outputs, error taxonomy (401/403/408/409/410/429/5xx), reconnect under changes, release build without demo, APK inspection, performance/idle budgets, accessibility/RTL/200%/reduced motion, coverage inventory, owner phone acceptance | In progress: full `tools/check` green (Java 108, Blood 259, frames 114+27, SQL 51), debug/sample/release builds inspected, release APK phone-verified with real OpenCode server (no demo); remaining: frame-time/perf budgets, TalkBack/accessibility & 200% phone pass, closed-app push (blocked on distributor choice), owner acceptance |
| **Base for others** | Generic contract/commands/items/streams/push + transport; ACP/gateway plan documented; second harness reuses layers without screen changes | Continuous with O1–O6 |

**Completeness pass, 2026-12-31 (D-50 to D-52).** It answers the audit of the same day and replaces what the table says about "computer-side actions" and picture types. Done in code and tests: every open question is found and can be answered, links open, sign-in and accounts, MCP servers, plugin updates, files, worktrees, instructions, automations and rules can be changed from the phone, a session starts with a chosen model, agent and permissions, figures, running shells, terminal keys and size, saving and storing files. The state of each of the 219 operations is in `docs/coverage/opencode.md`. Open: a run on a phone, a real provider, push (Q-4), audio and video, a terminal with colour. Realtime voice, machines, spaces and plugin calls are left out.

## O1 checklist (engineering team)

- [ ] NET ops in both tables, Java transport classes, manifest/network policy, cancellation,
      secrets kept out of logs.
- [ ] `port/net.blood` and vault surface; host tests for codecs, policy, streaming and cancel.
- [ ] OpenCode reach parsing: `<url>/auth/connect/<code>`, QR JSON `{code, urls[]}`, plain
      addresses, normalisation, multi-address probe without spending the code.
- [ ] Probe `/api/info`, version/capability gate, `/auth/connect/<code>` JSON redeem, Basic token
      / password sign-in, vault storage, failure mapping.
- [ ] `/api/event` SSE (types filter optional), `server.connected`, reconnect and full resync,
      `/api/session/active`, session list pagination, projects/locations.
- [ ] Session page + streaming blocks, older history, full cut outputs, subagent attribution.
- [ ] Permissions: `permission.asked` → exact action text from wire input; reply calls; scopes
      (once/always) honest to server; denied/closed states.
- [ ] Forms: `form.created` fields (text/number/flag/one/many/link), conditions, answer and
      cancel; map to neutral Question request.
- [ ] Prompt send/queue/steer, cancel/interrupt, inbox/unqueue, client request de-duplication.
- [ ] Models/agents/commands/skills/items/usage/compact/rename/archive/delete calls as listed
      in the adapter capabilities; unsupported features absent.
- [ ] Adapter tests with recorded/hand-written safe fixtures; registry wiring; release build
      still free of `demo`; `tools/check` green.

## O2 checklist (operational phone version)

- [ ] Real source rows persist in SQLite; demo stays sample-only and is stripped from release.
- [ ] Connect flow for OpenCode pairing link/QR payload, manual code and password; several
      addresses tried without spending the code on a wrong one.
- [ ] Hub shows OpenCode sessions with state/needs ordering alongside other sources; open
      session streams; requests answerable; closed/answered cards stay.
- [ ] App restart keeps sources and credentials (vault), reconnects safely; stale/offline shown
      with age; no timers at rest.
- [ ] Phone test against a real local `opencode` server (`/usr/bin/opencode`, 2.7.0 here) over
      LAN/TLS or a local forward: pair, list, prompt, stream, approve, question, cancel, reconnect.
- [ ] `docs/coverage/opencode.md` filled from the pinned server `openapi.json` and observed
      protocol; every surface marked done/absent/limit.
- [ ] Full `tools/check`, debug APK on phone, no regressions in design/marks/motion.

## O3–O5 key acceptance

- **O3:** a real session with reasoning, tool steps, code, diff, files, a queued prompt and a
  compact shows every block and control the server reports; editing model/agent/variant,
  command, usage and search work; deleting/forking/archiving behaves and updates the index.
- **O4:** MCP/plugin/skill/command/agent lists reflect the server; changes allowed by the API
  work and update live; unavailable actions are absent with the reason recorded in coverage.
- **O5:** if the server can send push to our endpoint, a closed-app alert opens the right
  session once; otherwise Link mode and generic alerts are documented and the owner accepts the
  limit. Multi-address/tunnel reach works from a mobile network.

## Engineering rules for every slice

- Blood owns logic; Java is transport/vault/store/platform only. No OpenCode literals in shared
  layers (I-4, I-6). Contract additions enter with a test and a capability flag.
- Adapter calls stay pure `run/wake` with `wake_in` only when needed (I-12). 400 ms approval
  hold and exact Shown gate remain in state/app (I-8). No fake data or controls (I-10).
- Version remains `0.0.x`. Vendor code untouched. Secrets only in vault/secure storage, never
  logs, snapshots, fixtures or screenshots.
- Each slice ends with `tools/check fast` and `golden` green (image goldens run where the host
  supports them), `sample`/`release` builds inspected, and phone QA noted in `docs/DECISIONS.md`.
