# OpenHub: art direction and page system

Written before the implementation, from seven read-only critiques (Hub and Settings; Connect, Source and New; Session; tools and forms; headers and marks; type and density; motion and accessibility) and the lead's own reading of the code and of the existing phone screenshots.

## 1. The idea: one identity, one action, one line

The design language (docked islands, squircles, black and white, the tile) is right. What is missing is order. Every page may have

1. **one identity**: whose page this is, drawn once;
2. **one main action**: ink-filled, docked in the notch of the island it belongs to;
3. **one line**: words start on the same few vertical lines on every page.

Everything else gives way: it becomes a row, a quiet note, or it goes.

## 2. Brand and marks

| Place | Identity | Size |
| --- | --- | --- |
| First run | Hub mark in the island. The bar has the name only | 96 (64 on a low screen) |
| Hub with a source | Hub mark in the bar: it reports a state | 40 |
| Connect | None until a server is recognised; then the emblem of what answered. At the end its tile, docked | 64 |
| Source | Emblem of the source | 64 |
| Session | Tile of the source in the bar | 40 |
| Settings | The Hub mark inside the colour preview, because its tile takes the colour. About is words | 64 |
| Every other page | None | |

- Never two Hub marks in one view. The small brand glyph `Icon.Hub` is not an icon for other things.
- Tiles in rows say whose the row is and whether it can be heard; at most 40 dp, and still. What a session does is said by its figure.
- Posters stay out: a large filled square competes with "needs you", the only filled thing we have.

## 3. Page archetypes

| Archetype | Pages | Order from the top | Main action |
| --- | --- | --- | --- |
| Decision | Hub, first run | Headline, requests, notices, sessions, sources | Docked in the island it belongs to |
| Conversation | Session | Compact bar, requests, turns, composer | The composer's tile |
| Connection | Connect | What to do, address, step; other ways below | Docked in the step island |
| Subject | Source, tool, file, link | Identity island, content, what can be done, leaving last | Docked in the identity island when there is one |
| List | Details, tools, sessions, jobs, rules, choose, files | Search, islands of rows, a footnote below | None; a row leads on |
| Form | Form, new session, run, shell, move, ask beside | Fields in one island, notes below | Docked in the last island |
| Canvas | Terminal, output, changes, picture | The content first, its actions after (a file has them before, because it can be long) | None filled, except Enter |

## 4. Geometry

- **Lines (dp from the edge of the screen).** 12 edge of islands and the bar; 20 a button seated in an island; 36 words of islands, labels, notices, notes, answers of an agent; 92 words of a row; 72 bar titles.
- **Bar.** Always 48 high at normal text: one title line, or title and note. Its top never moves between pages. 24 to the content.
- **Rhythm.** 20 between groups, 8 from a label to its island, 6 in a cluster. A one-line row is 56 high, not 64.
- **Radii.** 28 island, 20 whatever is seated 8 inside it, 14 free controls, 8 small.
- **Bottom.** Pages run under the navigation bar and leave its height free, except the Hub and Session: a covered request was not shown.
- **Wide (from 600).** Hub: decisions or sessions leading, the rest trailing. Settings: look and sources leading, colour trailing. Bar, composer and page share one maximum width. Lists and forms stay one column of 480.

## 5. Type

- Title 20/28 bold only in the bar. New **Heading 17/24 bold** for the subject inside an island.
- Label 15/22 for rows and buttons. Note 13/20 quiet for section labels and metadata, so that a label is no longer as loud as its rows.
- Display 30/38 for the one headline of the first run and of a Hub that needs someone. Figure only in the ring.

## 6. Say it once

- A state is a word only when it is news. "Quiet" on every row becomes the age of the last activity.
- The ring appears only when it adds something: at least two different states among more than four sessions.
- What cannot be heard says so in its own row; a session of a silent source never claims "Working".
- "Nothing needs you" is a quiet line under the name, not a headline.
- An empty list is one island with one sentence; a hint below an island is a note.

## 7. Motion

Movement explains where something came from. Kept: rise, dock, the travelling mark, ink that fills. Changed:

- management pages rise as one column; only pages with sections (Hub, Source, New, Settings) dock them one after the other;
- Back does not replay the opening: what was left is simply there, and the mark still travels home;
- a page opens at its top, a conversation at its end, and Back returns to where it was scrolled;
- a pressed row fills like a pressed outline button, and a chosen row's ground follows its tile;
- notices and confirmations rise; notices never push a request away.

One loop was added later, the character at work (DESIGN §6.2, D-73, D-74); it replaces the turning tile of a session. Reduced motion and battery saver go straight to the end.

## 8. Connect as a host for ways in

`deck` holds, in this order: `ways` (absent now), `step`, `another`, `leave`. The step island owns the address. A camera way belongs in `ways`, above it. Nothing is drawn for it until it works (I-10).
