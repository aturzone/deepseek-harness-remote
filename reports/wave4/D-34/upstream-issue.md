<!--
DRAFT, not posted. Remove this comment before posting.
- Crop the screenshots to the text: the full ones show the status bar and a clock overlay.
- Upstream takes issues only. Offer the patch as text in the issue, not as a pull request.
-->

# Android: wrapped mixed-direction text loses the paragraph's bidi order

## Summary

When a paragraph with Persian and Latin wraps, each line is ordered as if it were a paragraph of its own. A line of a right-to-left paragraph that starts with a Latin path is laid out left-to-right, and a slash at the end of a line moves to the other side of its path. `TextView` resolves the paragraph once and then cuts it into lines.

## Environment

| | |
| --- | --- |
| Blood | 0.0.25, commit `e0475d0ffc586c7e1efb039dbc48cfeaba661bdd` |
| Device | Xiaomi 2209116AG (`sweet`), Android 13 (API 33) |
| Text | Vazirmatn Regular 16/26; code in system monospace 14/22; "200%" doubles both in the app |

## Reproduction

**A.** `v.text_box` in a container with `direction: ui.Direction.RightToLeft`, at a width where a path wraps:

```text
فایل core/app/main.blood تغییر کرد. پیش از ادامه، دستور tools/check fast را در پوشهٔ ~/Workspace/openhub اجرا کنید و نتیجه را بفرستید.
```

**B.** `v.text_box` in a container with `direction: ui.Direction.LeftToRight`:

```text
# توضیح: run tools/check --fast
```

| Case | `TextView` | Blood |
| --- | --- | --- |
| A, 100%, last line, starts with `Workspace/openhub` | Path at the right, full stop at the far left | Path at the **left**, full stop at the **far right** |
| A, 200%, line 1, ends after `core/app/` | Last slash at the right of `app` | `/core/app` |
| A, 200%, line 2, starts with `main.blood` | File name at the right | File name at the **left** |
| B, 100% (reference is `TEXT_DIRECTION_LTR`) | `#`, Persian word, colon, `run …` from the left | `run …`, colon, Persian word, `#` from the left |

LRI/PDI around each Latin part of A does not help.

## Cause

From the source:

1. `pkg/ui/host/text.blood`: `expand_frame_runs_with` wraps the text and `emit_wrapped_line` pushes one `TextRun` per line. Nothing in it says what the paragraph's direction or levels are.
2. `pkg/ui/android/host/text_android.c` draws each run with `Canvas.drawText(String, …)`. The `Paint` has its default bidi flags, so the direction comes from the first strong character of that one line.
3. `ui.Style.direction` affects layout and alignment only.

We modelled both ways with ICU 76: each line alone with `UBIDI_DEFAULT_LTR`, against `ubidi_setPara` and then `ubidi_setLine`. The first gives the Blood column above, the second the `TextView` column.

## Possible fix

The attached patch is a sketch for **A**. It touches only `pkg/ui/host/text.blood`. The paragraph's levels are resolved once with `ui.tokens.bidi_resolve_implicit_in_place`. Each line is then written to `frame_bytes`, as truncation already does, with those levels spelled out as LRO/RLO/PDF behind an LRM or RLM. The host needs no change.

What we ran, on a Linux host with a fake probe of equal widths, not on a device: 2,025 layouts of mixed text, 4,212 lines, compared with ICU.

| | Lines in the wrong order |
| --- | --- |
| Unpatched | 562 |
| Patched | 129 |

Case A is right at all five widths we tried. All 129 are in texts with brackets or quotation marks, and 83 of them are right today. The shared resolver does not implement rule N0 (paired brackets), which is the likely reason. **So N0 is needed before this can be merged.** With levels from ICU instead, the same encoding was right for all 59,990 random texts we tried.

The patch does not cover:

- **B**, because the explicit direction of the style does not reach the run.
- Text with its own embeddings, overrides or isolates, which stays as it is.
- Single-line runs, and lines longer than 512 bytes.

## Questions

1. Should `ui.Style.direction` set the base direction for ordering? That would fix B.
2. Would you rather pass levels or a direction in `TextRun` and draw with `Canvas.drawTextRun`?

## Attachments

`upstream.patch`; cropped from `s4-blood-100-rows23.png`, `s4-android-100-rows23.png`, `s4-blood-100-bottom.png`, `s4-android-100-bottom.png`, `s4-blood-200.png`, `s4-android-200.png`.
