package sim;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Choreographer;
import android.view.Display;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** What Android and the C host do in the virtual time of Sim. The name says which method each one stands for. */
public final class Hooks {
    public static long nanoTime() { return Sim.now(); }
    public static boolean await(CountDownLatch latch, long time, TimeUnit unit) { return Sim.await(latch, unit.toNanos(time)); }
    public static long SystemClock_uptimeMillis() { return Sim.now() / 1_000_000L; }

    // --- Loops
    private static final Map<Handler, Looper> LOOPS = new IdentityHashMap<>();
    static Looper looper(Sim.Loop loop) { return loop.looper; }
    public static Looper Looper_getMainLooper() { return Sim.MAIN.looper; }
    public static Looper Looper_myLooper() { return Sim.here.looper; }
    public static boolean Looper_isCurrentThread(Looper l) { return Sim.here.looper == l; }
    public static Thread Looper_getThread(Looper l) { return Sim.of(l).thread; }
    public static void HandlerThread_init(HandlerThread t, String name) { Sim.WORK.thread = t; }
    public static Looper HandlerThread_getLooper(HandlerThread t) { return Sim.WORK.looper; }
    public static boolean HandlerThread_quitSafely(HandlerThread t) { Sim.quits++; return true; }
    public static void Handler_init(Handler h, Looper l) { LOOPS.put(h, l); }
    public static Handler Handler_createAsync(Looper l) { return new Handler(l); }
    public static Looper Handler_getLooper(Handler h) { return LOOPS.get(h); }
    public static boolean Handler_post(Handler h, Runnable r) { Sim.of(LOOPS.get(h)).post(r, Sim.now()); return true; }
    public static boolean Handler_postDelayed(Handler h, Runnable r, long ms) { Sim.of(LOOPS.get(h)).post(r, Sim.now() + ms * 1_000_000L); return true; }
    public static boolean Handler_postAtTime(Handler h, Runnable r, long ms) { Sim.of(LOOPS.get(h)).post(r, ms * 1_000_000L); return true; }
    public static void Handler_removeCallbacks(Handler h, Runnable r) { Sim.of(LOOPS.get(h)).remove(r); }
    public static boolean View_post(View v, Runnable r) { Sim.MAIN.post(r, Sim.now()); return true; }
    public static int Process_myTid() { return Sim.here == Sim.MAIN ? 1 : 2; }

    // --- The vsync. Each thread has its own clock, as on Android.
    private static final Map<Choreographer, Sim.Loop> CLOCKS = new IdentityHashMap<>();
    public static Choreographer Choreographer_getInstance() {
        if (Sim.here.clock == null) { Sim.here.clock = new Choreographer(); CLOCKS.put(Sim.here.clock, Sim.here); }
        return Sim.here.clock;
    }
    public static void Choreographer_postFrameCallback(Choreographer c, Choreographer.FrameCallback f) { Sim.vsync(CLOCKS.get(c), f); }
    public static void Choreographer_removeFrameCallback(Choreographer c, Choreographer.FrameCallback f) { CLOCKS.get(c).remove(f); }

