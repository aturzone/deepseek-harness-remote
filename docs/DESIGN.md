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
2. Islands are flat: no shadow, gradient or blur. Only one thing that lies on them has volume, the donut (D-119). A hairline in `line` appears only where a surface could not be seen without it: around an island in light mode, and around whatever is let into an island in both modes (a command, a field, a notice, a trough). An island in dark mode has none.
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
| `line` | `#E0E0E0` | `#2E2E2E` | Hairline, rule between rows |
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
| Mark | 24 small, 40 in a title bar or a row, 64 as the identity of an island, 96 on the first run |
| Figure of a session | 28 in a row, 24 in the title bar |
| Width | 480 for one column, a list or a form; 980 for two columns with their bar and composer |
| Target | 48 minimum; 56 for Allow, Deny and Send |
| Stroke | 2 for icons on a 24 grid; 1 for a hairline |
| Donut | Plot 304 x 204; ring 130 in radius and 60% high in 3D, 92 when flat; hole 68%; corners 10 and 8; air 5; walls 24. Smaller only where the page is narrower |

### 3.1 The user's colour

Settings → Look → Colour (D-30, D-31, I-16). The default is neutral: near-black in light, near-white in dark. `tokens.blood` holds the default pair and the derivation; the user's values arrive as plain data, so no component knows whether the colour is custom.

- **Any colour.** Light and dark each have a hex field (`#RRGGBB`, laid out left-to-right) and sliders for hue, saturation and brightness. There is no preset-only path. An incomplete or invalid hex changes nothing and says why.
- **Live.** Each valid value redraws the app in the next frame, without a restart. Both modes have a preview with a button, a link and a selected row, so the inactive mode can be judged too. Widgets are repainted when the app is left (D-131).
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
- Groups of a chart differ by six steps of ink, from the strongest to the quietest, and by the air between them. No step stands alone: the legend has the same tone as a swatch, with word, count and percentage.
- A field with a wrong value has a strong line around it, and the words below say why.
- **Waiting for something.** An action that cannot be used yet is an empty seat: `well`, a hairline and its word in `quiet`. It is never a faded copy of the filled button, because on a dark screen that is a large grey slab, brighter than what the user should do first. When it can be used, ink fills it.
- **What is asked.** The filled tile of a request carries what it is about: a prompt for a command, a question mark for a question.

## 4. Type

Vazirmatn for Persian and Latin: Regular, Medium, Bold, ExtraBold. Code uses Commit Mono after its licence check, otherwise the system monospace (D-15).

| Style | Size / line (sp) | Weight | Use |
| --- | --- | --- | --- |
| Figure | 48 / 52 | 800 | One main number per screen |
| Display | 30 / 38 | 800 | The one headline of the first run, and of a Hub that needs someone |
| Title | 20 / 28 | 700 | The name of a page, in the title bar |
| Heading | 17 / 24 | 700 | The subject inside an island; a title that is a sentence, such as that of a session |
| Body | 16 / 26 | 400 | Transcript, forms |
| Label | 15 / 22 | 500 | Buttons, rows |
| Note | 13 / 20 | 500 | Time, unit, source, the label of a section, a footnote |
| Code | 14 / 22 | 400 | Commands, paths, code |

Figure and Display are set tighter in Latin, by 3% and 2% of their size. The line of Vazirmatn is much higher than its digits, so a number and its name are placed by the height of the letters, not by their lines.

Sizes follow Android's font scale to 200%. At large scales rows wrap and pairs of buttons stack; nothing important is cut.

## 5. Persian and RTL

