# Wave 7 report: staged patches, the late frames, small fixes

2027-01-01. Based on `main` at `373e2f9`; version stays `0.0.15`. The wave ran nothing on a phone; P-5 product runs done by the lead afterwards are in `phone-p5/` and read in §6 (`docs/acceptance/2027-01-01-wave7-qa.md`). `fix/small` was cherry-picked to `main` (`65c3dd0`); `team/blood-patches` stays unmerged per D-136. M0 and D-33 stay open.

**خلاصه:** سازوکار وصله‌ها روی شاخهٔ جدا ساخته شد و همهٔ بررسی‌های کامپیوتر پاس شد؛ `vendor/blood` دست نخورد. علت فریم‌های دیر پیدا شد: در حالت d، ۸۱ فریم از ۸۴ دیر شروع شدند چون فریم قبلی هنوز داخل `present()` گیر بود. سه ایراد کوچک (#184 تا #186) رفع شد. اجراهای گوشی که هم‌زمان توسط کس دیگری انجام شد نشان می‌دهد وصله‌ها در ۶۰ هرتز over٪ را از ۴۶–۵۵ به ۲۱–۲۷ می‌رسانند، ولی هنوز از حد ۱٪ خیلی دورند؛ یعنی خود برنامه هم کار سنگینی دارد که S-6c نشان نمی‌داد.

## 1. Branches

| Branch | Commit | For `main` |
| --- | --- | --- |
| `team/blood-patches` | `e9bbcbf` | **Not yet.** Conditions of D-136, §5 |
| `fix/small` | `a761ed5` | Ready to cherry-pick |

Both start at `373e2f9` and are independent; together they merge without a conflict (tried in memory only). `main` in this copy did not move.

## 2. Patches 1 and 2 on the staged copy

- `vendor/patches/blood/` holds both patches byte for byte as offered upstream. `tools/toolchain.toml` lists order, path, SHA-256, issue and decision, and the sum of the patched tree: `5cf5f67c14b3f1b9d708ca83802ed763dcae9b5254cf45e52fda2e4a18bad5c3`.
- `tools/guard/_vendor.py` verifies the clean tree, applies the patches at exactly the lines they name, and verifies the result. `tools/build` (Blood, C host, shaders, Java, licence), the component and app frames of `tools/check`, and `tools/measure/build` all use this one copy.
- The guard fails on every case in the task. It also wants the decision record to **name the patch file**, so a third patch needs its own decision. I added the two names to D-136. No D-138 was needed.
- **One thing to know:** both patches also change upstream's `vulkan_android_test.c`, which we do not vendor. That part is left out, and `not_vendored` in `toolchain.toml` names the file. Any other missing file is an error.

| Proof on the host | Result |
| --- | --- |
| Patched tree | The same sum from GNU `patch -F0`, without fuzz or offset |
| Guard self-tests | The 27 cases for wrong patches, and those for staging, failed before the code existed; all pass now |
| Patch 1 in the binary | The words of its shader are in `debug`, `sample`, `release` and the patched probe, and in none of the unpatched APKs. `tools/check` now tests this |
| Patch 2 in the binary | The C file that was compiled equals the one from GNU `patch`; the library has the extra `free` of patch 2 |
| Patch 2 works | Upstream's renderer and text tests pass on the staged tree with sanitizers. With the old wait put back, the pace test fails |
| Reproducible | `debug`, `sample` and `release` built twice, equal each time |

| APK of the branch | Bytes | SHA-256 |
| --- | ---: | --- |
| release | 5,395,854 | `be9330ac8a928ae8dafdd7ee81024bfe73db596f54c063e4459f4f2c5c5edd06` |
| sample | 5,518,734 | `821c012ef2cd03dd0506de2b067394e067d7cba8dbbc43de027b127d02b8c135` |

Both are about 8 KB larger than in wave 6 and below the 6,000,000 of P-9.

## 3. Why frames are still late at 120 Hz

Full text: `late-frames/REPORT.md`. Way d is box cards with patches 1+2.

- **81 of 84 late frames started late.** The frame before was still inside `vkQueuePresentKHR` at their vsync. Without that overlap `over%` is **0.70** instead of 6.41. Only 3 are slow by themselves. P-5 takes off a frame's own waits, not those of the frame before.
- **It still costs something.** These frames are shown about one refresh later (31.3 ms after their vsync instead of 23.0), and 4 of the 7 missed refreshes come right after one.
- **The wait has moved.** `present()` returns when the GPU finishes the frame before: 76–82% of the long calls in all four heavy ways end within 0.5 ms of it. That the driver waits for it is **inferred** from the times.
- Way e (all three patches) stays at 1.41% even if only own work counts. So the formula alone does not explain everything.

No formula and no gate changed. What would settle the rest is listed there, and a draft comment for the upstream issue is beside it.

## 4. Small fixes

| Issue | Behaviour now |
| --- | --- |
| #184 | Spaces of any kind, line ends, joiners (ZWJ, ZWNJ) and direction marks alone are a blank and are not sent. One visible character makes it a text, and then **nothing is removed**: the joiner in «می‌خواهم» stays. The same rule holds for a note to another agent and the reason of a refusal |
| #185 | Number fields take `۱۲`, `١٢` and `۱۲٫۵`. The field keeps what was typed, the source gets `12` and `12.5`. `۱٬۰۲۴` is refused, as `1,024` was. Other fields keep their digits. Written into DESIGN §5 |
| #186 | A required free answer of blanks alone counts as missing, also own words beside a choice. Optional fields are unchanged |

Five new tests and one extended test. Four of these six failed before the change. The one for words with a joiner passed before too and guards what worked. The one for the table of numbers was refused by the compiler in the first run, for a fault in the test itself, so it was never seen failing; the two that send a Persian number were.

**Not covered:** the interval of a DSH automation ("every ۵ minutes") is free text with its own reader (`ISSUE-NOTES.md`).

## 5. Checks

| Check | `team/blood-patches` | `fix/small` |
| --- | --- | --- |
| `tools/check guards` | Passed | In the full check |
| `tools/check fast` | Passed | In the full check |
| `tools/check` | Passed: 159 Java, 604 Blood, 275 component, 77 app | Passed: 159 Java, 608 Blood, 275 component, 78 app |
| `tools/build sample`, `release` | Passed | Not built |
| **Image goldens** | **Not run**: no renderer here | **Not run** |
| **Phone** | **Not run by me**; see §6 | **Not run** |

The first full check of the patches branch failed at my new APK inspection: it read no words from the shader header. The build was right, the check was wrong. It now has a test of its own, and the full run was repeated.

## 6. First runs of the product (not mine)

Found in `phone-p5/` at 11:12, three runs each, all provisional: on a cable, 42.8–44.2 °C. The files do not hold the SHA-256 of the APK, so I go by the names of the folders. **Patched at 120 Hz was not there yet.**

| `tools/measure/frames scroll` | `over%` | Missed alone | Work median / p95, ms |
| --- | ---: | ---: | ---: |
| Unpatched, 60 Hz | 45.7–55.4 | 6.9–8.4 | 14.9–16.9 / 30.2–32.4 |
| **Patched, 60 Hz** | **20.5–27.3** | 1.6–2.5 | 9.7–10.1 / 27.7–28.4 |
| Unpatched, 120 Hz | 99.8–100 | 53.8–54.3 | 14.5–15.7 / 27.7–31.7 |
| **Patched 1+2, 120 Hz (lead's later runs)** | **98.67–99.21** | 32.9–34.4 | 13.0–13.4 / 23.9–25.0 |

- The patches help the product clearly at both rates: missed refreshes fall 6.9–8.4% → 1.6–2.5% at 60 Hz and 53.8–54.3% → 32.9–34.4% at 120 Hz.
- **They are far from enough, and S-6c did not predict this.** There, box cards with patches 1+2 gave 0% at 60 Hz. Missed refreshes alone are already over 1%, so no way of counting late frames would pass P-5. At 120 Hz the product still needs ~13 ms work per frame against an 8.33 ms period (S-6c synthetic box cards needed ~7.7 ms and lost 0.5%).
- The finding of §3 is about the spike and **does not explain the product**. The spike draws one short line of text a card and needs 0.4 ms of CPU. In the product "work" has a p95 near 28 ms. That points to work of our own (layout, text, rows that come in), but it can also hold late starts. The split needs the saved log of a run; these runs have none (logcat was not kept).

## 7. Open conditions

1. **Finish P-5**: patched 120 Hz is now measured (still ~99% over); one patched run with its log saved is still needed for `split_product.py` (`PHONE.md`). If most frames stay late there, the next work is a profile of our own scrolling on the phone, not Blood's renderer. The product clearly needs its own scroll-work profile.
2. **Merge of the patches** only if upstream has no usable fix by 22 January **and** that measurement shows the gain.
3. **P-5 fails at 60 Hz with the patches**, by the runs above. M0 stays blocked. The choices for 22 January in the delegated answers assume that the cards are the cause; that needs a second look.
4. **The patched picture on the Adreno** was never compared pixel by pixel. `PHONE.md` has a short look.
5. **The upstream comment** needs a word before it is posted.

## 8. Files

`PHONE.md`, `ISSUE-NOTES.md`, `measure/` (both probes), `apk/` (the branch), `late-frames/`, `patch-proof/`, `spikes/S-3w/` (rebuilt from `main` with the fixed probe, with README), `logs/`.
