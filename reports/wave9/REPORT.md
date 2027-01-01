# Wave 9 report: improved Blood, and what makes 120 Hz late

2027-01-01. Branch `team/blood-improved`, from `main` at `de9bbe7`. Version stays `0.0.15`. The wave itself ran nothing on a phone; phone P-5 runs by the lead afterwards are recorded at the end and in `docs/acceptance/2027-01-01-wave9-qa.md`.

**خلاصه:** علت اصلی دیر رسیدن فریم‌ها در ۱۲۰ هرتز پیدا شد: خود GPU برای هر فریم حدود ۱۰٫۸ میلی‌ثانیه وقت می‌گیرد، نه ۸٫۳. «منتظر ماندن» در `present` نتیجهٔ آن است، نه علت. چهار وصلهٔ تازهٔ Blood اضافه شد: سه تا کار GPU را کم می‌کنند و یکی صف پُرماندهٔ نمایشگر را خالی می‌کند. روی سه درایور کامپیوتر، تصویر پیکسل‌به‌پیکسل یکسان ماند و زمان GPU کم شد. **هنوز روی گوشی اندازه‌گیری نشده، پس نمی‌گویم که P-5 در ۱۲۰ هرتز قبول می‌شود.** نسخه‌های آمادهٔ اندازه‌گیری و مراحل در `PHONE.md` است.

## 1. Result

- Patches 1 and 2 are on the branch, and four new ones, 3 to 6. All checks and builds pass.
- **P-5 at 120 Hz is not shown to pass.** The phone decides; three probes are ready for it. Gate and formula are unchanged.
- No change for the widget's thread and for other long lists; sections 6 and 7 say why.

## 2. Commits, to cherry-pick in this order

| Commit | What |
| --- | --- |
| `056bcd7` | Patches 1 and 2 with the staged-copy mechanism (`e9bbcbf`, clean pick) |
| `bd69278` | Patches 3, 4, 5. D-140, D-141 |
| `1795600` | Patch 6, and the guard accepts Blood's Java view. D-142. Can be reverted alone |
| `ca29aab` | Docs: TESTING, PERFORMANCE, CORE-TIMELINE, notes at D-134, D-136, D-138 |
| last | These reports and the small proof scripts |

`main` of this copy did not move. `vendor/blood` is unchanged.

## 3. The cause at 120 Hz

Waves 7 and 8 read the late starts as blocking in `present()`. That was the effect. Two things are behind it:

1. **The GPU is too slow for the frame.** With patches 1+2 the phone logs of wave 8 show about 10.8 ms from one hand-over to the next (median; the middle half is 9.8–12.5), against 8.33. The host waits more than 2 ms in about 97% of the frames. It follows the content and not the phase to the vsync. The costs measured in S-6c predict about 10.0 ms for real frames of the product, if text costs as much as a plain fill, which is a guess.
2. **The display queue stays full.** After one missed refresh the view at once starts the next frame for the vsync it missed. One more buffer then waits for good, and every later frame blocks and starts late, for 10 to 150 frames. In S-6c these are 80 of 84, 78 of 83 and 59 of 62 late frames (ways d, e, h).

Patch 1 missed the product's cards because they have a border: one border sends the whole card through the long shader.

## 4. The patches (`patches/`, the same files as in `vendor/patches/blood/`)

| Patch | Does | Lines |
| --- | --- | ---: |
| `0003…opaque-ground-as-clear-colour` | A full opaque box at the bottom is the clear colour. As offered upstream | 137 |
| `0004…triangle-ground-as-clear-colour` | The same for our triangle ground (D-127 stays) | 125 |
| `0005…inside-of-large-quads-without-blending` | Large opaque cards: the edges keep their shader, the inside only writes its colour | 501 |
| `0006…let-a-full-display-queue-drain` | `BloodView` leaves one vsync out after two blocked late starts in a row, at most once in 250 ms | 158 |

About half of these lines are tests and the shader's words.

## 5. What is proved, and what is not

