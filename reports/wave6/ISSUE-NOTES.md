# Wave 6: notes for GitHub issues

Applied 2027-01-01: #22 updated with S-6c phone results; #180 updated with P-13 phone results; #171 updated with offline state; #183 (probe log line truncation) was filed and fixed in code (`PROBE_LINE=640`, guard self-test). New issues from this wave: #184 no-break-space-only message, #185 Persian digits in number fields, #186 blank free-text answer. Existing #178 is the cards-as-triangles owner decision. Reports/decisions updated with the phone results.

| Issue | Update | State |
| --- | --- | --- |
| Slow filled cards, S-6 (D-33) | Found in Blood's code: with 3 images every frame waits until the GPU has finished the one before, so the GPU stands still for 1.6 to 2.5 ms a frame. The figures of S-6b were too good: today's product loses 19% of the refreshes at 60 Hz, not 2.71%. Three upstream patches with tests and spike S-6c are ready (D-132) | Stays open, `priority/p0`; needs the phone, then upstream |
| #180 Measure P-13 | `tools/measure/widget` is built and tested on the host (D-133) | Stays open until one run on the phone |
| #171 Attention widget | `calm`, `offline_stale` and the new case `offline` put each state on a phone | Stays open; `PHONE.md` §3 |
| #174 S-3 | The commands are right. The widget beside the view is a question of its own: proven on the host, spike S-3w built (D-134) | Stays open |
| #167/#168 S-4 | Text, selection and sending are exact on the host for mixed Persian and English. Caret, handles, keyboard, paste and TalkBack need the phone. Check which of the two issues is S-4 | Stays open |
| #172 Measurement tools | P-5 in the product takes its gaps from vsync to vsync and does not have the fault of S-6b | No change |

## New issues

1. **Cards as triangles, if upstream takes long** (`type/feature` `area/ui` `priority/p1`). S-6b met the condition of D-127: 18.4 → 8.8 ms on the GPU, 0.4% lost at 60 Hz. Edges differ by up to 3 of 255. Needs the owner (D-05).
2. **A message of only no-break spaces or zero-width joiners can be sent** (`type/bug` `area/core` `priority/p3`). The check for blanks knows only ASCII.
3. **Persian digits are refused in number fields of a form** (`type/bug` `area/core` `priority/p3`).
4. **A required free-text answer of only blanks is accepted** (`type/bug` `area/core` `priority/p3`).

Fixed here and not opened: the selection in a hidden field (password) stood at the wrong dot for Persian letters and emoji.

## For Blood upstream (the owner posts, issues only)

- `D-33/upstream-issue.md` with three patches. It replaces the draft of wave 4. Best after S-6c.
- Small, to check first: `Editor.declare` in `pkg/ui/android/editor.blood` seems to have the same mismatch of selection and dots.
