# Design for vNext: native shell, drawers, motion and three widgets

Research date: 2026-12-29. Subject: DSH Remote 0.0.2 (`4ca8382`) and the DSH dark theme in `/home/atur/Workspace/deepseek-harness/packages/client/ui-theme` (master, 0.4.0-rc.1). Builds on reports [03](03-dsh-workspaces-api.md) (bridge, store) and [04](04-performance-memory.md) (surfaces, SQLite, `widget.json`) and does not repeat them.

Method: source reading only. Nothing was rendered or run on a phone, so every duration, size and frame budget below is a specification to verify, not a measurement. Legend: **[V]** read in source, **[D]** design decision of this report, **[U]** needs a device spike.

## 1. Principles: performance is the design

1. **One design language.** The native shell is DSH's dark theme, token for token. No color, radius or curve is added without a DSH token behind it.
2. **Cache first.** A screen with cached rows draws them in its first frame. No spinner covers cached content; freshness is a caption, not a gate.
3. **Feedback in the same frame.** Touch-down paints the pressed fill at once. The result of a tap starts on the next frame, before any network reply.
4. **Optimistic.** Local state changes first; a failed call restores it and says so in a toast.
5. **Motion follows the finger.** Panels track the drag 1:1 and settle with the release velocity. Only the two status marks of section 4 move without a user action.
6. **Idle costs nothing.** No frames are drawn while nothing moves.
7. **Color is state.** Green, amber and red appear only where DSH's status dots use them. No blue in native UI.

| Budget [D] | Target |
| --- | --- |
| Touch-down → pressed fill | same frame (≤ 8.3 ms at 120 Hz, ≤ 16.7 ms at 60 Hz) |
| Tap or drag → first moving drawer frame | ≤ 2 frames |
| Drawer content from cache at open | 0 network bytes, rows in the first frame |
| Tap session → row selected and drawer closing | ≤ 100 ms |
| Cold start → Home with cached recent sessions | ≤ 400 ms (report 04 §3) |
| Blood work per scroll frame | ≤ 4 ms CPU, so 120 Hz holds |
| Janky frames in drawer open, close and scroll | ≤ 1% |

### 1.1 Token parity

Every native value maps to a DSH dark token in `ui-theme/src/styles/design-platform.css` and `base.css` [V].

| `core/tokens.blood` | Value | DSH token (dark) |
| --- | --- | --- |
| `BG` | `#151517` | `--dsw-alias-bg-base` (neutral-bluish-950) |
| `SURFACE` / `SURFACE_PRESSED` | `#212123` / `#292929` | `--dsw-alias-card-fill` / `-card-fill-hover` |
| `RAISED` / `RAISED_PRESSED` | `#2C2C2E` / `#353638` | `--dsw-alias-bg-layer-2` / `-bg-layer-3` |
| `FIELD` | `#1B1B1C` | `--dsw-specific-login-input`; also `--dsw-specific-sidebar-fill` |
| `TOAST` | `#43454A` | `--dsw-alias-toast-bg` |
| `LABEL_1…4` | `#F9FAFB` `#CFD3D6` `#ADB2B8` `#81858C` | `--dsw-alias-label-primary`, `-secondary`, `-tertiary`, `-caption` |
| `PRIMARY` / `ON_PRIMARY` | `#F9FAFB` / `#0F1115` | `--dsw-alias-button-primary-fill` / `-label-primary-foreground` |
| `RING` | `#ADB2B8` | `--dsw-alias-border-selected` |
| `A_HAIRLINE` `A_EDGE` `A_FIELD` | white 6% 12% 16% | `--dsw-alias-border-l1`, `-l2`, `-l3` |
| `A_TILE` `A_PRESSED` `A_CHIP` | white 5% 8% 14% | `-card-tile-fill`, `-interactive-bg-hover`, `-interactive-bg-active` |
| `A_SCRIM` | black 50% | `--dsw-alias-bg-mask-1` |
| `SUCCESS` `DANGER` `WARN` | `#4ED17E` `#F25A5A` `#F7AD31` | `-state-success-secondary`, `-state-error-primary`, `-state-warn-secondary` |
| `R_CHIP` `R_SMALL` `R_CONTROL` `R_CARD` `R_SHEET` | 4 8 12 20 28 | `--dsw-radius-xs`, `-sm`, `-md`, `-xl`, `-panel` |

