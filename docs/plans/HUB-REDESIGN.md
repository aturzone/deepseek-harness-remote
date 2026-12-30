# Hub redesign

Status: proposal, waiting for Atur's answers in section 5. No code has changed.

**In one sentence:** replace the DSH wrapper with a fully native hub that shows what every agent on every server needs from you, lets you decide in one tap, and looks like its own product.

Basis: code at `e678b91` (0.0.13), saved renders of the Blood screens, one phone screenshot of 0.0.12, and the DamDast screens. No phone was connected, so no speed was measured and the web screens were not seen running. Every performance number below is a target, not a result.

## 1. Diagnosis

### Why it fails

Three generations are stacked: a web wrapper, a native client labelled "preview", and a theme kit. Each was added beside the previous one, so the product is still "DSH on a phone" with options.

| What you see | Cause in the code |
| --- | --- |
| The main interface is DSH's web page | The README says the app "shows the full DSH interface" in Android WebView. A server opens natively only after it has signed in through a separate "Open native client (preview)" button. |
| Lag | DSH's first web load is 4.32 MB compressed. Moving between list and page swaps two rendering systems. Native chat updates arrive at least 60 ms apart, so streaming text moves in steps. |
| It looks like DSH | The first launch shows DSH's whale, its name and its near-black grey. `tokens.blood` calls itself "the DSH dark theme". |
| It is not a hub | The engine holds one connection at a time, so Home belongs to one server and the others are launch icons. "Claude Code" and "OpenCode" are skins on DSH servers. |
| Home looks unfinished | Equal full-width cards; a ring with an unlabelled "1"; a card showing the *theme name* as if it were status; the server name three times; "Open web view" filling half of the bottom bar. |
| Chat looks unfinished | Clipped title, a stop icon that renders as a blob, one card per tool step, tables as raw `\| a \| b \|`, and "The rest of this answer is in the web view." |
| Tablet looks stretched | Home is the phone column in the middle of an empty screen. |
| Widgets are ugly | Dark text lists and a generic four-button bar. |

The DamDast attempt also copied the wrong things. `docs/design/damdast/NOTES.md` records warm paper `#F5F4EF`; DamDast's ground is cool grey `#F3F4F6`. It misses the signature completely: **an island with a notch cut from one corner and a separate square button docked in that notch.** It also adds borders, which DamDast does not use.

### What still depends on the web view

| Flow | DSH already offers | Action |
| --- | --- | --- |
| Pairing a new phone | `/pairing/request`, `status`, `cancel` | Build natively |
| Older messages, full tool output | `session/events` | Build natively |
| Model choice, rename, search | `session/selectModel`, `rename`, `searchStream` | Build natively |
| Images and files | Images are read through `session/attachment` and sent as prompt content; other files use a separate upload route | Images first; check the upload route in M2 |
| Markdown, links, images, tables | Content is already in the stream | Build a renderer |
| An unknown gateway sign-in page | Nothing general | Explain it and stop; see section 2 |

The local DSH source offers each of these calls, so I found nothing that forces a web view. They still have to be tested against your deployed DSH version.

### Delete, rewrite, keep

| Decision | Items |
| --- | --- |
| **Delete** | `WebShell`, `WebPages`, `WebLayer`, `ShellDock`, `DockSpring`, `EdgeGesture`, `SiteData`, `PageDownload`, `HttpAuthPrompt`, `page_downloads.js`, `panel.blood`, most of `screens.blood`, the whale artwork, Obsidian and the other themes, fake harness skins, the Home "web view" button, the three current widgets |
| **Delete after moving the useful part** | `CookieBridge` (sign-in import), `MicrophoneGate` (used by voice), `FilePicker` (attachments), `Downloads`, `DownloadSink`, `LinkPolicy` |
| **Rewrite** | Every visible screen and component, `tokens.blood`, `identity.blood`, `model.blood`, the UI half of `connect.blood`, `WidgetRenderer`, `docs/DESIGN.md` |
| **Keep** | DSH transport and decoders, session merging, chat and approval state, outbox and drafts, on-device voice, app lock logic, share intake, QR scanner, the existing Java checks and fake DSH server |

The parts below the screen are sound. The shell and everything drawn on it go.

## 2. Product

### Definition

**A native control desk for coding agents that run on your computers.** The phone's job is a short loop: *see what needs me → decide → get back to life.* Long reading and starting work are supported, but they do not define Home.

