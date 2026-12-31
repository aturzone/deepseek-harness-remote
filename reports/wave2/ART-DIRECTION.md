# OpenHub wave 2: art direction for the donut and the characters

For the two implementers and the reviewer. The numbers below were read off prototypes that were rendered and looked at.
The prototype renderer does only what ours does: filled triangles, a colour and alpha per vertex, linear light, strict
order. Where something was not seen in a picture, it says **not prototyped**.

| Picture (`reports/wave2/refs/`) | Shows |
| --- | --- |
| `art-donut.png` | The Hub card: 3D, chosen, Flat, Persian, light, two groups, 200% |
| `art-family.png` | Six bodies in seven states, Solid, white, on the dark island |
| `art-finishes-and-rows.png` | Three finishes in white, black, yellow, navy and red on both islands; then row figures enlarged |
| `art-appearance.png` | Appearance at 360 x 800: dark, light Persian, red gel, 200% |

The throwaway source is in `lead-wave2/build/art/` (`who.py` figures, `donut.py` ring, `mock.py` screens). Read it when
a formula here is unclear. Do not ship it. The pictures use hard mesh edges; the product feathers them.

**Conventions.** dp unless said otherwise. Angles in degrees, clockwise on screen. `x` runs from the leading side, so RTL
mirrors everything. `ss(a,b,x)` is smoothstep. `sat` clamps to 0..1. "Linear" means linear-light RGB. "Ink share" in §2 is
`tokens.mix(island, ink, share)`, which blends sRGB bytes; "linear share" in §3 blends linear light. They are not the same.

---

## 1. Why the current screens fail

### 1.1 Donut (`current-donut.png` against `bencho-donut.png`)

| Reference | Ours | Consequence |
| --- | --- | --- |
| The ring is the subject: about 260 wide in a 320 plot | 126 wide, squeezed beside a list | An icon next to a table |
| Solid slices with 24 deep walls | Flat plates, a third of them only outlined | No mass, nothing to pick up |
| One kind of thing in five tones | Four drawing systems: fill, outline, hatch, rails | Reads as a printing error; the outlined slices look disabled |
| Rounded corners of 10 and one air gap of 5 | Corners of 4 under a 2 dp contour | Looks cut, not moulded |
| 3D and Flat are named in the header | A target-like icon floats under the ring | Nobody can guess what it does |
| Title, control, plot, legend on one axis | No title, no axis, four loose rows with 45 dp of air | No composition |
| The choice lifts a body out of a ring | A slice grows 5 dp | No reward for the touch |

### 1.2 Characters (`current-appearance.png` against `bencho-eye.png`)

1. **The drop edge is a mistake, not a bevel.** An offset grey copy on two sides reads as a sticker shadow.
2. **The eyes slide on a plane.** Both keep their size and distance, so there is no head behind them.
3. **The states are emoji.** `x x`, `^ ^` and closed smiles are glyphs. They also claim moods that no source reported.
4. **The arm is a pipe** in another drawing language, stuck to the side.
5. **The desk is an underline.** The same bar appears in four states and separates none of them.
6. **Solid, Soft and Outline are fill, tint and stroke.** Those are three CSS settings, not three materials.
7. **No light, no floor.** Nothing says where the thing stands.
8. **The screen is a form.** Seven equal boxes, one of them orphaned in a third row; the hero is only 51 dp wide.

Even the reference is only a flat white square with good eye geometry. We take its rule (eyes are points on a ball) and
supply what it lacks: matter, light, weight, and states told by the body.

---

## 2. Donut

### 2.1 Card

The island is 336 wide (360 minus 2 x 12), radius 28, padding 16 top, 20 sides, 14 bottom. Inner width 296. One column:

| Part | Height | Rule |
| --- | --- | --- |
| Header | 40 | Leading: `title_sessions`, Heading. Trailing: control 3D / Flat |
| Gap | 12 | |
| Plot | 196 | 296 wide, clips nothing |
| Gap | 10 | |
| Legend | 48 per line | Two columns, gap 8. Six groups: 144. Two groups: 48 |

Six groups make a card about 432 high, two groups 336. The card keeps its place on the Hub and its rule "from five
sessions, only when they differ".

**Control.** Track 40 high, radius 14, `well`, hairline `line`, inner pad 3. Thumb radius 11, `raised`, 1 dp edge in
`quiet`, word in `ink` Bold 13. Other word `quiet` Medium 13. Side padding of a word 14. The press area is 48 high.
Do not fill the thumb with ink: it was tried, and it outshouted "Needs you". New words: `3D` / `سه‌بعدی`, `Flat` / `تخت`.
`hub_depth` and `hub_flat` stay as TalkBack labels.

