# Wave 10 report: why 120 Hz still fails P-5, and one more Blood patch

2027-01-01. Branch `team/blood-improved2`, from `main` at `400a3e3`. Version stays `0.0.15`. The wave itself ran nothing on a phone; phone P-5 by the lead afterwards is recorded at the end and in `docs/acceptance/2027-01-01-wave10-qa.md`. Gate and formula of P-5 are unchanged.

**خلاصه:** هدف ۱٪ در ۱۲۰ هرتز با کارِ روی کامپیوتر **به دست نیامد**، و داده‌ها نشان می‌دهند که با وصله‌های فعلی هم به دست نمی‌آید. محتمل‌ترین علت این است: با سه تصویر در صف، بیشتر فریم‌ها منتظر تصویری می‌مانند که نمایشگر هنوز نشانش می‌دهد. وصلهٔ ۷ یک تصویر چهارم می‌گیرد. بهترین نتیجهٔ ممکن آن روی همان داده‌های موج ۹ بین ۳٫۴ و ۶٫۵ درصد است (به‌جای ۷٫۵ تا ۱۴٫۸). آزمایش روی گوشی با چهار نسخهٔ آماده در `PHONE.md` است.

## 1. Result

- **P-5 ≤ 1% at 120 Hz is not reached and not in reach of patches 1–7.** The best that patch 7 can do on the runs of wave 9 is 3.4–6.5%, where they measured 7.5–14.8%. How much of that the phone gives is open.
- New: patch 7, a fourth swapchain image (D-143). No pixel changes.
- New: the measurement build tells each wait of a frame apart, so the next phone run shows the cause directly.
- **For the owner to decide:** an optional patch 8 on its own branch is worth about 1 point more, but it changes how the last pixels of a fling move.

## 2. Commits

| Commit | What |
| --- | --- |
| `0e80d24` | Patch 7, its pin, D-143, CORE-TIMELINE |
| `ff463d5` | The measurement build and its reader, PERFORMANCE §7 |
| last | A correction at D-142, these reports, the proof scripts |
| `0fa50d6` on `team/blood-improved2-fling-tail` | Optional patch 8, D-144 as a proposal. **Not** in the series; it sits on `ff463d5` and picks alone |

`main` of this copy is still `400a3e3` and `vendor/blood` is unchanged. Three files in `reports/wave9/` were already modified in this copy when I began, with older text that lacks the phone results. I left them alone and committed none of them.

## 3. The most likely cause

From the phone recordings of waves 6 and 9:

1. **The GPU seems to keep up now.** With patches 1–5 or 1–6 a free frame is done 4 to 5 ms after its vsync. But 58 to 67% of the frames wait more than 1.5 ms, mostly 4.5 to 7 ms.
2. **They wait for the display, by way of the GPU.** S-6c has GPU times. `vkQueuePresentKHR` hardly ever returned before the GPU was done with the frame before (0–5.5% in the ways that matter). With a light picture and 3 images the GPU began 3.7 ms after it got the work, idle until the display let go of the image. With 4 images it began after 0.4 ms; that way also used mailbox. Wave 9 has no GPU times, so that its waits are the same is inferred. The new probe tests it.
3. **It feeds itself.** One slow frame is enough to get there. Each frame then ends near the next vsync, so the next one starts late. 80, 91, 76 and 161 of the 106, 116, 92 and 197 late frames came right behind a frame that had ended after their vsync, even without its own wait. Without any waiting, 35, 39, 25 and 60 late frames are left in the replay.

**Patch 6** rarely acts: its rule fired 3 and 6 times in its two runs at 120 Hz and never at 60 Hz. It stays as a net; one probe leaves it out, so that the phone can judge it.

## 4. What the fixes can give

A replay of the recorded frames, checked first against what was measured (`proof/replay.py`):

| Run at 120 Hz | Measured | Replay | No waiting: best case of patch 7 | And optional patch 8 | And every start quicker |
| --- | ---: | ---: | ---: | ---: | ---: |
| Patches 1–5, run 1 | 8.81 | 8.94 | 4.50 | 3.68 | 2.64 |
| Patches 1–5, run 2 | 8.96 | 9.02 | 4.30 | 3.25 | 1.90 |
| Patches 1–6, run 1 | 7.49 | 7.73 | 3.41 | 2.64 | 1.96 |
| Patches 1–6, run 2 | 14.84 | 14.96 | 6.47 | 5.67 | 4.00 |

