# OpenHub UI/UX team report

2026-12-31. Working copy `/home/atur/Workspace/openhub-teams/ui-ux`, based on `bfb31ce`, version 0.0.14. Nothing is committed or pushed.

**Not seen on a phone, and no image was compared.** Everything below was proven with laid-out frames: places, sizes, order, words, messages, contrast and which frames are drawn. Whether it *looks* right is for the owner to judge.

## 1. The complaint and what caused it

| Complaint | Cause found in the code |
| --- | --- |
| The logo appears twice in one view | The first run drew the Hub mark in the title bar **and** as a large picture with a "free seat". Connect and Settings used the same mark or the small brand glyph for other things (agents, sources) |
| No order between pages | Each screen chose its own title size, start line, spacing and button place. Titles inside islands were as large as page titles; section labels as loud as the rows below them |
| Pages feel weak | Several filled buttons competed, or the only one floated loose. States were repeated as words on every row. Empty and loading pages were bare sentences |
| Connect has no place for a code | It was one long sign-in form, without a place for a second way in |
| It does not feel as if someone works | "Working" was a word, and a turning tile in the title bar |

## 2. Art direction

Full text: [ART-DIRECTION.md](ART-DIRECTION.md). In the product documents: `docs/DESIGN.md` §6.1, §6.2, §7, §9.1 to §9.3, and decisions D-70 to D-76.

Every page may have **one identity**, **one main action** docked in the island it belongs to, and **one line** on which its words start. Each screen is one of seven kinds: decision, conversation, connection, subject, list, form, canvas. The kind fixes the order.

The language is still r4-refined: docked islands, squircles, black, white and grey. The large number tiles, tallies and mode plates that the owner rejected did not come back.

## 3. Screens, before and after

| Screen | Before | Now |
| --- | --- | --- |
| First run | Two logos and a free seat with a plus | One mark in the island, name in the bar, one sentence, Connect docked |
| Hub | State word on every row, ring always, a headline even when calm | Requests, sessions, sources. A quiet row shows its age. The ring appears only from five sessions that differ. "Nothing needs you" is a quiet line |
| Connect | A long form with a moving mark | One island, one step, one docked button. Nothing moves. The emblem of the server appears once it is recognised |
| Source | A list of links | Its emblem, state and who is at work, with New session or Sign in docked; then work, this phone, the computer; removing it last |
| Session | Large title, opened at the top, Send worked while offline | Title as a sentence, the character says what the agent does, opens at its end or at a waiting request. Send waits for the source and says why |
| Settings | Mark in the preview and again in About | Once, in the colour preview. About is words |
| New session | Loose groups | From, where, setup, allowed, name, with Start docked in the last island |
| Forms, link, terminal list | Fields and button apart | Fields in one island with their one button docked in it |
| Tools, options, files, jobs, search and others | Mixed titles, wrong or missing icons, bare "nothing" lines | One list form, eleven new icons, one kind of empty island, outlines while loading, footnotes |

## 4. Brand mark and harness marks

- The Hub mark stands on a page once at most. A test counts it on Hub, first run, Connect, Settings and Session, in five looks and three sizes.
- `hub_mark.blood`, `shape.blood`, `mark.svg`, the launcher icon and every `core/adapter/<id>/mark.blood` are **unchanged**.
- **Tile**: rows and the title bar of a session. **Emblem**: the page of a source, and Connect once the server is known. **Poster**: on no page on purpose, because a large filled square would compete with "needs you". It stays in the catalogue.

## 5. The character (owner's new direction)

`core/ui/components/character.blood`, geometry in `core/ui/figure.blood`. A face at a desk, made from the product's own tile and line. It is original; nothing was taken from OpenBot.

| Source says | Figure |
| --- | --- |
| Working | Looks down, a line is written on the desk (this one moves) |
| Queued | Looks up, three dots wait |
| Needs you | Risen, a hand up |
| New reply | Smiles over a full line |
| Failed | Outline over a broken line |
| Quiet | Low, eyes closed |
| Source cannot be heard | Quiet outline, no desk. **Never "working"** |

