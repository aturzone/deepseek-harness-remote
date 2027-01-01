"""Wave 11: where the late frames and the CPU tail of the wave 10 phone logs are.

    python3 -B analyze.py LOG...
"""
import statistics as S
import sys
from pathlib import Path
from logs import load


def med(v):
    return round(S.median(v) / 1000.0, 2) if v else 0.0


def p95(v):
    if not v:
        return 0.0
    a = sorted(v)
    return round(a[max(0, -(-95 * len(a) // 100) - 1)] / 1000.0, 2)


def row(name, g, keys):
    print(f"  {name:12} n={len(g):3} " + " ".join(f"{k}={med([f[k] for f in g])}/{p95([f[k] for f in g])}" for k in keys))


for path in map(Path, sys.argv[1:]):
    period, scrolls = load(path)
    frames = [f for s in scrolls for f in s]
    n = len(frames)
    missed = sum(f["miss"] for f in frames)
    late = [f for f in frames if f["late"]]
    own = [f for f in late if f["blood"] + f["host"] > period]
    starts = [f for f in late if f["blood"] + f["host"] <= period]
    behind, free = [], []
    starts_ids = {id(f) for f in starts}
    for s in scrolls:
        for i, f in enumerate(s):
            if id(f) not in starts_ids:
                continue
            prev = s[i - 1] if i else None
            if prev is not None and prev["at"] + prev["done"] > f["at"]:
                behind.append(f)
            else:
                free.append(f)
    print(f"\n=== {path.parent.name}/{path.name}  frames {n}  missed {missed}  over {round(100 * (len(late) + missed) / (n + missed), 2)}%")
    print(f"  late {len(late)}: own {len(own)} (blood+host > period), start {len(starts)}: behind {len(behind)} (previous present ended after vsync), free {len(free)}")
    keys = ("start", "main", "hand", "scrolled", "blood", "blood_cpu", "host", "host_cpu", "wait", "ready")
    for name, g in (("own", own), ("behind", behind), ("free", free)):
        row(name, g, keys)
    if free:
        for cut in (1000, 1300):
            still = sum(1 for f in free if f["blood"] + f["host"] + min(f["start"], cut) > period)
            print(f"  free late starts with start capped at {cut/1000:.1f} ms: still late {still} of {len(free)}")
    # CPU tail, and whether the spikes are blood (app) or host (Vulkan).
    hi_b = [f for f in frames if f["blood"] > 2000]
    hi_h = [f for f in frames if f["host"] > 2000]
    print(f"  blood >2ms {len(hi_b)} >3ms {sum(f['blood'] > 3000 for f in frames)} >6ms {sum(f['blood'] > 6000 for f in frames)};"
          f" host >1ms {sum(f['host'] > 1000 for f in frames)} >2ms {len(hi_h)} >3ms {sum(f['host'] > 3000 for f in frames)}")
    print(f"  host>2ms with blood<=2ms {sum(f['blood'] <= 2000 for f in hi_h)} with blood>3ms {sum(f['blood'] > 3000 for f in hi_h)};"
          f" host median on blood<=2ms {med([f['host'] for f in frames if f['blood'] <= 2000])} and on blood>2ms {med([f['host'] for f in frames if f['blood'] > 2000])}")
    # Ready / scheduler.
    print(f"  ready >1ms {sum(f['ready'] > 1000 for f in frames)} >2ms {sum(f['ready'] > 2000 for f in frames)}"
          f" >3ms {sum(f['ready'] > 3000 for f in frames)}; in own-late {sum(f['ready'] > 2000 for f in own)}")
