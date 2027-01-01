# How wave 11 was checked

| File | What |
| --- | --- |
| `analyze.py LOG...` | Late frames split into own work, behind the last frame and free late starts; timings of each; blood and host spikes; ready waits |
| `logs.py`, `ahead.py`, `floor.py` | Fields of a saved scroll log, replay of start rules (`main`, `render`, `+1`, `+2`), and missed refreshes that nothing had to show for |
| `costs.py LOG` | Per-frame costs fed to `view/run.sh ... Replay` |
| `view/run.sh PKG MAIN ARGS...` | Runs the real `BloodView` of PKG on a JVM with instrumented Android stubs and virtual time (needs `android.jar`) |
| `view/sim/Fling.java` | One synthetic fling through the view; checks frame cadence, events on the render thread and p5 |
| `view/sim/Replay.java` | Replays the recorded phone scrolls with their costs through the real view |
| `view/sim/Lifecycle.java` | Idle queues, a fling, hiding and showing, and detach; proves no frame or callback stays behind |
| `view/sim/Drag.java` | 60 and 120 Hz drags with one MOVE per refresh and 1 ms / 0.5 ms thread wake costs (`Drag 60`, `Drag 120`); the old patch 8 and first fix drop every second refresh, `fix3`/`fix4` draw every refresh like patches 1–7 and then stay idle |
| `view/sim/DragRender.java` | The same drags with extra MOVEs injected on main while the render thread is inside frame work; checks cadence, order, page and idle (`DragRender 60`, `DragRender 120`) |
| `view/sim/DragAfterVsync.java` | The 60/120 Hz drag when one MOVE reaches main just after the render-thread vsync; `fix3` drops that refresh (a 2-period gap), `fix4` waits for the move on main and draws every refresh (`DragAfterVsync 60`, `DragAfterVsync 120`) |
| `view/sim/Hold.java` | A stationary finger after a drag must not draw; a new move resumes and lifting stays idle (`Hold 60`, `Hold 120`) |
| `view/sim/HeldMove.java` | Patch 8 regression: a MOVE waiting at a vsync whose request was already claimed (`pending=false`) must be flushed and drawn, not dropped (`HeldMove 60`, `HeldMove 120`); fails `fix2`, passes `fix3`/`fix4` |
| `bench/w11_bench.blood`, `stage.sh` | Host app bench of `session_1000`: per-tick times, window changes, node/primitive counts |

The recorded logs used are in `reports/wave10/phone/` (replays) and `/home/atur/Workspace/openhub-teams/reports/wave11/phone/` (the wave 11 phone runs, analysed in `reports/wave11/logs/phone-analysis.txt`). The upshots are in `reports/wave11/logs/`.