- **Where:** at the end of each session row on the Hub, in the title bar of a session, and on the page of a source (five at most, with the numbers in words).
- **One figure for every agent.** No source reports a persona, so inventing names or faces would break I-10. The mark beside it says whose it is.
- **Pause** has no pose of its own, because no source reports a paused session. It would be one more value in `figure.Pose`.
- **Motion:** only "working" loops, and the toolkit moves it without rebuilding the page. Nothing loops while a request waits, with reduced motion, in battery saver or when nobody works.
- **Changed rule:** DESIGN §7 allowed one loop, the working mark. D-74 now also allows one figure on a page: on the Hub the first session at work, in a session the one in the title bar. The others stand in their pose. This is what the research team proposes too (their D-91). The power it takes was not measured.

## 6. Motion and components

- Back shows the page as it was left, at the same scroll position, without playing its opening again. A new page starts at its top.
- A pressed row fills; confirmations and notices rise; requests never scale or move.
- New: `Character`, type style Heading 17/24, `layout.bar_seat`, `layout.group_open`, `manage.empty`. Title is now 20/28. Removed: `tile.vacancy`.
- Scope buttons of an approval are now 56 dp. The approval rules (exact text, disabled until read, 400 ms, never by swipe) were not changed.

## 7. For the QR team: where the code goes in

No camera, decoder or "Scan code" button exists here. The place is prepared and empty.

**`core/screen/connect.blood`**, `draw`: the deck holds `ways`, `step`, `another`, `leave`.

- **Line 59**, the comment `` `ways` goes here ``: directly after `deck_open`, before the `step` island on line 61.
- Add a message such as `OpenScan` to `Msg`, and `can_scan: bool = false` to `View`, so that the row is absent on a phone without a camera.

```blood
if view.can_scan && view.connect.step is .None {
    let ways = openhub.ui.system.layout.panel_open(look, mut v, "ways")
    let said = openhub.ui.components.item_row.Words { title: words.connect_scan.clone() }
    openhub.ui.components.item_row.draw(look, mut v, "scan", said, .Icon { icon: .Scan }, .Open, .Some(Msg.OpenScan))
    v.end(move ways)
}
```

This is a sketch and was not compiled. `Icon.Scan` and `connect_scan` do not exist: add the icon to `icon.blood` and `assets/icons/`, and the words to `en`, `fa` and `format`.

**`core/app/main.blood`**

- `Model.on_connect` (line 1065): handle `OpenScan` with `s.go(...Msg.Open { screen: ...Screen.Scan })`.
- When a code was read, go Back and dispatch `openhub.state.connect.Msg.Edit { text }`. `.SignIn` in the same file (line 548) does exactly this with a known address. **Do not use the screen message `EditAddress`:** it carries no text and only reopens the field.
- `draw_connect_route` (line 2400): fill `can_scan`.

**Rules that keep it one flow**

- The address stays below `ways` at all times. Codes get damaged and cameras get refused.
- Do not check the server by itself after a scan: the user sees the address first. Show it with `common.shown_address`, which leaves out what follows the computer, because a link can hold a code that signs in (I-9).
- Scan page: title bar with Back, the picture in one island, one sentence, "Type the address" as a row, no filled button, no Hub mark. File: `core/screen/scan.blood`; screen `Scan` in `core/app/route.blood`.
- The test "Connect has one island for one step…" in `screen_tests.blood` expects `ways` to be absent while `can_scan` is false. Keep that and add the other case.
- Other files likely to conflict: `connect.blood`, `state/connect.blood` (`State.adapter`, `Msg.Known`), `app/runner.blood`, the text files and `icon.blood`. Decisions D-80 onwards are free for you.

## 8. OpenBot, and how agents that talk to each other would fit

This follows the report of the research team ([REPORT.md](../openbot-research/REPORT.md), sections 8 to 10, and [DECISION-PROPOSALS.md](../openbot-research/DECISION-PROPOSALS.md)), which arrived while this was written. I read its parts on figures and its proposals, and the public home page, two guides and README of OpenBot. **Their proposals D-90 to D-107 are not in force**; the owner decides.

In short: OpenBot has named agents with animated creatures, messages and hand-overs between agents, links between two servers, and workflows. Its links open a lot in both directions, and its own guide says that a link is not a security wall.

**Where OpenHub can be better:** exact access instead of a broad link, one place for decisions of every harness, and a figure that shows only what is true.

**What fits already.** They propose to keep this figure and to extend it, not to start a second one: a posture for each kind of work (reading, writing, running), a shape for each agent chosen from its id, a name given by the user. `figure.Pose` stays as it is; an activity and a shape would be two more plain values of `character.Figure`, computed in a new `core/state/presence.blood`. `common.session_pose` is the function that would move there.

