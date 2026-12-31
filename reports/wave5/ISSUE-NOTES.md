# Wave 5: notes for GitHub issues

Applied to GitHub 2027-01-01: #171 updated with the partial real-launcher phone run and moved to status/phone-qa; #15 updated with integrated check and remaining blockers. New issues: #179 (overdue-rest dead connection, fixed in wave 5; test covers OpenCode only), #180 (measure P-13), #181 (Android 16 lock-screen titles), #182 (save while activity destroyed). Partial phone results: `docs/acceptance/2027-01-01-wave5-qa.md`.

| Issue | Update | State |
| --- | --- | --- |
| #171 Attention widget | Built: display list, layout, headless run, host, painter, presses (D-131). Host tests green; **partial real-launcher phone run passed** (add, unknown/needs-you/sample badge, dark/light, en/fa, head/row taps, release-over-sample empty, clean release start) | Stays open for the remaining checklist (`PHONE.md`: calm/stale, System/accent, resize, 200%, TalkBack, P-13, S-3) |
| #15 M0 | Its last missing piece of code exists. The gate of steady scrolling (S-6), the input checks of S-4, S-1, S-3 and the owner's acceptance are still open | Stays open |
| #172, #173, #174, #176 | Untouched. S-3 matters more now: the view and the widget can run Blood at the same time | Open |

## New issues to open

1. **An overdue rest kept a dead connection "live"** (`type/bug` `area/adapter` `priority/p1`). After the phone slept with the app in the background, `Resume` threw away the time to rest, so the Hub showed the old connection as live until the transport noticed. Fixed here in both adapters, with a test for OpenCode through the runner. Existed before this wave.
2. **Measure P-13** (`type/chore` `area/tools` `priority/p2`). No tool measures a widget repaint; the budget is at risk.
3. **Titles on the lock screen, Android 16** (`type/bug` `area/android` `priority/p2`). `not_keyguard` needs a newer SDK than the pinned 35. To be checked first; it is from memory.
4. **Saving while the activity is destroyed** (`type/bug` `area/android` `priority/p3`). `Bridge.detach` cancels open database work, so the last save of anything can be lost when Back closes the app on Android 10 and 11. The widget is painted again at that point, but a cancelled write is not repeated. Not reproduced.

## For Blood upstream (issue only, the owner posts)

Text measurement without a window. With handle 0 the toolkit answers with fixed widths. Wanted: the platform's fonts and shaping, as with a window. Our way round is `widget.measure` (D-131).
