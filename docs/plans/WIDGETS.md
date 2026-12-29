# Home-screen widgets

Three Android widgets show the current server of the native client. They are drawn with `RemoteViews` from the `Store` and need no other library. This page describes what is built; [VNEXT-PLAN.md](VNEXT-PLAN.md) B.8 is the older plan and differs in the refresh button, the periodic update and the actions.

| Widget (name in the picker) | Size | Shows | Taps |
| --- | --- | --- | --- |
| `WidgetServer`, **DSH server** | 2×2, resizes from 2×1 to a wide form | Mark, name, state, needs-you / running / failed / idle counts, `Updated 14:32`; the wide form adds the last session and **+** | Server; the needs-you line opens the first such session |
| `WidgetRecent`, **DSH recent sessions** | 4×2, from 180×110 dp to 420×250 dp | Mark, name, state, refresh button, newest sessions with state dot, title, workspace and time | Header opens the server, a row its session |
| `WidgetActions`, **DSH quick actions** | 4×1, from 110×40 dp to 420×80 dp | Up to four buttons | See [Actions](#actions) |

All widgets follow the current server of the app. There is no choice per widget.

## Parts

| File | Job |
| --- | --- |
| `WidgetProvider`, `WidgetServer`, `WidgetRecent`, `WidgetActions` | The receivers that Android calls. They pass all work on |
| `WidgetRefresh` | Receiver of the refresh button |
| `WidgetUpdater` | Follows the `Store`, saves the snapshot, draws, reads the server |
| `WidgetSync`, `WidgetFetch` | When a server may be read; one read of its session list |
| `WidgetSnapshot` | Builds, saves and parses `widget.json` |
| `WidgetRenderer`, `WidgetLook`, `MarkBitmap` | Views, colors and server marks |
| `WidgetIntents`, `Links` | Writes links for the widgets; checks links that arrive |

`WidgetLook`, `WidgetSync` and `WidgetFetch` import no Android class. The receivers load neither WebView, Blood nor `libdshremote`.

## Data flow

```
Book ──► Store ──► WidgetSnapshot (widget.json) ──► WidgetRenderer ──► launcher
           ▲
           └── HarnessHost (app is shown) or WidgetFetch (app is not shown)
```

1. **Source.** Server, sessions, state, appearance and theme come from the `Store`, which mirrors the Book. The Book field for appearance and themes is mirrored as the key `ui.appearance`; the database schema did not change. A receiver mirrors the Book first, so it also works in a new process.
2. **Snapshot.** `filesDir/widget.json` holds up to 4 servers and 8 rows each. It has session titles and host names, but no address path, cookie or token. The mark is saved as 25 digits because it is made from the full address. The file is deleted with the last widget.
3. **Counts.** Every session is in one group, with the rules of native Home: needs you, running, failed, unread, idle. Archived rows, sub-agents and blank rows are left out.
4. **Updates while the app runs.** Changes that the user made (server, appearance, theme) are drawn after 150 ms. Other changes wait for a pause of 2 s, at most 10 s, and draw at most every 30 s. Nothing is drawn when the snapshot is the same.
5. **Updates while the app is closed.** Android calls the widgets every 30 minutes (`updatePeriodMillis`, the shortest period it allows), after a restart, after an app update and after a resize. The call draws the saved data first. It then reads the current server if it is native, a network is there, the app is not shown and the last read is 10 minutes ago.

There is no alarm, job or service, so the app needs no new permission.

**Threads.** Snapshots and drawing run on the thread `DshWidgets`, a read on `DshWidgetRead`. Receivers use `goAsync()` and finish after 8.5 s at the latest, because Android stops them after 10 s. An answer that comes later is still saved if the process lives. While no widget is placed, a change of the `Store` costs one check and no file.

## States

| Situation | Widget |
| --- | --- |
| Just placed | "Loading…" (`widget_loading.xml`), without sample data |
| No server | "Connect to your computer"; a tap opens the scanner |
| Signed out | "Sign in again"; the saved sessions stay, a tap opens the sign-in of the server |
| Server not reachable, or error | "Offline" or "Error", with the saved sessions and the time of the last answer |
| Phone without a network | A periodic update changes nothing; the refresh button shows "Offline" |
| Last answer is older than 40 minutes | "Not checked lately" in place of "Online" |
| Server without sessions | "No recent sessions" |
| Server removed | The next server, or the empty state |

Sample text is only in `previewImage` and `previewLayout`, which the picker shows. The first update replaces every sample. `scripts/make_widget_previews.py` writes the three images (needs Pillow).

## Appearance

Obsidian, DamDast and Night mint come from the Book. `WidgetLook` has their colors from `core/tokens.blood`; backgrounds, buttons and rows have one drawable per appearance. The tile under a mark is dark in all three, because the dots of a mark are light. `WidgetRendererTest` checks that text has a contrast of at least 4.5:1. The harness of a server (Claude Code, OpenCode) is named next to the host in the wide form.

Every tap target has a content description that says name, state and time in words, so no information is only a color.

## Actions

| Button | Shown for | Does |
| --- | --- | --- |
| New | Native server that is signed in | Opens the app on a new session |
| Refresh | Native server that is signed in | Reads the sessions without opening the app |
| Open | Any server | Opens the server |
| Scan | Always | Opens the QR code scanner |

At most two buttons fit below 150 dp, three below 210 dp, otherwise four. Search and Dictate have no button: the native client has no search screen, and [voice typing](VOICE.md) starts only with a tap in an open session.

## Links

A tap sends an explicit, immutable intent to `MainActivity`: `dshremote://open|new|scan?server=<id>&session=<id>`. The manifest has no intent filter for the scheme.

- `MainActivity` is exported for the launcher, so `Links` reads each intent as hostile. The server must be saved, ids have a fixed form, and `new` needs a random token of this installation. Any other intent only opens the app.
- `onCreate` handles a cold start and `onNewIntent` a running app. A restored activity does not follow its old link again.
- Java posts the event `ON_LINK` (20) with action, server and session. `Model.follow_link` in `core/model.blood` closes panels and pages that cover the screen and goes to the target.
- A session or a new session is opened after the sign-in is checked. If the user has to sign in, that comes first and the target follows.
- A server that uses the web view opens its page. The page cannot be told which session to show.
- A removed server gives no target.

All four receivers have `exported="false"`. Android itself can still send to them, and no other app has a reason to. `scripts/check-apk.sh` checks this in the APK.

## Limits

- Data is not live while the app is closed. Android can delay the 30-minute update in Doze, and some phone makers stop it for apps in the background.
- Only native servers can be read from a widget. The counts of a server that uses the web view are the last ones the `Store` has.
- A read uses the saved sign-in of the native client. Taking over a sign-in from the web view happens only in the app.
- Session titles are on the home screen unless **Hide session titles** is on in the settings. The saved list holds the choice (`hide_titles`), and `NativeBridge` copies it to `Settings.KEY_WIDGET_HIDE_TITLES`, which redraws the widgets.
- A refresh that takes longer than 8.5 s stops showing "Updating…" and shows the old state until the next update.
- Uploaded server images are not used; the mark is always the dot pattern. Corners are approximate before Android 12.
- Nothing here was tested on a phone or with a real launcher. The tests cover the logic, not `RemoteViews` on a device.

## Tests

- `scripts/build-apk.sh` runs `WidgetSnapshotTest`, `WidgetRendererTest`, `WidgetSyncTest`, `WidgetFetchTest`, `MarkBitmapTest` and `LinksTest`, and checks calls against API 28.
- `scripts/check.sh` runs `android/tests/widget_resources_test.py` (manifest, widget sizes, views that `RemoteViews` allows, no sample text while loading, unused resources) and the Blood tests of `follow_link`.

## QA on a phone

1. The picker shows three widgets under DSH Remote with name, description and preview.
2. Place each widget without a server: "Connect to your computer", and a tap opens the scanner.
3. Add a native server and sign in. The widgets show its mark, name, "Online" and the same counts as Home.
4. Tap the server, a session row, the needs-you line, **New**, **Open** and **Scan**: with the app closed, in the background, and on another server.
5. Close the app from the recent apps, start a session on the computer, tap **Refresh**. The counts change and the app does not open.
6. Tap **Refresh** in airplane mode ("Offline"), and with the server stopped. The old rows stay.
7. Sign the phone out on the server, then **Refresh**: "Sign in again". Tap a row, sign in, and that session opens.
8. Switch between Obsidian, DamDast and Night mint. All widgets follow at once. Read them on a light and a dark wallpaper.
9. Resize each widget from the smallest to the largest size, and turn the phone. No text is cut in the middle of a line.
10. Restart the phone. The widgets show the saved data without opening the app.
11. Leave the app closed for an hour. "Updated" moves on by itself, or the state says "Not checked lately".
12. Remove the current server in the app. The widgets change to the next server or to the empty state.
13. With TalkBack, each target reads its name, state and time.
14. Do steps 1, 4 and 5 on Android 9 and on Android 14 or 15, and on a Xiaomi or Samsung launcher.
