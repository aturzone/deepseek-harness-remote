# OpenHub wave 2: report

2026-12-31. Tree: `/home/atur/Workspace/openhub-teams/lead-wave2`, base `1a08494`, **nothing committed or pushed**. No GitHub call was made. **Nothing was run on a phone.**

## 1. In short

- The status donut and the characters were thrown away and built again. "Appearance" is a new page.
- The other items of wave 1 were audited by one agent, corrected, and reviewed by another.
- All required checks pass, and both APKs are built (§5).
- The pictures come from the real code through a renderer on this host, not from a phone.

## 2. Look at these first

In `previews/`:

| Picture | Shows |
| --- | --- |
| `donut-all.png` | 3D, a chosen slice, flat, light, on the way from flat to 3D, Persian. Single pictures: `donut-*.png` |
| `appearance-all.png` | The studio: dark, light, red gel, Persian. Single pictures: `appearance-*.png` |
| `characters-states-dark.png`, `-light.png` | Six bodies in seven states |
| `characters-materials-dark.png`, `-light.png` | Matte, gel and wire in white, black, yellow, navy, red |
| `characters-gel.png`, `characters-outline.png` | Every body and state in the two other materials |
| `characters-row-size-*.png` | The size of a row on the Hub |
| `characters-motion.png` | Single frames of the movements, from left to right |
| `hub-dark.png`, `hub-light.png`, `hub-fa.png` | The whole Hub |
| `handoff-review.png` | "Send to another agent" before sending. Taken before the last corrections of that page |

Text widths in the pictures are estimated, so a line may run a little too far, and a hint in a field sits on its left edge.

## 3. What was wrong, and what it is now

| | Rejected | Now |
| --- | --- | --- |
| Donut | Small flat ring, six textures, a weak tilt | Thick ring with walls, light, rounded corners and a shadow. The chosen slice is picked up, the others go dim, the number rolls. A 3D and Flat switch; the ring turns while it changes. Legend with count and percentage. 3D is the default |
| Characters | White shapes made of lines, crossed eyes, a desk | Modelled bodies in three materials. Eyes on one turning ball, so the far eye narrows. States by a slate, a dock, a hand, a page, a broken corner or a hollow |
| Appearance | A long form | The figure stays on its stage while the choices scroll. Seven states to try, four tabs, choices shown as real figures, eyes that follow the finger |
| Why it looked cheap | Lines and flat fills | A mesh whose corners each have a tone (`core/ui/mesh.blood`, D-119), all in Blood |

**The eight items of wave 1**

| Item | Changed in wave 2 |
| --- | --- |
| 1 Deferred parts | No fault found |
| 2 Gateway draft | `OGP-V1.md`: order of pairing, when the six digits appear, what the digest covers, rotation of tokens. Open fields are listed |
| 3 Send to another agent | A late new session can no longer change the target. Folder shown, and age for twins. A prompt that may have arrived is never called "not sent", for both adapters. Secret check: more forms, fewer false alarms, linear time. Warnings lead to their line |
| 4 Links, OpenTunnel | The text about its certificate |
| 5 Alerts | Q-4 points to D-114 |
| 6 Donut and characters | Rebuilt |
| 7 Secrets over `http` | No fault found in the rule |
| 8 DSH settings | No fault found in the rule |

Also fixed: the Hub said "Nothing needs you" while a session was waiting for the user (I-10).

## 4. Decisions

- **New, D-119:** bodies with light, for the donut and the characters only. It allows two exceptions: they are not flat (DESIGN §2), and they allocate while they move (PERFORMANCE §5).
- **Revised:** D-108, D-109, D-111, D-112. The rules you gave stay: white by default, any colour, a name, only on this phone, colour never tells a state, only real states.
- **Attribution:** "Budget Donut" and "Eye Tracker" by Bencho (MIT) are named as art direction. Their source was read. No code or asset was copied.
- Percentages are rounded one by one, so equal counts look equal. The sum may be 99 or 101.

New files: `core/ui/mesh.blood`, `core/ui/matter.blood`, `core/ui/components/rolling.blood`. Deleted: `core/ui/system/line.blood`. The full list is in `git status`. No Java, C or vendored file was changed. The schema stays at 8.

## 5. Checks

Run one after the other on the finished code:

| Command | Result |
| --- | --- |
| `tools/check fast` | passed |
| `tools/check golden` | component and app frames passed; **image goldens not run** |
| `tools/check` | passed |
| `tools/build sample` | `dist/openhub-0.0.14-sample.apk`, 5,342,319 bytes, throwaway key |
| `tools/build release` | `dist/openhub-0.0.14-release.apk`, 5,219,439 bytes, throwaway key |

Logs: `check-*.log` and `build-*.log` in this folder. The APK budget is 6 MB (P-9).

| Suite | Wave 1 | Now |
| --- | --- | --- |
| Java | 133 | 133 |
| Blood | 548 | 563 |
| Component frames | 208 | 232 |
| App frames | 51 | 55 |
| SQL statements | 64 | 65 |

**Image goldens were not run.** This host lacks their renderer, so no test compares looks; the pictures were judged by eye.

## 6. What remains

- **The phone:** everything in §7.
- **Speed:** not measured on a phone. A figure in a row has up to 448 triangles (aim 220), a large one up to 2,534 (aim 1,900), the donut under 4,000.
- **Small flaws seen:**
  - On Outline, an eye touches the wire in a few poses (Tile in the queue, Dome when failed).
  - A tiny speck is left in the light, small, broken gel Drop.
  - The dock is see-through for a moment while it leaves.
  - At 320 dp the Hub title nearly touches "Sample data".
- **Send to another agent:** two sessions with the same name, folder and age still look alike. Not tried between two real servers. Pictures and files cannot be sent.
- **Not verified:** web sources behind the OpenTunnel and push reports (the proxy refused connections), and Persian by a native reader.
- **OGP-V1** is still a draft; its open fields block the gateway gate.
- **A slip of ours:** helper agents wrote pictures and a script into the shared `/tmp`. `/tmp/sheet.py`, `/tmp/s1.png` and `/tmp/z.png` already existed, were overwritten and cannot be restored. We do not know whose they were. Others there, such as `A.png` to `H.png`, are ours or may have replaced files too.

`build/ws`, `build/lead`, `build/art` and `build/audit` hold helpers and clones. They are ignored by git and can be deleted after the merge.

## 7. Phone checklist

1. Hub with five or more sessions: arrival of the ring, press a slice, its wall, its legend line, the middle.
2. Start a scroll with the finger on the ring. It must scroll.
3. 3D to Flat and back, quickly, several times. Restart: the choice is kept.
4. Scroll a Hub with ten figures and watch for lost frames. At rest nothing may be drawn.
5. Appearance: every body, eyes, surface; change them quickly; drag a finger over the stage; open the keyboard in Name; any colour, also black in dark and white in light.
6. Real states: working, queued, needs you, new reply, failed, source switched off.
7. All of it in light, dark, Persian, 200% text, large display size, TalkBack and reduced motion.
8. Send to another agent between two servers, both ways, to a new session, and with the network cut while sending. Type a password and try a screenshot.
9. Update over an installed 0.0.14 with real data.