New tokens for vNext, all existing DSH values [D]:

| New token | Value | DSH token | Use |
| --- | --- | --- | --- |
| `DRAWER` | `#1B1B1C` | `--dsw-specific-sidebar-fill` | Drawer and quick-panel background |
| `STATE_DONE` | `#22C55E` | `--dsw-alias-state-success-primary` | Unread completion dot |
| `STATE_INPUT` | `#F59E0B` | `--dsw-alias-state-warn-primary` | Needs approval or answer |
| `STATE_IDLE` | `#545557` | `--dsw-alias-state-idle-primary` | Idle dot |
| `A_SKELETON` | white 8% | `--dsw-alias-bg-skeleton` | Skeleton bars |

One deliberate deviation: DSH's focus ring, active folder and links use `--dsw-alias-state-business-primary` (`#7AAAFF`). The native shell draws these in `LABEL_1`; `tokens.blood` already asserts that `#7AAAFF` is bluish [V]. DSH pages inside the WebView keep their own styling, blue included; the app does not restyle them beyond the existing performance CSS.

## 2. Shell layout and navigation

### 2.1 Layers: the drawer overlays, it never pushes

```
order   layer                               input
3       Blood surface (one, never GONE)     the docked panel
2       scrim View, black 0–50%             tap closes, drag tracks
1       WebLayer → front WebView            off while a panel is open
```

The WebView keeps its size, padding and scroll position at all times. No panel resizes or translates it, so the page never relayouts or rasters during a slide [D]. The Blood surface is parked off-screen instead of `GONE` (report 04 §2.1) and has five docks, with W the window width and D the panel width:

| Dock | Translation | Blood draws |
| --- | --- | --- |
| Full | 0 | Home, form, connecting, failure, help |
| Parked | x = −W | Left drawer content, ready, no frames |
| Left open | x = −(W − D) | Drawer in the trailing D of the surface |
| Right open | x = +(W − D) | Quick panel in the leading D |
| Bottom (later) | y = H − strip height | Dictation strip |

The slide is a property of the Android view, so it costs no Blood frames [U, the P1-2 spike]. Fallback if the hole of the SurfaceView lags its surface on Android 9–11 or MIUI: a full-screen `BloodView.SurfaceMode.TRANSLUCENT` surface [V `BloodView.java:136`] with `setZOrderOnTop`, where Blood draws panel and scrim itself. The behavior below is identical for both.

Panel width for both sides: `min(W − 56, 320)` dp, 360 dp from W ≥ 600 dp. DSH's sidebar defaults to 280 px [V `ui-layout` README]. The panel is a full-height square-edged rectangle with a 1 dp `A_EDGE` line on its inner edge and no shadow, as DSH's dark elevation relies on the stroke [V `gradient-shadow-text.css`]. It pads its content by the status-bar, cutout and navigation insets.

### 2.2 Opening and closing

| Trigger | Left drawer | Right quick panel |
| --- | --- | --- |
| Button | DSH's own header opener, `button[data-sidebar-opener]` [V `ui-sidebar/…/HeaderLeadingControls.tsx`]: the bridge script captures its click and posts `drawer.open`. Without the bridge, DSH's drawer opens as today. | **⋯** in the drawer header |
| Edge drag | 20 dp strip at the left edge | 20 dp strip at the right edge |
| Home | The hero's recent rows are the same list | — |

The strips are regions in the root's `onInterceptTouchEvent`, not views: a tap passes through to the page, and a drag is claimed after 8 dp of travel with |dx| > 2|dy|. With gesture navigation the system Back gesture owns both edges, so the app excludes a 200 dp band (Android's limit per edge) at mid-height with `setSystemGestureExclusionRects` and marks it with a 4 × 36 dp grip in white 18%, the existing sheet grip [V `screens.blood:628`]. Swipe from anywhere is deferred: page content scrolls horizontally.

Close: tap the scrim, drag toward the edge, Back, or choose a row. Back order: sheet → search text → panel → DSH history → Home. Opening a panel hides the keyboard, turns `WebLayer` input off (`setInputAllowed(false)` exists [V]) and moves accessibility focus to the panel, announced as a dialog.