Working name: **Bandar** (بندر, "port"): short, works in Persian and Latin, and fits the docking shape. Alternatives: **Berth**, **Relay**. None has been checked for trademarks or store conflicts. The line under it: "Your agents, one place."

What *hub* means here:

- **Functionally:** Home combines all servers and harnesses, sorted by what needs you, not by where it runs.
- **Visually:** modules dock into one surface. A harness supplies a mark, an accent and a list of capabilities. It never supplies a screen.

### Structure

```text
First launch ─► Connect ─► Hub Home ◄──────────── Dock (always at the bottom)
                 │ QR         │                    Hub · Sessions · New
                 │ Pair       ├─► Needs you ─► decide in place
                 │ Address    ├─► Session ─► transcript · steps · approval · composer · voice
                 │            ├─► Server ─► workspaces ─► sessions
                 └─ sign in   └─► Settings ─► look · servers · voice · alerts · lock · about

Shared text ─► choose session or new ─► composer        Widget or alert ─► exact session
```

There is no side drawer. At most three levels lie between Hub and a session, and Back always goes one level up.

### Journeys the redesign must win

1. **Approve:** open the app, read the exact command and server, allow it. Two taps, with no session opened.
2. **First connection:** scan, signed in, Hub Home shows real sessions. No page and no second sign-in.
3. **Catch up:** open a session at the first unread message, with twelve tool calls folded into one readable block.
4. **Start:** press New, choose a workspace (last one preselected), speak or type in Persian or English, send.
5. **Bad network:** everything seen before opens instantly with its age; a written message waits and is sent once.

### The web view

**Remove it completely.** A hidden fallback keeps the cookies, permissions, tests and excuses alive. A feature we do not support gets a plain sentence and, where useful, "Open in browser", which uses the phone's browser. An unrecognised gateway gets the same treatment: the app names what it met and says that server is unsupported. A browser sign-in cannot be shared with the app, so the app must not suggest that it helps.

### Future harnesses

A harness arrives as one adapter plus one descriptor (`mark`, `accent`, `capabilities`). Screens ask about capabilities, never names: no `rename` capability means no Rename row. **No skin exists without a working adapter.**

## 3. Visual system

### Three directions

| | A. Docked islands (**recommended**) | B. Paper mosaic | C. Night desk |
| --- | --- | --- | --- |
| Idea | White islands with notches; actions dock into them | Tiles of different sizes, filled with soft harness colours | Dark, dense control surface |
| Ground | Cool grey, mint and ink | Warm paper, sand, mint | Deep navy, mint |
| Strength | Closest to DamDast's grammar, calm, works for lists and chat | Warmest, most expressive Home | Strong at night, high density |
| Weakness | Notch needs custom drawing | Weak for long transcripts; colours compete with state | Feels like another developer tool |

Choose A. Its dark theme already covers C's best use. B can influence the empty states without becoming a second system.

### Shape grammar

```text
Plain island      Notched island         Cluster                 Nested
╭───────────╮     ╭───────────────╮      ╭───────╮╭───────╮      ╭───────────────╮
│           │     │               │      │   7   ││   3   │      │ ╭────╮ ╭────╮ │
│           │     │         ╭─────╯      ╰───────╯╰───────╯      │ │tile│ │tile│ │
│           │     │         │ ╭───╮      ╭────────────────╮      │ ╰────╯ ╰────╯ │
╰───────────╯     ╰─────────╯ │ → │      │                │      ╰───────────────╯
                              ╰───╯      ╰────────────────╯
```

1. Islands are flat: no border, shadow, gradient or blur.
2. An island has at most one notch, and the notch holds that island's one main action. The rest of the island opens details.
3. The notch sits at the trailing bottom corner and mirrors in RTL.
4. Corners are concentric: inner radius = outer radius − gap. Island 28 dp, tile 20, control 14.
5. Gaps show belonging: 6 dp inside a cluster, 20 dp between groups, 12 dp screen margin.
6. Islands combine when they share a subject: a running session docks to its server island. They nest one level only.
7. Never build a screen from more than two consecutive islands of equal size.

### Colour

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| Ground | `#F3F4F6` | `#0E141B` | Screen |
| Island | `#FFFFFF` | `#1B2530` | Content |
| Well | `#EEF0F2` | `#253240` | Nested tile, field, code |
| Ink | `#121416` | `#EEF2F6` | Text, selected chip |
| Quiet | `#5C6167` | `#A3AEBA` | Secondary text |
| Mint | `#2FDAA9` | `#2FDAA9` | Primary action and live state only, with `#121416` on it |
| Mint text | `#08775A` | `#2FDAA9` | Links, success |
| Navy | `#1E2A38` | `#2F4054` | Your messages, paired action |
| Needs you | `#8A4B00` on `#FFE9C2` | `#FFC25C` | Approval, question |
| Failed | `#B3261E` on `#FCE4E1` | `#FF8A80` | Error, destructive action |

