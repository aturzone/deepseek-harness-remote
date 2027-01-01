# The comic print layer (INK & IRON)

New, opt-in modules for the `team/overkill-ui` redesign. They combine the four references visibly:

- **Overkill UI** — painted ink line, two-tone cel shade, hard highlights, brass/chrome/pearl hardware and enamel body colours; "ordinary control, loud intent".
- **Sakuga VFX** — two-tone cel shapes plus a line, impact stars/bursts, speed lines and wedges, state changes at press, effects only as decoration.
- **aturzone studio** — "surfaces are painted, edges and shadows are printed": navy/cream palette, double wobbly ink frame, visible Ben-Day halftone, warm/cool and yellow/ochre/orange misregistration, ochre rule under poster type, design-bible caption/footer slabs.
- **Spider-Verse print energy** — opposite-value comic cover panels, countable dots, tilted caption stamps, misregistered plates, action bursts.

Nothing here copies code, art, frames, characters or marks from those references. No pure `#000000` or `#FFFFFF`. No new fonts, images or runtime work: everything is static Blood drawing in tokens.

## Files

| File | What it is |
| --- | --- |
| `core/ui/system/comic.blood` | Print toolkit: `Inks` roles, `cover_palette`/`cover_look` (Cover Law), `Tone`/`Plates`, bounded canvas helpers (`dot_field`, `dot_zone`, `sunburst`, `wedges`, `speed_lines`, `impact_burst`, `speech_burst`, `ribbon`, `clipped_panel`, `wobble_frame`, `corner_wobble`, `misregistration`, `plate_ghosts`, `brush_rule`, `sparkle`, `corner_burst`). |
| `core/ui/components/ink_title.blood` | Comic headline moments: `poster`, `caption`, `stamp` and `draw(..., Variant.Poster/Caption/Stamp)`. |
| `core/ui/components/comic_panel.blood` | Reusable panel/card wrapper with `Options { title, note, label, accent, plates, hero, header_dots, corner_burst }` and a body closure. `hero: true` is the opposite-value Cover Panel. |
| `core/test/ui/comic_tests.blood` | Palette/Cover Law, budgets, determinism/idle, TalkBack-once, RTL, 200 % text and Cover budget tests. |

## Visual rules

1. **Cover Law.** Dark mode opens with a **print-paper** panel (`#FFF3DC`) on the night ground; light mode opens with a **studio-navy** panel (`#0A1E54`) on the paper ground. Ink and quiet text invert with the panel (`cover_look`), so body content drawn with the cover look is always readable. No navy-on-navy art.
2. **Double wobbly frame (hero).** Outer `COMIC_INK_W` (3 dp) ink border, inner `COMIC_HAIR` (1.25 dp) hairline at `COMIC_FRAME_GAP` (5 dp), four small static corner canvases of hand-wobbled strokes (deterministic seeds, never re-seeded).
3. **Solid misregistration.** Two solid plates at `COMIC_PLATE_OFFSET` (3 dp): warm down-right, cool up-left (`Plates.WarmCool`), with `Plates.SunOchre` (yellow/orange plus ochre via `sun_pair`) and `Plates.HotCool` (magenta/cyan) available. Never on text, icons under 32 dp or data marks.
4. **Visible halftone.** 5 dp hex pitch, dots 0.9 / 1.35 / 1.85 dp (dot_zone ramp), 40–50 % ink (`COMIC_DOT_ALPHA` 0.5 on paper, 0.4 on navy; range 32–60 %), max 64 dots per canvas/zone. Only in the hero cover halftone block or an optional header strip; **never behind body text, rows, lists, fields or data**. In the Cover Panel the dot block sits in its own row above the title band.
5. **Poster / Caption / Stamp.**
   - `Poster`: `Style.Display` grown by `COMIC_POSTER_GROW` (≈42 sp ExtraBold), cel-colour copy (`COMIC_CEL_SHIFT` 3.5 dp) + deep ink copy (`COMIC_INK_SHIFT` 1.5 dp) behind the one accessible word, three-stroke ochre/ink brush rule, optional `COMIC_TILT_DEG` (1.6°) tilt mirrored in RTL.
   - `Caption`: Butter slab (or caller tone) with thick deep-ink edge, solid partner plate offset 3 dp, cel + ink + main copies. Upright.
   - `Stamp`: short impact word chip (`SENT`, `DONE`, … passed by caller — no literal text in components), Magenta slab by default, Cyan plate, deep ink border, ink copy behind the word, tilted 1.6° by default (mirrored in RTL, pass `tilt: false` for upright).
