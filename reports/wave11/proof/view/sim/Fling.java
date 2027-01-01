package sim;

import android.view.MotionEvent;
import org.bloodlang.ui.BloodView;

/** One fling through the real view, frame by frame. */
public final class Fling {
    public static BloodView view;

    public static BloodView open() throws Exception {
        Class.forName("android.os.Build$VERSION").getField("SDK_INT").setInt(null, 30);
        Sim.MAIN.now = Sim.WORK.now = Sim.phase;
        view = new BloodView(Hooks.CONTEXT);
        var attach = BloodView.class.getDeclaredMethod("onAttachedToWindow");
        attach.setAccessible(true);
        attach.invoke(view);
        view.onVisibilityAggregated(true);
        Hooks.surfaces.surfaceCreated(null);
        Hooks.surfaces.surfaceChanged(new Holder(), 0, 1080, 2400);
        Sim.until(Sim.phase + 200_000_000L);
        return view;
    }

    public static final class Holder implements android.view.SurfaceHolder {
        @Override public void addCallback(Callback c) { }
        @Override public void removeCallback(Callback c) { }
        @Override public boolean isCreating() { return false; }
        @Override public void setType(int t) { }
        @Override public void setFixedSize(int w, int h) { }
        @Override public void setSizeFromLayout() { }
        @Override public void setFormat(int f) { }
        @Override public void setKeepScreenOn(boolean on) { }
        @Override public android.graphics.Canvas lockCanvas() { return null; }
        @Override public android.graphics.Canvas lockCanvas(android.graphics.Rect r) { return null; }
        @Override public void unlockCanvasAndPost(android.graphics.Canvas c) { }
        @Override public android.graphics.Rect getSurfaceFrame() { return null; }
        @Override public android.view.Surface getSurface() { return Hooks.SURFACE; }
    }

    static void finger(long at, int action, float y) { Sim.MAIN.post(() -> view.onTouchEvent(Hooks.touch(action, 500, y)), at); }

    /** As tools/measure: 120 ms over 1,008 pixels, then let go. Returns when the finger came up. */
    public static long swipe(long at, boolean down) {
        float from = down ? 768 : 1776, to = down ? 1776 : 768;
        Hooks.speed = (to - from) * 1000 / 120;
        finger(at, MotionEvent.ACTION_DOWN, from);
        long up = at + 120_000_000L;
        for (long t = Sim.vsyncAt(at) + Sim.period; t < up; t += Sim.period) finger(t, MotionEvent.ACTION_MOVE, from + (to - from) * (t - at) / 120_000_000f);
        finger(up, MotionEvent.ACTION_UP, to);
        return up;
    }

    public static void main(String[] args) throws Exception {
        open();
        int first = App.FRAMES.size();
        long start = Sim.now() + 3_000_000L;
        swipe(start, true);
        Sim.until(start + 3_000_000_000L);
        for (int i = first; i < App.FRAMES.size(); i++) if (i < first + 24 || i > App.FRAMES.size() - 6) System.out.println(i - first + " " + App.FRAMES.get(i) + " shown " + App.ms(App.FRAMES.get(i).shown));
        System.out.println(java.util.Arrays.toString(App.p5(first)) + " problems " + App.problems);
    }
}
