> **ARCHIVED 2027-01-01** — kept for later reference; not merged. References: Overkill UI <https://finktheartist.tech/overkill> / <https://github.com/finktheartist/overkill-ui>; Sakuga VFX <https://sakuga-vfx.vercel.app/gallery/> / <https://github.com/finktheartist/sakuga-vfx>. See `docs/ARCHIVE-OVERKILL-UI.md`.

# Living Machine: Overkill UI × Spider-Verse/Arcane redesign

Branch `team/overkill-ui` (D-151). This plan replaces the *Docked Islands* look (black/white/neutral grey, flat squircles, no colour of our own) with a painted, inked, mechanical art direction drawn entirely in Blood.

It keeps every OpenHub law that protects people and speed: decision first, one subject per plate, true or absent, shape + word before colour, user accent is still yours, RTL/Persian, 200% text, TalkBack, tokens only, one loop only for work, reduced motion, P-7 idle, P-3 tap, P-5 scroll, P-9 size, no JS/WebView. It does not touch the store schema, adapters or Hub #190 migration.

## 1. Sources and ownership

- **Overkill UI** by Justin Finkelman (`finktheartist/overkill-ui`, MIT, commit `44a58a4`): studied for its rules and numbers only. No code, shader, image or sound is copied. Its sounds are not MIT and are not used. Credit in README/docs.
- **Sakuga VFX** by Justin Finkelman (`finktheartist/sakuga-vfx`, MIT, commit `32ff1ac`, <https://sakuga-vfx.vercel.app/gallery/>, pointed to by the owner): reviewed in full, especially **Beam-Launch Composer** (send-orb ignition, exhaust and smoke curl), **AI Agent Status**, impact stars/inversion flashes, ghost/afterimage movement, cel smoke/puffs, plate offsets and text-free SFX marks. Only the principles and bounded motifs are adapted; no code, SVG paths, AI-traced katakana SFX or look is copied. Its never-idle loop, delayed state, per-row/per-key effects and 38 px targets are explicitly rejected (P-3/P-5/P-7, 48 dp targets).
- **aturzone studio** (`/home/atur/Workspace/youtube`, owner's own): palette (navy, cream, tan, grey, ochre, warm/cool plates, yellow), double hand-wobbled ink border, halftone panels, pop/plate-slip motion, round-brush bursts. No Spider-Verse or Arcane character, logo, frame or grade is copied.
- All new geometry, paint helpers, timelines and code in this repository are original Blood. Reports for all three studies are kept in `reports/overkill/` (`overkill-research.md`, `sakuga-research.md`, `youtube-look-research.md`).

## 2. What changes

### 2.1 Baseline look

- **Light: Paper Machine** — warm studio paper ground, lifted cream plates, deep ink navy text/rules, ochre interaction accent, tan/ochre hardware, warm/cool misregistration only on hero objects.
- **Dark: Night Machine** — deep studio navy ground, navy plates, cream text, ochre interaction accent, warm lamp light, same hardware.
- No pure `#000000`/`#FFFFFF`. Every surface uses the role tokens in `core/ui/tokens.blood`.
- **Painted at rest:** every control is an ordinary object inked in deep navy (`INKLINE`, 1.5–2 dp, round joins), with a two-tone cel shade, a hard highlight band on body colours/hardware and one cheap ground shadow only where it helps (bounded, static canvas). Large cards never use gradients or blurred shadows (D-141).
- **The machine is inside:** the primary action tile, hub mark, agent orb, connection map/flow, switch, request card and status tiles carry Overkill-style mechanisms (hinges, gears, pistons, pearls, brass bolts, turbine, dial) drawn as small layered vector parts. **Ordinary at rest, machine on intent, packs away faster.** Only 1–2 hero machines per screen; lists, rows and transcripts stay flat and fast.
- **Print/kinetic accent:** bounded halftone dot panel (max one per screen, ≤25% area, never behind text), hard warm/cool plate offset (misregistration) on hero plates, round-brush bursts/speed marks on status arrivals, hand-inked double border on request and first-run cards. Static at rest. No grain loop, no boil on text, no effects behind data lists.

### 2.2 Tokens (core/ui/tokens.blood)

Roles: `ground`, `island`, `well`, `raised`, `ink`, `on_raised`, `quiet`, `line`, `accent`, `on_accent`, `accent_text` plus `inkline` (outline) and material/status constants.

| Role | Paper Machine (light) | Night Machine (dark) |
| --- | --- | --- |
| ground | `#F7EEE8` | `#070F2B` |
| island | `#FFF9F4` | `#0E1C47` |
| well | `#F0E4DB` | `#0A153A` |
| raised | `#EFE3D8` | `#14254F` |
| ink | `#07143A` | `#FCF6F0` |
| quiet | `#6B6273` | `#8F8AA5` |
| line | `#D8C9BF` | `#2A3A6B` |
| inkline | `#07143A` | `#050B22` |
| accent default | `#B97A22` | `#DFAE61` |

- Keep contrast gates: text 4.5:1, shapes 3:1. All pairs in `design_tests.blood` stay; the user accent is unchanged in behaviour (any colour, derivations, warnings never refusal).
- Material tokens: `GOLD` `#DFAE61`, `GOLD_LIGHT` `#F5DCA0`, `GOLD_SHADE` `#8A5A1E`, `CHROME` `#E6E9F4`, `CHROME_SHADE` `#9C93FF`, `STEEL` `#767A84`, `STEEL_LIGHT` `#D6D9E3`, `PEARL` `#F6EAEE`, `PLATE_WARM` `#D99A3C`, `PLATE_COOL` `#1B3C9A`, `SIGNAL_YELLOW` `#F2C200`.
- Body/enamel tokens: `BODY_COBALT` `#1A5CF2`, `BODY_ORANGE` `#E8590F`, `BODY_PINK` `#FF70B6`, `BODY_LIME` `#B6EE12`, `BODY_VIOLET` `#7A2CF0`, `BODY_RED` `#E01226`, `BODY_BUTTER` `#FFD23E`, `BODY_CREAM` `#FBE3C0`.
- Status tokens: `STATUS_GOOD` `#14C46A`, `STATUS_WARN` `#F2C200`, `STATUS_BAD` `#E01226`, `STATUS_INFO` `#1B3C9A`. States still show shape + word; colour is never the only sign.

### 2.3 Type (core/ui/type.blood)

Vazirmatn only (Persian + Latin; Marhey is not added to keep APK under P-9 and keep RTL uniform). New scale, heavier labels, tighter Latin display:

| Style | Size / line (sp) | Weight | Tracking |
| --- | --- | --- | --- |
| Figure | 52 / 56 | ExtraBold | -0.03 |
| Display | 34 / 40 | ExtraBold | -0.025 |
| Title | 22 / 28 | Bold | -0.015 |
| Heading | 18 / 25 | Bold | 0 |
| Body | 16 / 26 | Regular | 0 |
| Label | 15 / 22 | Bold | 0 |
| Note | 13 / 20 | Medium | 0 |
| Code | 14 / 22 | Regular | 0 |

No letter spacing in Persian; scales to 200%; rows wrap/stack as before.

### 2.4 Shape and surface

- Keep docking as OpenHub's identity, redrawn: islands are **inked plates** (fill island, 1.5 dp deep-navy border in both modes, radius 24) with a cut **socket** in the trailing bottom corner holding a riveted brass/enamel tile. Notch cuts follow the new ink border.
- Radii: island 24, tile 18, control 14, small 8, action capsule.
- `surface.flat/solid/outline/recess/island/rule/notch` keep their API; visuals change to plates, ink borders, recessed wells.
- `material.blood` (new) provides paint helpers (ink stroke styles, cel shade, highlight, brass/chrome/steel/pearl fills, ground shadow ellipse, halftone dots, round-brush burst, plate offset, gears/bolts/pearls/pistons on a bounded canvas).
- New plaque treatment for hero objects: double hand-wobbled ink border + 2 dp warm/cool plate offset drawn static on canvas, limited to at most one per screen.

### 2.5 Motion (core/ui/motion.blood)

Keep all existing moments and their reduced-motion floor (0.12 s, no movement). Add:

| Moment | Seconds | Bounce | Use |
| --- | --- | --- | --- |
| Machine | 0.72 | 0.22 | a machine unfolds on intent (open) |
| Pack | 0.44 | 0.0 | the machine packs away faster |
| Impact | 0.20 | 0.30 | pop / plate slip arrival |
| Detent | 0.11 | 0.0 | press / notch step |
| Orbit | 0.48 | 0.24 | agent orb state change |

No new loops: the one working loop remains; diagrams spin only while a source works. Everything static at rest (P-7). Reduced motion snaps and omits pop/offset/smear/loop.

### 2.6 Components

Every component keeps its public API and semantics; visuals change:

- `action`: capsule painted buttons (accent fill + ink border + deep on_accent; raised/line/quiet variants); disabled is an empty well seat; pressed dims and marks; `docking` tile is the riveted enamel/brass tile that seats with the dock spring; ready causes an Impact pop.
- `toggle`: machined slot + knob (ink border, hard highlight, detent ticks canvas), keeps stretch/drag physics.
- `field`: recessed well with ink hairline, accent focus line, crisp code; same editing/TalkBack.
- `chip`, `row`, `notice`, `sheet`, `confirm`, `composer`, `seek`, `dock`: painted surfaces, selected row gets accent tint + leading ink bar, sheet gets deep navy scrim and handle, no gradients/large shadows.
- `island` / `notch_island`: inked plates + cut socket; keep layout and dock API.
- `state_ring` / `meter` / `bars` / `tile`: ink gauge rings, shape+word states, painted tile.
- `hub_mark`, `harness_mark`, `mark_glyph`, `mark_art`: new palette; mark geometry stays (D-126); tile in accent, ink/cream states.
- `character`: palette updates, default persona ochre/tan/cream ready set; geometry/states unchanged.
- `donut`: studio palette slices (ink/tan/ochre/cool/cream) with the same 3D geometry and tests.
- **New `agent_orb`**: pearl orb in a gold ring; distinct shapes/machines for quiet/working/needs/done/failed (gear ring + orbiting pearls, burst + alert, green ring + sparkle + tick, broken ring + slash); one working loop only; used at most once per screen in Session beside the state.
- **New `connection_map` / `connection_flow`**: hub/system connection visibility built from existing state (no schema change): phone → sources/harnesses with live/working/needs states, mechanical rail/plugs/gears canvas, honest states. Shown on Hub (sources exist) and Connect shows the staged flow Address → Sign in → Connected.
- **Composer main tile = send orb** (Sakuga Beam-Launch Composer × Overkill button): round painted accent seat with ink edge, inner rim, warm flare and hot-pink sparks while there is something to send; quiet empty seat otherwise. State and clearing at press, no delayed clear, no loop; total 56 dp.
- **Painted impact vocabulary** (bounded): 2-frame-style burst/offset on arrival, held frames, speed ticks, cel smoke curls and ghost echoes only on hero controls/state changes (≤180 ms change beats), never per-row/per-keystroke; SFX is visual marks only, no katakana, no text over data.
- `request_card`/`approval`/`question`: hero printed card with hand-wobbled ink border + plate offset + corner burst; still decision-first and calm in motion.

### 2.7 Screens

All screens inherit the new system. Targeted work:
- **Hub**: header with wordmark/rule, connection map plate above sessions/sources when sources exist, first-run poster panel (halftone + hub mark + ink border + CTA), stronger requests/summary.
- **Connect**: connection flow machine strip showing the current step; printed field/action; honest states unchanged.
- **Session**: agent orb in the header/status area; painted composer/fields/cards; transcript stays fast/flat (no per-row machinery).
- **Start / Source / Settings / rest**: new surfaces/controls; hub/source pages show connection identity plate; everything else re-skinned through components. Light/dark, en/fa, RTL, 200% checked.

### 2.8 Non-goals and limits

- No schema or adapter change (#190 stays on hold).
- No JS, WebView, React, images copied from Overkill/studio, no sound pack, no new fonts.
- No large gradients, blurred shadows, per-row halftone/grain, second loop, or per-frame allocations.
- Existing performance budgets and test gates unchanged. Phone QA is needed before claiming M0/perf acceptance.

## 3. Work order and verification

1. Foundation: tokens/type/motion/material/system surfaces + design tests.
2. Components: all 42 restyled + agent_orb + connection components; component tests updated for new design only where expected values changed.
3. Screens: hub/connect/session targeted; all screens compile and inherit.
4. Tests: `tools/check fast` (guards, Java, Blood, component frames, app frames, SQL) and full `tools/check` (debug/sample/release builds + APK inspection + size ≤6 MB).
5. Review: independent subagent reviews (visual/spec, engineering/perf, UI/RTL/a11y, model/Hub honesty) and fixes.
6. Phone QA via Agent Phone on the reference phone: fresh release install, dark/light, Hub connection map, Connect step machine, Session orb/transcript, first-run; screenshots in `reports/overkill-ui/phone/`; idle frame check where practical; thermal caveat noted.
7. No merge to main; report branch diff/evidence to owner.
