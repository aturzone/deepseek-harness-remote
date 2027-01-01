"""Puts a frame probe into a copy of the tree. Never run on the repository itself.

    python3 -B tools/measure/_probe.py TREE CASE

TREE is a copy made by tools/measure/build. The product has no counter: nothing here reaches `debug`, `sample` or
`release`. In the copy it

- shows the sample case CASE of fixtures/demo/ instead of the usual one;
- adds a counter to Blood's Android host, at the only two places where BloodView enters it. The vendored tree of the
  repository stays as it is (I-14). tools/measure/build has put the patches of D-136 on the copy before, and the pin of
  the copy is written again for both;
- counts the waits inside Vulkan apart, and lets the view tell when its main thread began the frame;
- adds the probe of a widget's repaint, which _widget_probe.py describes.

The frame probe draws nothing and asks for no frame. Its own thread wakes once a second and writes one or more short
lines to the log, also when nothing was drawn: a last line whose count did not move is the proof of an idle second,
and no line is no proof. Each line stays well below Android's 1024-byte log message limit, so a fast scroll does not
lose the end of a second. A line holds numbers only. The format is read by _measure.py.
"""
import re
import sys
from pathlib import Path

sys.path.append(str(Path(__file__).resolve().parents[1] / "guard"))
import _measure as measure
import _vendor as vendor
import _widget_probe as widget

HOST = "vendor/blood/pkg/ui/android/host/"
VIEW = "vendor/blood/pkg/ui/android/java/org/bloodlang/ui/BloodView.java"
TAG = "OpenHubMeasure"

