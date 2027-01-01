"""S-6c: what does vkQueuePresentKHR wait for? GPU clock against the CPU clock.

The GPU clock has its own zero. Its offset is taken as the smallest (GPU start - submit) in a sliding window of 200 frames, so that a
GPU that starts at once reads 0. Times in ms.
"""
import csv, collections, statistics as S, sys
rows = collections.defaultdict(list)
for r in csv.DictReader(open(sys.argv[1])):
    d = {k: (int(v) if k != 'way' and v not in ('', 'null') else v) for k, v in r.items()}
    if d['gpu0_ns'] and d['gpu1_ns']: rows[d['way']].append(d)
q = lambda v: '%5.1f %5.1f %5.1f' % tuple(S.quantiles(v, n=20)[i] for i in (1, 9, 17)) if len(v) > 5 else '-'
for way in sys.argv[2]:
    R = rows[way]; pairs = []
    for i, r in enumerate(R):
        w = R[max(0, i - 100):i + 100]
        off = min(x['gpu0_ns'] - x['submit_ns'] for x in w)
        r['g0'] = (r['gpu0_ns'] - off) / 1e6; r['g1'] = (r['gpu1_ns'] - off) / 1e6
    for a, b in zip(R, R[1:]):
        if a['run'] and a['run'] == b['run']: pairs.append((a, b))
    for name, sel in (('present < 1.5', [p for p in pairs if p[1]['present_us'] < 1500]), ('present > 3  ', [p for p in pairs if p[1]['present_us'] > 3000])):
        if not sel: continue
        print(way, name, 'n', len(sel),
              '| GPU starts after submit, frame before', q([a['g0'] - a['submit_ns'] / 1e6 for a, b in sel]),
              '| present returns after GPU end of frame before', q([b['end_ns'] / 1e6 - a['g1'] for a, b in sel]),
              '| own GPU start after submit', q([b['g0'] - b['submit_ns'] / 1e6 for a, b in sel]),
              '| gpu idle before own', q([b['g0'] - a['g1'] for a, b in sel]))
