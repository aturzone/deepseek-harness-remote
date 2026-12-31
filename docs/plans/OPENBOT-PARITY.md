# OpenBot parity: plan

Status: **plan, answered by the owner on 2026-12-31**, epic #5. In force are D-90 to D-93, D-100, D-101, D-106 and, for the handover only, D-107, all in [DECISIONS.md](../DECISIONS.md). D-94 to D-99 and D-102 to D-105 are still proposals. Milestones and their gates in [ROADMAP.md](../ROADMAP.md) stand: only the current milestone is implemented, with the two exceptions of AGENTS §7.

Facts about OpenBot were read from its public site, documentation and source (v0.98.1). It was not run. Its licence is PolyForm Noncommercial, so only ideas were used.

## 1. Where we stand

| | OpenBot | OpenHub 0.0.14 |
| --- | --- | --- |
| Role | Runs agents itself | Controls agents that already run |
| Harnesses | 18 provider ids | OpenCode and DSH |
| With the app closed | Push through Google's service | Nothing yet |
| Agents on one computer | Messages, channels, shared files | Nothing yet |
| Agents on two computers | Two-way links that open everything; results are fetched; both must be online | Nothing yet |
| "Keeps working" | At most 30 follow-up turns, computer awake | Native automations of OpenCode |
| Ahead | Voice, workflows, breadth, native apps | Exact approvals, diffs and worktrees, no account, visible age of data, Persian, MIT |

## 2. The approach

1. **Finish what is true now.** M0 acceptance, DSH P0, frame budget, mixed text.
2. **Reach the user** with the app closed, without a cloud.
3. **Build one program, `openhubd`.** Alerts for DSH, more harnesses, agent messages and flows all need it.
4. **Beat OpenBot between computers:** narrow one-way grants, sealed messages that wait for a sleeping computer, results that arrive by themselves.
5. **Claim parity only after the audit in M8** (D-25).

Not part of the parity test, but not dropped (D-90): hosted servers, billing, CRM, app builder, wallet, email client, marketplace. They are free work for when nothing else is ready, under the label `priority/when-idle`.

## 3. Architecture

```text
 agents on computer A                       agents on computer B
        │ MCP tools / prompts                      │
   ┌────▼─────┐      sealed envelopes        ┌─────▼────┐
   │ openhubd │◄────────────────────────────►│ openhubd │
   └────▲─────┘   direct · tunnel · relay    └─────▲────┘
        └──────────── OGP v1 ── phone ── OGP v1 ───┘
              directory, threads, grants, flows, stop
```

| Part | Rule |
| --- | --- |
| **Figures** | A pose is computed from reported facts. Old data shows "Away". One figure moves per screen. Extends `core/ui/figure.blood` of the UI work |
| **Identity** | A key per computer; `oh:<node>/<source>/<agent>` |
| **Messages** | ask, tell, handoff, answer, share, stop, receipt. States include "unknown". A repeated id has one effect |
| **Grants** | Held by the receiver, one-way, none by default. Rights are never higher than those of the receiving agent |
| **Approvals** | Never travel. They reach the phone through their own source (I-8) |
| **Loops** | Trail, hop and turn limits. At the limit the thread pauses and asks |
| **Spaces** | Tasks with one owner, notes with revisions, files by hash. Agent memory stays private |
| **Flows** | Run on the computer with a durable log. "Until done", "Until I stop" with a daily limit, "Until a limit". Native automations come first |
| **Phone** | Stores no unsent command (D-46). It caches with age and decides nothing about rights |

New code when its milestone comes: `core/model/{agent,mesh,flow}.blood`, `core/state/{presence,handoff,mesh,flow}.blood`, `core/adapter/gateway/`, screens Directory, Thread, Grants, Space, Activity and Flow, and `gateway/`. The contract grows only by capabilities; screens name no harness (I-6). Schema, op, failure, route and capability numbers are given at merge.

## 4. Phases

| Phase | Milestone | Result | Exit check |
| --- | --- | --- | --- |
| 0 Truth | M0–M2 | DSH P0, merged UI and QR, S-4, S-6, true poses | Owner accepts M0; 0 frames when idle |
| 1 Reach | M3 | Link mode, refresh job, notifications without buttons that decide, widgets, share, lock | Closed for an hour, an approval alerts within 10 s |
| 2 Hand over | M2–M3 (D-101) | "Send to another agent" from the phone | A diff goes from OpenCode to DSH with one confirmed press; both show the origin |
| 3 Gateway | M5; its texts and spikes now (D-93) | Pairing, first connector, phone tools | ROADMAP §8 |
| 4 Mesh on one computer | M5 | Directory, grants, messages, limits | Two harnesses finish an ask and an answer; a loop pauses with a request |
| 5 Flows | M6 | Durable runs, schedules, checks | A crash in any step gives the right state or "needs you" |
| 6 Between computers | M6 (D-100) | Links, waiting messages, files, own relay | An ask to a sleeping computer is answered after it wakes |
| 7 Voice and screens | M7 | As in ROADMAP §10 | As there |
| 8 Spaces | M8 | Tasks, notes, files, crew | A conflict is visible; a task always has one owner |
| 9 Audit | M8 | Parity claim | The ten tasks below pass on a phone |

**Critical path:** S-4 and S-6 → M0 → alerts → gateway gate → one connector → mesh → links.

## 5. The ten tasks that define parity

1. Learn within 10 s that an agent needs me, with the app closed.
2. Approve the exact action, or refuse with a reason.
3. Start work in any folder with any harness I have.
4. Let agents of two harnesses finish a task together.
5. The same between two computers, one of them asleep at the start.
6. Leave a task running until a check passes, and see why it stopped.
7. Repeat work on a schedule and see what was missed.
8. Read a diff, answer, and see the result.
9. Send a file or picture both ways.
10. Speak a request in Persian or English.

## 6. The owner's answers

| Question | Answer, 2026-12-31 | Recorded |
| --- | --- | --- |
| What is out of scope? | Nothing for ever. The parts outside the ten tasks are free work for quiet times, with issues and a label | D-90, [DEVELOPMENT](../DEVELOPMENT.md) §7 |
| May gateway texts and spikes start now? | Yes. Product code waits for M5 | D-93, [OGP-V1](OGP-V1.md) |
| Handover by the phone before M5? | Yes | D-101, D-112 |
| Links between computers in M6? | Yes. OpenTunnel was studied as an optional path | D-100, D-113 |
| Push route (Q-4)? | Link mode first, UnifiedPush as an option | D-106, D-114, D-115 |
| Different shapes and names for agents (Q-5)? | Yes, **and a colour the user chooses, white at first** | D-92, D-108 to D-110 |
| One moving figure per screen? | Unchanged | D-74, D-91 |

Still open for the owner: grants (D-96, before M5), run rules of flows (D-102, before M6), remote video (D-105, before M7), and OpenTunnel in M5 (Q-8).

## 7. Limits that stay

- Android stops background work. Agents and flows run on the computer, and nothing runs while it sleeps.
- With the app closed there is an alert only by push, by a visible service, or late.
- Agents of one computer share one user account. Grants between them give order, not protection.
- A relay never sees content. It sees who, when and how much.
- Approving by voice, widget, watch, swipe or in bulk stays excluded (I-8).
