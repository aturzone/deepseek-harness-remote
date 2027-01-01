# Wave 6 on the phone

Run on 2027-01-01 for S-6c, P-13 and the offline widget state: results in `docs/acceptance/2027-01-01-wave6-qa.md`. Remaining below: §3 calm/stale/offline light/dark/System/accent/resize/200%/TalkBack, §4 S-3w, §5 P-5. Use Agent Phone, never raw adb. Write rate, temperature, cable and APK SHA-256 beside every result.

If MIUI refuses a new package (`INSTALL_FAILED_USER_RESTRICTED`): `$AP files push FILE /sdcard/Download/x.apk`, then install it with the file manager of the phone.

```bash
AP="node /home/atur/Workspace/agent-phone/bin/agent-phone.mjs"; P=ir.aturzone.openhub
R=/home/atur/Workspace/openhub-teams/reports/wave6
cd /home/atur/Workspace/openhub-teams/lead-wave6        # tools/measure is used from here
$AP doctor --json
```

## 1. S-6c: what is left at 120 Hz (about 8 minutes)

Commands, the ways and how to read them: [D-33/PHONE.md](D-33/PHONE.md). Keep `phone/s6c-*.json` and `.csv`.

## 2. P-13: repaint of the widget (about 4 minutes)

The Attention widget must be on the home screen. Screen on and unlocked; do not touch it.

```bash
$AP packages install $R/measure/openhub-0.0.15-needs_you-probe.apk --reinstall --json
tools/measure/widget; echo "exit $?"                     # app open, then killed; 20 runs each
$AP logs logcat --tag OpenHubWidget --lines 400 --json   # only if it says "not measured"
```

| Result | Meaning |
| --- | --- |
| Exit 0 | Both medians of `to_update_ms` are at most 100 ms and no GPU file was found |
| Exit 1 | Over, or a GPU file in a killed app (`gpu_files` above 0) |
| Exit 2 | Not measured; the reason is printed. No number may be written down |
| `to_process_ms` + `to_receiver_ms` near 100 already | Android's start alone uses the budget. Our code cannot repair that; the owner decides |
| `load`, `data` or `text` large | Worth doing side by side |
| `from_process_ms` | The one to compare with the 129 ms of S-2, which did not measure or paint |

Over a cable the result is "provisional".

## 3. Widget states that could not be made before

Every build replaces the last one and uses the same data. They are the sample app with the probes in it.

```bash
for c in calm offline_stale offline; do
  $AP packages install $R/measure/openhub-0.0.15-$c-probe.apk --reinstall --json
  $AP intent force-stop $P --json; $AP intent start --component $P/.HubActivity --json; sleep 5
  $AP key KEYCODE_HOME --json; sleep 4; $AP screenshot --out $R/phone/widget-$c.png --json
done
```

| Build | The widget must show |
| --- | --- |
| `calm` | "Nothing needs you", "As of …", no rows, the small tile in the accent colour |
| `offline_stale` | "Not up to date", "As of …, 1 source not connected" |
| `offline` | "Not up to date", "Last heard …", three hours before |

All three also show "Sample data". While a build is on the phone, do steps 5 to 7 and 13 to 15 of `reports/wave5/PHONE.md` with it: light, dark, System, accent (only `calm` shows it), resize, 200%, TalkBack.

Old data by itself: leave `calm` unopened for more than 30 minutes, then resize the widget. It must change to "Not up to date" with the old time.

## 4. S-3w: the widget beside a scrolling list

```bash
$AP packages install $R/spikes/S-3w/S-3w.apk --reinstall --json
$AP intent start --component $P/.HubActivity --json; sleep 5; $AP key KEYCODE_HOME --json; sleep 3    # saves what the widget paints
s3w() { $AP intent force-stop $P --json; $AP logs logcat --clear --json; $AP intent start --component $P/.HubActivity "$@" --json; }
# After each s3w: open the long session ($AP observe --json, $AP tap ...), then measure.
s3w;                  for i in 1 2 3 4 5; do tools/measure/frames scroll; done       # without the widget
s3w --extra s3w=100;  for i in 1 2 3 4 5; do tools/measure/frames scroll; done       # a run every 100 ms
s3w --extra s3w=0;    tools/measure/frames scroll --flings 150                       # without a pause
$AP logs logcat --tag OpenHubS3w --lines 1 --json                                    # after each of the last two
```

Pass: `runs=` grows, `none=0 different=0`, no crash, and frames no worse than without the widget by more than those five runs differ among themselves. Any `none` or `different`, or a crash, fails. Only slower frames: safe, but the thread should get a lower priority.

Then the product itself: app to Home and back 20 times quickly. No crash, and the widget is right.

S-3 (the hub on its own thread) is a different question. Its commands in M0-STATUS §4.7 were checked against the source and are right; change `lead-wave4` to `lead-wave6`. Code 20 writes no log line, that is normal. The run with 150 flings takes more than 10 minutes.

## 5. P-5 with the product

Only after S-6c. With box cards it will fail: the GPU needs about 18 ms for such a screen. `tools/measure/frames scroll` with `$R/measure/openhub-0.0.15-session_1000-probe.apk`, at 60 and 120 Hz, five times each.

## 6. Clean up

```bash
$AP packages uninstall ir.aturzone.openhub.spike.s6c --json
$AP packages install $R/apk/openhub-0.0.15-release.apk --reinstall --json
```
