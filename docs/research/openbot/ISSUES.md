# Issue backlog for OpenBot parity

Written 2026-12-31 for epic `aturzone/openhub#5`. Reasons and architecture are in [REPORT.md](REPORT.md), decisions in [DECISION-PROPOSALS.md](DECISION-PROPOSALS.md).
The ids here (`MESH-04`) are local. The 120 issues were filed afterwards as #12 to #131, with new epics #6 to #11; each title starts with its local id.

> **Status, 2026-12-31.** The owner changed D-90 and D-92 and accepted D-93, D-100, D-101 and D-106; the text is in [DECISIONS.md](../../DECISIONS.md). DOC-02, DOC-03, PER-04, GW-01, MESH-02, MESH-12 and HUB-03 below follow these answers.
> The OpenBot parts that D-90 keeps for later are not among the 120. They get their own issues with `priority/when-idle` ([DEVELOPMENT.md](../../DEVELOPMENT.md) §7) and are not counted here.

| Group | Issues | P0 | P1 | P2 | P3 |
| --- | --- | --- | --- | --- | --- |
| OpenHub base: owner decisions, documents, release | 8 | 2 | 5 | 1 | 0 |
| UI, UX and phone quality | 8 | 2 | 5 | 1 | 0 |
| Living agents | 7 | 0 | 4 | 2 | 1 |
| DSH completeness | 25 | 4 | 8 | 8 | 5 |
| OpenCode: what is left | 6 | 0 | 1 | 2 | 3 |
| QR | 3 | 0 | 1 | 1 | 1 |
| Everywhere: alerts, widgets, voice and comfort | 26 | 0 | 9 | 7 | 10 |
| Gateway | 12 | 0 | 10 | 2 | 0 |
| Agent mesh | 18 | 2 | 10 | 3 | 3 |
| Flows | 7 | 0 | 3 | 4 | 0 |
| **All** | 120 | 10 | 56 | 31 | 23 |

## 1. Rules

`docs/DEVELOPMENT.md` on `main` is the process. This part only says how to apply it here.

### Labels

Use what exists: one `type/*`, one `priority/*`, at least one `area/*`, and a `status/*` as work moves.

| New label, suggested | Use |
| --- | --- |
| `area/notifications` | Link mode, notifications, push, watch |
| `area/voice` | Dictation, reading aloud, live voice |
| `area/automation` | Schedules, webhooks, follow-ups |
| `area/remote-screen` | Host browser, screen, computer use |

If they are not wanted, use `area/ui-ux`, `area/flows` or `area/adapters`. An issue without a status label gets `status/audit` from the template.

| Priority | Here it means |
| --- | --- |
| P0 | Truth, safety, or a blocker of the current milestone |
| P1 | Needed for the ten daily tasks (REPORT §13.1) |
| P2 | Comfort and depth |
| P3 | Later, or blocked from outside |
| when-idle | In no milestone; taken only when nothing else is ready (DEVELOPMENT §7) |

| Size | Here it means |
| --- | --- |
| S | One layer, one kind of test |
| M | Several layers, no new protocol |
| L | New protocol, service or platform surface. Split it into child issues before it is ready |

### Ready and done

An issue is ready when it meets DEVELOPMENT §2 **and** its milestone is the current one or its type is `spec` or `research`. For filing, use the *Feature / task* template:

| Template field | Take from here |
| --- | --- |
| Problem and evidence | Why, and the section of the report |
| Scope and non-goals | Why; add what is left out |
| Acceptance criteria | Accepted when, plus the common criteria below |
| Invariants, decisions | The matching D-9x or D-10x, and the rules below |
| Verification plan | Reducer, fixture, contract, host, frames, phone |
| Size and dependencies, files | As given |

**Common criteria.** Add them to every issue with a screen: light and dark, English and Persian, 200%, wide layout, TalkBack, reduced motion, 0 frames when idle, no harness name in shared layers, both text tables. To every protocol issue: a fixture that failed before, a reconnect test, and no content in logs.

**Common limits.** I-1 no WebView, I-2 no JavaScript, I-8 exact approvals, I-9 secrets, I-10 nothing invented, I-13 no Java library, I-15 version 0.0.1x. Nothing may contain OpenBot code, text or art.

### Branches, commits, pull requests

- Branch `issue/<number>-<short-name>`; one issue per branch.
- Commit `type(scope): summary` with the scopes of AGENTS §5, and `Refs #N` or `Closes #N`.
- `Closes` only when done is true, including the phone run. Until then `Refs` and `status/phone-qa`.
- A pull request names decisions, checks run, the phone and what was **not** checked.
- Numbers of ops, failures, capabilities, routes and schema versions are given at merge, not in the branch.

## 2. Epics

| Epic | State | Children |
| --- | --- | --- |
| #2 DSH completeness | Open | DSH-* |
| #3 UI, UX and characters | Open | UX-*, PER-* |
| #4 QR scanning | Open | QR-* |
| #5 OpenBot parity | Open | The four below, DOC-02, HUB-26 |
| Everywhere | New, under #5 | HUB-* |
| Gateway `openhubd` | New, under #5 | GW-* |
| Agent mesh | New, under #5 | MESH-* |
| Flows | New, under #5 | FLOW-* |
| OpenCode completeness | New | OC-* |
| Release and acceptance | New | REL-*, DOC-*, SEC-* |

## 3. Suggested first order

1. **Owner answers:** DOC-02 (answered), SEC-01, then DOC-04. PER-03 needs one short answer; MESH-02 is answered.
2. **Unblock M0:** REL-01, UX-02, UX-03, UX-04, UX-05, UX-06, then REL-02.
3. **Text and spikes in parallel:** GW-01, GW-02, MESH-01, FLOW-01.
4. **First visible steps:** PER-01, PER-02, PER-05, HUB-12, MESH-02.
5. **M3:** HUB-01, HUB-02, HUB-06, HUB-04, HUB-05.
6. **M5:** GW-03, GW-07, one connector, GW-08, MESH-05, MESH-04, MESH-07, MESH-06.
7. **Then:** FLOW-02, MESH-09, MESH-10.

---

## OpenHub base: owner decisions, documents, release

Parent: a new epic "Release and acceptance". These unblock the others.

### DOC-01 · Correct the documents that promise a phone outbox

- **Labels:** `type/docs` `area/research` `priority/p2` `status/needs-decision`
- **Milestone:** M0 · **Size:** S · **Depends on:** nothing
- **Why:** ECOSYSTEM §2 promises a durable phone outbox. D-46 forbids unsent prompts. Four more contradictions are listed in REPORT §15.
- **Accepted when:**
  - [ ] ECOSYSTEM agrees with D-46, or a new decision changes D-46
  - [ ] Each contradiction in REPORT §15 is fixed or has its own issue
- **Files:** `docs/ECOSYSTEM.md`, `docs/ADAPTERS.md`, `AGENTS.md`

### DOC-02 · Decide what parity with OpenBot includes

- **Labels:** `type/spec` `area/research` `priority/p1`
- **Milestone:** M0 · **Size:** S · **Depends on:** nothing
- **Why:** O-3 says all OpenBot capabilities. That includes hosting, billing, CRM, an app builder, a wallet, an email client and a marketplace. The owner answered on 2026-12-31: they are not in the parity test, and they are kept for idle time, free.
- **Accepted when:**
  - [x] The owner accepts or changes D-90
  - [ ] Each of these parts has an issue with `priority/when-idle`
  - [ ] The ten daily tasks of REPORT §13.1 are the written parity test
- **Files:** `docs/DECISIONS.md`, `docs/ECOSYSTEM.md`

### DOC-03 · Create GitHub milestones M0 to M8 and assign issues

- **Labels:** `type/chore` `area/release` `priority/p1`
- **Milestone:** M0 · **Size:** S · **Depends on:** nothing
- **Why:** The milestone is the gate for starting work, and GitHub has none yet.
- **Accepted when:**
  - [ ] Nine milestones exist
  - [ ] Each open issue has one, except those with `priority/when-idle`
  - [ ] Issues of later milestones have `status/blocked`
- **Files:** GitHub only

