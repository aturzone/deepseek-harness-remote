# Wave 8: notes for GitHub issues

Applied 2027-01-01: #22 updated with wave 8 phone results (60 Hz + patches P-5 PASS 0.00–0.36%; 120 Hz still 51–52% over / 26% missed, late starts behind previous present; without patches 60 Hz 10.8–12.9%). #183 fixed and logs now saved. New issue for other non-virtual lists: #188. Branch team/wave8 is merged into main (commits 44c16b1, 1e05ecd, 2b43c36, 66bd2a9); team/blood-patches stays unmerged.

| Issue | Update | State |
| --- | --- | --- |
| #22 Engine, D-33 | The product's own scroll cost is found: the transcript kept all 1,000 messages in the tree (5,888 nodes), and Blood walks every node in every frame. Now only rows near the screen are laid out (D-138): a scroll frame takes 57 µs instead of 1,388 µs **on the build host**, and draws exactly the same. Four probe APKs are ready for P-5. **Not measured on a phone**; `team/blood-patches` stays unmerged | Open, `priority/p0`, needs the phone |
| #183 Probe lines | `frames scroll` saves its log and splits each frame into start, Blood and hand-over; `frames split LOG` reads a log again. Formula and gate unchanged | No change |

## Worth an issue of its own

- **Other long lists are not virtual** (files, changes, search results, sessions). They have the same cost per node. None is part of an M0 gate. `area/ui`, suggested `priority/p2`.
- **TalkBack past the edge of the laid-out rows** is untested (`PHONE.md`, last look). If it stops there, that is a bug of this change and blocks it.
- **Upstream (Blood), optional:** a frame that only scrolls walks all nodes, also those clipped away. Our change avoids it, so this is a remark and not a blocker. Nothing is drafted or posted.
