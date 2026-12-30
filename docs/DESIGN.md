# Design

How OpenHub looks and moves. Direction: **docked islands** (D-05) in black, white and neutral grey (D-32). Values below start the token files; the owner confirms them on a phone at M0.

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

Every neutral is a step of OpenCode's grey scale (D-32): pure grey, never tinted cool or warm. A new neutral role takes a step from that scale; no other grey is added.

| Colour role | Light | Dark | Use |
| --- | --- | --- | --- |
| `ground` | `#FBFBFB` | `#0C0C0C` | Screen |
| `island` | `#FFFFFF` | `#161616` | Content |
| `well` | `#F5F5F5` | `#1A1A1A` | Field, code, nested tile |
| `raised` | `#EEEEEE` | `#242424` | Own messages, paired action |
| `ink` | `#161616` | `#FAFAFA` | Text |
| `on_raised` | `#161616` | `#FAFAFA` | Content on raised |
| `quiet` | `#6B6B6B` | `#8F8F8F` | Secondary text |
| `accent` | `#161616` (default) | `#FAFAFA` (default) | The user's colour (§3.1): primary action, selection, focus, switched-on toggle, Hub mark tile |
| `on_accent` | derived; `#FBFBFB` by default | derived; `#0C0C0C` by default | Content on accent |
| `accent_text` | derived from `accent` | derived from `accent` | Links and accent-coloured words |
| `live` | `#2FDAA9` | `#2FDAA9` | State only: live, success fill |
| `on_live` | `#161616` | `#161616` | Content on live |
| `live_text` | `#08775A` | `#2FDAA9` | State only: live and success words |
| `needs` / `needs_tint` | `#8A4B00` / `#FFE9C2` | `#FFC25C` / `#3A2C12` | Approval, question |
| `failed` / `failed_tint` | `#B3261E` / `#FCE4E1` | `#FF8A80` / `#3D1F1E` | Error, destructive action |
| `mark.1`–`mark.4` | `#2F6FDE` `#7B4FE0` `#0A7EA4` `#C2377E` | `#7CA9F7` `#B197FA` `#5CC4E6` `#F28CBD` | Harness mark only |
| `mark.5`–`mark.8` | `#3E8526` `#A63BC2` `#6B7A12` `#4A52C9` | `#8FD46F` `#DB93EE` `#C3CF5A` `#9BA2F7` | Harness mark only |

- Text needs 4.5:1, large text and meaningful shapes 3:1. `core/test/design_tests.blood` computes every pair used. Only a colour the user chose may fall below this, and then Settings says so (§3.1).
- Contrast of the default palette, light / dark, worked out by hand; the same test checks a sample of these numbers:

| Colour | on `ground` | on `island` | on `well` | on `raised` |
| --- | --- | --- | --- | --- |
| `ink`, `on_raised`, default `accent` | 17.49 / 18.74 | 18.10 / 17.34 | 16.60 / 16.67 | 15.60 / 14.87 |
| `quiet` | 5.15 / 6.05 | 5.33 / 5.60 | 4.89 / 5.38 | 4.59 / 4.80 |
| `live_text` | 5.35 / 10.92 | 5.53 / 10.10 | 5.07 / 9.72 | not used |
| `needs` | 6.57 / 12.22 | 6.80 / 11.31 | 6.24 / 10.88 | not used |
| `failed` | 6.32 / 8.57 | 6.54 / 7.93 | 6.00 / 7.62 | not used |

- On their own fills: `on_accent` on the default `accent` 17.49 / 18.74, `on_live` on `live` 10.10 in both, `needs` on its tint 5.73 / 8.47, `failed` on its tint 5.39 / 6.51.
- Words use `accent_text`, never `accent`, because a user's colour may contrast less. A link on `raised` uses `on_raised` with an underline, because `accent_text` is not derived for that surface.
- Neutral surfaces differ only slightly: in dark, `island` on `ground` is 1.08:1 and `well` on `island` 1.04:1. They group content and are never the only sign of a control: a field shows its label or placeholder, and a button its word.
- `live` on white is about 1.8:1, so it is never text or the only sign of state in light mode.
- Mark colours stay at least 25° of hue away from `needs`, `failed` and `live`, and reach 3:1 on `island`. Neither a mark colour nor `accent` ever encodes state (D-04, D-30).

