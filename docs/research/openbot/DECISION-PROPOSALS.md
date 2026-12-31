# Decision proposals D-90 to D-107

> **Status, 2026-12-31.** The owner answered some of these. The accepted text is in [DECISIONS.md](../../DECISIONS.md); the text below is the proposal as it was written.
>
> | Proposal | Answer |
> | --- | --- |
> | D-90 | Changed. The listed parts are not in the parity test but stay wanted, free, with the label `priority/when-idle` |
> | D-92 | Changed. An agent may also have a colour that the user chooses, white by default |
> | D-93, D-100, D-101, D-106 | Accepted |
>
> For every other proposal, look in DECISIONS.md. If it is not there, it is not in force.

Written 2026-12-31 for epic `aturzone/openhub#5`. An accepted proposal is copied to `docs/DECISIONS.md` with its date (issue DOC-04). Section numbers refer to [REPORT.md](REPORT.md).

**The owner had to answer:** D-90, D-91, D-92, D-93, D-96, D-100, D-101, D-102, D-105, D-106. The others are engineering and follow from them.

| Id | In one line | First needed |
| --- | --- | --- |
| D-90 | What parity with OpenBot includes | Now |
| D-91 | Figures show facts only; one moves per screen | M1 |
| D-92 | Agents differ by shape; the user names them | M2 |
| D-93 | The gateway carries mesh and flows; its design may start now | Now |
| D-94 | Addresses and identity of computers | M5 |
| D-95 | Message format, states and delivery | M5 |
| D-96 | One-way grants; nothing open by default | M5 |
| D-97 | Approvals and secrets never travel between agents | M5 |
| D-98 | Loops pause with a request | M5 |
| D-99 | Spaces instead of channels and shared folders | M8 |
| D-100 | Sealed links between computers; the user runs any relay | M6 |
| D-101 | Handover by the phone before the gateway | M2 |
| D-102 | Flows run on the computer; three honest run rules | M6 |
| D-103 | Harness automations first; durable log; no blind repeat | M6 |
| D-104 | Terminal emulator from Blood's `vt` package | M4 |
| D-105 | Remote video stays behind the M7 gate | M7 |
| D-106 | Link mode first, UnifiedPush as an option | M3 |
| D-107 | Every message shows its origin | M2 |

---

### D-90 What parity with OpenBot includes

*Changed by the owner, 2026-12-31: "out of scope" below now means "not in the parity test". The parts are kept in the idle backlog ([DEVELOPMENT.md](../../DEVELOPMENT.md) §7).*

**Proposal.** Parity means that the ten daily tasks of §13.1 work on a phone. Out of scope: hosted servers, billing, CRM, an app builder, a wallet, an own email client, an own marketplace. If a harness has one of these, OpenHub shows what the harness reports.

**Why.** O-3 says "all OpenBot capabilities". Read literally, it includes a hosting business. Parity could then never be declared, and work would go to things that do not help control agents.

**Other options.** Everything (no end in sight); no parity goal (contradicts O-3).

**Effect.** O-3 and ECOSYSTEM §2 get a list of exclusions.

### D-91 Figures show facts only; one moves per screen

**Proposal.** One pure function turns reported facts into a pose (§8.2). A source that is not live always gives "Away". Only the pose "Working" loops, and at most one figure per screen moves: the open session, else the first working row when nothing needs the user.

**Why.** I-10 and I-12. S-6 still fails, so several loops in a scrolling list are a risk nobody has measured. A change of posture carries more life than constant movement.

**Other options.** All working rows move, as the UI team's tree does now. This can be allowed later by a measurement on the acceptance phone.

**Effect.** Clarifies DESIGN §7. Coordinate with D-70 to D-79.

### D-92 Agents differ by shape; the user names them

*Changed by the owner, 2026-12-31: "No colour" below no longer holds. The user may choose a colour; the default is white, and colour never shows a state.*

**Proposal.** A stable hash of the agent id picks head, eyes and desk object. The user may choose another and give a name; both stay on the phone. No colour, invented name or character trait.

**Why.** People recognise a constant shape. D-04 and Q-5 limit personality to mark, colour and hints of a *harness*; an *agent* is something else.

**Other options.** One figure for all, which is simpler but makes a crew of equal faces.

**Effect.** Answers Q-5 for agents. New table `agents`.

### D-93 The gateway carries mesh and flows; its design may start now

**Proposal.** Agent messages, spaces, flows and links between computers live in `openhubd`. The phone shows and decides. The design gate of M5 (texts and throwaway spikes) may be worked on before M4 is accepted. Product code may not.

**Why.** A phone sleeps, and Android stops background work. Alerts, more harnesses, the mesh and flows all wait for this one program.

**Other options.** The phone as switchboard, which stops when it sleeps. A cloud service, which D-25 excludes.

**Effect.** An exception to AGENTS §7 for specifications only.

### D-94 Addresses and identity of computers

**Proposal.** Each `openhubd` has an Ed25519 key. Addresses are `oh:<node>/<source>/<agent>[/<session>]`. Agents use short handles that resolve only within their grants. Unknown and forbidden names get the same answer. Local discovery may suggest an address but never creates trust.

**Why.** Names of computers and IP addresses change and can be faked.