**Legend cell.** Min 48 high, radius 14, padding 4 / 10. Swatch 12 x 12 with radius 4, the top tone of its slice, inner
hairline at ink share .45. Gap 10. Line one: the word, Label 15/20. Line two: `3 · 18%`, Note 13/17, `quiet`. Chosen:
`raised` behind the cell, word Bold. Others while one is chosen: word `quiet`, swatch in the dimmed top tone.
Percentages use largest remainder, so they add up to 100 (plain rounding gave 101 in the mock-up).

**Hole.** Number 34/36 ExtraBold, tabular digits. Under it Note 13/18 `quiet`: "Sessions", or the word of the chosen group.
Centred on the plot in Flat; 5 lower in 3D, because the back wall takes the top of the hole.

### 2.2 Geometry

`t` is 0 in Flat and 1 in 3D. Everything between is drawn. Centre of plot: `C = (148, 98)`.

| Quantity | Flat | 3D | Reference at 320 |
| --- | --- | --- | --- |
| Outer radius `ro` | 88 | 120 | 92 / 130 |
| Hole `ri` | .655 ro = 57.6 | 78.6 | .68 |
| Tilt (y scale) | 1 | .58 | 1 / .6 |
| Slice corner | 8 | 10 | 8 / 10 |
| Depth | 0 | 26 | 24 |
| Air between slices | 5 | 5 | 5 |
| Chosen, outward | radius + 7 | 16 along its middle | 7 / 16 |
| Chosen, upward | 0 | `12 * (1 - max(0, sin m))` | 12 |

- Table line `y = C.y + (depth/2 + 3) * t`. A point at angle a, radius r, height z: `(C.x + r cos a, table + r sin a * tilt - z)`.
- Slices start at 12 o'clock in the order Needs, Failed, Replies, Working, Offline, Idle. In RTL they run the other way.
- **Outline.** Two arcs joined by four corner circles of radius c. Each circle touches its arc and a line parallel to the
  cut at `GAP/2`: centre at radius `ro - c` with angular offset `asin((GAP/2 + c)/(ro - c))`; inside, `ri + c` likewise.
  Limit `c = min(c, (ro-ri)/2 - .5, max(1.5, (ri * span - GAP)/2.05))`. Steps: 6 degrees on arcs, 4 per corner.
- **Walls** hang from every outline segment that faces the viewer (running right to left on screen), 26 down to the table.
- **Order.** Table shade; all walls, far to near by mean y; all tops; then walls and top of the chosen slice. A slice that is
  settling back stays last until its lift is under .08.
- Triangles measured: 1,408 for six groups in 3D, 768 in Flat, 976 for one group.

### 2.3 Tone

Ink shares of the **top**, and of the **wall** where it leaves the top edge.

| Group | Dark top | Dark wall | Light top | Light wall |
| --- | --- | --- | --- | --- |
| Needs | 1.00 `#FAFAFA` | .62 | .88 `#323232` | 1.00 |
| Failed | .74 `#BFBFBF` | .45 | .66 `#656565` | .80 |
| Replies | .55 `#939393` | .33 | .46 | .60 |
| Working | .40 `#717171` | .235 | .30 | .43 |
| Offline | .27 `#545454` | .16 | .17 | .28 |
| Idle | .16 `#3A3A3A` | .095 | .07 | .17 |
| Dimmed, any | .17 | .105 | .13 | .24 |

- In dark, neighbours differ by 1.48:1 to 1.77:1. Six greys cannot all reach 3:1 against the island **and** against each
  other, so tone never works alone: the 5 dp gap, the lit edge, the legend and the written numbers carry it too.
- In light the top of Needs is .88 and not 1, so that its wall can be darker than its top.

**The light that makes it sculpted.** Key light from the top leading side.

1. *Top face:* from the far to the near side, first 4.5% white, then down to 12% darker. One smooth ramp across the ring.
2. *Polished edge:* a strip 1.7 wide inside the whole top outline, fading inward to alpha 0. Colour: top mixed 55% to white
   (60% in light), linear. Alpha: `(.20 + .80 * max(0, n.(-.55,-.83))^1.3) * .85 + .18 * max(0, n.y)`, with .55 for .85 in
   light. For Offline, Idle and dimmed slices in dark add .16.