**One difference.** They want one of mark and figure large in a row, never both. Here the mark is 40 dp and the figure 28.

Nothing of the following is drawn today. The backend is the architecture team's work, and each part appears only when a source really reports it.

| Later | Where it goes | What exists already | What is needed first |
| --- | --- | --- | --- |
| Agent directory | A **list** page from the Hub: a row with the tile of the source, the name of the agent, and its figure with its word | `row.draw_mark` with a figure; agents are listed for each source under Tools | A stable id for an agent across hubs, and its state |
| A message from another agent | In the conversation, as a bubble with a line "From {agent}, {source}" and the tile of that source. Never as "You" | `Block.author`, `bubble`, `harness_mark` | An author that names an agent and its source (their D-107) |
| Handing over a task | First by the user: text of one session into a prompt for another, shown and sent with one press (their D-101; needs no gateway). Later a line in the conversation that opens the other session; under "Related sessions" on both sides | `Session.parent`, the Related page, `OpenChild` | A link between sessions of two sources |
| Sending to another agent | A **form**: to whom, what, which files | `form.blood`, `choose.blood` | A command in the contract and a capability |
| May this agent use that data? | A **request** card: who asks, what exactly, from which hub, once or always | `approval`, scopes, all rules of I-8 | A request kind that names both sides. Must never be broader than what is shown |
| Who has access | A list on the page of the source, each row revoked with a second press | `rules` list, `confirm` | A list of grants. Revoking must say whether running work stops |
| A flow | A **subject** page: its steps as a `step_group`, the figure at the step that runs, approval steps as normal request cards, Stop docked | `step_group`, `figure.Pose`, `request_card` | A model of a flow with steps and an end |
| Until stopped or done | The figure works, then smiles or lies broken. Stop is where it is today | Exists for one session | The end of a flow, reported by its source |

Rules for that work: a capability before a row, no harness name in shared screens (I-6), no figure for an agent that cannot be heard, and at most five figures side by side.

## 9. Checks

Run on the final tree with `TMPDIR=/home/atur/Workspace/openhub-tmp`:

| Command | Result |
| --- | --- |
| `tools/check fast` | Passed |
| `tools/check golden` | Passed (frames only) |
| `tools/check` | Passed |
| `tools/build sample`, `tools/build release` | Built, 4.6 MB and 4.5 MB |

| Part | Now | At the start (`bfb31ce`) |
| --- | --- | --- |
| Guards with their self-tests | 14 of 14 | 14 |
| Java host tests | 111 passed | 111 |
| Blood unit tests | 419 passed | 419 |
| Component frames | 152 passed | 138 |
| App frames | 38 passed | 36 |
| SQL statements | 57 correct | 57 |

No check was removed or switched off. Existing tests were changed where the design changed on purpose.

The image goldens are **not run** on this host: it has no Blood off-screen renderer. `tools/check` says so itself.

New tests: `character_tests.blood` (6), `place_tests.blood` (2), and in the screen and page tests: the mark once on a page, the order of Connect, Source and New, the figure working only for a live source, nothing moving while a request waits, who is at work on a source, one moving figure among several sessions, and the offline composer.

## 10. Not verified, and risks

- **No phone.** Not checked: how the figure looks at 24 and 28 dp, Persian line breaks, scrolling, TalkBack speech, the feel of any movement.
- **Power and frame time were not measured.** AGENTS §6.3 asks for this for changes such as the new loop. The Hub already drew frames while work went on; the figures add strokes to them, not frames.
- **Title bar of a session at 360 dp** is the tightest place: Back, tile, figure, words and options. It fits in the frames, but those use fixed letter widths, not Vazirmatn.
- **"New reply" in the title bar** stays until the source changes the state, also while the user reads it.
- The scroll position is kept for the pages in the stack, not after a restart of the app.
- All builds are signed with the local throwaway key of `tools/build`. None of them is for release.
- D-53 to D-69 are left free for DSH; D-77 to D-79 are not used.

## 11. What to look at first on the phone

1. First run and Connect: one mark, one island, one button.
2. Hub with a session at work, then with a request: the figure writes, then everything stands still.
3. A session in Persian at 200% text.
4. Scroll in Settings, open a page, go back.