**Effect.** New `core/model/agent.blood`.

### D-95 Message format, states and delivery

**Proposal.** Envelope version 1 of §9.5 with the kinds ask, tell, handoff, answer, share, stop, receipt. States of §9.6, including "unknown". At least once on the wire, once in effect. When it is not known whether a turn started, the gateway does not repeat it. The sending gateway keeps messages for an absent receiver, by default for 24 hours.

**Why.** D-46 already chose truth over convenience on the phone. This is not a phone outbox: a gateway accepted the message.

**Other options.** A2A inside. Its task model fits, but it has no grants, trail or "unknown". It stays an outer edge with a mapping.

### D-96 One-way grants; nothing open by default

**Proposal.** The receiving computer holds grants: from whom, to which agents, which kinds, which rights, files, rate, onward or not, until when. Between computers the default for a new grant is `Reading`, on one computer `Asking`. Rights are never higher than those of the receiving agent. Creating or widening one takes a second press.

**Why.** OpenBot's links open everything in both directions, and its guide says that a link is not a security wall.

**Limit.** On one computer all agents run as the same user. A local grant gives order, not protection, and the app says so.

### D-97 Approvals and secrets never travel between agents

**Proposal.** An approval raised by the work of another agent goes to the phone through its own source, with the exact action. No agent may answer it. Text of a message is never shown as the action. Parts that look like secrets are refused with their type.

**Why.** I-8 and I-9.

**Effect.** New text in SECURITY §7 and §11.

### D-98 Loops pause with a request

**Proposal.** Each message carries its trail. At most 8 hops; by default 12 turns or 2 hours per thread. At the limit the thread pauses and asks the user. "Stop everything" exists for each computer and reports what it could not stop.

**Why.** OpenBot's users report an endless loop (#20368) and a silent stop (#24783).

**Effect.** The defaults are guesses and are revised after use.

### D-99 Spaces instead of channels and shared folders

**Proposal.** A space holds a thread, tasks with one owner each, notes with revisions, and files by hash. One computer hosts it. Others see their last copy with its age and cannot write while it is away. Agent memory stays private.

**Why.** One idea to learn in place of four. No merging in version 1, because a wrong merge is worse than a refused write.

### D-100 Sealed links between computers

**Proposal.** Two gateways pair by a one-use code and comparison of a word code. Envelopes are sealed for the receiver on every path. The path is direct, tunnel or relay, in that order. The relay is a mode of `openhubd` that the user runs. OpenHub runs no service. This moves from M8 to M6.

**Condition.** Test vectors, a second implementation in the tests, and a reading by a second person before release.

**Why.** It is the clearest advantage over OpenBot. Host tests of Blood 0.0.25 show that the needed functions exist and work together; they prove nothing about the protocol.

### D-101 Handover by the phone before the gateway

**Proposal.** The phone may put text, chosen blocks and a diff of one session into a prompt for another source. The user sees exactly what is sent and presses once per message. Nothing is sent later or by itself. The link is kept in the table `links`.

**Why.** It needs only commands that exist, helps at once, and shows how people use it before a protocol is fixed.

**Effect.** Allowed before M5.

### D-102 Flows run on the computer; three honest run rules

**Proposal.** "Until done", "Until I stop" and "Until a limit". "Until I stop" needs a daily limit. When the computer cannot be reached, the app says "Paused", not "running". The app never says that an agent works without end.

**Why.** Nothing runs on a sleeping computer. OpenBot also stops, after 30 follow-up turns.

### D-103 Harness automations first; durable log; no blind repeat

**Proposal.** Where a harness has schedules or goals, OpenHub makes those. A flow is for the rest and for work across harnesses. Each step is logged before and after. After a crash, a step that changes something is checked or put to the user, never repeated blindly.

**Why.** D-48 already runs native automations. Two schedulers for one job would run it twice.

### D-104 Terminal emulator from Blood's `vt` package

**Proposal.** Vendor `pkg/vt` unmodified at the pinned commit (I-13, I-14) for both adapters, after a measurement on the phone.

**Why.** It closes OpenCode P2-5 and DSH P2-4. In a host test it read coloured lines and their styles correctly. Memory, frame time and APK size are not known.

### D-105 Remote video stays behind the M7 gate

**Proposal.** No work on remote video before a spike compares still pictures with decoding through the Android SDK, and before I-4 is read for a video surface: Java may decode bytes; it decides nothing.

**Why.** OpenBot shows its remote desktop in a WebView, which I-1 excludes here.

### D-106 Link mode first, UnifiedPush as an option

**Proposal.** M3 ships Link mode. From M4 the user may add a UnifiedPush route. Content is sealed, so the route learns only that something happened. No Google service is required.

**Why.** Answers Q-4. OpenBot depends on Google's service on Android.

**Cost.** Link mode shows a permanent notification and uses battery (P-12).

### D-107 Every message shows its origin

**Proposal.** `Author` gets `Peer`, and a block an optional `via` with name, address and thread. Text of another agent never appears as "You". Older cached rows still open. Until the gateway exists, D-101 uses a first line in the prompt and the local link.

**Why.** Today a prompt sent for another agent looks like the user's own words. That breaks I-10.
