# DSH Remote

DSH Remote is an Android app for using DeepSeek Harness (DSH) on your computer from your phone. It keeps a list of your DSH servers, signs in with the QR code or login link from DSH, and shows the full DSH interface.

Version 0.0.13 is a preview. It is not an official DeepSeek product.

## Features

- Several DSH servers in one list, with the active one marked. Add, rename, edit and remove servers, and tap to switch.
- QR code scanner for the code in DSH under **Settings → Remote connection**, with a torch button.
- Add a server by address or login link, by hand or from the clipboard.
- A login link is opened once and never saved. Only the clean address (`scheme://host[:port]/path`) is kept.
- The complete DSH interface, including file uploads, downloads, voice input and sign-in pages of an access proxy.
- The pages of the last three servers stay open, so switching back is immediate.
- Layouts for small phones, tablets and landscape; wide windows show the sessions and the open one side by side. Follows the system font size and has labels for TalkBack.
- Optional app lock with the screen lock of the phone, and **Share to session** for text from other apps.

## Install

You need an arm64 phone with Android 9 or later and Vulkan 1.1.

1. Get `dsh-remote-0.0.13.apk` from the [releases](https://github.com/aturzone/deepseek-harness-remote/releases), from the artifacts of a [CI run](https://github.com/aturzone/deepseek-harness-remote/actions), or [build it](#build).
2. Compare its SHA-256 with the `.sha256` file next to it.
3. Open the APK on the phone and allow the installation when Android asks.

> **Preview signing key.** The APK is signed with a key that is published in this repository, password included. Anyone can sign an APK with it, and Android would accept that APK as an update of this app. Install only files whose source you trust. A public release needs a private key; Android then requires removing the preview first.

## Use

1. On the computer, open DSH and go to **Settings → Remote connection**.
2. Create a QR code, or copy the access address or login link.
3. In the app, tap **Scan QR code**, or tap **Add server** and paste the link.
4. If your server shows a sign-in page first, complete it. On **Connect to this Host**, approve the phone on the computer.

The system Back gesture goes back one page in DSH and then returns to the server list. The **⋯** button of a server reloads its page, opens it in the browser, or edits or removes the server.

Removing a server also deletes its cookies from the phone, unless another saved server has the same host. To end the phone's access on the server, sign the device out in DSH under **Settings → Remote connection**.

## 0.0.3 native panels and motion

- **In-page server drawer and quick panel.** The 0.0.3 dock translates the opaque Blood surface instead of hiding it, so native panels slide over the live DSH page without resizing or reloading it. Swipe from the left edge to open **Servers** (switch server, add, scan QR, edit or remove); swipe from the right edge for **Quick actions** (reload page, copy server address, switch server, add, scan). The scrim tap and system Back close an open panel. A server switch opens the target page without leaving the app.
- **Motion foundation.** New DSH-token icons, server-face motion helpers, skeletons, scanner sweep, voice waveform helpers and spring/breath primitives (`core/motion.blood`, `server_face.blood`, `skeleton.blood`); the home mark breath rests after ~10 s instead of drawing every vsync forever.
- **Groundwork:** persistent SQLite store (`Store`, schema v3), the native harness transport (`DshHttp`/`DshSocket`/`DshLogin`/`DshClient`), and the Telegram TinyASR voice engine (`vendor/tinyasr`, GPL-3.0-or-later), which [voice typing](#voice-typing) now uses. The app is licensed GPL-3.0-or-later (see `LICENSE` and `NOTICE.md`/`licenses/`).

## 0.0.5 native DSH client preview with harness identities

Server options now include **Open native client (preview)**: a native Blood sign-in flow (address/login link/QR, gateway user+password, DSH login-code screen) and a native cache-first Home with Needs you / Running / Workspaces / Sessions, backed by the native DSH HTTP/WebSocket transport, Store v3 cache and CookieBridge. The WebView path remains available as fallback ("Open web view instead" / "Use the web view for this server"); sessions open in a native chat with approvals, questions, saved transcripts and an outbox (see [docs/plans/N2B.md](docs/plans/N2B.md)).

## Appearances of the native client

The native Home, sign-in and session screens come in three appearances: **Obsidian** (neutral dark, the default), **DamDast** (warm paper with mint) and **Night mint**. Open the picture button in the header of Home, or **Appearance and harness** in the menu of a server or session. The choice applies at once and is kept. Home also shows a summary ring of the sessions, the harness of the server and tiles for switching servers. Colors, widgets and limits are in [`docs/plans/DESIGN-SYSTEM.md`](docs/plans/DESIGN-SYSTEM.md).

## Settings, start and notifications

**Settings** is in the menu of a server on the native screens and in the appearance sheet of Home. Each choice applies at once and is kept.

| Setting | Effect |
| --- | --- |
| Appearance | Opens the appearance sheet. |
| Motion | Follow the system (default), always on, or reduced. |
| Hide session titles | Widgets and notifications show the state instead of the title. Off by default. |
| App lock | Asks for the screen lock of the phone each time you come back. Off by default. |
| Prepare at start | On by default. While the server list is open, the app reads the saved rows of the current native server and connects to it, so Home opens with its rows and usually live. |
| Notifications | Off by default. Android 13 and later ask for permission when you turn it on. |
| About and licenses | Version, licenses and links to the projects. |

The early connection starts after the first frame and only with a saved native sign-in. It ends when you leave the app, open a web page or choose another server. A server that wants a new sign-in or cannot be reached is left alone until you open it, or, if it could not be reached, until you come back to the app.

A notification says that a session waits for you, has finished or has failed. A tap opens the session. It names the server and, unless you hide it, the session title; the lock screen version has no session title. **They work only for about 30 seconds after you leave the app**, because the native connection closes then and the app runs no background service. Android can stop the app earlier. A server that is open in the web view sends none.

A new kind of server is added with a profile and an adapter; see [`docs/plans/HARNESS-PROFILES.md`](docs/plans/HARNESS-PROFILES.md).

## Voice typing

The microphone button in the message field of a native session turns Persian or English speech into text. Recognition runs on the phone, and the text is added to the message; you read it and send it yourself. The first tap opens **Voice typing**, where you turn it on and download a language model (about 36 MB, from GitHub or Hugging Face) or import the file. The microphone is on only from your tap until you stop, cancel or leave the app. How it works, sizes, limits and the test list for a phone are in [`docs/plans/VOICE.md`](docs/plans/VOICE.md).

## Home-screen widgets

**DSH server**, **DSH recent sessions** and **DSH quick actions** are in the widget picker of the launcher. They show the current server in the appearance of the app: its state, how many sessions need you, run, failed or are idle, and the newest sessions. A tap opens the server or the session; servers that use the web view open their page. **Refresh** reads a native server without opening the app. While the app is closed, Android updates the widgets about every 30 minutes. Session titles are visible on the home screen unless you turn on **Hide session titles** in the settings. How it works, limits and the test list for a phone are in [`docs/plans/WIDGETS.md`](docs/plans/WIDGETS.md).

## App lock, sharing and tablets

**App lock** asks for the PIN, pattern, password or fingerprint of the phone when the app starts and when you come back to it. Android checks it; the app never sees it. While the setting is on, the recent apps screen shows no content, and widgets and notifications hide session titles. Without a screen lock on the phone the setting cannot be turned on.

**Share to session** in the Android share menu takes text from another app. You choose a saved session of a native server, and the text goes into its message field. You read it and send it yourself.

A window of at least 840 × 480 dp shows the session list and the open session side by side. A phone keeps one screen at a time.

How they work, limits and the test list for a phone are in [`docs/plans/N4.md`](docs/plans/N4.md). They have not been tested on a phone yet.

## Device test and login notes

Tested on a Xiaomi 2209116AG (Android 13, MIUI 14, arm64 Vulkan): native Blood UI launch, empty and saved server views, native text input (including keyboard above the fold), Help, QR scanner with camera permission, WebView layering, Back returning to the server list, and the access-gateway page followed by DSH's native **Connect to this Host** sign-in. The current server dot mark animates with a slow diagonal wave (verified frame-to-frame on the phone); other fixes after device testing: screen transitions use the explicit `core/fx.blood` engine (no zero-alpha hangs), WebView pages hide the BloodView surface while in front, and the gateway sign-in form is restyled to neutral DSH controls (white button, no green/blue).

The green-button page is the separate remote-access edge gate that runs in front of DSH and the terminal. DSH's own native pairing page is used for DSH itself; the edge gate stays because removing it is a production edge change. Its fields and actions are unchanged; the app only restyles it inside its WebView.

## OpenCode remote review

[`docs/OPENCODE-REMOTE-REVIEW.md`](docs/OPENCODE-REMOTE-REVIEW.md) compares DSH Remote with OpenCode's remote web/pairing model and records what was adopted (one-time QR/link pairing, persistent sessions, fast server switching, animated server marks) and what does not fit DSH.


## Low-speed loading test and known limit

Tested on the QA phone with a real throttling proxy (USB `adb reverse` TCP proxy, 20 KB/s each way, and the phone's global HTTP proxy) against the production remote DSH. Before the fix, the first HTML commit showed a blank white WebView. After the fix, the native dark **Loading DSH…** screen stays until real content exists, followed by the dark DSH boot page and then the full UI; the sidebar sessions loaded and panels opened without animation lag. The first load is bound by DSH's own initial payload: **4.32 MB gzip** (two plugin-combination scripts are 1.96 MB and 1.65 MB gzip), which is ~14 minutes at 5 KB/s; this cannot be fixed inside the Blood client without changing DSH's web bundle (server-side lazy loading/splitting). Removing a server keeps the shared WebView HTTP cache, and warm pages stay loaded.

## Architecture

The app's own screens and their logic are written in [Blood](https://blood-lang.org) and drawn with Vulkan. DSH itself is a web client that already adapts to phones, so it runs in Android System WebView and every DSH feature is available without a second implementation. Java connects the two.

| Path | Contents |
| --- | --- |
| `core/` | Blood: address parsing, server list, app state, screens. No Android dependency, tested on the computer. |
| `app/host.blood` | Blood: the functions that Android calls, and requests to Android. |
| `app/native/bridge.c` | JNI calls from Blood to `NativeBridge`. |
| `android/java/` | Java: activity, WebView pages, QR scanner, downloads, permission and sign-in prompts. |
| `app/android/`, `app/mac/`, `app/ui_*.h` | Android host files of Blood, unchanged. Blood compiles C sources only from inside the app package. |
| `vendor/` | Blood UI library and the ZXing decoder. |
| `scripts/` | Build, checks, generators for the icons and artwork. |

Blood sends numbered requests such as "open this server" to `NativeBridge`. Java reports results such as "the page is visible" with `BloodView.postEvent`. While a page loads, it stays under the Blood view, which shows the connecting screen; it fades in after its first paint.

[docs/DESIGN.md](docs/DESIGN.md) describes the visual design and the screens.

## Build

You need Linux x86-64 with:

- Blood 0.0.25
- JDK 17 or later and Python 3
- Android SDK with `platforms;android-35`, `build-tools;35.0.0` and `ndk;28.2.13676358` (r28c)

```sh
scripts/check.sh       # check, lint and test the Blood code; test the page download script in Chrome
scripts/build-apk.sh   # test the Java code, then build, sign and verify dist/dsh-remote-0.0.13.apk
```

The scripts download nothing. They look for the tools in the usual places; set `BLOOD`, `ANDROID_SDK_ROOT`, `ANDROID_NDK_HOME` or `JAVA_HOME` to choose others. There is no Gradle: the build calls `aapt2`, `javac`, `d8`, `zipalign` and `apksigner` directly. The same sources and tools give the same APK, byte for byte.

The version is set in `version.properties`, and nowhere else.

To update Blood, run `scripts/vendor-blood.sh /path/to/blood` and change the version in `scripts/toolchain.sh` and `.github/workflows/ci.yml`.

## CI and releases

`.github/workflows/ci.yml` runs both scripts for every pull request and every push to `main`, and keeps the APK as an artifact. A tag `v<version>` that matches `version.properties` also attaches the APK and its checksum to a GitHub pre-release. The workflow needs no secrets.

## Privacy and security

- The app has no analytics and contacts only the servers you add and the sites that DSH pages or sign-in pages load. A voice model comes from GitHub or Hugging Face, and only after you tap **Download**. WebView's metrics upload is turned off; its Safe Browsing check, which is part of Android System WebView, stays on.
- Names and addresses are stored in the app's private preferences. Backups are disabled.
- App lock keeps a person with your unlocked phone out of the app. It does not encrypt the saved data and does not protect a rooted phone.
- Text shared from another app is limited to 20,000 characters, is not logged and is never sent by the app itself.
- A page with an invalid certificate is refused, without a way to continue. Mixed content is blocked. WebView debugging and file access are off.
- Unencrypted `http://` addresses are allowed for servers on a local network. The list shows the `http://` prefix for them. Use them only on networks you trust.
- The microphone is used by voice typing after your tap, and by the page of the DSH server; both only after Android has asked you. Voice typing neither sends nor stores the sound. The camera is used only by the scanner.
- Links to other sites open in the browser. Sign-in pages stay in the app while the server redirects through them.

| Permission | Used for |
| --- | --- |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Loading DSH; telling "offline" from "server not reachable" |
| `CAMERA` | Scanner |
| `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` | Voice typing in the native chat; voice input in DSH |
| `POST_NOTIFICATIONS` | Notifications, asked only when you turn them on |

## Known limitations

- Removing one of several servers deletes its cookies, but its web storage may stay on the phone, because Android has no reliable call that deletes the storage of one site. Removing the last server, or clearing the app's data in the Android settings, deletes everything.
- Cookies belong to a host, not a port. Two servers on different ports of one host share them.
- Page history, but not the server list, is lost when Android ends the app in the background. The page that was open is loaded again.
- Notifications stop about 30 seconds after you leave the app. There is no push and no background service.
- On Android 9 to 12, screenshots of the app are refused while App lock is on.
- **Share to session** takes text only, and lists only sessions that are saved on the phone.
- Only arm64 is supported, which leaves out most emulators.
- Blood 0.0.25 and its Android host are young. Report drawing or keyboard problems with the phone model and Android version.

## License

The licenses of Blood, ZXing and the DSH artwork are listed in [NOTICE.md](NOTICE.md) and included in the APK. DSH Remote itself is licensed GPL-3.0-or-later; see [LICENSE](LICENSE).
