package sim;

import android.os.Looper;
import android.view.Choreographer;
import java.util.*;
import java.util.concurrent.CountDownLatch;

/**
 * Two threads in virtual time. Each runs one message after the other; the one that can start first goes next. A message
 * runs as a whole, so what the other thread does at the same time is seen before or after it, never in between.
 */
public final class Sim {
    public static final class Message {
        final Object what; final Runnable run; final long at, order;
        Message(Object what, Runnable run, long at) { this.what = what; this.run = run; this.at = at; order = count++; }
    }
    public static final class Loop {
        final String name; final Looper looper = new Looper();
        final PriorityQueue<Message> queue = new PriorityQueue<>(Comparator.comparingLong((Message m) -> m.at).thenComparingLong(m -> m.order));
        Thread thread = Thread.currentThread();
        Choreographer clock;
        long now; // How far this thread has come.
        long lastFrame;
        Loop(String name) { this.name = name; }
        void post(Runnable r, long at) { queue.add(new Message(r, r, at)); }
        void remove(Object what) { queue.removeIf(m -> m.what == what); }
        boolean nextIsVsync() { return !queue.isEmpty() && queue.peek().what instanceof Choreographer.FrameCallback; }
        /** When its next message starts, if nothing else comes before. */
        long next() {
            if (queue.isEmpty()) return Long.MAX_VALUE;
            long at = queue.peek().at;
            return at > now ? at + wake.applyAsLong(this) : now;
        }
    }
    public static final Loop MAIN = new Loop("main"), WORK = new Loop("BloodView");
    /** What it takes to wake a thread that slept, and to bring it a vsync. */
    public static java.util.function.ToLongFunction<Loop> wake = l -> 0L, vsyncLate = l -> 0L;
    public static long period = 8_333_333L, phase = 1_000_000_000L;
    public static Loop here = MAIN;
    static long count;
    static int quits;

    public static long now() { return here.now; }
    public static void spend(long ns) { if (ns > 0) here.now += ns; }
    static Loop of(Looper l) { return l == MAIN.looper ? MAIN : WORK; }

    /** The newest vsync that is not after `at`. */
    public static long vsyncAt(long at) { return phase + Math.floorDiv(at - phase, period) * period; }

    static void vsync(Loop loop, Choreographer.FrameCallback f) {
        long due = vsyncAt(here.now) + period;
        loop.queue.add(new Message(f, () -> {
            // As Choreographer: a start that is late by a period or more gets the newest vsync.
            long frame = loop.now - due >= period ? vsyncAt(loop.now) : due;
            if (frame <= loop.lastFrame) { vsync(loop, f); return; }
            loop.lastFrame = frame;
            f.doFrame(frame);
        }, due + vsyncLate.applyAsLong(loop)));
    }

    /** One message. False when nothing is left before `until`. */
    static boolean step(long until) {
        long main = MAIN.next(), work = WORK.next();
        Loop loop = work < main ? WORK : MAIN;
        if (Math.min(main, work) > until) return false;
        run(loop);
        return true;
    }

    private static void run(Loop loop) {
        long at = loop.next();
        Message m = loop.queue.poll();
        Loop before = here;
        here = loop;
        loop.now = Math.max(loop.now, at);
        try { m.run.run(); } finally { here = before; }
    }

    public static void until(long ns) {
        while (step(ns)) { }
        MAIN.now = Math.max(MAIN.now, ns);
        WORK.now = Math.max(WORK.now, ns);
    }

    /** As the main thread does for the keyboard: it stands still until the render thread is so far. */
    static boolean await(CountDownLatch latch, long ns) {
        long end = here.now + ns;
        while (latch.getCount() > 0 && WORK.next() <= end) { run(WORK); here.now = Math.max(here.now, Math.min(end, WORK.now)); }
        if (latch.getCount() > 0) here.now = end;
        return latch.getCount() == 0;
    }
}