- The whole layout mirrors: notch, dock order, back direction, progress.
- Code, paths, commands, URLs and numbers inside them stay left-to-right in an isolated run.
- Direction of a transcript paragraph follows its first strong character, not the app language.
- Text that can mix the two directions is drawn with `openhub.ui.bidi.text`, never with `v.text_box` alone, because the toolkit orders each wrapped line by itself (D-34). Code, commands and paths pass `.Left`. The unseen marks exist only in what is drawn; copying, sending, searching and TalkBack use the text itself.
- Digits follow the app language in interface text and stay as received in code and commands.
- A field for a number takes Persian, Arabic and Latin digits, and `٫` as well as a point. It keeps what was typed; the source gets Latin digits. A separator between thousands is refused in every script. Digits in any other field are text and go as they are.
- A message, and a required answer in free words, needs something that can be seen. Spaces of any kind, joiners and direction marks alone are a blank; inside a text they stay, because a Persian word needs its joiner.
- No letter spacing in Persian. Truncation is at the end of the reading direction.
- Icons that show direction mirror; clocks, checks and media icons do not.

## 6. Icons and marks

- One original icon set, rounded joins, filled when selected.
- **Hub mark:** a notched squircle in `quiet` with a docked tile in `accent`. *Docked*: calm. *Travelling along the edge*: working. *All of it in `ink`, with a window in the tile*: needs you. *Outline*: offline. Position, fill and outline carry the state, not the accent. It is also the launcher icon, there always on the dark ground with the neutral dark default, `#FAFAFA`. Its corners follow one rule: a smaller square takes the same share of its side as the body (D-126), and the notch is one gap wider so the curves nest.
- **Harness marks:** every harness and agent has three monochrome drawings in `core/adapter/<id>/mark.blood`: the **tile** (the small rounded square in the Hub logo family, 16 dp and up, four states and working light), the **emblem** (a standalone two-tone drawing for 24 dp and up, no tile), and the **poster** (a square art composition in plates of one ink for 96 dp and up). Each makes one gesture on a state change and rests; only the tile has the working light. Marks are original hand-drawn monochrome redraws, never vendor files/colours; the glyph and the name tell them apart (D-43).
- **Character:** the one who works on a session, `core/ui/components/character.blood` (D-73). See §6.2.
- A state always has a shape and a word.

### 6.1 Which mark stands where

The mark of the product stands on a page once at most, and only where the product itself is meant (D-70).

| Place | Identity | Size |
| --- | --- | --- |
| First run | Hub mark in the island; the title bar has the name only | 96, on a low screen 64 |
| Hub | Hub mark in the title bar, where it reports a state | 40 |
| Connect | None before a server is recognised. Then the emblem of what answered, and at the end its tile docked in the Hub mark | 64 |
| Source | Emblem of the source, in the first island | 64 |
| Session | Tile of the source in the title bar | 40 |
| Settings | Hub mark in the preview of the colour, because its tile takes that colour | 64 |
| Every other page | None | |

- A tile in a row says whose the row is and whether it can be heard. It stands still.
- The **emblem** is for the one place of a page that says whose page it is. The **poster** is on no page: a large filled square would compete with "needs you", the strongest form there is. It stays in the catalogue for a surface outside the app.
- The small brand glyph of the icon set is not a sign for other things. Agents, models, tools, keys and devices have icons of their own.

### 6.2 The character

A flat body in one colour with two eyes: the block "Eye tracker" by Bencho, in Blood (D-120). It stands for the work of a session and not for a harness (I-6); the mark beside it says whose it is. Geometry is in `core/ui/figure.blood`, what is drawn in `core/ui/components/character.blood`.

| The source says | It does | Moves |
| --- | --- | --- |
| Quiet | Looks straight ahead | No |
| Working | Looks down and reads from side to side | One step a second, for one figure on a page |
| Queued | Looks up | No |
| Needs you | Looks at the user with larger eyes, with a speech bubble at its lower corner | No |
| New reply | Glances up to the side, with a lean | No |
| Failed | Has tipped over and looks down, with heavy lids | No |
| Nobody can be heard | Shuts its eyes and fades | No |

**How it looks** says nothing. It is a face to recognise.

| Part | Choices | Without a choice |
| --- | --- | --- |
| Body | Cube, pill, hexagon, ball, flat hexagon | Cube, pill or hexagon, from the id of the session |
| Eyes | Slanted, dots, squares | From the id of the session |
| Colour | Any | White |
| Name | Up to 24 characters | None |

