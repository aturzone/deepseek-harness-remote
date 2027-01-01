# 3D painted machine art (`machine_art`, `hero_machine`, `splash_panel`)

Team `overkill-art` (branch `team/overkill-art`). Implements the **INK & IRON** 3D paint layer of
`reports/overkill/direction-critique.md` §3–§5 in original Blood: layered filled planes (`Ctx.tri` flat and
Gouraud) plus hard round strokes for ink, glints and print marks. No copied code, SVG or image assets; nothing here
adds a font, an asset or a runtime dependency.

| File | What it is |
| --- | --- |
| `core/ui/system/machine_art.blood` | Painted 3D drawing library for `ui.canvas.Ctx`: ramps, five-value primitives, print layer, projected cube, 3D blocks. |
| `core/ui/components/hero_machine.blood` | Showpiece Hub engine / Dock machine composition on two bounded static canvases (`plate` + `engine`). |
| `core/ui/components/splash_panel.blood` | Full-bleed comic splash background for first-run, Connect and empty states: one bounded static canvas. |
| `core/test/ui/art3d_tests.blood` | Budget, determinism, RTL, working-tint, zero-drift and splash-centre tests. |
| `core/ui/tokens.blood` | New constants appended at the end only (listed below); existing tokens untouched. |

## 1. The canvas rule that shapes every function

Inside one canvas node, Blood emits **all triangles below all strokes** (triangles are rank 1, strokes rank 3;
shared bands keep that order). Declaration order only holds *within* the triangles and *within* the strokes.

- A background field must therefore be **triangles** (or another canvas / node beneath), never a fill stroke in the
  same canvas as painted triangles: a stroke plate would cover every triangle.
- Paint order inside `machine_art` primitives is: triangles first (backing disc, Gouraud fan, blades, flat planes),
  then strokes (rim, ink outline, light arcs, glints, bolts).
- Across canvases declaration order wins with band promotion, so `plate` (cover) sits below `engine` (machine), and
  a later canvas' triangles sit above an earlier canvas' strokes when they overlap.
- `Ctx` limits stay at 256 strokes / 128 triangles. The art-bible budgets are tighter and enforced by tests:
  cover / splash ≤ 210 strokes and ≤ 64 triangles; machine ≤ 200 strokes and ≤ 72 triangles; `dropped == 0`.

## 2. Tokens appended to `core/ui/tokens.blood`

All are new constants at the end of the file; no existing constant changed.

**Studio spine / ink:** `STUDIO_NAVY` `#0A1E54`, `STUDIO_DEEP` `#070F2B`, `STUDIO_DUSK` `#24366B`,
`STUDIO_CREAM` `#F9F0EE`, `PRINT_PAPER` `#FFF3DC`, `STUDIO_TAN` `#B39A84`, `STUDIO_GREY` `#CFC7C8`,
`STUDIO_OCHRE` `#DFAE61`, `INK_PLUM` `#140A24`, `INK_NIGHT` `#030817`.

**Six loud inks:** `IRON_MAGENTA` `#FF2D88`, `IRON_CYAN` `#18C6F2`, `IRON_COBALT` `#1A5CF2`,
`IRON_ORANGE` `#F26A1B`, `IRON_LIME` `#B6EE12`, `IRON_YELLOW` `#FFD21A`.

**Hue-shifted ramps** (`shadow / base / light / spec / bounce`, never mixed toward black):
`GOLD_SPEC`, `GOLD_BOUNCE`, `CHROME_SHADOW`, `CHROME_BASE`, `CHROME_LIGHT`, `CHROME_SPEC`, `CHROME_BOUNCE`,
`STEEL_SHADOW`, `STEEL_BASE`, `STEEL_GLINT`, `STEEL_SPEC`, `PEARL_SHADOW`, `PEARL_LIGHT`, `PEARL_SPEC`,
`PEARL_PINK_BOUNCE`, `PEARL_CYAN_BOUNCE`, `ENAMEL_ORANGE_SHADOW`, `ENAMEL_ORANGE_LIGHT`, `ENAMEL_COBALT_SHADOW`,
`ENAMEL_COBALT_LIGHT`, `ENAMEL_MAGENTA_SHADOW`, `ENAMEL_MAGENTA_LIGHT`, `ENAMEL_LIME_SHADOW`,
`ENAMEL_LIME_LIGHT`, `ENAMEL_YELLOW_SHADOW`, `ENAMEL_YELLOW_LIGHT`, `ENAMEL_VIOLET_SHADOW`, `ENAMEL_VIOLET`,
`ENAMEL_VIOLET_LIGHT`, `LEATHER_SHADOW`, `LEATHER_BASE`, `LEATHER_LIGHT`, `PRINT_PAPER_SHADOW`,
`PRINT_PAPER_LIGHT`.