### DOC-04 · Record the accepted decisions D-90 and later

- **Labels:** `type/docs` `area/research` `priority/p1`
- **Milestone:** M0 · **Size:** S · **Depends on:** DOC-02
- **Why:** The proposals become rules only in `docs/DECISIONS.md`.
- **Accepted when:**
  - [ ] Each accepted proposal is recorded with its date
  - [ ] Rejected ones are listed with the reason
  - [ ] Issues that depended on them are updated
- **Files:** `docs/DECISIONS.md`, `docs/plans/OPENBOT-PARITY.md`

### REL-01 · Integrate the DSH, UI and QR teams

- **Labels:** `type/chore` `area/release` `priority/p0`
- **Milestone:** M0 · **Size:** M · **Depends on:** nothing
- **Why:** Three trees change `main.blood` and the text tables from the same base. Two claim numbers in shared tables.
- **Accepted when:**
  - [ ] Order: DSH, UI, QR
  - [ ] Op, failure, capability, route and schema numbers are unique; a test proves it
  - [ ] `tools/check` passes after each merge
  - [ ] Release build contains no demo
- **Files:** `core/app/main.blood`, `core/port/frame.blood`, `core/model/capability.blood`, `core/text/`

### REL-02 · Accept M0 on the owner's phone

- **Labels:** `type/chore` `area/release` `priority/p0` `status/blocked`
- **Milestone:** M0 · **Size:** M · **Depends on:** REL-01, UX-01, UX-04, UX-05
- **Why:** M0 is not accepted. No later milestone may ship before it.
- **Accepted when:**
  - [ ] `docs/acceptance/M0.md` has device, build and a result per criterion
  - [ ] Light, dark, English, Persian and 200% were seen
  - [ ] Open defects are listed
- **Files:** `docs/acceptance/`, `docs/ROADMAP.md`

### REL-03 · Release checklist for the first public build

- **Labels:** `type/chore` `area/release` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M3 · **Size:** M · **Depends on:** REL-02, HUB-01, HUB-06
- **Why:** D-18 allows the first public release after M3.
- **Accepted when:**
  - [ ] SECURITY §13 is complete
  - [ ] Budgets P-1 to P-13 are measured on a release build
  - [ ] The name was checked (Q-3)
  - [ ] Owner acceptance is recorded
- **Files:** `docs/acceptance/`, `docs/SECURITY.md`

### SEC-01 · Confirm that secrets stay off plain LAN addresses

- **Labels:** `type/spec` `area/security` `priority/p1`
- **Decided 2026-12-31:** D-51 stays (D-116). The owner left it to the technical lead.
- **Milestone:** M0 · **Size:** S · **Depends on:** nothing
- **Why:** D-51 stops typing keys on an `http` LAN address. Users will ask for it. The safe answer is an encrypted path.
- **Accepted when:**
  - [ ] The owner confirms or changes D-51
  - [ ] The refusal text names a way that works
  - [ ] A test covers every hidden field
- **Files:** `docs/DECISIONS.md`, `core/text/`, `core/test/`


---

## UI, UX and phone quality

Parent: #3.

### UX-01 · Land the page design of the UI team

- **Labels:** `type/design` `area/ui-ux` `area/design-system` `priority/p1`
- **Milestone:** M0 · **Size:** L · **Depends on:** nothing
- **Why:** One identity, one action and one sentence per page. In work.
- **Accepted when:**
  - [ ] DESIGN describes every page type
  - [ ] Frames exist for light, dark, Persian and 200%
  - [ ] Phone run is recorded
- **Files:** `core/ui/`, `core/screen/`, `docs/DESIGN.md`

### UX-02 · Show the sample-data badge only on sample sources

- **Labels:** `type/bug` `area/ui-ux` `priority/p1`
- **Milestone:** M0 · **Size:** S · **Depends on:** nothing
- **Why:** `reports/PENDING-FIXES.md`: the badge appears on real sources too. That breaks I-10.
- **Accepted when:**
  - [ ] With a real and a sample source, only the sample one has the badge
  - [ ] Checked on Source, Session options, Terminal, Settings and Connect
- **Files:** `core/screen/`, `core/test/app/frame_tests.blood`

### UX-03 · Keep the last row above the system bar

- **Labels:** `type/bug` `area/ui-ux` `priority/p1`
- **Milestone:** M0 · **Size:** S · **Depends on:** nothing
- **Why:** `reports/PENDING-FIXES.md`: root screens lack the lower inset.
- **Accepted when:**
  - [ ] Last row and button are free on gesture and three-button navigation
  - [ ] Frame test with both insets
- **Files:** `core/screen/common.blood`

### UX-04 · Fix the order of mixed Persian and Latin text

- **Labels:** `type/bug` `area/i18n` `area/accessibility` `priority/p0` `status/blocked`
- **Milestone:** M0 · **Size:** L · **Depends on:** nothing
- **Why:** S-4 failed (D-34). It blocks M0.
- **Accepted when:**
  - [ ] The S-4 sample is correct on the phone at 100% and 200%
  - [ ] Code and paths inside Persian text keep their order
  - [ ] The upstream issue is linked
- **Files:** `core/text/`, spike files, `docs/DECISIONS.md`

### UX-05 · Reach the frame budget while scrolling

- **Labels:** `type/bug` `area/performance` `priority/p0` `status/blocked`
- **Milestone:** M0 · **Size:** L · **Depends on:** nothing
- **Why:** S-6 failed: 63.56% slow frames at 60 Hz, 89.29% at 120 Hz (D-33).
- **Accepted when:**
  - [ ] P-5 is met at 60 and 120 Hz on the acceptance phone
  - [ ] Before and after are recorded
  - [ ] Idle still draws 0 frames
- **Files:** `core/ui/`, `docs/PERFORMANCE.md`

### UX-06 · Make long lists virtual

- **Labels:** `type/bug` `area/performance` `area/ui-ux` `priority/p1`
- **Milestone:** M0 · **Size:** M · **Depends on:** UX-01
- **Why:** AGENTS §5 requires it. No screen uses `v.list`.
- **Accepted when:**
  - [ ] Hub with 500 sessions and a transcript with 2,000 blocks build only visible rows
  - [ ] Keys are stable; focus survives an update
  - [ ] A test counts built rows
- **Files:** `core/screen/hub.blood`, `core/screen/session.blood`, `core/screen/tools.blood`

### UX-07 · TalkBack run through every screen

- **Labels:** `type/chore` `area/accessibility` `priority/p1` `status/phone-qa`
- **Milestone:** M0 · **Size:** M · **Depends on:** UX-01
- **Why:** S-5 passed only by machine (D-36).
- **Accepted when:**
  - [ ] The five journeys work with TalkBack in English and Persian
  - [ ] Every control speaks name, state and action
  - [ ] Focus returns after a sheet
- **Files:** `docs/acceptance/`, `core/ui/components/`

### UX-08 · Run image comparisons on the host

- **Labels:** `type/chore` `area/design-system` `priority/p2` `status/blocked`
- **Milestone:** M0 · **Size:** M · **Depends on:** nothing
- **Why:** They never ran here. They need clang 19, wgpu-native 29 and font headers.
- **Accepted when:**
  - [ ] `tools/check golden` compares pictures
  - [ ] A one-pixel colour change fails
- **Files:** `tools/`, `fixtures/golden/`


---

## Living agents

Parent: #3, with links to #5. Extends the UI team's figure (REPORT §8).

### PER-01 · Compute presence from reported facts

- **Labels:** `type/feature` `area/agent-persona` `priority/p1`
- **Milestone:** M1 · **Size:** M · **Depends on:** REL-01
- **Why:** Today each screen chooses a pose. One pure function must decide, and old data must never look like work.
- **Accepted when:**
  - [ ] The table in REPORT §8.2 is tested row by row
  - [ ] A source that is not live always gives Away
  - [ ] No clock and no harness name in the module
- **Files:** `core/state/presence.blood`, `core/model/agent.blood`, `core/test/`

### PER-02 · Give the figure a posture for each kind of work