- **It is flat.** No light, shade, shadow, gradient, limb or thing beside it.
- **Eyes lie on a ball.** They turn and never slide. In every state they stay on the body, and where a finger leads them further, they end where it ends.
- **Colour never says a state.** Below 2:1 the body gets a hairline of its own hue.
- **Only what is known.** A session of a source that cannot be heard is never shown at work (I-10). A character has no mood and no words of its own.
- **Where.** At the end of a session row on the Hub, above its word; before the note in the title bar of a session; on the page of a source, one for each session in which something goes on, five at most, with the numbers in words; and on the screen Appearance. Nowhere else.
- It mirrors in RTL. The word beside it is what TalkBack reads; where there is no such word, the figure has a label.
- **Appearance** is a studio: the figure on a plain ground that stays in place while the choices scroll below. A row shows the seven states in the chosen look; a press shows one, and the page says that it is not what happens now. The eyes follow the finger and go back when it is lifted. Shape, Eyes and Colour are three tabs with real figures as choices. With large text or an open keyboard the stage becomes a strip.

## 7. Motion

`core/ui/motion.blood`.

| Moment | Time | Behaviour |
| --- | --- | --- |
| Press | 90 ms | Scale to 0.97 |
| Tile, button or filter change | 180 ms | Quartic ease-out |
| Island to screen | 280 ms | Grows from its place; follows the Back gesture and can be reversed |
| Dock or undock | 320 ms | Small overshoot. What else may overshoot stands below the table. A main tile waits at 84% of its size and docks when it gets something to do |
| Sheet | 220 ms in, 160 ms out | Follows the finger |
| Screen opens | 420 ms | Its islands rise 16 dp, its sections dock one after the other from 94% size, the slices of the donut fall into place one after the other |
| Figure change | 400 ms | The slices of the donut grow and shrink in place |
| Slice of the donut chosen | 350 ms | Is picked up: out of the ring and up, a little past its mark. The one before goes back at the same time, the others go dim |
| Donut from flat to 3D and back | 990 ms | The ring leans back and turns once, then the slices rise one after the other. Back: they sink, then it stands up. The ring itself never overshoots |
| Number in the donut | 400 ms | Each digit slides out and the new one in |
| Character changes its pose, gaze or body | Under 1 s | Goes over once, a little past its mark. Gaze 350 ms, body 420 ms, blink 160 ms |
| Choice, small choice | 457 ms | The pill slides under the words, a little past its mark, and the words change where it is. Nothing is drawn again (D-124) |
| Switch | 457 ms, colours 420 ms | The drop crosses, longer and thinner with its speed. It follows a finger one to one (D-122) |
| Controls of a step | 300 ms each, 50 ms apart | Come out from under the corner of the card, a little past their mark. Back in the other order. The card lifts 1 dp (D-121) |
| Search field pressed | 160 ms | To 0.93, leaning towards the finger; back in 220 ms |
| Search field opens or closes | 300 ms after a beat of 90 ms | One shape grows from its middle, a little past its mark (D-123) |
| Someone types in it | 220 ms | Its lens gets a hair heavier, and lighter again after 340 ms |
| Reduced motion | None | Everything goes straight to its end. Only the darkness behind a sheet still fades, in 120 ms |