PROBE = r'''
// --- Frame probe of tools/measure. Only in a measurement build. ---
#include <pthread.h>
#include <fcntl.h>
#include <stdio.h>
#include <time.h>
#include <unistd.h>
#include <android/log.h>

extern uint64_t probe_waits[2]; // In vulkan_android.c: for the GPU, and for an image that the display let go of.
extern uint32_t probe_images;

typedef struct { char kind; uint64_t at, a, b, c; uint64_t flags, d, e; } ProbeRecord;
enum { PROBE_CAP = 1024, PROBE_LINE = 640 };
static struct {
    pthread_mutex_t lock;
    ProbeRecord records[PROBE_CAP], out[PROBE_CAP];
    uint32_t count, lost, seq, rate_mhz, since;
    uint64_t base, presents, ticks, done, wait, first_ms;
    uint64_t begun_cpu, blood, blood_cpu, scrolled; // Of the frame that is being made: where its time goes.
    uint64_t done_cpu, main, queued, queued_done;
    bool started;
} g_probe = { .lock = PTHREAD_MUTEX_INITIALIZER };

static uint64_t probe_us(clockid_t id) {
    struct timespec t = { 0 };
    clock_gettime(id, &t);
    return (uint64_t)t.tv_sec * 1000000u + (uint64_t)t.tv_nsec / 1000u;
}

// Milliseconds since Android forked this process. The kernel counts in steps of 10 ms.
static uint64_t probe_age_ms(void) {
    char text[1024];
    FILE *file = fopen("/proc/self/stat", "r");
    if (!file) return 0;
    size_t len = fread(text, 1, sizeof(text) - 1, file);
    fclose(file);
    text[len] = 0;
    const char *at = strrchr(text, ')');
    if (!at) return 0;
    at++;
    for (int field = 3; field < 22 && at; field++) at = strchr(at + 1, ' ');
    if (!at) return 0;
    uint64_t begun = strtoull(at, NULL, 10) * 1000u / (uint64_t)sysconf(_SC_CLK_TCK);
    uint64_t now = probe_us(CLOCK_BOOTTIME) / 1000u;
    return now > begun ? now - begun : 0;
}

// Microseconds that this thread was ready and did not get a processor, plus 1. 0 when the kernel does not say.
static uint64_t probe_queued(void) {
    static __thread int file = -1;
    char text[96];
    if (file == -1) {
        file = open("/proc/thread-self/schedstat", O_RDONLY | O_CLOEXEC);
        if (file < 0) file = -2;
    }
    ssize_t len = file >= 0 ? pread(file, text, sizeof(text) - 1, 0) : 0;
    if (len <= 0) return 0;
    text[len] = 0;
    const char *at = strchr(text, ' ');
    return at ? strtoull(at, NULL, 10) / 1000u + 1u : 0;
}

static uint32_t probe_number(char *out, uint64_t v) {
    char digits[16];
    uint32_t n = 0, len = 0;
    do { digits[n++] = "0123456789abcdefghijklmnopqrstuvwxyz"[v % 36u]; v /= 36u; } while (v && n < sizeof(digits));
    while (n) out[len++] = digits[--n];
    return len;
}

static void *probe_run(void *unused) {
    (void)unused;
    static char line[PROBE_LINE + 128];
    for (;;) {
        sleep(1);
        pthread_mutex_lock(&g_probe.lock);
        uint32_t count = g_probe.count, lost = g_probe.lost, rate = g_probe.rate_mhz;
        uint64_t presents = g_probe.presents, ticks = g_probe.ticks, first = g_probe.first_ms;
        uint64_t now = probe_us(CLOCK_MONOTONIC) - g_probe.base;
        memcpy(g_probe.out, g_probe.records, count * sizeof(ProbeRecord));
        g_probe.count = 0;
        pthread_mutex_unlock(&g_probe.lock);
        uint32_t at = 0;
        do {
            // Only the last line of a second carries its totals, so that they never run ahead of the records.
            uint32_t len = 0;
            while (at < count && len < PROBE_LINE - 100) {
                const ProbeRecord *r = &g_probe.out[at++];
                const uint64_t values[7] = { r->at, r->a, r->b, r->c, r->flags, r->d, r->e };
                const uint32_t count_of = r->kind == 'T' ? 7u : r->kind == 'F' || r->kind == 'S' ? 5u : 2u;
                line[len++] = ' ';
                line[len++] = r->kind;
                for (uint32_t i = 0; i < count_of; i++) {
                    if (i) line[len++] = '.';
                    len += probe_number(line + len, values[i]);
                }
            }
            line[len] = 0;
            __android_log_print(ANDROID_LOG_INFO, "OpenHubMeasure",
                "v1 pid=%d seq=%u last=%d at=%llu presents=%llu ticks=%llu rate=%u lost=%u first=%llu |%s",
                (int)getpid(), g_probe.seq++, at >= count, (unsigned long long)now, (unsigned long long)presents,
                (unsigned long long)ticks, rate, lost, (unsigned long long)first, line);
        } while (at < count);
    }
    return NULL;
}

static void probe_start(void) {
    if (g_probe.started) return;
    g_probe.started = true;
    g_probe.base = probe_us(CLOCK_MONOTONIC) - 10000000u; // Before every event that can still arrive.
    pthread_t thread;
    if (pthread_create(&thread, NULL, probe_run, NULL) == 0) pthread_detach(thread);
}

static void probe_add(ProbeRecord r) {
    if (g_probe.count == PROBE_CAP) g_probe.lost++;
    else g_probe.records[g_probe.count++] = r;
}

static uint64_t probe_rel(uint64_t us) { return us > g_probe.base ? us - g_probe.base : 0; }

// Called by the host when vkQueuePresentKHR took a frame.
static void probe_presented(void) {
    g_probe.done = probe_us(CLOCK_MONOTONIC);
    g_probe.done_cpu = probe_us(CLOCK_THREAD_CPUTIME_ID);
    g_probe.queued_done = probe_queued();
}

// Called before Blood is asked for a frame. `main_us` is how long after the vsync the frame began on its
// thread: the main thread before D-145 and the render thread since.
static void probe_begin(int32_t main_us) {
    g_probe.main = main_us > 0 ? (uint64_t)main_us : 0;
    g_probe.queued = probe_queued();
    g_probe.begun_cpu = probe_us(CLOCK_THREAD_CPUTIME_ID);
}

// Called when Blood has the whole frame ready and gives it to the host. From here on it is Vulkan.
static void probe_handed_over(void) {
    g_probe.blood = probe_us(CLOCK_MONOTONIC);
    g_probe.blood_cpu = probe_us(CLOCK_THREAD_CPUTIME_ID) - g_probe.begun_cpu;
    probe_waits[0] = probe_waits[1] = 0;
}

enum { PROBE_SCROLLED = 1, PROBE_TOUCHED = 2, PROBE_WANTS_MORE = 4 };

static void probe_event(uint32_t kind, uint32_t mods, int32_t a, uint64_t ns, uint64_t begun, bool presented,
                        uint64_t wait_ns, uint32_t reply) {
    uint64_t at = probe_rel(ns / 1000u);
    pthread_mutex_lock(&g_probe.lock);
    if (kind == 272u && a > 0) g_probe.rate_mhz = (uint32_t)a;
    if (kind == BLOOD_ANDROID_EV_SCROLL) {
        g_probe.since |= PROBE_SCROLLED;
        g_probe.scrolled += probe_us(CLOCK_MONOTONIC) - begun;
    }
    if (kind == BLOOD_ANDROID_EV_DOWN) {
        g_probe.since |= PROBE_TOUCHED;
        probe_add((ProbeRecord){ .kind = 'D', .at = at, .a = probe_rel(begun) });
    }
    if (kind == BLOOD_ANDROID_EV_UP) probe_add((ProbeRecord){ .kind = 'U', .at = at, .a = probe_rel(begun) });
    if (kind == BLOOD_ANDROID_EV_KEY || (kind == 267u && mods == 5u))
        probe_add((ProbeRecord){ .kind = 'K', .at = at, .a = probe_rel(begun) });
    if (kind == BLOOD_ANDROID_EV_TICK) {
        g_probe.ticks++;
        if (presented) {
            g_probe.presents++;
            uint64_t done = probe_rel(g_probe.done);
            uint32_t flags = g_probe.since | (reply & BLOOD_ANDROID_REQ_WANTS_FRAME ? PROBE_WANTS_MORE : 0u);
            probe_add((ProbeRecord){ .kind = 'F', .at = at, .a = probe_rel(begun) > at ? probe_rel(begun) - at : 0,
                .b = done > at ? done - at : 0, .c = wait_ns / 1000u, .flags = flags });
            uint64_t blood = probe_rel(g_probe.blood), from = probe_rel(begun);
            // The same frame once more: making it, the processor time in that, giving it to Vulkan, and the scrolling before.
            probe_add((ProbeRecord){ .kind = 'S', .at = at, .a = blood > from ? blood - from : 0, .b = g_probe.blood_cpu,
                .c = done > blood ? done - blood : 0, .flags = g_probe.scrolled });
            // And where the waiting went: processor time in Vulkan, the GPU, the display, a processor; the main thread; images.
            uint64_t cpu = g_probe.done_cpu - g_probe.begun_cpu;
            uint64_t queued = g_probe.queued && g_probe.queued_done ? g_probe.queued_done - g_probe.queued + 1u : 0;
            probe_add((ProbeRecord){ .kind = 'T', .at = at, .a = cpu > g_probe.blood_cpu ? cpu - g_probe.blood_cpu : 0,
                .b = probe_waits[0] / 1000u, .c = probe_waits[1] / 1000u, .flags = queued, .d = g_probe.main, .e = probe_images });
            g_probe.since = 0;
            g_probe.scrolled = 0;
        }
    }
    if (presented && !g_probe.first_ms) {
        pthread_mutex_unlock(&g_probe.lock);
        uint64_t age = probe_age_ms();
        pthread_mutex_lock(&g_probe.lock);
        g_probe.first_ms = age;
    }
    pthread_mutex_unlock(&g_probe.lock);
}
// --- End of the probe. ---
'''