These are limits, not forecasts. They assume that the waits vanish and that the work of a frame stays the same. The last column is no patch: it takes starts within 1.3 ms and a hand-off of 0.4 ms. My first model of the queue looked better (2.5–4.5%), but it could not reproduce two of the four runs, so I dropped it.

**Direct sign from the phone:** S-6c already ran 4 images in FIFO (way k, patch 1 only, one run): 4.08% against 6.41% with 3 images and patches 1+2 (way d). That picture was heavy for the GPU, and its waits stayed.

**What remains after that:**

| Cause | Size per run of about 1,600 frames | Could Blood change it? |
| --- | --- | --- |
| Frames with more than 3 ms of processor time | 50–94 | Partly. Mostly rows that enter the window of D-138; the profile is flat, no single hot spot |
| The thread does not get a processor for more than 2 ms | 26–42 | Only by working less |
| Start: 1.65 ms after the vsync, 1.0 ms after a late frame | Every frame | Yes: start frames on the render thread while a fling runs, instead of over the main thread. A rewrite of the view's frame loop, which I did not want to do without a phone |
| Rests before the last pixels of a fling | 13–18 missed | Yes: optional patch 8 |

**Mailbox was not taken**, although it would pass the gate at 0.21%. It lost 4.49% of the refreshes on the display, and P-5 does not see those. That would be a better number and a worse picture.

## 5. Proved on the host, and not proved

| Proved | How |
| --- | --- |
| Patch 7 asks for one image more, within the limits of the surface | Upstream's `vulkan_android_test.c` with new cases, which failed first; clang `-Werror`, and gcc with ASan and UBSan |
| The same pixels | Patches 1–6 against 1–7: 25 app frames, the same turned and encoded, and 150 random scenes, equal on Intel, NVIDIA and llvmpipe. No text in these frames. No shader changed |
| The patched code ships | The compiled form of patch 7 is in sample, release and the three probes that should have it, and not in `patches1-6`. Shaders and class of patches 1–6 are there too |
| The probe reads right | Its C code ran on the host with known waits and work, and `_measure.py` read them back. P-5 stays the same number |
| Optional patch 8 | JVM test: no rest, same last pixel, at most 4 pixels ahead of the curve; two broken versions were caught. Upstream's tests, `tools/check fast` |

| **Not** proved | |
| --- | --- |
| That patch 7 lowers P-5 on the phone, and by how much | Only the limits above |
| That the phone gives 4 images | Asked the same way in S-6c and got 4. The probe prints it |
| Memory | One image more is 10.4 MB by calculation. P-8 was not measured |
| Equal pixels on the Adreno, and the look of a fling with either patch | Open |
| `BloodView` with patch 8 as a whole | Compiled; only its rule is tested |

## 6. Checks

| | Result |
| --- | --- |
| `tools/check` | Passed on `ff463d5` in a clean clone. Only documents and reports changed after that |
| `tools/build sample`, `release` | Passed on `ff463d5`, both APKs pass the inspection |
| `tools/check guards`, `fast` | Passed on the optional branch |
| Image goldens | **Not run**: this host lacks the renderer's tools, as before |
| Phone | **Not run** |

## 7. Recommendation

Bring patch 7 to the phone first (`PHONE.md`, four runs at 120 Hz are enough for a first answer). If `held` falls and P-5 lands near the limits above, the next step is the start of a frame on the render thread, with the phone at hand. It is the largest piece that is left.

## 8. Files

`PHONE.md`, `ISSUE-NOTES.md`, `measure/` (four probes), `apk/` (sample, release), `patches/` (1–7, and `optional/`), `proof/`, `logs/`.


## Phone results by the lead (2027-01-01, provisional, cable/warm)

- 120 Hz: patches 1–6 (3 images) 13.89 / 14.32% over (`held` ~1059–1112, `display_us` ~2.6–3.0 ms); **patches 1–7 (4 images) 8.75 / 8.79 / 11.11%** (`held` 109–173, `display_us` 95 µs, wait median ~0.4 ms). Patch 7 works, still fails ≤1%. Patches 1–5+7 8.11% (one run; patch 6 unclear). CPU/start tail now dominates (work p95 9.3–10.3 ms, start p95 5.1–5.8 ms, main ~1.08 ms median, ready p95 ~2 ms).
- 60 Hz patches 1–7: 0.12% (pass).
- Optional patch 8: 9.82% in one run; not merged, owner decision.
- Logs/reports `reports/wave10/phone/`; details `docs/acceptance/2027-01-01-wave10-qa.md`.