3. *Pale slices in light* (Working, Offline, Idle): the strip is `#8C8C8C`, i.e. ink share about .49, 1.1 wide, alpha .95.
4. *Walls:* tone x `(1.04 - .20 * n.x)`, with n averaged at each vertex. A flat tone per segment shows as banding.
   Towards the table mix to black: 34% in dark, 20% in light, linear.
5. *Table shade:* an ellipse ring around the footprint, moved (4, 5), black, alpha .55 dark and .13 light. Alpha stops at
   radius x ro: 1.10 -> 0, 1.03 -> half, .98 to .70 -> full, .62 -> .4, .52 -> 0. Its strength follows `t`.

### 2.4 Motion

Springs are (seconds, bounce). They were converted from the reference with `seconds = 2 pi / omega`, `bounce = 1 - zeta`,
then adjusted. Check that Blood defines them the same way. **Timing was not prototyped;** judge it on the phone.

| Movement | Spring | Stagger and detail |
| --- | --- | --- |
| Chosen slice lifts or settles | .36, .35 | Old and new cross over at the same time |
| Tilt `t` | .90, 0 | Never overshoots. The ring also turns once: every angle + `360 * t` |
| Slices rise, to 3D | .46, .30 | Start at 300 ms + 70 ms each |
| Slices sink, to Flat | .30, 0 | 25 ms each; tilt starts at 110 ms |
| First view | .40, .30 | 90 ms + 75 ms each. 3D: fall 42 with alpha `(1-d)^2`. Flat: grow from radius - 13 |
| Count changes | `Figure`, .40, 0 | Angles only. No fall, no turn |
| Tone to dimmed and back | `Change`, .18, 0 | |
| Control thumb | .32, 0 | |
| Number | .36, .25 | Per digit: enters from .3 em, opacity 0 to 1, 25 ms apart; the old digit fades in .12 s. From below when a group is chosen, from above on return. No blur |

- First view plays once per arrival on the Hub, not on Back and not when a count changes.
- Legend and centre number are readable from the first frame (DESIGN §7).
- Reduced motion: every value jumps to its end. At rest nothing is drawn and no timer runs.

### 2.5 Interaction

- A press on a slice, on its wall or on its legend cell chooses it. The same again, or the hole, lets go. Hit test in the
  un-tilted plane; near the front edge the wall belongs to its slice.
- The legend is the TalkBack path: "Needs you, 3 of 17, 18 percent, selected". Slices themselves are decorative.
- A drag that starts on the ring scrolls the page. Slices react on release only.

### 2.6 Cases

| Case | Rule |
| --- | --- |
| One group | Whole ring, no gap, no corners, inner and outer wall. Chosen: rises 6, does not move out. The Hub hides this case today; the component must still draw it |
| Two groups | Normal. Seen with 1 of 15: a small block beside a long arc |
| Tiny slice | Drawn as at least 4.5% of the ring; the others share the rest in proportion. Numbers stay exact |
| A group ends | Its slice shrinks to 0 in place, and only then leaves the list |
| 200% text | Header wraps to two lines if needed. The ring keeps its size; number 40 alone in the hole; its word below the plot. Legend in one column |
| Persian | Ring, light and legend mirrored; Persian digits; `سه‌بعدی` leads the control |
| Two-column page | Card at most 480 wide; the plot stays 296, centred |

---

## 3. Characters

### 3.1 Idea

Small **studio objects**: one moulded body, two eyes set into it, one lamp from the top leading side, one floor. They
are things that do something, not people who feel something. A state is what a photograph of the object would show: it
leans over a slate, sits in a dock, has a piece broken off, or is gone and has left its hollow.

### 3.2 Silhouettes, on a 100 grid (y down)

Corners are cubic curves whose handles go .60 of the way to the corner, a little squarer than a circle.

| Body | Outline (corner points, radius) | Foot y | Mesh centre | Face centre | Ball rx, ry |
| --- | --- | --- | --- | --- | --- |
| Cube | 7,7 to 93,93; r 30 | 93 | 50,50 | 50,50 | 44, 40 |
| Pill | 1,18 to 99,84; r 32 | 84 | 50,51 | 50,50 | 50, 30 |
| Hexagon | six points at radius 50 around 50,51, one on top; r 17 | 101 | 50,51 | 50,51 | 43, 40 |
| Dome | 7,5 to 93,92; top r 42.9, bottom r 18 | 92 | 50,51 | 50,50 | 43, 40 |
| Drop | formula below | 94 | 50,58 | 50,59 | 38, 34 |
| Tile | (7,11 r24) (57,11 r9) (57,41 r8, inward) (93,41 r13) (93,93 r28) (7,93 r28) | 93 | 43,60 | 46,62 | 42, 28 |

