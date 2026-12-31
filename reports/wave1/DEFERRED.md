# Idle backlog: the OpenBot parts kept for later

Written 2026-12-31. Nothing here was created on GitHub.

**The owner's answer.** These parts are not dropped. OpenHub builds them for free when there is nothing else to develop. Free means no paywall, no paid tier, no fee and no advertising. The rules for picking one are in `docs/DEVELOPMENT.md` §7.

**Evidence.** Facts about OpenBot come from its public pages, documentation and source at commit `c316b40`, all read, none run. What was not checked is marked **[U]**. Legal notes name a risk. They are not legal advice.

## 1. Label

| Field | Value |
| --- | --- |
| Name | `priority/when-idle` |
| Colour | `ededed` |
| Description | Wanted and free, in no milestone; taken only when nothing else is ready |

It replaces `priority/p0` to `priority/p3`. These issues have **no GitHub milestone**.

## 2. The list

| Id | Part of OpenBot | Excluded in | Needs a decision before code | Size |
| --- | --- | --- | --- | --- |
| IDLE-00 | Epic for all of them | – | – | – |
| IDLE-01 | Hosted servers | D-90, REPORT §6.6, §14 | Only if OpenHub itself is to host, or the phone is to rent a server | L |
| IDLE-02 | Billing | D-90, REPORT §6.6, §14 | Only if money is ever taken | M |
| IDLE-03 | Wallet | D-90, REPORT §6.6, §14 | **Yes** | L |
| IDLE-04 | CRM | D-90, REPORT §6.6, §14 | **Yes** | L |
| IDLE-05 | App Studio, the app builder | D-90, REPORT §6.6, §14 | Only to run made apps inside OpenHub (I-1, I-2) | M |
| IDLE-06 | Email client | D-90, REPORT §6.6, §14 | **Yes** | L |
| IDLE-07 | Own marketplace | D-90, HUB-19 | **Yes** | L |
| IDLE-08 | Car | REPORT §6.2, §11 as a true limit | **Yes**, for anything beyond listening (I-8) | M |
| IDLE-09 | iPhone, desktop and web clients | REPORT §11, "not in the product definition" | **Yes** (product definition, I-2) | L |
| IDLE-10 | Smaller OpenBot surfaces that no table names | Found while writing this | No; it is a check | S |

IDLE-01 to IDLE-07 are the parts the owner spoke about. IDLE-08 to IDLE-10 are my additions from the same documents, so that they are not lost. The owner may drop them.

**Suggested order when idle:** IDLE-10, IDLE-02, IDLE-05, IDLE-01, IDLE-06, IDLE-07, IDLE-04, IDLE-03, IDLE-08, IDLE-09. Cheap and safe comes first; money and other people's data come late.

**For every issue.** Use the *Feature / task* template and add the common criteria of ISSUES.md §1. Common non-goals: no payment to OpenHub, no OpenHub account, no analytics, no OpenBot code, text or art. A source that reports nothing shows nothing (I-10). Work in `gateway/` has no product code before M5 (D-93).

---

## 3. Issues

### IDLE-00 · Epic: When idle — OpenBot parts kept for later

- **Labels:** `type/epic` `area/research` `priority/when-idle` `status/audit`
- **Parent:** none. Link #5, but do not make this a child of it. A child would keep #5 open, and these parts must not hold up the parity audit.
- **Accepted when:**
  - [ ] IDLE-01 to IDLE-10 exist and are linked
  - [ ] Each review of DEVELOPMENT §7 left a dated comment
  - [ ] Each child is done, moved to a milestone, or dropped by the owner with a reason

### IDLE-01 · Run openhubd on a server the user already has

