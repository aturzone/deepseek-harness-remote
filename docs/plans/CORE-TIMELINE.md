# Timeline of all core work

Written on 2026-12-31 for version `0.0.15`. It covers everything that is left until the last milestone. It is a plan, not a promise: [ROADMAP.md](../ROADMAP.md) stays the only place that says what a milestone needs, and only the owner accepts one.

**Owner-approved checkpoint direction (D-154, 2027-01-02).** G00 passed independent review on candidate
`G00-R2`; the owner authorized G01 only. The first product release requires complete applicable support
for OpenCode, DeepSeek Harness, Codex, Pi and Claude Code. The approved implementation/review sequence is
G00→G13 as recorded in D-154 (G01 lifecycle/selection correctness; G02 persistent domain/migration;
G03 catalogs/capabilities/command contracts; G04 gateway/OGP design proof; G05 managed gateway/enrollment;
G06 agent services/UI/OpenCode; G07 DeepSeek Harness; G08 Codex; G09 Atlas continuity proof; G10 native Pi
RPC; G11 Claude Code; G12 five-harness acceptance; G13 independent final audit). Each stage stops for
independent review. This does not claim M0 passed and does not change the `0.0.1x` version rule; the
existing milestone table below remains the reference for M0–M8 acceptance and obligations.

## 1. Overview

"Expected" is what we plan with. "Early" and "late" show how unsure it is. Weeks count from Monday 2027-01-04, and a phase starts when the one before it is accepted.

| Phase | The owner gets | Weeks | Expected | Early | Late | Waits for |
| --- | --- | --- | --- | --- | --- | --- |
| **0.0.15** | Characters, step cards, switch and search field in their final form | – | 3 Jan 2027 | 31 Dec | 8 Jan | A look at it on the phone |
| **M0** Design on the phone | Smooth scrolling, right Persian text, first widget | 4 | **29 Jan** | 15 Jan | 26 Feb | Two faults in the drawing engine (§4) |
| **M1** Hub | Your own DSH server, every day | 2 | **12 Feb** | 22 Jan | 19 Mar | M0, your server |
| **M2** Session | A full day of work without a browser; dictation | 3 | **5 Mar** | 5 Feb | 23 Apr | M1 |
| **M3** Everywhere | Alerts with the app closed, widgets, lock; **first public release** | 4 | **2 Apr** | 26 Feb | 4 Jun | M2, a battery measurement |
| **M4** Second harness | OpenCode accepted, push, read aloud | 3 | **23 Apr** | 12 Mar | 2 Jul | M3 |
| **M5** Gateway | **Claude Code, Codex, Gemini**, then the others; agents that write to each other | 9 | **25 Jun** | 23 Apr | 1 Oct | M4, your approval of the protocol |
| **M6** Tools and automations | Flows, management of tools, links between computers | 7 | **13 Aug** | 28 May | 10 Dec | M5 |
| **M7** Voice and screens | Live conversation, browser and desktop | 9 | **15 Oct** | 9 Jul | 10 Mar 2028 | M6 |
| **M8** Together | Spaces and channels, meetings, parity audit | 7 | **3 Dec** | 13 Aug | 19 May 2028 | M7 |

**What decides the date** is not how fast code is written. It is, in this order: the two faults in the engine, your acceptance on the phone, and the security reading of the gateway.

```text
engine faults ─► M0 ─► M1 ─► M2 ─► alerts (M3) ─► M4 ─► gateway gate ─► first connector ─► mesh ─► links ─► M7 ─► M8
                 ▲                    ▲                     ▲
            your phone        battery measurement     second reader
```

**The next four weeks**

| Week | Main work | Beside it |
| --- | --- | --- |
| 4–8 Jan | GPU timestamps for the slow cards (D-33); small example for mixed text (D-34). Both go upstream as issues | `0.0.15` on the phone: colour switch, switch, search, light, Persian, 200% |
| 11–15 Jan | Decide the way out of both faults (§4). Notch and thread spikes (S-1, S-3) | `tools/measure/`; Noise vectors for the gateway protocol |
| 18–22 Jan | First widget: display list, host, painter | TalkBack by a person; TLS and macOS spikes for the gateway |
| 25–29 Jan | Measure P-3, P-5, P-7, P-9. M0 record, then your decision | Fixtures from your DSH server, with your permission |

## 2. Where we stand

