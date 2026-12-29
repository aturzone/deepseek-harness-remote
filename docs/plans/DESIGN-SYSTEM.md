# Appearances and the hub widget kit

The native client (Home, sign-in and session of a server) is drawn with one harness-agnostic widget kit in one of three appearances. The kit takes its form from the DamDast references in [`docs/design/damdast`](../design/damdast/NOTES.md): warm paper, white cards, near-black ink, one mint accent, and curved squares that nest and combine. All art and code is Blood; nothing was copied from DamDast, and there is no web view, image or font in it.

## Appearances

| Role | Obsidian (default) | DamDast | Night mint |
| --- | --- | --- | --- |
| Page | `#151517` | `#F5F4EF` | `#0F1512` |
| Card | `#212123` | `#FFFFFF` | `#19221D` |
| Nested tile, secondary button | `#2C2C2E` | `#F1F0EA` | `#24302A` |
| Message of the user | `#2C2C2E` | `#DFF4EA` | `#1E3A2F` |
| Text, first to fourth | `#F9FAFB` `#CFD3D6` `#ADB2B8` `#81858C` | `#1F1E1D` `#3F3E3B` `#5C5B57` `#676662` | `#F4FAF7` `#CDD9D2` `#A6B6AD` `#82938A` |
| Main action and its label | `#F9FAFB` / `#0F1115` | `#2FD9A6` / `#0B1712` | `#3FE0B0` / `#07130E` |
| Accent, running | `#7FE0C2` | `#0B7558` | `#5BE6BC` |
| Card edge | hairline | hairline and a soft shadow | hairline |

`Palette` in `core/tokens.blood` holds every role. `Model.look()` returns the palette of the screen that is drawn. Set text in `label_4` on the page or in a field only; inside a card use `label_3`. A test checks the contrast of each palette.

`Book.appearance` (0, 1 or 2) stores the choice in the saved list. A list without the field, or with an unknown number, opens in Obsidian, so the Store schema did not change. `SetAppearance` saves the list, recolors the text fields that Android draws, and sends `OP_BARS`, which sets dark or light icons in the system bars.

The control is the picture button in the Home header, the appearance chip on the harness card, and **Appearance and harness** in the server and session sheets. The sheet also sets the harness identity of the open server.

## Widget kit

All of it is in `core/hub_widgets.blood`.

| Widget | Use |
| --- | --- |
| `hub_card`, `hub_button_card` | Curved square card, radius `R_HUB` (24). `nest_radius` gives a tile inside it a concentric corner. |
| `hub_icon`, `hub_round`, `hub_pill` | Icon tile; round button with a 38 dp face and a 48 dp target; chip with a dot. |
| `hub_mark` | `identity_mark` on a dark tile in every appearance, with a ring for the open server and a dot for a live connection. |
| `hub_server`, `server_strip` | Server tile in a compact and a medium size, and the row of them. The last tile opens the full list when some do not fit. |
| `harness_card` | Mark, name, and counts of workspaces and sessions. |
| `Summary`, `summary_ring`, `metric_tile`, `summary_card` | Counts of Needs you, Running, Failed and Idle as a ring with a legend, or as small tiles in a low window. |
| `style_sheet` | The appearance and harness choices. |

The center of the ring shows the sessions that need the user, in the color of that part, or the total when none does. A screen reader gets one sentence with all counts. The rings and marks themselves are hidden from it.

## Motion

The ring sweeps in for 520 ms (`RING_MS`) when the screen opens and when a count changes; a refresh with the same counts does not move it. The running part follows the breath of the marks, which ends by itself. With reduced motion the ring is complete on the first frame. `Book.motion` is the choice of the user: follow the system, always on, or reduced. `Model.calm` and `Motion.set_reduce` apply it to every native screen. No widget asks for frames at rest.

## Settings

`core/settings.blood` has the settings sheet and the About sheet. `ShowSettings` opens the first from the server menu and from the appearance sheet; Back in About returns to it. The switches are `Switch` values in `core/servers.blood`, saved in the list as `hide_titles`, `notify` and `prewarm`. A list without them keeps titles visible, notifications off and the early connection on. A switch is one target with its name, its explanation and its state for a screen reader.

## Checks

- `core/hub_tests.blood`: switching, saving and restoring; system bar requests; the dark screens around the web view; harness choice; counts and words of the summary; the sweep and reduced motion; reach of the choices.
- Layout and contrast lint covers Home, notices, sign-in, the sheet and the session in all three appearances at 320x480, 360x740, 400x860, 860x400 and 1280x800, each at text scales 1.0, 1.3 and 2.0.
- `android/tests/JsonTest.java`: `Store` reads a list with and without the new field.

Look at these on a phone before a release, since the tests measure text with fixed advances and draw no pixels:

1. Switch between the three appearances on Home, sign-in and in a session; restart the app and check that the choice is kept.
2. DamDast: icons of the status and navigation bars are dark on native screens and light over the web view, the panels and the server list.
3. Text, hint and caret of the user name, password and message fields in each appearance.
4. TalkBack: summary sentence, server tiles, chosen appearance.
5. Font size at the largest setting, landscape, and Persian names and messages.
6. Remove animations in the Android settings: no sweep and no breath.

## Limitations

- The server list, the forms, the panels over a page and the web view stay dark. So does the window behind the first frame, which can show for a moment before a light Home.
- The server sends no count of failed sessions. The ring counts those in the listed rows; one that is not listed counts as idle.
- In a window lower than 600 dp the harness card and server strip are left out, and at large text sizes the summary is too. The list headings and the server sheet remain.
- The appearance is one setting for all servers. The harness identity is per server.
