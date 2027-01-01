# Wave 9: notes for GitHub issues

**Nothing was posted.** D-137 covers one upstream issue and its corrections; the owner or the lead decides about the comment.

| Issue | Text | State |
| --- | --- | --- |
| #22 Engine, D-33 | The late starts at 120 Hz are an effect. The GPU needs about 10.8 ms for a scrolled frame of the product with patches 1+2, so the host waits for it in nearly every frame; and after one missed refresh the display queue stays one buffer deeper. Patches 3 to 5 remove fragment work (the ground is the clear colour, the inside of large cards is not blended), patch 6 lets the queue drain. Pixels are equal on three host drivers. D-140 to D-142, branch `team/blood-improved`. Probes with patches 1–2, 1–5 and 1–6 are ready. **Phone 2027-01-01 (provisional, cable/warm):** 60 Hz passes (1+2 0.00%, 1–6 0.48%); 120 Hz patches 1+2 52–58% → 1–5 8.8–9.0% → 1–6 7.5–14.8% over (missed 1.9–2.8%) — **still fails ≤1%**; work p95 8.5–10.8 ms vs 8.33 ms. | Open: 120 Hz tail (text/remaining shader + queue) |
| #174 S-3 | The widget numbers of wave 7 show no cost: the five runs without the widget reach from 36.9 to 56.6% and cover all five runs with it (49.0–53.2%). Priority of the widget's thread unchanged, because P-13 would suffer (D-134) | Open: repeat in alternating order on a cool phone if it matters |
| #188 Other long lists | Read in the code: a folder shows 100 entries with a button for more, sessions and search come in pages from the source with a button for more. Without a limit: the changes of a project, its worktrees, and sessions after many presses of "more". Not windowed in this wave: D-138 knows the rows of a transcript, and these lists would need their own rows, heights and focus rules. Suggested first step: the limit of a folder for the changes too, which is a visible change and so needs a decision | Open |

## Upstream: draft of a comment for anomalyco/blood#14387

> Follow-up with more measurements on the same device (Adreno 618, 1080x2400, 120 Hz) and four more patches.
>
> **Correction to my question about late frames.** I thought the frames start late because `vkQueuePresentKHR` blocks. For our real app that is the effect. With patches 1 and 2 the GPU needs about 10.8 ms (median) for a scrolled frame, so the host waits for it in nearly every frame. It follows the content, not the phase to the vsync.
>
> Patches, each on top of the ones before:
>
> 3. (Offered before.) An opaque box that covers the surface becomes the clear colour.
> 4. The same for an opaque one-colour triangle that covers the surface.
> 5. Large opaque quads: the edges keep their shader, the inside is drawn without blending by a shader that only writes the colour. This helps cards with a border, which patch 1 does not cover.
> 6. `BloodView`: after a missed vsync the next frame starts at once for the vsync it missed, so the display queue stays one buffer deeper and every later frame blocks and starts late, for up to 150 frames. After two such starts in a row the view leaves one vsync out, at most once in 250 ms.
>
> Pixels are equal before and after on Intel, NVIDIA and llvmpipe, for 25 frames of an app, and for up to 150 random scenes on Intel and 50 on NVIDIA, also with a rotated surface and with UNORM. `vulkan_android_test.c` has new cases and passes with ASan and UBSan; the rule of patch 6 has a small test for a plain JVM.
>
> **Not measured on a device yet:** the gain of patches 4 to 6. I will add it.
>
> Questions: Is a skipped vsync acceptable to you for patch 6, or would you rather bound the queue another way, for example with `VK_GOOGLE_display_timing` or `ASurfaceTransaction`? Is there a reason the view replays a missed vsync even when the frame before waited for the queue?
