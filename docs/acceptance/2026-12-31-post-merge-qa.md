# Post-merge phone QA — 2026-12-31

This is a phone verification record for the merged UI/UX, QR scanner and DSH completeness work, not acceptance of milestone M0. Milestone acceptance is recorded separately in `docs/acceptance/M0.md` when the owner signs it off.

| | |
| --- | --- |
| Device | Xiaomi Redmi `2209116AG` (`sweet`), Android 13 (SDK 33) |
| Build | `0.0.14` release APK from `main` `1a76b63`, SHA-256 `c928e87927ddce876c44afa77dcdeabe3d756557e90d7c7a917b8c1b7811c97c` |
| Route | Agent Phone (`agent-phone.mjs`), USB device, release build, app data cleared before each run |
| Host checks | `tools/check` passed on the merged tree: guards, Java 133/133, Blood 504/504, component frames 170/170, app frames 41/41, SQL 57, debug/sample/release builds and APK inspection. Image goldens were not run: this host has no off-screen renderer. |

## What was checked on the phone

- **Fresh first run:** one Hub mark in the island, one docked "Connect a source" action, no duplicate brand mark in the viewport.
- **Connect:** one address island above its steps; a "Scan code" way in the `ways` island above the address; address entry and probe; OpenCode sign-in form and "The source is ready."; single Lab/emblem and version show.
- **Scanner:** no camera permission dialog before pressing "Scan code"; the system dialog appears after the press. Refusing once showed the honest denied screen with "Allow camera" and "Type the address". Allowing opened the scanner screen with camera picture, instruction and "Turn on the light"; the torch toggle changed to "Turn off the light". Screenshots are refused while the scanner is open (`FLAG_SECURE`). Back returned to Connect.
- **OpenCode (isolated 2.7.0 through a reverse port):** connected to `http://127.0.0.1:4096` with the test password; Hub listed real sessions with the figure and state; Source showed the emblem, connection/version, Work tools, both opt-ins (off), and "On the computer" actions; Session showed the title bar tile/title/figure/status and the empty conversation composer; Settings showed Look, Sources and the colour preview with the Hub mark once.
- **Persian RTL:** switched language to فارسی; Hub rows, conversation times, section labels, back button and header mirrored correctly.
- **DSH (isolated 0.3.0-rc.1 through a reverse port):** pairing code screen appeared; code approved through the owner API; "The source is ready."; Hub showed the connected source; Source screen showed the new DSH controls "Let another device in" and "Other addresses", plus both opt-ins off.

## What was not checked on the phone

- Live decoding of a QR code by aiming the phone camera at an on-screen or printed code (camera permission, preview, torch and UI states were checked; decoder is covered by host tests and fixtures).
- Scanner rotation/landscape, lifecycle, camera-in-use errors and real autofocus behaviour.
- Light mode, 200% text, TalkBack speech, reduced motion, wide/landscape layouts and performance/battery of the moving figure on this device.
- Deep DSH interactions (rights changes, goals, schedules, plugins, keys, devices, MCP restart) on the phone; host tests and isolated 0.3.0-rc.1 adapter runs cover these.
- Image golden comparisons.

## Cleanup

The isolated OpenCode and DSH test servers were stopped, both reverse mappings were removed, app data was cleared, and the phone was left on a clean release first run of `0.0.14`.
