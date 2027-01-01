# Wave 7 on the phone: P-5 of the product with and without the patches

**I ran none of this.** Runs by someone else are in `phone-p5/` and are read in `REPORT.md` §6; they saved no logs, so the split below is still missing. Use Agent Phone, never raw adb. Time: about 1.5 minutes for each run, 12 runs, and pauses to cool.

The question is the second condition of D-136: does the product gain from patches 1+2? It has a triangle ground and box cards, which S-6c never ran together with both patches.

| APK in `measure/` | Built from |
| --- | --- |
| `openhub-0.0.15-session_1000-probe-unpatched.apk` | `main` at `373e2f9` |
| `openhub-0.0.15-session_1000-probe-patched.apk` | `team/blood-patches` |

Both have the fixed frame probe (#183), the same id, version and throwaway key. They replace each other and the product. SHA-256: `measure/SHA256SUMS`.

## Before

- Battery above 50%, saver off, **off the cable** and below 38 °C. Otherwise the tool says "provisional". Agent Phone must then reach the phone over the network.
- Set the display to the rate by hand (Settings, Display). Write down the rate beside each result; the tool prints `refresh_hz`.
- The setting for reduced motion stays off.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"; P=ir.aturzone.openhub
W=/home/atur/Workspace/openhub-teams/lead-wave7; R=/home/atur/Workspace/openhub-teams/reports/wave7
(cd $R/measure && sha256sum -c SHA256SUMS) && mkdir -p $R/phone
$AP doctor --json
```

If MIUI refuses an install (`INSTALL_FAILED_USER_RESTRICTED`): `$AP files push FILE /sdcard/Download/x.apk`, then install it with the file manager of the phone.

## Runs

```bash
put() { # unpatched | patched
  $AP packages install $R/measure/openhub-0.0.15-session_1000-probe-$1.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; }
p5() { # build, rate, number.   The long session must be open and in front.
  $AP logs logcat --clear --json
  sleep 3; $W/tools/measure/frames --out $R/phone/$1-$2 scroll; echo "$1 $2 run $3: exit $?"
  $AP logs logcat --tag OpenHubMeasure --lines 400 --json > $R/phone/p5-$1-$2-$3.json; }

put unpatched        # open the long session: $AP observe --json, $AP tap ...
p5 unpatched 120 1   # let it cool between runs; then 2 and 3
put patched          # open the same session
p5 patched 120 1     # then 2 and 3
# Set the display to 60 Hz and repeat both builds with 60.
python3 -I $R/late-frames/split_product.py $R/phone/p5-*.json
```

Change the order of the builds for the second rate, so that heat does not always hit the same one.

## Reading

`frames` exits with 0 (`over_pct` ≤ 1), 1 (over) or 2 ("not measured"; then no number may be written down).

| Result | Meaning |
| --- | --- |
| Patched is clearly lower at both rates, in all three runs | The gain of D-136 is shown. Merge only if upstream has no usable fix by 22 January |
| Patched lower, but above 1 at 60 Hz too | The first runs look like this (20.5–27.3%). The product has a cost that S-6c did not have. **P-5 and M0 fail**; save a log and split it |
| No clear difference | Do not merge. Check first that the patched APK was installed (SHA-256) |
| `split_product.py`: nearly all late frames go away without the waits of the frame before | The product has the same late starts as S-6c (`late-frames/REPORT.md`) |
| Many stay late there | It is work of our own or the GPU. Look at `work_us` in the report |

`split_product.py` explains; it never replaces the number of P-5. If it says "lines are missing" while `frames` gave a number, the log held more than 400 lines: that run only has no split.

## Look at the picture once

With the patched build: light, dark, a custom accent, a shadow, an image and an open sheet. Patch 1 draws plain fills with another shader. Pixels were equal on three host drivers, not checked on the Adreno.

## Clean up

```bash
$AP packages install /home/atur/Workspace/openhub-teams/reports/wave6/apk/openhub-0.0.15-release.apk --reinstall --json
```

The small fixes of `fix/small` (#184 to #186) need one look on the phone: type `۱۲` in a number field, and try to send a message of one no-break space. Their APK is not built.
