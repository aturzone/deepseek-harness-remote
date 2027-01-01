# Design

How OpenHub looks and moves on branch `team/overkill-ui` (D-151). Direction: **INK & IRON** — *painted machines, printed loud, launched like anime.* Every primary screen is a comic cover whose hero is a real machine; the controls underneath are its dashboard.

References studied (full reports in `reports/overkill/`): **Overkill UI** (Justin Finkelman, MIT) for the object and machine; **Sakuga VFX** (Justin Finkelman, MIT, pointed to by the owner) for the four-beat event, send-orb composer, agent status, impact star, ghosts, cel puffs and 3D debris; the owner's **aturzone studio** (Arcane × Spider-Verse) for navy/cream/tan/ochre, wobbly double ink frame, Ben-Day halftone, misregistration and round-brush marks; and OpenHub's own 3D cast — the Dock, the Ring (donut) and the Eyes (character). No code, image, font, SFX path or third-party character is copied. All art is original Blood.

## 1. Principles

1. **The decision first.** What needs a person is the first and largest thing; a hero machine never competes with a request.
2. **Ordinary at rest, machine on intent.** A control is plain and readable at rest; on use its machine does the control's own job (a bolt becomes a tick, a turbine sends, a gear reports work), then packs away faster. State changes at press; motion is decoration after it.
3. **Cover Law.** Every primary screen opens with an **opposite-value Cover Panel** (paper `#FFF3DC` in dark mode; navy `#0A1E54` in light) with a double wobbly ink frame (2.5 dp outer, 1.25 dp inner, 5 dp gap), a visible halftone zone, 2.5–3 dp misregistration plates and one large painted 3D machine hero. One box + one canvas.
4. **Paper Sticker Law.** 3D art never sits navy-on-navy. On a night plate it carries a 3 dp cream (`#FFF3DC`) rim outside a 1.5 dp night ink line, or sits on a paper sticker. `inkline` is never used as a border against `island` on dark.
5. **Paint with planes, not lines.** Every hero object has five values: ink silhouette/seams, a bounded hue-shifted shade plane, the body fill, a hard light plane, and a specular + cool bounce. Perspective primitives (beveled block, pipe/cylinder, ring/gear, pearl/orb, chrome band, projected cube) and bounded Gouraud triangles (`Ctx.tri`, ≤ 32 tris per canvas, only for ≤ 64 dp hardware) give the 3D read. No gradients or blur on large surfaces.
6. **Print must be visible at 1×.** Halftone pitch 5 dp, 45° grid, dot radii 0.9/1.35/1.85 dp in three zones, alpha 32–60% on cover panels (20–30% elsewhere); max 70 dots/canvas and never behind body text or data. Misregistration plates are 2.5–3 dp solid offset shapes behind a silhouette or frame, never on text or small icons.
7. **Shape and word before colour.** Every state has a shape and a word; colour reinforces and is never the only sign. The user's accent remains theirs (any colour, both modes, contrast warnings never refusals).
8. **True or absent.** No invented numbers, empty dashboard tiles or feature teasers. Hub connection views use the sources, sessions and states the app really knows.

## 2. Palette

All colours and sizes live in `core/ui/tokens.blood`; type in `type.blood`; timings in `motion.blood` (I-11).

### 2.1 Studio spine and loud inks