- **Drop**, for a in 0..360, `s = sin a`, `c = -cos a`, `u = max(0, -c)`:
  `x = 50 + 42 s (1 - .42 u^2.2) + 9 u^4`, `y = 54 + 40 c - 13 u^3.2`. The tip leans to the trailing side.
- **Tile** has a loose block, x 63..92, y 8..35, r 8, in its upper trailing notch, made of the same
  matter. The product mark has its tile at the bottom; this echo is on top, so that no figure can pass for the mark.
- Sample each outline into N points of equal arc length, starting at the top on the centre line. The same index on every
  body then lets one body **morph** into another by moving points.
- All six are star-shaped around their mesh centre. Rings are the outline scaled towards that centre.

### 3.3 Placing

The figure is a square of side S; positions in percent of S.

| | Hero (S 64 and more) | Row (S under 64) |
| --- | --- | --- |
| Body scale | .70 | .78 |
| Floor y | 87 | 91 |
| Outline points N | 48 | 24 |
| Rings k | 1 .985 .96 .925 .875 .80 .68 .48 0 | 1 .93 .76 0 |
| Eye scale | 1 | 1.42 |
| Points per eye | 24 | 12 |

### 3.4 Light

`L = normalize(-.46, -.66, .60)`, x towards the trailing side, y down, z to the viewer. `H = normalize(L + (0,0,1))`.
The light stays still while a body leans: compute normals after the pose.

For ring k with outline normal `m`: `s = .995 * k^3.6`, `n = (m.x s, m.y s, sqrt(1 - s^2))`. The power 3.6 gives a broad
calm face and a full, soft shoulder. Small round parts (hand, block) use 1.7 and 2.6. `h` runs from 0 at the top of the
body to 1 at its foot. `Y` is the relative luminance of the body colour `c`. All in linear light.

**Solid: matte ceramic**

```text
form   = ss(-.70, .62, n.L)
shade  = .26 + .74 form                          core shadow keeps 26% of the colour
ao     = 1 - .34 ss(.40, 1, h)                   the floor takes light from the lower half
bounce = .12 ss(.45, 1, n.y) k^8                 a trace of floor light on the lowest edge
base   = c * (shade * ao + bounce)
hue    = max(c) > .02 ? .55 c/max(c) + .45 : white
dark   = 1 - sqrt(Y)
sheen  = (.012 + .030 ss(.2,1,n.L) + .20 max(0,n.H)^26 ss(.55,.95,k)) * dark
rim    = ss(.55, 1, 1 - n.z) * (.05 + .10 ss(-.2, 1, -n.y)) * dark
tone   = sat(base + hue * (sheen + rim))
```

Why it holds for any colour: a light colour is modelled by taking light away (`base`), a dark one by adding it (`sheen`,
`rim`), and `dark` moves smoothly from one to the other. `hue` keeps navy navy; plain white light turned it grey. On
light colours the upper face **is** the user's colour. On dark ones it gains up to about 4% sheen, 20% in the highlight.

**Edge where the colour is lost.** If contrast(c, behind) is under 3, mix each outer vertex towards white (on dark) or
black (on light) until **it** has 3.05:1. Weight per ring, hero: 1, 1, .35, 0. Row: 1, .70, 0. This replaces the neutral contour and
looks like rim light or a shaded turn. Cases seen: black 1.09 and navy 1.24 on dark; white 1.00 and yellow 1.45 on light.

**Soft: translucent gel**

```text
pig   = c;  if lost on dark: mix(c, .7 c/max(c) + .3, .20);  if lost on light: .72 c   (c/max(c) is 1 for black)
glow  = ss(.05, 1, .42 n.x + .80 n.y) * ss(.25, .95, k)     light gathers on the far lower side
tone  = mix(pig * (.70 + .30 ss(-.5,.7,n.L)), mix(pig, white, .62), .75 glow)
alpha = min(.96, .34 + .14 ss(.2,1,h) + .50 ss(.60,1,k) (.50 + .50 glow))
```

Then the same edge rule, and one crisp **window gleam**: a white strip between rings .90 and .80, alpha .85 outside to
.55 inside, only where `ss(.80, .93, m.(-.62,-.78))`. The eyes float inside: they throw a copy of themselves, 1.06 large,
moved (2.6, 3.4), black at .22. The gleam and that inner shadow are what make it gel. Never drop them on the hero.