**Print and machine geometry (dp):** `IRON_HALFTONE_PITCH` 5.0, `IRON_DOT_SMALL` 0.9, `IRON_DOT_MID` 1.35,
`IRON_DOT_BIG` 1.85, `IRON_DOT_SOLID` 0.55, `IRON_DOT_SOFT` 0.36, `IRON_MISREG` 2.6, `IRON_INK_HERO` 2.5,
`IRON_INK_SEAM` 1.25, `IRON_INK_FINE` 1.0, `IRON_STICKER_RIM` 3.0, `IRON_FRAME_GAP` 5.0, `IRON_COVER_W` 300,
`IRON_COVER_H` 180, `IRON_COVER_SMALL_W` 180, `IRON_COVER_SMALL_H` 110, `IRON_HERO_MIN_H` 160,
`IRON_CORNER` 12, `IRON_SLASH_W` 14, and the tested budgets `IRON_COVER_MAX_STROKES` 210, `IRON_COVER_MAX_TRIS`
64, `IRON_MACHINE_MAX_STROKES` 200, `IRON_MACHINE_MAX_TRIS` 72.

No new token is pure `#000000` or `#FFFFFF`; `art3d_tests` checks this and the ramps.

## 3. `machine_art` API (`openhub.ui.system.machine_art`)

### Colour and cover rules

- `cover_is_paper(look)`, `cover_field(look)`, `cover_ink(look)`, `object_ink(look)`, `needs_sticker(look)`,
  `dot_ink(look, alpha)`, `dot_plate(look, alpha)`.
- **Cover Law:** dark mode (default) draws on `PRINT_PAPER` with plum/navy ink and navy halftone; light mode draws on
  `STUDIO_NAVY` with print-paper ink and cream/cyan halftone. Every hero plate inverts against its screen ground.
- **Paper Sticker Law:** on the navy (light-mode) cover, hero silhouettes drawn with `rim_on` get a 3 dp paper ring
  outside their ink line, so no art is navy-on-navy.
- `object_ink(look)` is plum on paper and night ink `#030817` on navy.

### Ramps and structural helpers

- `Ramp { shadow, base, light, spec, bounce }`; constructors `ramp_gold`, `ramp_chrome`, `ramp_steel`, `ramp_pearl`,
  `ramp_orange`, `ramp_cobalt`, `ramp_cobalt_bright`, `ramp_magenta`, `ramp_lime`, `ramp_yellow`, `ramp_violet`,
  `ramp_leather`, `ramp_paper`; `ramp_of(rgb)` derives a hue-shifted ramp from the user's accent (hue +9 warm and
  −5 cool, saturation/brightness bounds; `base == accent` always).
- `colour(rgb, alpha)`, `turn()`, `pi()`, `clamp01`, `lerp`, `polar(cx, cy, r, angle)`, `pt(x, y)`, `stroke(...)`.
- Strokes: `circle`, `rline`, `bar`, `arc`, `ring`, `line_st`, `plate_fill`, `plate_line`, `wobble_frame`.
- Triangles: `tri_flat`, `tri_grad`, `rect_flat`, `rect_wash`, `quad_flat`, `disc`, `disc_wash`.

### Five-value primitives (light from the upper-left, cool bounce lower-right)

