"""inapk.py REPO APK...: which shaders and classes of the patches each APK holds"""
import sys,zipfile; from pathlib import Path
root=Path(sys.argv[1]); sys.path.insert(0,str(root/'tools/guard')); sys.dont_write_bytecode=True
from _vendor import added; from _apk import read_dex
shaders,classes=added(root)
for apk in sys.argv[2:]:
    z=zipfile.ZipFile(apk); lib=z.read('lib/arm64-v8a/libopenhub.so'); _,have=read_dex(z.read('classes.dex'))
    print(Path(apk).name,{k[16:-9]:v in lib for k,v in shaders.items()},{c.split('/')[-1]:c in have for c in classes})
