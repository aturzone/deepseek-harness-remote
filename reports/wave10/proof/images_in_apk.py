"""images_in_apk.py OBJDUMP LIB...: does libopenhub.so hold vk_pick_image_count with one image more (patch 7)?

Compiled it reads: add wA, wMIN, #1; cmp wA, #3; csinc wA, wA, wMIN, ls. Found with the builds with and without the patch.
"""
import re, subprocess, sys
for lib in sys.argv[2:]:
    text = subprocess.run([sys.argv[1], "-d", "--no-show-raw-insn", "--no-leading-addr", lib], capture_output=True, text=True, check=True).stdout
    found = re.findall(r"add\s+(w\d+), (w\d+), #0x1\n\s*cmp\s+\1, #0x3\n(?:[^\n]*\n){0,2}\s*csinc\s+\1, \1, \2, ls", text)
    print(lib.split("/")[-4], "one image more:", len(found))
