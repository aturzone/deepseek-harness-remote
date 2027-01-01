# Wave 8 on the phone: does the smaller tree bring P-5 down?

**I ran none of this.** Use Agent Phone, never raw adb. About 1.5 minutes for each run, 24 runs in full, and pauses to cool. Short on time: do only `after` and `after-patched`, and compare with the wave 7 numbers.

| APK in `measure/` | Rows near the screen only | Patches 1+2 |
| --- | --- | --- |
| `…-probe-before.apk` | No | No |
| `…-probe-after.apk` | **Yes** | No |
| `…-probe-before-patched.apk` | No | Yes |
| `…-probe-after-patched.apk` | **Yes** | Yes |

All four have the same new probe, id, version and throwaway key, and open the 1,000-block session. They replace each other and the product.

## Before

- Battery above 50%, saver off, **off the cable**, below 38 °C. Otherwise the tool says "provisional".
- Set the display rate by hand and check the `refresh_hz` that the tool prints. Reduced motion stays off.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"; P=ir.aturzone.openhub
W=/home/atur/Workspace/openhub-teams/lead-wave8; R=/home/atur/Workspace/openhub-teams/reports/wave8
(cd $R/measure && sha256sum -c SHA256SUMS) && $AP doctor --json
```

If MIUI refuses an install (`INSTALL_FAILED_USER_RESTRICTED`): `$AP files push FILE /sdcard/Download/x.apk`, then install it with the phone's file manager.

## Runs

```bash
put() { # before | after | before-patched | after-patched
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }

put after-patched      # open the long session: $AP observe --json, $AP tap ...
p5 after-patched 120   # three times, let it cool between runs
```

Repeat for the other builds, then at 60 Hz with the builds in the opposite order, so that heat does not always hit the same one. Use `tools/measure/frames` of **this** tree: each run now saves its own `…-scroll.log` beside the JSON. To read a log again: `$W/tools/measure/frames split LOG`.

## Reading

`frames` exits with 0 (`over_pct` ≤ 1), 1 (over) or 2 ("not measured": write down no number).

| In the report | Meaning |
| --- | --- |
| `blood_cpu_us` much lower in `after` than in `before` | The tree was the cost. Expected |
| `blood_us` far above `blood_cpu_us` | The thread waited or was not scheduled. Not our code |
| `host_us` is the large part | Vulkan: recording, submit and waits that P-5 does not subtract. Blood and the patches, not the tree |
| Late frames are mostly `late_own` | Blood and host alone take longer than a period. Look at which of the two |
| Mostly `late_start`, with `late_behind` close to it | The frame before was still in `present()`, as in S-6c. P-5 counts these, and its formula stays |
| `late_start` without `late_behind` | Something else held the thread |

| P-5 after the change | Next |
| --- | --- |
| `after` ≤ 1 at both rates | P-5 passes without the patches; they need not be merged |
| Only `after-patched` ≤ 1 | The patches are needed: conditions of D-136 |
| `after-patched` ≤ 1 at 60 Hz, above at 120 Hz | Likely, by S-6c (6.4% there). The split shows whether it is the wait of the frame before |
| No clear gain | My reading is wrong. Keep the logs; `blood_cpu_us` and `host_us` say where to look |

## Look at it once (`after`)

Nothing may look different from before. In light and dark, English and Persian:

1. Fling hard up and down the long session. **No empty gap** may show, and no row may rise into place a second time.
2. Unfold a step group and a file, scroll far away and back: still unfolded, in the same place.
3. Load earlier messages, and jump to the end: the page does not jump.
4. Let a message arrive while you read further up: the text does not move.
5. Change the text size in Settings and come back. Open the keyboard at the end of the page.
6. **TalkBack:** swipe through more than 30 rows, up and down. Only rows near the screen exist for it, so check that it goes on and does not stop at the edge.

## Clean up

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```