### 2.3 Left workspace drawer

```
┌──────────────────────────────┐
│ [▦] Workstation         ⌄  ⋯ │ 64  server switcher, quick panel
│     dsh.example.com · Live   │
│ ┌ ⌕ Search sessions        ┐ │ 48
│ (All) (Running 2) (Unread 3) │ 48  chips 32 high
│ Offline · updated 14:32    ↻ │ 28  only when not live
│ Pinned                       │ 28  group label
│ ● Fix login redirect   14:02 │ 48
│ ▾ deepseek-harness         + │ 48  workspace, new session
│ ◌ Drawer spec            now │ 52  selected: white 8%
│   Needs approval             │
│ ● Release notes          Mon │
│   Show 12 more               │ 40
│ ▸ dsh-remote               + │
├──────────────────────────────┤
│ [ + New session ]   [⌕] [mic]│ 64 + bottom inset
└──────────────────────────────┘
```

| Element | Specification |
| --- | --- |
| Geometry | Inline padding 8, row padding 12 (`--dsh-sidebar-inline-padding`, `--dsh-sidebar-row-padding` [V]); row radius 12; heights scale with the system font size |
| Session row | 10 dp state slot, title 14/20 `LABEL_1` (medium when unread), time 12/18 `LABEL_3` tabular; optional second line 12/17: status label, else workspace path suffix |
| Selected, pressed | White 8% (`.sessionRow.selected` uses `-interactive-bg-hover` [V]); pressed white 14% |
| State mark, by priority [V `Rows.tsx`] | Needs input `STATE_INPUT` → running: 14 dp ring in `LABEL_3`, 1.5 s per turn → unread `STATE_DONE` → failed `DANGER` → idle `STATE_IDLE`. Solid marks are a 6 dp core in a 10 dp slot [V `StateDot.module.css`]. Every state also has a text label for screen readers |
| Time | Absolute and short: `now`, `14:02`, `Mon`, `12 Dec`. It never ticks and is never wrong |
| Workspace row | Chevron, title 14/20 medium, **+**; five sessions, then "Show N more" |
| Header | Server tile 40, name 15/22 medium, address and state 13/18. Tap expands an inline server list (56 dp rows, live dots, "Manage servers" → Home). A warm server switches at once |
| Search | Filters cached titles locally on every keystroke; server search is appended later under "In conversations" |
| Freshness line | Hidden while streams are live. `Updated 14:32` while revalidating, with a 2 dp sweep on the list's top edge; `Offline · updated 14:32`; `Sign in again` as an amber chip that closes the drawer onto the sign-in page; `Couldn't refresh · Retry` |
| Stale rows | Full contrast: dimmed rows read as disabled. Offline, **+** answers with a toast |
| No cache yet | Six skeleton rows (title bar 60% × 12, meta 35% × 10, radius 4, `A_SKELETON`) |
| Empty | Whale mark, "No sessions yet", white **New session** |
| Large text, screen reader | From 1.3× the time moves into the second line and rows grow. A row reads "title, state, workspace, time"; groups are headings |

Long lists: Blood's virtual list (`View.list` with `ui.ListAt` [V `vendor/blood/pkg/ui/view.blood:875`]), fixed row heights, at most 200 rows held in Blood and paged from SQLite. Rows stay out of `Model.snapshot()`, which is encoded on every input [V report 04 A7].

### 2.4 Right quick panel

Decision [D]: the right side is a native panel of **actions**, not content. DSH's own right column (files, terminal, browser, preview) has no API surface for a native copy (report 03 §9) and stays in the WebView behind DSH's header button.

```
┌──────────────────────────────┐
│ ◌ Drawer spec                │ 64  current session, state
│   deepseek-harness · running │
│ ┌────────┐┌────────┐┌───────┐│
│ │   +    ││   ⌕    ││  mic  ││ 72  New · Search · Dictate
│ └────────┘└────────┘└───────┘│
│ Session                      │
│  Pin · Rename · Mark unread  │ 52 each (0.0.4)
│  Archive · Stop turn         │
│ Page                         │
│  ↻ Reload page               │ 52
│  ⧉ Copy server address       │
│  ◍ Open in browser           │
│ Servers                      │
│  [▦] Laptop           ● Live │ 56
│ Updated 14:32                │
└──────────────────────────────┘
```

"Copy link" is named "Copy server address" because DSH has no session URL (report 03 §5). **Stop turn** is red and asks once. The microphone here, in the drawer footer and in widget 3 is hidden until voice ships and a model is installed.

### 2.5 Home

```
┌────────────────────────────────────┐
│ ~ DeepSeek Harness (Remote)      ? │ 56
│ Current                            │
│ ┌────────────────────────────────┐ │
│ │ [▦] Workstation              ⋯ │ │
│ │     dsh.example.com            │ │
│ │ (● Live)          [Continue →] │ │
│ │ ────────────────────────────── │ │
│ │ ◌ Drawer spec · dsh        now │ │ 48 × up to 3
│ │ ● Release notes · docs   14:02 │ │
│ └────────────────────────────────┘ │
│ Saved 2                            │
│ │ [▦] Laptop  192.168.1.20:3000 ⋯ │ │ 64
│ [ Scan QR code ]  [ Add server ]   │ 68 dock
└────────────────────────────────────┘
```

- The hero gains up to three recent sessions from the cache; a tap opens that session directly. **Continue** resumes the last one.
- Status chip: `Live` (green dot), `Cached · 14:32`, `Offline`, `Sign in again` (amber), or `Loading 2.1 of 4.3 MB` with a 2 dp white bar on a white 8% track once Cancel backgrounds a load (report 04 P0-1).
- Wide windows (the existing `is_wide` rule [V]): servers on the left, the current server's sessions on the right, the same list component as the drawer.

### 2.6 States

| State | What the user sees | Action |
| --- | --- | --- |
| Open a listed session, page warm | Row selected at once, drawer closes, 2 dp sweep on the page's top edge until the bridge reports the session | — |
| Open, page must reload | Blood docks Full with a skeleton of title and three message bars | Cancel |
| Cold start, cache present | Home and drawer from the store in the first frame; page boots behind | — |
| First load, no cache | Existing connecting screen with byte progress | Cancel keeps the download |
| Offline | Cached rows, freshness line, toast on edits | Retry |
| Sign-in expired | Amber chip in drawer, hero and widgets | Sign in again |
| Refresh failed | Rows stay; one inline line | Retry |

## 3. Three home-screen widgets

Evaluation [D]: a standalone "server health" widget and a standalone "voice" widget each show too little. Health merges into the server widget; a per-server instance of that widget is the quick-connect list; voice merges into the action bar.

| | 1. DSH server | 2. DSH recent sessions | 3. DSH quick actions |
| --- | --- | --- | --- |
| Answers | "Is my agent done or waiting for me?" | "Take me back to that session" | "Start something now" |
| Default, range | 2×2; 2×1 to 4×2 | 4×2; 3×2 to 5×4 | 4×1; 2×1 to 5×1 |
| Data | `widget.json`: `health`, `counts`, `recent[0]` | `widget.json`: `recent` | None |
| Configuration | Which server (default: current) | Which server | — |

```
1. server 2×2            1. server 2×1
┌──────────────────┐     ┌──────────────────┐
│ [▦]  Workstation │     │ [▦] Workstation  │
│      ● Online    │     │     ▲ 1 waiting  │
│ ▲ 1 needs input  │     └──────────────────┘
│ ◌ 2 running      │     4×2 adds: last session title,
│ Updated 14:32    │     unread count and a 48 dp [+]
└──────────────────┘

