# Wave 8 report: why the product scrolls slowly, and a fix

2027-01-01. Based on `main` at `8102778`; version stays `0.0.15`. The wave ran nothing on a phone; P-5 product runs by the lead afterwards are recorded below and in `docs/acceptance/2027-01-01-wave8-qa.md`. M0 and D-33 stay open (60 Hz passes with patches, 120 Hz still fails).

**خلاصه:** علت کار اضافهٔ برنامه هنگام اسکرول پیدا شد: گفتگوی ۱۰۰۰ پیامی کامل در حافظهٔ چیدمان می‌ماند (۵۸۸۸ گره) و Blood در هر فریم همه را مرور می‌کرد. حالا فقط ردیف‌های نزدیک صفحه چیده می‌شوند. روی کامپیوتر، زمان هر فریم اسکرول از 1388 به 57 میکروثانیه رسید و تصویر تغییر نکرد. **تست گوشی (provisional، کابل/گرم): ۶۰Hz با وصله‌های ۱+۲ حالا P-5 را پاس می‌کند (۰٫۰۰–۰٫۳۶٪ over، صفر missed)؛ بدون وصله ۱۰٫۸–۱۲٫۹٪. در ۱۲۰Hz با وصله‌ها ۵۱٫۳–۵۲٫۱٪ over / ۲۶٪ missed — پردازش خودی فقط ۱–۳ فریم دیر است و ۴۰۹–۴۲۲ فریم به‌خاطر فریم قبلی در present دیر شروع می‌شوند.**

## 1. Commits

| Commit on `main` of this copy | What |
| --- | --- |
| `202ebf4` `perf(core)` | Lay out only the rows of a transcript near the screen |
| `c36609d` `feat(tools)` | Probe and `frames` split the time of a frame and keep the log |
| `753ade1` `docs` | D-138, PERFORMANCE, TESTING, ARCHITECTURE |

Cherry-pick in this order; the first two also stand alone. A last commit holds these reports. `team/wave8-patches` is `team/blood-patches` plus the wave 7 commits and the first two above, for profiling only. `team/blood-patches` did not move.

## 2. The cause

The transcript was a plain loop over all messages. Nothing in `core/` used `v.list` or `col_rev`, although AGENTS §5 asks for it. Blood goes through the whole tree several times in **every** frame, also when only the scroll offset changed. S-6c had a few cards, so it never showed this.

I ran the real app on the build host with a stand-in for the GPU, `session_1000`, release build:

| | Before | After |
| --- | ---: | ---: |
| Nodes in the tree | 5,888 | 140–170 |
| **Scroll frame, median** | **1,388 µs** | **57 µs** |
| Frame that exchanges rows | none | ~350 µs; 6 of 200 at 20 dp a frame, 18 at 60 dp |
| Rebuild of the screen | 69.4 ms | 0.35 ms |
| Longest frame while opening | 74.2 ms | 10.4 ms |
| Drawn: boxes / triangles / texts / lines | 16 / 241 / 11 / 50 | the same |

Ruled out on the host: memory allocation (none in a scroll frame), the picture check, and bidi marking or Markdown, which do not run in a scroll frame.

## 3. The change

Rows more than 640 dp off the screen are one gap of exactly their measured height. No height is guessed: a row is drawn until it has been laid out once. Running steps and images are always drawn. Why not `v.list`: D-138.

Four new app tests. The main one compares the shortened with the whole transcript at many places: every box, text and line on the screen has the same position, colour and words. I broke the code in four ways, and each made at least one test fail.

## 4. What the existing phone data says

From the wave 7 JSON files and the S-6c CSV. Ranges are over three runs.