| Token | Hex | Use |
| --- | --- | --- |
| `NAVY` / light `ink` | `#0A1E54` | Studio navy ink, light Cover Panel, text on cream |
| `DEEP` | `#070F2B` | Night ground |
| `DUSK` | `#24366B` | Second night plane, quiet pattern |
| `PAPER` / dark `panel` | `#FFF3DC` | Print paper, dark Cover Panel, stickers |
| `TAN` | `#B39A84` | Secondary line, quiet shapes on navy |
| `GREY` | `#CFC7C8` | Quiet line, secondary ink on cream |
| `OCHRE` | `#DFAE61` | Dark default accent, warm key, brass light |
| `PLATE_WARM` / `PLATE_COOL` | `#D99A3C` / `#1B3C9A` | Misregistration plates |
| `INK_MAGENTA` | `#FF2D88` | Ignition, needs-you bursts, pink sparks (≤ 10%) |
| `ELECTRIC_CYAN` | `#18C6F2` | Cool rim light, live pipes, beam core, arcs |
| `COBALT` | `#1A5CF2` | Machine enamel, cool shadow, links |
| `ORANGE_HOT` | `#F26A1B` | Hot enamel, flame, work warnings |
| `LIME` | `#B6EE12` | Done spark, tiny loud extras |
| `SIGNAL_YELLOW_BRIGHT` | `#FFD21A` | Star bursts, glints (≤ 5%, never text on paper) |

Colour script: 60% studio spine, 30% machine material, 10% loud inks; on lists and forms loud inks drop below 3%.

### 2.2 Role palette

| Role | Paper Studio (light) | Night Workshop (dark) |
| --- | --- | --- |
| `ground` | `#EFE1D2` | `#070F2B` |
| `island` | `#FFF8EC` | `#0E1C47` |
| `well` | `#E7D5C3` | `#081233` |
| `raised` | `#F7E8D8` | `#17295C` |
| `line` | `#CDB8A4` | `#33457E` |
| `inkline` | `#0A1E54` | `#030817` |
| `ink` / `on_raised` | `#0A1E54` | `#FCF6F0` |
| `quiet` | `#5A5466` | `#A9A7C2` |
| `panel` | `#0A1E54` | `#FFF3DC` |
| `on_panel` | `#FFF3DC` | `#0A1E54` |
| `accent` default | `#B97A22` | `#DFAE61` |
| `on_accent` derived | `#070F2B` | `#070F2B` |
| `accent_text` derived | `#795834` | `#DFAE61` |

Contrast (WCAG): `ink` on `ground` 12.34 / 17.60; `quiet` on `raised` 6.04 / 5.96; `accent` on `island` 3.39 / 8.12; `on_accent` on `accent` 5.28 / 9.32; `on_panel` on `panel` 14.40 both. `line` stays visible (>1.15:1) and below half of `quiet`'s contrast. No pure black or white. Text ≥ 4.5:1; shapes ≥ 3.0:1, carried by ≥ 2 dp ink outlines where the fill alone is low-contrast. User accent behaviour is unchanged (D-30/31, I-16): any sRGB, live, kept, derived, warnings never refusals.

### 2.3 Material ramps

Shade is hue-shifted, never mixed toward black. `RAMP_*` tokens in `tokens.blood`: gold `#8A5A1E / #DFAE61 / #F5DCA0 / #FFFDF4` + hot `#FFB02E`; chrome `#3A3F5C / #C9CDE0 / #F2F3FA / #FFFDF4` + violet bounce `#8E88F0`; steel `#4E5468 / #9EA3B4 / #D6D9E3 / #F4F6FB`; pearl `#B593C8 / #F6EAEE / #FFE3EC / #FFFDF4` + pink `#FFD1DC` + cyan `#7FB7FF`; orange `#8A2A0C / #E8590F / #FF9A4D / #FFF1D6`; cobalt `#0A2A8C / #1A5CF2 / #7FB0FF / #F4FAFF`; magenta `#A3124F / #FF2D88 / #FFA6CF / #FFF6FA`; lime `#5C8A0C / #B6EE12 / #E4FF8A / #FFFFE8`; yellow `#B07C0A / #FFD21A / #FFF0A6 / #FFFDF4`; violet `#2C1170 / #5A2BD8 / #9C85FF`; cream leather `#B58F5E / #F2D9B4 / #FFF0D8 / #FFFDF4`. Key light from upper-left, cool bounce/rim from lower-right.

## 3. Type

Vazirmatn only (no second font: RTL uniform, APK ≤ 6 MB). `core/ui/type.blood`:

