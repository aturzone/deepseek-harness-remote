/*
 * JNI wrapper for TinyASR used by ir.aturzone.dshremote.TinyAsr.
 *
 * Audio crosses as signed 16-bit mono PCM at 16 kHz and is converted to the
 * float samples tinyasr expects in this file. Recognition output crosses as
 * UTF-8 JSON bytes because NewStringUTF expects modified UTF-8. Every native
 * call is owned by one TinyAsr worker thread; the C side holds no global
 * mutable state and writes no log or audio data.
 */
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

#define ARRAY_LEN(a) ((jsize)(sizeof(a) / sizeof((a)[0])))

static void throw_new(JNIEnv *env, const char *class_name, const char *message) {
    if ((*env)->ExceptionCheck(env)) return;
    jclass type = (*env)->FindClass(env, class_name);
    if (type == NULL) return;
    (*env)->ThrowNew(env, type, message != NULL ? message : "tinyasr error");
    (*env)->DeleteLocalRef(env, type);
}

static const char *utf_chars(JNIEnv *env, jstring value, jboolean *is_copy) {
    *is_copy = JNI_FALSE;
    if (value == NULL) {
        throw_new(env, "java/lang/IllegalArgumentException", "null string");
        return NULL;
    }
    const char *chars = (*env)->GetStringUTFChars(env, value, is_copy);
    if (chars == NULL) {
        throw_new(env, "java/lang/OutOfMemoryError", "string conversion failed");
    }
    return chars;
}

static void release_chars(JNIEnv *env, jstring value, const char *chars, jboolean is_copy) {
    if (chars != NULL) (*env)->ReleaseStringUTFChars(env, value, chars);
    (void)is_copy;
}

static jbyteArray json_bytes(JNIEnv *env, const char *json) {
    if (json == NULL) return NULL;
    size_t size = strlen(json);
    if (size > (size_t)INT32_MAX) {
        throw_new(env, "java/lang/IllegalStateException", "tinyasr result too large");
        return NULL;
    }
    jbyteArray out = (*env)->NewByteArray(env, (jsize)size);
    if (out == NULL) return NULL;
    if (size > 0) (*env)->SetByteArrayRegion(env, out, 0, (jsize)size, (const jbyte *)json);
    return out;
}

/*
 * Convert a signed PCM16 range to mono float samples in [-1, 1]. Returns NULL
 * with a pending Java exception on bad arguments or allocation failure; an
 * empty range is reported through *ok as length 0.
 */
static float *pcm16_to_float(JNIEnv *env, jshortArray pcm, jint offset, jint length, jint *ok) {
    *ok = 0;
    if (pcm == NULL) {
        throw_new(env, "java/lang/IllegalArgumentException", "null pcm16 array");
        return NULL;
    }
    jsize total = (*env)->GetArrayLength(env, pcm);
    if (offset < 0 || length < 0 || offset > total || length > total - offset) {
        throw_new(env, "java/lang/IndexOutOfBoundsException", "pcm16 range is outside the array");
        return NULL;
    }
    if (length == 0) {
        *ok = 1;
        return NULL;
    }
    size_t count = (size_t)length;
    if (count > SIZE_MAX / sizeof(float) || count > SIZE_MAX / sizeof(jshort)) {
        throw_new(env, "java/lang/OutOfMemoryError", "pcm16 chunk is too large");
        return NULL;
    }
    jshort *samples = (jshort *)malloc(count * sizeof(jshort));
    if (samples == NULL) {
        throw_new(env, "java/lang/OutOfMemoryError", "pcm16 copy failed");
        return NULL;
    }
    (*env)->GetShortArrayRegion(env, pcm, offset, length, samples);
    if ((*env)->ExceptionCheck(env)) {
        free(samples);
        return NULL;
    }
    float *floats = (float *)malloc(count * sizeof(float));
    if (floats == NULL) {
        free(samples);
        throw_new(env, "java/lang/OutOfMemoryError", "pcm16 conversion failed");
        return NULL;
    }
    for (size_t i = 0; i < count; i++) floats[i] = (float)samples[i] * (1.0f / 32768.0f);
    free(samples);
    *ok = 1;
    return floats;
}

/*
 * Pin the calling thread to the fastest CPU cluster, as recommended by
 * tinyasr.h for Android. Returns the number of pinned big cores, or 0 when
 * the capacities are unavailable or the call is not permitted.
 */
