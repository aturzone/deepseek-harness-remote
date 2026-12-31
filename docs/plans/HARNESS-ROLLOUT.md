# Harness rollout: one by one, at OpenCode depth

Owner direction (2026-12-31): finish each harness to the same depth as OpenCode — every
capability the harness offers is controllable from the phone, nothing missing that the harness can
do, three professional monochrome logo/art variants per harness/agent, then move to the next
harness and continue in order for all of them.

## Order

1. **OpenCode** — direct adapter (O1–O4 built); completeness gaps closed (D-50 to D-52); owner acceptance
   on the phone is open.
2. **DSH (DeepSeek Harness)** — direct adapter (D-49), completeness gaps closed (D-53 to D-62,
   `docs/coverage/dsh.md`); live on 0.3 only for the new parts, owner acceptance on the phone is open.
   The next harness starts only after that.
3. **Claude Code** — gateway/ACP or native stream (M5 base) after DSH.
4. **Codex** — gateway (App Server native stream) after Claude Code.
5. **Gemini CLI / Antigravity** — gateway/ACP.
6. **Cursor, Cline, Kimi, Devin, GitHub Copilot, Mistral Vibe, Hermes** — gateway/ACP connectors
   one by one.
7. **Grok CLI, OpenClaw, Pi** — gateway connectors.
8. **OpenBot / custom ACP / PTY** — gateway base and generic fallback.

Order follows the harness matrix in `docs/ECOSYSTEM.md` and `docs/ROADMAP.md`; if a harness has no
verified protocol path yet, the first step is its inventory and a live probe, not a screen.

When each one is expected: [CORE-TIMELINE](CORE-TIMELINE.md) §3.

## Definition of done for one harness

**Protocol (adapter + shared layers)**
- Capabilities probed honestly; every harness command/event/path reachable is implemented or
  classified as a genuine phone limitation with reason (browser OAuth, OS-only action, etc.) —
  "stays on computer" only when technically required.
- All message/block types, streaming, reconnection/resync, queue/steer/cancel, requests,
  sessions/actions, files/attachments/media, tools/items, terminals/shell (with explicit opt-in
  where writing to a computer), automations/jobs, usage/limits, search/fork/revert/export and
  push/Link mode status covered end to end.
- Safe fixtures with no secrets; host tests through the real runner/state; live verification
  against an isolated server where possible (no online model spend on test prompts).

**Screens**
- Every adapter command has a visible, capability-gated control built with the shared design
  system in the approved monochrome design (r4-refined), light/dark, English/Persian RTL, 200%,
  wide/landscape, TalkBack labels, idle-free motion settling, approval/Shown/400 ms rules intact.
- No harness names or vendor logic in `core/ui`, `core/screen`, `core/state` (I-6). Text keys in
  both `en` and `fa`. Field ids keep working with the platform editor path.
- Source detail, Connect/sign-in, models/agents, tools/items and any harness-specific workspace.

**Identity and art (three variants per harness/agent)**
1. Canonical tile mark for the small Hub tile (calm/working/needs/offline, gesture + working
   light motion, 16–40 dp legible).
2. Standalone monochrome emblem/glyph (headers, source detail, large art).
3. Expressive art/lockup or motion storyboard (onboarding/empty states/share art) in strict
   monochrome plus user accent only.
All are original Blood/SVG/hand-drawn geometry/reference redraws; no copied vendor files or
colours in `assets/`/`android/`; official marks remain their owners' trademarks, no affiliation.

**Quality and acceptance**
- `tools/check` full (`fast`, `golden`, guards, Java, Blood, component/screen/app frames, SQL,
  APK inspection), debug/sample/release builds; release free of demo/sample data.
- Real phone QA: fresh release flow, pairing/sign-in, source persistence, sessions, prompt
  streaming, approvals/questions, files/attachments, terminal opt-in, offline/reconnect, RTL,
  200%, accessibility/TalkBack, battery/idle, light/dark.
- `docs/coverage/<harness>.md` complete; decisions recorded; limitations explicit.
- Only then start the next harness.

## Lessons for the next adapter

From the audit of DSH. The first four are checks of `core/test/contract_suite.blood`; use them from the first day.

- A refusal keeps the words of the server (`check_refusal`), also inside an answer that says "ok".
- Never claim who answered a request without proof (`check_unproven`).
- Offer only acts that work now (`check_offers`).
- More rights take a second press, also when a command is typed (D-53).
- Ask the server what it has. A path in its types can be 404 as shipped (D-55).
- Settings that can hold keys are not read to filter them on the phone (D-60).
- Try a sign-in at a second address: it may be bound to the first (D-61).

## Shared foundation status

- Generic network (HTTP/1.1/TLS/SSE/WebSocket), vault, sealed cache, runner, contract capabilities,
  items/workspace/terminal opt-in/UI depth screens are in place for OpenCode and reusable.
- ACP/gateway `openhubd` base is still required for most non-OpenCode harnesses (M5) and is the
  next shared engineering layer after DSH adapter facts settle.
