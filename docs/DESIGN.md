# Design

How OpenHub looks and moves on branch `team/overkill-ui` (D-151). Direction: **Living Machine** — painted, inked objects at rest, with far too much machine inside on intent, packing away faster, coloured and printed with the owner's studio palette and motion language. Values below start the token files; the owner confirms them on a phone. The plan and references are in [plans/OVERKILL-UI.md](plans/OVERKILL-UI.md).

## 1. Principles

1. **The decision first.** What needs a person is the first and largest thing. A hero plate never competes with a request.
2. **Ordinary at rest, machine on intent.** Every control at rest is an ordinary, legible painted object: flat fill, ink edge, two-tone shade, hard highlight, one small hardware detail. The machine (gear, hinge, piston, pearl chain, turbine, orb) appears only on deliberate use or a state change, does the control's own job, and packs away faster. No idle machinery.
3. **One subject, one plate.** Docking is still the signature: a plate with a cut socket in the trailing bottom corner holds its one main action as a riveted tile. Corners are squircles and nest concentrically.
4. **Printed, not filtered.** Colour comes from the studio palette: warm paper and deep navy ink in light; deep navy night and cream ink in dark; one ochre interaction accent that the user may replace. Print marks (halftone, plate offset, burst, double ink border) are bounded hero events, never a full-screen texture or filter.
5. **Shape and word before colour.** A state is a shape and a word; colour reinforces it and is never the only sign. The user's accent is theirs: any colour, both modes, with contrast warnings and never a refusal.
6. **True or absent.** No invented number, empty dashboard tile or feature teaser. Connection views are derived from the sources, sessions and states the app really knows.

## 2. Sources and ownership

