# Wave 10 on the phone: does the fourth image help P-5 at 120 Hz?

**I ran none of this.** Use Agent Phone, never raw adb. One run takes about 1.5 minutes. Smallest useful set: `patches1-6` and `patches1-7` at 120 Hz, two runs each, in turn.

| APK in `measure/` | Blood patches |
| --- | --- |
| `…-patches1-6.apk` | As wave 9, with the new probe. The one to compare with |
| `…-patches1-7.apk` | **All patches of the branch**: also the fourth image |
| `…-patches1-5+7.apk` | Without patch 6, to see whether it is still needed |
| `…-patches1-8-optional.apk` | Also the optional fling patch, which the owner has to approve |

All have the same id, version and throwaway key, and open the 1,000-block session. They replace each other and the product.

## Before

- Battery above 50%, saver off, reduced motion off, **off the cable**, below 38 °C. Otherwise the tool says "provisional". Two runs of one build were 7.49 and 14.84 in wave 9, the second on a warmer phone, so only compare runs made in turn.
- Set the display rate by hand and check the `refresh_hz` that the tool prints.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"; P=ir.aturzone.openhub
W=/home/atur/Workspace/openhub-teams/lead-wave10; R=/home/atur/Workspace/openhub-teams/reports/wave10
(cd $R/measure && sha256sum -c SHA256SUMS) && $AP doctor --json
```

If MIUI refuses an install (`INSTALL_FAILED_USER_RESTRICTED`): `$AP files push FILE /sdcard/Download/x.apk`, then install it with the phone's file manager.

## 1. P-5

```bash
put() { # patches1-6 | patches1-7 | patches1-5+7 | patches1-8-optional
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }

put patches1-7         # open the long session: $AP observe --json, $AP tap ...
p5 patches1-7 120
```

Order at 120 Hz: `1-6, 1-7, 1-7, 1-6`, then `1-5+7, 1-8-optional, 1-8-optional, 1-5+7`, and the whole again for three or more runs each. Then `1-7` at 60 Hz, which has to stay at or below 1.

`frames` exits with 0 (`over_pct` ≤ 1), 1 (over) or 2 ("not measured": write down no number). Use `tools/measure/frames` of **this** copy; the one of `main` cannot read the new probe. `$W/tools/measure/frames split LOG` reads a saved log again.

### First look at these fields

| Field | `1-6` should say | `1-7` should say | If not |
| --- | --- | --- | --- |
| `images` | `[3]` | `[4]` | The surface gave no fourth image: patch 7 does nothing here. Stop and keep the log |
| `held` | About 60% of `scrolled_frames` | Far less | See below |

### Then `over_pct` at 120 Hz

| Result | Meaning | Next |
| --- | --- | --- |
| `1-7` ≤ 1 in all runs | Better than my limits allow. Check `images` and `refresh_hz` first | Repeat cool and off the cable, then record it |
| `1-7` about half of `1-6`, about 3–7% | The cause was right, and this is what patch 7 can give | Keep patch 7. Next: start frames on the render thread |
| `held` falls, `over_pct` hardly | The waits were not what makes frames late | Keep the logs; look at `late_own`, `ready_us`, `main_us` |
| `held` stays high, `present_us` high | The GPU itself is still at work when the next frame is handed over | Less work for the GPU: text, borders, shade |
| `held` stays high, `display_us` high | One image more is not enough | Keep the log |
| `1-7` worse than `1-6` in both pairs | A step back | Revert `0e80d24` alone |
| `1-5+7` as good as `1-7` | Patch 6 is not needed any more | Drop patch 6 |
| `1-8-optional` lower in `missed` than `1-7` | The rests at the end of a fling are gone | The owner looks at section 2, item 3, and decides |

`main_us` against `start_us` tells which half of a late start is the main thread and which the way to the render thread. `ready_us` is the time without a processor. If it is missing, this kernel does not tell.

What the same frames would give without any waiting: `python3 -B $W/reports/wave10/proof/replay.py LOG`.

## 2. Look

1. `1-7`: fling hard for 30 s, open and close a sheet and the keyboard, turn the phone and back, leave the app and return. No flicker, no old frame, no torn frame.
2. `1-7`: drag slowly with the finger. The list must not feel further behind the finger than with `1-6`. A fourth image could add one refresh after several slow frames.
3. `1-7` against `1-8-optional`: let flings run out and watch the last moment. Does it still end softly?
4. Still open from wave 9: equal pixels on the Adreno (section 2 of its `PHONE.md`), and TalkBack past 30 rows.

## 3. Memory

The fourth image should cost about 10 MB. Measure P-8 as PERFORMANCE §7 says, for `1-6` and `1-7`.

## Clean up

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86, as the phone was before.