| Primitive | What it paints | Cost (strokes + triangles) |
| --- | --- | --- |
| `orb(c, x, y, r, ramp, look, rim_on=false, ink_w=1.7, lean=false)` | Backing disc, 8-triangle Gouraud fan (light core to shade rim), ink ring, bounce arc, upper rim arc, glint dart + dot. | 5–7 s + 14 t (8 fan + 6 backing) |
| `pearl(c, x, y, r, look, rim_on=false)` | Stroke pearl: ink, hue-shifted shadow, pearl body, light disc, cyan bounce, spec dot. | 4–7 s |
| `pipe(c, x0, y0, x1, y1, w, ramp, look, rim_on=false, ink_w=1.6)` | Straight cylinder: rim, ink, shade, body, light band, spec line, bounce line, all offset toward the light side. | 6–7 s |
| `arc_pipe(c, cx, cy, r, a0, a1, w, ramp, look, rim_on=false, ink_w=1.6)` | Curved tube from concentric lit arcs. | 6–7 s |
| `collar(c, x, y, nx, ny, half, thick, ramp, look, rim_on=false)` | Brass band across a pipe; `(nx, ny)` is the band direction (perpendicular to the pipe). | 6 s |
| `bolt(c, x, y, r, ramp, look, rim_on=false)` / `bolt3(...)` | Full five-value Brass bolt / three-stroke small bolt. | 4–6 s / 3 s |
| `steam_puff(c, x, y, r, look, rim_on=false)` | Cel puff: ink lobes, paper lobes, grey shade crescent, light curl. | 8–10 s |
| `gear(c, x, y, r, teeth, ramp, look, angle=0, rim_on=false, ink_w=1.5)` | Inked teeth, shaded body, light arc, bounce, hub and hub spec. | 2·teeth + 9 s |
| `turbine(c, cx, cy, r, blades, brass, blade, look, angle=0, rim_on=false, working=false, ink_w=2.2)` | Deep well wash, 2 flat triangles per twisted blade, hub orb, brass ring arcs, inner lip, blade shine (cyan when `working`). | 15–17 s + (2·blades + 14) t |
| `gauge(c, cx, cy, r, brass, look, needle=-0.95, rim_on=false, working=false, ink_w=1.7)` | Backing + 8-triangle Gouraud paper face, brass bezel rings, ticks, loud zone, needle, hub, glass glint. | 14–16 s + 14 t |
| `cube(c, x, y, s, yaw, pitch, ramp, look, ink_w=1.5, with_edges=true)` | Orthographic yaw+pitch cube: 3 visible faces (6 flat triangles, three tones) and ink edges. | 6 t + ~9 s |
| `box3d(c, x, y, w, h, dx, dy, ramp, look, rim_on=false, ink_w=2.0)` | Extruded box seen from upper-left: front + light top + shade side planes, ink edges, front lip glint. | 6 t + ~11 s |
| `bevel_block(c, x, y, w, h, r, ramp, look, rim_on=false, ink_w=2.0)` | Stroke-built beveled plate (cheap for small housings). | 7–9 s |
| `accent_tile(c, x, y, s, accent, look, rim_on=false, ink_w=2.0, working=false)` | `box3d` in `ramp_of(accent)` + inner seat ring, hub, glint, two brass bolts. | 6 t + ~19 s |
| `socket(c, x, y, r, brass, look, rim_on=false, live=false, ink_w=1.8)` | Brass socket/plug with dark or cyan well. | ~9–10 s |

### Print and kinetic primitives

| Primitive | Notes |
| --- | --- |
| `halftone_zone(c, x, y, w, h, pitch, big, small, dir_x, dir_y, most)` | Staggered hex grid, 3 dot sizes (`pitch * 0.37 / 0.27 / 0.18` ≈ 1.85 / 1.35 / 0.9 at 5 dp), size grows along `(dir_x, dir_y)`; two inks; dots spread evenly over the zone when capped by `most`. One stroke per dot. |
| `halftone_sunburst(c, fx, fy, r0, r1, a0, a1, rays, rings, near_r, far_r, near, far, most)` | Radial halftone fan around a corner focus; dot radius and colour grow outward. |
| `ground_ellipse(c, cx, cy, half_w, thick, color)` | Three nested flat round strokes, no blur. |
| `star(c, cx, cy, r_out, r_in, points, core, tip, valley, start=-π/2)` | Flat two-tone impact star: alternating tip/valley flat triangles (`2·points` tris). |
| `wedge(c, x, y, len, half, angle, near, far)` | One tapered speed wedge triangle. |
| `wedge_fan(c, cx, cy, r0, r1, count, a0, a1, near, far)` | Fan of `count` wedges. |
| `spark(c, x, y, r, color, ink)` | Four-point sparkle, two crossing strokes with ink under-stroke. |

All functions take an explicit `mut c: ui.canvas.Ctx`, never allocate, never read a clock, and emit `Drift.Still`
only. Hand wobble uses `wob(seed, index)` (an integer hash), so every rebuild is identical.

