# DSH completeness: report

2026-12-31. Working copy `/home/atur/Workspace/openhub-teams/dsh-gap`, based on `bfb31ce`, version 0.0.14. Nothing is committed or pushed.

**P0 and P1 of the audit are done, P2 mostly, P3 is absent on purpose.** Three things to know before relying on it:

1. **Nothing was seen on a phone.** Screens were proven with laid-out frames only.
2. **The new parts ran live against 0.3.0-rc.1 only.** No installed 0.4 was left to run. For 0.4 they follow its types and recorded traffic.
3. **Settings of DSH (P2-6) are not built.** Reading one means receiving all of them, also those that may hold keys. This needs your decision (section 7).

## 1. Status by audit item

| Item | Status | What the phone does now |
| --- | --- | --- |
| P0-1 Queue | done | A steering message says so. "Send later" is a capability of its own; DSH does not have it |
| P0-2 Questions | done | Own words beside choices, skipping, headings. "Closed" instead of a guess about who answered |
| P0-3 Rights | done | The session shows what holds. More rights take a second press that names the effect, also when `/permission` is typed |
| P0-4 Honest results | done | The words of the server are kept, a refusal inside an "ok" is a failure, "Stop and archive" is offered |
| P1-1 Live lists, failures, retry | done | Lists follow changes made elsewhere, one failed list leaves the rest, a failed turn can be tried again |
| P1-2 Questions with a limit | done | Time left, keep open, a late answer still reaches the agent |
| P1-3 Goals and plan | done | Set, change, pause, resume, end; both visible in the session |
| P1-4 Schedules | done | Create, change, remove, tidy up, history; a change made meanwhile is not overwritten |
| P1-5 Folders and order | done, one exception | Pin, add, make, name, order, archive all, take off the list; rights and model at the start. Not: order of sessions inside a folder, which the Hub would not show |
| P1-6 Accounts and keys | done, with limits | Set, replace, remove a key; balance and signing out. Not: signing in to the account (returns to an address of the computer), accounts of connectors (empty as shipped), finding models, the two account events by name |
| P1-7 MCP and plugins | done | Check and restart a server; look at, install, update, switch, remove a plugin. Adding a server needs a plugin that is not shipped |
| P1-8 Devices | done | List, sign one out, let another one in. No live presence, because it would run while nobody looks |
| P2-1 Mentions and skills | done, one exception | `/name` of a skill. A file of the computer is attached, not mentioned. Not: mentioning another session |
| P2-2 Search | done, one exception | Text on 0.4; 0.3 is asked once. Not: saying that a title search was cut, or marking archived hits |
| P2-3 Output and files | done, one exception | Output of a job on a press, files the agent hands over, saving any file. Not: watching the result of a running tool |
| P2-4 Terminal | part | Name and size. Not: colours, cursor, handing back, choice of shell, so `vim` is not comfortable |
| P2-5 Usage | done | Tokens and context. DSH knows no price, so none is shown |
| P2-6 Settings | **not built** | D-60 |
| P2-7 Feedback, cards, teams, preset text | **not built** | Feedback goes to the vendor without saying what goes with it (Q-6). What a team is, the server does not say. Cards need parts of a plugin |
| P2-8 Reach | part | A second address takes over; large files stop at 16 MiB. Not: streaming a session that starts with more than 1 MiB, a notice before the 30 days are over |
| P3-1 to P3-5 | absent | Every group answered 404 on the shipped 0.3; the audit saw the same for 0.4. No control is shown (Q-5). `desktopFiles` and `officeKit` act on the desktop |

Every parity bug PAR-01 to PAR-20 is fixed, except PAR-17 and PAR-19 (not done) and PAR-14 (partly: search, above).

Owner decisions Q-1 to Q-7 are followed. **Q-8** (emblem on Source, poster on Connect) is left to the UI team, whose redesign covers those screens. **Q-9**: no other harness was started.

## 2. What was added

