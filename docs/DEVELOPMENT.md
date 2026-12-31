# Development workflow

How work is planned, tracked, verified and landed. `AGENTS.md` holds the hard rules; this file says how they are carried from an idea to `main`. When the two disagree, `AGENTS.md` and `docs/DECISIONS.md` win.

## 1. The issue is the source of truth

Every bug, feature, design change, audit fix, research question and release task has a GitHub issue in `aturzone/openhub` **before** code is written. Small typo fixes may be made directly; everything else is tracked.

- **Epics** (`type/epic`) are outcomes a user can see, such as a complete harness, a design system, a scanner, agent mesh or a release. An epic lists its child issues and its acceptance matrix and stays open until every child is closed and the phone QA is recorded.
- **Child issues** are the smallest change that can be verified on its own. Split an item that needs more than one kind of verification or touches independent layers.
- **Audit findings** stay one issue per finding when they have different acceptance tests; group only mechanical repeats. Link to the report and section instead of pasting its whole text.
- An issue that needs an owner choice gets `status/needs-decision`, names the exact question and offers the options in the body. No code that depends on the answer lands before it is recorded in `docs/DECISIONS.md`.

### Labels

Every issue has one `type/*`, at least one `area/*` and one `priority/*`. Status labels are changed as the work moves.

| Group | Labels | Use |
| --- | --- | --- |
| Type | `type/epic`, `type/feature`, `type/bug`, `type/design`, `type/research`, `type/spec`, `type/chore`, `type/docs` | What kind of work it is |
| Priority | `priority/p0` ... `priority/p3`, `priority/when-idle` | P0 truth/safety/blocker; P1 current core; P2 comfort; P3 later or externally blocked; when-idle is below P3: wanted, free, in no milestone, taken only when nothing else is ready (§7) |
| Area | `area/opencode`, `area/dsh`, `area/adapters`, `area/ui-ux`, `area/design-system`, `area/qr-scan`, `area/agent-mesh`, `area/agent-persona`, `area/flows`, `area/gateway`, `area/security`, `area/performance`, `area/accessibility`, `area/i18n`, `area/release`, `area/research` | Where the work lives |
| Status | `status/audit`, `status/in-progress`, `status/blocked`, `status/needs-decision`, `status/phone-qa` | Where the work stands |

Status flow: `status/audit` (from a report, not scoped) → `status/in-progress` → `status/phone-qa` (host checks and builds are green, waiting for a real device) → closed. `status/blocked` and `status/needs-decision` are removed when the blocker is gone. GitHub's built-in `bug`, `enhancement`, `documentation`, `question` labels may be added for discovery but never replace the scoped labels above.

## 2. Definition of Ready

An issue is ready for implementation only when its body states:

1. **Problem and evidence** — what fails or is missing, with report, fixture, screen or issue link; no invented product reason.
2. **Scope and non-goals** — what is included, what is deliberately left out and why (including true phone/platform limits).
3. **Invariants touched** — the relevant `I-*` rules, decisions and budget/security/accessibility constraints. A new decision is named; it is not left implicit.
4. **Acceptance criteria** — observable and testable on the host and, where visible to a user, on a phone. Include dark/light, English/Persian RTL, 200%, wide/landscape and reduced-motion/idle-free where relevant. Approval flows repeat the exact I-8 rules.
5. **Verification plan** — the test layer from `docs/TESTING.md` §2 (reducer, decode/fixtures, contract, store, Java host, frames/Golden, bridge, phone), what will not be verified and why.
6. **Size and dependencies** — S/M/L and blocking issues, with the files/areas expected to change.
7. **Labels** — type, area(s), priority and status.

## 3. Definition of Done

An issue may close when all of these are true and written in the issue or linked report:

- The change is in `main` (or explicitly deferred with a linked issue and status).
- Tests that failed before exist now and pass; contract, text and design tests are updated where behaviour changed.
- `tools/check fast` passes, and for visual/state changes `tools/check golden` and the full `tools/check` pass; sample and release builds are built and inspected (release contains no demo).
- Docs are current: `docs/DESIGN.md` for visual rules, `docs/ADAPTERS.md` and `docs/coverage/<id>.md` for adapters, `docs/SECURITY.md`, `docs/ARCHITECTURE.md`, `docs/PERFORMANCE.md` where the contract changed, and `docs/DECISIONS.md` for anything that changes an invariant, contract, budget or owner choice.
- Phone-visible work has been checked on the owner's phone through Agent Phone. The note names the device, build, steps, what passed and what was not checked. "Not run on a phone" is said plainly when true.
- New user-visible strings exist in both `en.blood` and `fa.blood`; no raw tokens or harness names leaked into shared layers.
- The closing commit or PR references the issue (`Closes #N`, `Refs #N`).