**Outline: hollow, a wire with a pane**

- The wire is a round tube, 9.5 wide on the grid, lying **inside** the outline: offsets 0 .10 .30 .52 .75 1 of its width,
  profile s = -1 -.80 -.40 .04 .50 1, normal `(-.98 s m, sqrt(1 - (.98 s)^2))`, toned as Solid with k = 1 and h x .6.
  Row: offsets 0 .45 1, s = -1 0 1. Inset along the normal, not by scaling, or the wire gets uneven.
- The pane is the body colour at alpha .085 beside the wire and .018 in the middle. The island shows through.
- The eyes hover in the opening in the body colour, or in `#FBFBFB` / `#0C0C0C` where that colour is lost.

Test: cover the names. Solid is a stone, Soft has a gleam and lit lower edge, Outline lets you see the island.

**Floor (hero).** `span` is half the posed width, `far = 1 - lift/22`. Painted in this order, before the body:

1. Dark mode only: a pool of light, ellipse 1.7 span x 10, ink, alpha `.075 (1 - r^2)^2`, stops r = 1 .80 .56 .30 0.
   Without it a black shadow on `#161616` cannot be seen, and the figure floats.
2. Soft shadow, ellipse 1.18 span x 7, moved 3 to the trailing side, black, `.50 far` dark, `.16 far` light.
3. Contact shadow, ellipse (.92 - .02 lift) span x 3.2, black, `.90 far` dark, `.42 far` light.

Row: one ellipse 1.05 span x 5: dark, ink at `.22 (1 - lift/16)`; light, black at .30.

### 3.5 Eyes on a ball

One turn is the state; both eyes are read from it. `gaze = (gx, gy)`, each at most .50 and together at most .55.

```text
yaw = asin gx, pitch = asin gy            tilt = 40 gx gy degrees, + 10 for Slant
eye point (u, v) of the eye at side d in {-1, +1}, first turned by tilt:
X = d gap + u/rx,  Y = v/ry,  Z = sqrt(1 - X^2 - Y^2)
X' = X cos yaw + Z sin yaw,  Z' = -X sin yaw + Z cos yaw,  Y' = Y cos pitch + Z' sin pitch
screen = face + (X' rx, Y' ry), then the pose of the body
```

Project **every point** of the eye, not only its middle. The far eye then narrows and bends by itself, with no scale rule.

| Style | w x h | Form | Gap (share of rx) |
| --- | --- | --- | --- |
| Dots | 13 x 14.5 | Ellipse | .27 |
| Slant | 10.5 x 19 | Capsule, 10 degrees | .27 |
| Tiles | 14 x 14 | Superellipse, power 4.2 | .27 |
| Lens | 20 x 20 | Circle in a bezel | .31 |

Row gaps x 1.12. In every size `gap >= (w/2 + 3)/rx` (row 2.2) with the scaled w, or large square eyes merge on the Drop.

**Making of a hero eye**, in order:

1. *Socket:* a ring from 1.22 x the eye (alpha 0) to its edge (.42), colour .45 c. This sets it into the skin.
   On a light-eyed body: c mixed 25% to white. On gel: black at .30. None on Outline.
2. *Bezel*, Lens only: 1.13 x the eye, from .75 c on top to .30 c below.
3. *Glass:* `#0C0C0C` on top, 5.5% lighter at the bottom. `#FBFBFB` on skins under Y .18, 22% darker at the bottom. The
   skin of gel is half island, half colour; that of Outline is the island.
4. *Iris*, Lens only: ring from .60 to .30 of the eye, glass + 20% body colour, only in its lower half (alpha to .75).
5. *Catchlight:* white .95, radius .30 w/2 (Lens .24), at (-.34 w/2, -.42 h/2). A second, .12 w/2, alpha .35, opposite.
   Dark eyes only. A light Lens has instead a dark pupil of .52 that shifts 5 x gaze.

**Closed** (Idle): a slit 1.05 w wide, 3.4 thick (row 5.6), sagging 2.2 in the middle, with tapered ends.
Never cut an open eye with a straight lid: it was tried and every figure looked angry.

### 3.6 Seven states

Lift is above the floor. Lean turns around the foot; Failed tips over an edge 24 from the middle. Row lift x .8.