6. **Loud inks.** Magenta `#FF2D88`, cyan `#18C6F2`, cobalt `#1A5CF2`, orange `#F26A1B`, lime `#B6EE12`, yellow `#FFD21A` (plus Butter `#FFD23E`, soft pink `#FF70B6`, violet, red). They are decorative only, never interaction semantics: area budget 60 / 30 / 10 (studio spine / painted material / loud ink), loud ≤ 10 % of a panel, yellow ≤ 5 % of a screen. The user's `accent` stays the interactive colour.

## Token additions (end of `core/ui/tokens.blood`)

Existing token values were not changed. Appended constants:

- Cover/ink values: `COMIC_PAPER 0xFFF3DC`, `COMIC_NAVY 0x0A1E54`, `COMIC_PLUM 0x140A24`, `COMIC_NIGHT_INK 0x030817`, `COMIC_QUIET_PAPER 0x5A5466`, `COMIC_QUIET_NAVY 0xA9A7C2`.
- Loud inks: `COMIC_MAGENTA 0xFF2D88`, `COMIC_CYAN 0x18C6F2`, `COMIC_COBALT 0x1A5CF2`, `COMIC_ORANGE 0xF26A1B`, `COMIC_LIME 0xB6EE12`, `COMIC_YELLOW 0xFFD21A`; supporting `COMIC_PINK_HOT 0xFF2D88`, `COMIC_PINK_SOFT 0xFF70B6`, `COMIC_BUTTER 0xFFD23E`, `COMIC_VIOLET 0x7A2CF0`, `COMIC_RED 0xE01226`.
- Ink/frame geometry: `COMIC_INK_W 3.0`, `COMIC_INK_W_HEAVY 4.5`, `COMIC_HAIR 1.25`, `COMIC_FRAME_GAP 5.0`, `COMIC_FRAME_CORNER 26.0`, `COMIC_WOBBLE 0.6`.
- Plate/copy shifts: `COMIC_PLATE_W 3.0`, `COMIC_PLATE_OFFSET 3.0`, `COMIC_OFFSET 3.0`, `COMIC_INK_SHIFT 1.5`, `COMIC_CEL_SHIFT 3.5`, `COMIC_CAPTION_SHIFT 2.0`.
- Type: `COMIC_TILT_DEG 1.6`, `COMIC_POSTER_GROW 1.24`.
- Halftone: `COMIC_DOT_PITCH 5.0`, `COMIC_DOT_SMALL 0.9`, `COMIC_DOT_MID 1.35`, `COMIC_DOT_BIG 1.85`, `COMIC_DOT_ALPHA 0.5`, `COMIC_DOT_SOFT 0.32`, `COMIC_DOT_HEAVY 0.6`, `COMIC_DOT_MAX 64`, `COMIC_DOT_W 60.0`, `COMIC_DOT_H 24.0`.
- Marks/bursts: `COMIC_SUNBURST_RAYS 18`, `COMIC_SPEED_LINES 18`, `COMIC_BURST_POINTS 12`, `COMIC_WEDGE_RAYS 16`, `COMIC_CORNER_RAYS 7`, `COMIC_FRAME_SAMPLES 24`.
- Boxes/strips: `COMIC_RULE_W 96.0`, `COMIC_RULE_H 8.0`, `COMIC_BAR_W 5.0`, `COMIC_STAMP_PAD_X/Y 12.0/6.0`, `COMIC_CAPTION_PAD_X/Y 12.0/8.0`, `COMIC_STRIP_H 28.0`, `COMIC_BURST_BOX 26.0`.
- Budgets: `COMIC_MAX_STROKES 256`, `COMIC_MAX_TRIS 128`, `COMIC_COVER_STROKES 210`, `COMIC_COVER_TRIS 64`.

## Contrast, dark/light, RTL, accessibility

