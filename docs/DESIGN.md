# Design

How OpenHub looks and moves. Direction: **docked islands** (D-05) in black, white and neutral grey (D-32). Values below start the token files; the owner confirms them on a phone at M0.

## 1. Principles

1. **The decision first.** What needs a person is the first and largest thing.
2. **One subject, one island.** Shape and spacing show belonging. A hairline only makes an edge visible; it never divides one subject into boxes.
3. **Docking is the signature.** The main action sits in the island's notch and moves there visibly.
4. **No colour of our own.** The app is black, white and neutral grey. States differ by shape, fill, weight and words. The only hue is the one the user chooses (§3.1).
5. **True or absent.** No invented number, no empty dashboard tile, no feature teaser.

## 2. Shape

```text
Plain            Notched                 Cluster              Nested
╭───────────╮    ╭───────────────╮       ╭──────╮╭──────╮     ╭───────────────╮
│           │    │         ╭─────╯       │  7   ││  3   │     │ ╭────╮ ╭────╮ │
│           │    │         │ ╭───╮       ╰──────╯╰──────╯     │ ╰────╯ ╰────╯ │
╰───────────╯    ╰─────────╯ │ → │       ╭──────────────╮     ╰───────────────╯
                             ╰───╯       ╰──────────────╯
```

1. Corners are squircles (continuous curvature), not circular arcs.
2. Islands are flat: no shadow, gradient or blur. A hairline in `line` appears only where a surface could not be seen without it: around an island in light mode, and around whatever is let into an island in both modes (a command, a field, a notice, a trough). An island in dark mode has none.
3. At most one notch per island, at the trailing bottom corner, holding its one main action. It mirrors in RTL.
4. Corners are concentric: inner radius = outer radius − gap.
5. One nesting level. No more than two consecutive islands of equal size when a screen is composed; list rows share one island.

The notch has three curves: one around the tile and a shoulder where it meets each edge of the island. It is painted in the colour of the ground.

Rendering a clean notch is unproven (DECISIONS §4). M0 order: overlapping shapes with a small inner corner → ground-coloured ring behind the docked tile → an upstream issue asking for filled paths, with plain islands meanwhile.

## 3. Tokens

`core/ui/tokens.blood`. Components use roles, never values.

Every neutral is a step of OpenCode's grey scale (D-32): pure grey, never tinted cool or warm. A new neutral role takes a step from that scale; no other grey is added.

| Colour role | Light | Dark | Use |
| --- | --- | --- | --- |
| `ground` | `#FBFBFB` | `#0C0C0C` | Screen |
| `island` | `#FFFFFF` | `#161616` | Content |
| `well` | `#F5F5F5` | `#1A1A1A` | Field, code, nested tile |
| `raised` | `#EEEEEE` | `#242424` | Own messages, paired action |
| `line` | `#E0E0E0` | `#2E2E2E` | Hairline, rule between rows, bed of the ring |
| `ink` | `#161616` | `#FAFAFA` | Text |
| `on_raised` | `#161616` | `#FAFAFA` | Content on raised |
| `quiet` | `#6B6B6B` | `#8F8F8F` | Secondary text |
| `accent` | `#161616` (default) | `#FAFAFA` (default) | The user's colour (§3.1): primary action, selection, focus, switched-on toggle, Hub mark tile |
| `on_accent` | derived; `#FBFBFB` by default | derived; `#0C0C0C` by default | Content on accent |
| `accent_text` | derived from `accent` | derived from `accent` | Links and accent-coloured words |

- Text needs 4.5:1, large text and meaningful shapes 3:1. `core/test/design_tests.blood` computes every pair used. Only a colour the user chose may fall below this, and then Settings says so (§3.1).
- Contrast of the default palette, light / dark, worked out by hand; the same test checks a sample of these numbers:

| Colour | on `ground` | on `island` | on `well` | on `raised` |
| --- | --- | --- | --- | --- |
| `ink`, `on_raised`, default `accent` | 17.49 / 18.74 | 18.10 / 17.34 | 16.60 / 16.67 | 15.60 / 14.87 |
| `quiet` | 5.15 / 6.05 | 5.33 / 5.60 | 4.89 / 5.38 | 4.59 / 4.80 |