    // --- The window
    static final DisplayMetrics METRICS = new DisplayMetrics();
    static final Configuration CONFIG = new Configuration();
    static final Resources RESOURCES = new Resources(null, null, null);
    static final Display DISPLAY = new Display();
    static final Surface SURFACE = new Surface((android.graphics.SurfaceTexture) null);
    static final Context CONTEXT = new Context();
    static SurfaceHolder.Callback surfaces;
    static final android.view.accessibility.AccessibilityManager ACCESS = new android.view.accessibility.AccessibilityManager();
    static final List<android.view.accessibility.AccessibilityManager.AccessibilityStateChangeListener> LISTENERS = new ArrayList<>();
    static boolean reader;
    public static DisplayMetrics Resources_getDisplayMetrics(Resources r) { METRICS.density = 2.75f; return METRICS; }
    public static Configuration Resources_getConfiguration(Resources r) { CONFIG.fontScale = 1f; return CONFIG; }
    public static Resources View_getResources(View v) { return RESOURCES; }
    public static Context View_getContext(View v) { return CONTEXT; }
    public static Context Context_getApplicationContext(Context c) { return CONTEXT; }
    public static <T> T Context_getSystemService(Context c, Class<T> of) {
        if (of == android.view.accessibility.AccessibilityManager.class) return of.cast(ACCESS);
        if (of == android.view.inputmethod.InputMethodManager.class) return of.cast(new android.view.inputmethod.InputMethodManager());
        return null;
    }
    public static boolean AccessibilityManager_isEnabled(android.view.accessibility.AccessibilityManager m) { return reader; }
    public static boolean AccessibilityManager_addAccessibilityStateChangeListener(android.view.accessibility.AccessibilityManager m,
            android.view.accessibility.AccessibilityManager.AccessibilityStateChangeListener l) { LISTENERS.add(l); return true; }
    public static Display View_getDisplay(View v) { return DISPLAY; }
    public static View View_getRootView(View v) { return v; }
    public static float Display_getRefreshRate(Display d) { return (float) (1e9 / Sim.period); }
    public static boolean Surface_isValid(Surface s) { return true; }
    public static SurfaceHolder SurfaceView_getHolder(SurfaceView v) {
        return (SurfaceHolder) java.lang.reflect.Proxy.newProxyInstance(Hooks.class.getClassLoader(), new Class<?>[] { SurfaceHolder.class }, (p, m, a) -> {
            if (m.getName().equals("addCallback")) surfaces = (SurfaceHolder.Callback) a[0];
            return m.getName().equals("getSurface") ? SURFACE : null;
        });
    }
    public static boolean ValueAnimator_areAnimatorsEnabled() { return true; }
    private static final ViewConfiguration TOUCH = new ViewConfiguration();
    public static ViewConfiguration ViewConfiguration_get(Context c) { return TOUCH; }
    public static int ViewConfiguration_getScaledTouchSlop(ViewConfiguration c) { return 22; }
    public static int ViewConfiguration_getScaledMinimumFlingVelocity(ViewConfiguration c) { return 138; }
    public static int ViewConfiguration_getScaledMaximumFlingVelocity(ViewConfiguration c) { return 22000; }
    public static float ViewConfiguration_getScrollFriction() { return 0.015f; }

    // --- The finger
    public record Touch(int action, float x, float y, long ms) { }
    static final Map<MotionEvent, Touch> TOUCHES = new IdentityHashMap<>();
    public static MotionEvent touch(int action, float x, float y) {
        MotionEvent e = new MotionEvent();
        TOUCHES.put(e, new Touch(action, x, y, Sim.now() / 1_000_000L));
        return e;
    }
    public static MotionEvent MotionEvent_obtain(MotionEvent e) { MotionEvent n = new MotionEvent(); TOUCHES.put(n, TOUCHES.get(e)); return n; }
    public static void MotionEvent_recycle(MotionEvent e) { TOUCHES.remove(e); }
    public static int MotionEvent_getActionMasked(MotionEvent e) { return TOUCHES.get(e).action; }
    public static int MotionEvent_getPointerCount(MotionEvent e) { return 1; }
    public static int MotionEvent_getToolType(MotionEvent e, int i) { return MotionEvent.TOOL_TYPE_FINGER; }
    public static float MotionEvent_getX(MotionEvent e) { return TOUCHES.get(e).x; }
    public static float MotionEvent_getY(MotionEvent e) { return TOUCHES.get(e).y; }
    public static long MotionEvent_getEventTime(MotionEvent e) { return TOUCHES.get(e).ms; }
    public static void MotionEvent_addBatch(MotionEvent e, long ms, float x, float y, float p, float s, int meta) {
        TOUCHES.put(e, new Touch(TOUCHES.get(e).action, x, y, ms));
    }
    static float speed;
    public static VelocityTracker VelocityTracker_obtain() { return new VelocityTracker(); }
    public static float VelocityTracker_getYVelocity(VelocityTracker t) { return speed; }

    // --- The C host and the app behind it
    public static long BloodView_open(Context c, byte[] state, boolean encoded, boolean translucent) { App.opened++; return 1L; }
    public static void BloodView_close(long token) { App.closed++; }
    public static boolean BloodView_window(long token, Surface s, int w, int h, float scale) { return s != null; }
    public static int BloodView_event(long token, int kind, int mods, int a, int b, long ns, byte[] text, boolean[] live, boolean reduced) {
        return App.event(token, kind, mods, a, b, ns, live);
    }
    public static long BloodView_lastFrameWaitNs(long token) { return App.takeWait(); }
    public static long BloodView_nextWakeDelayNs(long token) { return App.wake(); }
    public static long BloodView_frameRateHint(long token) { return App.rateHint; }
    public static byte[] BloodView_editorState(long token) { return new byte[0]; }
}
