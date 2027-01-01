import csv,collections,statistics as st
P=8333333
rows=collections.defaultdict(list)
for r in csv.DictReader(open('reports/wave6/phone/s6c-120.csv')):
    rows[r['way']].append({k:(int(v) if k!='way' and v not in('','null') else v) for k,v in r.items()})
for way in 'cdehiklm':
    R=[r for r in rows[way]]
    if not R: continue
    runs=collections.defaultdict(list)
    for r in R:
        if r['run']: runs[r['run']].append(r)
    lat=collections.Counter(); late_by=collections.Counter(); n_by=collections.Counter(); enter=0; tot=0; begins=collections.defaultdict(list); missed=0; prevd=None; trans=[]
    for k,c in runs.items():
        prev=None
        for a in c:
            if not a['shown_ns']: prev=None; continue
            d=round((a['shown_ns']-a['vsync_ns'])/P)
            wait=(a['slot_us']+a['acquire_fence_us']+a['acquire_us']+a['image_us']+a['present_us'])*1000
            late=(a['end_ns']-a['vsync_ns']-wait)>P
            lat[d]+=1; late_by[d]+=late; begins[d].append((a['begin_ns']-a['vsync_ns'])/1e6)
            if prev is not None and d>prev[0]: enter+=1
            prev=(d,a); tot+=1
    print(way,'gpu',round(st.median((r['gpu1_ns']-r['gpu0_ns'])/1e6 for r in R if r['run']),2),'latency periods -> frames(late):',{d:(lat[d],late_by[d],'begin %.1f'%st.median(begins[d])) for d in sorted(lat)},'steps up',enter,'coasts',len(runs))
print('\nsteps up: depth, per frame around it: vsync gap | begin after vsync | total waits | shown gap, in ms')
for way in 'dei':
    runs=collections.defaultdict(list)
    for r in rows[way]:
        if r['run'] and r['shown_ns']: runs[r['run']].append(r)
    for k,c in runs.items():
        D=[round((a['shown_ns']-a['vsync_ns'])/P) for a in c]
        for i in range(1,len(c)):
            if D[i]>D[i-1]:
                s=[]
                for j in range(max(1,i-2),min(len(c),i+3)):
                    a,b=c[j-1],c[j]; w=sum(b[x] for x in('slot_us','acquire_fence_us','acquire_us','image_us','present_us'))/1000
                    s.append('%d:%.0f|%.1f|%.1f|%.0f'%(D[j],(b['vsync_ns']-a['vsync_ns'])/1e6,(b['begin_ns']-b['vsync_ns'])/1e6,w,(b['shown_ns']-a['shown_ns'])/1e6))
                n=next((m for m in range(i,len(c)) if D[m]<D[i]),len(c))-i
                print(way,'at',i,'of',len(c),'stays',n,' '.join(s))