| | Over % | Work median, ms | Time per shown frame, ms |
| --- | ---: | ---: | ---: |
| Product, 60 Hz, unpatched | 45.7–55.4 | 14.9–16.9 | 17.9–18.2 |
| Product, 60 Hz, patched | 20.5–27.3 | 9.7–10.1 | 16.9–17.1 |
| Product, 120 Hz, unpatched | 99.8–100 | 14.5–15.7 | 18.1–18.2 |
| Product, 120 Hz, patched | 98.7–99.2 | 13.0–13.4 | 12.4–12.7 |
| S-6c box cards, patches 1+2, 60 Hz | 0 | 3.9 | – |
| S-6c box cards, patches 1+2, 120 Hz | 6.4 | 2.7 | – |

**Shown by the data**

- At 60 Hz with patches the median frame, waits included, takes 12.3–12.9 ms, less than a period. A typical frame therefore does not start behind the one before. It needs about 6 ms more than S-6c.
- At 120 Hz with patches the median frame takes 16.3–16.6 ms, two periods. Frames overlap all the time, so the 13 ms of "work" also hold late starts.
- There, a new frame is shown only every 12.4–12.7 ms. About 2.5–3 ms of that are waits, so some 10 ms are in use for each frame. That does not fit into 8.33 ms, whatever the starts do.

**Inferred, not proven**

- The 6 ms are the walk over the tree. 1.39 ms on the host would be 4 to 7 times as much on the phone, which fits. The split of `before` and `after` settles it.
- The cause of the slow frames (p95 near 28 ms) is open. The JSON files hold no parts.

## 5. Better data next time

The probe now records when each frame started, Blood's share (wall and CPU) and the hand-over. `frames scroll` saves the log beside its report and counts each late frame as own work or a late start, and says when the frame before was the reason. Formula and gate of P-5 are unchanged. Seven new self-tests. Tried on made-up logs only.

## 6. What to expect on the phone

- **60 Hz with patches:** may come close to the target.
- **60 Hz without patches:** probably still fails. The GPU gets the same work as before, and D-132 explains why that is too slow.
- **120 Hz:** may stay above 1% even with patches. S-6c with almost no work of its own had 6.4% by the strict formula.

## 7. Checks

| | `main` at `753ade1` | `team/wave8-patches` at `17d8ce2` |
| --- | --- | --- |
| `tools/check fast` | Passed | In the full check |
| `tools/check` | Passed: 159 Java, 608 Blood, 275 component, 82 app | Passed, the same counts |
| `tools/build sample`, `release` | Passed | Not built |
| **Image goldens** | **Not run**: no renderer here | **Not run** |
| **Phone** | **Not run on a phone** | **Not run on a phone** |

The commit with these reports came after the checks and changes no code.

| APK of `main` | Bytes | SHA-256 |
| --- | ---: | --- |
| release | 5,404,046 | `4929fd46104fd47f7426a3458947a4e724bbd55b08735bdb23f46a20548c5a54` |
| sample | 5,526,926 | `6ab8ecc37d0140d44a0751ccdb65a91a6f0d085d243564da269f8e4b380da1e4` |

Both are below the 6,000,000 of P-9 and signed with the same throwaway key as before.

## 8. Open

1. **P-5 on the phone**, `PHONE.md`: 24 runs, or 12 if only the `after` builds are run.
2. **TalkBack** past the last laid-out row, and a hard fling. Neither can be tested here.
3. The first frame of a session still lays out every row once.
4. Files, changes, search results and the list of sessions are not virtual either (`ISSUE-NOTES.md`).

## 9. Files

`PHONE.md`, `ISSUE-NOTES.md`, `measure/` (four probes, `SHA256SUMS`), `apk/` (`sample` and `release` of `main`), `profile/` (the host bench and its scripts; they run from `reports/wave8/` of the repository), `logs/`.


## Phone results by the lead (2027-01-01, provisional)

See `docs/acceptance/2027-01-01-wave8-qa.md`: after + patches passes P-5 at 60 Hz (0.00–0.36% over, 0 missed); without patches 10.8–12.9%; at 120 Hz after + patches is 51.3–52.1% over / 26% missed with late_own 1–3 vs late_start/late_behind ~409–422 of ~412–425 late frames. Logs are saved beside each report.
