# Design

How OpenHub looks and moves. Direction: **docked islands** (D-05). Values below start the token files; the owner confirms them on a phone at M0.

## 1. Principles

1. **The decision first.** What needs a person is the first and largest thing.
2. **One subject, one island.** Shape and spacing show belonging; borders and shadows do not.
3. **Docking is the signature.** The main action sits in the island's notch and moves there visibly.
4. **Calm by default.** Colour marks action or state, never decoration.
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
2. Islands are flat: no border, shadow, gradient or blur.
3. At most one notch per island, at the trailing bottom corner, holding its one main action. It mirrors in RTL.
4. Corners are concentric: inner radius = outer radius − gap.
5. One nesting level. No more than two consecutive islands of equal size when a screen is composed; list rows share one island.

Rendering a clean notch is unproven (DECISIONS §4). M0 order: overlapping shapes with a small inner corner → ground-coloured ring behind the docked tile → an upstream issue asking for filled paths, with plain islands meanwhile.

## 3. Tokens

`core/ui/tokens.blood`. Components use roles, never values.

| Colour role | Light | Dark | Use |
| --- | --- | --- | --- |
| `ground` | `#F3F4F6` | `#0E141B` | Screen |
| `island` | `#FFFFFF` | `#1B2530` | Content |
| `well` | `#EEF0F2` | `#253240` | Field, code, nested tile |
| `ink` | `#121416` | `#EEF2F6` | Text |
| `quiet` | `#5C6167` | `#A3AEBA` | Secondary text |
| `mint` | `#2FDAA9` | `#2FDAA9` | Primary action and live fill |
| `on_mint` | `#121416` | `#121416` | Content on mint |
| `mint_text` | `#08775A` | `#2FDAA9` | Links, success |
| `navy` | `#1E2A38` | `#2F4054` | Own messages, paired action |
| `on_navy` | `#FFFFFF` | `#EEF2F6` | Content on navy |
| `needs` / `needs_tint` | `#8A4B00` / `#FFE9C2` | `#FFC25C` / `#3A2C12` | Approval, question |
| `failed` / `failed_tint` | `#B3261E` / `#FCE4E1` | `#FF8A80` / `#3D1F1E` | Error, destructive action |
| `accent.1`–`accent.8` | set in M0 | set in M0 | Harness mark only |

- Text needs 4.5:1, large text and meaningful shapes 3:1. The golden suite computes every pair used.
- Mint on white is about 1.8:1, so it is never text or the only sign of state in light mode.
- Accents avoid the hues of `needs`, `failed` and `mint`. An accent never encodes state (D-04).

| Scale | Values (dp) |
| --- | --- |
| Space | 4, 6, 8, 12, 16, 20, 24, 32 |
| Layout | 12 screen margin, 6 inside a cluster, 20 between groups |
| Radius | 28 island, 20 tile, 14 control, 8 small |
| Target | 48 minimum; 56 for Allow, Deny and Send |
| Stroke | 2 for icons on a 24 grid |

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
- **Hub mark:** a notched squircle with a docked mint tile. *Docked*: calm. *Travelling along the edge*: working. *Detached, amber*: needs you. *Outline*: offline. It is also the launcher icon.
- **Harness marks:** original glyphs with the same state movement, never a vendor's logo (I-7).
- A state always has a shape and a word as well as a colour.

## 7. Motion

`core/ui/motion.blood`.

| Moment | Time | Behaviour |
| --- | --- | --- |
| Press | 90 ms | Scale to 0.97 |
| Tile or chip change | 180 ms | Quartic ease-out |
| Island to screen | 280 ms | Grows from its place; follows the Back gesture and can be reversed |
| Dock or undock | 320 ms | Small overshoot; the only one in the product |
| Sheet | 220 ms in, 160 ms out | Follows the finger |
| Figure change | 400 ms | Digits roll once |
| Reduced motion | 120 ms | Fade replaces every movement |

- Movement starts within one frame of input and never delays it. A new input interrupts it.
- Only transform, opacity and corner geometry animate. Lists do not re-lay out per frame.
- Looping movement: the working mark only, at most one large instance, stopped off-screen and in battery saver.
- Haptics: send, approval result, failure. Nothing else.

## 8. Components

`Island`, `NotchIsland`, `DockTile`, `Cluster`, `Row`, `Chip`, `ActionPair`, `Field`, `Toggle`, `StateRing`, `Bars`, `HubMark`, `HarnessMark`, `StepGroup`, `Approval`, `Question`, `Bubble`, `CodeWell`, `Table`, `ImageBlock`, `Composer`, `Dock`, `Sheet`, `Notice`, `Skeleton`. With the milestone that needs them: `ItemRow`, `DiffWell`, `TaskList`, `FileTile` (M2–M5), `TerminalGrid` (M5), `RemoteView`, `VoiceBar` (M7).

Screens use only these. AGENTS §5 rule 7 lists what a component must have before it is added.

**Approval.** Order: what is asked → exact action in a code well → source and folder → Deny and Allow, equal in size. Wider scope is a separate row that says what it covers. While sending, both buttons are disabled; once answered elsewhere, the card says by whom. Offline, it can be read but not answered.

**Composer.** One field, attach, microphone and one main tile that is Send, Queue or Stop. The tile's word is always available to TalkBack.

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
| First run | One sentence, three ways in: scan, pair, enter address. No tutorial |
| Hub | Needs you → running → last session. Empty islands are absent |
| Sessions | Source chips, search, one island per project |
| Session | Opens at the first unread block; steps are grouped; errors and requests never fold |
| Connect | One step at a time; each failure names the failed step and one action |
| Source (M4) | Connection and age, then sessions and tools; harness version and account when reported |
| Tools (M4) | One island per kind, failed and needs sign-in first. A row shows name, origin and state. Items for the computer say why. Same layout for every harness |
| Terminal (M5), Files, Automations (M6) | Reached from Tools or a session. An automation shows its next run first |
| Remote, Voice (M7), Channel (M8) | Designed at their milestone's design gate |
| Settings | Look, sources, voice, alerts, lock, about with licences |
| Lock | Mark and one Unlock action; no source names |

| Width | Layout |
| --- | --- |
| Under 600 dp | One column, dock at the bottom |
| 600–839 dp | Hub in two columns; session full screen |
| 840 dp and over | Rail, session list, session |
| Under 480 dp high | Dock becomes a side rail; approval buttons stay visible |

**Widgets.** Attention 4×2, Hub 2×2, New 2×1. They follow the system theme, show the time of their data and open the app; they never approve.

## 10. States

Every screen is designed for: first load without cache (skeleton), cached and refreshing, live, stale with age, failed with one action, empty after a successful load. "No sessions yet" appears only after a successful load.

## 11. Words

Short, plain and specific. Name the thing, then the action: "office did not answer. Try now." No blame, no exclamation marks, no harness jargon in shared screens. Buttons are verbs. Persian is written, not translated word by word.

## 12. Accessibility

- TalkBack reads an approval as: what is asked, exact action, source, folder, then the buttons.
- New streamed text is announced as a finished block, not per word; a new request is announced once.
- Focus order follows reading order and mirrors in RTL. Focus returns to its origin when a sheet closes.
- Every gesture has a button. Nothing depends on long press alone.
- How a Blood surface exposes accessibility nodes to Android is **[U]** and is an M0 spike.

## 13. Design gate

A screen passes when goldens match in light, dark, English, Persian and 200% text; contrast pairs pass; and the owner has seen it on the phone. A screenshot alone does not pass the gate.