| Scale | Values (dp) |
| --- | --- |
| Space | 4, 6, 8, 12, 16, 20, 24, 32 |
| Layout | 12 screen margin, 6 inside a cluster, 20 between groups |
| Radius | 28 island, 20 tile, 14 control, 8 small |
| Target | 48 minimum; 56 for Allow, Deny and Send |
| Stroke | 2 for icons on a 24 grid |

### 3.1 The user's colour

Settings → Look → Colour (D-30, D-31, I-16). The default is neutral: near-black in light, near-white in dark. `tokens.blood` holds the default pair and the derivation; the user's values arrive as plain data, so no component knows whether the colour is custom.

- **Any colour.** Light and dark each have a hex field (`#RRGGBB`, laid out left-to-right) and sliders for hue, saturation and brightness. There is no preset-only path. An incomplete or invalid hex changes nothing and says why.
- **Live.** Each valid value redraws the app in the next frame, without a restart. Both modes have a preview with a button, a link and a selected row, so the inactive mode can be judged too. Widgets are repainted when the value is stored.
- **Kept.** A value is stored when a slider is released or a valid hex is complete.
- **Reset.** Each mode has "Use default", which removes the stored value and returns to `#161616` in light or `#FAFAFA` in dark.
- **Never colour alone.** The default has the same value as `ink`, so a link is also underlined, a selection has a filled ground, and a toggle shows its position.
- **Derived.** `on_accent` is `#FBFBFB` or `#0C0C0C`, whichever contrasts more. `accent_text` is `accent` moved towards `ink` until it reaches 4.5:1 on `ground`, `island` and `well`; it equals `accent` when that already passes.
- **Warning, never a refusal.** Below 3:1 on `island`: the shape is hard to see. `on_accent` below 4.5:1: labels are hard to read. The notice names the mode and the measured ratio. The colour is kept exactly as chosen.
- **Not affected.** `live`, `needs`, `failed`, the neutral surfaces and text, mark colours, and the launcher icon, which Android draws from fixed resources.

### 3.2 Appearance mode

Settings → Look → Mode offers Dark, Light and System (D-31).

- **Dark is the default.** A new install is dark even when the phone is set to light. Only System follows the phone.
- **Kept.** The choice is stored and read before the first frame. A missing value means dark.
- **Bars.** Status and navigation bar icons fit the mode being drawn, not the phone's setting.
- **Launch window.** Android draws it before any setting is read, so it is always the dark `ground`.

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
- **Hub mark:** a notched squircle in `quiet` with a docked tile in `accent`. *Docked*: calm. *Travelling along the edge*: working. *Detached, in `needs`*: needs you. *Outline*: offline. Position and outline carry the state, not the accent. It is also the launcher icon, there always on the dark ground with the neutral dark default, `#FAFAFA`.
- **Harness marks:** original glyphs with the same state movement, never a vendor's logo (I-7). Each uses its own `mark.n` colour, which appears nowhere else.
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

- Blood moves things with springs, not easing curves. `motion.blood` gives each moment a spring of that duration without overshoot; only docking bounces (D-40).
- Press dims the control to 85%. Blood 0.0.25 has no pressed scale, so 0.97 is not implemented.
- Movement starts within one frame of input and never delays it. A new input interrupts it.
- Only transform, opacity and corner geometry animate. Lists do not re-lay out per frame.
- Looping movement: the working mark only, at most one large instance, stopped off-screen and in battery saver.
- Haptics: send, approval result, failure. Nothing else.

## 8. Components

`Island`, `NotchIsland`, `DockTile`, `Cluster`, `Row`, `Chip`, `ActionPair`, `Field`, `Toggle`, `StateRing`, `Bars`, `HubMark`, `HarnessMark`, `StepGroup`, `Approval`, `Question`, `Bubble`, `CodeWell`, `Table`, `ImageBlock`, `Composer`, `Dock`, `Sheet`, `Notice`, `Skeleton`, `ColorPicker`. With the milestone that needs them: `ItemRow`, `DiffWell`, `TaskList`, `FileTile` (M2–M5), `TerminalGrid` (M5), `RemoteView`, `VoiceBar` (M7).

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
