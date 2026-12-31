# The design system

Everything a component or a screen is built from. The rules and the reasons are in [docs/DESIGN.md](../../../docs/DESIGN.md); this is the catalogue of what exists and when to use it.

## Layers

```text
screen/            what is on a screen, in which order, and its words come from text/
ui/components/     one thing the user can name: a row, a request, a composer
ui/system/         how things are shaped, moved, told apart and laid out        ← here
ui/look            colours, sizes and direction of the moment; text styles
ui/tokens type motion shape icon      plain values and geometry
```

A layer uses only those below it. One exception runs sideways: `tile` uses `moving` and `surface`. Raw numbers stay in `tokens.blood`, `type.blood` and `motion.blood`, because the guard for I-11 allows them nowhere else; this folder gives them meaning.

## Modules

| Module | Use it for |
| --- | --- |
| `surface` | `island` for one subject on the ground, `recess` for what is let into it, `rule` between two things that belong together. Below these: `flat`, `contoured`, `solid` and `outline` for a shape without text, `pad_to` for a control that grows with its text, `notch` and `cut`, `place` for a fixed place in a stack |
| `signal` | The word of a state: `text` for a word or sentence, `pill` with `pill_text` for one that must not be missed |
| `tile` | The sign of a state: `draw`; with its own sign for a request: `signed`. The sign of an option: `choice` |
| `moving` | Everything that moves; see below |
| `layout` | `is_wide` for two columns, `is_low` for a phone on its side. Title bar with `bar_seat` for what stands at its sides, scrolling page, deck of one or two columns, column, section, `group_open` for a part without a label, list panel |

## States

| `Signal` | Tile | Word | Pill |
| --- | --- | --- | --- |
| `Quiet` | Seat, faint tick | Quiet | `well` |
| `Live` | Small cube in the corner of an empty seat | Ink | `raised` |
| `Done` | Seat, tick | Ink | `raised` |
| `Needs` | Filled with ink, alert | Ink, bold | Filled with ink |
| `Failed` | Outline, cross | Ink, bold | Outline |

## Movement

| Name | What it does | Where |
| --- | --- | --- |
| `moving.follow` | One number springs to its target; everything that must move together uses the same one. It draws the whole screen in every frame: use `sliding` where a place or an opacity is enough | Marks, tiles, donut, step sign |
| `moving.sliding` | The toolkit moves a place or an opacity and nothing is drawn again | Choice, small choice, filter |
| `moving.led` | A number that a finger pushes along, and that springs off from there | Switch |
| `moving.opening` | How far a screen has opened since the user came from another one. Coming back it is open at once (`look.settled`) | Asked first by every screen |
| `moving.docking` | A section grows from 94% into its place, one after the other | Sections of Hub and Settings |
| `moving.entering` | A new island rises 16 dp. It is opaque from its first frame | Islands, columns, steps |
| `moving.ready` | Ink fills something that can now be used, and runs out again | Every button, the word beside a docked tile |
| `moving.seating` | A main tile docks from 84% when it gets something to do, with the one overshoot | Tiles in a notch, composer |
| `moving.transition` | The spring of a node without text | Dock, sheet |
| `tile.draw` | The cube grows into its seat, or the ink runs out; then the sign draws itself | Steps, requests, notices |
| `tile.choice` | A tile docks in the seat of an option | Questions |
| `icon.traced` | Every line of an icon grows from its start | Signs of tiles |
| `donut` with `opened` | The slices fall into the ring one after another; every word and number is already there | Hub |
| `donut` when something is chosen | The slice is picked up, a little past its mark and back; the others take one neutral, and the number rolls (`rolling`) | Hub |
| `donut` with `depth` | The ring leans back, widens and turns once round while its slices rise one after another; going back they sink first | Hub |
| `moving.travels` | The mark of a session travels from its row to the title bar and back | Hub and Session |
| `character` with `moving` | The eyes read, one step a second, while the source says that it works | The first session at work on the Hub, title bar of a session |
| `hub_mark` with `moving` | The working tile turns in its seat | The title bar of the Hub |
| `action_node` | The controls travel out of the corner one after another | Steps of a session |
| `seek` | One shape grows from its middle and the words arrive last | Every search |

Rules for new movement:

1. Take it from `moving`. A component names a `Moment`, never a time.
2. It ends, and then no frame is drawn. A test in `core/test/ui/` steps the clock until it does.
3. `look.reduced` goes straight to the end. `follow` does this already.
4. Never put a transition on the ground of a word: the toolkit springs the fill but not the colour of the text, and in between it cannot be read. Mix both from one `follow`.
5. A request never scales or slides once it is there. New ones may rise into place.
6. Only work loops, only where the title bar shows it too, and never while a request waits (DESIGN §7).
7. Never fade in anything that says something. If the clock stands still, the screen must still be complete.

## Which surface

| It is | Use | Edge |
| --- | --- | --- |
| One subject on the ground | `surface.island` | Hairline in light mode only |
| Something exact inside it: a command, a field, a notice | `surface.recess` | Hairline |
| A message of the user, a paired button | `flat` with `raised` | None |
| Two parts of one subject | `surface.rule` between them, not two boxes | |

## Which button

| Tone | Use | While it waits |
| --- | --- | --- |
| `Accent` | The one main action of an island or screen | Empty seat, quiet word |
| `Raised` | Its counterpart of equal weight, or the way to somewhere else | Empty seat, quiet word |
| `Line` | A further choice that must not compete | Quiet word |
| `Quiet` | A control in the title bar | |
| `Plain` | A control inside another one, such as Copy | |

## Components

| Group | Components |
| --- | --- |
| Surfaces | `island`, `notch_island`, `cluster`, `sheet`, `skeleton` |
| Actions | `action`, `action_pair`, `dock_tile`, `dock`, `chip` (filter, segments, state), `switcher` (a small neutral choice in the head of an island), `toggle` (its `lever` alone inside a line that is itself the switch), `confirm` (in the place of the button that asks) |
| Input | `field`, `seek` (every search), `color_picker`, `persona_choice` (tiles of figures, one is chosen), `composer` |
| State | `hub_mark`, `harness_mark`, `character` (what the one who works on a session does, with the look the user gave it; `figure.blood` has its geometry), `state_ring`, `action_node` (a card with its controls in the corner), `step_group` (fills one with the steps of a turn), `notice`, `donut` (shares of a real count; `donut_shape.blood` has its geometry), `rolling` (a number that rolls to its next value), `bars`, `meter` |
| Work of an agent | `diff_well` (one line for each file, its lines when it is open; signs and a lighter ground, no colour), `task_list` (read, never ticked), `file_tile` (a file or an image by its name; it never shows a picture that is not there), `table` (columns side by side up to three, one below the other for more or large text), `terminal_view` |
| Content | `row` (`draw_mark` with a figure for a session), `item_row` (read, open, switch, choose one or pick several; plain loops, so cap the list), `bubble`, `code_well`, `approval`, `question` |

## Art marks

`MarkArt` / `core/ui/components/mark_art.blood` draws the emblem and poster variants from the mark catalogue (`registry.emblem_for`, `registry.poster_for`); each gestures once on a state change and rests. Tiles stay in `HarnessMark`.