- **Labels:** `type/feature` `area/gateway` `area/security` `priority/when-idle` `status/blocked` `size/l`
- **In OpenBot:** a paid Linux machine that OpenBot rents and runs for the user, €30 to €100 a month. It lets agents work while the laptop is off. Model access is not included.
- **Free version:** a guide and a checked install for a computer the user owns or rents: a spare PC, a home server or a VPS. The phone adds it like any other computer, and shows whether it is on and which version runs. OpenHub hosts nothing and pays for nothing. The user's own provider bill stays, and the guide says so.
- **Owner questions:**
  1. Should OpenHub ever run servers itself? Recommended: no. It costs money every month, so "free" could not last. It also changes D-25.
  2. May the phone create a server at a provider with the user's key? Recommended: no. That key can spend money and delete machines.
- **Risk:** a server on the internet is attacked all day. If OpenHub hosted, it would also answer for other people's data, abuse and tax.
- **Accepted when:**
  - [ ] On a clean Linux server without a screen, the guide leads to a paired phone
  - [ ] It runs as a normal user, never as root, and starts again after a reboot
  - [ ] It listens on loopback only; the phone reaches it by overlay or tunnel; a public bind needs the explicit setting
  - [ ] No SSH key, provider key or server password passes through the phone
  - [ ] Updating and removing work, and removing asks about data
  - [ ] The guide names what the user pays to others