## 4. `hero_machine` API (`openhub.ui.components.hero_machine`)

```blood
pub fn draw<Msg>(look, mut v, key, label, size: ui.Size, working: bool = false)
pub fn paint_cover(look, mut c, size: ui.Size, working: bool = false)   // canvas 1 (plate), <=210 s / <=64 t
pub fn paint_engine(look, mut c, size: ui.Size, working: bool = false)  // canvas 2 (engine), <=200 s / <=72 t
```

- Scales from a 300 × 180 dp design anchored at the canvas centre (`u = min(w/300, h/180)`), so 300 × 180,
  366 × 196 and 180 × 110 all keep the same composition and richness. Use at ≥ 160 dp tall for hero status
  (`IRON_HERO_MIN_H`); 180 × 110 is the compact panel.
- `draw` stacks two `canvas_static` leaves in a rounded, clipping stack (`IRON_CORNER`). It calls
  `describe_label(label)` when `label` is non-empty and `decorative()` when empty. It never paints text and owns no
  hit target; put real text and tap targets (≥ 48 dp) beside or above it in the screen.
- `working` only tints highlights: cyan star tips, turbine shine arc, tile hub, gauge loud zone; it adds no stroke,
  no triangle, no `Drift` and no loop. In `draw`, the tint is ignored when `look.reduced` is true. Both canvases are
  static even when `working` is true (`canvas_static`).
- Layout (300 × 180 design): cobalt `box3d` chassis at lower-left with the user-accent `accent_tile` in front; brass
  pipes with collars connect chassis → turbine → plug socket, plus an exhaust pipe with a steam puff; the central
  turbine is 10 twisted chrome blades inside a brass ring over a cobalt deep well with a gold hub orb and two brass
  ring bolts; a pressure gauge sits top-right; a chrome piston barrel, collar and steel rod sit under the chassis;
  five pearls follow a chain arc under the turbine; a cobalt cube and a magenta cube float on the cover; all under an
  8-point yellow/magenta impact star with a cyan misregistration ghost and speed wedges, two 3-zone halftone patches
  (≤ 60 dots), corner bands, warm/cool ghost frames, a double hand-wobbled frame, registration ticks, four corner
  bolts and two sparkles.
- RTL mirrors the whole composition horizontally (socket on the left in RTL; cover motifs, halftone directions,
  cubes and star ghost mirrored; turbine sweep and gauge needle mirrored).

### Measured budget (in the VM test suite; `dropped == 0`, no drift, no frame wanted)

| Canvas | Dark LTR/RTL | Light LTR/RTL | Triangles | Budget |
| --- | --- | --- | --- | --- |
| `plate` (300×180 or 180×110) | 138 s (140 s at 180×110) | 138 / 140 s | 50 t | ≤ 210 s / ≤ 64 t |
| `engine` | 162 s | 194 s (paper sticker rims on the night plate) | 66 t | ≤ 200 s / ≤ 72 t |

66 of the 128 triangles in the engine are used; triangles include Gouraud fans (hub orb 8 + 6 backing, gauge face
8 + 6 backing) and flat planes (well 6, 10 blades ×2, chassis/tile 6+6). Cover triangles are flat two-tone star
pairs, wedges and two cubes; zero gradients on print marks.

## 5. `splash_panel` API (`openhub.ui.components.splash_panel`)

```blood
pub fn draw<Msg>(look, mut v, key, size: ui.Size)   // decorative static canvas filling size
pub fn paint(look, mut c, size: ui.Size)            // same art into an existing canvas
```

- One `canvas_static` leaf (`field`) filling the caller's size. The caller stacks real text over it; the component
  is marked `decorative()` and never paints words.
- Cover Law field (paper on dark, navy on light). Corner-only composition: bold diagonal corner bands, 12-ray ×
  3-ring radial halftone sunburst (36 dots) from the big-star corner, compact 3-zone halftone patch (20 dots), warm/
  cool ghost frames, a jagged 16-stroke inked frame, 8-point yellow/magenta star with cyan/magenta ghost, 4-point
  cyan star with magenta ghost, two floating 3D cubes, three pearls, a brass pipe elbow with joint ball and collars,
  a 6-tooth gear, two corner bolts, one sparkle and two speed dashes.