- Blood moves things with springs, not easing curves. `motion.blood` gives each moment a spring of that duration without overshoot; only docking, the slices of the donut, the characters, the controls of a step, the switch with every sliding choice, and the search field bounce (D-40, D-111, D-120 to D-124).
- Press dims the control to 85%. Blood 0.0.25 has no pressed scale, so 0.97 is not implemented.
- What moves, and which name to use for it, is listed in [core/ui/system/README.md](../core/ui/system/README.md).
- The tile is what moves: it docks in a notch, grows into the seat of a finished step, slides under a chosen segment, and carries the mark of a session from its row to the title bar.
- Nothing that is said waits for a movement. Words, numbers and buttons are opaque and can be used from the first frame; only the darkness behind a sheet fades in. Tests check this frame by frame.
- A start is not delayed: the first screen of the app is in place in its first frame. A request never scales, so it can be read and answered at once.
- Movement starts within one frame of input and never delays it. A new input interrupts it.
- Only transform, opacity and corner geometry animate. Lists do not re-lay out per frame.
- **Looping movement means that work is going on, and nothing else loops** (D-74). On the Hub the mark in the title bar turns, and with it the figure of the first session at work reads, one step a second; the others stand in their pose. In a session the figure in the title bar reads. The toolkit moves both, and only a step of the figure builds a frame. With reduced motion and in battery saver all of them stand.
- While a request waits, nothing loops: it is the only thing to look at. The tile of a source turns only while its session is being fetched, and the figure then stands.
- The figure in a row moves only together with the mark in the title bar, which never leaves the screen. A row that is scrolled away still costs its one build a second, because the page does not know what is in view. On the page of a source, which scrolls and has no such mark, they stand still.
- **Back does not open a screen again** (D-75). What the user left stands as it was, in the first frame and where it was scrolled to; only the mark still travels home. A new screen starts at its top.
- Haptics: send, approval result, failure. Nothing else.

## 8. Components

The foundation is `core/ui/system/`: surfaces, states, lines, movement and page layout. Its [README](../core/ui/system/README.md) is the catalogue.

`Island`, `NotchIsland`, `DockTile`, `Cluster`, `Row`, `Chip`, `ActionPair`, `Field`, `Toggle`, `StateRing`, `Bars`, `HubMark`, `HarnessMark`, `MarkArt`, `StepGroup`, `Approval`, `Question`, `Bubble`, `CodeWell`, `Table`, `ImageBlock`, `Composer`, `Dock`, `Sheet`, `Notice`, `Skeleton`, `ColorPicker`, `Donut`, `ItemRow`, `Meter`, `Confirm`, `Character`, `PersonaChoice`, `ActionNode`, `Seek`. With the milestone that needs them: `DiffWell`, `TaskList`, `FileTile` (M2–M5), `TerminalGrid` (M5), `RemoteView`, `VoiceBar` (M7).

Screens use only these. AGENTS §5 rule 7 lists what a component must have before it is added.

**Approval.** Order: what is asked → exact action in a code well → source and folder → Deny and Allow, equal in size. Wider scope is a separate row that says what it covers. While sending, both buttons are disabled; once answered elsewhere, the card says by whom. Offline, it can be read but not answered.

The command, its source and its folder share one well, because all three are what the user decides about. A closed card is quiet; an open one is the only filled tile in its island.

**Actions.** `Accent` is the one main action, `Raised` its equal counterpart, `Line` a further choice that must not compete with either (a wider scope, "Show all", "Use default"), `Quiet` a control of the title bar.

**Colour picker.** The preview is the app itself: the Hub mark, a link, a chosen row and a main button. A slider is a row of seats, and its thumb a tile in the chosen colour; the value stands beside its name.

**Donut.** How a real count is made up, never progress. A ring of thick slices that lies on the island like a thing on a table, with walls, light from above and a shadow at its foot; the switch in the head lays it flat (D-111). The middle has the total, or the number and word of the slice that is chosen. The legend is the way for TalkBack, 48 dp a line. With large text it has one column, and a name that does not fit the hole stands below the ring. With reduced motion every change is at its end at once.

**Skeleton.** It has the anatomy of what will come, a list or a conversation, and stands still.

**Composer.** One field, attach, microphone and one main tile that is Send, Queue, Steer or Stop. The tile's word is always available to TalkBack. Where the source has commands, a button inside the field opens them.

While a session works and its source can take a message in the middle of a turn, one row stands above the composer: *After this turn* or *Right away*, and Stop beside it. The main tile shows which one is chosen by its sign. Without that ability the row is absent.

