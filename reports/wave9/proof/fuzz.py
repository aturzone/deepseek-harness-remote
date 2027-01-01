import random,struct,sys
# fuzz.py OUT COUNT: scenes of boxes that meet every limit of the solid insides
out,count=sys.argv[1],int(sys.argv[2]); R=random.Random(9)
for n in range(count):
    clips=[]; quads=[]; tris=[]
    for _ in range(R.randint(1,5)):
        x,y,w,h=R.uniform(-30,200),R.uniform(-30,500),R.uniform(80,420),R.uniform(80,700); k=R.choice([0,1,1])
        clips.append(struct.pack('<8f',x,y,w,h,*[k*R.choice([0,4,18,40]) for _ in range(4)]))
    clips.append(struct.pack('<8f',*[0]*8))
    if n%3: # a ground: triangle
        i=[R.random() for _ in range(3)]+[1]
        tris.append(struct.pack('<6f12e4I',0,0,1572,0,0,3492,*(i*3),0xffffffff,0,0,0))
    for b in range(R.randint(4,40)):
        g=R.choice([0,1,16]); big=R.random()<.6
        w,h=(R.uniform(60,420),R.uniform(40,600)) if big else (R.uniform(.5,60),R.uniform(.5,60))
        x,y=R.uniform(-60,360),R.uniform(-60,860)
        if g: x,y,w,h=[round(v*g)/g for v in (x,y,w,h)]
        r=R.choice([[0]*4,[R.choice([6,14,20,28,200])]*4,[R.choice([0,8,20,31.5]) for _ in range(4)]])
        a=R.choice([1,1,1,1,.5,0]); f=[R.random()*a for _ in range(3)]+[a]
        bw=R.choice([0,0,1,1,.5,3.25,12]); ba=R.choice([1,1,.3]) if bw else 0; s2=[R.random()*ba for _ in range(3)]+[ba]
        sh=R.choice([[0]*4]*6+[[R.uniform(2,20),R.uniform(-4,8),R.uniform(0,3),.4]])
        kind=R.choice([0]*14+[4,5,70]); ci=R.randrange(len(clips)); mode=R.choice([0,0,1,2])
        fl=(R.choice([0,1]))|(b//4<<8)|(0x8 if 0 else 0)
        # flag bit of a clip index comes from the header, see CLIPFLAG
        cl=[0]*4
        if mode==1: cl=[R.uniform(-20,100),R.uniform(-20,300),R.uniform(20,400),R.uniform(20,600)]
        if mode==2: fl|=CLIPFLAG|(ci<<16) if (CLIPFLAG:=int(sys.argv[3],0)) else 0; fl&=~0xff00 if 0 else 0xffffffff
        quads.append(struct.pack('<4f4f2I4e4e4e4e4e',x,y,w,h,*cl,kind,fl,*r,bw,0,0,0,*f,*s2,*sh))
    open(f'{out}/f{n:03}.scene','wb').write(struct.pack('<7I',len(quads),len(tris),0,0,0,len(clips),0)+b''.join(quads)+b''.join(tris)+b''.join(clips))
