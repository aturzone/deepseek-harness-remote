import sys; sys.argv=['x']
exec(open('/home/atur/Workspace/openhub-tmp/w9/look.py').read().split("for d in [")[0])
# Is end-to-end quantised on vsync? phase of end within refresh, and correlation between a frame's drawn work
P=8333.33
for d in ['after-patched-120','after-120']:
  cs=[c for f in sorted(glob.glob(f'reports/wave8/phone/{d}/*.log')) for c in coasts(f)]
  pairs=[(a,b) for c in cs for a,b in zip(c,c[1:])]
  ph=[((b['end']-b['at'])%P)/P for _,b in pairs]; h=[0]*10
  for x in ph: h[int(x*10)]+=1
  print(d,'phase of present-return in the refresh (10 bins)',h)
  e=[b['end']-a['end'] for a,b in pairs]; h={}
  for x in e: h[x//1000]=h.get(x//1000,0)+1
  print('  end-end histogram ms',dict(sorted(h.items())))
  # by time in coast, thirds
  for c in cs[:10]:
    ee=[b['end']-a['end'] for a,b in zip(c,c[1:])]; n=len(ee)//4
    print('   coast quarters median', [int(st.median(ee[i*n:(i+1)*n])) for i in range(4)], 'n',len(ee))