2. recent sessions 4×2
┌────────────────────────────────────┐
│ [▦] Workstation    Updated 14:32 ↻ │ 40
│ ▲ Fix login redirect     api 14:02 │ 48, list scrolls
│ ◌ Drawer spec            dsh   now │
│ ● Release notes         docs   Mon │
└────────────────────────────────────┘

3. quick actions 4×1
┌────────────────────────────────────┐
│ [ + New ] [ ⌕ Search ] [mic] [QR]  │ 2×1 keeps New and QR
└────────────────────────────────────┘
```

| Topic | Specification |
| --- | --- |
| Tap targets | 1: whole widget → `open?server=`; needs-input line → that session. 2: row → `open?server=&session=`; header → app; ↻ → refresh. 3: `new`, `search`, `dictate`, `scan`. All ≥ 48 dp |
| Deep links | `dshremote://open\|new\|search\|dictate\|scan?server=<id>&session=<id>` as explicit-component `PendingIntent.getActivity` with a unique data URI. No browsable intent filter, so no other app can trigger them. `MainActivity` needs `onNewIntent` (report 04 A8) |
| Updates | App alive: rebuild after a store transaction, when the hash of `widget.json` changed, at most every 30 s. App dead (0.0.4): `JobScheduler`, unmetered, 30–60 min. `updatePeriodMillis="0"` |
| Empty | No server: whale mark, "Connect to your computer", tap → scan |
| Stale, offline | Rows stay; caption `Updated Mon 14:32`. Offline: dot in `LABEL_3` and "Offline". Sign-in: amber dot and "Sign in again" |
| Theme | Fixed DSH dark, not Material You. Background `SURFACE` with a 1 dp white 6% edge, radius 20 (`system_app_widget_background_radius` from Android 12), padding 12. Titles 14 sp `LABEL_1`, meta 12 sp. Captions use `LABEL_3`: `LABEL_4` on `SURFACE` is only 4.3:1 |
| Mark | The 5×5 server mark as a bitmap of at most 96 px, drawn in Java from the same address hash as `mark_dots` [V `core/art.blood`]; shared test vectors keep both equal |
| Running state | A static ring; a home screen offers no cheap animation |
| Picker | Labels as in the table; `previewLayout` with sample rows (Android 12), `previewImage` before |
| Accessibility | One content description per target: "Workstation, online, 1 needs input, 2 running. Open." State is text plus mark, never color alone. Text follows the system font size |
| Privacy | Setting "Hide session titles in widgets" shows the workspace name and state instead |
| Sizes | Android 12: `RemoteViews(Map<SizeF, RemoteViews>)`. Android 9–11: choose in `onAppWidgetOptionsChanged`. Minimum 110 × 40 dp (2×1), 110 × 110 (2×2), 250 × 110 (4×2) |

