# Wave 3 report: version 0.0.15

2026-12-31. Tree: `/home/atur/Workspace/openhub-teams/lead-wave3`, on top of `d3d4536`. Nothing is committed or pushed.

**خلاصه:** کرکترها حالا دقیقاً همان Eye Tracker هستند، تخت و با دو چشم، و صفحهٔ Appearance از نو ساخته شد. کارت گام‌ها در گفتگو (Action node)، کلید مایع با شکل مربع گرد و جستجوی Seek هم با Blood ساخته و در برنامه گذاشته شدند. انیمیشن تغییر حالت رنگ دیگر در هر فریم کل صفحه را از نو نمی‌سازد. همهٔ تست‌ها سبزند، ولی **هنوز روی گوشی اجرا نشده** و رفتن لگ را باید روی گوشی دید. تایم‌لاین کامل در `docs/plans/CORE-TIMELINE.md` است.

**Not run on a phone.** Image goldens could not run on this computer either. The pictures are made from the real code by a renderer of our own that is not part of the app.

## 1. What changed

| Request | Result | Where it is used |
| --- | --- | --- |
| Characters exactly like Eye Tracker | Flat body, two eyes on a turning ball, lean, follow, blink, change of body. Cube, pill, hexagon, ball, flat hexagon; slanted, dots, squares; white. The wave 2 look is gone (D-120) | Hub rows, session title, source page, Appearance |
| Action node | Card with overlapping discs; its controls come out of the corner one after another (D-121) | Every group of steps in a chat. Its controls: show steps, output, the session it started, its picture. Only those that the source really offers |
| Liquid toggle, curved square | One drop that stretches with its speed, follows the finger, and is decided by the middle (D-122) | All five switch rows |
| Seek | The icon grows into the field as one object (D-123) | Search sessions, Files, Tools, Commands, Models, Agents, Archived |
| The lag | See §2 (D-124) | Settings choices, small choices, filters |
| Next version | `0.0.15`, `version_code` 2 (D-125) | APKs in `dist/` |
| Timeline | [CORE-TIMELINE](../../lead-wave3/docs/plans/CORE-TIMELINE.md) | Linked from README and ROADMAP |

Automations do not use the action node: they have no steps in the app today.

## 2. The lag

**Found:** the pill was moved by a number that made the app draw the whole screen again in every frame. The slide was also very short, 0.18 s, with jumps of up to 21.7 dp.
**Fixed:** the toolkit moves the pill, and the app draws once. The slide now takes 0.457 s. Requests that wait are no longer copied in every frame.

Change of the colour mode, build computer, release build, measured again on the final tree:

| | Before | After |
| --- | --- | --- |
| Frames in which the app was drawn | 19 of 19 | **1 of 35** |
| Allocations a frame | 139 | 29 |
| Memory a frame | 37.7 KB | 8.0 KB |
| Largest step | 21.7 dp | 9.6 dp |

**Not proven:** that this is all of the lag you see. A frame took only about 0.2 ms here even before the fix. On the test phone, filled cards cost about 30 ms a frame for a cause that is still unknown (D-33). That is not fixed and may show here too.

The switch (49 frames, about 0.04 ms each here) and the controls of a step (36 frames, 0.11 to 0.16 ms) still draw while they move. Both end by themselves and are recorded as exceptions.

## 3. Where it differs from Bencho

| Block | Difference | Why |
| --- | --- | --- |
| All | OpenHub's greys and your colour; press instead of hover; mirrored in Persian | Product, phone |
| Eye tracker | A hairline around a white body on a light ground. No spoken lines and no random glances | It could not be seen; a session has no mood |
| Eye tracker | The change of body starts a little softer | The toolkit has springs only |
| Action node | Neutral discs with the sign of the step. No growth to 1.12 under the finger: it dims | One ink; Blood has no pressed scale |
| Toggle | Curved square, as you asked. 64 × 32 instead of 92 × 46, a hairline while it is off, and the state changes on release | It stands in a row; a change can go to a computer |
| Seek | As wide as the column, at most 360. A cross to clear | Long names; a phone has no Escape key |
| Action node, Seek | Passes its mark by 3.2% instead of 5.1% | Closest fit to the whole path |