When the source cannot be heard, what is typed stays, Send and Stop are empty seats, and one line above the composer says why.

**Confirm.** Deleting, archiving, compacting and removing a source ask once, in the place of the button that was pressed: one sentence that says what will happen, then Cancel and the action. It is not a request of an agent and never looks like one.

**Action node.** The card of a group of steps: a sign, a name, a sentence, and the kinds of its steps as overlapping discs. Two to four controls lie under its upper end corner and come out with a press. They are only what the source can do; with one thing to do the card does it itself. A failed step is always shown, and a request is never such a card (D-121).

**Toggle.** A drop in a curved square track, 64 × 32, at the end of a row that is the target. A tap turns it over, a push sideways leads the drop, and the middle decides (D-122).

**Seek.** The only form of search. Closed it is a round button called what it searches; open it is a text field with that hint. It is one shape that grows. Empty and without the keyboard it closes; a cross clears it (D-123).

**Item row.** One line that is read, opened, switched or chosen. A round sign means one of the list, a square with a tick any number of it. The whole line is the target. Something that can only be changed on the computer has no switch, and a line below the island says so.

**Meter.** What the source reports, in numbers and as a bar. Without a reported limit there is no bar and no percentage.

## 9. Screens

### 9.1 One order for every page

Every page may have **one identity** (§6.1), **one main action**, filled and docked in the notch of the island it belongs to, and **one line** on which its words start. Everything else is a row, a quiet note, or it goes (D-71).

| Kind of page | Pages | From the top | Main action |
| --- | --- | --- | --- |
| Decision | Hub, first run | Headline, requests, notices, sessions, sources | Docked in the island it belongs to |
| Conversation | Session | Title bar, requests, conversation, composer | The tile of the composer |
| Connection | Connect | Ways in, the one step, another way, leaving | Docked in the step |
| Subject | Source, tool, file, link | Identity, what can be done, content, leaving last | Docked in the identity, when there is one |
| List | Options, tools, sessions, jobs, rules, choices, files | Search, islands of rows, a footnote | None; a row leads on |
| Form | Form, new session, run, move, ask beside | Fields in one island, notes | Docked in the last island |
| Canvas | Terminal, output, changes, picture | The content, its actions after it | None filled, except Enter |

- **Lines, from the edge of the screen.** 12 the edge of islands and of the title bar; 36 the words of islands, section labels, notes and answers; 92 the words of a row.
- **Title bar.** One height at normal text on every page: a title in one line, or a title and a note. Buttons at its sides are seated, not framed.
- **Rhythm.** 20 between groups, 8 from a label to its island, 6 inside a cluster.
- **Say it once.** A state is a word where it is news. A quiet session shows its age instead. The donut appears from five sessions on, and only when they differ. "Nothing needs you" is a quiet line and no headline.
- **Empty** is one island with one sentence. **Loading** is an outline of what will come. **A failure** says what happened and has one action.
- **Bottom.** A page runs on below the navigation bar and leaves its height free.

### 9.2 Each screen

