# Wave 4 report: the M0 blockers

2026-12-31, updated 2027-01-01. Version stays `0.0.15`. Commit `d1dc08a` on `main` (on top of `e0c3f60`), pushed to origin. Reports/docs updated after the phone run.

**خلاصه:** برای هر دو مانع M0 (کارت‌های رنگی کند، ترتیب متن فارسی و لاتین) در کد خودمان راه‌حل گذاشته شد و همهٔ تست‌های روی کامپیوتر سبزند. **هیچ‌کدام هنوز روی گوشی دیده نشده**، پس هر دو مانع باز می‌مانند. قدم بعد اجرای S-6b روی گوشی است. ویجت Attention هم هنوز ساخته نشده و M0 بدون آن کامل نیست.

**Phone follow-up 2027-01-01:** S-6b ran (60 Hz real and 120 Hz after setting the display refresh rate): D-127 is a real gain but the gate is still missed; D-34 rows 2, 3 and 7 match Android on the phone with no boxes/gaps; hidden-character approval and Allow checked; clean clone build/check passed; logo verified. M0 stays blocked by P-5/S-6, input checks, S-1/S-3, and the Attention widget (wave 5). Evidence: `docs/acceptance/2027-01-01-wave4-qa.md`. Commands: [M0-STATUS](M0-STATUS.md) §4. Issues: [ISSUE-NOTES](ISSUE-NOTES.md).

## 1. What changed

| Task | Result | Proven | Not proven |
| --- | --- | --- | --- |
| Slow filled cards (D-33) | The ground is one triangle instead of a box, which leaves Blood's long shader early (D-127). The design does not change | The picture is the same on three host drivers. Boxes cover the Hub about 1.1 times, before 2.1; a test keeps every screen at 1.25 or less | **That it helps the phone.** On this computer the Intel GPU went from 3.4 to 2.7 ms and the NVIDIA card gained nothing |
| Mixed Persian and Latin (D-34) | Unseen direction marks at every word that can start a line (D-130). Copy, send and TalkBack get the original | Same order as ICU: 0 of 99,971 random texts wrong, 50,020 without the marks | **That the marks draw no boxes or gaps in the phone's fonts.** Some rare texts stay as before, see D-130 |
| Measurement (D-129) | `tools/measure/` for P-1, P-3, P-5, P-7, P-9. Spikes S-1 and S-3 as APKs | 2027-01-01 provisional phone run: P-9 release 5,219,439 bytes; P-7 0 frames/14 s on Hub; P-3 median 23.5 ms up / 38.6 ms Back; P-1 median 1,533 ms (over 700 ms M1 target) | P-5 with probe; P-7 other screens; non-provisional conditions; S-1, S-3: not measured |
| Wave 3 follow-ups (D-128) | A frame that only moves allocates nothing (before 14 to 26). The clock of the Hub stops while its row is out of view. TalkBack comes to a step card before its controls | Tests | How TalkBack sounds. The switch and step controls still draw while they move: Blood lacks what is needed |

During the review one new fault was found and fixed: the allocation change compared the ids of questions by cutting text at byte positions, and a Persian id could have stopped the app. A test covers it.

`vendor/` and `android/` are unchanged.

## 2. Checks on the final tree

| Check | Result | Log |
| --- | --- | --- |
| `tools/check` | Passed: guards, 133 Java, 563 Blood, 275 component frames, 72 app frames, 65 SQL statements | `check-full.log` |
| `tools/check fast`, `golden` | Passed. `fast` ran before the last edits to documents | `check-fast.log`, `check-golden.log` |
| **Image goldens** | **Did not run**: this computer has no renderer for them | |
| `tools/build release`, `sample` | Built, signed with the throwaway key, inspected | `build-*.log`, `apk-inspect.log` |

| APK in `apk/` | Bytes | SHA-256 |
| --- | ---: | --- |
| Release | 5,219,439 | `a0d040bd0c0798c4c3c9c814c33a98dd6b40d48ca19bbbf50d6195df06556166` |
| Sample | 5,342,319 | `40eb4d2172b7ed631e2570f0996f8c7baa801035d30d25c44abb6a5d7c61f6ec` |

## 3. On the phone, in this order

1. **S-6b** (M0-STATUS §4.0): no taps, about 2.5 minutes for each rate. It says whether the ground workaround helps, and whether cards should become triangles too. If it does not help, D-127 is taken out again.
2. **Mixed text** (`D-34/phone-plan.md`): first look for boxes or gaps. If there are any, one line turns the marks off.
3. **P-5, P-7, P-3** with the probe APKs in `measure/` (§4.2 to 4.4).
4. **S-3** and **S-1** (§4.7, 4.8).
5. The wave 3 list, and TalkBack by a person.

## 4. What still keeps M0 open

- S-6/D-33 until P-5 passes on the phone; S-4 input checks; S-3; S-1 animation gate (stills clean, motion 63% over provisional at 60 Hz); and the Attention widget (wave 5).
- The Attention widget was built in wave 5 (D-131) and got a partial real-launcher phone check on 2027-01-01 (`docs/acceptance/2027-01-01-wave5-qa.md`); its remaining checklist (calm/stale, System/accent, resize, 200%, TalkBack, P-13) stays open. M0 is still blocked by S-6/D-33, S-4 inputs, S-1/S-3 and the owner's acceptance.
- Build from a clean clone, `docs/acceptance/M0.md`, image goldens, and your acceptance.

## 5. For you to decide

- Post the two Blood issues? The text issue is ready once its screenshots are cropped. The one about cards should wait for the S-6b numbers.

## 6. Where things are

`D-33/`, `D-34/`: evidence, issue drafts, patches, phone steps. `spikes/`: S-1, S-3, S-6b with sources. `measure/`: probe APKs. `followups/`: numbers before and after. `run1.log` is empty and was not made by this work.
