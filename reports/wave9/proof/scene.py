import struct,glob,sys,collections,statistics as st
def f16(h):
    return struct.unpack('<e',struct.pack('<H',h))[0]
def load(p):
    d=open(p,'rb').read(); h=struct.unpack('<7I',d[:28]); o=28; out={}
    def take(n,sz,fmt):
        nonlocal o; r=[struct.unpack_from(fmt,d,o+i*sz) for i in range(n)]; o+=n*sz; return r
    out['q']=take(h[0],80,'<4f4f2I4e4e4e4e4e')
    out['t']=take(h[1],64,'<6f12e4I'); out['l']=take(h[2],64,'<4f4f4e4e4I')
    out['r']=take(h[3],64,'<4f4fIIHBB4B2fff'); out['i']=take(h[4],48,'<4f4fIIHBB4B'); out['c']=take(h[5],32,'<4f4f'); out['b']=d[o:]
    return out
if __name__=='__main__':
    s=load(sys.argv[1])
    print({k:len(v) for k,v in s.items()})
    print('clips',s['c'])
    for q in s['q']: print('Q rect',[round(x,1) for x in q[:4]],'clip',[round(x,1) for x in q[4:8]],'kind',q[8],'fl',hex(q[9]),'rad',q[10:14],'bord',[round(x,2) for x in q[14:18]],'fill',[round(x,3) for x in q[18:22]],'2nd',[round(x,3) for x in q[22:26]],'sh',[round(x,2) for x in q[26:30]])
    for t in s['t'][:4]: print('T',[round(x,1) for x in t[:6]],[round(x,3) for x in t[6:18]],t[18:])
    tb=sorted(s['t'],key=lambda t:-abs((t[2]-t[0])*(t[5]-t[1])-(t[4]-t[0])*(t[3]-t[1])))
    print('largest tris'); 
    for t in tb[:6]: print('  ',[round(x,1) for x in t[:6]],[round(x,3) for x in t[6:10]],[hex(x) for x in t[18:]])
    for l in s['l'][:5]: print('L',[round(x,1) for x in l[:8]],[round(x,2) for x in l[8:16]],l[16:])
    for r in s['r']: print('R',[round(x,1) for x in r[:4]],'len',r[9],'size',r[10]/64,'face',r[11])