- On their own fills: `on_accent` on the default `accent`, and `ground` on `ink` for a filled state, 17.49 / 18.74.
- Words use `accent_text`, never `accent`, because a user's colour may contrast less. A link on `raised` uses `on_raised` with an underline, because `accent_text` is not derived for that surface.
- Neutral surfaces differ only slightly: in dark, `island` on `ground` is 1.08:1 and `well` on `island` 1.04:1. They group content and are never the only sign of a control: a field has a hairline and its label, and a button its word. `line` is 1.2:1 or more on `ground`, `island` and `well`, and always far weaker than a word.
- The build before 2026-12-31 had fixed amber, red and mint for states and eight mark colours. They are gone: one screen could show all eleven beside the user's own colour, and none of them said more than the shape and the word did.

| Scale | Values (dp) |
| --- | --- |
| Space | 4, 6, 8, 12, 16, 20, 24, 32 |
| Layout | 12 screen margin, 6 inside a cluster, 20 between groups |
| Radius | 28 island, 20 tile, 14 control, 8 small |
| Target | 48 minimum; 56 for Allow, Deny and Send |
| Stroke | 2 for icons on a 24 grid; 1 for a hairline |
| Ring | 132 wide; its bold piece 18 |

### 3.1 The user's colour

Settings → Look → Colour (D-30, D-31, I-16). The default is neutral: near-black in light, near-white in dark. `tokens.blood` holds the default pair and the derivation; the user's values arrive as plain data, so no component knows whether the colour is custom.

- **Any colour.** Light and dark each have a hex field (`#RRGGBB`, laid out left-to-right) and sliders for hue, saturation and brightness. There is no preset-only path. An incomplete or invalid hex changes nothing and says why.
- **Live.** Each valid value redraws the app in the next frame, without a restart. Both modes have a preview with a button, a link and a selected row, so the inactive mode can be judged too. Widgets are repainted when the value is stored.
- **Kept.** A value is stored when a slider is released or a valid hex is complete.
- **Reset.** Each mode has "Use default", which removes the stored value and returns to `#161616` in light or `#FAFAFA` in dark.
- **Never colour alone.** The default has the same value as `ink`, so a link is also underlined, a selection has a filled ground, and a toggle shows its position.
- **Derived.** `on_accent` is `#FBFBFB` or `#0C0C0C`, whichever contrasts more. `accent_text` is `accent` moved towards `ink` until it reaches 4.5:1 on `ground`, `island` and `well`; it equals `accent` when that already passes.
- **Warning, never a refusal.** Below 3:1 on `island`: the shape is hard to see. `on_accent` below 4.5:1: labels are hard to read. The notice names the mode and the measured ratio. The colour is kept exactly as chosen.
- **Not affected.** The neutral surfaces and text, states, harness marks, and the launcher icon, which Android draws from fixed resources.

### 3.2 Appearance mode

Settings → Look → Mode offers Dark, Light and System (D-31).

- **Dark is the default.** A new install is dark even when the phone is set to light. Only System follows the phone.
- **Kept.** The choice is stored and read before the first frame. A missing value means dark.
- **Bars.** Status and navigation bar icons fit the mode being drawn, not the phone's setting.
- **Launch window.** Android draws it before any setting is read, so it is always the dark `ground`.

### 3.3 States without colour

The tile is the one motif: something is docked, on its way, or asks for a place. `core/ui/system/tile.blood` draws the sign and `signal.blood` the word.

| State | Tile | Word | Mark |
| --- | --- | --- | --- |
| Quiet | Seat with a faint tick | `quiet` | Tile docked |
| Live, working | Small cube in the corner of an empty seat | `ink` | Tile undocked, along the edge |
| Done | Seat with a tick | `ink` | Tile docked |
| Needs you | Filled with `ink`, alert in `ground` | Bold; as a pill, filled with `ink` | Body and tile in `ink`, apart |
| Failed | Outline with a cross | Bold; as a pill, outlined | Outline |

