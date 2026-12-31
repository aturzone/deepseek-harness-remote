# OpenBot research and OpenHub parity architecture

Epic: `aturzone/openhub#5`. Research date for every source: **2026-12-31**.
Baseline: OpenHub `bfb31ce`, version 0.0.14. OpenBot v0.98.1, repository commit `c316b40`.
> **Status, 2026-12-31.** The owner has answered some proposals. The accepted text is in [DECISIONS.md](../../DECISIONS.md) and wins over this report.
> **D-90 changed:** the parts called out of scope here are not in the parity test, but they are not dropped. They stay wanted, free, as issues with `priority/when-idle` ([DEVELOPMENT.md](../../DEVELOPMENT.md) §7).
> **D-92 changed:** an agent may also have a colour that the user chooses, white by default. Colour never shows a state.
> **D-93, D-100, D-101 and D-106 are accepted.** The findings below are unchanged.

Companion files: [ISSUES.md](ISSUES.md) (backlog), [DECISION-PROPOSALS.md](DECISION-PROPOSALS.md) (D-90 to D-107), and `docs/plans/OPENBOT-PARITY.md` in the research copy (the short plan to merge).

**Evidence marks**

| Mark | Meaning |
| --- | --- |
| **[C]** | Read in OpenBot's public source or shipped changelog at the commit above |
| **[D]** | Stated in OpenBot's own documentation or guide; not checked in code |
| **[M]** | Marketing page only |
| **[I]** | My inference |
| **[U]** | Not known |
| **[R]** | Run by me on the host in this research |

Nothing of OpenBot was installed or run. No sign-in was used. OpenBot is under PolyForm Noncommercial: this report takes facts and ideas only, and contains none of its code, text or art.

---

## 1. Verdict

1. **OpenHub cannot replace OpenBot today.** OpenBot is a complete agent runtime with native apps. OpenHub is a strong remote control for two harnesses. It has no gateway, no alerts, no agent-to-agent path, no flows and no voice, and M0 is still not accepted.
2. **OpenHub does not have to copy OpenBot to beat it.** OpenBot asks the user to move their agents into OpenBot. OpenHub reaches the agents the user already runs. The missing piece is one small always-on program on the computer, `openhubd`. Agents messaging each other, durable flows, alerts and most harnesses all need it.
3. **Agent communication across computers is where OpenBot is most beatable.** Inside one server it is good. Between servers it is a two-way, all-or-nothing link that polls for results, needs both sides online and does not queue. Its scoped alternative passes through a relay that can read the content **[D]**. OpenHub can offer one-way narrow grants, sealed envelopes, delivery after an outage and pushed results.
4. **"It never stops until I say so" is not true of OpenBot either.** It continues unfinished work for at most 30 turns **[C]**, and only while the computer is awake. OpenHub should state its run rules openly: until done, until stopped, or until a limit.
5. **The characters should be honest.** OpenBot has charming animated creatures. OpenHub's UI team already has a better base for this product: a small figure at a desk whose pose is a fact about the session. Extend it. Do not start a second one.
6. **The first three moves** are alerts without a cloud (M3), the gateway design gate (M5), and "send this to another agent" from the phone. The last needs no gateway and proves the message model early.

**What must be decided first:** the order of the gateway against M1–M4, whether push is Link mode or an owner's server (Q-4), and which OpenBot products are deliberately out of scope. See §14.

---

## 2. What OpenBot is

| Fact | Value | Evidence |
| --- | --- | --- |
| Maker | Synthetify Labs, Poland | [D] terms and privacy pages |
| First release, current release | 0.1.0 on 2026-08-13; 0.98.1 on 2026-12-31; 169 releases counted in the changelog | [C] |
| Licence | PolyForm Noncommercial; versions up to 0.1.11 were Apache-2.0 | [C] |
| Shape | Electron desktop host, or a headless server; phone, web, watch and car are clients of that host | [C] |
| Platforms | macOS 13+, Windows 10+ x64, Linux AppImage, iOS, Android 7+, web, Chrome extension, Apple Watch, Wear OS, CarPlay | [C]/[D] |
| Harnesses | 18 provider ids, including Codex, Claude Code, OpenCode, Gemini through Antigravity, Cursor, Copilot, and custom ACP | [C] |
| Price | Personal use €0. Hosted server €30, €50 or €100 a month. Commercial licence from €10; Team €25 for two people, €15 for each further one | [M] pricing page |
| Traction | About 20.7k GitHub stars; 8,322 open issues and pull requests | GitHub API |

### 2.1 Where things run

```text
phone / web / watch ──WebRTC data channels──► OpenBot host (desktop or server)
        │                                          │ runs provider CLIs and SDKs
        └──fallback: sealed WebSocket relay──►     │ SQLite, workspaces, browser, schedules
                     ▲                             │
             Signal service (sign-in tickets, meeting point, push)
```

- Agents, files, history and schedules live on the host **[C]**. The host must be awake for anything to run. "Keep awake" is an option, and a hosted server is the paid answer **[D]**.
- Phone access needs an OpenBot account **[D]**. The app link is end-to-end encrypted. Its relay sees sizes and times only **[C]**. This is a strong design, and OpenHub should not call it weak.
- Android push uses Google's service only **[C]** (`apps/mobile/README.md:1234`). Users without Play Services get none (issue #27890).

### 2.2 Shipped, announced and unclear

| Claim | Finding |
| --- | --- |
| "Talk, delegate and share files between agents" | Shipped since 0.1.0, deepened since **[C]** |
| Channels | Shipped in 0.24.0, 2026-09-28 **[C]**. One server only |
| Agents of several servers work together | Shipped in 0.91.0, 2026-12-16, as server links **[C]**. No shared channel or shared history across servers |
| Agents keep working | Bounded, see §4.6 |
| Local-first | True for data and execution. Phone access, relay and push depend on their service **[C]** |
| "Open source" | Source available. The licence forbids commercial use without a paid licence |
| Android Auto | Left out of production builds **[C]** |
| 269 apps, 28 agents in the marketplace | **[M]**, not counted independently |
| Number of languages | The README says 18, the source has 19 locale folders, one of them English. No Persian **[C]** |
| Rows on the server-links page | The guide says one row per server from five servers, the docs say from six. Not resolved |
| Analytics when switched off | `PRIVACY.md` describes an install identifier. What is still sent when switched off was only partly confirmed **[U]** |

---

## 3. Screens and flows

### 3.1 Desktop

| Area | What is there |
| --- | --- |
| First run | Language, provider, kind of work, name, weekly topic, phone, suggested agents |
| Frame | Server rail; sidebar with "needs you", pinned, folders, channels, threads; command palette and shortcuts |
| Pages | Agents, marketplace, dashboard, workflows, tasks, schedule, usage, library, App Studio, providers, CRM, email, settings, help |
| Conversation | Attachments, mentions, model choice, dictation, context meter, queue panel, plans, charts, subagents, replies that are awaited |
| Side panes | Browser, files, threads, terminal, question, transcript, subagent, teammate and more. No git or diff pane was found **[C]** |
| Approvals | Allow, always, for this request, deny. New agents start with **full access** (`packages/contracts/src/ipc-agents.ts:54`) **[C]** |
| Settings | 19 tabs, plus 20 sections per server |
| System surfaces | Dynamic Island, Agent Dock, Glide voice overlay, questions about the screen |

### 3.2 Phone, watch, car

