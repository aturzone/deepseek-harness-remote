"""Prints what each frame of a saved log cost, for view/sim/Replay: one line a frame, `scroll` before each scroll.

    python3 -B costs.py LOG > COSTS       then  view/run.sh PKG Replay COSTS

Columns in us: blood, host without its wait, scroll event, main thread late, hand-over to the render thread. A frame that
only waited for the one before it has no main and hand-over time of its own; it gets the median.
"""
import statistics as S
import sys
from logs import load

period, scrolls = load(sys.argv[1])
free = [f for s in scrolls for f in s if f["free"] >= 0]
main, hand = (int(S.median(f[k] for f in free)) for k in ("main", "hand"))
print("period", round(period * 1000), main, hand)
for s in scrolls:
    print("scroll")
    for f in s:
        own = f["free"] >= 0
        print(f["blood"], f["work"] - f["blood"], f["scrolled"], max(0, f["main"] if own else main), max(0, f["hand"] if own else hand))
