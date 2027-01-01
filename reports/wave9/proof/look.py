import sys,glob,statistics as st
sys.path.insert(0,'tools/measure'); sys.dont_write_bytecode=True
import _measure as m
def pc(v,ps=(5,25,50,75,95)):
    v=sorted(v); return ' '.join('%6d'%v[min(len(v)-1,int(p/100*len(v)))] for p in ps) if v else '-'
def coasts(path):
    o=m.complete(m.parse(open(path).read())); rec=[r for l in o for r in l['records']]
    S={r[1]:r[2:] for r in rec if r[0]=='S'}; out=[];cur=[]
    for r in rec:
        if r[0]!='F': continue
        _,at,late,done,wait,fl=r
        if not fl&1 or fl&2:
            if cur: out.append(cur)
            cur=[]
            if not fl&1: continue
        b,c,p,s=S[at]
        cur.append(dict(at=at,begin=at+late,hand=at+late+b,end=at+done,wait=wait,host=max(0,p-wait),late=late,blood=b,cpu=c))
    if cur: out.append(cur)
    return out
for d in ['after-120','after-patched-120','after-60','after-patched-60']:
  print('==',d)
  for f in sorted(glob.glob(f'reports/wave8/phone/{d}/*.log')):
    cs=coasts(f)
    pairs=[(a,b) for c in cs for a,b in zip(c,c[1:])]
    ends=[b['end']-a['end'] for a,b in pairs]; iv=[b['at']-a['at'] for a,b in pairs]
    P=8333 if '120' in d else 16667
    steps={}
    for i in iv: steps[round(i/P)]=steps.get(round(i/P),0)+1
    print(f[-27:-4],'coasts',len(cs),'frames',sum(map(len,cs)),'mean interval %.0f'%st.mean(iv),'steps',dict(sorted(steps.items())))
    print('   end-to-end   ',pc(ends),' mean %.0f'%st.mean(ends))
    print('   wait         ',pc([b['wait'] for _,b in pairs]))
    print('   idle gap prev end->begin',pc([b['begin']-a['end'] for a,b in pairs]))
    print('   late start   ',pc([b['late'] for _,b in pairs]), '  latency vsync->end',pc([b['end']-b['at'] for _,b in pairs]))
    print('   frames waiting >2ms: end-end',pc([b['end']-a['end'] for a,b in pairs if b['wait']>2000]), 'n',sum(b['wait']>2000 for _,b in pairs))