def replace(path, old, new):
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        raise SystemExit(f"{path}: expected one place with {old.splitlines()[0]!r}, found {text.count(old)}. "
                         "The code changed; the probe has to be fitted again.")
    path.write_text(text.replace(old, new), encoding="utf-8")


def vulkan(path):
    """Tells the waits of blood_vk_present apart: 0 for the GPU, 1 for an image that the display let go of."""
    replace(path, "static void vk_add_wait_ns(BloodAndroidRenderer *r, uint64_t start_ns) {",
            "extern uint64_t probe_waits[2];\nextern uint32_t probe_images;\n"
            "uint64_t probe_waits[2];\nuint32_t probe_images;\n"
            "static void probe_waited(uint32_t on, uint64_t start_ns) { probe_waits[on] += vk_now_ns() - start_ns; }\n\n"
            "static void vk_add_wait_ns(BloodAndroidRenderer *r, uint64_t start_ns) {")
    replace(path, "    r->image_count = n;\n", "    r->image_count = n;\n    probe_images = n;\n")
    wait = "r->vk.WaitForFences(r->device, 1u, &%s, VK_TRUE, UINT64_MAX);\n%svk_add_wait_ns(r, w0);\n"
    image = "BLOOD_VK_ACQUIRE_TIMEOUT_NS, f->image_available, f->acquire_fence, &img_idx);\n    vk_add_wait_ns(r, w0);\n"
    for on, old in ((0, wait % ("f->in_flight", " " * 4)), (0, wait % ("r->images_in_flight[img_idx]", " " * 8)),
                    (1, wait % ("f->acquire_fence", " " * 8)), (1, image)):
        replace(path, old, f"{old}    probe_waited({on}u, w0);\n")