| Area | What is there |
| --- | --- |
| Start | Introduction, connect by scan or local network, sign in |
| Home and chat | Agents, needs-you list, chat with queue, pins, side question, context and thinking |
| Agent info | About 32 routes: profile, model, memory, routines, files, access |
| Server | About 60 settings routes |
| Computer | Live browser and remote desktop. The desktop view is a WebView |
| System | App lock, six widgets, Live Activities with Approve and Deny, share extension, Android assistant panel, two panes from 700 pt |
| Offline | Encrypted cache, **not marked as cached**; outbox with waiting, not sent and not confirmed |
| Watch and car | Answer and dictate on the watch; CarPlay reads an approval aloud |

### 3.3 Main flows

| Flow | Steps | Weak point OpenHub can use |
| --- | --- | --- |
| Answer an approval away from the desk | Push → Live Activity or notification → Approve | No push without Google; Workspace-only confinement exists on macOS only for 16 of 18 providers **[C]** |
| Hand work to a teammate | Agent calls a tool → mailbox → teammate's turn → answer starts a new turn of the sender | Same server only |
| Hand work to another computer | Link servers → agent starts a task → asks again until done | Polling; both online; 512 KiB per file request |
| Team work | Channel with a lead → assign → result → lead sums up | Loop limit pauses without telling the user (#24783) |
| Repeating work | Routine at least 3 minutes apart; "succeeded" means the turn ended | Success is not checked against the goal |

---

## 4. How OpenBot agents communicate and share data

This was the critical question. Main sources: `docs/architecture/agents.md` from line 2397, `docs/architecture/channels-and-messaging.md` from line 414, `docs/openbot-mcp.md`, `docs/openbot-mcp-remote.md`, `docs/architecture/openbot-mcp.md`, `src/backend/openbot-tools.ts:1042`, and the [server links guide](https://openbot.run/guides/server-links).

### 4.1 Four different mechanisms

| | Teammate message | Channel | Server link | New connection |
| --- | --- | --- | --- | --- |
| Reach | Same server | Same server | Two servers of one owner | Between accounts |
| Shape | Asynchronous mailbox | Shared transcript with a lead | MCP tools of the other server | MCP over public HTTPS with a key |
| Direction | Both | All members | **Both ways, everything** | One way, scoped |
| Result | Delivered as a message | Delivered to the lead | **Fetched by asking again** | Fetched by asking again |
| Offline | Queued in SQLite | Queued | **Fails; no store-and-forward** | Fails |
| Who can read it in transit | Nobody; local | Nobody; local | Peers only | **The relay can** ([D], `docs/openbot-mcp-remote.md:45`) |

### 4.2 Same server: messages

- **Finding each other.** An agent asks for a list of agents. It returns status, queue length, why work is waiting (sign-in, usage limit, model change, restart) and whom an agent waits for **[C]**.
- **Sending.** One call takes 1–32 recipients, up to 10 file paths, an optional message it replies to, and a flag for "I expect an answer", on by default **[C]**.
- **States.** Queued, starting, running, completed, failed, cancelled, interrupted **[C]**.
- **Gathering.** Answers to one question for several agents are collected and start one turn, not one each **[C]**.
- **Questions** may go one step up to the agent that asked. Approvals and secrets never do **[C]**.
- **Access.** Work started by another agent cannot gain more access than that agent has **[C]** (`teammate-limits.ts`).
- **Prompt rules.** A skill teaches agents to write self-contained messages with goal, context, limits and end condition, and to treat answers as data, not orders **[C]**.

**Take from this:** gathered answers, a reason for every wait, no access gain by delegation, and answers treated as data.

### 4.3 Same server: channels

- A channel has a purpose, members and a lead. One transcript is the truth, and each agent works in its own thread **[C]**.
- One owner per task, with assign, transfer and result. The user can stop, continue and reassign **[C]**.
- Defaults: 8 automatic assignments per request (up to 64), and 2 agents at once (up to 8) **[C]** (`packages/contracts/src/ipc-chat-channels.ts:21-33`).
- A new turn gets a limited packet of context: transcript share, summary by the lead, own history scope **[D]**.

### 4.4 Between servers

- **Server link.** Each server appears to the other as an MCP server. The connection uses the same peer path as the apps. The link includes agents added later and agents with full access or computer use **[D]**. The guide itself says a link is not a security wall.
- **What a linked agent can do:** list agents, start a task with a request id, wait up to 25 seconds, read the result, send a follow-up, stop, close, read a file, read usage **[C]**.
- **Limits on incoming work:** no apps, no computer use, no further delegation unless one extra hop is allowed **[D]**.
- **Honest failures:** a result can be "outcome unknown", and a repeated request id does not run twice **[C]**. This is good, and OpenHub should do the same.
- **Files:** 512 KiB per request, ten files, a short list of types **[C]**. Users ask for more (#37853).
- **A question on the other server** can be answered only there **[D]**.
- **Unlinking** does not stop work already running **[D]**.
- **No** shared memory, shared channel or shared folder across servers **[C]**. Users ask for one agent on several servers (#45111).

### 4.5 Shared data

| Store | Scope | Evidence |
| --- | --- | --- |
| Workspace per agent | Private by convention; no hard wall in full access | [C] |
| Shared folder and transfers with SHA-256 manifest | Server | [C] |
| Shared SQLite tables; the owner changes the shape, every agent may write rows | Server | [C] |
| Channel memory | Channel | [C] |
| Agent memory, 64 entries of 500 characters by default | Agent | [C] |
| MCP servers | Shared by all agents of the server | [C] |

### 4.6 Persistence, loops and failure

- **Continuing.** After a turn, a model-based check and open plan steps decide whether to go on. At most **30** follow-up turns, 2 idle ones, and 3 for a routine **[C]** (`src/backend/agent/plan-continuation.ts:20,41-42`). It resumes after a restart within 30 minutes **[D]**.
- **Loops.** Cycles are found through the chain of answers **[C]**. Users still report both kinds of failure: a channel that looped for five hours over 4,804 steps (#20368), and a valid chain that a limit stopped silently (#24783). These are user reports, not checked.
- **Asleep.** Routines missed during sleep run once afterwards **[D]**. A webhook sent to a host that is offline must be sent again by its sender **[D]**.

### 4.7 Lessons

| OpenBot does | OpenHub should |
| --- | --- |
| Whole-server, two-way links | One-way grants for named agents, folders and actions |
| Polling for remote results | Push the answer into the thread that asked |
| Fail when the peer is offline | Keep the sealed message until it expires, and say "waiting for studio" |
| Stop a loop silently | Pause and raise a request that names the chain |
| Answer remote questions only there | Show them on the phone, because it is connected to both |
| Copy small files | Send by hash, in parts, resumable |
| Let revoking leave work running | Revoke and offer "stop what is running" in one sheet |

---

## 5. How its characters work

| Topic | Finding |
| --- | --- |
| Look | One-piece creatures with two eyes. 13 outlines, 17 colours, plush or flat; chosen from the agent's id, changeable by the user **[C]** |
| Engine | A third-party package draws them **[C]** |
| Mood | Failed, then waiting, then working, then answered, else idle **[C]** (`agent-avatar-mood.ts`) |
| Activity | A face per kind of step, held at least 1.4 s **[C]** (`AgentAvatar.tsx:57-68`) |
| Cost control | 60 fps on hover, 30 in the background; frames prepared in advance on the phone; one moving face when drawing cost more than half a CPU core **[C]** |
| Accessibility | Hidden from screen readers; the text beside them carries the state **[C]** |
| Where | Rows, title, notifications, widgets, watch, car, dock |

**Why it feels alive [I]:** it is always the same creature, it reacts at once to a change, and it has a different face for reading than for writing. Constant motion matters less than those three. This is good news for OpenHub, where an idle screen must draw no frame (I-12).

---

## 6. Gap matrix

**Status:** done, part, plan (in ROADMAP), none. **Class:** A buildable, B true limit, C owner decision. **Issue** refers to ISSUES.md. "DSH …" and "OC …" are ids of the DSH and OpenCode audits.

### 6.1 Core remote control

| OpenBot capability | Ev. | OpenHub | Refs | Gap | Pri | Size | Class | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Conversation, steps, streaming | C | done | D-45, D-49 | Long lists are not virtual (AGENTS §5) | P1 | M | A | UX-06 |
| Queue, steer, take back | C | done for OpenCode, part for DSH | DSH P0-1 | Queue text wrong in DSH | P0 | S | A | DSH-01 |
| Approvals | C | done, stricter | I-8 | DSH preset runs on one press | P0 | M | A | DSH-03 |
| Questions | C | done, part for DSH | DSH P0-2, P1-2 | Own words, skip, timed | P0 | M | A | DSH-02 |
| Models, agents, effort | C | done | D-46 | – | – | – | – | – |
| Subagents | C | done | D-46 | – | – | – | – | – |
| Side question | C | done for OpenCode | D-46 | Not offered by DSH | – | – | B | – |
| Diffs, worktrees | C none found | **done, ahead** | D-46, D-50 | – | – | – | – | – |
| Terminal | C | part | OC P2-5, DSH P2-4 | Colour, cursor, plain PTY | P2 | L | A | OC-01 |
| Search | C | part | DSH P2-2 | Text search across sources | P2 | M | A | HUB-11 |
| Offline cache | C | done; age is shown | D-46 | – | – | – | – | – |
| Outbox | C | none by decision | D-46 | ECOSYSTEM §2 still promises one | P2 | S | C | DOC-01 |

### 6.2 Away from the computer

| OpenBot capability | Ev. | OpenHub | Refs | Gap | Pri | Size | Class | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Notifications | C | plan M3 | D-06, D-11 | Nothing built | P1 | L | A | HUB-01, HUB-02 |
| Push while closed | C | plan | Q-4 | Needs a sender and a route | P1 | L | C | HUB-03 |
| Live Activity | C | none | – | Android ongoing notification is the match | P1 | L | A | HUB-02 |
| Widgets | C | plan M3 | D-10 | Not built | P1 | M | A | HUB-04 |
| Share into a chat | C | plan M3 | – | Not built | P1 | M | A | HUB-05 |
| App lock | C | plan M3 | SECURITY | Not built | P1 | M | A | HUB-06 |
| QR connect | C | in work | D-80..D-84 | Phone run | P1 | M | A | QR-01 |
| Relay without own address | C | tunnel or overlay | D-25 | Setup effort for the user | P2 | L | C | MESH-12 |
| Watch | C | none | – | Notification mirroring first | P3 | S | A | HUB-20 |
| Car | C | none | – | Approval by voice conflicts with I-8 | – | – | B | – |
| Tablet | C | plan M3 | – | Layout exists in frames, no device run | P2 | M | A | HUB-07 |

### 6.3 Agents together

| OpenBot capability | Ev. | OpenHub | Refs | Gap | Pri | Size | Class | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Hand text or result to another agent | C | none | C-27 | Phone-made handoff needs no gateway | P1 | M | A | MESH-02 |
| Agent directory with status | C | part (sessions only) | – | No agent identity | P1 | M | A | MESH-03 |
| Agent-to-agent messages | C | plan M5 | D-14 | All of it | P1 | L | A | MESH-04..07 |
| Work across computers | C | none | – | Beat it, §9 | P1 | L | A | MESH-09..11 |
| Channels | C | plan M8 | C-28 | Spaces with one task owner | P2 | L | A | MESH-08 |
| Shared folder and tables | C | none | – | Space files and notes | P2 | L | A | MESH-08 |
| Reactions | C | plan M8 | – | Low value | P3 | S | A | MESH-13 |
| Harness-native teams | – | none | DSH P2-7 | DSH team events ignored | P2 | M | A | DSH-15 |

### 6.4 Automation

| OpenBot capability | Ev. | OpenHub | Refs | Gap | Pri | Size | Class | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Routines | C | done for OpenCode, part for DSH | D-48, DSH P1-4 | Harnesses without schedules | P1 | M | A | DSH-07, FLOW-03 |
| Goals, continue until done | C | none | DSH P1-3 | Native goal first (M), flow after (L) | P1 | L | A | DSH-06, FLOW-02 |
| Workflow canvas | C | none | – | Step list instead of a canvas | P2 | L | A | FLOW-04 |
| Webhooks | C | plan M6 | – | Needs a public address on the host | P2 | M | A | FLOW-05 |
| Follow-ups from mail and calendar | C | plan M6 | – | Off by default | P3 | L | C | HUB-14 |

### 6.5 Voice, screen, computer

| OpenBot capability | Ev. | OpenHub | Refs | Gap | Pri | Size | Class | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Dictation | C | plan M2 | OC P3-2 | Java audio ops and the vendored speech engine | P1 | L | A | HUB-08 |
| Reading aloud | C | plan M4 | OC P3-2 | Android speech | P2 | M | A | HUB-09 |
| Live voice, end of turn | C | plan M7 | – | Protocol and model | P3 | L | C | HUB-15 |
| Host browser | C | plan M5/M7 | – | View as pictures, then steer | P2 | L | A | HUB-13 |
| Remote desktop | C | plan M7 | I-13 | Video decode through the Android SDK; needs a decision on I-4 | P3 | L | C | HUB-16 |
| Computer use | C | plan M7 | – | Runs on the host; phone watches and stops | P3 | L | A | HUB-16 |
| Meetings | C | plan M8 | – | Host browser agent; research first | P3 | M | C | HUB-17 |

### 6.6 Providers, extensions, team

| OpenBot capability | Ev. | OpenHub | Refs | Gap | Pri | Size | Class | Issue |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 18 providers | C | 2 | D-03 | Gateway connectors | P1 | L | A | GW-04..06 |
| Account pools, backup models | C | none | – | Belongs to the harness or gateway; research first | P3 | M | C | HUB-18 |
| MCP, plugins, skills | C | done for OpenCode, part for DSH | D-50, DSH P1-7 | – | P1 | M | A | DSH-10 |
| Marketplace | M | none | D-13 | Browse what the harness offers | P3 | M | A | HUB-19 |
| Usage | C | done, part for DSH | DSH P2-5 | One view for all sources | P2 | M | A | HUB-10 |
| Slack, Discord, Telegram, WhatsApp | C | none | – | Host connector; research first | P3 | M | C | HUB-21 |
| Roles and team members | C | none | – | One owner per phone today; research first | P3 | M | C | HUB-22 |
| Hosted servers, billing | M | none | §14, D-90 | Not in the parity test; idle backlog | when-idle | – | C | DOC-02 |
| CRM, App Studio, wallet, email client | C | none | §14, D-90 | Not in the parity test; idle backlog | when-idle | – | C | DOC-02 |
| Custom look and animated agents | C | in work | D-70.. | §8 | P1 | M | A | PER-01..07 |
| Languages | C | 2, one absent there | – | More, reviewed by speakers | P3 | M | A | HUB-23 |

---

## 7. Where OpenHub is already better

| Point | Proof in OpenHub | Limit of the claim |
| --- | --- | --- |
| Connects to sessions that already run; nothing moves | `opencode`, `dsh` adapters | OpenBot can import some histories |
| Allow stays off until the full text was shown | I-8, `core/model/approval_gate.blood` | Not yet accepted on a phone |
| Diffs, folders and worktrees from the phone | D-46, D-50 | DSH part is P3 |
| Cached data shows its age | D-46, I-10 | – |
| No account, no analytics, no cloud service | SECURITY §12 | The user must provide the address |
| MIT licence | D-22 | – |
| Persian | `core/text/fa.blood` | Mixed-direction text failed its spike (S-4) |
| Terminal and changes off until allowed per source | D-47, D-50 | – |
| No WebView and no remote code | I-1, I-2 | – |

**Do not claim** that OpenBot is weak in provider breadth, workflows, voice, computer use, connectors, native apps, or the encryption of its app link. It is strong there.

---
## 8. Living agents

### 8.1 Idea

**An agent's character is a readable instrument with a personality of posture, not a cartoon that pretends.** Every pose is computed from facts the source reported. If the facts are old, the figure leaves its desk.

The UI team already has `core/ui/figure.blood` and `core/ui/components/character.blood`: one figure at a desk, seven poses, still crew of five. This proposal keeps that figure and adds four things: activity, freshness, identity and ensembles.

### 8.2 The projection

New pure module `core/state/presence.blood`. No I/O, no clock of its own.

```text
Presence {
    agent:    AgentRef            // source + agent or session
    pose:     Idle | Working | Queued | Needs | Done | Failed | Away
    activity: None | Reading | Writing | Running | Searching | Browsing | Delegating | Thinking
    since:    Option<i64>         // time reported by the source, never guessed
    fresh:    Live | Stale(i64)
}
```

| Order | Fact | Pose |
| --- | --- | --- |
| 1 | Source is not live | Away, with the age of the data |
| 2 | An open request | Needs |
| 3 | Session failed | Failed |
| 4 | A turn runs | Working, with the activity of the newest running step |
| 5 | Something is queued | Queued |
| 6 | New reply not yet opened | Done |
| 7 | Otherwise | Idle |

| Running step (`StepKind`) | Activity | Posture (original, one ink) |
| --- | --- | --- |
| Read, Skill | Reading | Head lowers; eyes go along the line on the desk |
| Edit | Writing | The line grows under the hand |
| Run, Hook, Tool, Other | Running | Hand rests; a short block advances on the desk |
| Search, Web | Searching | Head turns once to each side |
| Browser, Screen | Browsing | A frame stands on the desk |
| Agent | Delegating | A smaller second figure appears beside it |
| A turn with no step | Thinking | Eyes up |

**Why it will feel alive:** the change of posture is the life. Each change plays one gesture and settles. An activity is held for at least 1.5 s so that fast steps do not flicker. The latest activity wins after the hold; none is queued.

### 8.3 Motion budget

- **One** looping figure per screen: the open session, or the first working row when nothing needs the user. Every other figure is still in its pose.
- The UI team's tree now lets every working Hub row loop (their `hub.blood:332`). DESIGN §7 allows one large instance. **D-91 proposes one per screen** until phone measurements allow more. S-6 is still failing.
- No loop off-screen, in battery saver, with reduced motion, or when the pose is not Working.
- Loops use the toolkit's drift strokes, with no rebuild of the view and no allocation per frame. Test: 0 frames in 10 s for every pose except Working.
- Widgets, notifications and lists use still poses of the same geometry.

### 8.4 Identity

- Shape only: head outline, eye spacing, one of a few desk objects. Chosen by a stable hash of the agent id, so two phones show the same figure. The user can pick another. No colour, because state and identity must not use colour (I-16). *Changed by the owner: a colour chosen by the user is allowed, white by default; state still never uses colour.*
- A **name given by the user** is stored on the phone. Without one, the title of the agent or session is shown. OpenHub invents no names, ages or moods (I-10).
- The harness mark stays the identity of the harness. The figure is the agent. A row shows one of them large, never both.

### 8.5 Teams

- `crew` stays at five figures, the task owner in front. More are written as "+3".
- When a message goes from one agent to another **and the gateway has reported it as accepted**, a sheet travels once from desk to desk, 280 ms. With reduced motion the line of text simply appears.
- The screen of a space shows its crew and one sentence: "Reviewer is waiting for Builder."

### 8.6 Rules

The figure is never the only carrier of a state. The words beside it are the TalkBack label, and the figure is hidden from accessibility when that text is present. It is never placed between a request and its buttons. No sound. No speech bubble with words an agent did not send.

### 8.7 "Real persons working"

Three honest devices replace the illusion:

1. **A sentence of work.** "Editing 3 files in core/ui, 4 min", built from step kinds and titles.
2. **A day line.** On the agent's page, one bar of working, waiting and resting spans from reported times. Gaps in the data stay empty.
3. **A return note.** After an absence: "Since 14:10: 2 finished, 1 needs you." Counted, not generated by a model.

---

## 9. Agent mesh

### 9.1 Principles

1. **`openhubd` carries the mesh, not the phone.** The phone sleeps and changes networks. It is where the user looks, decides and stops.
2. **A message is data, never an order with rights.** Receiving one starts a turn with the rights the receiving agent already has, or fewer.
3. **Nothing is open by default.** No agent can address another without a grant.
4. **Approvals and secrets never travel** (§9.8).
5. **Say what is known.** Sent, delivered, started and answered are four facts. "Unknown" is a real outcome.
6. **Harness-neutral.** Agents take part through an MCP server or through an injected prompt. No harness needs a patch.

### 9.2 Parts

```text
 computer A                                          computer B
┌──────────────────────────────┐                  ┌──────────────────────────────┐
│ Claude Code   Codex   DSH    │                  │ OpenCode   ACP agent         │
│    │ MCP tools   │ prompt    │                  │    │                         │
│ ┌──▼─────────────▼─────────┐ │  sealed envelope │ ┌──▼───────────────────────┐ │
│ │ openhubd                 │◄┼──────────────────┼►│ openhubd                 │ │
│ │ directory · grants       │ │  direct, tunnel, │ │                          │ │
│ │ mailbox · spaces · flows │ │  or blind relay  │ │                          │ │
│ └──────────▲───────────────┘ │                  │ └──────────▲───────────────┘ │
└────────────┼─────────────────┘                  └────────────┼─────────────────┘
             └───────────── OGP v1 ── phone ── OGP v1 ─────────┘
                    directory, threads, grants, stop, answers
```

### 9.3 Identity and addresses

| Thing | Form |
| --- | --- |
| Node | Ed25519 public key made by `openhubd` at first start. Shown as a short code of words for comparison |
| Agent | `oh:<node>/<source>/<agent>` |
| Session | `oh:<node>/<source>/<agent>/<session>` |
| Space | `oh:<node>/space/<id>` |
| User | `oh:<node>/user`: reaches every paired phone |

- Agents address each other by short handles, such as `reviewer@studio`. The gateway resolves them against the grants of the sender. An unknown handle and a forbidden one get the same answer.
- A renamed computer keeps its key. A new key is a new node and needs a new link.
- **mDNS** is not used for trust. A later version may use it to suggest an address on the local network. Android limits background multicast, so discovery runs between gateways, not on the phone.

### 9.4 Directory and presence

```text
AgentCard {
    address, name, purpose: str(400), harness: str, capabilities: [str],
    accepts: [ask | tell | handoff], folders: [str] /* labels, not paths */,
    status: Idle | Working | Queued(n) | Waiting(reason) | Away, seen: i64, revision: u64
}
```

- `purpose` is written or confirmed by the user, never generated silently.
- A peer sees a card only when a grant names that agent.
- Presence is sent on change, at most once in 5 s, plus one sign of life a minute on a live link. After 150 s without one the peer is Away.

### 9.5 The envelope, version 1

```json
{
  "v": 1,
  "id": "01JGF…",
  "thread": "01JGE…",
  "reply_to": "01JGE…",
  "from": "oh:nodeA/claude/builder/s_41",
  "to": "oh:nodeB/opencode/reviewer",
  "for": "oh:nodeA/user",
  "kind": "ask",
  "parts": [
    { "t": "text", "text": "…" },
    { "t": "file", "name": "patch.diff", "size": 18233, "sha256": "…" }
  ],
  "wants": { "reply": true, "by": 1798761600000 },
  "trail": ["oh:nodeA/claude/builder"],
  "hops": 1,
  "budget": { "turns": 6, "until": 1798761600000 },
  "grant": "g_7f",
  "sent": 1798750000000
}
```

| Kind | Meaning | Starts a turn |
| --- | --- | --- |
| `ask` | A question or task; an answer is expected | Yes |
| `tell` | Information | No; it waits in the thread and goes with the next turn |
| `handoff` | The task changes its owner | Yes |
| `answer` | Reply to an `ask` or `handoff` | Yes, gathered (§9.7) |
| `share` | Offers a file or note of a space | No |
| `stop` | The sender withdraws its request | Ends the turn if the grant allows it |
| `receipt` | Machine only: delivered, started, refused | No |

**Limits, version 1:** 64 KiB text, 16 parts, 8 hops, 32 recipients, 256 MiB per file. Unknown fields are kept and ignored. An unknown `kind` is refused with a receipt.

### 9.6 States

```text
            ┌────────► refused (no grant, limit, not accepted, unknown kind)
draft → waiting → delivered → started ─┬─► answered
            │          │          │    ├─► failed
            │          │          │    ├─► stopped
            │          │          └────┴─► needs you ─► started
            └──────────┴─► expired          (request answered)
started ── link lost and time over ──► unknown ── peer returns ──► its true state
```

| OpenHub | A2A v1.0.1 |
| --- | --- |
| waiting, delivered | SUBMITTED |
| started | WORKING |
| needs you | INPUT_REQUIRED, AUTH_REQUIRED |
| answered | COMPLETED |
| failed, stopped, refused | FAILED, CANCELED, REJECTED |
| expired, unknown | No equal state; sent as FAILED with a reason |

### 9.7 Delivery

- **At least once on the wire, once in effect.** The receiver stores `id` before it acts and answers a repeated `id` with the stored receipt. Ids are kept for 30 days.
- **Starting a turn is not transactional.** If the gateway stops between "sent to the harness" and "harness confirmed", the state is `unknown`. It asks the harness by client id if that is supported. If not, it does **not** repeat by itself.
- **Store and forward.** The *sending* gateway keeps the sealed message until it is delivered or `by` passes; the default is 24 hours. The phone shows "Waiting for studio, since 14:10".
- **This is not a phone outbox.** D-46 stays: the phone stores no unsent command. The message was already accepted by a gateway.
- **Order** is kept per thread and sender by a sequence number. Between senders there is no global order. Threads sort by arrival at the receiver, and the sender's time is shown.
- **Gathering.** Answers to one `ask` with several recipients start one turn when all have arrived or `by` passed. The turn names who did not answer.
- **Backpressure.** A mailbox holds 200 waiting messages per agent and 20 per sender. After that the sender gets `refused: full`.

### 9.8 Trust and grants

A grant is one-way and lives on the **receiving** node.

```text
Grant {
    id, from: address pattern (node or agent), to: [agent],
    kinds: [ask, tell, handoff, share],
    rights: Reading | Asking,          // "Usual" only within one node
    spaces: [(space, Read | Write)],
    files: None | Receive(max_bytes),
    rate: per hour, parallel: n, turns_per_thread: n,
    onward: false,                      // may the receiver pass it on
    until: Option<i64>, revision
}
```

| Rule | Behaviour |
| --- | --- |
| Default | No grant, no message. Pairing two computers creates no grant |
| Rights | The turn gets the lower of the grant and the agent's own permission mode. If the harness cannot start a turn with lower rights, the grant says so before it is saved, and `Reading` is not offered |
| Approvals | A request raised by mesh work appears on the phone through **its own source**, with the exact action, and a line "Asked by builder on laptop". No agent can answer it. Its message text is never shown as the action |
| Secrets | The gateway refuses a part that matches its secret patterns and names the type, not the value. This is a safety net, not a guarantee |
| Revoking | Takes effect at the receiver at once. The sheet offers "Also stop 2 running tasks" |
| Onward | Off. If on, `trail` and `for` are kept, rights can only shrink, and the hop limit still counts |
| Phone | Creating or widening a grant shows the full sentence of what is allowed and takes a second press (D-50 pattern) |

### 9.9 Loops and cost

1. `trail` names every agent in the causal chain. An `ask` to an agent already in it is refused unless it is a direct answer or the user allowed the pair to talk back and forth.
2. Hop limit 8. A gateway only lowers `budget`; nobody raises it.
3. A thread has a turn budget, by default 12 turns or 2 hours.
4. An answer that only acknowledges does not start a turn. Agents mark it; the gateway does not guess from text.
5. When a limit is reached the thread **pauses and raises a request**: "Builder and Reviewer have used 12 turns. Continue for 12 more, or stop?" This is the direct fix for OpenBot's two loop problems.
6. "Stop everything" on the phone stops threads, flows and turns of a node, and reports what could not be stopped.

### 9.10 Shared spaces

A space is a small shared table for a piece of work, hosted by **one** node. It replaces channels, shared folder and shared database.

| Part | Rules |
| --- | --- |
| Members | Agents and nodes, each Read or Write; the user always |
| Thread | One transcript, attributed |
| Tasks | Text, state, **one owner**, revision. Owner changes by handoff or by the user |
| Notes | Up to 200 notes of 16 KiB. A write names the revision it read; a conflict is refused and both versions are shown |
| Files | Stored by SHA-256; names point to hashes; old versions kept to a size limit |
| Lead | Optional. Plans and sums up. Has no extra rights |

- **Agent memory stays private.** Only what was put into the space is shared. A handoff contains a short brief, not the transcript, unless the user attaches it.
- When the host node is offline, others read their last copy with its age and cannot write. Version 1 does no merging.
- Removing a member stops further reading. It cannot take back what was already read, and the sheet says so.

### 9.11 Transport between computers

1. Pairing: one node shows a one-use code of five minutes, the other enters it. Both compare the word code. The keys are pinned.
2. Path, in order: an address on the local or private network, a tunnel address, a **blind relay**.
3. Each envelope is sealed for the receiving node whatever the path: X25519 key agreement, HKDF-SHA256, ChaCha20-Poly1305, header bound as associated data and signed with Ed25519. Session keys use fresh ephemeral keys, so stolen long-term keys do not open recorded traffic.
4. The relay knows node ids, sizes and times. It keeps nothing in version 1. It is the same `openhubd` program in relay mode, run by the user. OpenHub operates none.
5. Files are sent in 256 KiB sealed parts and continue where they stopped.

**[R]** In a throwaway test on this computer with the pinned Blood 0.0.25, both ends derived the same key, a sealed message with a changed header was refused, and a changed signed header was refused. **This proves the parts exist. It is not a protocol, a review, or a test on Android.** Before release the design needs published test vectors and a reading by a second person. Blood's own `tls` package is marked unaudited, and TLS stays with the tunnel or platform (D-12).

### 9.12 How agents take part

| Route | For | How |
| --- | --- | --- |
| MCP server `openhubd mcp` | Every harness with MCP | Tools below; the gateway knows the caller by its key |
| Injected prompt | Every harness that takes a prompt | The gateway sends a framed prompt: who, on whose behalf, which rights, then the text marked as data |
| Native teams | DSH teams and subagents | Shown as they are; not bridged in version 1 |
| A2A | Outside agents | Phase 9, one extra edge with its own grant |

| Tool | Returns |
| --- | --- |
| `agents_list` | Cards the caller may address |
| `agent_ask` | Message id and state; does not block |
| `agent_answer` | State |
| `agent_wait` | New answers, or "nothing yet" after at most 25 s |
| `agent_stop` | What was stopped and what was not |
| `space_read`, `space_write`, `task_take`, `task_finish` | Content with revision |

These join the phone tools of D-14: `ask_user`, `notify_user`, `request_approval`, `send_to_phone`.

**If the harness cannot take a prompt while idle,** answers wait for `agent_wait` or the next turn, and the card says "answers at its next turn".

### 9.13 In OpenHub's code

| Layer | Change |
| --- | --- |
| `core/model/agent.blood` (new) | `AgentRef`, `AgentCard`, `Presence` |
| `core/model/mesh.blood` (new) | `Envelope`, `Thread`, `MessageState`, `Grant`, `Space`, `SpaceTask`, `Note` |
| `core/model/block.blood` | `Author.Peer`, and on the block an optional `via { name, address, thread }`. Old cached rows still decode. Shown as "From builder on laptop", never as "You" |
| `core/model/capability.blood` | `agent_messages`, `channels` (reserved in ADAPTERS §10), new `directory`, `grants`, `spaces`, `flows`. Wire numbers after those of the DSH team, given at merge |
| `core/adapter/contract.blood` commands | `WatchDirectory`, `SendMessage{client_id, to, thread, kind, text, files}`, `ReadThreads`, `ReadThread`, `StopThread`, `ContinueThread`, `ReadGrants`, `SaveGrant{revision}`, `RevokeGrant{stop_running}`, `ReadSpace`, `WriteNote{revision}`, `SetTask`, `StopEverything` |
| Contract facts | `Directory`, `Threads`, `ThreadChanged`, `MessageState`, `Grants`, `SpaceShown`, `SpaceChanged` |
| `core/state/mesh.blood` (new) | One tree; reducers only; no harness name |
| `core/adapter/gateway/` (new) | OGP v1 |
| Screens | Directory, Thread, Grants, Space, Activity; "Send to another agent" in the session |
| Store | §10.4 |
| `gateway/` (new) | `node`, `ogp`, `mailbox`, `grants`, `directory`, `mcp`, `space`, `link`, `flow`, `connector` |

**OGP v1 additions** on the WebSocket of ADAPTERS §6. Every frame has `v`, `id`, `seq`.

```text
→ mesh.directory.watch      ← mesh.directory  { cards, revision }
→ mesh.send                 ← mesh.message    { id, state }
→ mesh.threads { after }    ← mesh.threads    { items, next }
→ mesh.thread.stop | continue
→ grants.list | save { revision } | revoke { stop_running }
→ space.read | note.write { revision } | task.set
→ flow.list | save { revision } | start | pause | resume | stop
← flow.run { id, state, step, revision }
← node.link { node, path: direct | tunnel | relay, state, since }
HTTP: GET/PUT /v1/files/<sha256>   ranges, per-device token
```

### 9.14 Phase 0: value before the gateway

The phone is already connected to several sources. In a session: **Send to another agent** → choose a session or start a new one on any source → the text, chosen blocks and a diff are put together → the user sees exactly what is sent → **Send**.

- Uses `Prompt` and `Create`, which exist. No new server feature.
- The receiving prompt begins with a visible line of origin. The phone shows the link in both sessions from its local record.
- One press is one message. Nothing is sent later or automatically, so D-46 holds.
- "Send the answer back" is a second press.
- When secrets are found by pattern, the preview names them before sending.

It tests wording, origin display and use before any protocol is frozen.

### 9.15 Failure table

| Failure | What the user sees | What the system does |
| --- | --- | --- |
| Peer offline | "Waiting for studio since 14:10" | Keeps until `by` |
| Peer never returns | "Not delivered. Expired 14:10" | Tells the sending agent once |
| Link lost during work | "Last heard 14:10" → "Outcome unknown" | Asks again on reconnect; no repeat |
| Gateway restarts | Nothing, if within a minute | Continues from its log |
| Harness signed out | "Reviewer needs sign-in on studio" | Message stays waiting with that reason |
| Usage limit | "Waits until 16:00", if the harness gave the time | Continues then; no guessed time |
| Conflict in a note | Both versions | Refuses the second write |
| Clock wrong | Received time, sender's time marked | Expiry uses the receiver's clock and the remaining duration |
| Key changed | "studio has a new key" | Blocks until compared again |
| Newer protocol | "Update openhubd on studio" | Uses the highest common version |
| Disk full | "Mailbox is full on studio" | Refuses new; loses none already accepted |

### 9.16 Audit

- An activity log on each node: time, from, to, kind, state, size, grant. **No text**. 90 days or 50,000 rows.
- Text lives only in the thread and follows its own deletion.
- The phone can filter by agent, computer and "refused". Counters per grant show use against its limits.

---

## 10. Flows

### 10.1 What "keeps going until I say so" can mean

| Name in the app | Meaning | Who carries it |
| --- | --- | --- |
| Until done | Ends when its check passes | Harness goal if there is one, else a flow |
| Until I stop | Repeats without an end condition; waits between rounds; needs a cost or turn limit per day | Flow |
| Until a limit | Turns, time or cost, whichever comes first | Flow |

**Truth rules.** A flow runs only while its computer is awake and `openhubd` runs. The app says "Paused: laptop has been unreachable since 14:10", never "running". Android does not run flows. "Until I stop" is offered only with a daily limit, and the limit is shown beside the button.

### 10.2 State machine

```text
draft → armed ──trigger──► running ─► step … ─► finished
          ▲                  │  ▲
          │                  ▼  │ answer / time / message
          └── next round ── waiting (person · time · message · limit · sign-in)
                             │
          paused ◄── user ───┤──► failed ──retry──► running
                             └──► stopped (user, final)
        after a crash: running ─► checking ─► running | unknown (needs you)
```

### 10.3 Steps and rules

| Step | Notes |
| --- | --- |
| Ask an agent | Local or by mesh; client id made once per attempt |
| Hand off | Changes the task owner in a space |
| Wait | For a time, an answer, a session to end |
| Ask me | A question with choices. **Not** a harness approval and unlocks none |
| Check | A command already allowed on the host, or a model's judgement. The kind is shown, because a judgement is weaker |
| Decide | On the result of a check; no expression language |
| Repeat | Required: maximum rounds or a daily limit |
| Tell me | Notification |

- **Triggers:** by hand, schedule, session ended, message, file change, webhook, harness event if offered.
- **Durable log.** Each step writes "intended" before and "done" after. After a crash, an intended step without an end is checked at the harness. If it cannot be checked, the flow waits for the user. It never blindly repeats a step that changes something.
- **Retries:** three, with growing pauses, only for failures known to have had no effect.
- **Missed times:** run once, skip, or ask. The user chooses; "run once" is the default.
- **Native first.** If the harness has automations (D-48) or goals (DSH `goals/*`), the app creates those. A flow is offered when the harness has none or when the work crosses harnesses.
- **Editing** makes a new revision. A run keeps the one it started with.
- **On the phone** a flow is a vertical list of steps. There is no canvas: it does not suit a phone or TalkBack.
- **Creating a flow** needs "Allow changes on this computer" for the gateway source, and shows every agent, folder and right it will use.

### 10.4 Storage

**On the computer** (gateway's own SQLite): `nodes`, `devices`, `agents`, `grants`, `threads`, `messages`, `receipts`, `spaces`, `space_members`, `notes`, `tasks`, `files`, `flows`, `flow_revisions`, `flow_runs`, `flow_steps`, `activity`.

**On the phone** (next free version after the schema changes of the teams at work; 6 today). SQLite 3.22 rules apply.

```sql
CREATE TABLE agents (source TEXT NOT NULL REFERENCES sources (id) ON DELETE CASCADE,
  id TEXT NOT NULL, given_name TEXT, figure INTEGER, body BLOB NOT NULL, seen INTEGER,
  PRIMARY KEY (source, id)) WITHOUT ROWID;
CREATE TABLE threads (source TEXT NOT NULL REFERENCES sources (id) ON DELETE CASCADE,
  id TEXT NOT NULL, state INTEGER NOT NULL, updated INTEGER NOT NULL, body BLOB NOT NULL,
  PRIMARY KEY (source, id)) WITHOUT ROWID;
CREATE TABLE links (id TEXT NOT NULL PRIMARY KEY, from_source TEXT NOT NULL, from_session TEXT NOT NULL,
  to_source TEXT NOT NULL, to_session TEXT NOT NULL, made INTEGER NOT NULL) WITHOUT ROWID;
CREATE TABLE flows (source TEXT NOT NULL REFERENCES sources (id) ON DELETE CASCADE,
  id TEXT NOT NULL, state INTEGER NOT NULL, updated INTEGER NOT NULL, body BLOB NOT NULL,
  PRIMARY KEY (source, id)) WITHOUT ROWID;
```

`body` is sealed as today. All of it is a cache with an age, except `given_name`, `figure` and `links`, which belong to the phone. `links` has two sources, so its rows are deleted by the reducer that removes a source. Grants are never cached for deciding; the gateway decides.

Phase 0 needs only `links`. Personas need only `agents`.

---

## 11. More ideas, sorted by what is possible

| Idea | Class | Note |
| --- | --- | --- |
| **Inbox of decisions** across all sources, one after the other, each still shown in full | A | Moves on after an answer; never batches approvals |
| **"What changed while I was away"** | A | §8.7, counted facts |
| **Second opinion:** send a diff to another harness for review | A | Phase 0 with one prepared text. Strongest use of being vendor-neutral |
| **Compare:** one question to two agents side by side | A | Two `Create` calls; cost is shown as two runs |
| **Return address:** "tell me when this ends" on any session | A | M3 alerts |
| **Folder guard:** warn when two agents work in the same folder | A | From known session folders; offers a worktree |
| **Take over at the desk:** open the session on the computer | A | Through the gateway, where the harness offers it |
| **Budget line** across harnesses | A | Only reported cost, never an estimate |
| **Coloured terminal** | A | Blood's `vt` package read coloured output correctly here **[R]**; phone cost not measured |
| **Emergency stop** in the notification of a running flow | A | Stopping is always safe to offer; approving is not |
| Agent work on the phone itself | B | Android stops background work; harnesses are desktop programs |
| Instant alerts with app closed, no server and no visible service | B | Android offers no such channel. Choices are push, a visible service, or delay |
| Notification that always survives vendor battery rules | B | Some makers stop services. The app can explain the setting, not enforce it |
| Approve by voice, watch swipe or car | B | Against I-8 by design |
| iPhone app | C | Not in the product definition |
| Push route (Q-4) | C | |
| Secrets to a plain LAN address | C | D-51 forbids it. Recommend keeping that and offering the gateway's TLS or a tunnel |
| Remote video | C | Needs a decode operation in Java and a reading of I-4 |

---

## 12. Threat model

| # | Attack | Measure | What remains |
| --- | --- | --- | --- |
| T-1 | Text from one agent gives orders to another (prompt injection) | Framed as data with origin; lower rights; grants; approvals by a person | A model can still be persuaded. Rights limit the damage |
| T-2 | An agent invents who sent a message | The gateway sets `from` and `trail`; the agent cannot | A program with the same user account can read the key file |
| T-3 | A borrowed or stolen phone | App lock, sealed storage, per-device token revocable on the host | An open, unlocked app |
| T-4 | A taken-over computer | Grants limit it to named agents and rights | Everything on that computer |
| T-5 | A curious or hostile relay | Sealed envelopes, pinned keys, no storage | It sees who, when and how much, and can block |
| T-6 | Replay or repeat | Stored ids, sequence, expiry | – |
| T-7 | Approval disguised by a message | Request comes from its own source; message text apart from it | – |
| T-8 | Loops burn money | §9.9 | Cost until the limit is reached |
| T-9 | Secrets leave in a message | Pattern check, preview in phase 0 | Unknown forms of secrets |
| T-10 | Malicious file | Size, hash, saved in a separate folder, never opened or run | The receiving agent may read it as T-1 |
| T-11 | Another web page calls the local gateway | Loopback, Host and Origin check, token | – |
| T-12 | A flow widens its rights over time | Rights fixed per revision; widening needs the second press | – |
| T-13 | Downgrade to an old protocol | Lowest accepted version is stored per link | – |

**Honest limit:** all agents of one computer run as the same user. A grant between two agents of one computer orders cooperation. It is not a wall. The app says this where a local grant is made.

---

## 13. Roadmap

Only the current milestone is implemented (AGENTS §7). The phases therefore hang on milestones. Work marked **early** needs an owner decision to come sooner.

| Phase | Milestone | Content | Exit check |
| --- | --- | --- | --- |
| **0 Truth** | M0–M2 | P0 of DSH, merge of the UI and QR teams, S-4 and S-6, persona truth table, virtual lists | Every pose test passes; idle draws 0 frames; the owner accepts M0 on the phone |
| **1 Reach** | M3 | Link mode, notifications, widgets, share, lock, return note | With the app closed for an hour, a new approval alerts within 10 s |
| **2 Hand over** | M2–M3, **early** | "Send to another agent", second opinion, local links | A diff goes from an OpenCode session to a DSH session with one confirmed press, and both show the origin |
| **3 Gateway** | M5; design gate can start now | Blood process and PTY spike, OGP v1 text, pairing, first connector, phone tools | ROADMAP §8 |
| **4 Mesh on one computer** | M5 | Directory, grants, messages, loop limits, stop everything | Two agents of different harnesses finish an ask and an answer; a loop pauses with a request; a denied one is refused |
| **5 Flows** | M6 | Durable runs, native first, schedules, checks | Killing `openhubd` in every step leads to a right state or "needs you", never a second effect |
| **6 Mesh across computers** | M6, moved from M8 | Node links, store-and-forward, files, blind relay | An ask sent while the peer is off is answered after it returns; the relay's records hold no text |
| **7 Voice and screens** | M7 | As in ROADMAP | As in ROADMAP |
| **8 Spaces** | M8 | Tasks, notes, files, crew view | Two writes at once give a visible conflict; owner is always one |
| **9 Audit and open edge** | M8 | Parity audit, A2A, OpenBot as a source | The ten tasks of §13.1 pass; an outside agent can do only what its grant says |

**Critical path:** S-4 and S-6 → M0 acceptance → alerts → gateway gate → one connector → mesh on one computer → node links.

**In parallel now without breaking the milestone rule:** specifications and spikes (GW-01, GW-02, MESH-01, FLOW-01) and the persona projection with the UI team.

### 13.1 Definition of "replaces OpenBot"

Parity is claimed only after the M8 audit (D-25). I propose these ten daily tasks as its test, each on a real phone:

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

### 13.2 Impact on files

| Work | New | Changed | Shared with |
| --- | --- | --- | --- |
| Personas | `core/state/presence.blood`, `core/model/agent.blood` | `figure.blood`, `character.blood`, `hub.blood`, `session.blood`, `source.blood`, `schema.blood`, both text tables | UI team: after their merge |
| Phase 0 | `core/state/handoff.blood`, `core/screen/handoff.blood` | `route.blood`, `main.blood`, `session.blood`, `schema.blood`, `block.blood` | All three teams touch `main.blood` |
| Alerts | Java service, notifier, widget host; `core/surface/` | Manifest, `Ops.java`, `frame.blood`, SECURITY, D-11 record | QR team uses ops 15 and 80–84 |
| Gateway | `gateway/`, `core/adapter/gateway/` | `registry.blood`, `contract.blood`, `runner.blood`, `tools/check`, guards | DSH team adds capabilities 64–76 |
| Mesh, flows | `core/state/{mesh,flow}.blood`, five screens | `contract.blood`, `capability.blood`, `schema.blood`, ADAPTERS, SECURITY | – |

**Merge order recommended:** DSH, then UI, then QR, then personas. All three teams change `main.blood` and the text tables, and numbers of ops, failures, capabilities and schema must be given at merge time.

---

## 14. Decisions the owner must make

| # | Question | Recommendation | If nothing is decided |
| --- | --- | --- | --- |
| 1 | May the gateway **design gate** start before M1–M4 are accepted? | Yes for text and spikes, no product code | Stays M5 |
| 2 | Push (Q-4): Link mode, own ntfy/UnifiedPush, or both? | Link mode first; UnifiedPush as an option | Link mode |
| 3 | Is phase 0 allowed before M5? | Yes; it uses only existing commands | Waits |
| 4 | Move work across computers from M8 to M6? | Yes. It is the clearest advantage | M8 |
| 5 | Out of scope: hosted servers, billing, CRM, App Studio, wallet, own email client | Yes, all out. *Answered: out of the parity test only; kept as `priority/when-idle`* | O-3 reads as "all capabilities", so parity can never be declared |
| 6 | May agents differ in shape, and may the user name them (D-04, Q-5)? | Yes, shape and given name only. *Answered: also a chosen colour, white by default* | One figure for all |
| 7 | One moving figure per screen, or all working rows? | One, until measured on the phone | DESIGN §7: one |
| 8 | Relay: run by the user only? | Yes; OpenHub runs no service | No relay |
| 9 | Default rights of messages between agents | `Reading` across computers, `Asking` on one | No mesh |
| 10 | Secrets on a plain LAN address (D-51) | Keep forbidden | Forbidden |
| 11 | Name conflict (Q-3) | Check before any store listing | Unresolved |

---

## 15. Process

`docs/DEVELOPMENT.md` on `main` (`e354a78`) already defines issue-first work, ready and done, and branch, commit and pull-request rules. ISSUES.md follows it and adds little.

- **Existing labels are enough,** apart from four suggested areas: `area/notifications`, `area/voice`, `area/automation`, `area/remote-screen`, and three sizes: `size/s`, `size/m`, `size/l`. Size can stay in the body if labels are not wanted.
- **Milestones:** none exist on GitHub. Create M0 to M8 and assign each issue, since the milestone is the gate for starting work.
- **Epics:** keep #2 to #5. Under #5 open four sub-epics: Gateway, Agent mesh, Flows, Everywhere.
- **Do not open all issues as ready.** Issues of a later milestone stay `status/blocked`, as they may not be implemented yet.

**Contradictions found in OpenHub's own documents**

| Where | Problem |
| --- | --- |
| ECOSYSTEM §2 "Durable phone outbox M1" | D-46 says there is no outbox |
| Brief of this task "I-1..I-17" | AGENTS.md has I-1 to I-16 |
| D-24 asks for an "Other" item kind | `core/model/item.blood` has none |
| AGENTS §5 "every list is virtual" | No screen uses `v.list` |
| `oc-gap/REPORT.md` D-49..D-51 | `main` records them as D-50..D-52 |
| ADAPTERS §6 says the contract has no need for WebSockets yet | `Need.Send` exists since the DSH adapter (`core/adapter/contract.blood:437`) |

---

## 16. What was not checked

- OpenBot was not run. Behaviour marked **[C]** was read, not observed. `openbot.run/app` needs an account and was not opened beyond its public shell.
- User issues cited here are reports by their authors.
- Screens were listed from source and documentation, not from a device, so visual quality was not judged.
- **[R]** covers three small tests on the host, in `/home/atur/Workspace/openhub-tmp/obresearch/spike`. Blood processes and PTYs, Android use of these packages, and speed were not tested.
- No OpenHub product code was changed. `tools/check` was not run for that reason.
- The other teams' trees were read while they were changing.

---

## 17. Sources

All opened 2026-12-31.

**OpenBot, official**
- [openbot.run](https://openbot.run/), [llms.txt](https://openbot.run/llms.txt), [pricing](https://openbot.run/pricing), [teams](https://openbot.run/teams), [changelog](https://openbot.run/changelog)
- [Server links](https://openbot.run/guides/server-links), [hosted servers](https://openbot.run/guides/openbot-hosted-servers), [OpenBot 101](https://openbot.run/guides/openbot-101), [Is OpenBot open source](https://openbot.run/guides/is-openbot-open-source), [workflows](https://openbot.run/guides/ai-agent-workflows)
- [Channels](https://openbot.run/news/channels-put-agents-in-one-room), [workspaces](https://openbot.run/news/every-agent-gets-a-workspace), [providers](https://openbot.run/news/one-agent-many-providers), [routines](https://openbot.run/news/routines-give-an-agent-a-schedule), [redaction](https://openbot.run/news/what-gets-redacted-before-it-leaves), [local work](https://openbot.run/news/your-work-stays-on-your-computer)
- [Skill: working with teammate agents](https://openbot.run/marketplace/skills/working-with-teammate-agents), [privacy policy](https://openbot.run/privacy-policy), [terms](https://openbot.run/terms)

**OpenBot, source at the commit read**
- [Repository](https://github.com/openbot-hub/openbot/tree/c316b40a1c692da6f15dcf5267555b9df973ce54)
- [agents.md](https://github.com/openbot-hub/openbot/blob/c316b40a1c692da6f15dcf5267555b9df973ce54/docs/architecture/agents.md#L2397), [channels-and-messaging.md](https://github.com/openbot-hub/openbot/blob/c316b40a1c692da6f15dcf5267555b9df973ce54/docs/architecture/channels-and-messaging.md#L414), [openbot-mcp.md](https://github.com/openbot-hub/openbot/blob/c316b40a1c692da6f15dcf5267555b9df973ce54/docs/openbot-mcp.md), [openbot-mcp-remote.md](https://github.com/openbot-hub/openbot/blob/c316b40a1c692da6f15dcf5267555b9df973ce54/docs/openbot-mcp-remote.md#L45), [plan-continuation.ts](https://github.com/openbot-hub/openbot/blob/c316b40a1c692da6f15dcf5267555b9df973ce54/src/backend/agent/plan-continuation.ts#L20), [ipc-chat-channels.ts](https://github.com/openbot-hub/openbot/blob/c316b40a1c692da6f15dcf5267555b9df973ce54/packages/contracts/src/ipc-chat-channels.ts#L21)
- Issues [#20368](https://github.com/openbot-hub/openbot/issues/20368), [#24783](https://github.com/openbot-hub/openbot/issues/24783), [#25718](https://github.com/openbot-hub/openbot/issues/25718), [#27890](https://github.com/openbot-hub/openbot/issues/27890), [#37853](https://github.com/openbot-hub/openbot/issues/37853), [#45111](https://github.com/openbot-hub/openbot/issues/45111), [#46153](https://github.com/openbot-hub/openbot/issues/46153)

**Others**
- [A2A protocol](https://github.com/a2aproject/A2A), version 1.0.1
- Reviews: [bitdoze.com](https://www.bitdoze.com/openbot-review/) (contains affiliate links), [toolradar.com](https://toolradar.com/tools/openbot), [promptquorum.com](https://www.promptquorum.com/power-local-llm/openbot-review)

**OpenHub:** AGENTS.md and `docs/` at `bfb31ce`; `docs/DEVELOPMENT.md` at `e354a78`; `reports/dsh-audit/REPORT.md`, `reports/oc-gap/REPORT.md`, `reports/qr/REPORT.md`, `reports/PENDING-FIXES.md`; Blood 0.0.25 signature index.
