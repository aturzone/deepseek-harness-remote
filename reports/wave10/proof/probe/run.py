"""The C of the frame probe on the host, read back by _measure.py. Known waits and work go in; they must come out.

    python3 -B reports/wave10/proof/probe/run.py
"""
import subprocess, sys, tempfile
from pathlib import Path
ROOT = Path(__file__).resolve().parents[4]
sys.path[:0] = [str(ROOT / "tools/measure"), str(ROOT / "tools/guard")]
import _measure as measure, _probe as probe
MAIN = r'''
uint64_t probe_waits[2]; uint32_t probe_images = 4;
static void spin(uint64_t us) { uint64_t to = probe_us(CLOCK_THREAD_CPUTIME_ID) + us; while (probe_us(CLOCK_THREAD_CPUTIME_ID) < to) {} }
int main(void) {
    probe_start();
    probe_event(272u, 0, 120000, probe_us(CLOCK_MONOTONIC) * 1000u, probe_us(CLOCK_MONOTONIC), false, 0, 0);
    uint64_t base = probe_us(CLOCK_MONOTONIC);
    for (int i = 0; i < 240; i++) {
        uint64_t at = base + (uint64_t)i * 8333u, now = probe_us(CLOCK_MONOTONIC);
        if (now < at + 1500u) usleep((useconds_t)(at + 1500u - now));
        if (i % 120 == 0) probe_event(BLOOD_ANDROID_EV_DOWN, 0, 0, at * 1000u, probe_us(CLOCK_MONOTONIC), false, 0, 0);
        probe_event(BLOOD_ANDROID_EV_SCROLL, 0, 0, at * 1000u, probe_us(CLOCK_MONOTONIC), false, 0, 0);
        uint64_t begun = probe_us(CLOCK_MONOTONIC);
        probe_begin(700);
        spin(1000);
        probe_handed_over();
        spin(500);
        usleep(2000); probe_waits[0] = 300000u; probe_waits[1] = 1200000u;
        probe_presented();
        probe_event(BLOOD_ANDROID_EV_TICK, 0, 0, at * 1000u, begun, true, 2000000u, BLOOD_ANDROID_REQ_WANTS_FRAME);
    }
    sleep(2);
    return 0;
}
'''
LOG = r'''// Stand-in for the host: a log line as logcat prints it.
#include <stdarg.h>
#include <stdio.h>
enum { ANDROID_LOG_INFO = 4 };
static int __android_log_print(int level, const char *tag, const char *format, ...) {
    (void)level;
    va_list args;
    va_start(args, format);
    printf("01-01 10:00:00.000  7  9 I %s: ", tag);
    vprintf(format, args);
    printf("\n");
    fflush(stdout);
    va_end(args);
    return 0;
}
'''
HEAD = '''#define _GNU_SOURCE
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
enum { BLOOD_ANDROID_EV_TICK = 1, BLOOD_ANDROID_EV_SCROLL, BLOOD_ANDROID_EV_DOWN, BLOOD_ANDROID_EV_UP, BLOOD_ANDROID_EV_KEY, BLOOD_ANDROID_REQ_WANTS_FRAME = 1 };
'''
with tempfile.TemporaryDirectory() as folder:
    source = Path(folder) / "probe.c"
    (Path(folder) / "android").mkdir()
    (Path(folder) / "android/log.h").write_text(LOG)
    source.write_text(HEAD + probe.PROBE + MAIN)
    subprocess.run(["gcc", "-std=gnu23", "-Wall", "-Wextra", "-Werror", "-O1", "-fsanitize=address,undefined", "-I", folder,
                    str(source), "-o", folder + "/probe", "-pthread"], check=True)
    log = subprocess.run([folder + "/probe"], check=True, capture_output=True, text=True).stdout
ordered = measure.complete(measure.parse(log))
result = {**measure.scroll(ordered, 2), **measure.breakdown(ordered)}
longest = max(map(len, log.splitlines()))
print(result, "\nlongest line", longest)
near = lambda name, low, high: low <= result[name][0] <= high
assert result["scrolled_frames"] == 240 and result["images"] == [4] and longest < 1024
assert near("main_us", 700, 700) and near("gpu_us", 300, 300) and near("display_us", 1200, 1200) and near("present_us", 500, 500)
assert near("blood_cpu_us", 950, 1200) and near("host_cpu_us", 450, 900) and "ready_us" in result
print("probe: what goes in comes out")
