# Wave 3: art direction

The owner wants four Bencho blocks (MIT, by Bencho) in OpenHub with no visible difference, rebuilt in Blood. This page is the
specification. Numbers are read from the reference source; one CSS px is one dp. No code of the reference is used.

Adaptation is allowed in three places only: colour comes from the OpenHub palette and the user's accent, a finger replaces the
hover of a mouse, and layout mirrors in Persian. The owner asked for one change of shape: the switch is a curved square.

## 1. Eye tracker: the characters

A **flat** body in one colour with two dark eyes. No shade, light, shadow, texture, limb or thing beside it.

| Part | Value (body is 100 wide, R = 50) |
| --- | --- |
| Cube | 6 to 94, corner 24 |
| Pill | x 1 to 99, y 17 to 83, corner 33 |
| Hexagon | Point up, rounded. Flat-side-up is the second one of the source |
| Ball | Circle, r 50 |
| Eyes | Slant 9 × 15 r 4.5 · Dots 11 × 11 r 5.5 · Squares 12 × 12 r 3.5 |
| Gap | 0.19 R to each side of the middle |
| Turn | Both eyes are points of one ball. `yaw = asin x`, `pitch = -asin y`, each held within 0.92. The farther one gets narrower and smaller: `k = 0.45 + 0.55 near`, width × `k (0.7 + 0.3 near)`, height × `k` |
| Tilt | `64° · x · y`. This lean is the signature of the block |
| Follow | `reach = max(60, 0.28 · smaller side)`, `far = min(0.85, tanh(d / reach) · 0.9)` |
| Spring of the gaze | 0.35 s, bounce 0.37 (fit to its loop: largest error 0.025) |
| Blink | 160 ms, lid `1 - 0.9 sin πt` |
| Another body | 120 radii go over, 520 ms, about 6% past the mark |

Default: white. **States** use only gaze, lids, size and lean of the same two eyes and the lean of the same body:

| State | What is seen |
| --- | --- |
| Quiet | The resting look of the block: straight ahead, a little to one side |
| Working | Looks down and reads from side to side |
| Queued | Looks up |
| Needs you | Eyes larger, at the user, and the speech bubble of the block at the lower corner |
| New reply | Glances up to the side, with the lean |
| Failed | The body tips, lids half down, looks down |
| Nobody can be heard | Eyes shut, the body dimmed |

## 2. Action node: a step of a session

Card: padding 20, corner 20. A 30 mark tile (corner 9.4 = 0.47 · 20, wash 6% light, 9% dark) with an 18 icon, 8 gap, name 16 medium. Text 13,
line 1.5, 13 below. Chain 16 below: discs of 24 overlapping by 6 with a ring of 2 in the card colour, then "+N" at 11.
Controls: discs of 36 that lie **under** the card and come out at its corner along its rounded outline, 48 apart, 12 from the edge.
No fade and no shadow. Scale 0.82 to 1. One after the other by 49.5 ms; the last one out goes in first. Spring 0.30 s, bounce 0.26.
Two to four controls; the card lifts 1 while they are out.

## 3. Liquid switch

Track 92 × 46, drop 36, 5 from the edge, travel 46. The current reference has **no goo filter any more**: it is one body that stretches,
`1 + 0.36 · min(0.4, |v| / 600)` along and the inverse across, so its area stays. Swell under the finger 1.035.
Settle 0.457 s, bounce 0.131; stretch follows the speed through 0.25 s without overshoot. Off: slab track, drop is slab with 19% ink.
On: ink (here: the accent) track with a slab drop. The colours go over in 420 ms. A drag follows the finger one to one and is
decided by the middle. **Owner's change:** track and drop are squircles.

## 4. Seek

48 high, closed 48 wide, 240 open. Corner 24, lens 20 at 14 from the edge. It grows as one object from its middle, the lens keeps its
inset. Lens: circle r 5.4 and a line, stroke 1.5 of 18, and 1.8 for 340 ms after a letter. Press 0.93, a beat of 90 ms, then it opens and
takes the keyboard. Text appears from 55% of the way and slides 6. Spring 0.30 s, bounce 0.26. It leans towards the finger within 110:
`(1 - d / 110)^1.4 · 4.5`. Leaving it empty closes it. Flat fill, no line.

## 5. What makes it wrong

- Any light, gradient or shadow on a character; eyes that leave the body; eyes that slide flat instead of turning.
- A switch that jumps, or a colour that is finished before the drop has left.
- Controls that fade in, or that lie above the card.
- A search field that is swapped for an icon instead of being one object.
- Anything that moves while nothing happens.
