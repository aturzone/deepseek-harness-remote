import sys,glob,os
a,b=sys.argv[1:3]
for p in sorted(glob.glob(a+'/*.raw')):
    x=open(p,'rb').read(); y=open(b+'/'+os.path.basename(p),'rb').read(); W=int(sys.argv[3]) if len(sys.argv)>3 else 1080
    d=[]
    for r in range(len(x)//(W*4)):
        u,v=x[r*W*4:(r+1)*W*4],y[r*W*4:(r+1)*W*4]
        if u!=v: d+=[(r,i//4,i%4,u[i],v[i]) for i in range(W*4) if u[i]!=v[i]]
    print(os.path.basename(p),'channels',len(d),'max',max((abs(e[3]-e[4]) for e in d),default=0),d[:12])