- Fill is the strongest form and belongs to what needs the user. The main action has the same strength with the default accent, but it always has a verb or an arrow and sits where actions sit.
- Groups of a chart differ by the weight and texture of their line, as on a printed map: bold, broken, plain, thin, faint. The legend shows a piece of the same line.
- A field with a wrong value has a strong line around it, and the words below say why.
- **Waiting for something.** An action that cannot be used yet is an empty seat: `well`, a hairline and its word in `quiet`. It is never a faded copy of the filled button, because on a dark screen that is a large grey slab, brighter than what the user should do first. When it can be used, ink fills it.
- **What is asked.** The filled tile of a request carries what it is about: a prompt for a command, a question mark for a question.
- **A place that is free.** Three steps lead from the Hub mark to an outlined seat with a plus. Only the first run shows it.

## 4. Type

Vazirmatn for Persian and Latin: Regular, Medium, Bold, ExtraBold. Code uses Commit Mono after its licence check, otherwise the system monospace (D-15).

| Style | Size / line (sp) | Weight | Use |
| --- | --- | --- | --- |
| Figure | 48 / 52 | 800 | One main number per screen |
| Display | 30 / 38 | 800 | First run, Hub title |
| Title | 21 / 30 | 700 | Island and screen titles |
| Body | 16 / 26 | 400 | Transcript, forms |
| Label | 15 / 22 | 500 | Buttons, rows |
| Note | 13 / 20 | 500 | Time, unit, source |
| Code | 14 / 22 | 400 | Commands, paths, code |

Figure and Display are set tighter in Latin, by 3% and 2% of their size. The line of Vazirmatn is much higher than its digits, so a number and its name are placed by the height of the letters, not by their lines.

Sizes follow Android's font scale to 200%. At large scales rows wrap and pairs of buttons stack; nothing important is cut.

## 5. Persian and RTL

- The whole layout mirrors: notch, dock order, back direction, progress.
- Code, paths, commands, URLs and numbers inside them stay left-to-right in an isolated run.
- Direction of a transcript paragraph follows its first strong character, not the app language.
- Digits follow the app language in interface text and stay as received in code and commands.
- No letter spacing in Persian. Truncation is at the end of the reading direction.
- Icons that show direction mirror; clocks, checks and media icons do not.

## 6. Icons and marks

- One original icon set, rounded joins, filled when selected.
- **Hub mark:** a notched squircle in `quiet` with a docked tile in `accent`. *Docked*: calm. *Travelling along the edge*: working. *All of it in `ink`, with a window in the tile*: needs you. *Outline*: offline. Position, fill and outline carry the state, not the accent. It is also the launcher icon, there always on the dark ground with the neutral dark default, `#FAFAFA`.
- **Harness marks:** every harness and agent has three monochrome drawings in `core/adapter/<id>/mark.blood`: the **tile** (the small rounded square in the Hub logo family, 16 dp and up, four states and working light), the **emblem** (a standalone two-tone drawing for 24 dp and up, no tile), and the **poster** (a square art composition in plates of one ink for 96 dp and up). Each makes one gesture on a state change and rests; only the tile has the working light. Marks are original hand-drawn monochrome redraws, never vendor files/colours; the glyph and the name tell them apart (D-43).
- A state always has a shape and a word.

## 7. Motion

`core/ui/motion.blood`.

| Moment | Time | Behaviour |
| --- | --- | --- |
| Press | 90 ms | Scale to 0.97 |
| Tile, chip or button change | 180 ms | Quartic ease-out |
| Island to screen | 280 ms | Grows from its place; follows the Back gesture and can be reversed |
| Dock or undock | 320 ms | Small overshoot; the only one in the product. A main tile waits at 84% of its size and docks when it gets something to do |
| Sheet | 220 ms in, 160 ms out | Follows the finger |
| Screen opens | 420 ms | Its islands rise 16 dp, its sections dock one after the other from 94% size, the ink of the ring sweeps over its grey bed |
| Figure change | 400 ms | The pieces of the ring grow and shrink in place |
| Reduced motion | None | Everything goes straight to its end. Only the darkness behind a sheet still fades, in 120 ms |