- **Labels:** `type/design` `area/agent-persona` `area/design-system` `priority/p1`
- **Milestone:** M1 · **Size:** M · **Depends on:** PER-01, UX-01
- **Why:** Reading and writing should look different. This makes the figure feel alive without constant motion.
- **Accepted when:**
  - [ ] Seven activities can be told apart at 40 dp without colour
  - [ ] A posture is held at least 1.5 s; the latest wins
  - [ ] Original geometry; right-to-left is mirrored
  - [ ] Reduced motion shows the final pose
- **Files:** `core/ui/figure.blood`, `core/ui/components/character.blood`, `core/ui/motion.blood`

### PER-03 · Allow one moving figure per screen

- **Labels:** `type/feature` `area/agent-persona` `area/performance` `priority/p1` `status/needs-decision`
- **Milestone:** M1 · **Size:** S · **Depends on:** PER-01
- **Why:** Every working Hub row may loop in the UI team's tree. DESIGN §7 allows one large instance.
- **Accepted when:**
  - [ ] D-91 is decided
  - [ ] With ten working sessions one figure moves
  - [ ] 0 frames in 10 s for every other pose, off-screen and in battery saver
  - [ ] Measured on the phone
- **Files:** `core/screen/hub.blood`, `core/ui/components/character.blood`, `docs/DESIGN.md`

### PER-04 · Let agents differ in shape and let the user name them

- **Labels:** `type/feature` `area/agent-persona` `priority/p2`
- **Milestone:** M2 · **Size:** M · **Depends on:** PER-02
- **Why:** People recognise a colleague by a constant look. Shape, and a colour the user may choose; no invented names.
- **Accepted when:**
  - [ ] The same agent looks the same on two phones
  - [ ] A chosen shape and name survive a restart
  - [ ] The colour is white until the user chooses one, and it never shows a state
  - [ ] Clearing the name shows the reported title
- **Status, 2026-12-31:** built for sessions (D-108 to D-110), because no source reports an agent. Not seen on a phone.
- **Files:** `core/model/persona.blood`, `core/store/schema.blood`, `core/screen/persona.blood`

### PER-05 · Say the work in one sentence

- **Labels:** `type/feature` `area/agent-persona` `area/i18n` `priority/p1`
- **Milestone:** M2 · **Size:** S · **Depends on:** PER-01
- **Why:** "Editing 3 files in core/ui, 4 min" says more than a moving face.
- **Accepted when:**
  - [ ] Built only from step kinds, titles and reported times
  - [ ] Correct plurals and digits in both languages
  - [ ] Time is absent when the source gave none
- **Files:** `core/text/`, `core/state/presence.blood`, `core/screen/session.blood`

### PER-06 · Show a crew and a message between two agents

- **Labels:** `type/design` `area/agent-persona` `area/agent-mesh` `priority/p2` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** PER-02, MESH-04
- **Why:** Team work should be visible, and only when it really happened.
- **Accepted when:**
  - [ ] The task owner stands in front; more than five show a count
  - [ ] The sheet travels only after the gateway accepted the message
  - [ ] Reduced motion shows only text
- **Files:** `core/ui/components/character.blood`, `core/screen/`

### PER-07 · Show the agent's day

- **Labels:** `type/feature` `area/agent-persona` `priority/p3`
- **Milestone:** M3 · **Size:** M · **Depends on:** PER-01
- **Why:** Working, waiting and resting spans from reported times.
- **Accepted when:**
  - [ ] Missing data is an empty span, never a guess
  - [ ] The bar has a text form for TalkBack
- **Files:** `core/ui/components/`, `core/screen/`


---

## DSH completeness

Parent: #2. In work by the DSH team. Brackets hold the backlog id and `PAR-nn` the finding of `reports/dsh-audit/REPORT.md`. If a finding is already fixed when this is filed, open the issue as `status/phone-qa`.

### DSH-04 · Report results, stop and archive truthfully [P0-4]

- **Labels:** `type/bug` `area/dsh` `priority/p0`
- **Milestone:** M1 · **Size:** M · **Depends on:** nothing
- **Why:** PAR-05, 06, 07, 11: a refused command counts as success; error words are lost.
- **Accepted when:**
  - [ ] A refused command, schedule and terminal show the server's words
  - [ ] Archiving a running session offers to stop it first
  - [ ] A fixture fails before the change
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-01 · Show the queue as the server has it [P0-1]

- **Labels:** `type/bug` `area/dsh` `priority/p0`
- **Milestone:** M1 · **Size:** S · **Depends on:** DSH-04
- **Why:** PAR-02: a steering message says it waits and offers a Send now that fails.
- **Accepted when:**
  - [ ] Steering is shown as steering
  - [ ] No action is offered that the server refuses
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-02 · Answer questions completely [P0-2]

- **Labels:** `type/bug` `area/dsh` `priority/p0`
- **Milestone:** M1 · **Size:** M · **Depends on:** DSH-04
- **Why:** PAR-03, 04: no own words, skip or heading; every foreign cancel reads as answered elsewhere.
- **Accepted when:**
  - [ ] Own words, skip and heading work
  - [ ] Each closing reason has its true text
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-03 · Show and confirm changes of rights [P0-3]

- **Labels:** `type/bug` `area/dsh` `priority/p0` `area/security`
- **Milestone:** M1 · **Size:** M · **Depends on:** DSH-04
- **Why:** PAR-01: full access is set by one press and never shown.
- **Accepted when:**
  - [ ] The current preset is visible
  - [ ] Widening rights shows reach and lifetime and takes a second press
  - [ ] The state layer refuses it without the confirmation
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-05 · Keep lists live and failures separate [P1-1]

- **Labels:** `type/bug` `area/dsh` `priority/p1`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-04
- **Why:** PAR-08, 09, 10, 12.
- **Accepted when:**
  - [ ] One failed list leaves the others
  - [ ] A change on the computer appears without a reload
  - [ ] WebP and GIF open
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-08 · Support timed questions [P1-2]

- **Labels:** `type/feature` `area/dsh` `priority/p1`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-02
- **Why:** PAR-13.
- **Accepted when:**
  - [ ] The remaining time is shown and correct after a reconnect
  - [ ] What happens at the end is said before
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-06 · Goals and plan mode [P1-3]

- **Labels:** `type/feature` `area/dsh` `priority/p1` `area/flows`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-04
- **Why:** `goals/*` is the harness's own way to work until done. It is the first honest "until done".
- **Accepted when:**
  - [ ] Set, see, pause and end a goal
  - [ ] The plan can be read and answered
  - [ ] Capability `goals` hides it elsewhere
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-07 · Create and edit schedules [P1-4]

- **Labels:** `type/feature` `area/dsh` `priority/p1` `area/flows`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-04
- **Why:** PAR-16.
- **Accepted when:**
  - [ ] Create, edit, history and delete work
  - [ ] Next run shows its time zone
  - [ ] Needs "Allow changes"
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-09 · Pins, folders and order [P1-5]

- **Labels:** `type/feature` `area/dsh` `priority/p1`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-05
- **Why:** The user's order on the computer is lost on the phone.
- **Accepted when:**
  - [ ] Pin and folder changes appear on both sides
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-10 · Restart tool servers and manage plugins [P1-7]

- **Labels:** `type/feature` `area/dsh` `priority/p1`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-05
- **Why:** The list can be read and only partly acted on.
- **Accepted when:**
  - [ ] Restart, probe, on and off work
  - [ ] An install names publisher and origin first
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-11 · Accounts and provider keys [P1-6]

- **Labels:** `type/feature` `area/dsh` `priority/p1` `area/security`
- **Milestone:** M2 · **Size:** L · **Depends on:** DSH-04, SEC-01
- **Why:** Sign-in and keys need the computer today.
- **Accepted when:**
  - [ ] A key goes only over an encrypted path and is not stored
  - [ ] The phone shows a state, never a key
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-12 · Devices and pairing decisions [P1-8]

- **Labels:** `type/feature` `area/dsh` `priority/p1` `area/security`
- **Milestone:** M2 · **Size:** M · **Depends on:** DSH-04
- **Why:** A new device cannot be accepted or removed from the phone.
- **Accepted when:**
  - [ ] Accept shows device and rights exactly
  - [ ] Removing takes a second press
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-13 · Mentions and skills in a prompt [P2-1]

