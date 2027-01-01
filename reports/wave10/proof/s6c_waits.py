"""S-6c at 120 Hz: which wait holds a frame, and the replay of replay.py on the ways that look like the product."""
import csv, collections, statistics as S, sys
P = 8333.333
rows = collections.defaultdict(list)
for r in csv.DictReader(open(sys.argv[1])):
    rows[r['way']].append({k: (int(v) if k != 'way' and v not in ('', 'null') else v) for k, v in r.items()})
W = ('slot_us', 'acquire_fence_us', 'acquire_us', 'image_us', 'present_us')
for way in sorted(rows):
    runs = collections.defaultdict(list)
    for r in rows[way]:
        if r['run']: runs[r['run']].append(r)
    F = [r for c in runs.values() for r in c]
    if not F: continue
    held = [r for r in F if sum(r[w] for w in W) > 1500]
    real = sum((r['end_ns'] - r['vsync_ns']) / 1e3 - sum(r[w] for w in W) > P for r in F)
    def replay(cut):
        late = miss = n = 0
        for c in runs.values():
            end = -1e18; po = None
            free = S.median((r['begin_ns'] - r['vsync_ns']) / 1e3 for r in F if (r["begin_ns"] - r["vsync_ns"]) / 1e3 < 3000) if any((r["begin_ns"] - r["vsync_ns"]) / 1e3 < 3000 for r in F) else 1800
            for r in c:
                v = r['vsync_ns'] / 1e3; w = sum(r[x] for x in W); own = (r['end_ns'] - r['begin_ns']) / 1e3 - w
                behind = po is not None and po['end_ns'] > r['vsync_ns']
                hop = (r['begin_ns'] - po['end_ns']) / 1e3 if behind else 0
                start = (r['begin_ns'] - r['vsync_ns']) / 1e3
                if behind: st = end + hop if end > v else v + free
                else: st = max(v + start, end)
                w = min(w, 500) if cut else w
                end = st + own + w; n += 1; late += end - w - v > P
                if po is not None: miss += max(0, round((r['vsync_ns'] - po['vsync_ns']) / 1e3 / P) - 1)
                po = r
        return round(100 * (late + miss) / (n + miss), 2)
    print(way, 'frames', len(F), 'late', real, '| held', len(held), 'of it', {w[:-3]: round(S.mean(r[w] for r in held)) for w in W} if held else '',
          '| replay recorded', replay(False), 'no waits', replay(True))