`RemoteViews` constraints that shape this design: only framework layouts and `TextView`, `ImageView`, `ListView` and similar; no custom view, so no Blood and no canvas. Widget 2 uses `ListView` with a `RemoteViewsService` (and `RemoteCollectionItems` from Android 12); its `setPendingIntentTemplate` needs `FLAG_MUTABLE`, all other intents `FLAG_IMMUTABLE`. The providers read one file and load neither WebView, Blood nor `libdshremote` (report 04 §2.6).

## 4. Motion

DSH's curve is `--ds-ease-in-out: cubic-bezier(0.4, 0, 0.2, 1)` with 100, 200 and 300 ms steps, and its drawer and mask use the 300 ms step [V `base.css`, `AppFrame.module.css`]. A finger-driven panel cannot use a fixed curve, so panels use one spring; everything else keeps DSH's curve or the existing `fx.blood` ease-out.

| Motion | Specification |
| --- | --- |
| Panel open and close, tap or release | Critically damped spring, ω = 28 rad/s (stiffness 784, damping ratio 1, mass 1), started with the release velocity: 90% of the way in about 140 ms, at rest in about 300 ms. In Blood terms `motion.SETTLE` [V `motion_tokens.blood`] |
| Panel drag | 1:1 with the finger, no easing |
| Release rule | Opens if position + velocity × 150 ms passes half the width |
| Scrim | Alpha = 0.5 × open fraction; tied to position, not to time |
| Page behind a panel | Still. No parallax, no scale |
| Press | In: same frame. Out: 100 ms fade (`--ds-transition-duration-fast`) |
| Unchanged [V] | Screen 160 ms from opacity 0.4; sheet 220 ms with a 28 dp rise; toast 180 ms with a 10 dp rise (`fx.blood`); page reveal 180 ms with an 8 dp rise on DSH's curve (`WebLayer`) |
| Server tile breath | 3.6 s period measured in time, not frames (report 04 A4), drawn at 30 fps at most, rests after 10 s and wakes on touch. Dot radius × 1.34, alpha 0.55 → 1 [V `art.blood`] |
| Running ring | 1.5 s per turn, linear, as DSH's `StateDot` [V]; a canvas stroke with `drift: .Spin` [V `screens.blood:472`], so no layout per frame |
| Skeleton sweep | 1.2 s linear, band 40% wide, white 8% → 14% → 8%; freezes after 3 s |
| Widget → app | The launcher's own animation, then the first frame from cache and the existing 640 ms glow (`MARK_MS`) on the opened row |
| Haptics | One tick on long-press and on dictation start and stop. None on plain taps |

