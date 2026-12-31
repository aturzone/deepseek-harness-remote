# Wave 5 report: the Attention widget

2027-01-01. Version stays `0.0.15`. Based on `d1dc08a`, cherry-picked to `main` as `a5d296e`. Reports/docs updated after the partial phone run.

**خلاصه:** ویجت Attention ساخته شد: طرح، متن و داده همه در Blood است و Java فقط اندازه می‌گیرد و نقاشی می‌کند. همهٔ تست‌های روی کامپیوتر سبزند. روی گوشی واقعی هم به‌صورت جزئی دیده شد: نصب تازه، needs-you در تیره/روشن، انگلیسی/فارسی، لمس سر و ردیف، و خروجی خالی بعد از نصب release؛ باقی چک‌لیست [PHONE.md](PHONE.md) باز است. M0 هنوز به‌خاطر S-6/D-33، ورودی‌های S-4، S-1/S-3 و پذیرش مالک باز است.

## What it does

Shows how many requests need the user, then as many sessions as fit, the time at which this was true, and "Sample data" when a sample is a source. Dark, light or System, with the user's accent; English and mirrored Persian; follows the font size. A press only opens the Hub or a session. Decision and limits: D-131.

The app saves the facts when it is left; there is no timer. **While the app is closed the widget learns nothing new** until the background link of M3.

## Proven on this computer

| Check | Result |
| --- | --- |
| `tools/check` | Passed: guards, 159 Java, 602 Blood, 275 component frames, 74 app frames, 66 SQL statements, APK inspection |
| `tools/check fast`, `golden` | Passed, in copies of the same tree |
| `tools/build sample`, `release` | Built and inspected. Release 5,387,662 bytes (before 5,219,439; limit 6,000,000), sample 5,510,542 |
| Whole path on the desktop | The real app library with the real `bridge.c`, driven by the real `Headless`, codecs and `Fit`, measured with the real Vazirmatn: 32 runs, 96 pictures. See `attention-en.png`, `attention-fa.png`. One to three rounds of measuring |

The two pictures were drawn by the desktop's Java and not by Android's painter. That tool is a throwaway and not in the repository.

## Not proven

- **The full phone checklist**: a partial real-launcher run on 2027-01-01 verified add-widget, unknown/needs-you/sample-empty states, dark/light/English/Persian, head/row taps and release-over-sample repaint (`docs/acceptance/2027-01-01-wave5-qa.md`); calm/stale, System/accent, resize, 200%, TalkBack, corners and P-13 remain open.
- **Image goldens did not run**: this computer has no renderer for them.
- **P-13 (100 ms) is at risk**: 129 ms was measured in S-2 before any measuring or painting. Gate of M3.
- The view and the widget running Blood at the same time (S-3).

## Found on the way

An independent review gave eight findings. Fixed:

- An answer given just before leaving stayed on the widget as open.
- A pressed widget left a typed password in the Connect form, and dropped a handover draft without asking.
- **An older fault, also on the Hub:** after a long sleep an old connection was still called live. Changed in both adapters; the test covers OpenCode only.
- Running out of memory while painting could have ended the app; damaged saved numbers could have stopped widgets; and a rounding difference between Blood and Java.

Left open, in [ISSUE-NOTES](ISSUE-NOTES.md): titles on the lock screen of Android 16 (needs a newer SDK; unverified), and a save that may be lost when Back closes the app on Android 10 or 11. For the second, only the repaint was added.

`vendor/` is unchanged.

SHA-256: sample `f42e9e3b7a612d2b1121c272ecbf15b8b861035aa7e38c3708008031bbc00ccd`, release `0360beca65f73afac8eeca29e6439373dcf3fcd6817799da8a5037362189f674`.