- **Files:** `gateway/`, `docs/`, `docs/SECURITY.md` §11
- **Depends on:** GW-03 (#99), GW-12 (#104). MESH-09 (#114) for a link to the laptop

### IDLE-02 · Show plan, cost and bills that a source reports

- **Labels:** `type/feature` `area/adapters` `area/ui-ux` `priority/when-idle` `status/blocked` `size/m`
- **In OpenBot:** a billing page for server plans, commercial licences by seat, credits for pictures and videos, invoices through Stripe, and a referral credit.
- **What free can honestly mean:** OpenHub sells nothing, so it has no bills of its own. It can help the user see what *others* charge:
  - the plan, renewal date and limits that a harness reports;
  - reported cost by day, folder and agent, kept on the phone with its age;
  - an alert when a reported cost passes a number the user set;
  - a link that opens the provider's own billing page in the browser.
- **Left out:** card data, checkout, invoices, seats, credits, referrals.
- **Boundary:** HUB-10 (#76) shows today's usage of all sources and stays P2 in M4. Signing in to and switching accounts is ECOSYSTEM C-42 in M6. This issue is only the history, the alert and the link.
- **Owner questions:** none for this version. Taking money in any form, donations included, would need a decision first.
- **Risk:** a reported cost can be late or an estimate by the harness. The alert informs; it cannot stop spending, and the text says so. Taking payments would bring tax, refund, consumer and app-store rules.
- **Accepted when:**
  - [ ] Every number names its source and its time; none is computed from a price list
  - [ ] Different currencies and units are never added together
  - [ ] Missing days are gaps, not zero
  - [ ] The alert says "reported cost", and that agents go on working
  - [ ] No account number, card or invoice is stored or logged
  - [ ] A source without cost data shows no page
- **Files:** `core/adapter/`, `core/state/`, `core/store/schema.blood`, `core/screen/`, `core/text/`
- **Depends on:** HUB-10 (#76), DSH-18 (#55); HUB-02 (#73) for the alert

### IDLE-03 · Show payment requests of agents, without holding money

- **Labels:** `type/spec` `area/security` `area/adapters` `priority/when-idle` `status/needs-decision` `size/l`
- **In OpenBot:** a crypto wallet per computer (NEAR Intents, a beta that uses real money). Agents ask to pay a site, and a card in the chat shows amount, site and reason. The default is $25 a day for the whole wallet, and all agents may ask. "Always allow" can pay one site up to a daily limit.
- **What free can honestly mean:** OpenHub takes no fee and holds no money. The wallet belongs to the harness or to a tool on the computer. Three steps, and only the first is proposed:

| Step | What | Verdict |
| --- | --- | --- |
| 1 | Show payments that a source reports: amount, currency, receiver, reason, state, time | Proposed, read-only |
| 2 | Answer a payment when the source itself raises it as an approval | Only with a decision. Once only, never "always" |
| 3 | Hold keys, a seed or a passkey, or send money | Recommended: no |

- **Owner questions:**
  1. Is step 1 enough? Recommended: yes.
  2. May step 2 come later, and with which limit?
  3. Is step 3 ruled out for good? Recommended: yes.
- **Security risk, high:** payments cannot be taken back. A web page or message can talk an agent into asking. A lost key is lost money. The project has no audited cryptography for this, and I-13 excludes a wallet library in Java.
- **Legal risk, high:** holding or moving money for others may need a licence, identity checks and sanctions checks, depending on the country. App stores have rules of their own. A lawyer must be asked before step 3. **[U]**
- **Accepted when, for this specification:**
  - [ ] It is known which harness or tool really reports payments; if none does, the result says so and nothing is built
  - [ ] The three answers are in `docs/DECISIONS.md`
  - [ ] The threat model covers a false receiver, a changed amount, a repeat and a talked-into agent
  - [ ] For step 2: I-8 holds, with the full receiver, amount, currency, network and fee shown; not from a notification
  - [ ] No key, seed or full wallet address is in a log
- **Files:** `docs/SECURITY.md`, `docs/plans/`; later `core/model/request.blood`, `core/adapter/`
- **Depends on:** a source that reports payments; GW-07 (#96) if it is a tool on the computer

### IDLE-04 · People and follow-ups from the user's own records

- **Labels:** `type/spec` `area/adapters` `area/security` `priority/when-idle` `status/needs-decision` `size/l`
- **In OpenBot:** an experimental page, off by default, with leads and customers, their status, tags, plans and payments. Chosen agents may read it and propose changes. Its phone app does not show it.
- **Free version:** the user's records stay where they are: a table, a file or a CRM they already use, reached by a connector on the computer. The phone shows a person, the last contact and the next step, and lets the user accept a change that an agent proposes. OpenHub keeps no customer database in a cloud.
- **Owner questions:**
  1. Connect to existing records, or also keep a small list of its own on the computer? Recommended: connect first.
  2. Which system first?
  3. May the phone's contacts ever be used? SECURITY §10 says no contacts permission. Recommended: keep that.
- **Risk:** these are other people's personal data. Privacy law, for example the GDPR, gives them rights to see and delete it. Payments of customers are not tracked in version 1.
- **Accepted when:**
  - [ ] The three answers are recorded before any code
  - [ ] An agent can read only what the user allowed, and only propose a change
  - [ ] A proposed change shows old and new, and names the revision it read; a newer one is not overwritten
  - [ ] Cached records are sealed, show their age and go when the source is removed
  - [ ] No name, address or note is in a log, widget or lock-screen notification
- **Files:** `gateway/connector/`, `core/model/`, `core/state/`, `core/screen/`, `docs/SECURITY.md`
- **Depends on:** GW-07 (#96), app connectors of M6 (ECOSYSTEM C-17); MESH-08 (#119) if a list of its own is chosen

### IDLE-05 · Make a small app with an agent and open it in the browser

- **Labels:** `type/feature` `area/ui-ux` `area/adapters` `priority/when-idle` `status/blocked` `size/m`
- **In OpenBot:** App Studio, an experimental page. The user describes an app or game, an agent builds it, the user tries it inside OpenBot, changes it in words, goes back to an older version, and shares or withdraws a link.
- **Free version:** any harness already can build an app. OpenHub adds a guided start: describe it, choose folder and agent, begin. The session then shows the result with **Open** (in the user's browser), **Change**, and **Earlier versions**. Versions come from git or from the harness's checkpoints. Files stay on the user's computer.
- **Conflict:** showing the app *inside* OpenHub breaks I-1 and I-2, and D-13 for code from a server. It stays out. The rest breaks no invariant.
- **Owner questions:** should there be a public share link? It needs the user's own tunnel or web space. Recommended: not in version 1.
- **Risk:** the made app is code from a model. It runs in the browser and on the computer with the user's rights. A preview must not be open to the whole network by accident.
- **Accepted when:**
  - [ ] From an idea to the page in the browser without typing a command
  - [ ] The full address is shown before it opens; an address that cannot be reached is explained
  - [ ] Going back names what is undone, and keeps the newer version where the source allows it
  - [ ] No web content is drawn in OpenHub; the WebView guard passes
  - [ ] Without a preview, the app says so and offers the files
- **Files:** `core/screen/new.blood`, `core/screen/session.blood`, `core/state/`, `core/text/`
- **Depends on:** previews (ECOSYSTEM C-36, M6; **no issue found for it**), rewind and checkpoints (C-6)

### IDLE-06 · Read and answer mail through the user's computer

- **Labels:** `type/spec` `area/automation` `area/security` `priority/when-idle` `status/needs-decision` `size/l`
- **In OpenBot:** an Email page for Gmail, Microsoft 365 and other mailboxes. Agents write drafts, and a card asks before sending; an agent can be allowed to send without asking. Its phone app has no Email page.
- **Free version:** a small mail view, not a full client. The connector on the computer holds the sign-in. The phone shows messages as plain text, a draft by an agent, and one **Send** button. **Open in mail app** hands over the rest.
- **Boundary:** HUB-14 (#82), follow-ups from mail and calendar, stays P3 in M6. This issue starts where the user wants to read and answer.
- **Owner questions:**
  1. Is this wanted at all beside HUB-14 and the phone's own mail app?
  2. Which mailbox first? Recommended: one with open standards (IMAP).
  3. May an agent ever send without asking? Recommended: no.
- **Conflict:** showing HTML mail breaks I-1. Mail is reduced to text at the edge, and pictures from the web are not loaded.
- **Risk, high:** mail is written by strangers and can carry orders for the agent. A mailbox also opens other accounts through password resets. Some providers demand a paid security review for full mail access **[U]**; that could end "free" for them.
- **Accepted when:**
  - [ ] The three answers and a threat model are recorded before any code
  - [ ] Password and token stay on the computer; sign-in finishes in the browser
  - [ ] Before sending, the user sees all receivers, subject, full text and files; one press sends one mail
  - [ ] After a lost connection the state is true, and nothing is sent twice
  - [ ] Text of a mail is marked as data for agents, and unlocks nothing
  - [ ] One-time codes and reset links are not shown to agents where they are recognised, and the limit of that is stated
  - [ ] No subject, address or text is in a log
- **Files:** `gateway/connector/`, `core/model/`, `core/state/`, `core/screen/`, `docs/SECURITY.md`
- **Depends on:** GW-07 (#96), GW-08 (#107), HUB-14 (#82)

### IDLE-07 · An open index of connectors, skills and plugin manifests

- **Labels:** `type/spec` `area/adapters` `area/security` `priority/when-idle` `status/needs-decision` `size/l`
- **In OpenBot:** a public marketplace with agents, skills and apps, pages per listing, publishing from the app and reports of bad entries.
- **Free version:** a list, not a shop. A signed data file in a public repository names each entry with author, licence, address, fixed version, hash and requested rights. The phone can browse it. Anyone can offer an entry by a pull request, or add the address of another index. No accounts, prices, ratings or paid places.
- **Boundary:** HUB-19 (#86) browses the catalogues that a *harness* offers and stays P3 in M6. This issue is an index of our own. ISSUES.md says today that OpenHub runs no market of its own, so this needs a decision.
- **Owner questions:**
  1. Does OpenHub want an index of its own, or are harness catalogues enough?
  2. Who reads new entries, and how fast is a bad one removed?
  3. May it be hosted as files on GitHub?
- **Risk, high:** a connector or skill is code on the user's computer. One bad entry reaches everyone. Being listed looks like a recommendation. Entries have licences and names of their own.
- **Accepted when:**
  - [ ] The three answers are recorded, with rules for listing and removal
  - [ ] An entry is data only; the app runs none of it (D-13, I-2)
  - [ ] Connectors are installed on the computer only; the phone shows how (SECURITY §11)
  - [ ] Signature, version and hash are checked; a changed entry is refused with a reason
  - [ ] Every description is marked as the author's claim
  - [ ] A withdrawn entry is shown as withdrawn to those who have it
  - [ ] Browsing sends no identity
- **Files:** `docs/`, `gateway/`, `core/screen/tools.blood`, `docs/SECURITY.md` §14
- **Depends on:** HUB-19 (#86), GW-06 (#100), GW-12 (#104)

### IDLE-08 · Hear alerts in the car

- **Labels:** `type/research` `area/notifications` `area/voice` `priority/when-idle` `status/needs-decision` `size/m`
- **In OpenBot:** CarPlay reads an approval aloud. Android Auto is left out of its production builds.
- **Free version:** Android Auto reads a short alert: "Two agents need you." The decision waits for the phone. Nothing else.
- **Conflict:** any approval by voice or in the car breaks I-8. It stays out. A spoken reply to an agent is a question for the owner.
- **Risk:** distraction while driving; others in the car hear it. Whether it works without a Google library is not checked **[U]** (I-13).
- **Accepted when:**
  - [ ] A written result says whether the Android SDK alone is enough
  - [ ] Off by default; no title, path or command is read aloud unless the user chose it
  - [ ] No path in the car can allow or deny
- **Files:** `docs/plans/`; later `android/`, `core/surface/`
- **Depends on:** HUB-02 (#73)

### IDLE-09 · Study OpenHub on iPhone, desktop and web

- **Labels:** `type/research` `area/release` `priority/when-idle` `status/needs-decision` `size/l`
- **In OpenBot:** apps for macOS, Windows, Linux, iPhone and Android, a web client and a Chrome extension.
- **Free version:** the same app on one more platform, if Blood can draw there. No paid version.
- **Conflict:** AGENTS §1 defines OpenHub as a native Android app. A web client or browser extension breaks I-2 and is not proposed. I-4 describes a Java shim; another platform needs its own.
- **Owner questions:** is another platform wanted, and which one first? For the iPhone: who pays Apple's yearly developer fee?
- **Accepted when:**
  - [ ] What Blood supports today is tried with the pinned version, not assumed
  - [ ] The size of the shim for one platform is estimated from the ops in use
  - [ ] The result is a decision record
- **Files:** `docs/plans/`, `docs/DECISIONS.md`
- **Depends on:** the first public release (REL-03, #16)

### IDLE-10 · Check OpenBot surfaces that no table names

- **Labels:** `type/research` `area/research` `priority/when-idle` `status/audit` `size/s`
- **Why:** some OpenBot features have no row in the gap matrix or in ECOSYSTEM §2, or are only named in a list. They must not be lost.

| Surface | First thought |
| --- | --- |
| Dashboard pages that agents write | They are web pages, so not drawn here (I-1). Native cards from data may do (D-13) |
| Publishing a page or site to the web | Needs hosting. The harness and the user's own web space do it |
| Library of all files | Files of all sessions in one list may be useful |
| Side panel of the Android assistant | Share target (HUB-05, #72) covers part of it |
| Chrome extension | It is JavaScript (I-2). Not possible here |
| Shared tables for agents | Notes of a space (MESH-08, #119) cover part of it |
| Charts in answers | Native drawing from reported data; no script |
| Pictures and videos for credits | Only through a harness that offers it |

- **Accepted when:**
  - [ ] Each line has a row in ECOSYSTEM, an issue, or a written reason
  - [ ] The OpenBot release of that day was read again
- **Files:** `docs/ECOSYSTEM.md`, `docs/research/openbot/`
- **Depends on:** nothing

---

## 4. Conflicts that need a decision first

| Issue | Rule | What is not allowed without a new decision |
| --- | --- | --- |
| IDLE-01 | D-25, no OpenHub cloud | Servers run by OpenHub |
| IDLE-02 | None | Only taking money would need one |
| IDLE-03 | I-8, I-13, SECURITY | Paying from the phone, holding keys. Legal advice needed |
| IDLE-04 | SECURITY §10 | Contacts permission, a customer database |
| IDLE-05 | I-1, I-2, D-13 | Running a made app inside OpenHub |
| IDLE-06 | I-1 | HTML mail; sending without a press |
| IDLE-07 | D-13, I-2, SECURITY §11 | Installing connectors from the phone; a shop of our own |
| IDLE-08 | I-8 | Any answer to an approval in the car |
| IDLE-09 | AGENTS §1, I-2, I-4 | Any other platform; a web client at all |

The free versions above avoid I-1, I-2 and I-8. IDLE-03, 04, 06, 07, 08 and 09 still wait for the owner's answers.

## 5. Existing issues

**None of the 120 filed issues is itself one of the excluded parts.** No relabelling follows directly from the owner's answer.

**Recommended for `priority/when-idle`.** These five are P3 today. No scope in ROADMAP and no row in ECOSYSTEM names them, so they gate nothing. Remove P3 and the M6 or M8 milestone. This is my proposal; the lead decides. ISSUES.md still shows them as P3.

| Issue | GitHub | Reason |
| --- | --- | --- |
| HUB-18 Accounts and fallback models | #85 | Switching by itself is in no scope. Plain account management (C-42) stays in M6 and is not touched |
| HUB-20 Alerts on a watch | #91 | In no scope. Mirrored notifications come with HUB-02 |
| HUB-21 Reach the user in other messengers | #88 | In no scope |
| HUB-22 Several people on one computer | #90 | In no scope; OpenHub is for one owner |
| MESH-17 A2A edge | #123 | Only the research names it |

**Must not get the label.** Their milestone names them, so they keep P3: HUB-14 (#82), HUB-15 (#83), HUB-16 (#87), HUB-17 (#84), HUB-19 (#86), HUB-23 (#89), MESH-13 (#120), MESH-18 (#122). The DSH and OpenCode issues in P3 wait for a server or a milestone and also stay.

**Other changes from the owner's answers.** Already made in `docs/research/openbot/ISSUES.md`; GitHub still needs them.

| Issue | GitHub | Change |
| --- | --- | --- |
| DOC-02 | #12 | Remove `status/needs-decision`. Close when the IDLE issues exist and the ten tasks are written down as the parity test |
| DOC-03 | #13 | "Each open issue has a milestone" gets the exception for `priority/when-idle` |
| PER-04 | #34 | Remove `status/needs-decision`. "No colour is used" becomes "white until the user chooses one; never shows a state" |
| GW-01 | #95 | Remove `status/needs-decision`; may start now (D-93) |
| MESH-02 | #106 | Remove `status/needs-decision` (D-101) |
| HUB-03 | #69 | `status/needs-decision` becomes `status/blocked`; it waits for HUB-02 (D-106) |
| MESH-12 | #121 | `status/needs-decision` becomes `status/blocked`; it waits for MESH-09 (D-100) |

**Text only, not made anywhere yet:** HUB-10 (#76), HUB-14 (#82) and HUB-19 (#86) should link IDLE-02, IDLE-06 and IDLE-07 and name the boundary. HUB-26 (#92) should say that idle issues do not count in the audit.

## 6. Not turned into issues

| Part | Reason |
| --- | --- |
| Approving by voice, watch, swipe, widget or in bulk | I-8. A safety rule, not a missing feature |
| Agents running on the phone itself | Android stops background work |
| OpenBot accounts, its relay, its Obsidian plugin, its built-in browser | D-25 reaches the same result another way |
| Canvas for workflows | FLOW-04 (#126) uses a list of steps, which suits a phone and TalkBack |
| Licences by seat, referral credit | They exist only to sell; OpenHub is free under MIT |
| Analytics | SECURITY §12: none |

**Gap seen on the way:** ECOSYSTEM §2 plans notes from an Obsidian vault for M6, and C-36 plans previews for M6. I found no issue for either.