- **Labels:** `type/feature` `area/dsh` `priority/p2`
- **Milestone:** M4 · **Size:** M · **Depends on:** nothing
- **Why:** Files, sessions and skills cannot be named.
- **Accepted when:**
  - [ ] Suggestions come from the source
  - [ ] What is attached is visible before sending
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-14 · Complete search [P2-2]

- **Labels:** `type/feature` `area/dsh` `priority/p2`
- **Milestone:** M4 · **Size:** S · **Depends on:** nothing
- **Why:** PAR-14: cut results look complete.
- **Accepted when:**
  - [ ] Cut results say so and can go on
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-15 · Show DSH agent teams and feedback cards [P2-7]

- **Labels:** `type/feature` `area/dsh` `priority/p2` `area/agent-mesh`
- **Milestone:** M4 · **Size:** M · **Depends on:** PER-01
- **Why:** `team/*` events are ignored.
- **Accepted when:**
  - [ ] Members, their tasks and messages are shown with their names
  - [ ] Switching teams on is confirmed
  - [ ] Nothing is bridged to other harnesses
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-16 · Job output and files made by an agent [P2-3]

- **Labels:** `type/feature` `area/dsh` `priority/p2`
- **Milestone:** M4 · **Size:** M · **Depends on:** nothing
- **Why:** Jobs have no output on the phone.
- **Accepted when:**
  - [ ] Output streams and can be saved
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-17 · Terminal size, colour and hand back [P2-4]

- **Labels:** `type/feature` `area/dsh` `priority/p2`
- **Milestone:** M4 · **Size:** L · **Depends on:** OC-01
- **Why:** Same emulator as OpenCode.
- **Accepted when:**
  - [ ] Coloured output is correct
  - [ ] The computer gets the terminal back
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-18 · Tokens and session statistics [P2-5]

- **Labels:** `type/feature` `area/dsh` `priority/p2`
- **Milestone:** M4 · **Size:** S · **Depends on:** nothing
- **Why:** Reported numbers are not shown.
- **Accepted when:**
  - [ ] Only reported numbers; none is estimated
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-19 · A fixed list of safe settings [P2-6]

- **Labels:** `type/feature` `area/dsh` `priority/p3` `status/blocked`
- **Decided 2026-12-31:** settings stay on the computer (D-60, D-117). Blocked until DSH offers a method that returns named settings only, or `openhubd` filters them on the computer (M6).
- **Milestone:** M4 · **Size:** M · **Depends on:** DSH-03
- **Why:** Settings change only on the computer.
- **Accepted when:**
  - [ ] Settings that widen rights use the second press
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-20 · Second address, large sessions, sign-in end [P2-8]

- **Labels:** `type/feature` `area/dsh` `priority/p2`
- **Milestone:** M4 · **Size:** M · **Depends on:** nothing
- **Why:** PAR-15, 17, 18, 19.
- **Accepted when:**
  - [ ] The second address is used when the first fails
  - [ ] A session above 1 MiB opens
  - [ ] The end of sign-in is announced
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-21 · Changes, worktrees and pull requests [P3-1]

- **Labels:** `type/feature` `area/dsh` `priority/p3` `status/blocked`
- **Milestone:** M6 · **Size:** L · **Depends on:** nothing
- **Why:** The server as shipped answers 404.
- **Accepted when:**
  - [ ] Hidden while the server does not answer
  - [ ] Works against a server that has it
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-22 · Connectors and market [P3-2]

- **Labels:** `type/feature` `area/dsh` `priority/p3` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** nothing
- **Why:** 404 as shipped.
- **Accepted when:**
  - [ ] As DSH-21
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-23 · Voice through DSH [P3-3]

- **Labels:** `type/feature` `area/dsh` `priority/p3` `status/blocked`
- **Milestone:** M7 · **Size:** L · **Depends on:** HUB-15
- **Why:** 404 as shipped.
- **Accepted when:**
  - [ ] As DSH-21
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-24 · Live share, office and computer use [P3-4]