- **Overkill UI** (Justin Finkelman, MIT, `finktheartist/overkill-ui`, commit `44a58a4`): design rules and proportions were studied; no code, shaders, images or sounds are copied. Its sounds are not MIT and are not used.
- **Sakuga VFX** (Justin Finkelman, MIT, `finktheartist/sakuga-vfx`, commit `32ff1ac`, <https://sakuga-vfx.vercel.app/gallery/>): the send-orb composer, five-state agent orb, impact star/plate flash, ghost echoes and cel puff vocabulary were studied. No code, SVG paths, katakana SFX or trade dress is copied. Its never-idle loop, delayed state and per-row effects are rejected.
- **aturzone studio** (the owner's own `/home/atur/Workspace/youtube`): navy/cream/tan/ochre palette, warm/cool plates, double hand-wobbled ink border, halftone fields, pop/slip timing and round-brush marks. No third-party character, logo, frame or grade is copied.
- All geometry, paint helpers, timelines and code in this repository are original Blood. Studies are in `reports/overkill/`.

## 3. Tokens

`core/ui/tokens.blood` holds every colour, size and radius; `type.blood` the faces; `motion.blood` timings. Components use roles, never values (I-11).

### 3.1 Role palette

| Role | Paper Machine (light) | Night Machine (dark) | Use |
| --- | --- | --- | --- |
| `ground` | `#F7EEE8` | `#070F2B` | Screen paper / night |
| `island` | `#FFF9F4` | `#0E1C47` | Painted plate |
| `well` | `#F0E4DB` | `#0A153A` | Field, code, recessed tile |
| `raised` | `#EFE3D8` | `#14254F` | Own message, paired action, seat |
| `line` | `#D8C9BF` | `#2A3A6B` | Hairline, rule, quiet edge |
| `inkline` | `#07143A` | `#050B22` | The deep ink of painted hardware and letters; plates on the night use `line` as their edge |
| `ink` | `#07143A` | `#FCF6F0` | Text and strongest sign |
| `on_raised` | `#07143A` | `#FCF6F0` | Text on raised |
| `quiet` | `#6B6273` | `#8F8AA5` | Secondary text |
| `accent` | `#B97A22` (default) | `#DFAE61` (default) | The user's colour; ochre by default |
| `on_accent` | derived (`#070F2B` by default) | derived (`#070F2B` by default) | Content on accent |
| `accent_text` | derived (`#895F28` by default) | derived (`#DFAE61` by default) | Links and accent words, contrast-safe |

No pure black or white exists in the palette. Text needs 4.5:1 and shapes 3.0:1; `design_tests.blood` computes every pair and samples the whole sRGB range for user accents. Contrast of the default palette (light / dark): `ink` on `ground` 15.68 / 17.60; `quiet` on `raised` 4.60 / 4.51; `accent` on `island` 3.43 / 8.12; `on_accent` on `accent` 5.28 / 9.32. `line` stays above 1.15:1 and below half the contrast of `quiet` on every surface.

### 3.2 Painted materials

Fixed material tokens in `tokens.blood`: `GOLD #DFAE61`, `GOLD_LIGHT #F5DCA0`, `GOLD_SHADE #8A5A1E`, `CHROME #E6E9F4`, `CHROME_SHADE #9C93FF`, `STEEL #767A84`, `STEEL_LIGHT #D6D9E3`, `PEARL_INK #F6EAEE`, `PLATE_WARM #D99A3C`, `PLATE_COOL #1B3C9A`, `SIGNAL_YELLOW #F2C200`; bodies `BODY_COBALT #1A5CF2`, `BODY_ORANGE #E8590F`, `BODY_PINK #FF70B6`, `BODY_LIME #B6EE12`, `BODY_VIOLET #7A2CF0`, `BODY_RED #E01226`, `BODY_BUTTER #FFD23E`, `BODY_CREAM #FBE3C0`; status `STATUS_GOOD #14C46A`, `STATUS_WARN #F2C200`, `STATUS_BAD #E01226`, `STATUS_INFO #1B3C9A`. `SCRIM #070F2B`.

- **Ink edge:** 1.5 dp (`INK_W`) around painted objects; 2.0 dp (`INK_W_HEAVY`) for hero plates, the first-run poster and a failed tile. Never on text.
- **Two-tone shade:** `material.paint_of` makes a fill's cel shadow by mixing toward `inkline` (30% light / 40% dark) and its hard light by mixing toward `PEARL_INK` (40%). Highlights are hard shapes, not gradients.
- **Hardware:** bolts (`BOLT 2`), gear teeth (`GEAR_TEETH 8`), pearls (`PEARL 3.4`), piston rods (`ROD 3`), a ground shadow of three flat round strokes (`FOOT_SHARE 0.18`) — no blur, no per-frame cost.
- **Print:** bounded halftone field at 6 dp pitch, 1.3 dp dots, 16% ink, capped in strokes; warm/cool plate offset 2 dp; double ink border `PLATE_GAP 4`; round-brush burst 12 dp, 2 dp, 5 rays.

### 3.3 User's colour and mode

Settings → Look → Colour is unchanged in behaviour (D-30, D-31, I-16): any sRGB hex or HSV sliders, live in the next frame, stored on release, separate reset per mode, derived `on_accent` and contrast-safe `accent_text`, warnings for faint/unreadable accents and never a refusal. Mode Dark/Light/System works as before; dark is the first-install default. Launch window stays dark navy.

## 4. Type

Vazirmatn only for Persian and Latin (no second display font: keeps RTL uniform and APK under P-9). Scale in `core/ui/type.blood`:

| Style | Size / line (sp) | Weight | Tracking | Use |
| --- | --- | --- | --- | --- |
| Figure | 52 / 56 | ExtraBold | -0.03 | One main number |
| Display | 34 / 40 | ExtraBold | -0.025 | First-run, needs-you headline |
| Title | 22 / 28 | Bold | -0.015 | Page name in the bar |
| Heading | 18 / 25 | Bold | 0 | Plate subject |
| Body | 16 / 26 | Regular | 0 | Transcript, forms |
| Label | 15 / 22 | Bold | 0 | Buttons, rows, labels |
| Note | 13 / 20 | Medium | 0 | Time, unit, caption |
| Code | 14 / 22 | Regular | 0 | Commands, paths, code |

No letter spacing in Persian. Sizes follow Android font scale to 200%; rows wrap and pairs stack at large sizes; nothing important is cut.

## 5. Shape, surface and docking

- **Plate (`surface.island`):** a squircle (radius 24 light/dark) filled with `island` and edged 1.5 dp: deep `inkline` on paper, the lighter `line` on the night so the plate reads. **Recess (`surface.recess`):** `well` fill and a 1 dp edge. **Hero plate (`notch_island.hero_shell`):** 2 dp ink edge for requests and first run.
- **Socket:** the trailing bottom corner is cut and framed in `inkline`; the cut holds the riveted action tile (accent fill, ink edge, inner rim, two bolts). At most one notch per plate; it mirrors in RTL.
- **Radii:** island 24, tile 18, control 14, small 8; action buttons are capsules (radius = height / 2); icon squares 14; docked tile 18.
- **Ground:** one opaque triangle from `ground` (D-127), no background texture or gradient.
- **No large-card shadows or gradients** (D-141); painted hardware detail lives in bounded static canvases inside small components. A screen has at most one halftone panel and one hero print frame.

## 6. Motion

`core/ui/motion.blood` uses springs only; every moment reduces to 0.12 s, no movement, no bounce under reduced motion. Existing moments stay as floor; added (D-151):

| Moment | Seconds | Bounce | Use |
| --- | --- | --- | --- |
| Machine | 0.72 | 0.22 | A machine unfolding (open) |
| Pack | 0.44 | 0.0 | Packing away, faster |
| Impact | 0.28 | 0.30 | Pop/plate at an arrival |
| Detent | 0.11 | 0.0 | Press / notch step |
| Orbit | 0.48 | 0.24 | Agent orb state change |

- **At press, not at the end.** State changes immediately; animation decorates and never blocks or delays input, text or clearing the composer.
- **One working loop only.** The Hub mark (and the existing working mark in a title bar) is the only continuous loop; the agent orb and connection map are static at rest even while working, so a working screen still has one loop and idle screens ask for zero frames (P-7).
- **Held frames and pops:** state changes use spring pops; no idle sway, no random re-seeding, no grain animation, no text boiling. Canvas effects are static at rest (`canvas_static`) and become time-driven only for the working loop.
- **Placement:** new parts enter with `Moment.Enter`/`Impact`; controls of a step are staged 50 ms apart as before (`motion.staged`); machine poses use `motion.stage/out/in/io/back/jolt`.
- **Reduced motion:** snaps to end state at once (≤120 ms), no orbit spin, no burst pop, no slide smear; shape, word and colour state remain.

## 7. States

| State | Shape | Word | Painted layer |
| --- | --- | --- | --- |
| Quiet | Empty seat / thin ring | `quiet` | Flat well, hairline edge, no accent |
| Live / working | Moving tile or gear; gauge ring | `ink` or accent word | Accent line/ring; one loop for work on the page |
| Done | Seat with tick; green ring + sparkle | `ink` | One arrival pop, then still |
| Needs you | Filled ink tile with alert; hero plate 2 dp | Bold word or filled pill | Ochre/cream hero, static burst on the orb/socket |
| Failed | Broken ring, outline with cross | Bold outlined pill | Heavy ink edge, slash/broken pipe, no red-only |
| Queued / new reply | Tile waiting / glance | `quiet`/`ink` | Flat, no loop |
| Disabled | Empty seat (`well`, hairline) | `quiet` | Artwork stays shut at rest; never a faded filled button |

## 8. Components

- **Action:** painted capsule buttons (`Accent` ochre fill + `on_accent`; `Raised` raised fill; `Line` ink outline; `Quiet`/`Plain` bare); disabled is an empty well seat; pressed deepens and dims; `docking` is the riveted tile with an inner rim and two brass bolts.
- **Toggle:** machined slot with ink edge, accent flood when on, bordered knob; keeps liquid drag/stretch physics (D-122).
- **Field:** recessed well with 1.5 dp ink edge, accent focus border, crisp code (LTR); editing/TalkBack unchanged.
- **Chip / segments / switcher:** ink-edged pills; selected fill `accent` with `on_accent`; sliding seat unchanged.
- **Row / list:** flat, selected row gets an accent tint; rows never carry machines.
- **Agent orb (`agent_orb`):** pearl in a brass ring; Quiet (gold ring, shut eye), Working (gear ring, two orbiting pearls), Needs (ochre ring, burst, alert mark), Done (green ring, tick, sparkle), Failed (broken ring, slash). One per Session header; no loop (the session figure moves via the app beat).
- **Connection map (`connection_map`):** Hub connection visibility from real sources: phone node + static gear header, then up to three inked pipes to sockets with harness mark, name and state word/signal; honest live/needs/failed/quiet sockets. No schema dependency; no drifting. A count of remaining sources is shown with `connections_more`.
- **Connection flow (`connection_flow`):** three painted stages Address → Sign in → Connected on Connect; done stages are filled with a tick, the current one has a warm burst, future ones are outlines. Static even while busy.
- **Composer send orb:** round accent seat with ink edge and inner rim; a warm flare and hot-pink sparks appear while there is text to send; empty is a quiet well seat. Disabled state and TalkBack label are identical to the old main tile; 56 dp target.
- **Sheet / dialog:** deep navy scrim (`SCRIM`, 56%), island plate, ink-trimmed grip bar; focus/Escape/Back unchanged.
- **First-run poster:** one bounded printed panel (halftone corners, warm plate offset, double ink frame, round-brush burst, ground shadow) around the Hub mark; static.
- **Request cards:** hero plate (2 dp ink edge); content and decision gating unchanged.
- **Character, donut, hub/harness marks, gauges, meter, bars, notices, code/terminal/diff wells:** geometry and behaviour stay; palette, ink edges and material tokens are new. Donut slices use six inked tones from the palette with a visible step and a deeper wall.
- **Accessibility:** all labels, values, roles, headings, live regions, focus rings and 48/56 dp targets remain; decorative canvases are marked decorative; every state keeps a word and shape.

## 9. Hub system and connection

D-150 defines Hub → HarnessBinding → Agent → Session. The storage migration (#190) is on hold, so this branch does not invent a Hub object. It makes the existing connection visible in the new design: the **Connections** plate on Hub (phone → sources with states, harness marks and words) and the **Connection flow** strip on Connect (Address → Sign in → Connected). When #190 lands, the same plates read a Hub and its bindings.

## 10. Persian and RTL

Everything mirrors: socket corner, dock order, back arrow, graph flow, row leading bars and speed marks. Code, paths, commands, URLs and numbers inside them stay LTR isolated; paragraph direction follows its first strong character; digits follow the app language in interface text and stay as received in code/commands. No letter spacing in Persian.

## 11. Performance and verification

Budgets are unchanged (P-1..P-13). The painted look is built to stay inside them: no gradients/shadows on large surfaces, bounded canvases (≤256 strokes, ≤128 triangles), static `canvas_static` at rest, no per-frame allocations, no idle loop, no layout animation, no extra boxes on dense lists. `tools/check` (guards, Java, Blood, component/app frames, SQL, builds, APK inspection) and phone QA on the reference device are the evidence; image goldens remain unavailable on the host.