The ink, quiet, mint-text, amber and red text pairs on islands or their listed tints are at least 5.3:1. Mint on white is only 1.8:1, so mint is **never** text or the only sign of state on light. Every state also has a shape and a word. Island edges have low contrast on purpose, so no meaning depends on seeing them.

### Type

Bundle **Vazirmatn** (SIL OFL 1.1; includes Latin) for both scripts: Regular, Medium, Bold and ExtraBold, about 0.5 MB uncompressed. DamDast's font files are not used because their licence is unknown. Code uses the system monospace font.

| Style | Size / line | Weight | Use |
| --- | --- | --- | --- |
| Figure | 48 / 52 | 800 | One main number per screen |
| Display | 30 / 38 | 800 | First run, Hub title |
| Title | 21 / 30 | 700 | Island and screen titles |
| Body | 16 / 26 | 400 | Transcript, forms |
| Label | 15 / 22 | 500 | Buttons, rows |
| Note | 13 / 20 | 500 | Time, unit, source |

Sizes follow Android's font scale up to 200%. Persian uses no letter spacing. Numbers, paths, commands and code stay left-to-right inside Persian text. Digits follow the app language.

### Icons, mark and data

- **Icons:** one original set on a 24 dp grid, 2 dp stroke, rounded joins, filled when selected. Harness marks are original glyphs, not vendor logos.
- **Signature mark:** a notched squircle with a small mint tile docked in it. It is the app icon, the loading state and the hub's status: *docked* = calm, *travelling round the edge* = working, *detached and amber* = needs you, *outline* = offline. It replaces the whale; there is no cartoon mascot.
- **State ring:** a square-cornered ring with one number and a **label** in the centre. Segments always have a text legend.
- **Activity:** seven bars, today in mint, counting finished turns seen by this phone. It says "seen by this phone" because we have no complete server history.
- **No invented data.** Cost and token use appear only when a harness reports them.

### Motion

| Moment | Time | Behaviour |
| --- | --- | --- |
| Press | 90 ms | Tile scales to 0.97 |
| Tile or chip change | 180 ms | Quartic ease-out |
| Open island into screen | 280 ms | The island grows from its position and follows a Back gesture |
| Dock or undock | 320 ms | Small overshoot; the signature movement |
| Figure change | 400 ms | Digits roll once |

Reduced motion replaces movement with a 120 ms fade. When nothing is happening, no frames are drawn.

### Components

`Island`, `NotchIsland`, `DockTile`, `Cluster`, `Row`, `Chip`, `ActionPair` (wide mint + square navy), `Field`, `Toggle`, `StateRing`, `Bars`, `HubMark`, `HarnessMark`, `StepGroup`, `Approval`, `Bubble`, `CodeWell`, `Table`, `Composer`, `Dock`, `Sheet`, `Notice`, `Skeleton`. Screens may use only these.

### Screens

**First run and Hub Home**

```text
╭──────────────────────────╮   Hub                          ⚙
│        ▟█▙               │   ╭────────────────────────────╮
│        ▜█▘▪              │   │ ⚠ Needs you · 2            │
│                          │   │ Run: git push origin main  │
│  Your agents,            │   │ DSH · office · 1 min       │
│  one place.              │   │ [ Deny ][ Allow ]    ╭─────╯
│                          │   │                      │ ╭───╮
│  Connect a computer that │   ╰──────────────────────╯ │ → │
│  runs DSH.               │                            ╰───╯
│                    ╭─────╯   ╭────────────╮╭──────────────╮
│                    │ ╭───╮   │ ◰  3       ││ ▂▄▁▆▃▅█      │
╰────────────────────╯ │ ▣ │   │ running    ││ 14 turns     │
 Scan QR code          ╰───╯   ╰────────────╯╰──────────────╯
 Pair or enter an address      ╭────────────────────────────╮
                               │ ◆ office     2 run · now   │
                               │ ◆ laptop     offline · 3 h │
                               ╰────────────────────────────╯
                               ╭ Hub ╮╭ Sessions ╮╭   ＋   ╮
```

