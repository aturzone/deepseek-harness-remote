# Design

DSH Remote uses the dark theme of DSH Web, so that the change from the app's screens to a DSH page is hardly visible: both have the same background, text colors, corner radii and icons.

## Colors

The values are in `core/tokens.blood`, and for the scanner in `android/res/values/colors.xml`. All come from `packages/client/ui-theme/src/styles/design-platform.css` in DSH, except the pressed colors marked with *.

| Name | Value | DSH token | Used for |
| --- | --- | --- | --- |
| `BG` | `#151517` | `bg-base` | Every screen, the window and WebView before the first paint |
| `CARD` | `#212123` | `card-fill` | Cards, sheets |
| `RAISED`, `CARD_PRESSED` | `#2C2C2E` | `bg-layer-2` | Secondary button, icon tiles, pressed card |
| `RAISED_PRESSED` | `#353638` | `bg-layer-3` | Pressed secondary button, step numbers |
| `FIELD` | `#1B1B1C` | `neutral-bluish-900` | Text fields |
| `TOAST` | `#43454A` | `toast-bg` | Short messages |
| `LABEL_1` … `LABEL_4` | `#F9FAFB` `#CFD3D6` `#ADB2B8` `#81858C` | `label-primary`, `-secondary`, `-tertiary`, `-caption` | Titles, text, secondary text, hints |
| `PRIMARY`, `ON_PRIMARY` | `#F9FAFB`, `#0F1115` | `brand-primary`, `label-primary-foreground` | Main button |
| `PRIMARY_PRESSED` * | `#D5D8DB` | | Pressed main button |
| `ACCENT`, `ACCENT_TILE` | `#7AAAFF`, `#283142` | `state-business-primary`, `deepseek-900` | Active server, Paste, progress ring |
| `SUCCESS` | `#4ED17E` | `state-success-secondary` | "Open" mark |
| `WARN` | `#F7AD31` | `state-warn-secondary` | Failure screen |
| `DANGER` | `#F25A5A` | `state-error-primary` | Remove, input errors |
| `DANGER_TILE`, `DANGER_PRESSED`, `WARN_TILE` * | `#3A2224` `#4B282B` `#33291B` | `DANGER` and `WARN` mixed into `CARD` | Backgrounds of those states |

The accent marks state, never decoration. The one white button on a screen is its main action, as in DSH.

## Type, spacing and size

- Type is the system sans-serif font. Sizes are in sp and follow the system font size: 24 for the welcome title, 20 for status titles, 17 for bars and sheets, 16 for server names, 14 for text, 11 to 13 for secondary text. Titles use the medium weight.
- The screen margin is 20 dp. Cards have a radius of 16 dp, controls 12 dp and sheets 28 dp.
- Buttons, icon buttons and rows are at least 48 dp high.
- Content is at most 480 dp wide and centered. In landscape, the artwork and buttons move next to the list.
- Every screen keeps clear of system bars, the camera cutout and the keyboard, and scrolls when its content does not fit.

## Artwork

- The whale mark and the dotted whale come from DSH. `scripts/gen_art.py` converts them, and the DSH interface icons, from `assets/` into `core/art_data.blood`. The app draws them as vectors for the exact size on screen, so the dots stay even at every density.
- The dotted whale is prominent on the empty home screen and dimmed above the server list. It is left out when there is no room for it.
- `scripts/make_icons.py` creates the launcher icons, including the adaptive and themed ones, from `assets/ic_launcher_512.png` and `assets/whale_white_512.png`.

## Screens

| Screen | Contents |
| --- | --- |
| Home, empty | Artwork, "Connect to your computer", three steps, **Scan QR code**, **Add server** |
| Home, list | Server cards with name, address and state; the active one has a blue border and tile. The **⋯** button opens the server sheet. |
| Add or edit | Address with **Paste** or clear button, optional name, error text under the field that is wrong |
| Scanner | Camera image with a square cutout, title, hint, close and torch buttons. A wrong code is named and scanning continues. Without permission or camera, a panel explains the next step. |
| Connecting | Whale mark inside a progress ring, server name and address, **Cancel**. After 8 seconds it says that the server has not answered yet. |
| Failure | What happened in one sentence and what to do, **Try again**, **Edit address**, **Back to servers** |
| Server sheet | Reload, edit, open in browser, remove |
| Remove sheet | Says what is deleted and what is not, **Remove**, **Cancel** |
| Help and about | The three steps, pairing, switching, what is stored, ending access, versions |

DSH pages fill the screen without a title bar of the app. The system Back gesture leads back to the server list; the help screen explains it.

## Motion

- Screens fade in; forms and help also move 12 dp up. Sheets move 40 dp up over a dimmed background.
- A DSH page fades in above the connecting screen within 180 ms and out within 140 ms.
- The progress ring turns while a page loads. Nothing else moves without input. The app follows the Android setting that removes animations.

## Decisions

- **DSH stays a web page.** A native copy of its interface would be incomplete and would have to follow every DSH change.
- **A scanned code connects at once.** Codes can be valid for a single use and a short time, so there is no confirmation step. The server can be renamed or removed afterwards.
- **The address field accepts anything that contains one address.** Pasting a whole message works. An address without a scheme gets `https://`.
- **Failures use a Blood screen, not the browser's error page.** The page under it is hidden, so an address with a login credential is never shown.
- **Dark only.** The launch screen, the app's screens and the artwork are designed for the dark theme. DSH pages follow the theme set in DSH.