| Claim | Proof |
| --- | --- |
| Same pixels after patches 3–5 | 25 real frames equal on Intel, NVIDIA and llvmpipe, and on Intel and NVIDIA in the encoded mode. Random scenes: 150 on Intel, again turned by 90°; 50 on NVIDIA; 50 turned by 270° and 50 encoded on Intel, 50 encoded on NVIDIA. **No text in these frames**; the patches do not touch its drawing |
| Less GPU work, build host | Median of 21 real frames without text: Intel 2,597 → 1,289 µs, NVIDIA 1,900 → 1,174 µs |
| Upstream's tests | `vulkan_android_test.c` with the new cases: clang `-Werror`, and gcc with ASan and UBSan. The test of patch 4 and the one for cards in patch 5 failed first without their code. 7 broken versions of patch 5 and 7 of patch 6 were all caught; an 8th of patch 6 showed a useless line, which is gone |
| The rule of patch 6 | A test on a plain JVM. On the recorded frames of S-6c it acts 50 times rightly and 5 times wrongly in the product-like ways (d, e, h, i, k) |

| Not proved | Best guess |
| --- | --- |
| GPU time on the Adreno | The S-6c costs predict about 5.5 ms instead of 10. Text may make it more |
| `over%` with patch 6 | Offline, on S-6c frames, as if each right skip healed the queue: way d 6.4 → 2.5, e 6.7 → 3.1, h 4.9 → 1.5, k 4.1 → 1.6, i 1.1 → 1.1. **These stay above 1%**, without the gain of patches 3–5, which S-6c did not have together with it |
| Same pixels on the Adreno; no visible jump from patch 6; TalkBack past 30 rows | Open, in `PHONE.md` |
| `BloodView` with patch 6 as a whole | Compiled and read through. No host test runs the view itself, only the rule |

## 6. Widget beside scrolling (S-3w)

No change. The five runs without the widget reach from 36.9 to 56.6% and cover all five with it (49.0–53.2), so the data shows no cost. The view's thread already has a much higher priority. P-13 is over its budget from a killed app (402 ms against 100), and a lower priority could only add to that. The app also never repaints ten times a second. Recorded in D-134.

## 7. Other long lists (#188)

Not windowed. A folder shows 100 entries and sessions come in pages, both with a button for more. Only the changes of a project and its worktrees have no limit. The code of D-138 knows the rows of a transcript; these lists would need their own. The text for the issue is in `ISSUE-NOTES.md`.

## 8. Checks

| | Result |
| --- | --- |
| `tools/check guards` | Passed on each commit |
| `tools/check fast` | Passed on `1795600`; only docs changed after that |
| `tools/check` | Passed on `ca29aab`: 159 Java, 608 Blood, 275 component, 82 app, 88 measurement self-tests |
| `tools/build sample`, `release` | Passed on `ca29aab`. Both APKs hold both shaders and the class of the patches |
| Image goldens | **Not run**: the host lacks the renderer's tools |
| Phone | **Not run** |

The guard has new cases: a file of the view's folder is allowed, the folder above it is not, a product file cannot be left out as if it were a test. The APK inspection now also fails when a class of a patch is missing.

## 9. Risks

- Patch 5 adds draws and pipeline switches, at most 32 cards a frame. On a tile-based GPU that should be cheap; not measured there.
- If the GPU stays too slow in spite of patches 3–5, patch 6 skips up to four vsyncs a second without healing anything. `patches1-5` against `patches1-6` shows it.
- Patches 4 to 6 are our own and not offered upstream yet; a draft is in `ISSUE-NOTES.md`. Each new pin of Blood has to fit them again.

## 10. Files

`PHONE.md`, `ISSUE-NOTES.md`, `measure/` (three probes), `apk/` (sample, release), `patches/`, `proof/` (tools and scenes), `logs/`.


## Phone results by the lead (2027-01-01, provisional, cable/warm, fixed probe)

- **60 Hz:** patches 1+2 over 0.00%, patches 1–6 over 0.48% (missed 0%) — both pass (one run each so far).
- **120 Hz:** patches 1+2 over 52.65 / 57.75%; patches 1–5 over 8.81 / 8.96%; patches 1–6 over 7.49 / 14.84% (missed 1.9–2.8%). **Still fails the ≤1% gate**, though D-140/D-141 remove most of the GPU cost. Remaining p95 work 8.5–10.8 ms vs 8.33 ms period; text/remaining shader and queue tail remain.
- Logs and reports: `reports/wave9/phone/`; details `docs/acceptance/2027-01-01-wave9-qa.md`.