| State | Scale x, y | Lift | Lean | Shift x | Gaze | Eyes | Cue | Silhouette at 28 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Idle | 1.07, .80 | 0 | 0 | 0 | 0, .20 | closed | none | Low and wide |
| Working | 1, .95 | 9 | +9 | -4 | .24, .34 | open | Slate | Leaning over a long thin bar |
| Queued | .97, 1 | 6 | 0 | 0 | 0, -.40 | open | Dock | Upper half above a thick block |
| Needs | .98, 1.06 | 7 | -4 | -6 | 0, -.04 | open x 1.20 | Hand | Tall, off the floor, a hand beside it |
| Done | 1, 1 | 0 | 0 | -13 | .20, .12 | open | Card | Body with an upright card in front |
| Failed | 1, .97 | 0 | -24 | -3 | 0, .10 | switched off | Chip and shard | Tipped, a corner missing, a piece beside it |
| Away | 1, 1 | 0 | 0 | 0 | - | none | Hollow | No body: its empty hollow |

Row gaze: Working .20, .36; Done .02, .10 (so that the card hides no eye).

**Cues.** Neutral, never in the user's colour, except hand and shard, which are pieces of the body.
Boxes are x, y, w, h, r in percent of S; F is the floor.

- **Slate** (Working): 11, F-9, 78, 11, r 5, side 2.6. The line runs 19..81 on it, 2.7 thick, over a groove (black .45 dark,
  white .55 light). It is the **one loop**: fills in 1.6 s; still, it stands at 2/3. Row: 8, F-13, 84, 13, r 6, line 6 thick.
- **Dock** (Queued): 9, F-24, 82, 22, r 10, side 2.2, with a back wall 10, F-31, 80, 28, r 13 behind the body. The body
  stands in its seat and has not left it. Pill: 5 lower. Row: 6, F-25, 88, 25, and no back wall.
- **Hand** (Needs): a detached capsule 15.5 x 21.5, leaning 19 degrees to the trailing side, centre 83.5, F-55, in the
  finish of the body. Row 17 x 23 at 87, 29. No arm, no thumb (a thumb looked like a tooth). The **Tile** uses its own
  loose block instead, moved (17, 3) on the body grid.
- **Card** (Done): 65, F-33, 29, 32, r 8, side 1.8, own floor shadow, three engraved lines 2.6 thick; the third is shorter.
  Row: 66, F-39, 32, 39, two lines 5.2 thick. No tick: a reply is there, nobody checked that it is right.
- **Chip** (Failed): a bite out of the upper trailing corner between 7.5% and 19% of the outline (Pill, Hexagon 9-22; Drop
  8-21; Dome 7-20; Tile 33-45, its lower trailing corner). Depth zigzags 0 .62 .38 1 0 of 15 (Pill 12, Tile 9). Hero:
  a raw band 7 deep, colour about .64 c, facets alternating x .75 and x 1.05, no gleam. A **shard** 18 x 10.5 lies at 72..90 on the floor.
  *Eyes switched off:* same form, no catchlight, no iris, one flat tone, 22% towards the skin (light eyes 55%).
- **Hollow** (Away): the outline of the body pressed into the island, whatever its finish and colour. Lip 2.1 wide, darker at the top,
  lighter at the lower trailing side; an inner shade 9 wide under the upper lip; a flat floor. No floor light, no shadow.

| Neutral, linear share of ink on island | Dark | Light |
| --- | --- | --- |
| Slate, dock: top, front, side | .30 .17 .06 | .13 .26 .50 |
| Back wall of the dock | .07 to .03 | .36 to .30 |
| Card: top, front, side, lines | .62 .40 .12, island | white .05 .45, .75; edge .45 |
| Every row cue, one tone | .24 (4.9:1) | .72 (3.1:1) |
| Hollow lip: shaded, lit | .11, .26 | hero .30, .62; row .60, .72 |
| Hollow floor | island + 45% black | .13 |
| Shard of a colour that is lost | .30 | .62 |

Lighter row cues (1.3:1 on white) were tried and vanished.

### 3.7 From hero to row

- **Falls away under 64 dp:** pool and second shadow, socket, bezel, iris, small catchlight, gleam, inner shadow of gel, back
  wall, sides and lit edges of the cues, raw band of the chip. Only Lens keeps its catchlight.
- **Grows:** body .70 to .78, eyes x 1.42, lines of the cues x 2.
- 24 and 28 dp use the same mesh. Snap the floor line and the top of a cue to whole pixels.