- **Calm centre:** no stroke enters the middle block `x ∈ [0.30w, 0.70w]`, `y ∈ [0.28h, 0.72h]`; the field itself is
  triangles only. Tested at 366 × 196, 360 × 560 and 180 × 110 in both modes and both directions. Place titles and
  body copy in that middle band or over a solid plate of your own for long text.
- RTL mirrors the corner motifs and bands. `u = clamp(min(w,h)/300, 0.55, 1.9)`.

### Measured budget

| Size | Dark | Light | Triangles | Budget |
| --- | --- | --- | --- | --- |
| 366 × 196 | 188 s | 192 s | 64 t | ≤ 210 s / ≤ 64 t |
| 360 × 560 | 190 s | 194 s | 64 t | ≤ 210 s / ≤ 64 t |
| 180 × 110 | 188 s | 192 s | 64 t | ≤ 210 s / ≤ 64 t |

All directions, zero dropped, zero drift, zero frames.

## 6. How screens should compose these pieces

- **First-run / empty Hub:** wrap `splash_panel.draw(look, v, "splash", ui.Size.new(w, h))` in an `open_stack` and
  place the headline stack above it (real `Heading`/`Display` text, CTA tile ≥ 48 dp, TalkBack labels). For a poster
  with the machine, use `hero_machine.draw(look, v, "hero", "Hub engine", ui.Size.new(w, 180.0))` at 180–196 dp tall,
  with the real words under the plate as the art bible's Cover Panel describes; the machine is decorative, the
  words and controls stay native.
- **Hub with sources:** place `hero_machine.draw(..., working = any_source_working)` above the connection rows or
  as the map header; `working` should be true only while a source is actually working, and nothing animates at rest.
  The row words/states remain the source of truth (I-10).
- **Connect:** `splash_panel.draw` behind the address field and primary action, or `hero_machine.draw` in the
  connection flow header. Keep inputs and buttons on solid island/well surfaces above the art.
- **Labels:** pass a localized short label for `hero_machine.draw` (e.g. "Hub engine") or `""` to mark it
  decorative; `splash_panel.draw` is always decorative. Never put the only state word inside a canvas.
- **Do not** add these canvases to rows, lists, transcripts, fields or per-item chrome; one hero canvas per screen
  region (art bible budget).
- **Reduced motion:** both components are static; `working` tint is suppressed for `hero_machine.draw` when
  `look.reduced`. No new drift is emitted, so `wants_frame_now()` stays false in every mode.
- **Dark/light/RTL:** just pass `look`; the Cover Law and mirroring are automatic. No raw colours or sizes are
  needed at call sites.

## 7. Verification

- `tools/check guards` — all 14 guards pass (including the I-11 token guard: no raw colours, sizes, durations or
  fonts outside `tokens.blood` in the new modules; tokens appended only).
- `tools/build debug` with `TMPDIR=/home/atur/Workspace/openhub-tmp` — builds and signs the debug APK.
- `core/test/ui/art3d_tests.blood` (run in a staged frames copy and by `tools/check golden`):
  - hero budgets, richness floors, zero drops, zero drift and no frames for dark/light × LTR/RTL × 300×180/180×110
    × working on/off;
  - hero determinism, RTL mirror, working-tint-only-ink (geometry identical), reduced-motion static equality;
  - splash budgets, richness floors, zero drops, zero drift, calm-centre stroke test, determinism, RTL mirroring at
    three sizes;
  - token/ramp sanity (no pure black or white, accent ramp keeps `base == accent`).
- Craft review during development used a temporary offline rasteriser of the real canvas primitive stream (not
  committed, not an image golden). No phone-rendered screenshot was taken in this worktree; real-device visual QA
  (anti-aliasing of triangle edges, real DPR, Persian labels beside the art) is still required when the lead
  integrates these modules.

### Notes and limits

- `Ctx` draws all triangles under all strokes per canvas; if you add strokes to `paint_cover`/`paint_engine`, they
  will sit above the triangle faces. Keep field fills as triangles or use another canvas.
- `halftone_zone` spreads its dots over the whole rectangle when `most` caps the cell count, keeping the requested
  pitch.
- The hero cover's field is a square full-bleed triangle fill; `hero_machine.draw` clips the stack to a 12 dp
  rounded corner, while `paint_cover` called directly fills its canvas squarely (caller may clip).
- Do not copy parts of these drawings into per-row or per-item canvases: the budgets above are per hero canvas.
