# Wave 3: notes for GitHub issues

Nothing was sent to GitHub. These are ready to paste.

## Work of this wave

| Title | Labels | Closed by |
| --- | --- | --- |
| Characters: the Eye Tracker block in Blood, and a new Appearance | `type/feature` `area/ui` `priority/p1` | D-120 |
| Steps of a session as action node cards | `type/feature` `area/ui` `priority/p1` | D-121 |
| Liquid switch with a curved square shape | `type/feature` `area/ui` `priority/p1` | D-122 |
| Search as one object (Seek) in Find, Files, Tools, Commands, Models, Agents, Archived | `type/feature` `area/ui` `priority/p1` | D-123 |
| Sliding a choice draws the whole screen in every frame | `type/bug` `area/ui` `priority/p1` | D-124 |
| Waiting requests are copied in every frame on every screen | `type/bug` `area/core` `priority/p2` | D-124 |
| Version 0.0.15 | `type/chore` `area/tools` `priority/p1` | D-125 |
| Timeline of all core work | `type/docs` `area/docs` `priority/p1` | `docs/plans/CORE-TIMELINE.md` |

They stay open until the owner has seen them on the phone (Definition of Done).

## New follow-ups

**1. Check wave 3 on the phone** (`priority/p1`)
- Settings: change Dark, Light, System ten times in a row. Is the lag gone? Record frames before (0.0.14) and after (0.0.15).
- Switches: tap, push slowly, push and let go before the middle, take it while it moves, scroll with the finger on it.
- Search: opening with the keyboard, Persian typing with suggestions, first letters typed while it still opens, Back.
- Step cards: controls at 200% text and in Persian. Appearance: finger on the figure.
- Light, dark, Persian, 200%, reduced motion, TalkBack.

**2. TalkBack reads the controls of a step before their card** (`priority/p2`)
They have to be drawn below the card, and the toolkit orders by drawing. Its traversal index counts for the whole screen, so it cannot say "right after this card".

**3. Move the switch and the controls of a step into the toolkit** (`priority/p3`)
Both still draw the screen while they move, because the length of the drop depends on its speed and the controls start one after the other. Blood 0.0.25 has neither a delay nor such a movement.

**4. About 26 allocations in a frame that only moves** (`priority/p3`)
They come from the app around the toolkit. Not traced further.

**5. The Hub builds once a second while a working row is scrolled away** (`priority/p3`)
The page does not know what is in view.

## For Blood upstream (issues only, never a pull request)

- `pressed_scale`, and scale along one axis.
- A delay for a transition, and a transition of the colour of a text.
- Traversal order relative to siblings.