| Triangles measured | Row | Hero |
| --- | --- | --- |
| Cube, Dots, Solid | 120 to 228 | 240 to 1,480 |
| Tile, Dots, Solid | 120 to 246 | 240 to 1,648 |
| Cube, Dots, Outline | 120 to 340 | 240 to 1,232 |
| Worst of all looks | 364 | 1,936 (Tile, Lens, gel, Done) |

Two groups are over budget. *Row Outline:* draw the hand as a filled capsule and use 20 outline points; that brings Cube
under 250. *Hero:* leave out ring .48, use 20 points per eye and 5 per card corner. If the worst look is still over 1,500, accept up to 1,650 and
measure the frame: there is only ever one hero.

### 3.8 Motion

| Movement | Spring | Note |
| --- | --- | --- |
| Turn of the eyes | .42, .35 | One spring for both axes. Following a finger and relaxing use the same |
| Pose | .42, .25 | Scale, lift, lean, shift together. The floor follows lift |
| Cue arrives | .36, .20 | Slate and dock rise 8 from the floor with alpha; card slides in 10 from the trailing side; hand comes up 14. It starts 60 ms after the pose |
| Chip | .20, 0 | Depth 0 to 1 while the body tips; the shard falls 10 and does not bounce |
| To Away | .28, 0 | The body fades and sinks 4 while the hollow appears. Back is the reverse |
| Another body | .50, .20 | Points move; face, ball and foot move with them |
| Eye style, finish, colour | `Change`, .18, 0 | Eyes close to a slit and open in the new form. Finishes cross-fade |

- Finger: `gaze = direction * min(.55, .9 tanh(distance / 90))`, then the limits per axis. Lifted: back to the gaze of the state.
- A look or blink on its own is **not** allowed (D-74, D-108). One closing of the eyes, 160 ms, may accompany a state change.
- Only the slate line of Working loops, one figure on a page. Reduced motion and battery saver: end positions, line at 2/3.
- **None of this motion was prototyped.** The poses at both ends were.

---

## 4. Appearance: a studio

`art-appearance.png`. At 360 x 800, normal text. Stage, states and the current tray are on the first screen.

| Part | Size | Content |
| --- | --- | --- |
| Title bar | as today | Back, "Appearance" |
| **Stage** island | 336 x 268, r 28 | Figure area 336 x 204, hero S 188 centred, body about 132 wide. Below it, centred: the state, Heading; then "Preview · *title*", Note `quiet`. A given name takes the place of the title |
| Gap 6 | | |
| **State rail** island | 336 x 60, r 28 | Seven seats of 48 with a 28 dp figure in the user's look, no words. Chosen: `raised`, 48 x 48, r 16, and a bar 16 x 3 in `ink` below. Fits exactly; no scrolling |
| Note | under the rail, inset 24 | `persona_preview_note` |
| Gap 20 | | |
| **Controls** island | padding 16 | Tabs Shape, Eyes, Surface, Colour: the control of §2.1 in full width. Then one tray, 12 below |
| Gap 6 | | |
| **Name** island | min 48 | Label and field in one line, its note below while it is edited |
| Gap 20 | | |
| Use default | 56 | `Line` action, as today, with its note |

**Trays.** Tiles: `well`, hairline, r 20, gap 8, a figure of 44, Note word; about 78 high. Chosen: `raised`, 2 dp edge in `ink`,
word `ink`. Shape 3 x 2; Eyes 4 x 1; Surface 3 x 1 with figures of 64, so that the finish is seen in full detail.
Figures in trays stand still, look at the user, have no cue, and carry every other choice of the user. Colour: the picker as it is, with the
stage as its preview, and the contrast notice above it.

- **States are for looking, trays are for choosing.** So the rail has no border, and the trays do.
- **Finger.** The whole stage leads the eyes. A drag that is more vertical than horizontal in its first 12 dp scrolls the page.
- **Opening state:** Needs, as today: it looks at the user. The stage never shows the real state, and the line says "Preview".
- **Sources.** Without a choice for a source, no tile in the tray is marked, as today.
- **200%.** The stage keeps its size, its words wrap. The rail does not change. The tabs go: the four trays stand under each
  other with a Heading each, two tiles a line. Name: label above field.
- **Persian.** All mirrored, also the figure with its light, hand, card and slate. Hex stays left to right.
- **Light.** White figure on white island: shaded turn, floor shadow, no pool. The island keeps its hairline.
- **TalkBack.** Each seat: state, "preview", selected. Tabs: name, selected, position. The stage: "Preview, Needs you".
- **Low or wide screens:** stage and rail in the first column, controls in the second.

