"""Frames of a saved scroll log, with every field of the wave 10 probe. Used by the other scripts here."""
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "tools/measure"))
import _measure as measure


def load(path):
    """(period in us, [scroll]); a scroll is a list of frames without a finger, a rest or a break between them."""
    lines = measure.complete(measure.parse(Path(path).read_text()))
    period = 1e9 / lines[0]["rate"]
    records = [r for line in lines for r in line["records"]]
    made = {r[1]: r[2:] for r in records if r[0] == "S"}
    told = {r[1]: r[2:] for r in records if r[0] == "T"}
    scrolls, now, before = [], [], None
    for r in records:
        if r[0] != "F": continue
        _, at, start, done, wait, flags = r
        if not flags & measure.SCROLLED:
            if now: scrolls.append(now)
            now, before = [], None
            continue
        touched = bool(flags & measure.TOUCHED)
        if touched and now:
            scrolls.append(now); now = []
        blood, blood_cpu, host, scrolled = made[at]
        host_cpu, gpu, display, queued, main, images = told[at]
        f = dict(at=at, start=start, done=done, wait=wait, blood=blood, blood_cpu=blood_cpu, host=host - wait, scrolled=scrolled,
                 host_cpu=host_cpu, gpu=gpu, display=display, ready=max(0, queued - 1), main=main,
                 miss=max(0, round((at - before) / period) - 1) if before is not None and not touched else 0,
                 late=done - wait > period, work=done - start - wait)
        f["hand"] = start - main - scrolled
        now.append(f); before = at
    if now: scrolls.append(now)
    for s in scrolls:
        for i, f in enumerate(s):
            p = s[i - 1] if i else None
            f["first"] = i == 0
            f["free"] = f["at"] - (p["at"] + p["done"]) if p else 1e9  # Before this vsync the frame before was done by so much.
            # Refreshes before this frame for which nothing had moved: the frame before was done 1 ms before they began.
            f["empty"] = f["miss"] if f["free"] - 1000 >= f["miss"] * period else 0
    return period, scrolls