| | State on 2026-12-31 |
| --- | --- |
| **Blood** | 229 files, about 71,600 lines in `core/` before wave 3. It holds every screen, every state and every adapter |
| **Built, not accepted** | OpenCode and DSH adapters, 27 screen files, sign-in, QR scanner, sessions, approvals, files, terminals, automations, tools, search, handover to another agent, characters, donut |
| **Built for a later milestone already** | Much of M1, M2 and M4 exists, by the owner's order to finish each harness in depth. This is why M1, M2 and M4 are short here |
| **Harnesses** | OpenCode and DSH work. The others have only their marks: no protocol, no inventory |
| **Not there at all** | `gateway/`, `core/surface/`, widgets, notifications, services, dictation, read aloud, tablet design |
| **Milestones accepted** | **None.** M0 is open |

**Unproven**

| Open point | What it means |
| --- | --- |
| Scrolling (S-6, D-33) | 26 to 29 frames in a second on the test phone, when cards have a filled ground. The GPU sets the pace. The ground is now drawn in a cheaper way (D-127); whether that helps the phone is not known |
| Mixed Persian and Latin text (S-4, D-34) | The last line of a wrapped paragraph had another order than Android's. Right on the host since D-130; not seen on the phone |
| S-1 notch, S-3 threads | Never run |
| Pictures of screens in tests | The build computer has no renderer. Layout is tested, the look is not |
| Phone | Light mode, 200%, TalkBack, reduced motion, landscape and most DSH functions were not checked on it |
| The owner's own servers | Not tried. Only isolated test servers were |

## 3. The phases

Each phase ends with the acceptance list of [ROADMAP.md](../ROADMAP.md) and a dated record in `docs/acceptance/`. Here is what has to be made.

### M0 — Design on the phone (4 Jan to 29 Jan)

| Deliver | Accepted when | Blocked by |
| --- | --- | --- |
| Components finished: wave 3 parts on a phone, faults repaired | Owner approves shape, colour, type and motion in light, dark, English and Persian | – |
| Frame pace: cause, then a fix | P-5: at most 1% of frames over budget, on 1,000 rows | Drawing engine |
| Text in both directions | All seven rows of S-4 match Android | Drawing engine |
| S-1 and S-3 | A recorded result for each | S-6 for the animation part |
| Attention widget: `core/surface/`, display list, Java host and painter | On the phone, with its time, light and dark | – |
| `tools/measure/` | P-3, P-5, P-7, P-9 measured in a release build | – |
| Pictures of screens in tests, if a renderer can be set up | Two runs give the same picture | Tools on the build computer; not a condition of M0 |

### M1 — Hub (1 Feb to 12 Feb)

- The owner's own DSH server: pairing, history, approvals, no prompt sent twice. Real traffic is recorded without secrets.
- What the DSH work left open and is possible: a notice before the 30 days of a sign-in end; a session that begins with more than 1 MiB; watching the result of a running tool. Everything of its list P3 answers 404 as shipped and stays absent (D-55). Two things of P2 are open: the settings (P2-6) wait for the owner, because reading one means receiving all of them, also keys (D-60); feedback, cards and teams (P2-7) wait until the server says what a team is and what feedback sends along.
- P-1 to P-7 and P-9 to P-11 measured.

**Accepted when** journeys 1, 2 and 5 pass on the owner's phone with the owner's server.

### M2 — Session (15 Feb to 5 Mar)

- Dictation on the phone, Persian and English: TinyASR in `vendor/`, `libopenhub_asr.so`, microphone, download of a model after consent. This is the largest new part.
- What a day of real work shows to be missing. A week is kept free for it.

**Accepted when** the owner has worked for one full day without a browser for DSH, and dictation works offline.

### M3 — Everywhere (8 Mar to 2 Apr)

| Order | Deliver | Note |
| --- | --- | --- |
| 1 | Battery measurement with a throwaway app | DSH 0.4 sends a ping every 2 s, so the budget may not hold (D-114). Do this first; it can start before M3 |
| 2 | Link mode: visible service, compare open requests, notifications without buttons that decide | Alert within 10 s after an hour with the screen off |
| 3 | Refresh job, three widgets, share, app lock, shortcuts, questions about a picture of the screen | Each works after a restart of the phone |
| 4 | Tablet, accessibility pass, all Persian read by a native speaker | – |
| 5 | Release checklist, then the first public release | Only after acceptance. Still `0.0.1x` |

### M4 — Second harness (5 Apr to 23 Apr)

- OpenCode: five journeys on a real server. Between two real servers: handover from OpenCode to DSH.
- UnifiedPush receiver and push v2. Whether the server can send to our address is open. If not, Link mode covers it and the owner decides.
- Read aloud with Android's voice, or the voice of the source where it has one. Spike for live voice.
- A path through a tunnel from a mobile network.

