#include "bridge.h"

#include <jni.h>
#include <time.h>

// Exports of core/. The Blood of a widget, which has no view and no window.
uint64_t openhub_widget_open(void);
bool openhub_widget_accept(uint64_t handle, const uint8_t *frame, uint64_t len);
bool openhub_widget_close(uint64_t handle);
// Of the Blood runtime. It tells about the calling thread only.
extern int32_t blood_last_trap_code(void);

// A Java class with a static receive([B)V.
typedef struct {
    jclass class;
    jmethodID receive;
} Receiver;

static JavaVM *machine;
static Receiver bridge;
static Receiver headless;
// Set for good after a trap of the headless Blood. Only one thread at a time is in the calls below (Headless.java).
static bool headless_broken;

static JNIEnv *current_env(JavaVM *vm) {
    void *env = NULL;
    if (vm == NULL || (*vm)->GetEnv(vm, &env, JNI_VERSION_1_6) != JNI_OK) return NULL;
    return (JNIEnv *)env;
}

static bool find_receiver(JNIEnv *env, const char *name, Receiver *out) {
    // A pending exception from a failed lookup is left for System.loadLibrary to throw.
    jclass found = (*env)->FindClass(env, name);
    if (found == NULL) return false;
    out->receive = (*env)->GetStaticMethodID(env, found, "receive", "([B)V");
    if (out->receive != NULL) out->class = (jclass)(*env)->NewGlobalRef(env, found);
    (*env)->DeleteLocalRef(env, found);
    return out->class != NULL;
}

// A trap in a view ends the app (BloodView). One in a widget only ends the widgets of this process. Its message
// could hold content, so it is not logged.
static bool headless_works(void) {
    if (blood_last_trap_code() != 0) headless_broken = true;
    return !headless_broken;
}

static jlong headless_open(JNIEnv *env, jclass class) {
    (void)env;
    (void)class;
    if (headless_broken) return 0;
    uint64_t handle = openhub_widget_open();
    return headless_works() ? (jlong)handle : 0;
}

static jboolean headless_accept(JNIEnv *env, jclass class, jlong handle, jbyteArray frame) {
    (void)class;
    if (headless_broken || handle == 0 || frame == NULL) return JNI_FALSE;
    jsize len = (*env)->GetArrayLength(env, frame);
    if (len < (jsize)OPENHUB_FRAME_HEADER || len > (jsize)OPENHUB_FRAME_MAX) return JNI_FALSE;
    jbyte *bytes = (*env)->GetByteArrayElements(env, frame, NULL);
    if (bytes == NULL) return JNI_FALSE;
    bool taken = openhub_widget_accept((uint64_t)handle, (const uint8_t *)bytes, (uint64_t)len);
    bool works = headless_works();
    (*env)->ReleaseByteArrayElements(env, frame, bytes, JNI_ABORT);
    return taken && works ? JNI_TRUE : JNI_FALSE;
}

static void headless_close(JNIEnv *env, jclass class, jlong handle) {
    (void)env;
    (void)class;
    if (headless_broken || handle == 0) return;
    (void)openhub_widget_close((uint64_t)handle);
    (void)headless_works();
}

// Registered by hand, because the library exports no Java_ names.
static const JNINativeMethod headless_methods[] = {
    {"open", "()J", (void *)headless_open},
    {"accept", "(J[B)Z", (void *)headless_accept},
    {"close", "(J)V", (void *)headless_close},
};

bool openhub_bridge_init(uint64_t java_vm) {
    JavaVM *vm = (JavaVM *)(uintptr_t)java_vm;
    JNIEnv *env = current_env(vm);
    if (env == NULL) return false;
    if (!find_receiver(env, "ir/aturzone/openhub/bridge/Bridge", &bridge)) return false;
    if (!find_receiver(env, "ir/aturzone/openhub/bridge/Headless", &headless)) return false;
    jint count = (jint)(sizeof headless_methods / sizeof headless_methods[0]);
    if ((*env)->RegisterNatives(env, headless.class, headless_methods, count) != JNI_OK) return false;
    machine = vm;
    return true;
}

static bool send_to(const Receiver *to, const uint8_t *frame, size_t len) {
    if (frame == NULL || len < OPENHUB_FRAME_HEADER || len > OPENHUB_FRAME_MAX) return false;
    JNIEnv *env = current_env(machine);
    if (env == NULL) return false;
    jbyteArray copy = (*env)->NewByteArray(env, (jsize)len);
    if (copy != NULL) {
        (*env)->SetByteArrayRegion(env, copy, 0, (jsize)len, (const jbyte *)frame);
        (*env)->CallStaticVoidMethod(env, to->class, to->receive, copy);
    }
    // The text of an exception could hold frame content, so it is dropped and never logged.
    bool threw = (*env)->ExceptionCheck(env);
    if (threw) (*env)->ExceptionClear(env);
    if (copy != NULL) (*env)->DeleteLocalRef(env, copy);
    return copy != NULL && !threw;
}

bool openhub_bridge_send(const uint8_t *frame, size_t len) {
    return send_to(&bridge, frame, len);
}

bool openhub_bridge_send_headless(const uint8_t *frame, size_t len) {
    return send_to(&headless, frame, len);
}

int64_t openhub_clock_wall_ms(void) {
    struct timespec now = {0, 0};
    if (clock_gettime(CLOCK_REALTIME, &now) != 0) return 0;
    return (int64_t)now.tv_sec * 1000 + now.tv_nsec / 1000000;
}