def patch(tree, case):
    host = tree / HOST
    native, view = host / "native_activity.c", host / "view_jni.inc"
    replace(native, "    if (us > 0uLL && !offscreen) s->view_presented = true;",
            "    if (us > 0uLL && !offscreen) { s->view_presented = true; probe_presented(); }")
    replace(native, "    us = r_ops.present(\n", "    if (!offscreen) probe_handed_over();\n    us = r_ops.present(\n")
    # Behind the last include, so that the types of the host are known and every user comes later.
    text = native.read_text(encoding="utf-8")
    first = re.search(r"^struct BloodAndroidHost \{|^typedef struct BloodAndroidHost \{", text, re.M)
    if not first:
        raise SystemExit(f"{native}: the host structure was not found")
    native.write_text(text[:first.start()] + PROBE.lstrip("\n") + "\n" + text[first.start():], encoding="utf-8")
    replace(view, "        flags = blood_android_event(s->handle, kind, mods, a, b, time_ns, reduced,\n"
                  "                                    (const uint8_t *)bytes, len);",
            "        uint64_t probe_begun = probe_us(CLOCK_MONOTONIC);\n"
            "        probe_begin(kind == BLOOD_ANDROID_EV_TICK ? b : 0);\n"
            "        if (kind == BLOOD_ANDROID_EV_TICK) b = 0;\n"
            "        flags = blood_android_event(s->handle, kind, mods, a, b, time_ns, reduced,\n"
            "                                    (const uint8_t *)bytes, len);\n"
            "        {\n"
            "            bool shown = kind == BLOOD_ANDROID_EV_TICK && s->view_presented;\n"
            "            g_probe.wait = shown ? blood_android_vulkan_take_wait_ns(s->renderer) : 0;\n"
            "            probe_event(kind, mods, a, (uint64_t)time_ns, probe_begun, shown, g_probe.wait, flags);\n"
            "        }")
    # The wait can be taken once; the view still gets it for its performance hint.
    replace(view, "    uint64_t wait_ns = blood_android_vulkan_take_wait_ns(s->renderer);\n",
            "    uint64_t wait_ns = g_probe.wait;\n")
    replace(view, "    s->ui_thread = pthread_self();\n", "    s->ui_thread = pthread_self();\n    probe_start();\n")
    vulkan(host / "vulkan_android.c")
    replace(tree / VIEW, "return event(token, TICK, 0, 0, 0, ns,",
            "return event(token, TICK, 0, 0, (int)Math.max(0L, Math.min(1_000_000L, (inFlightStartNs - ns) / 1_000L)), ns,")
    replace(tree / "core/adapter/registry.blood", '    name = "needs_you" // demo only',
            f'    name = "{case}" // demo only')
    widget.patch(tree, replace)


