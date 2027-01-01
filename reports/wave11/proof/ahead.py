"""Replay of recorded scrolls with another rule for when a frame may start.

    python3 -B ahead.py LOG...

Every frame keeps what it cost on the phone: making it, giving it to Vulkan, its waits, and what its thread lost to
others. Only its start follows the rule:

    main       as it is: the vsync reaches the main thread, which hands the frame to the render thread
    render     the vsync reaches the render thread itself
    +1         while a fling runs, a frame may start one refresh before its own vsync

It first plays the rule that was recorded, which must give back about the measured number. Assumptions: the cost of a
frame does not depend on when it starts; the finger is down for the first FINGER us, where nothing can be made ahead;
the first vsync of each scroll is on time. So it is a limit of what the rule can do, and no forecast.
"""
import math
import statistics as S
import sys
from logs import load

FINGER = 135_000  # tools/measure swipes for 120 ms.


def play(period, scrolls, render, ahead, finger_ahead=False, rests=True):
    frames = [f for s in scrolls for f in s]
    free = [f for f in frames if f["free"] >= 0]
    main = S.median(f["main"] for f in free)
    hand = S.median(f["hand"] for f in free)
    hops = [f["main"] + f["hand"] + f["free"] for f in frames if -3 * period < f["free"] < 0]
    hop = 300 if render else S.median(hops)
    late = missed = made = 0
    for s in scrolls:
        end, k = -1e18, -1
        for i, f in enumerate(s):
            k += 1
            newest = math.floor(end / period) if end > 0 else 0
            if newest > k and i:
                missed += newest - k
                k = newest
            lead = ahead if i and (finger_ahead or (k - ahead) * period > FINGER) else 0
            opens = (k - lead) * period
            own = f["main"] if f["free"] >= 0 else main
            # The render thread's own clock saves the way over the main thread and its delays, not its own.
            own = min(own, main) - 100 + max(0, f["hand"] - hand) if render else own + f["hand"]
            start = end + hop if end > opens else opens + own
            end = start + f["scrolled"] + f["work"] + f["wait"]
            late += end - f["wait"] > (k + 1) * period
            made += 1
        if rests: missed += sum(f["empty"] for f in s)  # No rule makes a frame for these.
    return 100 * (late + missed) / (made + missed), late, missed


if __name__ == "__main__":
    print(f"{'run':38}{'measured':>9} | over% (late, missed) of each rule")
    for path in sys.argv[1:]:
        period, scrolls = load(path)
        frames = [f for s in scrolls for f in s]
        miss = sum(f["miss"] for f in frames)
        measured = 100 * (sum(f["late"] for f in frames) + miss) / (len(frames) + miss)
        text = f"{'/'.join(path.split('/')[-2:])[:36]:38}{measured:9.2f} |"
        for name, *rule in (("main", False, 0), ("render", True, 0), ("main+1", False, 1), ("render+1", True, 1), ("render+2", True, 2)):
            over, late, missed = play(period, scrolls, *rule)
            text += f"  {name} {over:5.2f} ({late}, {missed})"
        print(text)
