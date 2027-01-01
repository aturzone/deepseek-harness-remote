# Wave 9 on the phone: does P-5 pass at 120 Hz with patches 1 to 6?

**I ran none of this.** Use Agent Phone, never raw adb. One run takes about 1.5 minutes. The smallest useful set is `patches1-2` and `patches1-6` at 120 Hz and `patches1-6` at 60 Hz, three runs each. `patches1-5` tells which share each fix has.

| APK in `measure/` | Blood patches | Built from |
| --- | --- | --- |
| `…-probe-patches1-2.apk` | 1, 2 | The `after-patched` probe of wave 8, same file. Same code in `core/` and `android/` |
| `…-probe-patches1-5.apk` | 1 to 5, the GPU | `bd69278` |
| `…-probe-patches1-6.apk` | 1 to 6, also the queue | `ca29aab`, the same code as the end of the branch |

All three have the same probe, id, version and throwaway key, and open the 1,000-block session. They replace each other and the product.

## Before

- Battery above 50%, saver off, reduced motion off, **off the cable**, below 38 °C. Otherwise the tool says "provisional". Heat matters most here: a warm GPU is slower, and the GPU is the limit at 120 Hz.
- Set the display rate by hand and check the `refresh_hz` that the tool prints.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"; P=ir.aturzone.openhub
W=/home/atur/Workspace/openhub-teams/lead-wave9; R=/home/atur/Workspace/openhub-teams/reports/wave9
(cd $R/measure && sha256sum -c SHA256SUMS) && $AP doctor --json
```

If MIUI refuses an install (`INSTALL_FAILED_USER_RESTRICTED`): `$AP files push FILE /sdcard/Download/x.apk`, then install it with the phone's file manager.

## 1. P-5

```bash
put() { # patches1-2 | patches1-5 | patches1-6
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate.   The long session must be open and in front.
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2: exit $?"; }

put patches1-6         # open the long session: $AP observe --json, $AP tap ...
p5 patches1-6 120      # three times, let it cool between runs
```

Order at 120 Hz: `1-6, 1-2, 1-5, 1-5, 1-2, 1-6`, then again until each has three runs, so that heat does not always hit the same build. Then `1-6` and `1-2` at 60 Hz.

`frames` exits with 0 (`over_pct` ≤ 1), 1 (over) or 2 ("not measured": write down no number). Each run saves its log; `$W/tools/measure/frames split LOG` reads it again.

| Result | Meaning | Next |
| --- | --- | --- |
| `1-6` ≤ 1 at both rates, in all runs | P-5 passes | Record it, off the cable and cool |
| `1-5` far below `1-2` (51–52% so far), `1-6` lower still | Both causes were right | If still above 1%, see the last table |
| `1-5` about the same as `1-2` | The GPU reading of D-140 is wrong, or the driver does not reward it | Keep the logs; do not merge patches 4 and 5 for speed alone |
| `1-6` worse than `1-5` | The queue rule skips where it does not help | Revert `1795600` alone; patches 3 to 5 stand without it |
| `1-6` above 1 at 60 Hz, where `1-2` has 0.00–0.36 | A step back | Do not merge; keep the logs |

If 120 Hz stays above 1%, these fields of the report say where to look:

| Field | Points to |
| --- | --- |
| `missed` high, wait median still near 8 ms | The GPU is still slower than 8.33 ms: text and the remaining long shader (borders, corners, shade) come next |
| `missed` low, `late_behind` high | The queue is full and does not drain |
| `late_own` | CPU, which was 1 to 3 frames a run in wave 8 |

## 2. The same pixels on the Adreno

Equal on three drivers of the build host, never checked on this one. For both `patches1-2` and `patches1-6`: open the same place without scrolling, wait 3 s, then

```bash
$AP screenshot --out $R/phone/look-BUILD-PLACE.png --json
```

Places: the hub, the top of the long session (fresh start, not scrolled), Settings. Light and dark. Then compare each pair below the status bar:

```bash
python3 - a.png b.png <<'P'
import sys; from PIL import Image, ImageChops
a,b=(Image.open(p).convert("RGB") for p in sys.argv[1:]); box=(0,120,a.width,a.height)
print(ImageChops.difference(a.crop(box),b.crop(box)).getbbox() or "equal")
P
```

Something that moves, such as a character or an age ("3 min"), may differ. A line at the edge of a card or of its inside may not. Any visible seam about 1 to 16 dp inside a card: patch 5 is wrong there.

## 3. Hard fling, `patches1-6`, 120 Hz

1. Fling hard up and down for 30 s. No empty gap, no flicker of the ground, no card without its inside, no torn frame.
2. Look for a jump about once in a quarter of a second while it runs: that would be patch 6 skipping too often. One step of two refreshes now and then is expected.
3. Open and close a sheet, a menu and the keyboard over the list. Turn the phone sideways and back. The ground stays whole up to the corners.
4. Leave the app and come back, lock and unlock: the first frame is complete.

## 4. TalkBack past 30 rows, `patches1-6`

Still open from wave 8. In the long session swipe right through more than 30 rows, then back. Only rows near the screen exist for it, so check that it goes on, scrolls by itself and does not stop or jump to the top. Once with English, once with Persian.

## Clean up

```bash
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```

Put the refresh rate back to 60 and the font scale to 0.86, as the phone was before.
