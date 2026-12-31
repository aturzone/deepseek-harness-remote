# Wave 5: checking the Attention widget on the phone

Partial run 2027-01-01: steps 1, 2, 3, 4, 5, 8, 18 and clean release first run passed on Xiaomi 2209116AG / MIUI launcher; see `docs/acceptance/2027-01-01-wave5-qa.md` for evidence and the exact list of what remains. The rest is still to run. Use Agent Phone, never raw adb. Write device, Android version, launcher, build id and APK SHA-256 with every result. Note: ADB install of a new package failed with MIUI `INSTALL_FAILED_USER_RESTRICTED`; installing through the MIUI package installer UI worked. Adding the widget: long press an empty home area → Widgets → OpenHub → long-press the 4×2 card.

## Install

1. `dist/openhub-0.0.15-sample.apk` for sample data, `dist/openhub-0.0.15-release.apk` for the app without it. Both are signed with the throwaway key of this computer.
2. **Before opening the app**, add the widget: long press on the home screen, Widgets, OpenHub, 4×2.

## Steps

| # | Do | Expect |
| --- | --- | --- |
| 1 | Widget added, app never opened | A dark island: "OpenHub", "Open the app to see what needs you". No claim about sources |
| 2 | Open the sample app, wait for the Hub, press Home | Within a second or two: the count of requests, "As of" with day and time, and the badge "Sample data" |
| 3 | Press the head of the widget | The Hub |
| 4 | Press a row | That session; Back leads to the Hub. **No row and no place answers a request** |
| 5 | In the app: Settings, Light, press Home. Then Dark | The widget follows |
| 6 | Set an own accent for light and for dark, press Home in each | The small tile of the mark has the colour **only while nothing needs you** (step 9); otherwise it is ink |
| 7 | Settings, System. Switch the phone between light and dark without opening the app | Android 12 and later: at once. Older: at the next painting |
| 8 | Persian | Mirrored; Persian words, digits and dates; Persian letters are joined; no word cut although there is room; titles that mix scripts in the right order |
| 9 | Release build with a real server and no open request, press Home | "Nothing needs you" and the time |
| 10 | Stop the server, open the app, wait until the Hub says it is not connected, press Home | "Not up to date" or the last count, and "Last heard" |
| 11 | Answer the only request and press Home at once | After the answer has arrived the widget no longer counts it |
| 12 | Remove all sources, press Home | "No sources yet" |
| 13 | Resize to 3×2, 4×1 if the launcher allows it, 5×3; rotate the launcher | Whole rows only, corners not cut twice, presses still hit the row that is seen |
| 14 | Font size of the phone at the largest | Fewer rows, nothing cut in half, time and badge still there |
| 15 | TalkBack over the widget | The whole, then each row: title, state, source |
| 16 | Type a password on Connect, press Home, press the widget, open Connect | The field is empty |
| 17 | Force-stop the app, restart the phone | The old picture, or a new one with its old time. Never a blank island for good |
| 18 | Install the release over the sample build, open nothing | No sample data after the next painting |
| 19 | Android 16: try to put the widget on the lock screen | Write down whether it is offered; it shows titles (D-131) |

## Measure

- P-13, at most 100 ms, a gate of M3: from the broadcast to `updateAppWidget`, from a killed app and with the app alive. S-2 already took 129 ms before measuring and painting. There is no tool for it yet.
- P-7: the app at rest still draws no frame after the widget was added.
- Read the crash log after step 2 repeated 20 times quickly (app to Home and back). It runs the view and the headless Blood side by side, which is only thinly proven (S-3).
