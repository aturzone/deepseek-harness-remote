// Calls from Blood to the static methods of ir.aturzone.dshremote.NativeBridge. BloodView calls Blood
// on its own Java thread; a native thread is attached for the length of one call.
#include <android/log.h>
#include <jni.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

static JavaVM *vm;
static jclass bridge;
static jmethodID request_method;
static jmethodID read_method;

static JNIEnv *enter(bool *attached) {
    JNIEnv *env = NULL;
    *attached = false;
    if (vm == NULL || bridge == NULL) return NULL;
    jint state = (*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6);
    if (state == JNI_OK) return env;
    if (state != JNI_EDETACHED || (*vm)->AttachCurrentThread(vm, &env, NULL) != JNI_OK) return NULL;
    *attached = true;
    return env;
}

static void leave(JNIEnv *env, bool attached) {
    if ((*env)->ExceptionCheck(env)) {
        // The exception text could hold an address or a login link, so it is not logged.
        (*env)->ExceptionClear(env);
        __android_log_write(ANDROID_LOG_ERROR, "DshRemote", "NativeBridge call failed");
    }
    if (attached) (*vm)->DetachCurrentThread(vm);
}

static jbyteArray copy_in(JNIEnv *env, const uint8_t *data, size_t len) {
    if (len > INT32_MAX) return NULL;
    jbyteArray array = (*env)->NewByteArray(env, (jsize)len);
    if (array != NULL && len > 0) (*env)->SetByteArrayRegion(env, array, 0, (jsize)len, (const jbyte *)data);
    return array;
}

// Must run in JNI_OnLoad, where FindClass uses the app's class loader.
bool dsh_bridge_init(uint64_t java_vm) {
    JavaVM *machine = (JavaVM *)(uintptr_t)java_vm;
    JNIEnv *env = NULL;
    if (machine == NULL || (*machine)->GetEnv(machine, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return false;
    jclass found = (*env)->FindClass(env, "ir/aturzone/dshremote/NativeBridge");
    if (found == NULL) return false;
    request_method = (*env)->GetStaticMethodID(env, found, "request", "(IJ[B[B)V");
    if (request_method == NULL) return false;
    read_method = (*env)->GetStaticMethodID(env, found, "read", "(I)[B");
    if (read_method == NULL) return false;
    bridge = (*env)->NewGlobalRef(env, found);
    (*env)->DeleteLocalRef(env, found);
    vm = machine;
    return bridge != NULL;
}

void dsh_request(uint32_t op, uint64_t id, const uint8_t *a, size_t a_len, const uint8_t *b, size_t b_len) {
    bool attached;
    JNIEnv *env = enter(&attached);
    if (env == NULL) return;
    jbyteArray first = copy_in(env, a, a_len);
    jbyteArray second = first == NULL ? NULL : copy_in(env, b, b_len);
    if (second != NULL) {
        (*env)->CallStaticVoidMethod(env, bridge, request_method, (jint)op, (jlong)id, first, second);
    }
    leave(env, attached);
    if (!attached) {
        (*env)->DeleteLocalRef(env, first);
        (*env)->DeleteLocalRef(env, second);
    }
}

// Copy the value of `key` when it fits into `out[0..cap]`. Returns its length, or 0 when there is none.
uint64_t dsh_read(uint32_t key, uint8_t *out, size_t cap) {
    bool attached;
    JNIEnv *env = enter(&attached);
    if (env == NULL) return 0;
    uint64_t len = 0;
    jbyteArray value = (jbyteArray)(*env)->CallStaticObjectMethod(env, bridge, read_method, (jint)key);
    if (value != NULL && !(*env)->ExceptionCheck(env)) {
        len = (uint64_t)(*env)->GetArrayLength(env, value);
        if (len > 0 && len <= cap) (*env)->GetByteArrayRegion(env, value, 0, (jsize)len, (jbyte *)out);
    }
    leave(env, attached);
    if (!attached) (*env)->DeleteLocalRef(env, value);
    return len;
}