def pin(tree):
    """The sum over the patched and probed Blood of the copy, written into the pins of the copy. Its list of patches goes:
    they are in that tree already."""
    pins = tree / "tools/toolchain.toml"
    text, count = re.subn(r'^tree_sha256 = "[0-9a-f]{64}"$', f'tree_sha256 = "{vendor.tree_sha256(tree / vendor.TREE)}"',
                          vendor.without_patches(pins.read_text(encoding="utf-8")), flags=re.M)
    if count != 1:
        raise SystemExit(f"{pins}: tree_sha256 was not found")
    pins.write_text(text, encoding="utf-8")


def self_test():
    """The probe still fits the pinned host. A new Blood that moved these places is found here and not at the phone."""
    import tempfile
    root = Path(__file__).resolve().parents[2]
    with tempfile.TemporaryDirectory() as folder:
        tree = Path(folder)
        vendor.stage(root, tree / vendor.TREE)
        for name in ("core/adapter/registry.blood", "tools/toolchain.toml", *widget.FILES):
            (tree / name).parent.mkdir(parents=True, exist_ok=True)
            (tree / name).write_bytes((root / name).read_bytes())
        patch(tree, "calm")
        pin(tree)
        if (tree / "tools/toolchain.toml").read_bytes() == (root / "tools/toolchain.toml").read_bytes():
            raise SystemExit("self-test failed: the pin of the copy was not written again")
        if problems := vendor.check(tree):
            raise SystemExit(f"self-test failed: tools/build would refuse the copy: {problems}")
    for name in (HOST + "native_activity.c", HOST + "view_jni.inc", HOST + "vulkan_android.c", VIEW):
        if re.search(TAG + "|probe_", (root / name).read_text(encoding="utf-8")):
            raise SystemExit(f"self-test failed: the probe is in the repository: {name}")
    for path in [root / widget.MANIFEST, *(root / widget.SOURCE).rglob("*.java")]:
        if re.search(r"\bMeasure(Activity)?\b", path.read_text(encoding="utf-8")):
            raise SystemExit(f"self-test failed: the widget probe is in the repository: {path}")
    limit = re.search(r"PROBE_LINE = (\d+)", PROBE)
    if not limit or int(limit.group(1)) > 700:
        raise SystemExit("self-test failed: a frame-probe line can exceed logcat's 1024-byte message limit")
    wanted = {"send": measure.SEND, "done": (*measure.DONE, "laps"), "end": measure.END}
    written = {kind: tuple(re.findall(r'[" ](\w+)=', text)) for source in (widget.MEASURE, widget.TRIGGER)
               for kind, text in re.findall(r'"w1 (\w+)(.*?)\);\n', source, re.S)}
    if written != wanted or widget.TAG != measure.WIDGET_TAG:
        raise SystemExit(f"self-test failed: the widget probe writes other fields than _measure.py reads: {written}")
    print("tools/measure: the probes fit the pinned host and the widget")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        sys.exit(0)
    if len(sys.argv) != 3:
        raise SystemExit("usage: _probe.py TREE CASE")
    target = Path(sys.argv[1]).resolve()
    if (target / ".git").exists():
        raise SystemExit("this is a repository, not a copy")
    patch(target, sys.argv[2])
    pin(target)
