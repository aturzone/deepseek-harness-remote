# Performance

Budgets are release gates (I-12). **Every number is a target unless a decision record reports its measurement.** The reference device is the owner's test phone, a Xiaomi 2209116AG (sweet) with Android 13 (DECISIONS D-23). Budgets for terminal, voice and screen streams are added at the design gates of M5 and M7.

## 1. Rules

1. Draw from the cache first; the network improves the screen, it never unlocks it.
2. Input is answered in the next frame, even if the work takes longer.
3. No frame without a visible change. No timer without a reason.
4. Work is proportional to what is visible, not to the length of the history.
5. A budget changes only through a decision record, never to make a test pass.

## 2. Budgets

| # | Measure | Target | Gate from |
| --- | --- | --- | --- |
| P-1 | Cold start to usable cached Hub | ≤ 700 ms | M1 |
| P-2 | Warm start to Hub | ≤ 200 ms | M1 |
| P-3 | Tap to first changed frame | ≤ 50 ms | M0 |
| P-4 | Open a cached session | ≤ 150 ms | M1 |
| P-5 | Frames over the display's budget, scrolling 1,000 blocks | ≤ 1% | M0 with sample data |
| P-6 | Streaming text | At most one update per frame; no fixed delay | M1 |
| P-7 | Idle drawing | 0 frames in 10 s | M0 |
| P-8 | Memory (PSS) with one long session | ≤ 180 MB | M2 |
| P-9 | APK without speech models | ≤ 6 MB | M0 |
| P-10 | Wake network: foreground to first live source | ≤ 1 round trip more than TLS setup needs | M1 |
| P-11 | Approval tap to request on the wire | ≤ 50 ms when live | M1 |
| P-12 | Link mode battery, 3 sources, 8 h screen off | ≤ 2% | M3 |
| P-13 | Widget repaint | ≤ 100 ms, no GPU context | M3 |

P-13 is at risk: a headless run from a killed app took 129 ms before measuring and painting (D-37, D-131). On the phone 2027-01-01 (provisional, cable + warm) the app-open case passed at 32.2 ms median, while the killed-app case took 402.3 ms median (p95 507.3), mostly process start/receiver and font/text work (D-133, `docs/acceptance/2027-01-01-wave6-qa.md`). The budget stays; it is an M3 gate.

P-12 is the least certain number and may need a decision after the first measurement.

## 3. Start

1. Create the surface and load fonts from the APK without copying.
2. One query returns the look settings (mode, language, accent pair), sources, open requests and the newest session rows. The first frame never shows a default mode or colour that the user has replaced; with no stored mode it is dark (D-31).
3. Draw Hub. Everything else, including the vault, speech, other settings and adapters, starts after the first frame.
4. Connect sources in parallel. Transcript pages load when a session opens.

A first run without cache shows the first-run screen, not a loading state.

## 4. Network

- Reuse connections and TLS sessions per source. One light attention stream per source while visible; one full stream for the open session.
- Try candidate addresses with a short head start for the last good one, then in parallel. First valid answer wins. A one-use code is never raced (ADAPTERS §5.1).
- On resume, use the existing socket only after a fast liveness check; otherwise reconnect at once.
- Restart backoff on a network change instead of waiting.
- Page history; ask for deltas or cursors where the source has them; accept compressed bodies.
- Cached content stays on screen during reconnects. The first 5 s are quiet.

## 5. The per-frame path

Scrolling, streaming and animation may not allocate beyond this:

| Work | Allowed |
| --- | --- |
| Scrolling | Rows entering the window; layout reused by key and revision. A frame that only moves something allocates nothing in the app (D-128); `core/test/app/switch_tests.blood` checks it |
| Streaming | Appending to one block buffer that grows geometrically; re-layout of its last paragraph only |
| Animation | Nothing. Exception: the triangles of the donut (D-119) and of a character (D-120) while they move, and the controls of a step, which start one after the other (D-121), and a switch, whose length depends on its speed (D-122). Each ends within a second |
| Bridge | Frames from a fixed pool |