- **Paths of the server in use:** 92 of 349, before 46. The rest is explained group by group in `docs/coverage/dsh.md`.
- **Forms:** rights, goal, schedule, folder, plugin, MCP server, key, account, device, terminal, other addresses. They use the shared form screen of D-50.
- **Shared, for every harness:** 13 capabilities (`send_later` to `addresses`), `Fact.Standing`, `Item.acts`, `Item.named`, `Choices.allowed`, six kinds of failure, and four contract checks (`check_refusal`, `check_unproven`, `check_offers`, `check_rights`). OpenCode runs the same checks.
- **New files:** `core/adapter/dsh/forms.blood`, `core/model/standing.blood`.
- **Changed:** 74 files, about 4,500 lines added and 430 removed, plus the two new files. No Java, C, manifest, `vendor/` or `tools/` file.
- **Decisions:** D-53 rights, D-54 honest results, D-55 capabilities follow the server, D-56 plugins, D-57 keys, D-58 folders, D-59 schedules and goals, D-60 settings, D-61 addresses, D-62 output and usage. D-63 to D-69 are free.
- **Documents:** coverage, ADAPTERS, ARCHITECTURE, SECURITY, DECISIONS, HARNESS-ROLLOUT.

`PENDING-FIXES.md`: the sample badge was already per source where it belongs. Nothing was left to change.

## 3. Checks

All on the final code. `TMPDIR` was on another disk, because `/tmp` is nearly full.

| Check | Result |
| --- | --- |
| `tools/check fast` | passed |
| `tools/check` (all) | passed |
| – guards and their self-tests, version 0.0.14 | passed, again after the last change of the documents |
| – Java | 111 passed |
| – Blood | 483 passed (469 before this run was resumed) |
| – component frames, app frames | 150 and 37 passed |
| – SQL | 57 statements passed |
| `tools/check golden` | frames passed. **Image goldens were not run:** this host lacks the renderer, so no picture was compared |
| `tools/build sample` | 4,834,415 bytes, inspected: ok |
| `tools/build release` | 4,711,535 bytes, inspected: ok, no trace of the demo adapter |

The first `fast` run failed on 7 OpenCode recordings. The cause was in the tests, not in the app: I had written new fields into recordings to which `since()` adds them too. The recordings are again as committed.

Release: `dist/openhub-0.0.14-release.apk`, SHA-256 `4766d261503b1574f625c076cf89ee3e1043b534a04c2f969baab126b3420a62`. It is signed with a throwaway key and not for publishing.

## 4. Live, against an isolated 0.3.0-rc.1

Own port, own home, a scripted model and the key `TEST-ONLY`; no online model. The adapter of the app ran against it, not a copy.

| Tried | Result |
| --- | --- |
| Rights, goals, schedules, folders, plugins, MCP servers, keys, devices | Worked |
| Usage; output of a running and of a stopped job | Worked |
| Reading and saving a file | Same bytes |
| Terminal: new, name, size 101×31 | Worked |
| A skill by `/name` in a message | Loaded |
| Second address with its own link | Kept, with a cookie of its own |
| Second address without a link, or with a wrong token | "Code expired", nothing kept |
| Another server at the second address | "Not this server", nothing kept |
| Groups of P3 | 404 |

The test servers are stopped and their folders deleted. Your own DSH and OpenCode were not touched.

## 5. Limits

- An additional address needs its own sign-in link and one session that both sides know. Signing in again keeps only that address. OpenCode has no form for this yet.
- When the phone signed in with a token, the server does not say which device it is, so the list offers to sign out every one, also this phone.
- With 0.3 "send now" after a stop waits for the next prompt.
- Hooks and changes of the working folder in the log are not shown as lines.

## 6. For merging

- The UI team's copy changes the same screens (`source`, `session`, `form`, `jobs`, `details`, `hub`, `tools`) and `docs/DECISIONS.md`. Expect conflicts there. New controls to carry over: rights and goal in the session, "Other addresses" in Source, "Show what it wrote" in jobs, time left and "Keep open" on a question, "Stop and archive".
- `core/test/opencode_tests.blood` adds new fields to the old OpenCode recordings in `since()`. A new capability must be added there; the recordings are not edited.

## 7. Your decisions

1. **Settings (Q-7 in DECISIONS):** may the phone read the whole answer of `settings/describe` and show only safe names, although other values travel with it? Until then settings stay on the computer.
2. **Acceptance on the phone** of P0 and P1, which Q-9 asks for before the next harness.
3. Is a live check on 0.4 wanted before the merge? It needs an installed 0.4.