A host check is not proof a screen looks right or feels fast. Every UI issue also records light, dark, English, Persian and 200% evidence on the phone, or stays in `status/phone-qa` until it does.

## 4. Issues, branches and commits

- Work on a branch named `issue/<number>-<short-slug>` or in an isolated worktree; keep one issue per branch or one epic branch with child issues referenced separately. Do not mix unrelated issues in one commit.
- Commit titles follow `AGENTS.md`: `type(scope): summary` (`feat`, `fix`, `docs`, `chore`, `refactor`, `test`; scope `core`, `ui`, `adapter`, `store`, `android`, `gateway`, `tools`, `docs`). The body says what changed and what was verified; the footer has `Closes #N` or `Refs #N`.
- Land through a pull request for multi-file changes or anything touching contracts, security, store schema, budgets or release. Use the PR template: summary, linked issue(s), decisions/invariants, checks run, phone QA, screenshots/evidence, what is not covered. Small single-issue fixes may land directly on `main` when the same information is in the commit and issue.
- Pull request titles are the squash commit title. Do not merge with failing checks or open P0/P1 issues.
- Never rewrite or force-push `main`. Do not commit build output, keys, secrets or test servers' state.
- After merging, update the issue status/labels, close only when the DoD is true, and record the verification counts and commit hash in the issue.

## 5. Working with agents and research teams

- Every brief names the worktree, the issue numbers, the reports to read, the hard invariants, the allowed edit scope and the checks required before hand-off.
- Agents do not open or close GitHub issues directly unless the brief says so; the lead records their findings as issues. Agents never push to `main` without the lead reviewing their tree and checks.
- A team that hits a quota/time limit leaves its tree buildable when possible and writes a short state note; the next run resumes from the same tree rather than restarting.
- Research and audit reports live under the issue link or the team report, not only in chat. Every claim in a report says whether it was verified, inferred or unverified.
- Reusable lessons from any harness or workstream go into shared contract/state tests or docs, not only into one adapter.

## 6. Triage and reviews

- Triage new issues within the current workstream: confirm labels, priority, duplicates, missing reproduction/acceptance and `status/needs-decision`.
- A second reader reviews P0/P1 changes, security-sensitive work, schema migrations and design-system changes. For solo work, the reviewer role is filled by a fresh audit/review pass that reads the diff and tries to break the acceptance criteria.
- Audits produce counts (methods, events, screens, issues) and an explicit contradiction list against the previous run. Counts in docs must be updated from the code, not from memory.

## 7. The idle backlog

Some wanted work belongs to no milestone. The first entries are the parts of OpenBot that D-90 leaves out of the parity test: hosted servers, billing, CRM, an app builder, a wallet, an email client and a marketplace. They are not rejected. They are built for free, without a paywall, when nothing else is ready. The label `priority/when-idle` keeps them visible.

**The label.** It replaces `priority/p0` ... `priority/p3`; an issue has exactly one priority. Such an issue has no GitHub milestone. Work that a milestone in `docs/ROADMAP.md` or a row in `docs/ECOSYSTEM.md` names never gets this label.

**When one may be picked.** Both must be true:

1. The current milestone has no open P0 to P3 issue that is ready (§2) and not blocked. An issue in `status/phone-qa` that only waits for the phone does not count. A defect found there does.
2. No specification or spike that a decision allows early, such as the gateway design gate (D-93), is ready.

**How one is picked.**

1. The lead picks one issue at a time. A comment records the date, why nothing else was ready, and who works on it. Without this comment the work does not start.
2. The issue is scoped again until it meets §2. Old facts about other products are read again.
3. It is checked against I-1 to I-16. On a conflict it gets `status/needs-decision`, and no code is written before the answer is in `docs/DECISIONS.md`.
4. Licences are checked. OpenBot gives ideas only: no code, text or art.
5. Its dependencies must be closed. A pick does not open a later milestone. A part that needs `openhubd` can get a specification before M5, but no product code.
6. It gets `status/in-progress` and keeps `priority/when-idle`. §3 to §5 apply in full.

**Relation to "only the current milestone is implemented" (AGENTS §7).** A recorded pick is the one narrow exception, and it rests on D-90. It covers that issue only. It never delays, blocks or gates a milestone, and it is not part of a milestone's acceptance or of the parity audit. It lands only when finished. The owner accepts it on the phone before it is in a release.

**How it goes back.** When a P0 to P3 issue becomes ready, idle work stops at the next point where the tree builds. The branch stays unmerged. A comment says what is done, what is next and what was learned. `status/in-progress` becomes `status/audit`, or `status/needs-decision` if a question is open.

**So that nothing is forgotten.** The lead reads the whole idle list at every milestone acceptance, and at least every three months. Each issue gets a dated comment: still wanted, changed, or ready to move into a milestone. A move needs a decision record and a normal priority. Age is no reason to close an issue. Only the owner drops one, with the reason recorded.