- What only changes its place or opacity goes through `moving.sliding`: the toolkit moves it and nothing is drawn again. `moving.follow` draws the whole screen in every frame.

Change of the colour mode in Settings, build host, release build (D-124). Not measured on a phone:

| | Before | After |
| --- | --- | --- |
| Frames | 19 | 35 |
| Of them drawn anew | 19 | 1 |
| Allocations a frame, mean | 139 | 29 |
| Memory a frame, mean | 37.7 KB | 8.0 KB |
| Largest step | 21.7 dp | 9.6 dp |

- At 120 Hz the GPU set the pace before patches 3 to 5 (D-140); after them most frames wait, probably for an image that the display still shows (D-143). The budget is pixels: a large opaque card costs little inside and much at its border, corners and shade (D-141), so a card that is see-through or has a gradient is the expensive kind.
- Filled boxes are what the GPU of the reference phone is slow at (D-33, D-127). The ground is a triangle, and boxes together cover the display at most 1.25 times on any screen; a test counts them. Only the shade behind an open sheet comes on top of that.
- Every list is virtual with stable keys. Expensive, unchanged subtrees use `col_rev` or `row_rev`. The transcript does it its own way (D-138): rows far off the screen are one gap of exactly their measured height. Since wave 11 the window keeps 640 dp ahead in the direction of scroll and 160 dp behind it (D-146), and settling looks a declared row up by its id instead of scanning the whole transcript. Other lists are not virtual yet (#188): a folder shows 100 entries and sessions come in pages, both with a button for more; the changes of a project have no limit.
- A frame that only scrolls draws nothing anew, and still costs time for **every** node of the tree, on the screen or not. So the number of nodes is a budget: a transcript of 1,000 messages stays below 420, and a test counts them.

Scrolling `session_1000`, build host, release build, with a stand-in for the GPU (D-138). Not measured on a phone:

| | Before | After |
| --- | --- | --- |
| Nodes in the tree | 5,888 | 140 to 170 |
| A frame that only scrolls, median | 1,388 µs | 57 µs |
| A frame that exchanges rows (6 to 18 of 200) | none | about 350 µs |
| The screen built anew | 69.4 ms | 0.35 ms |
| Longest frame while opening | 74.2 ms | 10.4 ms |
| Boxes, triangles, texts and lines drawn | 16, 241, 11, 50 | the same |

After D-146, on the same `session_1000` app bench, release build, three runs: nodes 138–171 → 114–143; a paint tick 55–66 → 51–61 µs median; a window-change tick 330–406 → 300–349 µs median; the number of window changes did not change (5, 9, 19, 28 and 35 in the five scroll cases). The host timer is noisy run to run, and these numbers are not a phone measurement.

- Markdown is parsed once per finished block and incrementally for the open one, off `hub-ui`.
- Code colouring, if added, runs after the first paint and only for visible wells.
- Images are decoded off `hub-ui` at display size, with a bounded cache.
- A tool output longer than 200 lines shows its head and tail and opens on demand.

## 6. Idle, battery and memory

- No polling in the foreground. Ages ("3 min") update on the minute only while visible.
- Hidden screens and stopped widgets schedule nothing.
- Link mode sends the longest heartbeat the connection survives, aligned across sources. A server may set a shorter one: DSH 0.4 sends a ping every 2 s, so P-12 is measured before Link mode is built (D-114).
- The speech model is unloaded after use and on memory pressure.
- Under memory pressure, drop images, then transcript pages, then layout caches. Never drop drafts or the outbox.

## 7. Measurement

`tools/measure/` runs on the reference device through Agent Phone and writes to `reports/measure/`. It has tools for P-1, P-3, P-5, P-7, P-9 and P-13; the others come with the milestone that needs them.

Frames are counted by a probe that `tools/measure/build` puts into a copy of the tree, on top of the same patched Blood as in a product build (D-136). It records each frame that Blood's host hands to the display and writes numbers to the log once a second (one or more short lines, each below Android's 1024-byte log message limit). `debug`, `sample` and `release` hold no counter. The measured app is therefore the `sample` build plus the probe. Its P-3 ends when the frame is handed over; the panel shows it up to two refresh periods later. A dropped log line, a lost input or a change of the refresh rate gives "not measured", not a number.