- Blood moves things with springs, not easing curves. `motion.blood` gives each moment a spring of that duration without overshoot; only docking bounces (D-40).
- Press dims the control to 85%. Blood 0.0.25 has no pressed scale, so 0.97 is not implemented.
- What moves, and which name to use for it, is listed in [core/ui/system/README.md](../core/ui/system/README.md).
- The tile is what moves: it docks in a notch, grows into the seat of a finished step, slides under a chosen segment, and carries the mark of a session from its row to the title bar.
- Nothing that is said waits for a movement. Words, numbers and buttons are opaque and can be used from the first frame; only the darkness behind a sheet fades in. Tests check this frame by frame.
- A start is not delayed: the first screen of the app is in place in its first frame. A request never scales, so it can be read and answered at once.
- Movement starts within one frame of input and never delays it. A new input interrupts it.
- Only transform, opacity and corner geometry animate. Lists do not re-lay out per frame.
- Looping movement: the working mark only, at most one large instance, stopped off-screen and in battery saver.
- Haptics: send, approval result, failure. Nothing else.

## 8. Components

The foundation is `core/ui/system/`: surfaces, states, lines, movement and page layout. Its [README](../core/ui/system/README.md) is the catalogue.

`Island`, `NotchIsland`, `DockTile`, `Cluster`, `Row`, `Chip`, `ActionPair`, `Field`, `Toggle`, `StateRing`, `Bars`, `HubMark`, `HarnessMark`, `MarkArt`, `StepGroup`, `Approval`, `Question`, `Bubble`, `CodeWell`, `Table`, `ImageBlock`, `Composer`, `Dock`, `Sheet`, `Notice`, `Skeleton`, `ColorPicker`, `Shares`, `ItemRow`, `Meter`, `Confirm`. With the milestone that needs them: `DiffWell`, `TaskList`, `FileTile` (M2–M5), `TerminalGrid` (M5), `RemoteView`, `VoiceBar` (M7).

Screens use only these. AGENTS §5 rule 7 lists what a component must have before it is added.

**Approval.** Order: what is asked → exact action in a code well → source and folder → Deny and Allow, equal in size. Wider scope is a separate row that says what it covers. While sending, both buttons are disabled; once answered elsewhere, the card says by whom. Offline, it can be read but not answered.

The command, its source and its folder share one well, because all three are what the user decides about. A closed card is quiet; an open one is the only filled tile in its island.

**Actions.** `Accent` is the one main action, `Raised` its equal counterpart, `Line` a further choice that must not compete with either (a wider scope, "Show all", "Use default"), `Quiet` a control of the title bar.

**Colour picker.** The preview is the app itself: the Hub mark, a link, a chosen row and a main button. A slider is a row of seats, and its thumb a tile in the chosen colour; the value stands beside its name.

**Skeleton.** It has the anatomy of what will come, a list or a conversation, and stands still.

**Composer.** One field, attach, microphone and one main tile that is Send, Queue, Steer or Stop. The tile's word is always available to TalkBack. Where the source has commands, a button inside the field opens them.

While a session works and its source can take a message in the middle of a turn, one row stands above the composer: *After this turn* or *Right away*, and Stop beside it. The main tile shows which one is chosen by its sign. Without that ability the row is absent.

**Confirm.** Deleting, archiving, compacting and removing a source ask once, in the place of the button that was pressed: one sentence that says what will happen, then Cancel and the action. It is not a request of an agent and never looks like one.

**Item row.** One line that is read, opened, switched or chosen. The whole line is the target. Something that can only be changed on the computer has no switch, and a line below the island says so.

**Meter.** What the source reports, in numbers and as a bar. Without a reported limit there is no bar and no percentage.

## 9. Screens

```text
Hub                                  Session
╭────────────────────────────╮       ‹ Fix widget crash            ⋯
│ ▲ Needs you · 2            │         ◆ office · openhub
│ Run: git push origin main  │               ╭────────────────────╮
│ ◆ office · ~/work · 1 min  │               │ your message       │
│ [  Deny  ][  Allow ] ╭─────╯               ╰────────────────────╯
╰──────────────────────╯ [→]         Answer text on the ground, no bubble
╭────────────╮╭──────────────╮       ╭─────────────────────────────╮
│ 3 running  ││ ▂▄▁▆▃▅█ 14   │       │ ✓ Read 4 files              │
╰────────────╯╰──────────────╯       │ ▪ Running tests       0:12  │
╭────────────────────────────╮       ╰─────────────────────────────╯
│ ◆ office      live         │       ╭ ＋  Message…       🎙 ╮╭ ↑ ╮
│ ◆ laptop      offline · 3 h│       ╰───────────────────────╯╰───╯
╰────────────────────────────╯
[ Hub ][ Sessions ][ New ]
```