The drawing shows the idea. Where it differs from the table, the table is right.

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
| First run | The mark, what is missing, one sentence, and the way in, docked. No tutorial |
| Hub | Requests, sessions, sources. A row has the tile of its source, its title, and at its end the figure with its word. New session is docked in the sessions; without a source that can start one, Connect is docked in the sources |
| Appearance | The figure on its stage, which stays; the row of states; three tabs for shape, eyes and colour; the name; "Use default" at the end (§6.2) |
| Scan | A camera picture in one island, one sentence, and one way back to typing (D-81). The frame stands around the picture and nothing lies on it or moves. A code that was read is shown as an address and waits for a press |
| Sessions | Source chips, search, one island per project |
| Session | Opens at its end, or at its top when a request waits there; a request that arrives brings the page to the top. Steps are grouped; errors and requests never fold. The title bar says what the agent does, with its figure |
| New session | Source, if more than one can start a session; a folder known from its sessions, or the source's own choice; an optional name. Reached from Hub and from a source |
| Session options | Model, agent and tools; work; history; other sessions (D-112); context and limits; name; appearance; archive and delete. Only what the source can do |
| Search, archived sessions | Reached from a source. An archived session opens, or comes back |
| Go back or copy | The messages of the user are the points, the latest first. Going back asks once more and can be undone until it is kept, which asks again |
| Related sessions | A question beside the session, its subagents, and where a copy came from |
| Files, changes, move | Read from the computer. Nothing here writes a file or makes a commit |
| Background work, permissions | A running job stops, and an allowed action is forgotten, with a second press |
| Model, agent, commands | One list each. One with nine entries or more has a search field. What is in use is marked |
| Send to another agent | What it should do, what goes with it, and where. Then the whole text on a page of its own, and Send docked there. A line that looks like a secret stands out with its number, and Send asks once more. The end is said on the same page, with the way to the other session (D-112) |
| Run a command | Its name, what it does, one optional text, Run |
| Connect | One island with one step at a time under one heading, which says where the connection stands. Nothing on it moves. Each failure names the failed step and one action. Other ways in, such as a code, stand above the step (§9.3) |
| Source | Its emblem, connection and age, version when reported, who is at work; new session or sign in docked there. Then work, this phone, the computer, and removing it last |
| Tools | One island per kind, failed and needs sign-in first. A row shows name, origin and state. Items for the computer say why. Same layout for every harness |
| Terminal, shell | Reached from a session, and only after the user has allowed them for this source on this phone ([SECURITY](SECURITY.md) §14). The switch stands on the screen of the source, off at first, and says what it means before it turns on. Text only, from left to right, wrapped and never cut |
| Automations | Listed with the tools; each has a switch that pauses it |
| Remote, Voice (M7), Channel (M8) | Designed at their milestone's design gate |
| Settings | Look (mode, dark by default, §3.2; language; the user's colour, §3.1), sources, voice, alerts, lock, about with licences |
| Lock | Mark and one Unlock action; no source names |

| Width | Layout |
| --- | --- |
| Under 600 dp | One column |
| From 600 dp | Two columns where a page has two subjects: requests or sessions beside the rest on the Hub, requests beside the conversation, look beside colour in Settings. Lists and forms stay one column of 480 dp |
| 840 dp and over | Planned: rail, session list, session |
| Under 480 dp high | Marks and headlines get smaller; approval buttons and the composer stay visible |

### 9.3 Connect: where another way in belongs

The deck of `core/screen/connect.blood` holds `ways`, `step`, `another` and `leave`, in this order. `ways` is not there today, and nothing says that it could be (I-10). The place is marked by a comment in `draw`.

- A way in that works, such as reading a code with the camera, is an island `ways` above `step`, only while no step has begun. It is one `item_row` with the icon and the name of the way. The address stays below it, always, because a code can be damaged and a camera refused.
- Its own page is a canvas: title bar with Back, the picture in one island, one sentence below it, and "Type the address" as a row. It has no filled button.
- It ends in the message of the state that typing ends in, `openhub.state.connect.Msg.Edit { text }`, and the user checks the address with the same button. So what a code holds is shown before anything is sent, and there is one path to test. `common.shown_address` leaves out what follows the computer, because a link can hold a code that signs in (I-9).

**Widgets.** Attention 4×2, Hub 2×2, New 2×1. They use the app's mode (§3.2) with the user's accent for that mode, show the time of their data and open the app; they never approve. Attention is built (D-131); the other two come with M3.

Attention is one island. Its head has the Hub mark, one sentence and the time at which it was true; below it stand as many whole rows as fit, each with the tile of its state, title, word and source, in the order of the Hub and without quiet sessions. At two cells of little height only the head is left. The sentence is one of: how many requests need the user; "Nothing needs you", under the same condition as on the Hub; "Not up to date"; "No sources yet". While a sample is a source it has the badge "Sample data". Words that are too wide become smaller first and are cut only then; with large letters there are fewer rows, never half of one.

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