The wave 11 host simulations in `reports/wave11/proof/` replay recorded phone frames through the real `BloodView` and explain the start of a frame; they never replace a phone measurement. `tools/measure/frames scroll` also saves its log beside the report and says where the time of a frame went: how late it started, Blood's part (wall and CPU), the rest up to the hand-over, and for each late frame whether its own work, its late start or the frame before it was too long. `tools/measure/frames split LOG` reads a saved log again. This explains P-5 and never changes its number. Since wave 10 it also tells the waits apart: for the GPU, for an image of the display, in the present, and for a processor (`held` counts the frames that waited in Vulkan for longer than a fifth of a period); when the frame began on its thread (`main_us`: the main thread before wave 11, the render thread since D-145), and how many images the swapchain has.

| Measure | Method |
| --- | --- |
| P-1, P-2 | Log marker from process start to the first Hub frame; 10 runs, median and worst |
| P-3, P-11 | Input timestamp to presented frame or socket write |
| P-4 | Tap to first full transcript frame, 10 sessions |
| P-5, P-6 | Frame timing during a scripted scroll and a replayed stream |
| P-7 | Presented-frame counter for 10 s on each screen |
| P-8 | PSS after opening a 1,000-block fixture and after 10 min |
| P-10 | Round trips counted on the fake server with added latency |
| P-12 | Battery statistics overnight, against a night with the app stopped |
| P-13 | `tools/measure/widget`: 20 broadcasts to a killed app and 20 with the app open; the median of each must be within target |

**P-13** runs from just before `APPWIDGET_UPDATE` is sent to the return of the last `updateAppWidget` of that broadcast. From a killed app this includes Android's broadcast queue and the start of the process.

- The same build holds the trigger: a small screen in a process of its own. It ends the app's process with a plain kill, waits 1.5 s, and sends the widget the same explicit broadcast as Android's widget service. The product's receiver does the rest. A force stop is not used: after it no widget is updated.
- The parts are `to_process` (to the fork, in steps of 10 ms), `to_receiver`, `thread`, `sizes`, `load` (the library), `blood`, `data` (waiting for the database), `text` (measuring, with loading the fonts), `paint` and `update`. Medians of parts do not add up to the median of the whole.
- No GPU context: a killed app holds no open file of the GPU driver after painting. The trigger has a window and must find such a file in its own process, or the zero counts for nothing. With the app open its view holds one; there the tool only checks that painting adds none.
- Not in the number: what the launcher does with the picture, and a start with cold file caches, as after a restart of the phone.
- A line that is missing, damaged or out of order, a process that was not new, or any other painting in between gives "not measured".

Rules for a valid result:

- Release build, device model, Android version, refresh rate and build id written down.
- Battery above 50%, not charging, battery saver off, device cooled; the same fixture before and after.
- Report median and worst, not only the best run. A missing measurement is written as "not measured".
- Network cases: normal, 300 ms latency, 2% loss, and a dropped connection in the middle of a stream.

Markers carry a name and a time. They never carry a title, address or text.

## 8. Gate

| When | Required |
| --- | --- |
| Performance-sensitive change | Before and after for the affected measures |
| Milestone | Every measure whose "Gate from" has been reached |
| 10% worse but within target | Explained in the change |
| Over target | Blocks milestone acceptance |

Host benchmarks in `tools/check` catch large regressions in decoding, reducers and layout. They do not replace a phone measurement.


## Release size optimization (G01-R2)

`tools/build release` and `tools/build sample` compile the pinned Blood release with `--opt s`
(size optimization). Debug and test builds keep their existing flags. This brings both APKs under
the P-9 6,000,000-byte target without changing the budget, compiler pin or vendored sources.
