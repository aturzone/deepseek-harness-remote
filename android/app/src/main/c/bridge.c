#include "bridge.h"

#include <jni.h>
#include <time.h>

static JavaVM *machine;
static jclass bridge_class;
static jmethodID receive_method;

static JNIEnv *current_env(JavaVM *vm) {
    void *env = NULL;
    if (vm == NULL || (*vm)->GetEnv(vm, &env, JNI_VERSION_1_6) != JNI_OK) return NULL;
    return (JNIEnv *)env;
}

bool openhub_bridge_init(uint64_t java_vm) {
    JavaVM *vm = (JavaVM *)(uintptr_t)java_vm;
    JNIEnv *env = current_env(vm);
    if (env == NULL) return false;
    // A pending exception from a failed lookup is left for System.loadLibrary to throw.
    jclass found = (*env)->FindClass(env, "ir/aturzone/openhub/bridge/Bridge");
    if (found == NULL) return false;
    receive_method = (*env)->GetStaticMethodID(env, found, "receive", "([B)V");
    if (receive_method == NULL) return false;
    bridge_class = (jclass)(*env)->NewGlobalRef(env, found);
    (*env)->DeleteLocalRef(env, found);
    if (bridge_class == NULL) return false;
    machine = vm;
    return true;
}

bool openhub_bridge_send(const uint8_t *frame, size_t len) {
    if (frame == NULL || len < OPENHUB_FRAME_HEADER || len > OPENHUB_FRAME_MAX) return false;
    JNIEnv *env = current_env(machine);
    if (env == NULL) return false;
    jbyteArray copy = (*env)->NewByteArray(env, (jsize)len);
    if (copy != NULL) {
        (*env)->SetByteArrayRegion(env, copy, 0, (jsize)len, (const jbyte *)frame);
        (*env)->CallStaticVoidMethod(env, bridge_class, receive_method, copy);
    }
    // The text of an exception could hold frame content, so it is dropped and never logged.
    bool threw = (*env)->ExceptionCheck(env);
    if (threw) (*env)->ExceptionClear(env);
    if (copy != NULL) (*env)->DeleteLocalRef(env, copy);
    return copy != NULL && !threw;
}

int64_t openhub_clock_wall_ms(void) {
    struct timespec now = {0, 0};
    if (clock_gettime(CLOCK_REALTIME, &now) != 0) return 0;
    return (int64_t)now.tv_sec * 1000 + now.tv_nsec / 1000000;
}