**Accepted when** the five journeys work on a real OpenCode server, a handover reaches the other harness once, and an alert arrives over one of the two paths with the app closed.

### M5 — Gateway `openhubd` (26 Apr to 25 Jun)

The gate comes first. The text and spikes for it run beside M0 to M4 (D-93), so that it can open at once.

| Weeks | Deliver | Accepted when |
| --- | --- | --- |
| 1 | **Gate:** protocol, threat model, 24-hour run, macOS, TLS outwards, second reader, open questions O-1 to O-5 of [OGP-V1](OGP-V1.md) | The owner approves |
| 2–3 | `openhubd` in Blood: pairing, sealed channel, resume, revoke. On the phone `core/adapter/gateway/` | Vectors match a second implementation; a revoked device is refused at once |
| 4 | **Claude Code**: inventory, connector, exact approvals | Journeys 1, 3 and 4 |
| 5 | **Codex**: the same | Journeys 1, 3 and 4 |
| 6 | **Gemini CLI** over ACP, and the general ACP path. PTY for everything else | A new ACP connector works without an app update |
| 7 | MCP server for agents: `ask_user`, `notify_user`, `request_approval`, `send_to_phone`. Push sender; alerts for DSH | An answer from the phone arrives; "no answer" after a time limit |
| 8–9 | **Agent mesh on one computer:** directory, grants, messages, limits, follow-ups. Agent definitions, background tasks. Files to the phone, steps of a browser | Two harnesses finish a question and its answer; a loop stops and asks |

**Other harnesses.** Antigravity, Cursor, Cline, Kimi, Devin, Copilot, Mistral Vibe and Hermes follow one at a time over ACP from week 7 on, two to five days each. The first step for each is an inventory and a live test. One that has no usable protocol gets a PTY session, and the app says so. They need no app update, so they can also arrive after 25 June.

### M6 — Tools and automations (28 Jun to 13 Aug)

| Weeks | Deliver |
| --- | --- |
| 1 | Gate: what each harness really allows; run rules of flows (D-102); limits for files and terminals |
| 2–3 | Manage MCP servers, plugins, skills, commands, hooks, rules, providers. The exact change is shown first |
| 3–5 | **Flows:** durable runs with a log, schedules, "until a check passes", limits; started by a webhook or an event, with follow-ups to mail and calendar |
| 4–5 | Files both ways, git and worktrees, terminals with colours and cursor, notes of a vault, previews |
| 5–7 | **Links between computers:** two gateways pair, messages wait for a computer that sleeps. Connectors for Grok, Pi, OpenClaw |

**Accepted when** a crash in any step of a flow leaves a true state, and a question to a sleeping computer is answered once after it wakes.

### M7 — Voice and screens (16 Aug to 15 Oct)

Gate (2 weeks): voice protocol, licence of the model that hears the end of a turn, video path without a Java library, new budgets, D-105. Then live conversation (3), browser take-over (1.5), viewing and controlling a desktop (2.5). This has the widest range: no part of it has been tried.

**Accepted when** a spoken request reaches an agent and its answer is heard, talking over it stops it, and a click on the desktop needs the same permission as at the computer, on a mobile network.

### M8 — Together (18 Oct to 3 Dec)

- **Spaces:** tasks with one owner, notes with revisions, files by their hash; channels with Stop and Reassign.
- Google Meet, OpenBot as a source, moving sources to a second phone, further languages.
- Console as a source of its own.
- **Audit** of every row of ECOSYSTEM and the ten tasks of [OPENBOT-PARITY](OPENBOT-PARITY.md) §5. Only then may parity be claimed.

**Accepted when** two agents and the user finish a task in one space without losing a revision, and every row of the audit has an outcome.

## 4. What blocks what

