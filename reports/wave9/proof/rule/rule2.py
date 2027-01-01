import csv,collections,itertools
P=1e9/120; G=('slot_us','acquire_fence_us','acquire_us','image_us','present_us')
runs=collections.defaultdict(list)
for r in csv.DictReader(open('reports/wave6/phone/s6c-120.csv')):
    if int(r['run']) and r['shown_ns'] not in('','0','null'):
        r={k:(v if k=='way' else int(v or 0)) for k,v in r.items()}
        runs[(r['way'],r['run'])].append(dict(v=r['vsync_ns'],b=r['begin_ns'],e=r['end_ns'],s=r['shown_ns'],w=sum(r[g] for g in G)*1000))
def late(f): return f['e']-f['v']-f['w']>P
def score(way,x,y,off,k=1):
    """Trigger: the next frame would start x periods after its vsync, and the one before waited y periods. A right one
    (depth 4 or more) ends the episode: the rest of it is on time. A wrong one only costs a refresh."""
    n=lt=mi=right=wrong=0
    for (w,_),c in runs.items():
        if w!=way: continue
        D=[round((f['s']-f['v'])/P) for f in c]; clean=-1; last=-1e18; row=0
        for i,f in enumerate(c):
            n+=1; gap=max(0,round((f['v']-c[i-1]['v'])/P)-1) if i else 0
            if i<=clean: continue            # healed: neither late nor a later forced miss
            mi+=gap
            hit=bool(i) and x is not None and f['b']-f['v']>x*P and c[i-1]['w']>y*P
            row=row+1 if hit else 0
            if hit and row>=k and f['v']-last>off*1e6:
                row=0
                mi+=1; last=f['v']
                if D[i]>=4:
                    right+=1; clean=next((m for m in range(i,len(c)) if D[m]<4),len(c))-1; continue
                wrong+=1
            lt+=late(f)
    return round(100*(lt+mi)/(n+mi),2),lt,mi,right,wrong

for k in (1,2,3,4):
    for x,y in itertools.product((.3,.4,.5,.6,.75),(.2,.35,.5)):
        v={w:score(w,x,y,250,k) for w in 'deikh'}
        print('in a row',k,'start>%.2f wait>%.2f'%(x,y),'  '.join('%s %.2f (right %d wrong %d)'%(w,a[0],a[3],a[4]) for w,a in v.items()))