Without anything waiting, the first island becomes the running sessions; with nothing running, the last session with "Continue". Empty islands are not shown. The first run has one sentence and three ways in, with no tutorial.

**Connect and pairing**

```text
Scan: camera fills an island;     Pair: ╭──────────────────────────╮
the torch tile is docked.               │  4 7 2 – 9 1 5           │
Below: Pair · Enter address.            │  Compare this code on    │
                                        │  office, then allow it.  │
Sign in: server name, user,             │  1:42 left        ╭──────╯
password, one mint action.              ╰───────────────────╯ [✕]
```

The code format shown is illustrative; DSH supplies the code. Every failure names the failed step (phone network, address, certificate, gateway, DSH sign-in) and offers one action.

**Server, workspaces and sessions**

```text
╭ All ╮╭ ◆ office ╮╭ ◆ laptop ╮     server chips; no separate picker screen
╭ Search sessions ─────────── ⌕ ╮
╭───────────────────────────────╮
│ ▸ harness-remote          6   │   one island per workspace
│   ■ Fix widget crash   now    │   running
│   ▲ Release 0.0.14     1 min  │   needs you
│   ○ Store migration    2 h  ╭─╯
╰─────────────────────────────╯ [＋]   new session in this workspace
```

**Session**

```text
‹ Fix widget crash          ⋯        Approval, above the composer:
  ◆ office · harness-remote          ╭────────────────────────────╮
        ╭──────────────────────╮     │ ▲ Run this command?        │
        │ your message (navy)  │     │ ╭────────────────────────╮ │
        ╰─────────────────────╮╯     │ │ rm -rf build/          │ │
Answer text sits directly on the     │ ╰────────────────────────╯ │
ground, full width, no bubble.       │ office · ~/work/remote     │
╭──────────────────────────────╮     │ [   Deny   ][   Allow   ]  │
│ ✓ Read 4 files               │     ╰────────────────────────────╯
│ ✓ Edited WidgetRenderer.java │
│ ▪ Running tests        0:12  │     Voice: the composer becomes one
╰──────────────────────────────╯     island with live level bars, the
╭ ＋  Message…        🎙 ╮╭ ↑ ╮     text as it is recognised, and
╰────────────────────────╯╰───╯     Cancel · Insert. Never auto-sent.
```

Consecutive steps share one island and open to full output. Allow and Deny have equal size. Wider permissions ("always allow") are behind a separate row that states their scope. While a turn runs, the send tile becomes Stop. Code scrolls sideways in a well; a wide table scrolls inside its island.

**Settings, lock, share**

```text
Settings: grouped islands       Lock: ground + mark      Share: text preview island,
Look (live preview tile)        in "docked" state,       then "New session" and the
Servers and sign-in             one Unlock action,       last sessions of all servers.
Voice · Alerts · Lock · About   no server names.         Choosing opens the composer.
```

A server has a name, colour and alert preference. There is one look for the whole app: Light, Dark or System. Per-server themes are removed.

**Launcher widgets**

```text
Attention 4×2            Hub 2×2          New 2×1
╭───────────────────╮    ╭─────────╮      ╭─────╮╭─────╮
│ 2  need you       │    │  ◰ 3    │      │  ＋ ││  🎙 │
│ git push… office  │    │ running │      ╰─────╯╰─────╯
│ 09:41         ╭───╯    │ 09:41 ╭─╯
╰───────────────╯ [→]    ╰───────╯[→]
```

Widgets follow the system light or dark setting and always show the time of their data. Approvals open the app; they are never answered from the launcher.

**Sizes**

| Width | Layout |
| --- | --- |
| Under 600 dp | One column with the dock at the bottom |
| 600–839 dp | Hub in two columns of clusters; the session is full screen |
| 840 dp and over | Rail island · session list · open session. Hub Home uses three columns. |
| Under 480 dp high | Dock becomes a side rail; the approval scrolls and its buttons stay visible |

## 4. Engineering plan

### Architecture

```text
Blood   screens ─► components ─► tokens · text tables
           ▲ snapshots/changes       │ actions
           │                         ▼
JNI     numbered, versioned messages (C: bridge only)
           ▲                         │
Java    HubEngine ── Store v4 ── Outbox ── Alerts/Widgets
           ├─ Source "office"  ─► DshAdapter
           ├─ Source "laptop"  ─► DshAdapter
           └─ Source "box"     ─► OpenCodeAdapter (later) · GatewayAdapter (later)
```