| Blocker | Holds up | Way out | Who |
| --- | --- | --- | --- |
| **Slow filled cards** (D-33) | M0, so everything | 1. S-6c ran: patches 1+2 cut lost refreshes 59% → 0.5%, patch 3 works on the phone; strict P-5 over% still 6.4–6.7% at 120 Hz (D-132). 2. Post the upstream issue (authorized, D-137). 3. Owner direction D-139: use improved Blood now via the staged patch mechanism; merge patches 1+2 and extend them. The cause at 120 Hz is the GPU, which needs about 10.8 ms for a frame, and a display queue that stays full (D-140). Patches 3–6 address both with equal pixels on the host (D-140 to D-142): 60 Hz passes on the phone, 120 Hz is at 7.5–14.8%. Patch 7 asks for a fourth image, so that the GPU need not wait for the display (D-143). Phone P-5 with patches 1–7: 120 Hz 8.75–11.11%, 60 Hz 0.12% pass. Triangle cards rejected (D-135). 4. Wave 11: the remaining late frames were main-thread start (D-145 starts frames on the render thread's own Choreographer) and the transcript window/CPU tail (D-146). Host proofs only: the recorded runs replay to 3.2–4.2% instead of 6.2–7.0%; pixels equal in the app tests; 120 Hz P-5 still open. 5. **Open:** run the wave 11 probe on the phone (`reports/wave11/PHONE.md`); with the present host proofs even zero waits leave a floor of 0.5–1.05% from fling ends/finger and CPU tail, and the optional fling-tail patch (D-144) is the owner's decision | Lead, owner |
| **Order of mixed text** (D-34) | M0 | Check D-130 on the phone. Issue upstream (drafted) | Lead, owner |
| **Acceptance on the phone** | Every milestone | One short list per milestone, prepared so that an hour is enough | Owner |
| **Battery in Link mode** | M3 | Measure early. A longer pause, or push first | Lead |
| **Sealed channel, not read by a second person** | Tunnel and links; not the home network | Find the reader before April | Owner |
| **Exact approvals over ACP, unverified** | "Allow" for ACP agents | Live test in February. Without them only Deny and a hint are shown | Lead |

## 5. What runs side by side

Rule: product code only for the current milestone. Allowed beside it are texts and throwaway spikes for the gateway (D-93), picks from the idle list (D-90), and repairs.

| Track | Jan | Feb | Mar | Apr | May–Jun | Jul–Aug | Sep–Dec |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **Phone and speed** | Engine faults, measuring | DSH on the owner's phone | Battery, alerts | Push, tunnel | Gateway on a phone | Files, terminals | Video, voice |
| **App in Blood** | Widget, repairs | Dictation | Widgets, lock, tablet | Read aloud | Gateway adapter, directory | Management, flows | Voice, screens, spaces |
| **Harnesses** | DSH fixtures | DSH accepted | – | OpenCode accepted | Claude Code, Codex, Gemini, more | Grok, Pi, OpenClaw | OpenBot |
| **Gateway** | Vectors, TLS | Claude Code and ACP facts | Threat model, second reader | Gate | `openhubd`, mesh | Links | Audit |

Within a milestone two to four agents work at the same time on separate parts. Milestones do not overlap.

## 6. Assumptions

1. Agents write the code. The first two days of the project gave most of what §2 lists, so writing is counted in days. Time goes into real servers, the phone and repairs.
2. The owner has about one hour a week for the phone and answers a question within two days. **Each week without this moves everything by a week.**
3. "Late" for M0 means that the engine needs a repair from outside or cards need a new design. If neither works, there is no date, and this page says so then.
4. One phone, one build computer. No tablet and no Mac are available now.
5. Dates after M4 are rough. They are set again at each gate.

## 7. Risks

| Risk | Sign | Answer |
| --- | --- | --- |
| No fix for the engine | No answer to the issue by 22 Jan | Owner chooses: other cards, or wait |
| A harness changes its protocol | Its recorded traffic fails | Supported versions are pinned; another one is refused with both versions shown |
| Android stops the service on some phones | Alerts come late in the one-hour test | Say it in the app; push as a second way |
| Much is built before it is accepted | Repairs of a design after months | From now on acceptance first: M1, M2 and M4 start with the phone |
| Too many harnesses at once | Inventories stay open | One at a time, in the order of [HARNESS-ROLLOUT](HARNESS-ROLLOUT.md) |

## 8. Decisions that would save time

These are the owner's to make. None is taken here.

| Question | Saves |
| --- | --- |
| If the engine cannot be repaired by 22 January: may cards on scrolling lists have no filled ground? The fast test builds had none | Weeks, perhaps the whole block of M0 |
| Who reads the sealed channel (O-5 of OGP-V1)? | Up to 3 weeks in M5 |
| May the gateway come before the OpenCode acceptance, so that Claude Code arrives sooner? This changes ROADMAP §1 | About 3 weeks for Claude Code |

## 9. Versions

Every build is `0.0.1x`. Milestones get no version number of their own. `0.1.0` is not planned: it needs the owner's explicit approval first (I-15, D-29).

This page is updated at each acceptance, with the date that was reached beside the one that was planned.