| Style | Size / line (sp) | Weight | Tracking | Use |
| --- | --- | --- | --- | --- |
| Figure | 52 / 56 | ExtraBold | -0.03 | One main number |
| Display | 34 / 40 (poster 38–44) | ExtraBold | -0.025 | First-run/needs headline, poster |
| Title | 22 / 28 | Bold | -0.015 | Page bar |
| Heading | 18 / 25 | Bold | 0 | Plate subject |
| Body | 16 / 26 | Regular | 0 | Transcript, forms |
| Label | 15 / 22 | Bold | 0 | Buttons, rows |
| Note | 13 / 20 | Medium | 0 | Time, caption |
| Code | 14 / 22 | Regular | 0 | Commands, paths |

Poster headlines may have a 3 dp ochre rule and layered ink shadow/two-tone treatment; static poster headline may tilt ±1.5° (mirrored in RTL). Functional text is never tilted, outlined or placed over art. No letter spacing in Persian; 200% reflows; digits follow app language in UI and stay as received in code.

## 4. Shape, cover and printing

- **Cover Panel:** opposite-value panel with 6 dp gutter inset, double wobbly ink frame, one halftone corner, one plate ghost corner, 3-stroke flat ground ellipse; hero machine ≥ 160 dp tall / ≥ 40% of panel.
- **Islands:** squircle radius 24, 1.5–2 dp edge (`line` dark / `inkline` light), flat fill; **hero request/first-run plate** 2 dp ink edge + plate offset/burst corner. **Socket/dock** trailing bottom corner stays; tile is a riveted 3D enamel/brass tile (56–64 dp) with bevel, shade, light, bolts, glint.
- **Radii:** island 24, tile 18, control 14, small 8; action buttons capsule; icon squares 14.
- **Flat list/field/transcript rows:** no halftone, misregistration, wobble or canvas per row; only ink-edged wells, two-tone fills, painted 40 dp icon-wells and 3 dp selected leading bar.
- **Ground:** one opaque triangle (`ground`), no texture or gradient.
- **Print specs:** ink 2.5 dp hero / 2.0 dp control / 1.25 dp seams, round caps; wobble ±0.6 dp deterministic on hero silhouettes/frames only; halftone 5 dp pitch with 0.9/1.35/1.85 dp dots at 32–60% (max 70 dots/canvas, never over text/data); plates 2.5–3 dp solid offset; plate slip +6 dp for 33 ms on impact only (≤ 3/screen).

## 5. Motion and FX

Springs only (`motion.blood`); reduced motion → 0.12 s, no movement, no bounce, no orbit/spin/burst/offset; state and words stay.

- **Four beats:** press state change at 0 ms (≤ 90 ms press visual), hit (invert 90 ms or plate slip 33 ms or star pop), follow-through (wedges, cel debris cubes at 16 fps, puff, ghost echo ≤ 260 ms), settle (spring ≤ 480 ms total). State never waits for art; a second press is processed immediately.
- **Moments:** existing Press/Change/Open/Dock/Sheet/Figure/Enter/Lift/Drop/Rise/Sink/Tilt/Pose/Gaze/Blink/Morph/Liquid/Swell/Fan/Seek/Yield/Lean plus Machine 0.72/b0.22, Pack 0.44/0, Impact 0.28/b0.30, Detent 0.11/0, Orbit 0.48/b0.24; Launch/Burst/Slip for the send rocket and impacts.
- **Idle:** 0 frames in 10 s (P-7). Every rest canvas is `canvas_static`; no ambient motion, grain, shimmer or loop. **One working loop only**, only while work is live (the working mark/turbine; offscreen/background off; reduced motion static).
- **Hero effects:** send orb squashes 1.2×0.7 at press, fires a local beam cone + 4-point star + wedges + 2–3 cel cubes + puffs ≤ 480 ms, orb returns with smoke curl; text clears immediately; message row appears at press. Agent orb state changes pop with a state mark (burst/alert, green ring+tick+star, broken ring+slash). First-run and Hub idle screens never move.
- **No kitsch:** no katakana/SFX lettering, no copied characters/frames, no gradients/blur/glass/soft shadows, no per-row/per-key effects, no fake gauges, no delay of state or labels behind effects.

