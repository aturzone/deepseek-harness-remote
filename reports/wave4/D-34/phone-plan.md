# Phone check for mixed text (D-34)

For whoever holds the test phone, with Agent Phone. Build `sample` 0.0.15 with the change, and compare with `reports/S-4/s4-android-*.png`. Dark first, then one pass in light.

## Strings

```text
A  فایل core/app/main.blood تغییر کرد. پیش از ادامه، دستور tools/check fast را در پوشهٔ ~/Workspace/openhub اجرا کنید و نتیجه را بفرستید.
B  # توضیح: run tools/check --fast
C  Say سلام دنیا to the user and then open the folder ~/Workspace/openhub
```

A is row 2 of S-4, B the comment of row 7. Send A and C as messages in a sample session. If the demo sends no such answer or code block, put A in an answer and B in a code block of `fixtures/demo/` **in a private copy** of the tree.

## Steps

| # | Where | Look for |
| --- | --- | --- |
| 1 | A in the sent bubble and in an answer, 100% | On the line that starts with a path: the path at the right, Persian to its left, the full stop at the far left |
| 2 | The same at 200% | `core/app/` keeps its slash at the right end, never `/core/app`; `main.blood` at the right of its line |
| 3 | C, 100% and 200% | Every line runs from the left, also one that starts with سلام |
| 4 | B in a code block and in an approval | From the left: `#`, the Persian word, the colon, `run tools/check --fast` |
| 5 | An approval whose command has a hidden character | It shows as `⟨U+202E⟩`; Allow behaves as before |
| 6 | Steps 1 and 4 with the app in Persian and in English | The same order in both |
| 7 | Everywhere | **No boxes, no extra gaps**, letters joined, right edge even. This is the main open question |
| 8 | Copy B from its code block and paste it in a field | Exactly the original. Count its characters: a mark would make it longer |
| 9 | TalkBack on A and B | The text is read as words, with no "left-to-right mark" and nothing twice |
| 10 | Scroll a long session with mixed text | No new stutter against the build before |

## Result

- Rows 2, 3 and 7 pass when steps 1, 2 and 4 match and step 7 is clean. Row 3 (row 2 with isolates) needs a string with U+2066 and U+2069 around each path.
- **If boxes or gaps appear:** make `shown` in `core/ui/bidi.blood` return `.None`. That gives back today's drawing everywhere.
- A word wider than the line may still turn round at 200%. That is a known limit; note it, but it is no failure.
- The input checks of S-4 (caret, selection, IME) are not part of this and stay open.