Reduced motion: springs and fades jump to their end state within one frame, the scrim snaps, ring and breath are static, the sweep is off. `Motion.reduce` [V] already does this for `fx.blood`; the Java dock reads `ValueAnimator.areAnimatorsEnabled()` as `WebLayer` does [V].

Holding 120 Hz: request the display's highest rate only during drag, settle and fling (`BloodView` already carries `setFrameRate` [V `BloodView.java:2044`]), 30 fps for the breath, no frames at rest. Never call `requestLayout` or change a WebView property during a slide. Use fixed-height virtual rows, `canvas_static` icons (replayed from memo [V `canvas.blood:561`]) and no allocation in row closures.

## 5. Visual assets

| Asset | Treatment |
| --- | --- |
| Icons | The existing 16-unit stroke set: stroke 1.35/16 of the size, round caps [V `art.blood`]. New: `menu`, `search`, `pin`, `folder`, `chevron-down`, `chevron-right`, `new-chat`, `mic`, `stop`, `copy`, `archive`, `offline`. `menu` and `new-chat` follow DSH's panel-left and new-chat glyphs |
| Widget icons | Vector drawables generated from the same SVGs by `scripts/make_icons.py`, in `LABEL_1` and `LABEL_3` |
| Motif | Server mark: in-app canvas, widget bitmap. Whale mark: bars, empty states, previews. Dotted whale: Home only; too fine for widgets |

| Text role | sp, line | DSH token |
| --- | --- | --- |
| Welcome title | 24/32 medium | `--dsw-font-xl-24` (600 there) |
| Status title | 20/28 medium | `--dsw-font-l-20` |
| Bar title, hero name | 17/24 medium | native step |
| Button, drawer server name | 15/22 medium | native step |
| Row title | 14/20, medium when unread | sidebar `.title` 14/20 |
| Body | 14/22 | `--dsw-font-s-14` |
| Group label, address | 13/20, 13/18 | `--dsw-font-xs-13` |
| Meta, time, chip | 12/18 | `--dsw-font-xxs-12` |

The minimum is 12 sp; DSH's 10 px sidebar time is not carried over. Spacing uses 4, 6, 8, 10, 12, 16, 20, 24 and 28 dp, with a 20 dp screen margin and 8 dp inside panels. Radii: 4 chips, 8 small controls, 10 small tiles, 12 controls and rows, 20 cards and widgets, 28 sheets.