- **Cover contrast** (computed by WCAG in `comic_tests.blood`): paper on navy 14.40:1; navy on paper 14.40:1; quiet on paper 6.60:1; quiet on navy 6.78:1; `accent_text` on every cover surface ≥ 4.5:1 (fitted toward cover ink only as far as needed). Loud inks are readable with `comic.readable(fill)` (derived `on_accent`), minimum 4.57:1 (red) and ≥ 5.4:1 for the loud six.
- **Dark mode cover** = paper panel, navy ink, navy halftone dots (0.5 alpha), cyan/cyan-magenta cel copies, warm/cool or hot/cool plates. **Light mode cover** = navy panel, paper ink, cyan/paper dots (0.4 alpha). Regular panels keep `island` fill with a visible frame in both modes (navy on paper; mixed steel-light on night).
- **RTL / Persian.** All layout uses Blood direction and layout mirroring: plate offsets, caption slab shadow, title layers, header rows and corner columns mirror automatically; physical print registration (misregistration plates) stays fixed down-right/up-left. Persian text goes through `bidi.text` with no letter-spacing; poster tracking is Latin only. Corner strokes in the Cover Panel are physically oriented.
- **TalkBack.** `ink_title` keeps exactly one accessible word: decorative ink/cel copies are marked `v.decorative()`; the main word is a heading for Poster/Caption and plain text for Stamp. `comic_panel` labels the group when `Options.label` is set, marks the title as a heading, and hides every plate, frame wobble, dot block, burst and accent bar. Tests assert the accessible word count is one and decorative copies are present.
- **200 % text.** All text is native, wraps with identical content width/height across layers, and scales through `Look.sizes`. Poster uses `Style.Display * COMIC_POSTER_GROW`; tests cover 200 % English and Persian and assert boxes stay inside the 360 dp phone width.

## Budgets

- Per canvas: ≤ 256 strokes / 128 triangles; every helper clamps itself to remaining budget and returns counts, so `Ctx.dropped() == 0`. `comic_tests.blood` fills a canvas past budget in a loop and asserts zero drops.
- Cover Panel (`hero: true`): dots block ≤ 64 strokes, four corner wobbles × 4 = 16 strokes, optional burst ≤ 7 strokes; no triangles. Tests assert every canvas ≤ 210 strokes / 64 triangles and the whole cover ≤ 210 strokes, 0 dropped.
- No `Drift`, no timers, no per-frame work: every canvas is `canvas_static`; tests assert `rec.drifts == false`, **0 requests for a second frame**, and identical stroke snapshots across frames. Idle drawing is 0 frames.
- Node cost: regular panel adds 2 box layers (+ header row/canvas if requested); hero Cover Panel adds the two plate boxes, frame boxes, 4 corner canvases + dots canvas (5 canvas nodes total, each tiny; no per-row canvases). Dots/burst never sit over text.

## Integration notes

```blood
// Cover Panel on a hero card / first-run / Hub / Session header
let opts = openhub.ui.components.comic_panel.Options {
    title: words.title, note: words.note, label: words.spoken, hero: true,
    accent: openhub.ui.system.comic.Tone.Hot,
    plates: openhub.ui.system.comic.Plates.WarmCool,
    corner_burst: true,
}
openhub.ui.components.comic_panel.draw(look, mut v, "cover", opts, |mut v| {
    let inner = openhub.ui.system.comic.cover_look(look) // use this look for body content
    // draw body with `inner` (ink = navy on paper / paper on navy)
})

// Bold headline, caption and tilted impact stamp
openhub.ui.components.ink_title.poster(look, mut v, "headline", words.hub_no_sources, Option.None, true)
openhub.ui.components.ink_title.caption(inner, mut v, "caption", words.note)
openhub.ui.components.ink_title.stamp(look, mut v, "stamp", words.done) // caller passes the real localised word
```

- Use `comic.cover_look(look)` for everything drawn inside a hero Cover Panel; regular panels keep the page `look`.
- Pass localised user-facing strings (English/Persian) from the caller; components contain no literal UI words.
- Keep at most one or two hero Cover Panels / halftone zones per screen and never put print marks on rows, lists, transcripts, fields or data. For quiet content (lists/forms), use the plain existing surfaces instead.
- `docs/COMIC-LAYER.md` is the visual rule sheet; `core/test/ui/comic_tests.blood` is the proof of budgets, contrast, RTL and TalkBack-once.
