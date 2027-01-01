# Wave 6 report: why 120 Hz fails, and how to measure the widget

2027-01-01. Version stays `0.0.15`. Based on `867268b`, committed on `main` as `ec0fe6b`. **S-6c, P-13 and the offline widget state ran on the phone on 2027-01-01** (`docs/acceptance/2027-01-01-wave6-qa.md`). M0 and D-33 stay open. The owner questions were answered by Claude under the owner's delegation (D-135..D-137): no triangle cards; carry patches 1+2 via staged patches only if no usable upstream fix by 22 Jan; upstream issue posted as https://github.com/anomalyco/blood/issues/14387.

**خلاصه:** یک علت اصلی افت فریم در کد خود Blood پیدا شد: با سه تصویر، هر فریم تا پایان فریم قبلی روی GPU صبر می‌کند. S-6c روی گوشی تأیید کرد: وصله‌های ۱+۲ افت فریم ۱۲۰ هرتز را از ۵۹٫۳۵٪ به ۰٫۵۰٪ (نمایش ۰٫۶۴٪) رساندند و وصلهٔ ۳ روی گوشی کار کرد (cleared 100٪، GPU 7.66→6.25ms)؛ ولی over٪ سخت‌گیرانهٔ P-5 در ۱۲۰ هرتز ۶٫۴–۶٫۷٪ ماند و بدون کارت هم ۱٫۱۴٪ است. P-13: برنامه باز ۳۲٫۲ms (پاس)؛ برنامه کشته‌شده ۴۰۲٫۳ms (رد، عمدتاً شروع پروسه/دریافت ۱۹۳ms و متن ۱۲۸٫۵ms). جزئیات در `docs/acceptance/2027-01-01-wave6-qa.md`.

## 1. The 120 Hz floor (D-132)

| Question | Answer | How sure |
| --- | --- | --- |
| A fault of S-6b? | Partly. It rounded gaps, so steady small delays counted as on time, and it counted the finger and the pauses. By time the product loses **19.2%** at 60 Hz (not 2.71%) and the upstream patch **14.4%** at 120 Hz (not 7.17%) | Counted again from the recorded numbers |
| A cost in Blood that is not the shader? | Yes. Two fences serve three images, so each frame waits for the one just before. Where the GPU sets the pace, a frame lasts its GPU time plus 1.6 to 2.5 ms | The wait: shown by a test with Blood's code. That it explains the whole gap: likely, needs S-6c |
| Still a cost of filling? | Yes. The product's cards take 18.4 ms, too much for 60 Hz as well | Measured in wave 4 |
| The 5% lost without any cards? | Not explained. Part comes from the way of counting | Open, S-6c |
| Can we configure it away? | No. Image count, present mode and fences are fixed inside Blood's host; its Java already asks for the peak rate. So the product did not change | Read in the source |

**Upstream.** The patch of wave 4 was not complete. There are now three: short shader, no wait for the frame before, ground as the clear colour. New tests failed before and pass now, with sanitizers; the series applies to the pinned commit. The third gives equal pixels on three host drivers and takes another third off the GPU time there. While checking it I found that it would never have acted on the phone, because of rounding of the screen size; that is fixed and tested.

**S-6c** tries each patch by itself and together, in one APK without taps.

## 2. Other work

| Task | Result |
| --- | --- |
| P-13 (D-133) | `tools/measure/widget`, from a killed app and with it open, split into parts. 32 new self-tests. A fresh headless run cannot be measured from logs of the product: it writes none |
| S-3 (D-134) | The old spike does not cover the widget beside the view. By reading it is safe; on the host 277,822 runs beside 60,000 frames were all right. Spike S-3w for the phone is built. Memory rose in both host runs, by 24 and 57 MB; no leak was seen, and none is ruled out |
| S-4 | One fault found and fixed: in a hidden field the selection stood at the wrong dot for Persian and emoji. New tests for mixed text, selection and sending |
| Widget states | `calm`, `offline_stale` and a new sample case `offline` put each state on the phone; a test checks what each says |

## 3. Checks on the final tree

| Check | Result |
| --- | --- |
| `tools/check fast`, `tools/check` | Passed: 159 Java, 604 Blood, 275 component frames, 77 app frames, 80 measuring self-tests |
| `tools/build sample`, `release` | Passed. Release 5,387,662 bytes, sample 5,510,542; the limit is 6,000,000. No probe in either |
| `vendor/`, `android/` | Unchanged |
| Patches | Renderer and text tests pass on the patched copy |
| **Image goldens** | **Not run**: this computer has no renderer for them |
| **Phone** | **Not run** |

Logs: `logs/`. SHA-256 of every APK: `SHA256SUMS`.

## 4. For the owner to decide

1. **Until Blood is repaired, how do the cards get fast enough?** They can be drawn as triangles in our own code. S-6b showed 18.4 → 8.8 ms, enough for 60 Hz but not for 120. Edges differ by up to 3 of 255, so it needs your word (D-05). I recommend it if S-6c confirms the numbers.
2. **If upstream takes long, may we carry the three patches?** That changes I-14.
3. **Post the Blood issue?** I recommend after S-6c, about 8 minutes on the phone.

## 5. Where things are

`PHONE.md`: all commands and how to read them. `ISSUE-NOTES.md`. `D-33/`: issue draft, patches, recount, host numbers. `spikes/S-6c`, `spikes/S-3w`. `measure/`: probe APKs. `apk/`.