Accessibility: text contrast as asserted in `tokens.blood` [V], plus new assertions for the state colors. `STATE_DONE` and `STATE_INPUT` reach 7:1 on `DRAWER` and `SURFACE`; `STATE_IDLE` is 2.3:1, as in DSH, which is why every mark carries a text label. Keyboard and D-pad focus: a 2 dp `LABEL_1` ring (DSH's `--dsw-focus-ring-width`, without its blue). Touch targets ≥ 48 dp, including chips (32 dp visible in a 48 dp row). Persian and mixed-direction titles keep natural alignment; mirroring the drawer for right-to-left locales is deferred.

## 6. Implementation notes

| File | Change |
| --- | --- |
| `core/tokens.blood` | Five new tokens, `panel_width(w)`; extend the contrast and no-blue tests |
| `core/model.blood` | `Dock` enum, drawer state (filter, query, expanded groups, one page of rows), messages; rows not in `snapshot()` |
| new `core/drawer.blood`, `core/panel.blood` | Both panels; `screens.blood` keeps the full-screen ones |
| `core/widgets.blood` | `session_row`, `workspace_row`, `state_mark`, `filter_chip`, `freshness_line`, `skeleton_row` |
| `core/fx.blood` | Time-based breath with a rest timer, press-out fade, skeleton phase |
| `core/art.blood`, `assets/art/`, `scripts/gen_art.py` | Twelve icons |
| `app/host.blood`, `NativeBridge.java` | Requests `DOCK`, `OPEN_SESSION`, `NEW_SESSION`, `COPY`, `HAPTIC`, `FRAME_RATE`; events `ON_ROWS`, `ON_SYNC`, `ON_DOCK`; paged row reads |
| `MainActivity.java`, new `ShellDock.java` | Scrim view, edge regions, spring, drag arbitration, gesture exclusion, `onNewIntent`; `onFrontChanged` parks instead of `GONE` |
| `WebLayer.java` | Input off while a panel is open; order of children unchanged |
| new `res/raw/dsh_bridge.js` | Capture `[data-sidebar-opener]`, open a session, report it shown |
| new `widget/*.java`, `res/layout/widget_*.xml`, `res/xml/widget_*_info.xml`, manifest | Three providers, `RecentService`, `MarkBitmap`, shared renderer |

Blood can draw all panel content with what `screens.blood` already uses: rows and stacks, fills and pressed fills, `canvas_static` icons, the native editor for search, and the virtual list. Java is required for docking and its spring, drag arbitration, gesture exclusion, haptics, clipboard, widgets, SQLite and the bridge. To verify first [U]: SurfaceView translation on old Android, the native editor inside a translated surface, the one Blood frame that swaps left for right content at drag start, and whether the click on DSH's opener can be cancelled in the capture phase. Automatic Blood style transitions stay off (`transition: .Snap`): they left screens at zero alpha on Android [V `docs/DESIGN.md`].

## 7. Scope for 0.0.3

| # | Build | Depends on |
| --- | --- | --- |
| 1 | Dock spike: parked surface, translation, scrim, spring; decide A or the translucent fallback | — |
| 2 | Store and read-only bridge (reports 03 §10, 04 P1-3) | — |
| 3 | Left drawer, read-only: header and server switcher, groups, rows with state, time and selection, chips, local search, freshness line, skeleton, empty and error; open session; new session | 1, 2 |
| 4 | Opener capture, edge regions, Back order, accessibility focus | 1, 3 |
| 5 | Home: recent rows, status chip, time-based breath, press-out fade | 2 |
| 6 | Widgets 1 and 3, `widget.json`, deep links, `onNewIntent` | 2 |
| 7 | Widget 2 (list) | 6 |
| 8 | Quick panel with New, Search, Reload, Copy address, Open in browser, Servers | 1 |

Defer: voice dictation and its strip (model license and JNI, report 02); pin, rename, archive, stop and their optimistic rollback; server-side search; row swipe actions; pull to refresh; widget refresh while the app is dead; a docked sidebar for tablets; right-to-left mirroring; predictive Back; swipe from anywhere; a native copy of DSH's files and terminal panel.

## Summary for the lead engineer

1. The native shell stays DSH dark: every color, radius and type step maps to a `--dsw-*` token; five new tokens are existing DSH values, and no blue enters native UI.
2. The left drawer is native Blood on `#1B1B1C` and overlays the page; the WebView is never resized, moved or redrawn by a panel.
3. One Blood surface is parked off-screen instead of `GONE` and slides by view translation; a translucent on-top surface is the fallback. Spike this first.
4. The drawer opens from DSH's own header button (`data-sidebar-opener`, captured by the bridge) and from a 20 dp edge region with a 200 dp gesture-exclusion band.
5. Drawer rows come from the SQLite store in the first frame; freshness is one caption line, never a spinner over cached rows.
6. State marks copy DSH's `StateDot`: amber needs input, ring running, green unread, red failed, gray idle, always with a text label.
7. The right side is a native quick panel of actions; DSH's files, terminal and browser column stays in the WebView.
8. Panels use one critically damped spring (ω = 28 rad/s, about 300 ms) with 1:1 drag and a position-tied scrim; other motion keeps the existing `fx.blood` values.
9. Idle draws no frames: the server breath becomes time-based, 30 fps, and rests after 10 s.
10. Widgets: DSH server (2×2), DSH recent sessions (4×2 list), DSH quick actions (4×1); `RemoteViews` only, one `widget.json`, explicit-component deep links.
11. 0.0.3 ships the read-only drawer, open and new session, Home recents, three widgets and the basic quick panel; voice, session edits and background widget refresh wait.
12. Nothing here was measured on a device; the frame, latency and motion figures are targets for the report 04 baseline.
