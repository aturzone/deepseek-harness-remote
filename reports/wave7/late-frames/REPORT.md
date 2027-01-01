# Why `over%` stays at 6.4% at 120 Hz after patches 1+2

Data: `reports/wave6/phone/s6c-120.csv` and `s6c-60.csv` (one phone, one session per rate, on a cable, 43–44 °C). No new phone run. The scripts reproduce the spike's own `over%` exactly (d 6.41, e 6.69, h 4.93, i 1.14), so they count the same frames.

**خلاصه:** در حالت d از ۸۴ فریمِ دیر، ۸۱ فریم خودشان کار زیادی نداشتند؛ فریم قبلی هنوز داخل `present()` گیر بود و این فریم دیر شروع شد. فرمول P-5 انتظار خودِ فریم را کم می‌کند، ولی انتظار فریم قبلی را نه. خود این فریم‌ها به‌ترتیب و بدون فاصله نمایش داده شدند، اما یک نوسازی (۸٫۳ms) دیرتر؛ ۴ مورد از ۷ نوسازیِ ازدست‌رفته هم درست بعد از آن‌ها بود. پس نه کار واقعی زیاد است و نه فقط خطای فرمول.

## Answer

| Cause | Way d, 84 late frames |
| --- | ---: |
| (a) Own work over a refresh: own CPU plus the hand-over between threads | **3** (all three are a slow hand-over of 7.9–8.7 ms; own CPU is under 0.5 ms) |
| (b) Late start, because the frame before was still inside `vkQueuePresentKHR` at this vsync | **81** |
| (c) Formula | The same 81: P-5 takes off a frame's own five waits, not the wait of the frame before |

**(b) is the cause and (c) is why it is counted as work.** It is not only an artefact: these frames reach the display about one refresh later after their vsync (median 31.3 ms against 23.0 ms).

`over%` at 120 Hz, missed refreshes always included:

| Way | As P-5 | Without the `present()` of the frame before | Own CPU + hand-over only | Missed alone |
| --- | ---: | ---: | ---: | ---: |
| c: patch 1 | 34.15 | 27.68 | 10.92 | 10.77 |
| **d: patches 1+2** | **6.41** | **0.70** | **0.70** | 0.49 |
| e: patches 1+2+3 | 6.69 | 1.97 | **1.41** | 0.84 |
| h: no cards, as it is | 4.93 | 2.39 | 0.85 | 0.56 |
| i: no cards, patch 2 | 1.14 | 0.64 | 0.57 | 0.28 |
| k: patch 1, 4 images | 4.08 | 0.84 | 0.77 | 0.28 |
| l: no cards, mailbox | 0.21 | 0.14 | 0.14 | 0.00 |

Way e stays above 1 in every count: 8 of its late frames are its own, one with 11 ms of own CPU. So "it is all the formula" would be wrong.

At 60 Hz nothing is late in d, e, h and i. No frame of d, e or i finds the frame before still in the host.

## What is proven by the data

1. **Who is late.** In d, 863 frames began with the host free and 3 of them were late. 550 began behind another frame and 81 were late. For all 81, `present()` of the frame before alone covers the excess; its place on the clock is known, because it is the last thing before `end`.
2. **The sum is exact.** Late start + own CPU = the P-5 work of every frame, within 0.1 µs.
3. **They come in rows.** Coast 92 has 36 late frames, coasts 93, 94 and 16 have 0, 1 and 1. The longest row is 24. That is a state the queue falls into and stays in, not scattered slow work.
4. **They themselves come on time, but some end in a miss.** All 83 with a known time came on the display one refresh after the frame before. Of 18 rows, 14 caught up and 4 ended with a skipped refresh; those are 4 of the 7 misses. Five of the 7 misses follow a `present()` of 7.3–17.7 ms.
5. **`present()` returns when the GPU finishes the frame before.** Of the events in the CSV this one fits best in all four ways with a heavy GPU (b, d, k, e): 76–82% of the long `present()` calls end within 0.5 ms of it. In d the next best fits 45%. So patch 2 removed Blood's wait, and a like wait is now inside `present()`. It costs less, because this frame is already handed to the GPU.

## What is inferred

- **That the driver waits there on purpose** (Adreno, or Android's Vulkan loader). The data shows that the times agree, not which code waits.
- **Why rows form.** At 7.7 ms of GPU in an 8.3 ms refresh only 0.7 ms is left to catch up after one slow frame. BloodView keeps the missed vsync (`pendingVsyncNs`) and starts the next frame with its old time, so the lateness is handed on. Read from `BloodView.java` and fitting the rows; not tested by changing it.
- **That mailbox removes it** (way l, 0.21%) was seen only without cards. That way showed 4.5% of refreshes late on the display.
- **Nothing here is about the product.** First runs of it with the patches (not mine, `../REPORT.md` §6) give 20.5–27.3% at 60 Hz, where the spike gives 0. So the product has a further cost, probably work of its own, that the spike does not show.

## What would settle the rest

| Question | Data |
| --- | --- |
| Does it hold for the product? | P-5 of both probe APKs, and `split_product.py` on the saved log (`../PHONE.md`) |
| Who waits inside `present()`? | One system trace with `gfx`, `sched` and `freq` during way d: which fence, which thread |
| Does less GPU time end the rows? | The three runs per rate; in S-6c, e (6.2 ms) had as many late frames as d (7.7 ms), so GPU time alone may not be enough |
| Can the start be freed from `present()`? | A spike way with patches 1+2 and mailbox **with** cards, and one that presents on its own thread |
| Does `pendingVsyncNs` hand it on? | A spike way that waits for the next vsync instead. Expect fewer late frames but more missed ones |
| Heat and cable | The same, cool and off the cable |

## P-5 itself

Not changed, and nothing here passes the gate. If the product shows the same picture, the owner gets a choice by its own decision record: keep the strict count (then it needs another change in Blood), or also take off the waits of the frame before **and** add a limit for the time from vsync to display, because that is where the cost goes.

## Files

`explain.py` → `explain-120.txt`, `explain-60.txt`, `frames-120.csv` (every frame). `check.py` → `check-120.txt`. `present.py` → `present-120.txt`. `split_product.py`: the same for logs of the product, with a self-test. `upstream-comment.md`: draft, not posted.
