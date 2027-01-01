"""Replay of recorded scroll frames: what would P-5 be if the waits were shorter?

    python3 -B replay.py LOG...

A frame starts at its own recorded start, or, when the frame before ended after this vsync, HOP after that end. Then it
takes its recorded work (Blood and host) and its wait. First with the recorded waits: that has to give back the real
number, or the rest means nothing. Then with every wait cut to what a frame with a free image has.
Assumed: work does not change, and a frame that was held up would else have started like a free one of the same run.
"""
import statistics as S
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "tools/measure"))
import _measure as measure


def load(path):
    """The period in us, and the frames that scrolled. None stands where a scroll ends."""
    lines = measure.complete(measure.parse(Path(path).read_text()))
    period = 1e9 / lines[0]["rate"]
    records = [r for line in lines for r in line["records"]]
    parts = {r[1]: r[2:] for r in records if r[0] == "S"}
    out, before = [], None
    for r in records:
        if r[0] != "F": continue
        _, at, start, done, wait, flags = r
        if not flags & measure.SCROLLED:
            before = None; out.append(None); continue
        touched = bool(flags & measure.TOUCHED)
        gap = round((at - before) / period) - 1 if before is not None and not touched else 0
        out.append(dict(at=at, start=start, cpu=parts[at][1], wait=wait, done=done, miss=max(0, gap), touch=touched, late=done - wait > period))
        before = at
    return period, out


def scrolls(frames):
    one = []
    for f in frames:
        if f is None or f['touch']:
            if one: yield one
            one = []
        if f: one.append(f)
    if one: yield one


def parts(fr):
    for s in scrolls(fr):
        po = None
        for f in s:
            f['behind'] = po is not None and po['at'] + po['done'] > f['at']
            f['own'] = f['done'] - f['start'] - f['wait']
            f['gapv'] = 0 if po is None else f['at'] - po['at']
            f['hop'] = f['at'] + f['start'] - po['at'] - po['done'] if f['behind'] else None
            po = f
        yield s
def replay(per, runs, wait, free, hop=None, cap=None):
    n = late = miss = 0
    for s in runs:
        end = -1e18; shift = 0
        v = s[0]['at']
        for i, f in enumerate(s):
            if i: v += per * max(1, round(f['gapv'] / per))
            miss += f['miss']
            no = free if f['behind'] else f['start']
            if cap: no = min(no, cap)
            h = f['hop'] if f['behind'] and hop is None else (hop or 1000)
            st = max(v + no if not (f['behind'] and end > v) else v, end + h if end > v else 0)
            w = wait(f); d = st + f['own'] + w; n += 1
            late += d - w - v > per
            end = d
    return round(100 * (late + miss) / (n + miss), 2), late
if __name__ == '__main__':
    for p in sys.argv[1:]:
        per, fr = load(p); runs = list(parts(fr)); F = [f for s in runs for f in s]
        late = sum(f['late'] for f in F); miss = sum(f['miss'] for f in F)
        free = S.median(f['start'] for f in F if not f['behind'])
        base = S.median(f['wait'] for f in F if f['wait'] < 1500)
        tail = sum(s[-1]['miss'] for s in runs if len(s) > 2)  # A scroll ends with its last pixels, after a rest.
        def over(result): return round(100 * (result[1] + miss - tail) / (len(F) + miss - tail), 2)
        short = lambda f: min(f['wait'], base)
        quick = replay(per, runs, short, min(free, 1300), hop=400, cap=1300)
        none = replay(per, runs, short, free)
        print(f"{p.split('/')[-2]:10} measured {100 * (late + miss) / (len(F) + miss):5.2f} | replay {replay(per, runs, lambda f: f['wait'], free)[0]:5.2f}"
              f" | no waiting {none[0]:5.2f} | and no rests at the end {over(none):5.2f} | and starts within 1.3 ms, hand-off 0.4 ms {over(quick):5.2f}"
              f" | waited over 1.5 ms {100 * sum(f['wait'] > 1500 for f in F) / len(F):.0f}% of {len(F)}, missed {miss}, of it at the end {tail}")
