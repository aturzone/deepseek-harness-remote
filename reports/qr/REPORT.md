# Scanning a code to connect: report

Tree: `/home/atur/Workspace/openhub-teams/qr`, based on main `bfb31ce`. Nothing is committed or pushed.

**Nothing here has been run on a phone.** The decoder, the state, the screen layout and the messages are tested on the
host. The camera itself, the permission dialog, the orientation of the preview, focus and the light are not. The steps for
the phone are in §9.

**Not built:** the optional QR encoder (making codes), scanning from a saved picture, zoom, choosing between cameras, and
every kind of barcode other than QR. An EAN or Code 128 barcode is not read; no source makes one.

## 1. What a person sees

1. Connect has a button "Scan code" under the address island. An expired code offers "Scan a new code" in the island itself.
2. The first press leads to the system's camera question. Nothing asks before that.
3. The scanner: picture in a frame, a title, one sentence on how to hold the phone, and the light if the camera has one.
4. A code that a source knows stops the camera. The screen says what it is ("Code from OpenCode", or "The code is an
   address"), scheme, host and port, whether it can sign the phone in, and whether the way is unencrypted.
   The secret part is mentioned, never shown.
5. "Continue" sends it the way a typed address goes. "Scan again" throws it away. Nothing connects by itself.
6. Any other code: one sentence, and the camera keeps looking.
7. Refused, refused for good, no camera, camera taken and paused each have their own sentence and a way on: allow, open
   settings, try again, or type the address.

## 2. Decoder

`media/QrReader` (picture to modules), `QrMatrix` (modules to codewords), `QrRepair` (Reed-Solomon), `QrText` (segments).
Original Java written from ISO/IEC 18004. No code was copied, so there is no licence notice to keep. No library and no phone service.

| | |
| --- | --- |
| Reads | QR model 2, versions 1 to 40, L/M/Q/H, all 8 masks; numeric, alphanumeric, byte, Kanji, ECI for UTF-8 and the usual code pages; turned, tilted, mirrored, light on dark |
| Does not read | Micro QR, model 1, structured append (split codes), other barcodes |
| Fails closed | Any doubt gives nothing. Versions 1 to 3 repair less than they could, as the standard says |
| Limit on text | 4,096 bytes |

Tested range, exactly:

- **In the repository** (`QrReaderTest`): 76 codes, all 40 versions and all 4 levels, from three independent encoders (uqr 0.1.3,
  QRCoder 1.9.0, ZXing.Net 0.16.11), read from modules, straight and mirrored. The same with random damage: every correct
  result or nothing, never another text. Then drawn pictures of 640x480, versions up to 25 where they fit: straight, turned with uneven light, almost upside
  down, tilted 0.3/0.12, light on dark, mirrored, 3.2 pixels a module, out of focus. Pictures without a code give nothing.
- **A larger run outside the repository** (scratch, 1280x720, sampled, all versions). Modules: 178 codes, none wrong.
  Pictures where the code fills 0.7 or 0.5 of the height: all read except one light-on-dark version 30 at 3.5 pixels a module (39 of 40).
  At 0.85 also misses at about 3.3 pixels a module: 2 of 45 (squeezed, versions 39 and 40) and 1 of 44 (noise, version 40).
  The 0.85 run was made before the last speed change and was not repeated.
- Time on this computer, 1280x720: 3.5 to 12 ms a search on average, 56 ms the worst. **A phone is slower; it was not measured.**
- These are drawn pictures. Moire of a real screen, glare, rolling shutter and motion are not covered.

## 3. Camera and preview

`media/Camera` is a `Router.Worker`. It has a view, a thread and a camera only while one `CAMERA_SCAN` request is open.

- Camera2, back camera (or a plugged-in one), one size for preview and search, near 1280x960 and at most 1920 wide.
- A `TextureView` stands above `BloodView`, whose surface lies under the window, so the vendored host is unchanged. Blood sends the
  rectangle and corner (`CAMERA_PLACE`, sixteenths of a dp). The view takes no touch and is hidden from TalkBack.
- Search on the `camera` thread, at most one start per 120 ms, only over what is on the screen. The preview is not slowed.
- Ends on: Back, any route change, a found code, app covered, `onPause`, cancel, lost camera. The view goes first, then the
  camera, then its thread. The request ends exactly once.
- The same text is reported once. Neither pictures nor text are logged or written.

| Op | Direction | Payload |
| --- | --- | --- |
| `SYSTEM_SETTINGS` 15 | to Java | none; opens this app's page in the system settings |
| `CAMERA_SCAN` 80 | to Java | 1 may ask, 0 may not |
| `CAMERA_STATE` 81 | to Blood | 0 asking, 1 live, 2 live with a light |
| `CAMERA_TEXT` 82 | to Blood | UTF-8, empty when the code has no usable text |
| `CAMERA_PLACE` 83 | to Java | left, top, width, height, corner |
| `CAMERA_TORCH` 84 | to Java | 1 on, 0 off |

New failures: `DENIED` 14, `BLOCKED` 15, `MISSING` 16. **Check these numbers and op 15 against the DSH team when merging.**

## 4. Permission and secrets

- New in the manifest: `CAMERA` with its reason (D-80); `camera` and `camera.autofocus` are not required.
- Asked only after a press. After the app returns, the camera is tried without asking.
- Only text starting with `http://`, `https://` or `{` that an adapter can read is accepted.
- The code is held in `state/scan` until the press, then in the one `Probe` command. Connect keeps the address alone, so "Try now" does
  not send the code again. It is in no field, snapshot, log or table. Covering the app forgets it.
- `system.secure` is on while the scanner is open.
- D-51 and the transport rules are untouched: there is one way in, the same `Probe`.

## 5. How a code reaches a source

`CAMERA_TEXT` -> `Runner.camera_says` -> `registry.read_code` -> `scan.Seen` -> screen "Found" -> press ->
`hub.UseScan` -> `connect.Msg.Read` -> `Command.Probe(text)`, the command a typed address gets.

Recognised: OpenCode pairing JSON and link, DSH sign-in link with token or QR ticket, plain `http(s)` address. For a code with several
addresses the screen lists them all, and Connect keeps the first as its address.

## 6. Files

New, owned by this work:

- `android/app/src/main/java/ir/aturzone/openhub/media/`: `Camera`, `Luma`, `PreviewFit`, `QrMatrix`, `QrReader`, `QrRepair`, `QrText`, `ScanCodec`
- `android/app/src/test/java/ir/aturzone/openhub/media/`: `QrReaderTest`, `ScanCodecTest`
- `core/model/scan.blood`, `core/port/camera.blood`, `core/state/scan.blood`, `core/screen/scan.blood`
- `core/test/scan_tests.blood`, `core/test/ui/scan_frame_tests.blood`, `fixtures/qr/codes.txt`

Existing files changed (line numbers of this tree):

| File | Lines | Hook |
| --- | --- | --- |
| `android/app/src/main/AndroidManifest.xml` | 11-14, 20-22 | features, permission |
| `.../openhub/HubActivity.java` | 26, 44, 71, 73, 94, 115-119 | import, field, creation, `Router.first(..., camera)`, `camera.pause()` first in `onPause`, `onRequestPermissionsResult` |
| `.../openhub/Links.java` | 7, 15, 24-28, 37-41 | `SYSTEM_SETTINGS`; both intents share `open(intent, request)` |
| `.../bridge/Ops.java` | 33-34, 82-92 | ops |
| `.../bridge/Failures.java` | 30-36 | failures |
| `.../bridge/Router.java` | 57-58 | `CAMERA_PLACE` and `CAMERA_TORCH` go to the open request |
| `.../test/.../HostTests.java` | 8-9, 18-19, 42-43 | two tests; second argument is the code fixture |
| `.../test/.../store/DbCodecTest.java` | 24 | also skips `camera_` vectors |
| `core/adapter/registry.blood` | 36-60 | `read_code`, `name_of` |
| `core/app/main.blood` | 21, 129 | `Msg.ScreenScan` and its arm |
| | 266-267 | `enter()`: leaving the scanner closes it |
| | 412-413 | `leave()`: a scanner that is Off goes Back |
| | 1058-1070 | `Model.scan`, `Model.on_scan` |
| | 1078-1081 | `on_connect`: `.Scan` opens the scanner |
| | 1708-1712 | `draw_app`: draws the screen |
| | 1870-1878, 2171 | `ViewState.place_camera`, called after `see_pictures()` |
| | 2034, 2043-2044 | `is_secret` is `pub` for a test, and true on the scanner |
| | 2494 | `draw_manage_route`: `.Scan` in the empty arm |
| `core/app/route.blood` | 47-48, 142, 147, 193 | `Screen.Scan`, kind 30, no texts |
| `core/app/runner.blood` | 69-72, 172-174, 243-246, 256-263 | jobs, two fields, events, ends |
| | 474, 478-560 | `hold_camera` after each `dispatch`; the camera section |
| `core/port/frame.blood` | 35-36, 84-94, 120-125 | same numbers as Java |
| `core/screen/common.blood` | 8, 44, 46 | `Place.Scan` is 30, count is 31 |
| `core/screen/connect.blood` | 16-17, 61-72, 93-102, 115, 137-148 | `Msg.Scan`, two buttons, `can_scan`, `wants_code`, `remedy` |
| `core/screen/fields.blood` | 45-47 | `scan_picture()` |
| `core/state/connect.blood` | 33-34, 76-81 | `Msg.Read` |
| `core/state/hub.blood` | 47-49, 86, 372-384, 386 | `scan`, `Msg.Scan`, `Msg.UseScan`, `.Covered` |
| `core/text/en.blood` / `fa.blood` / `format.blood` | 178-201 / 177-200 / 186-209 | 24 `scan_*` texts |
| `core/test/app/frame_tests.blood`, `bridge_tests.blood`, `runner_tests.blood` | from 291, 289, 806 | tests, appended |
| `fixtures/bridge/vectors.txt` | 43-45 | vectors |
| `tools/check` | 92, 99 | media classes on the host, fixture argument |
| `docs/ARCHITECTURE.md`, `DECISIONS.md` (1138-1191), `DESIGN.md` (228), `SECURITY.md` (107, 110) | | D-80 to D-84, §5 tables, §5.6 |

## 7. Merging with the design team

Their tree was still being changed when this was read, so check the names again. No merge was tried.

Their `core/screen/connect.blood` keeps a slot named `ways` **above** the island ("`ways` goes here"). Take their layout and:

1. Add `Scan` to their `connect.Msg`.
2. Draw the "Scan code" button in `ways` while `can_scan(view.connect)`. Copy `can_scan` and `wants_code`.
3. Their comment says that a way ends in `EditAddress` or a probe. This one ends in `Msg.Scan`; the probe follows from the scanner.
4. In their `remedy`, take the `.ScanCode` arm of this tree with its `signing` argument, and draw the `sign_in` button while `wants_code`.
   Without it, a person with an expired code and no new one has no way to sign in.
5. Everything in `main.blood`, `route.blood`, `runner.blood` and `hub.blood` is separate from the layout and can be taken as it is. If they added
   to `Place`, renumber `Place.Scan` and raise the count in `common.blood`.
6. `core/screen/scan.blood` uses `layout.*`, `common.bar_words`, `notice`, `action` and `code_well`. Adapt it if their signatures changed.
7. `scan_frame_tests.blood` finds nodes by their path (`screen/route/scroll/page/deck/scan`). Change `deck()` and `beside()` there if the path changes.

## 8. Checks

| Run (2026-12-31, final sources) | Result |
| --- | --- |
| `tools/check fast` | passed, 157 s: 15 guards and their self-tests, debug build, Java 133/133, Blood 440/440, component frames 144/144, app frames 38/38, 57 SQL statements |
| `tools/check golden` | passed: component and app frames only |
| `tools/check` (full) | passed, including the inspection of the debug and release APK. Run in an identical copy of this tree (`openhub-tmp/qr-full`), so that it could run beside the others |
| `tools/build sample`, `release`, `debug` | built. The release passes `_apk.py` and has nothing of the demo adapter. Permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `CAMERA`; the camera is not required |

Before this work: Java 111, Blood 419, component frames 138, app frames 36. Version is 0.0.14, `vendor/` and `assets/` are unchanged.
APKs are in `dist/`, signed with a throwaway key; release SHA-256 `027c524b23288325dd7ec9f7319ec20c9f7468643051627455627a2d16bd46eb`, 4,490,351 bytes.
Logs are beside this report: `check-fast.log`, `check-golden.log`, `check-full.log`, `build-*.log`.
An installed app signed with another key has to be removed first, or the APK signed again.

Image goldens were not run: this host has no renderer for them, and `tools/check` says so. No screen was seen by anybody.
No check needed a skipped or weakened test.

## 9. For the phone

Install the release APK. Use throwaway sources, and look at logcat only for the absence of the code.

1. **Before any press:** open Connect. No camera question.
2. **Question:** press "Scan code". The system asks. Allow. The picture appears in the frame, upright, not stretched, with round corners.
3. **Refuse once:** "Allow camera" asks again. **Refuse for good:** "Open settings" opens OpenHub's page; allow there, come back, the camera starts without a press.
4. **OpenCode:** scan the code of `opencode pair`. It says OpenCode and the address, not the code. Nothing is sent before "Continue". Then the phone is signed in.
5. **DSH:** the same with its sign-in QR, once with a ticket and once with a token.
6. **Plain address** as a QR: "The code is an address", then the normal sign-in.
7. **Other codes:** a Wi-Fi code and a web shop's text. One sentence, and the camera keeps looking.
8. **Used code:** scan an old one again. The failure offers "Scan a new code" and "Sign in". "Try now" never sends the code.
9. **Orientation:** portrait, both landscapes, and turning straight from one landscape to the other. The picture stays upright and in its frame.
10. **Lifecycle:** Home and back, screen off and on, notification shade, split screen, Back during start. The green camera sign goes out each time the scanner is not in front.
11. **Taken:** open another camera app in split screen. A sentence, then "Try now" works.
12. **Light:** on and off; it is off after leaving.
13. **Distance and speed:** a code on a laptop at 20 to 60 cm, tilted, in dark mode, with reflections. Note how long it takes.
14. **Looks:** light and dark, English and Persian, 200% text, TalkBack, reduced motion. The buttons under the picture can be pressed.
15. **Screenshot** in the scanner is refused by the system.
16. **Idle:** scanner open on a wall for a minute: no frames of the app itself (PERFORMANCE §7), and no growth of memory over twenty openings.

## 10. Risks

- Preview orientation and fit are computed and tested as numbers only. Phones with an unusual sensor angle are the likeliest surprise.
- The picture is placed relative to the content view. If a phone insets it differently from `BloodView`, the picture is shifted.
- Codes above version 25 need about 3.5 pixels a module. Pairing codes are far below that.
- `BLOCKED` can also mean that the question was only dismissed. That is why the screen also offers to ask again.
- A camera that never answers `openCamera` leaves "Starting the camera"; Back works.
