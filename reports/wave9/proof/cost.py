# Predict Adreno GPU ms of real product frames from per-pixel costs fitted on S-6c ways only.
import sys,glob,statistics as st
sys.path.insert(0,sys.path[0]); from scene import load
PX=2.75**2; VW,VH=1080/2.75,2400/2.75
cards=361*713*.912*PX
BASE=5.58-3.24; GROUND=7.284-5.581; SHORT=(7.663-4.040)/cards; LONG=(18.420-4.040)/cards
def clip(r,c):
    x0,y0,x1,y1=r[0],r[1],r[0]+r[2],r[1]+r[3]
    x0,y0,x1,y1=max(x0,0),max(y0,0),min(x1,VW),min(y1,VH)
    if any(c): x0,y0,x1,y1=max(x0,c[0]),max(y0,c[1]),min(x1,c[0]+c[2]),min(y1,c[1]+c[3])
    return max(0,x1-x0)*max(0,y1-y0)*PX
rows=[]
for p in sorted(glob.glob(sys.path[0]+'/scene/s*.scene')):
    s=load(p); sh=lo=0
    for q in s['q']:
        a=clip(q[:4],q[4:8]); b=q[14]>.01 and q[25]>.001
        if b or q[8] or q[26]>.01: lo+=a
        else: sh+=a
    tx=sum(clip(r[:4],s['c'][0][:4] if r[1]>100 and r[1]<780 else (0,)*4) for r in s['r'])
    rows.append((lo,sh,tx,(BASE+GROUND+SHORT*sh+LONG*lo)))
def q(v): v=sorted(v); return [round(v[int(len(v)*p)],2) for p in (.05,.25,.5,.75,.95)]
print('ns/px short %.2f long %.2f ground %.2f'%(SHORT*1e6,LONG*1e6,GROUND*1e6/(1080*2400)))
print('long-shader Mpx',q([r[0]/1e6 for r in rows]),'short Mpx',q([r[1]/1e6 for r in rows]),'text run Mpx',q([r[2]/1e6 for r in rows]))
print('predicted ms without text  p5/25/50/75/95',q([r[3] for r in rows]),' | phone end-to-end 8.4 9.8 10.8 12.5 15.4')
print('with text at SHORT cost',q([r[3]+SHORT*r[2] for r in rows]))
# --- after the patches: ground as clear colour, insides solid (taken at the price of the ground triangle, an upper bound)
SOLID=GROUND/(1080*2400)
def after(s, border_long=True, three=False, pad=1.5):
    t=BASE
    for q in s['q']:
        b=q[14]>.01 and q[25]>.001; k=LONG if b and border_long else SHORT
        r=[q[0]-pad,q[1]-pad,q[2]+2*pad,q[3]+2*pad]; outer=clip(r,q[4:8]); off=(1 if b else 0)+.5/2.75; R=min(max(q[10:14]),min(q[2:4])/2)
        e=max(off,R-max(R-off,0)*.7071); inner=clip([q[0]+e,q[1]+e,q[2]-2*e,q[3]-2*e],q[4:8]) if q[2]>2*e and q[3]>2*e else 0
        if three: inner=max(inner,clip([q[0]+off,q[1]+R,q[2]-2*off,max(0,q[3]-2*R)],q[4:8])+clip([q[0]+R,q[1]+off,q[2]-2*R,R-off],q[4:8])+clip([q[0]+R,q[1]+q[3]-R,q[2]-2*R,R-off],q[4:8]))
        if inner<16384: inner=0
        t+=k*(outer-inner)+SOLID*inner
    return t
S=[load(p) for p in sorted(glob.glob(sys.path[0]+'/scene/s*.scene'))]; TX=[SHORT*r[2] for r in rows]
for n,a in (('borders stay in the long shader',dict()),('borders in the short shader',dict(border_long=False)),('long shader, three inner boxes',dict(three=True))):
    v=[after(s,**a) for s in S]; print('%-34s'%n,'without text',q(v),' with text at SHORT cost',q([x+y for x,y in zip(v,TX)]))
for n,a in (('long, outside trimmed',dict(pad=.2)),('long, three boxes, trimmed',dict(three=True,pad=.2)),('short for borders, trimmed',dict(border_long=False,pad=.2))):
    v=[after(s,**a) for s in S]; print('%-34s'%n,'without text',q(v),' with text at SHORT cost',q([x+y for x,y in zip(v,TX)]))