`HubEngine` replaces the single connection. While the app is visible, each server has one light connection for session status and requests; only the open session has a full stream. Adapters never touch UI, and screens never see DSH types.

**Adapter v2:** `connect`, `signIn`, `pair`, `watchSessions`, `watchRequests`, `openSession`, `readHistory(cursor)`, `readOutput(ref)`, `prompt(idempotencyKey)`, `answer`, `cancel`, `create`, plus optional `rename`, `search`, `models`, `attach`. Content uses neutral blocks: text, code, table, image, step, request, notice, unknown. An unknown block shows a readable summary and never disappears.

### Data: Store v4

| Table | Content |
| --- | --- |
| `sources` | Name, address, harness, capabilities, colour, alert choice, last contact |
| `projects`, `sessions` | Neutral rows keyed by source, with state, unread and last activity |
| `requests` | Open approvals and questions from every source |
| `blocks` | Cached transcript pages; the latest 30 sessions as today |
| `activity_days` | Finished and failed turns seen by this phone |
| `outbox`, `drafts` | Kept |

Web columns and `assets` go away. Migration runs in one transaction on a copy and replaces the old file only on success. Servers, drafts and unsent messages must survive. Sign-ins move from Android's web cookies to a Keystore-encrypted store; if one cannot be moved, its server stays and asks to sign in again. That importer is the only code allowed to touch `android.webkit`, and it is deleted one release later.

### Errors and offline

Each source has one state: `live`, `connecting`, `stale(age)`, `needs sign-in`, `refused(reason)`. One failed server never blocks Hub Home. Reconnection backs off from 1 s to 60 s and restarts at once when the network returns. An approval is never queued offline. A prompt with an unknown result is checked before it is sent again.

### Targets, measured on your phone

| Measure | Target |
| --- | --- |
| Cold start to usable cached Hub | ≤ 700 ms |
| Tap to first changed frame | ≤ 50 ms |
| Open a cached session | ≤ 150 ms |
| Frames over budget while scrolling 1,000 blocks | ≤ 1% |
| Streaming text | At most one update per frame, no fixed 60 ms wait |
| Drawing while idle | 0 frames in 10 s |
| Memory with one long session | ≤ 180 MB |
| APK without speech models | ≤ 6 MB |

### Proposed files

```text
core/ui/       tokens, type, island, notch, controls, data, mark, motion
core/screen/   first_run, connect, hub, sessions, session, new, settings, lock, share
core/state/    hub, source, session, compose, route
core/text/     en, fa, blocks (inline Markdown parser)
android/java/… hub/ · adapter/dsh/ · store/ · auth/ · widget/ · platform/
```

### Milestones

One rule applies throughout: **a feature that has not been redesigned is absent, not shown in the old style.** The old app stays installed until M1 is accepted.

| Stage | You can see | Exit condition |
| --- | --- | --- |
| **S0 Design on the phone** | Hub, Connect, Session with approval, Settings and one widget as real Blood drawings with sample data; light, dark, English, Persian | You approve the look **before** wiring starts. Notch, font and scrolling pass on the phone. |
| **M1 Hub** | New shell, all servers on Home, QR, pairing, sign-in, session browser, approvals, readable session with text, code, history and send | Journeys 1, 2 and 5 pass. No web view in the app and no DSH visuals. |
| **M2 Session** | Full Markdown and tables, tool output, attachments, model, rename, search, voice, New flow | Journeys 3 and 4 pass. A full day of use needs no browser. |
| **M3 Everywhere** | Widgets, alerts, share, lock, tablet, complete Persian, accessibility | Every target is measured; this is the first release of the new product. |
| **M4 Second harness** | OpenCode through its own adapter | No screen file contains the word OpenCode. |
| **M5 Gateway** | Claude Code and others through one program on your computer | Needs its own design first; I do not promise it here. |

S0's main technical risk is the notch. Blood has per-corner radii, app fonts, RTL layout and virtual lists. I found no general filled-path drawing, and one canvas accepts 128 triangles. S0 tries overlapping flat shapes with a small triangle-built inner corner. The fallback is a ground-coloured ring behind the docked tile. If neither has clean edges, we add a filled-path primitive to Blood before M1.

### Tests and how it feels

- Keep the current protocol checks and add adapter, migration, multi-server and unknown-block cases.
- Compare rendered pixels for every component in light, dark, RTL and 200% text. Today's UI tests draw no pixels.
- Fail the build if `android.webkit`, "whale" artwork or a raw colour appears outside its allowed file.
- On the phone, record each journey and collect frame times on fast, slow and lost networks.
- Put each screen beside DamDast at the same size and list the differences.
- You perform the five journeys yourself without instructions. Passing tests do not replace this.