static int pin_to_big_cores(void) {
    int capacity[CPU_SETSIZE];
    int count = 0;
    int maximum = 0;
    int big = 0;
    for (; count < CPU_SETSIZE; count++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", count);
        FILE *file = fopen(path, "r");
        if (file == NULL) break;
        if (fscanf(file, "%d", &capacity[count]) != 1) capacity[count] = 0;
        fclose(file);
        if (capacity[count] > maximum) maximum = capacity[count];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < count; i++) {
        if (maximum > 0 && capacity[i] * 10 >= maximum * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) (void)sched_setaffinity(0, sizeof set, &set);
    return big;
}

JNIEXPORT jint JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeVersion(JNIEnv *env, jclass type) {
    (void)env;
    (void)type;
    return (jint)tinyasr_version();
}

JNIEXPORT jint JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeInit(JNIEnv *env, jclass type) {
    (void)env;
    (void)type;
    return (jint)pin_to_big_cores();
}

JNIEXPORT jlong JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeLoadModel(
        JNIEnv *env, jclass type, jstring asr_path, jstring vad_path, jint threads) {
    (void)type;
    char err[512];
    err[0] = '\0';
    jboolean asr_copy = JNI_FALSE;
    jboolean vad_copy = JNI_FALSE;
    const char *asr = utf_chars(env, asr_path, &asr_copy);
    if (asr == NULL) return 0;
    const char *vad = utf_chars(env, vad_path, &vad_copy);
    if (vad == NULL) {
        release_chars(env, asr_path, asr, asr_copy);
        return 0;
    }
    tinyasr_models *models = tinyasr_load_file(asr, vad, err, sizeof err);
    release_chars(env, asr_path, asr, asr_copy);
    release_chars(env, vad_path, vad, vad_copy);
    if (models == NULL) {
        throw_new(env, "java/io/IOException", err[0] != '\0' ? err : "could not load tinyasr models");
        return 0;
    }
    if (threads > 1) tinyasr_set_threads(models, (uint32_t)threads);
    return (jlong)(intptr_t)models;
}

JNIEXPORT void JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeFreeModel(
        JNIEnv *env, jclass type, jlong handle) {
    (void)env;
    (void)type;
    tinyasr_free((tinyasr_models *)(intptr_t)handle);
}

JNIEXPORT jlong JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeSessionCreate(
        JNIEnv *env, jclass type, jlong models_handle, jstring lang, jint beam, jboolean low_cpu) {
    (void)type;
    char err[512];
    err[0] = '\0';
    jboolean copy = JNI_FALSE;
    const char *language = utf_chars(env, lang, &copy);
    if (language == NULL) return 0;
    uint32_t width = beam > 0 ? (uint32_t)beam : 0u;
    tinyasr_session *session = tinyasr_session_new(
            (const tinyasr_models *)(intptr_t)models_handle, language, NULL, width,
            low_cpu == JNI_TRUE ? 1 : 0, err, sizeof err);
    release_chars(env, lang, language, copy);
    if (session == NULL) {
        throw_new(env, "java/lang/IllegalArgumentException",
                  err[0] != '\0' ? err : "could not start a tinyasr session");
        return 0;
    }
    return (jlong)(intptr_t)session;
}

JNIEXPORT jbyteArray JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeSessionFeedPcm16(
        JNIEnv *env, jclass type, jlong session_handle, jshortArray pcm, jint offset, jint length) {
    (void)type;
    if (session_handle == 0) {
        throw_new(env, "java/lang/IllegalStateException", "tinyasr session is closed");
        return NULL;
    }
    jint ok = 0;
    float *samples = pcm16_to_float(env, pcm, offset, length, &ok);
    if (!ok) return NULL;
    const char *json;
    if (length == 0) {
        static const char empty[] = "[]";
        json = empty;
    } else {
        json = tinyasr_session_push((tinyasr_session *)(intptr_t)session_handle, samples, (size_t)length);
    }
    free(samples);
    return json_bytes(env, json);
}

JNIEXPORT jbyteArray JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeSessionFinish(
        JNIEnv *env, jclass type, jlong session_handle) {
    (void)type;
    if (session_handle == 0) {
        throw_new(env, "java/lang/IllegalStateException", "tinyasr session is closed");
        return NULL;
    }
    return json_bytes(env, tinyasr_session_finish((tinyasr_session *)(intptr_t)session_handle));
}

JNIEXPORT void JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeSessionFree(
        JNIEnv *env, jclass type, jlong session_handle) {
    (void)env;
    (void)type;
    tinyasr_session_free((tinyasr_session *)(intptr_t)session_handle);
}

JNIEXPORT jlong JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeFileCreate(
        JNIEnv *env, jclass type, jlong models_handle, jstring lang, jint beam) {
    (void)type;
    char err[512];
    err[0] = '\0';
    jboolean copy = JNI_FALSE;
    const char *language = utf_chars(env, lang, &copy);
    if (language == NULL) return 0;
    uint32_t width = beam > 0 ? (uint32_t)beam : 0u;
    tinyasr_file *file = tinyasr_file_new(
            (const tinyasr_models *)(intptr_t)models_handle, language, width, err, sizeof err);
    release_chars(env, lang, language, copy);
    if (file == NULL) {
        throw_new(env, "java/lang/IllegalArgumentException",
                  err[0] != '\0' ? err : "could not start a tinyasr file session");
        return 0;
    }
    return (jlong)(intptr_t)file;
}

JNIEXPORT void JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeFilePushPcm16(
        JNIEnv *env, jclass type, jlong file_handle, jshortArray pcm, jint offset, jint length) {
    (void)type;
    if (file_handle == 0) {
        throw_new(env, "java/lang/IllegalStateException", "tinyasr file session is closed");
        return;
    }
    jint ok = 0;
    float *samples = pcm16_to_float(env, pcm, offset, length, &ok);
    if (!ok) return;
    if (length > 0) {
        tinyasr_file_push((tinyasr_file *)(intptr_t)file_handle, samples, (size_t)length);
    }
    free(samples);
}

JNIEXPORT void JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeFileFinish(
        JNIEnv *env, jclass type, jlong file_handle) {
    (void)type;
    if (file_handle == 0) {
        throw_new(env, "java/lang/IllegalStateException", "tinyasr file session is closed");
        return;
    }
    tinyasr_file_finish((tinyasr_file *)(intptr_t)file_handle);
}

JNIEXPORT jbyteArray JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeFileNext(
        JNIEnv *env, jclass type, jlong file_handle) {
    (void)type;
    if (file_handle == 0) {
        throw_new(env, "java/lang/IllegalStateException", "tinyasr file session is closed");
        return NULL;
    }
    return json_bytes(env, tinyasr_file_next((tinyasr_file *)(intptr_t)file_handle));
}

JNIEXPORT void JNICALL Java_ir_aturzone_dshremote_TinyAsr_nativeFileFree(
        JNIEnv *env, jclass type, jlong file_handle) {
    (void)env;
    (void)type;
    tinyasr_file_free((tinyasr_file *)(intptr_t)file_handle);
}