---

## 5. Do not

1. No hatch, dots, rails or outlined slices in the donut. No tilt icon.
2. No `x x`, `^ ^`, mouth, brow, tear, sweat, heart, spark, "z z z" or exclamation mark.
3. No straight lid over an open eye. No thumb, no arm, no legs.
4. No offset copy as a shadow or side. No flat single-tone body, except cues in a row.
5. No colour for a state. No user colour on slate, dock, card, floor or hollow.
6. No pure white light added to a dark colour; it turns grey.
7. No progress in the slate or in the ring. The line on the slate says "at work" and nothing about how far.
8. No drift, breathing, blinking or glancing at rest.
9. No product mark, vendor mark, code or drawing from Bencho. Credit the ideas in DECISIONS (MIT).
10. No grid of equal boxes for the states.

### Decisions to record

- DESIGN §2 rule 2 "islands are flat" needs an exception: the light belongs to the figure and the ring, never to the island.
- DESIGN §7 "only docking overshoots" needs one too: chosen slice, rising slices, number, eyes, poses.
- D-108: material, ball eyes, cues, Away as a hollow, Tile's block as its hand. D-109: the edge rule replaces the neutral line,
  so `persona_faint` must say "a light or dark edge" instead of "a neutral line". D-111: tones instead of textures, 3D / Flat in the header, 4.5%.
- Needs the owner: whether 3D becomes the default. D-111 made Flat the default. **Recommended: 3D**, as in the reference the owner chose.

---

## 6. Acceptance, from screenshots

Dark and light, English and Persian, 100% and 200%, unless a line says less.

**Donut**
- [ ] The ring in 3D is about 240 wide and the largest thing in its card.
- [ ] Every slice has rounded corners, a visible wall and air on both sides.
- [ ] A lit edge runs around each top; walls get darker towards the table; no bands and no step in a tone.
- [ ] Six slices can be told apart in dark and in light, also Offline from Idle.
- [ ] Title and 3D / Flat stand on one line; no other control is in the card.
- [ ] Chosen: slice out and on top, all others one grey, cell filled, number and word in the hole.
- [ ] The number touches no wall in 3D, also with three digits.
- [ ] Percentages add up to 100. Six groups need three legend lines at 100%.
- [ ] One group, two groups and a 1-of-15 slice look intended.
- [ ] Two screenshots a second apart at rest are identical.

**Characters**
- [ ] With all words covered, a person who has seen the list once names the seven states at 28 dp.
- [ ] The same in pure black silhouette, except the eyes.
- [ ] Nobody calls Working or Failed angry or sad.
- [ ] Away has no body and no eyes. Failed has a missing corner, a piece on the floor and dull eyes.
- [ ] Solid, Soft and Outline are told apart without their names, in white, black, yellow, navy and red, on both islands.
- [ ] White on white and black on dark have a closed, visible edge, and navy still looks blue.
- [ ] Looking fully aside, the far eye is clearly narrower, and no eye leaves the body, for all six bodies and four styles.
- [ ] The card hides no eye. The dock hides no eye, also on the Pill.
- [ ] The hero stands on a floor; Needs is visibly off it.
- [ ] In a row no body looks like a polygon at the density of the phone.
- [ ] Persian: light from the right, hand and card on the left.

**Appearance**
- [ ] Stage, rail and one tray are visible at 360 x 800 without scrolling.
- [ ] The hero body is about 130 wide; nothing on the screen competes with it.
- [ ] All seven states are in one line; none is orphaned.
- [ ] At 200% nothing is cut or covered, and every target is at least 48.
- [ ] The screen says "Preview" next to the state.

Not verified by this document: any frame on a phone, timing of the springs, frame time, TalkBack speech.

---

## As built (added at the end of wave 2)

This document was the brief. The code and D-108, D-109, D-111 and D-119 say what holds now. The main differences:

- **Donut:** the plot is 304 x 204, ring 130 and 92, hole 68%, air 5, walls 24, tilt 60%, closer to the reference than §2.2. The six tones of ink are farther from the island, so that each can be seen. The legend has three columns, two on a narrow page and one with large text. Percentages are rounded one by one and not made to add up.
- **Characters:** more points for eyes and hand, a weaker pool of light, a clearer gel, and a clean two-sided break with a shard for Failed.
- Pictures of the result are in `previews/`. `refs/art-*.png` are the prototypes.