## 6. Components

- **Action:** capsule buttons with 3D extrusion/bevel, 2 dp ink edge, hard bottom shade, upper light band, glint; accent ochre/user accent + hardware; disabled is a calm empty well seat; `docking` tile is the riveted 3D enamel/brass tile (bevel, shade, light, 2+ bolts, glint, inner rim) that seats with the dock spring.
- **Toggle:** 3D machined slot (bevel, detent ticks) + glossy shaded knob; exact liquid drag/stretch physics.
- **Field:** 3D recessed well (2 dp ink edge, inner bevel, accent focus line); editing/TalkBack unchanged.
- **Chip/segments/switcher:** ink-edged 3D comic/console pills; selected accent fill/on_accent; sliding seat unchanged.
- **Agent orb:** 76 dp hero (40–56 in lists/headers): pearl sphere with 5 values + gold/chrome gear ring, bolts/glint; Quiet/Working/Needs/Done/Failed shape+colour machines; static at rest, state pop; no extra drift on Session (the session figure is the page motion).
- **Composer send orb:** 56 dp painted orb/rocket (gold ring, enamel body, arrow/nose, static ignition flare when ready); rocket launch overlay on send; quiet seat when empty; disabled/TalkBack identical.
- **Connection map / flow:** Hub connection machine from real sources (phone block → turbine/gauge → pipes → sockets with marks/words), Connect three-station Coupler Machine (Address → Sign in → Connected) with reached/current/future stations; honest states; decorative canvas + real text rows carry taps.
- **Donut:** same geometry/lift physics; slice tops/walls painted with hue-shifted shade, ink seams, visible step contrast; one hero colour accent.
- **Character:** same body/eyes/states; default ochre; optional shade crescent + rim on cover art only.
- **Sheets/dialogs:** deep navy scrim, hero plate with ink frame, grip; focus/Escape/Back unchanged.
- **Request cards:** hero plate with 2 dp ink frame, warm plate offset/corner burst, strongest form = needs you.

## 7. Hub system and connection

D-150 defines Hub → HarnessBinding → Agent → Session; #190 migration stays on hold, so this branch invents no Hub object. It makes the existing system visible: the **Connections** plate on Hub (phone → sources with states, harness marks and state words, up to 3 shown + more) and the **Connection flow** strip on Connect (Address → Sign in → Connected). When #190 lands, the same plates read a Hub and its bindings.

## 8. Persian, RTL and accessibility

Mirror socket corner, dock order, back arrow, graph flow, leading bars, wedges and panel order; code/paths/URLs stay LTR isolated; paragraph direction follows first strong char; digits follow app language in UI, stay as received in code. No letter spacing in Persian. Every canvas is decorative or labelled; every state/word/action keeps native text, roles, live regions, focus rings (2 dp + gap), 48/56 dp targets, contrast ≥ 4.5/3.0, and 200% reflow.

## 9. Performance and verification

P-1..P-13 unchanged. Budgets: hero cover ≤ 210 strokes / 64 tris, machine ≤ 200/72, orb ≤ 80/24, tile ≤ 40/12, sent orb overlay ≤ 40 strokes/18 tris; one canvas node per hero; zero dropped strokes/tris (`Ctx.dropped() == 0`); zero canvas in rows/lists; node caps; idle 0 frames; one loop only while working; no layout or allocation per frame. `tools/check` (guards, Java, Blood, component/app frames, SQL, builds, APK inspection) and phone QA (dark/light, En/Fa, 100/200%, RTL, reduced motion) are the evidence; image goldens remain unavailable on host.
