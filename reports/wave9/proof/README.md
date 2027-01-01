# How patches 3 to 6 were checked on the build host

The scripts keep the absolute paths of the scratch folder `/home/atur/Workspace/openhub-tmp/w9`, which still exists. They only read `/home/atur/Workspace/blood`.

| File | What |
| --- | --- |
| `mk_up.sh TO PATCH...` | Upstream's `pkg` at the pin, with its tests, and the given patches without fuzz |
| `rt.sh PKG`, `runtests.sh` | Upstream's `vulkan_android_test.c`: clang `-Werror`, and gcc with ASan and UBSan |
| `jt.sh DIR` | The rule of patch 6 on a plain JVM |
| `gpu/` (the C files only in `openhub-teams/reports/wave9/proof/`, guard `c_scope`) | The real `vulkan_android.c` on the drivers of this computer with a stand-in for the swapchain. `hash`, `dump` or `time`. Draws no text. Needs the Vulkan headers in `gpu/inc` |
| `eq.sh BASE NEW [SCENE...]` | Equal pixels on Intel, NVIDIA and llvmpipe? `ROT`, `ENC`, `SCALE`, `GPUS` |
| `scene/`, `fuzz/` (only in `openhub-teams/reports/wave9/proof/`) | 121 frames of the real app: the hub and a fling through `session_1000`, made with `stage.sh`, `dump_bench.blood`, `dump_host.c` |
| `fuzz/`, `fuzz.py` | 150 random scenes: overlapping cards, borders, corners, clips, see-through fills |
| `cost.py`, `model.py`, `look.py` | What a frame costs by the numbers of S-6c, and the logs of wave 8 |
| `stuff.py`, `rule/` | The depth of the display queue in S-6c, and the offline score of the rule. `Replay.java` feeds the recorded frames to the Java class |
| `inapk.py REPO APK...` | Which shaders and classes of the patches an APK holds |
