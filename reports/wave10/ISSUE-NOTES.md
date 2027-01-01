# Wave 10: notes for GitHub issues

**Nothing was posted.** The owner or the lead decides.

| Issue | Text | State |
| --- | --- | --- |
| #22 Engine, D-33 | After patches 1–5 58–67% of the scrolled frames at 120 Hz still wait. Most likely because with 3 swapchain images the GPU has to wait until the display lets go of one, and `present` waits for the GPU. Patch 7 asks for a fourth image (D-143), branch `team/blood-improved2`. Pixels are equal on the host. A replay of the runs of wave 9 gives 3.4–6.5% as the best case instead of 7.5–14.8%, so **P-5 at 120 Hz stays open even with it**. Four probes are ready; not run on a phone | Open: phone, then the start of a frame |
| New: start of a frame | While a fling runs, a frame starts on the main thread and is posted to the render thread: 1.65 ms after the vsync, 1.0 ms after a late frame. Starting it on the render thread's own `Choreographer` is the largest piece left after D-143. Needs the phone during the work | Proposed |
| New: end of a fling | Owner's choice: may the last pixels of a fling come a few refreshes earlier, without the rest before them? Worth about 1 point at 120 Hz. Ready as D-144 on `team/blood-improved2-fling-tail` | Needs the owner |

## Upstream: draft of a comment for anomalyco/blood#14387

To go after the draft of wave 9, which was not posted either.

> Patches 3 to 5 help on the device: late or missed refreshes at 120 Hz went from 52–58% to about 9% in our app (two runs each, warm phone).
>
> What is left is mostly a wait for the display. `vk_pick_image_count` asks for exactly `minImageCount` when that is 3. On this device (Adreno 618, Android 13) we see:
>
> - `vkQueuePresentKHR` hardly ever returns before the GPU has finished the frame before.
> - With 3 images and a light picture, the GPU starts 3.7 ms (median) after the submit and is idle before that: it waits for an image that is still on the display. With 4 images it starts after 0.4 ms. (The second was measured with mailbox.)
>
> So we think that after one slow frame, each later frame is held up too, until a vsync passes without a frame. Patch 7 asks for `minImageCount + 1`, at least 3, clamped to `maxImageCount`. It costs one more image of memory.
>
> **Not measured on a device yet.** An earlier run with 4 images in FIFO and a heavier picture had 4.1% late or missed against 6.4% with 3, one run each.
>
> The comment in the code says the extra image was left out on purpose for drivers that need 3 or more. Was that for memory, or did you see a problem with it?
