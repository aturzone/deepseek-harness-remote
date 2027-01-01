"""Missed refreshes of the recorded scrolls that no faster frame can avoid: nothing had moved.

    python3 -B floor.py LOG...

A refresh counts as `nothing to show` when the frame before it was done at least 1 ms before that refresh began and no
frame was made for it. `finger`: within 150 ms of the first frame, while tools/measure still moves or lifts its finger.
`end`: before the last frame of a scroll, where the curve of a fling moves less than a pixel in a refresh.
`floor` is P-5 if every frame were on time and only these were missed.
"""
import sys
from logs import load

for path in sys.argv[1:]:
    period, scrolls = load(path)
    frames = [f for s in scrolls for f in s]
    finger = end = middle = held = 0
    for s in scrolls:
        for i, f in enumerate(s):
            if not f["miss"]: continue
            if not f["empty"]: held += f["miss"]
            elif f["at"] - s[0]["at"] < 150_000: finger += f["miss"]
            elif i == len(s) - 1: end += f["miss"]
            else: middle += f["miss"]
    none, n = finger + end + middle, len(frames)
    print(f"{'/'.join(path.split('/')[-2:])[:36]:38} missed {none + held:3}: nothing to show {none:3} (finger {finger}, end {end}, between {middle}),"
          f" behind a slow frame {held:3} | floor {100 * none / (n + none):.2f}%")
