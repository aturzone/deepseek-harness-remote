# How wave 10 was checked

| File | What |
| --- | --- |
| `replay.py LOG...` | Replays recorded scroll frames: as measured, without waiting, without the rests at the end of a fling. Check its second number against the first before you believe the rest |
| `s6c_waits.py CSV` | S-6c: which wait holds a frame, and the same replay. Input: `reports/wave6/phone/s6c-120.csv` of the shared reports |
| `s6c_present.py CSV WAYS` | S-6c: the GPU against `present`. The offset of the GPU clock is an estimate |
| `probe/run.py` | The C of the frame probe on the host, read back by `_measure.py` |
| `images_in_apk.py OBJDUMP LIB...` | Is patch 7 in a built library? |

Upstream's tests, the JVM tests and the pixel comparison use the tools of `reports/wave9/proof/`. Their output is in `../logs/`.
