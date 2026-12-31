# Wave 4: notes for GitHub issues

Applied to GitHub on 2027-01-01: updates posted to #15, #21, #22, #166, #167, #168, #169, #176; new issues #171 (Attention widget), #172 (measure tools), #173 (S-1), #174 (S-3), #175 (mixed-text limits), #176 (M0 record/clean clone/goldens); #177 was opened for the time-chip overlap and closed as not planned after it proved to be MIUI's Floating clock overlay. The S-6b phone results are in `docs/acceptance/2027-01-01-wave4-qa.md`.

## Updates to open issues

| Issue | Update | State |
| --- | --- | --- |
| Slow filled cards, S-6 (D-33) | The GPU sets the pace and the cost follows the filled area. The ground is now one triangle, so boxes cover the Hub about 1.1 times instead of 2.1; the picture is the same on the host (D-127). Spike S-6b with GPU timestamps is built. **Whether the phone gains is unknown** | Stays open, `priority/p0`; needs the phone |
| Order of mixed Persian and Latin text, S-4 (D-34) | Cause: each wrapped line goes to Android alone. Our code now marks every word that can start a line (D-130). Right against ICU on the host. **Marks not yet seen in the phone's fonts.** Input checks never run | Stays open, `priority/p0`; needs the phone |
| Measurement tools for P-1, P-3, P-5, P-7, P-9 | Built (D-129). P-9 is measured; the rest needs the phone | Stays open until one run on the phone |
| S-1 notch, S-3 threads | Both spikes built as APKs, never run | Stay open; need the phone |
| Wave 3, 2: TalkBack reads the controls of a step before their card | Fixed on the host (D-128): once at rest the controls follow the card | Stays open until heard on the phone |
| Wave 3, 3: move the switch and the step controls into the toolkit | Not done. Blood 0.0.25 has no delay and no scale along one axis | Open, `priority/p3`, waits for Blood |
| Wave 3, 4: about 26 allocations in a frame that only moves | Fixed: 0 in Settings, on the Hub and in a conversation (D-128). A test counts them | Can close after review |
| Wave 3, 5: the Hub builds once a second while a working row is out of view | Fixed: the clock stops with the row out of view (D-128) | Can close after review |

## New issues

**1. Attention widget for M0** (`type/feature` `area/android` `priority/p1`)
ROADMAP §3 asks for it in M0. `core/surface/displaylist.blood`, `core/surface/attention.blood`, `WidgetHost.java` and `WidgetPainter.java` do not exist. Without it M0 cannot be accepted, also if S-6 and S-4 pass.

**2. Mixed text: what the marks do not cover** (`type/bug` `area/ui` `priority/p3`)
A word wider than a whole line (a long hash at 200%), words or links with "@", numbers broken behind "/", and text with embeddings or nested isolates of its own. These are drawn as before.

**3. Cards as triangles** (`type/feature` `area/ui` `priority/p2`)
Only if S-6b says that variant 2 is well below variant 1. Edges would differ by at most 3 of 255.

**4. Clean clone, `docs/acceptance/M0.md`, image goldens** (`type/chore` `area/tools` `priority/p2`)
A build from a clean clone was not proven, the record of acceptance does not exist, and there is no golden image.

## For Blood upstream (issues only, never a pull request; the owner posts)

- `D-33/upstream-issue.md`, with its patch. **After** the S-6b run, with the table filled in.
- `D-34/upstream-issue.md`. The patch beside it is a sketch: it makes 83 lines wrong that are right today, and the issue says so.