| Screen | Rules |
| --- | --- |
| First run | The mark, a free seat, one sentence, and the ways in that exist. Scan and pair arrive with their adapters. No tutorial |
| Scan | Half picture, half words; beside each other on a phone on its side. The frame stands around the picture and nothing lies on it or moves. A code that was read is shown as an address and waits for a press (D-81) |
| Hub | Needs you → running → last session. Empty islands are absent |
| Sessions | Source chips, search, one island per project |
| Session | Opens at the first unread block; steps are grouped; errors and requests never fold |
| New session | Source, if more than one can start a session; a folder known from its sessions, or the source's own choice; an optional name. Reached from Hub and from a source |
| Session options | Model, agent and tools; work; history; context and limits; name; archive and delete. Only what the source can do |
| Search, archived sessions | Reached from a source. An archived session opens, or comes back |
| Go back or copy | The messages of the user are the points, the latest first. Going back asks once more and can be undone until it is kept, which asks again |
| Related sessions | A question beside the session, its subagents, and where a copy came from |
| Files, changes, move | Read from the computer. Nothing here writes a file or makes a commit |
| Background work, permissions | A running job stops, and an allowed action is forgotten, with a second press |
| Model, agent, commands | One list each. A long one has a search field. What is in use is marked |
| Run a command | Its name, what it does, one optional text, Run |
| Connect | One step at a time under one heading: the Hub mark and a sentence that says where the connection stands. The mark moves only while the phone itself asks. Each failure names the failed step and one action |
| Source | Connection and age, version when reported; new session, sign in again and tools where they exist; remove |
| Tools | One island per kind, failed and needs sign-in first. A row shows name, origin and state. Items for the computer say why. Same layout for every harness |
| Terminal, shell | Reached from a session, and only after the user has allowed them for this source on this phone ([SECURITY](SECURITY.md) §14). The switch stands on the screen of the source, off at first, and says what it means before it turns on. Text only, from left to right, wrapped and never cut |
| Automations | Listed with the tools; each has a switch that pauses it |
| Remote, Voice (M7), Channel (M8) | Designed at their milestone's design gate |
| Settings | Look (mode, dark by default, §3.2; language; the user's colour, §3.1), sources, voice, alerts, lock, about with licences |
| Lock | Mark and one Unlock action; no source names |

| Width | Layout |
| --- | --- |
| Under 600 dp | One column, dock at the bottom |
| 600–839 dp | Hub in two columns; session full screen |
| 840 dp and over | Rail, session list, session |
| Under 480 dp high | Dock becomes a side rail; approval buttons stay visible |

**Widgets.** Attention 4×2, Hub 2×2, New 2×1. They use the app's mode (§3.2) with the user's accent for that mode, show the time of their data and open the app; they never approve.

## 10. States

Every screen is designed for: first load without cache (skeleton), cached and refreshing, live, stale with age, failed with one action, empty after a successful load. "No sessions yet" appears only after a successful load.

## 11. Words

Short, plain and specific. Name the thing, then the action: "office did not answer. Try now." No blame, no exclamation marks, no harness jargon in shared screens. Buttons are verbs. Persian is written, not translated word by word.

## 12. Accessibility

- TalkBack reads an approval as: what is asked, exact action, source, folder, then the buttons.
- New streamed text is announced as a finished block, not per word; a new request is announced once.
- Focus order follows reading order and mirrors in RTL. Focus returns to its origin when a sheet closes.
- Every gesture has a button. Nothing depends on long press alone.
- A Blood surface exposes accessibility nodes through Blood's native path (`BloodView` node provider and `surface.project_reader`); spike S-5 confirmed the tree, reading order and that an unchanged tree is held back (D-36). Human TalkBack speech, double-tap and focus-after-change checks remain open.

## 13. Design gate

A screen passes when goldens match in light, dark, English, Persian and 200% text, with the default and a custom accent (TESTING §4); contrast pairs pass; and the owner has seen it on the phone. A screenshot alone does not pass the gate.