- **Labels:** `type/feature` `area/dsh` `priority/p3` `status/blocked`
- **Milestone:** M7 · **Size:** L · **Depends on:** HUB-16
- **Why:** 404 as shipped.
- **Accepted when:**
  - [ ] As DSH-21
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`

### DSH-25 · Rare functions [P3-5]

- **Labels:** `type/feature` `area/dsh` `priority/p3`
- **Milestone:** M6 · **Size:** S · **Depends on:** nothing
- **Why:** Execution hosts, resuming by itself, translation.
- **Accepted when:**
  - [ ] Each is done or has its reason in the coverage document
- **Files:** `core/adapter/dsh/`, `core/test/dsh_tests.blood`, `docs/coverage/dsh.md`


---

## OpenCode: what is left

Parent: a new epic "OpenCode completeness" or #5. P0 and P1 are done (`reports/oc-gap/REPORT.md`).

### OC-01 · Coloured terminal for both adapters

- **Labels:** `type/feature` `area/opencode` `area/adapters` `priority/p2`
- **Milestone:** M4 · **Size:** L · **Depends on:** UX-05
- **Why:** OC P2-5 and DSH P2-4. The audit said it needs an emulator in Blood. Blood's own `vt` package read coloured lines correctly in a host test (REPORT §9.11).
- **Accepted when:**
  - [ ] `vt` is vendored unmodified at the pinned commit (D-104)
  - [ ] `vim`, `htop` and Persian text are readable
  - [ ] Size change works; a plain PTY opens
  - [ ] Memory and frame time are measured on the phone
- **Files:** `vendor/blood/pkg/vt`, `core/state/`, `core/screen/terminal.blood`

### OC-02 · Push from OpenCode

- **Labels:** `type/feature` `area/opencode` `area/notifications` `priority/p3` `status/blocked`
- **Milestone:** M4 · **Size:** M · **Depends on:** HUB-03
- **Why:** Nine operations. The server accepts only an HTTPS callback.
- **Accepted when:**
  - [ ] A sealed push opens the right session
  - [ ] A replay does not alert twice
- **Files:** `core/adapter/opencode/`, `docs/ADAPTERS.md`

### OC-03 · Play video that a session contains

- **Labels:** `type/feature` `area/opencode` `priority/p3`
- **Milestone:** M7 · **Size:** M · **Depends on:** HUB-16
- **Why:** Pictures and files work; video is saved only.
- **Accepted when:**
  - [ ] Plays through the Android SDK, or its outcome is "save" with the reason
- **Files:** Java media, `core/screen/files.blood`

### OC-04 · Skill files and file changes

- **Labels:** `type/feature` `area/opencode` `priority/p3` `status/blocked`
- **Milestone:** M6 · **Size:** S · **Depends on:** nothing
- **Why:** The server does not list skill files.
- **Accepted when:**
  - [ ] Works when the server offers it, or the coverage names the limit
- **Files:** `core/adapter/opencode/`

### OC-05 · Phone run of forms, keys, worktrees and automations

- **Labels:** `type/chore` `area/opencode` `priority/p1` `status/phone-qa`
- **Milestone:** M4 · **Size:** M · **Depends on:** REL-01
- **Why:** These were tested only against a server, never on a phone.
- **Accepted when:**
  - [ ] Each form was completed on the phone in both languages
  - [ ] Reconnect during each one gives a true result
  - [ ] Defects are filed
- **Files:** `docs/acceptance/`

### OC-06 · Neutral mark for an unknown agent

- **Labels:** `type/bug` `area/opencode` `area/design-system` `priority/p2`
- **Milestone:** M4 · **Size:** S · **Depends on:** nothing
- **Why:** Marks have no fallback in the app.
- **Accepted when:**
  - [ ] An unknown id shows the neutral mark
- **Files:** `core/adapter/registry.blood`, `core/ui/components/`


---

## QR

Parent: #4.

### QR-01 · Land the scanner and try it on a phone

- **Labels:** `type/feature` `area/qr-scan` `area/security` `priority/p1` `status/phone-qa`
- **Milestone:** M1 · **Size:** M · **Depends on:** REL-01
- **Why:** Built and host-checked by the QR team; never run on a phone.
- **Accepted when:**
  - [ ] OpenCode, DSH and plain addresses connect from a screen and from paper
  - [ ] Refused permission has a way on
  - [ ] Nothing connects without a press
  - [ ] The code is in no log
  - [ ] Light, dark, Persian, 200% and TalkBack were tried
- **Files:** As in `reports/qr/REPORT.md` §6

### QR-02 · Read the pairing code of openhubd

- **Labels:** `type/feature` `area/qr-scan` `area/gateway` `priority/p2` `status/blocked`
- **Milestone:** M5 · **Size:** S · **Depends on:** QR-01, GW-02
- **Why:** The gateway pairs by a one-use code.
- **Accepted when:**
  - [ ] An expired and a used code have different texts
  - [ ] The text to compare is shown before pairing
- **Files:** `core/adapter/registry.blood`, `core/adapter/gateway/`

### QR-03 · Show a code on the phone

- **Labels:** `type/feature` `area/qr-scan` `priority/p3` `status/blocked`
- **Milestone:** M8 · **Size:** M · **Depends on:** QR-01, HUB-24
- **Why:** Needed for moving sources between two phones.
- **Accepted when:**
  - [ ] Another phone reads it at 100% brightness in both themes
  - [ ] The screen is protected from screenshots
- **Files:** `core/ui/`, `core/screen/`


---

## Everywhere: alerts, widgets, voice and comfort

Parent: a new sub-epic "Everywhere" of #5.

### HUB-01 · Link mode: stay connected with the app closed

- **Labels:** `type/feature` `area/notifications` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M3 · **Size:** L · **Depends on:** REL-02
- **Why:** D-06 and D-11. Without it OpenHub cannot tell the user anything while closed.
- **Accepted when:**
  - [ ] Closed for one hour, a new approval alerts within 10 s
  - [ ] Battery use stays within P-12
  - [ ] The visible notification says what is connected, and ends it
  - [ ] After a restart of the phone the state is true
  - [ ] New manifest rights have their reason in SECURITY
- **Files:** `android/`, `core/surface/`, `core/app/runner.blood`, `docs/SECURITY.md`

### HUB-02 · Notifications for requests, failures and ends

- **Labels:** `type/feature` `area/notifications` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M3 · **Size:** L · **Depends on:** HUB-01
- **Why:** The match for OpenBot's Live Activity.
- **Accepted when:**
  - [ ] Answered on the computer, it goes away
  - [ ] Content on the lock screen follows the user's choice
  - [ ] Allow follows every rule of SECURITY §7
  - [ ] One running session can stay pinned with its true state
- **Files:** `android/`, `core/surface/`, `core/state/`

### HUB-03 · Push through a route the user chooses

- **Labels:** `type/feature` `area/notifications` `priority/p1` `status/blocked`
- **Milestone:** M4 · **Size:** L · **Depends on:** HUB-02
- **Why:** Q-4. OpenBot needs Google's service; its users ask for another way (#27890).
- **Accepted when:**
  - [ ] Works with UnifiedPush and no Google service
  - [ ] The route sees only sealed content
  - [ ] A replay does nothing
  - [ ] When no push arrives, the app says which mode is active
- **Files:** `android/`, `gateway/`, `core/state/`

### HUB-04 · Three widgets

- **Labels:** `type/feature` `area/ui-ux` `priority/p1` `status/blocked`
- **Milestone:** M3 · **Size:** M · **Depends on:** HUB-01
- **Why:** D-10: Attention, Hub and New.
- **Accepted when:**
  - [ ] Data has its time
  - [ ] No widget approves anything
  - [ ] Figures are still
- **Files:** `android/`, `core/surface/`

### HUB-05 · Share into a session

- **Labels:** `type/feature` `area/ui-ux` `priority/p1` `status/blocked`
- **Milestone:** M3 · **Size:** M · **Depends on:** REL-02
- **Why:** Text, pictures and files from other apps.
- **Accepted when:**
  - [ ] What is sent and where is shown before
  - [ ] A picture can be cropped and parts hidden
  - [ ] Too large a file is refused with its limit
- **Files:** `android/`, `core/screen/`

### HUB-06 · App lock

- **Labels:** `type/feature` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M3 · **Size:** M · **Depends on:** REL-02
- **Why:** A borrowed phone should not control a computer.
- **Accepted when:**
  - [ ] Uses the lock of the phone
  - [ ] Content is hidden in the app switcher
  - [ ] The lock cannot be passed by a notification or share
- **Files:** `android/`, `core/state/`, `core/screen/`

### HUB-07 · Tablet and landscape run

- **Labels:** `type/chore` `area/ui-ux` `priority/p2` `status/blocked`
- **Milestone:** M3 · **Size:** M · **Depends on:** UX-01
- **Why:** Wide frames exist; no device was used.
- **Accepted when:**
  - [ ] Seen on a device or emulator; which one is named
- **Files:** `core/screen/`, `docs/acceptance/`

### HUB-08 · Dictation on the phone in Persian and English

- **Labels:** `type/feature` `area/voice` `area/i18n` `priority/p1` `status/blocked`
- **Milestone:** M2 · **Size:** L · **Depends on:** REL-02
- **Why:** OC P3-2. Audio stays on the phone.
- **Accepted when:**
  - [ ] Works in flight mode
  - [ ] Text can be corrected before sending
  - [ ] The microphone is on only while shown
  - [ ] Speed, size and accuracy are measured in both languages
- **Files:** `vendor/tinyasr`, `android/`, `core/port/`, `core/state/`

### HUB-09 · Read an answer aloud

- **Labels:** `type/feature` `area/voice` `area/accessibility` `priority/p2` `status/blocked`
- **Milestone:** M4 · **Size:** M · **Depends on:** HUB-08
- **Why:** Android has speech built in.
- **Accepted when:**
  - [ ] Code is described, not read letter by letter
  - [ ] Stops at a call and by one press
  - [ ] Says when the voice needs a network
- **Files:** `android/`, `core/text/markdown.blood`

### HUB-10 · Usage and limits of all sources in one view

- **Labels:** `type/feature` `area/ui-ux` `priority/p2`
- **Milestone:** M4 · **Size:** M · **Depends on:** DSH-18
- **Why:** Each source shows its own today.
- **Accepted when:**
  - [ ] Only reported numbers with their age
  - [ ] Different units are not added together
- **Files:** `core/screen/`, `core/state/`

### HUB-11 · Find anything

- **Labels:** `type/feature` `area/ui-ux` `priority/p2`
- **Milestone:** M4 · **Size:** M · **Depends on:** UX-06
- **Why:** OpenBot has a command palette. Title search exists here.
- **Accepted when:**
  - [ ] Sessions, agents, files, commands and settings in one field
  - [ ] Results of a source that does not answer are marked as missing
- **Files:** `core/screen/find.blood`, `core/state/`

### HUB-12 · What changed while I was away

- **Labels:** `type/feature` `area/ui-ux` `priority/p1`
- **Milestone:** M2 · **Size:** M · **Depends on:** PER-01
- **Why:** Get back to life sooner: "Since 14:10: 2 finished, 1 needs you."
- **Accepted when:**
  - [ ] Counted from known facts; no model
  - [ ] Leads to each item and then goes away
  - [ ] Says which source could not be read
- **Files:** `core/state/hub.blood`, `core/screen/hub.blood`, `core/text/`

### HUB-13 · See and steer the host browser

- **Labels:** `type/feature` `area/remote-screen` `priority/p2` `status/blocked`
- **Milestone:** M7 · **Size:** L · **Depends on:** GW-07
- **Why:** Pictures and steps first (M5), take over later. No browser in the app (I-1).
- **Accepted when:**
  - [ ] Pictures show their age
  - [ ] Taking over is visible on the computer
  - [ ] Text typed into a password field is not logged
- **Files:** `gateway/`, `core/screen/`

### HUB-14 · Follow-ups from mail and calendar

- **Labels:** `type/feature` `area/automation` `area/security` `priority/p3` `status/needs-decision`
- **Milestone:** M6 · **Size:** L · **Depends on:** FLOW-02
- **Why:** OpenBot has them on by default. Here they are off.
- **Accepted when:**
  - [ ] Off until enabled per source
  - [ ] Topics and hours limit them
  - [ ] Every suggestion names its reason
- **Files:** `gateway/`, `core/state/`

### HUB-15 · Live voice and end of turn

- **Labels:** `type/research` `area/voice` `priority/p3` `status/needs-decision`
- **Milestone:** M7 · **Size:** L · **Depends on:** HUB-08
- **Why:** Protocol and model are open.
- **Accepted when:**
  - [ ] A written choice with licence, size and measured delay
  - [ ] Where the audio goes is always visible
  - [ ] Nothing is approved by voice
- **Files:** `docs/plans/`

### HUB-16 · Watch the computer's screen

- **Labels:** `type/research` `area/remote-screen` `area/security` `priority/p3` `status/needs-decision`
- **Milestone:** M7 · **Size:** L · **Depends on:** GW-07
- **Why:** Video needs decoding in Java without a library, and a reading of I-4.
- **Accepted when:**
  - [ ] A spike shows delay and battery use
  - [ ] Threat model and decision D-105
  - [ ] Computer use can be stopped at once
- **Files:** `docs/plans/`, `android/`

### HUB-17 · Agents in meetings

- **Labels:** `type/research` `area/automation` `priority/p3` `status/needs-decision`
- **Milestone:** M8 · **Size:** M · **Depends on:** HUB-13
- **Why:** Planned for M8. Consent of others matters.
- **Accepted when:**
  - [ ] The duty to inform is written down
  - [ ] Joining needs a press each time
- **Files:** `docs/plans/`

### HUB-18 · Accounts and fallback models

- **Labels:** `type/research` `area/gateway` `priority/p3` `status/needs-decision`
- **Milestone:** M6 · **Size:** M · **Depends on:** GW-06
- **Why:** OpenBot switches accounts and models by itself. Provider terms differ.
- **Accepted when:**
  - [ ] Terms are checked for each provider
  - [ ] A change of model is always shown in the transcript
- **Files:** `docs/plans/`

### HUB-19 · Browse the catalogues of a harness

- **Labels:** `type/feature` `area/adapters` `priority/p3` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** DSH-10
- **Why:** OpenHub runs no market of its own.
- **Accepted when:**
  - [ ] Descriptions are marked as the publisher's claim
  - [ ] An install shows the exact change
- **Files:** `core/screen/tools.blood`, adapters

### HUB-20 · Alerts on a watch

- **Labels:** `type/feature` `area/notifications` `priority/p3` `status/blocked`
- **Milestone:** M8 · **Size:** S · **Depends on:** HUB-02
- **Why:** Mirrored notifications come first. A watch app is a later choice.
- **Accepted when:**
  - [ ] Reads well on a watch
  - [ ] No approval on the watch (I-8)
- **Files:** `android/`

### HUB-21 · Reach the user in other messengers

- **Labels:** `type/research` `area/automation` `area/security` `priority/p3` `status/needs-decision`
- **Milestone:** M8 · **Size:** M · **Depends on:** GW-08
- **Why:** Slack, Telegram and others belong to the host.
- **Accepted when:**
  - [ ] A list of which are useful, with their terms
  - [ ] No approval through a messenger
- **Files:** `docs/plans/`

### HUB-22 · Several people on one computer

- **Labels:** `type/research` `area/security` `priority/p3` `status/needs-decision`
- **Milestone:** M8 · **Size:** M · **Depends on:** GW-03
- **Why:** OpenHub is for one owner today.
- **Accepted when:**
  - [ ] The owner says whether it is wanted
  - [ ] If so: roles, least right first, and a record of who approved
- **Files:** `docs/plans/`

### HUB-23 · More languages

- **Labels:** `type/feature` `area/i18n` `priority/p3` `status/blocked`
- **Milestone:** M8 · **Size:** M · **Depends on:** UX-04
- **Why:** Each needs a speaker as reviewer.
- **Accepted when:**
  - [ ] Same keys in every table
  - [ ] The reviewer is named
- **Files:** `core/text/`

### HUB-24 · Move sources to a second phone

- **Labels:** `type/feature` `area/security` `priority/p2` `status/blocked`
- **Milestone:** M8 · **Size:** M · **Depends on:** HUB-06
- **Why:** Replaces an account.
- **Accepted when:**
  - [ ] No server can read it
  - [ ] Both phones show the same code to compare
  - [ ] The old phone can be signed out
- **Files:** `core/state/`, `core/store/`

### HUB-25 · Warn when two agents share a folder

- **Labels:** `type/feature` `area/ui-ux` `priority/p2`
- **Milestone:** M4 · **Size:** S · **Depends on:** nothing
- **Why:** Two harnesses can overwrite each other. Only a hub sees both.
- **Accepted when:**
  - [ ] Warns once, names both, offers a worktree where possible
  - [ ] Only from reported folders on the same computer
- **Files:** `core/state/hub.blood`, `core/screen/new.blood`

### HUB-26 · Parity audit

- **Labels:** `type/research` `area/research` `priority/p1` `status/blocked`
- **Milestone:** M8 · **Size:** L · **Depends on:** DOC-02, MESH-08, HUB-13
- **Why:** D-25: parity is claimed only after it.
- **Accepted when:**
  - [ ] The ten tasks of REPORT §13.1 pass on a phone
  - [ ] Every row of ECOSYSTEM §2 and §7 has a run or a reason
  - [ ] The current OpenBot release was read again
- **Files:** `docs/coverage/`, `docs/ECOSYSTEM.md`


---

## Gateway

Parent: a new sub-epic "Gateway openhubd" of #5. Product code waits for M5. GW-01 and GW-02 are spike and text and may start now (D-93, accepted).

### GW-01 · Prove that Blood can run the gateway

- **Labels:** `type/research` `area/gateway` `priority/p1`
- **Milestone:** M5 · **Size:** M · **Depends on:** nothing
- **Why:** D-12 chooses Blood if processes, PTYs and sockets work, else Rust. The packages exist; processes and PTYs were not run.
- **Accepted when:**
  - [ ] A spike starts a program, a PTY and a WebSocket server on Linux and macOS
  - [ ] It runs for 24 hours with flat memory
  - [ ] A killed child leaves nothing behind
  - [ ] The result is a decision record
- **Files:** spike outside `core/`, `docs/DECISIONS.md`

### GW-02 · Specify OGP v1

- **Labels:** `type/spec` `area/gateway` `area/security` `priority/p1`
- **Milestone:** M5 · **Size:** M · **Depends on:** nothing
- **Why:** ADAPTERS §6 is an outline.
- **Accepted when:**
  - [ ] Every frame has a schema and an example fixture
  - [ ] Resume, version choice, limits and errors are defined
  - [ ] The threat model covers local web pages, stolen tokens and replay
- **Files:** `docs/OGP.md`, `fixtures/gateway/`

### GW-03 · openhubd: start, pair, revoke

- **Labels:** `type/feature` `area/gateway` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** GW-01, GW-02
- **Why:** The base of everything that must run while the phone sleeps.
- **Accepted when:**
  - [ ] Loopback only without the explicit setting
  - [ ] A code works once and for 5 minutes
  - [ ] A revoked device is refused at once
  - [ ] Stopping it leaves agents and files intact
  - [ ] Host and Origin are checked
- **Files:** `gateway/`, `tools/check`, `docs/SECURITY.md`

### GW-07 · Gateway adapter on the phone

- **Labels:** `type/feature` `area/gateway` `area/adapters` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** GW-03
- **Why:** One source that carries several harnesses.
- **Accepted when:**
  - [ ] The contract tests pass
  - [ ] No file in `core/ui`, `core/screen` or `core/state` names it
  - [ ] Reconnect resumes without a gap or a double
- **Files:** `core/adapter/gateway/`, `core/adapter/registry.blood`

### GW-04 · Claude Code connector

- **Labels:** `type/feature` `area/gateway` `area/adapters` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** GW-07
- **Why:** Third in the rollout order.
- **Accepted when:**
  - [ ] The inventory is complete
  - [ ] An exact approval leads to exactly that action
  - [ ] Start, prompt, stop and resume work
- **Files:** `gateway/connector/`, `docs/coverage/`

### GW-05 · Codex connector

- **Labels:** `type/feature` `area/gateway` `area/adapters` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** GW-07
- **Why:** Native stream.
- **Accepted when:**
  - [ ] As GW-04
- **Files:** `gateway/connector/`, `docs/coverage/`

### GW-06 · ACP connector

- **Labels:** `type/feature` `area/gateway` `area/adapters` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** GW-07
- **Why:** One connector opens many agents.
- **Accepted when:**
  - [ ] One ACP agent passes journeys 1, 3 and 4
  - [ ] A second one works by a definition file, without an app update
  - [ ] Approvals appear only when the full action is sent
- **Files:** `gateway/connector/`, `docs/ADAPTERS.md`

### GW-08 · Phone tools for agents over MCP

- **Labels:** `type/feature` `area/gateway` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** GW-07
- **Why:** D-14: ask, notify, request, send.
- **Accepted when:**
  - [ ] A timeout returns "no answer"
  - [ ] A request is marked as the agent's own claim and unlocks nothing
  - [ ] Each client has its own key and limits
- **Files:** `gateway/mcp/`, `core/state/`

### GW-09 · Any terminal program

- **Labels:** `type/feature` `area/gateway` `priority/p2` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** GW-07, OC-01
- **Why:** Fallback without structure.
- **Accepted when:**
  - [ ] Labelled "Terminal"
  - [ ] No approval, no guessed state
- **Files:** `gateway/connector/`

### GW-10 · Watch other sources and send push

- **Labels:** `type/feature` `area/gateway` `area/notifications` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** GW-03, HUB-03
- **Why:** DSH sends no push itself.
- **Accepted when:**
  - [ ] A DSH approval reaches a closed app
  - [ ] The content is sealed for the phone
- **Files:** `gateway/`

### GW-11 · More connectors, one by one

- **Labels:** `type/epic` `area/gateway` `area/adapters` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** L · **Depends on:** GW-06
- **Why:** Order of HARNESS-ROLLOUT: Gemini, Cursor, Cline, Kimi, Devin, Copilot, Vibe, Hermes, Grok, OpenClaw, Pi. One child issue each.
- **Accepted when:**
  - [ ] Each meets the definition of done in HARNESS-ROLLOUT
- **Files:** `gateway/connector/`, `docs/coverage/`

### GW-12 · Install, update and remove openhubd

- **Labels:** `type/feature` `area/gateway` `area/release` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** GW-03
- **Why:** The setup effort decides whether anyone uses it.
- **Accepted when:**
  - [ ] Linux and macOS: one signed package, starts at login as the user
  - [ ] Checksum and signature are checked before an update
  - [ ] Removing asks about its data
- **Files:** `gateway/`, `tools/`, `docs/`


---

## Agent mesh

Parent: a new sub-epic "Agent mesh" of #5.

### MESH-01 · Specify the mesh protocol

- **Labels:** `type/spec` `area/agent-mesh` `area/security` `priority/p1` `status/needs-decision`
- **Milestone:** M5 · **Size:** M · **Depends on:** DOC-04
- **Why:** Decisions D-93 to D-101 and REPORT §9 as a normative text.
- **Accepted when:**
  - [ ] Envelope, states, grants and limits have schemas and fixtures
  - [ ] Every row of the failure table has an expected result
  - [ ] A second person has read the threat model
- **Files:** `docs/MESH.md`, `fixtures/gateway/mesh/`

### MESH-02 · Send work to another agent from the phone

- **Labels:** `type/feature` `area/agent-mesh` `priority/p1`
- **Milestone:** M2 · **Size:** M · **Depends on:** REL-01
- **Why:** Phase 0. Uses the existing `Prompt` and `Create`; no gateway. First version includes "Ask for a second opinion" on a diff.
- **Accepted when:**
  - [ ] The user sees exactly what is sent and to where
  - [ ] One press sends one message; nothing is sent later
  - [ ] Both sessions show the link, also after a restart
  - [ ] Text that looks like a secret is named first
  - [ ] Lost connection gives a true result, never a second prompt
  - [ ] OpenCode to DSH and back was tried on a phone
- **Status, 2026-12-31:** built (D-112), all but the last criterion. The short way from a diff is not built.
- **Files:** `core/state/handoff.blood`, `core/screen/handoff.blood`, `core/app/route.blood`, `core/store/schema.blood`

### MESH-03 · Agent directory

- **Labels:** `type/feature` `area/agent-mesh` `area/agent-persona` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** MESH-01, GW-07, PER-01
- **Why:** Agents have no identity of their own yet.
- **Accepted when:**
  - [ ] All agents of all gateways in one list with age
  - [ ] The user writes or confirms each purpose
  - [ ] A peer sees only what a grant names
- **Files:** `core/model/agent.blood`, `core/state/mesh.blood`, `core/screen/directory.blood`, `gateway/directory/`

### MESH-04 · Mailbox: send, receive, answer

- **Labels:** `type/feature` `area/agent-mesh` `area/gateway` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** MESH-01, GW-03, MESH-05
- **Why:** The heart of the mesh on one computer.
- **Accepted when:**
  - [ ] A repeated id has one effect
  - [ ] Every transition of REPORT §9.6 is tested
  - [ ] Killing the gateway at each step gives a true state
  - [ ] Answers to several recipients start one turn
  - [ ] A full mailbox refuses and loses nothing
- **Files:** `gateway/mailbox/`, `core/model/mesh.blood`

### MESH-05 · Grants

- **Labels:** `type/feature` `area/agent-mesh` `area/security` `priority/p0` `status/blocked`
- **Milestone:** M5 · **Size:** L · **Depends on:** MESH-01, GW-03
- **Why:** No message without permission. It is P0 because nothing of the mesh may ship without it.
- **Accepted when:**
  - [ ] Default is refused
  - [ ] An unknown and a forbidden name give the same answer
  - [ ] Rights never exceed those of the receiver
  - [ ] Revoking works at once and offers to stop running work
  - [ ] Widening takes a second press
- **Files:** `gateway/grants/`, `core/screen/grants.blood`, `docs/SECURITY.md`

### MESH-06 · Mesh tools for agents

- **Labels:** `type/feature` `area/agent-mesh` `area/gateway` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** MESH-04, GW-08
- **Why:** Five tools of REPORT §9.12 (list, ask, answer, wait, stop) and a framed prompt for harnesses without MCP. The space tools come with MESH-08.
- **Accepted when:**
  - [ ] The sender cannot be forged by the agent
  - [ ] Waiting ends after at most 25 s
  - [ ] Two different harnesses finish an ask and an answer
- **Files:** `gateway/mcp/`

### MESH-07 · Limits, pause and stop everything

- **Labels:** `type/feature` `area/agent-mesh` `area/security` `priority/p0` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** MESH-04
- **Why:** OpenBot has reports of an endless loop and of a silent stop.
- **Accepted when:**
  - [ ] Two agents that answer each other pause at the limit
  - [ ] The pause is a request that names the chain
  - [ ] Stop everything reports what could not be stopped
- **Files:** `gateway/mailbox/`, `core/state/mesh.blood`, `core/screen/`

### MESH-14 · Activity log

- **Labels:** `type/feature` `area/agent-mesh` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** S · **Depends on:** MESH-04
- **Why:** Who asked whom, when and with which grant.
- **Accepted when:**
  - [ ] No message text in it
  - [ ] Filter by agent, computer and refused
  - [ ] It has a size limit
- **Files:** `gateway/`, `core/screen/activity.blood`

### MESH-15 · Thread screen and origin of messages

- **Labels:** `type/feature` `area/agent-mesh` `area/ui-ux` `priority/p1` `status/blocked`
- **Milestone:** M5 · **Size:** M · **Depends on:** MESH-04
- **Why:** `Author` knows only User and Agent today.
- **Accepted when:**
  - [ ] A message of another agent never appears as "You"
  - [ ] Each state of REPORT §9.6 has words in both languages
  - [ ] Old cached transcripts still open
  - [ ] A request raised by it says who asked, apart from the action
- **Files:** `core/model/block.blood`, `core/screen/thread.blood`, `core/text/`

### MESH-09 · Link two computers

- **Labels:** `type/feature` `area/agent-mesh` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M6 · **Size:** L · **Depends on:** MESH-05, MESH-07, GW-12
- **Why:** Pinned keys, sealed envelopes, no rights by default.
- **Accepted when:**
  - [ ] Pairing alone allows nothing
  - [ ] A changed key blocks until it is compared again
  - [ ] Test vectors pass on both ends and in a second implementation
  - [ ] The design was read by a second person before release
- **Files:** `gateway/link/`, `docs/MESH.md`, `docs/SECURITY.md`

### MESH-10 · Keep messages for a computer that is off

- **Labels:** `type/feature` `area/agent-mesh` `priority/p1` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** MESH-09
- **Why:** OpenBot's links fail when the peer is offline.
- **Accepted when:**
  - [ ] An ask sent to a sleeping computer is answered after it wakes
  - [ ] It expires at its time and says so
  - [ ] The phone shows since when it waits
- **Files:** `gateway/link/`, `gateway/mailbox/`

### MESH-11 · Send files between computers

- **Labels:** `type/feature` `area/agent-mesh` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** MESH-09
- **Why:** OpenBot stops at 512 KiB per request.
- **Accepted when:**
  - [ ] A 200 MiB file continues after an interruption
  - [ ] A wrong hash is refused
  - [ ] Files land in one folder and are never run
- **Files:** `gateway/link/`, `gateway/files/`

### MESH-12 · Blind relay that the user runs

- **Labels:** `type/feature` `area/agent-mesh` `area/security` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** L · **Depends on:** MESH-09
- **Why:** For two computers without a common network. OpenHub runs no service.
- **Accepted when:**
  - [ ] Its memory and logs hold no content
  - [ ] It limits size and rate for each node
  - [ ] Direct is used when it works, and the path is shown
- **Files:** `gateway/relay/`

### MESH-08 · Spaces: tasks, notes and files of a team

- **Labels:** `type/feature` `area/agent-mesh` `area/agent-persona` `priority/p2` `status/blocked`
- **Milestone:** M8 · **Size:** L · **Depends on:** MESH-06, MESH-07, MESH-15
- **Why:** One idea in place of channels, shared folder and shared tables.
- **Accepted when:**
  - [ ] A task has one owner at every moment
  - [ ] Two writes at once show a conflict with both texts
  - [ ] Stop, continue and reassign work from the phone
  - [ ] A removed member reads nothing new
- **Files:** `gateway/space/`, `core/screen/space.blood`, `core/state/mesh.blood`

### MESH-13 · Reactions

- **Labels:** `type/feature` `area/agent-mesh` `priority/p3` `status/blocked`
- **Milestone:** M8 · **Size:** S · **Depends on:** MESH-15
- **Why:** A sign of having seen a message, without a turn.
- **Accepted when:**
  - [ ] Starts no turn
  - [ ] Has a spoken label
- **Files:** `core/model/mesh.blood`, `core/screen/thread.blood`

### MESH-16 · Fault and attack tests of the mesh

- **Labels:** `type/chore` `area/agent-mesh` `area/security` `priority/p1` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** MESH-10
- **Why:** The promises of REPORT §9.15 and §12.
- **Accepted when:**
  - [ ] Each failure row and T-1 to T-13 has a test or a written reason
  - [ ] Lost, repeated, late and reordered messages are simulated
- **Files:** `gateway/test/`, `fixtures/gateway/mesh/`

### MESH-17 · A2A edge

- **Labels:** `type/research` `area/agent-mesh` `priority/p3` `status/needs-decision`
- **Milestone:** M8 · **Size:** L · **Depends on:** MESH-16
- **Why:** For agents outside OpenHub. Version 1.0.1 was read.
- **Accepted when:**
  - [ ] State mapping has fixtures
  - [ ] An outside agent needs a grant like any other
- **Files:** `gateway/`, `docs/MESH.md`

### MESH-18 · OpenBot as a source

- **Labels:** `type/research` `area/agent-mesh` `area/adapters` `priority/p3` `status/needs-decision`
- **Milestone:** M8 · **Size:** M · **Depends on:** GW-07
- **Why:** Planned for M8. Its MCP server lists agents and starts tasks.
- **Accepted when:**
  - [ ] Tried against a real server with a scoped key
  - [ ] Its terms allow it
  - [ ] What its interface lacks is written in the coverage
- **Files:** `gateway/connector/`, `docs/coverage/`


---

## Flows

Parent: a new sub-epic "Flows" of #5.

### FLOW-01 · Specify durable flows

- **Labels:** `type/spec` `area/flows` `priority/p1` `status/needs-decision`
- **Milestone:** M6 · **Size:** M · **Depends on:** DOC-04
- **Why:** Decisions D-102 and D-103 and REPORT §10 as a normative text.
- **Accepted when:**
  - [ ] Every state and step has a schema and a fixture
  - [ ] The result of a crash is given for each step
  - [ ] The words for each wait are written in both languages
- **Files:** `docs/FLOWS.md`, `fixtures/gateway/flows/`

### FLOW-02 · Run flows on the computer

- **Labels:** `type/feature` `area/flows` `area/gateway` `priority/p1` `status/blocked`
- **Milestone:** M6 · **Size:** L · **Depends on:** FLOW-01, GW-07
- **Why:** Until done, until stopped or until a limit, and truthful about which.
- **Accepted when:**
  - [ ] Killing the gateway in each step gives the right state or "needs you"
  - [ ] No changing step is repeated blindly
  - [ ] Until stopped cannot be saved without a daily limit
  - [ ] Paused by an unreachable computer is never shown as running
- **Files:** `gateway/flow/`, `core/model/flow.blood`

### FLOW-03 · Schedules for harnesses without them

- **Labels:** `type/feature` `area/flows` `area/automation` `priority/p1` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** FLOW-02
- **Why:** Native automations are used where they exist (D-48).
- **Accepted when:**
  - [ ] Change of clock and time zone is tested
  - [ ] Missed runs follow the user's choice
  - [ ] The app never creates both kinds for one job
- **Files:** `gateway/flow/`, `core/state/`

### FLOW-04 · Make and watch a flow on the phone

- **Labels:** `type/feature` `area/flows` `area/ui-ux` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** L · **Depends on:** FLOW-02
- **Why:** A list of steps, no canvas.
- **Accepted when:**
  - [ ] Shows every agent, folder and right before saving
  - [ ] A run shows the reason for each wait
  - [ ] Works with TalkBack, 200% and Persian
  - [ ] Pause and stop take one press
- **Files:** `core/screen/flow.blood`, `core/state/flow.blood`

### FLOW-05 · Start a flow by webhook or event

- **Labels:** `type/feature` `area/flows` `area/automation` `area/security` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** FLOW-02
- **Why:** Needs an address that the sender can reach.
- **Accepted when:**
  - [ ] Signature is checked; a repeat does nothing
  - [ ] The content is data, never a command
  - [ ] Off by default
- **Files:** `gateway/flow/`

### FLOW-06 · Checks that end a flow

- **Labels:** `type/feature` `area/flows` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** FLOW-02
- **Why:** Done should mean checked, not "the turn ended".
- **Accepted when:**
  - [ ] A command check and a model check are named differently
  - [ ] A failed check returns its output to the agent
  - [ ] The limit ends a check that never passes
- **Files:** `gateway/flow/`

### FLOW-07 · Flows across agents

- **Labels:** `type/feature` `area/flows` `area/agent-mesh` `priority/p2` `status/blocked`
- **Milestone:** M6 · **Size:** M · **Depends on:** FLOW-02, MESH-06
- **Why:** Builder, then reviewer, then a question to the user.
- **Accepted when:**
  - [ ] Uses the same grants as the mesh
  - [ ] A handoff that is refused pauses the flow with the reason
- **Files:** `gateway/flow/`, `gateway/mailbox/`
