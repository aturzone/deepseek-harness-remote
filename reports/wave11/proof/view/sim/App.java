package sim;

import java.util.*;

/**
 * Stands for Blood, Vulkan and the display behind BloodView: a page that scrolls. It writes down what it was asked, and
 * what each refresh of the display showed.
 */
public final class App {
    static final int TICK = 1, DOWN = 4, UP = 5, SCROLL = 6;
    static final int FRAME = 1, STOP = 64;
    public static final class Frame {
        public long ns, begun, done, wait, shown; public int page; public boolean touched; public long thread;
        @Override public String toString() { return "frame for " + ms(ns) + " begun " + ms(begun) + " done " + ms(done) + " page " + page; }
    }
    static String ms(long ns) { return String.format("%.2f", (ns - Sim.phase) / 1e6); }
    public static final List<Frame> FRAMES = new ArrayList<>();
    public static final List<String> LOG = new ArrayList<>();
    public static int opened, closed, ticks, page, drawn = Integer.MIN_VALUE, images = 4, flags;
    public static boolean wants, touched, scrolled, editing;
    public static long rateHint = -1L, wait = -1L, wakeNs = -1L, lastTick;
    /** What the frame with this number costs: making it, and giving it to Vulkan; and a scroll event. */
    public static java.util.function.IntToLongFunction blood = i -> 1_300_000L, host = i -> 500_000L, scroll = i -> 150_000L;
    /** From the hand-over until the display can take it, and then until the next refresh. */
    public static long compose = 9_000_000L;
    public static int problems;
    public static boolean scrollWants = true, downWants = true, upWants = true;

    static void wrong(String what) { problems++; System.err.println("WRONG at " + ms(Sim.now()) + ": " + what); }

    static int event(long token, int kind, int mods, int a, int b, long ns, boolean[] live) {
        if (Sim.here != Sim.WORK) wrong("event " + kind + " off the render thread");
        if (closed >= opened) wrong("event " + kind + " after close");
        if (kind == SCROLL) {
            Sim.spend(scroll.applyAsLong(FRAMES.size()));
            page += b;
            scrolled = true;
            LOG.add("scroll " + (mods >> 16 & 7) + "/" + (mods >> 19 & 7) + " " + b);
            return scrollWants ? FRAME : 0;
        }
        if (kind == DOWN) { touched = true; LOG.add("down"); return downWants ? FRAME : 0; }
        if (kind == UP) { LOG.add("up"); return upWants ? FRAME : 0; }
        if (kind != TICK) { LOG.add("event " + kind); return kind == 268 || kind == 257 || kind == 265 ? FRAME : 0; }
        ticks++;
        if (ns < lastTick) wrong("a tick went back by " + (lastTick - ns));
        lastTick = ns;
        LOG.add("tick " + ms(ns));
        wait = -1L;
        long begun = Sim.now();
        if (!live[0] || page == drawn && !wants) return wants ? FRAME : 0;
        Frame f = new Frame();
        int i = FRAMES.size();
        f.ns = ns; f.begun = begun; f.page = page; f.touched = touched; f.thread = 2;
        Sim.spend(blood.applyAsLong(i));
        // A swapchain in FIFO: the image is free again when the display has moved on to the frame behind the one in it.
        long held = i >= images ? FRAMES.get(i - images + 1).shown - Sim.now() : 0L;
        f.wait = Math.max(0L, held);
        Sim.spend(f.wait);
        Sim.spend(host.applyAsLong(i));
        f.done = Sim.now();
        f.shown = Sim.vsyncAt(f.done + compose) + Sim.period;
        if (i > 0) f.shown = Math.max(f.shown, FRAMES.get(i - 1).shown + Sim.period);
        wait = f.wait;
        drawn = page;
        touched = false;
        FRAMES.add(f);
        return flags | (wants ? FRAME : 0);
    }

    static long takeWait() { long w = wait; wait = -1L; return w; }
    static long wake() { return wakeNs; }

    /** P-5 as tools/measure counts it, over the frames from `from`: {late, missed, frames, refreshes of the display without a new one}. */
    public static int[] p5(int from) {
        int late = 0, missed = 0, n = 0, stood = 0;
        for (int i = from; i < FRAMES.size(); i++) {
            Frame f = FRAMES.get(i), before = i > from ? FRAMES.get(i - 1) : null;
            n++;
            if (f.done - f.wait - f.ns > Sim.period) late++;
            if (before != null && !f.touched) {
                missed += Math.max(0, Math.round((double) (f.ns - before.ns) / Sim.period) - 1);
                stood += Math.max(0, Math.round((double) (f.shown - before.shown) / Sim.period) - 1);
            }
        }
        return new int[] { late, missed, n, stood };
    }
}