## 5. Questions for Atur

"OK" accepts the recommendation.

### Blockers: these change what is built first

| # | Question | Options | Recommendation | Why it matters |
| --- | --- | --- | --- | --- |
| 1 | What is it called, and is it a new app? | a) Bandar · b) Berth · c) Relay · d) your name. New name in the same app, or a new package? | **Bandar, same package**, so servers and drafts survive an update | A new package cannot read the old app's data without an export |
| 2 | Which direction, and which default? | A docked islands · B paper mosaic · C night desk; light, dark or system | **A, following the system**, designed light-first | Every component depends on it. DamDast is cool grey; if you meant *warm* paper, say so now. |
| 3 | Do we remove the web view completely? | a) fully · b) hidden legacy for one release · c) keep it | **a)**, with "Open in browser" for unsupported items | b) keeps most of the old shell and its failures |
| 4 | Which harnesses are real in the first release? | a) DSH only, ready for others · b) DSH + OpenCode · c) also Claude Code/Codex through a gateway | **a)**, then OpenCode as M4 | b) delays the first complete app; c) needs a program on your computer |
| 5 | What must work while the app is closed? | a) data refreshes on opening, with short alerts after leaving · b) a permanent connection with a fixed Android notification · c) push through a relay we run | **a) for M1, decide b) or c) before M3** | Today alerts stop about 30 s after leaving. Without b) or c), "needs you" cannot be reliable on a closed phone. |

### Preferences: I can start with the recommendation

| # | Question | Options | Recommendation | Why it matters |
| --- | --- | --- | --- | --- |
| 6 | What leads Hub Home? | a) needs you + running · b) servers · c) recent sessions · d) activity figures | **a)**, then figures, servers | Decides the first thing you see each time |
| 7 | What must chat do in M2? | a) read, reply, approve, voice, attachments, model · b) also files, diffs and terminal | **a)** | b) is another product area; diffs would be my next addition |
| 8 | Language and font? | English only · Persian only · both; Vazirmatn or a font you license | **Both, complete RTL, Vazirmatn** | Affects every layout; DamDast's font needs a licence |
| 9 | How expressive should motion and art be? | a) quiet · b) docking movement + living mark · c) character mascot | **b)** | c) needs an illustrator to look professional |
| 10 | Which widgets? | Attention, Hub, New; or another set | **These three** | Fewer, better widgets; content depends on question 5 |
| 11 | Which devices come first? | Your phone · tablet equally · all Android phones | **Your phone; tablet complete in M3.** Please name the model and Android version. | Sets the measurement device |
| 12 | What is the pace and quality bar? | a) you approve S0 and each milestone · b) one final delivery | **a)**; nothing is released before M3 | Prevents another large miss |

On pace: writing the code is the short part for me, roughly an hour of output for S0–M3 if it stays near 500,000 tokens. Builds, corrections, phone tests and your reviews come on top, and I have no measurement for them, so I give no date.

## 6. Risks and decisions

| Risk | Response |
| --- | --- |
| The notch looks rough or draws slowly | Settled in S0, before any screen depends on it |
| Your DSH or gateway version differs from the source I read | Test pairing, history and sign-in against your server at the start of M1, with your permission |
| Rebuilding loses servers, sign-ins or unsent text | Migrate a copy; keep the old file; test with a copy of real-size data |
| Several live connections drain the battery | Light connections only while visible; measure in M1 |
| Pretty screens hide weak daily use | The five journeys decide acceptance, not screenshots |

**Non-negotiable**

- No web view, JavaScript or DSH visual style in the product.
- Hub Home covers all servers. No fake harnesses, metrics or freshness.
- An approval always shows the exact action, server and folder. Nothing is approved by swipe, widget or accident.
- Secrets never enter logs, screenshots, widgets or backups.
- Contrast, TalkBack, 48 dp targets, 200% text, RTL and reduced motion are part of each component.
- Blood draws the app; Java handles Android and transport; C remains a bridge.

**To approve or correct**

1. Bandar, in the existing package.
2. Docked islands, light and dark, following the system.
3. No web view; unsupported items open in the browser.
4. DSH first with a neutral adapter; OpenCode second; a gateway only after its own design.
5. Closed-app alerts are decided before M3.
6. S0 comes first: you see and approve the real design on your phone before anything is wired.