**The "goo":** the current source of Liquid toggle no longer has a goo filter. It is one stretching drop, and that is what was built.

## 4. Blood in the repository

Counted by `tools/count` after this wave:

| Language | Files | Lines |
| --- | --- | --- |
| **Blood**, the app | 182 | 51,556 |
| **Blood**, tests | 52 | 20,597 |
| Java, platform shim and its tests | 49 | 6,599 |
| C | 2 | 73 |
| Python, build and rules only | 20 | 2,188 |
| **JavaScript, TypeScript, HTML, CSS** | **0** | **0** |

- The app is Blood: every screen, component, state and adapter. Before this wave there were 229 files with about 71,600 lines.
- The brief said 7 Python files. There are 20: 6 with the ending `.py` and 14 checks without one.
- GitHub's language bar does not know Blood, so it shows only the others. That is why it looks like there is none. The README now has this table.

## 5. Timeline in short

| Phase | Expected | Range |
| --- | --- | --- |
| M0 accepted on your phone | 29 Jan 2027 | 15 Jan to 26 Feb |
| M1 Hub, M2 Session | 12 Feb, 5 Mar | to 23 Apr |
| M3 alerts, widgets, first public release | 2 Apr | 26 Feb to 4 Jun |
| M4 OpenCode, push, read aloud | 23 Apr | 12 Mar to 2 Jul |
| **M5 gateway: Claude Code, Codex, Gemini, agent mesh** | **25 Jun** | 23 Apr to 1 Oct |
| M6 tools and flows, M7 voice, M8 spaces | 13 Aug, 15 Oct, 3 Dec | to May 2028 |

The critical path starts with two faults in the drawing engine (D-33 slow cards, D-34 mixed text) and your acceptance on the phone. Without a way around both there is no date for M0.

## 6. Checks on the final tree

| Command | Result |
| --- | --- |
| `tools/check fast` | Passed: Java 133, Blood 563, component frames 243, app frames 66, SQL, guards |
| `tools/check golden` | Component and app frames passed. **Image goldens not run**: no renderer on this computer |
| `tools/check` | Passed |
| `tools/build sample` | `openhub-0.0.15-sample.apk` |
| `tools/build release` | `openhub-0.0.15-release.apk`, 5.2 MB, signed with a throwaway key: not for publishing |

Logs are beside this file. If the phone has a build with another key, Android refuses the update until the old one is removed, and its data goes with it.

An independent reviewer read everything against the four sources. It found five faults, all fixed, four of them with a test: controls that stayed out after leaving, a switch that jumped when taken on its way, rows that swapped their switches while searching, a search field that vanished while still active, and a search that unfolded lists without a limit. The limit has no test of its own.

## 7. Not proven

- Everything on a phone: smoothness, touch, keyboard hand-over of the search field, Persian typing, spoken TalkBack.
- TalkBack reads the controls of a step before their card ([ISSUE-NOTES](ISSUE-NOTES.md) 2).
- Faces of sessions without a chosen look change once with this version, because the list of bodies got shorter.

## 8. Pictures to look at first (`previews/`)

| Picture | Shows |
| --- | --- |
| `compare-*.png` | The original on the left, ours on the right |
| `characters-states-dark.png`, `characters-shapes-light.png` | All states and shapes |
| `appearance-light.png`, `appearance-persian.png` | Appearance |
| `chat-light-open.png`, `chat-dark-fa-open.png` | Step cards in a chat |
| `switch-and-choice-in-flight.png`, `switch-source-light.png` | The switch moving, and in the app |
| `seek-steps-light-dark-fa.png`, `seek-screens-light-fa.png` | Search opening, and in the app |
| `settings-dark.png`, `hub-rows-light.png` | Settings and Hub |
