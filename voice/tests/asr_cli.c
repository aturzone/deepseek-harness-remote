/*
 * Host test harness for the vendored tinyasr C API.
 *
 * usage: asr_cli model.tzf silero_vad.onnx lang mode(file|live) beam threads pcm.f32...
 * PCM files hold mono 16 kHz float32 samples in host byte order.
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "tinyasr.h"

static double now(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return t.tv_sec + t.tv_nsec * 1e-9;
}

static long status_kb(const char *name) {
    FILE *file = fopen("/proc/self/status", "r");
    char line[256];
    long value = -1;
    if (file == NULL) return value;
    while (fgets(line, sizeof line, file)) {
        if (sscanf(line, name, &value) == 1) break;
    }
    fclose(file);
    return value;
}

static long rss_kb(void) { return status_kb("VmRSS: %ld"); }
static long hwm_kb(void) { return status_kb("VmHWM: %ld"); }

int main(int argc, char **argv) {
    if (argc < 8) {
        fprintf(stderr, "usage: %s model.tzf vad.onnx lang file|live beam threads pcm.f32...\n", argv[0]);
        return 2;
    }
    char err[512] = {0};
    long rss0 = rss_kb();
    double t = now();
    tinyasr_models *m = tinyasr_load_file(argv[1], argv[2], err, sizeof err);
    if (!m) {
        printf("LOAD FAILED: %s\n", err);
        return 1;
    }
    printf("version=%u load_file=%.0fms rss %ld -> %ld KiB (peak %ld) chunk_ms=%u langs=",
           tinyasr_version(), (now() - t) * 1e3, rss0, rss_kb(), hwm_kb(), tinyasr_chunk_ms(m));
    for (uint32_t i = 0; i < tinyasr_lang_count(m); i++) printf("%s ", tinyasr_lang(m, i));
    printf("\n");
    const char *lang = argv[3];
    int live = strcmp(argv[4], "live") == 0;
    uint32_t beam = (uint32_t)atoi(argv[5]);
    int threads = atoi(argv[6]);
    if (threads > 1) tinyasr_set_threads(m, (uint32_t)threads);
    for (int k = 7; k < argc; k++) {
        FILE *f = fopen(argv[k], "rb");
        if (!f) {
            printf("cannot open %s\n", argv[k]);
            continue;
        }
        fseek(f, 0, SEEK_END);
        long n = ftell(f) / 4;
        fseek(f, 0, SEEK_SET);
        float *pcm = malloc((size_t)n * 4);
        if (pcm == NULL) {
            fclose(f);
            tinyasr_free(m);
            return 3;
        }
        if (fread(pcm, 4, (size_t)n, f) != (size_t)n) {
            fclose(f);
            free(pcm);
            tinyasr_free(m);
            return 3;
        }
        fclose(f);
        double sec = n / 16000.0;
        t = now();
        if (!live) {
            tinyasr_file *tf = tinyasr_file_new(m, lang, beam, err, sizeof err);
            if (!tf) {
                printf("file_new failed: %s\n", err);
                free(pcm);
                continue;
            }
            printf("[%s] FILE lang=%s beam=%u threads=%d:", argv[k], tinyasr_file_lang(tf), beam, threads);
            for (long off = 0; off < n; off += 80000) {
                long c = n - off < 80000 ? n - off : 80000;
                tinyasr_file_push(tf, pcm + off, (size_t)c);
                for (const char *r; (r = tinyasr_file_next(tf));) printf("\n   %s", r);
            }
            tinyasr_file_finish(tf);
            for (const char *r; (r = tinyasr_file_next(tf));) printf("\n   %s", r);
            tinyasr_file_free(tf);
        } else {
            tinyasr_session *s = tinyasr_session_new(m, lang, now, beam, 0, err, sizeof err);
            if (!s) {
                printf("session_new failed: %s\n", err);
                free(pcm);
                continue;
            }
            printf("[%s] LIVE lang=%s beam=%u threads=%d:", argv[k], tinyasr_session_lang(s), beam, threads);
            double worst = 0;
            int shown = 0;
            for (long off = 0; off < n; off += 640) {
                long c = n - off < 640 ? n - off : 640;
                double a = now();
                const char *r = tinyasr_session_push(s, pcm + off, (size_t)c);
                double d = now() - a;
                if (d > worst) worst = d;
                if (r && strlen(r) > 2 && shown < 3) {
                    printf("\n   @%.2fs %.300s", (off + c) / 16000.0, r);
                    shown++;
                }
            }
            double a = now();
            printf("\n   finish: %s", tinyasr_session_finish(s));
            printf("\n   worst push %.0fms, finish %.0fms", worst * 1e3, (now() - a) * 1e3);
            tinyasr_session_free(s);
        }
        double d = now() - t;
        printf("\n   audio %.2fs in %.0fms => %.1fx realtime, rss %ld KiB (peak %ld)\n",
               sec, d * 1e3, sec / d, rss_kb(), hwm_kb());
        free(pcm);
    }
    tinyasr_free(m);
    return 0;
}
