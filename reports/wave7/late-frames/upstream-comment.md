<!-- DRAFT for https://github.com/anomalyco/blood/issues/14387. Not posted. -->
On question 3, from the CSV in the gist, frame by frame. We think the rest of the late frames are late starts, and that the wait has moved into `vkQueuePresentKHR`.

With patches 1+2 (way `d`, 120 Hz), 84 of 1,413 frames are late:

- 81 began late because the frame before was still inside `vkQueuePresentKHR` at their vsync. Without that overlap `over%` is 0.70 instead of 6.41. The other 3 had a slow hand-over between threads. Own CPU is 0.36 ms at the median.
- They come in rows, up to 24 long. Each is shown one refresh after the frame before, but about one refresh later after its vsync (31.3 ms instead of 23.0 ms). Of 18 rows, 14 catch up and 4 end with a skipped refresh. Those are 4 of the 7 refreshes lost in this way.
- In the ways with a heavy GPU, `vkQueuePresentKHR` returns when the GPU finishes **the frame before**: 76–82% of the calls over 2 ms end within 0.5 ms of that time. Start or end of this frame's GPU work, its vsync and the display time of the frame before fit clearly worse.

So patch 2 does what it should, since the GPU no longer stands still, but the worker thread still waits about as long, now in the driver. `BloodView` keeps the vsync that it missed and starts the next frame with that old time, which would explain the rows. We have not tested that by changing it.

Mailbox did not show this (0.21%), but we ran it only without cards, and it showed 4.5% of refreshes late on the display.

Questions:

1. Is it known that `vkQueuePresentKHR` on Adreno waits for the GPU work of the frame before?
2. Would you consider presenting from a thread of its own, or beginning a frame that missed its vsync at the next one?

One phone (Adreno 618, Android 13), one run, on a cable and warm.
