# GitHub changes for wave 1

2026-12-31. For the main session. **Nothing was filed or changed on GitHub by this team.** Numbers come from `reports/openbot-research/issue-map.json`; the state on GitHub was not read again. Commit numbers are to be added when the tree is merged.

## 1. Labels

| Label | Colour | Text | Action |
| --- | --- | --- | --- |
| `priority/when-idle` | `ededed` | Wanted and free, in no milestone; taken only when nothing else is ready | Create |
| `area/automation`, `area/notifications`, `area/voice`, `size/*` | – | Used in `ISSUES.md` and `DEFERRED.md`, but not in the table of `docs/DEVELOPMENT.md` §1 | Check that they exist. If not, use `area/flows`, `area/ui-ux`, `area/adapters` and leave the size in the text |

## 2. Create

| Issues | Text | Labels |
| --- | --- | --- |
| IDLE-00 to IDLE-10 | `DEFERRED.md` §3 | As given there; `priority/when-idle`, no milestone. IDLE-00 links #5 but is **not** its child |
| PUSH-3 Measure the battery cost of a held connection | `PUSH.md` §13 | `type/research` `area/performance` `area/dsh` `area/opencode` `priority/p1` `status/audit` |
| PUSH-5 Refresh job, PUSH-6 Guide for vendor settings | `PUSH.md` §13 | As given there, under #8 |
| PUSH-8 Prove OpenCode push through ntfy | `PUSH.md` §13. First compare with OC-02, "Push from OpenCode"; if they say the same, put this text there | As given there |
| PUSH-9 Push sender, PUSH-10 Newer Android versions | `PUSH.md` §13. First compare PUSH-9 with GW-10 | As given there |
| OT-04, OT-05, OT-07, OT-08 | `OPENTUNNEL.md` §9, under #9 (OT-07 under #10) | As given there; OT-04 also `status/needs-decision` (Q-8) |
| OT-06 Pin the TLS key for OpenCode tunnel addresses | `OPENTUNNEL.md` §9, under #7 | As given there |
| Two gaps found on the way: notes from a vault (M6), previews (C-36, M6) | ECOSYSTEM §2 and §7 name both, and no issue does | `type/feature` `area/gateway` `priority/p3` `status/audit` |

OT-01 is done in this tree. OT-02 and OT-03 belong into GW-02 and GW-01; do not open them. PUSH-1 is done in this tree. PUSH-2, PUSH-4 and PUSH-7 refine HUB-01, HUB-02 and HUB-03; put their criteria there.

## 3. Change

| Issue | Change |
| --- | --- |
| DOC-02 #12 | Remove `status/needs-decision`. Comment: D-90. Close when IDLE-00 to IDLE-10 exist |
| DOC-03 #13 | "Each open issue has a milestone" gets the exception `priority/when-idle` |
| DOC-04 #14 | Remove `status/needs-decision`. Close with the merge: D-90 to D-93, D-100, D-101, D-106 and D-107 (handover only) are recorded; D-94 to D-99 and D-102 to D-105 stay proposals |
| SEC-01 #17 | Remove `status/needs-decision`. Decided: D-51 stays (D-116). The refusal now gives the reason and three ways out. Tests: `core/test/form_tests.blood`, `core/test/ui/form_tests.blood`. Close after the text was seen on the phone in both languages |
| DSH-19 | `priority/p2` → `priority/p3`, add `status/blocked`. Decided: D-117; text in `ISSUES.md` |
| GW-01 #95 | Remove `status/needs-decision`, set `status/in-progress`. Comment: `GATEWAY-SPIKE.md`. Add OT-03: how `openhubd` makes outgoing TLS connections |
| GW-02 | Set `status/in-progress`. Comment: draft in `docs/plans/OGP-V1.md`. Add OT-02: pinned gateway key and sealed frames on every path. **Stays open**: a draft is not the approval of the design gate |
| MESH-02 #106 | Remove `status/needs-decision`. Built (D-112), `status/phone-qa` after the merge. All criteria have tests except "OpenCode to DSH and back was tried on a phone". Not built, open an issue or note it here: a short way from the Changes page ("Ask for a second opinion"), pictures and files, a virtual list for very long texts |
| MESH-09 #114 | Milestone M6 stands and is now decided (D-100) |
| MESH-12 #121 | `status/needs-decision` → `status/blocked`. Comment: compare with OT-08 before building |
| PER-01 | Comment: a silent source always gives Away; check what is left of its table |
| PER-04 #34 | Remove `status/needs-decision`. New criterion: white until the user chooses; a colour never shows a state (D-109). Built for **sessions**, because no source reports an agent (D-108 to D-110): the look of an agent of its own waits for MESH-03. `status/phone-qa` after the merge |
| HUB-01 | Criteria L-1 to L-11 and L-14 of `PUSH.md`. Depends on PUSH-3 |
| HUB-02 #73 | Criteria L-12, L-13; **no button that answers** (D-115) |
| HUB-03 #69 | `status/needs-decision` → `status/blocked`. Milestone M4. Criteria U-1 to U-8 |
| HUB-10 #76, HUB-14 #82, HUB-19 #86 | Link IDLE-02, IDLE-06, IDLE-07 and name the boundary |
| HUB-26 #92 | Idle issues do not count in the audit |
| HUB-18 #85, HUB-20 #91, HUB-21 #88, HUB-22 #90, MESH-17 #123 | **Proposal only:** `priority/p3` → `priority/when-idle`, remove the milestone. No milestone names them. The owner's answer did not speak about them, so ask or leave them |

## 4. Close

Only after the merge and when the Definition of Done holds: DOC-04. Issues with a screen stay in `status/phone-qa` until the phone was tried.
