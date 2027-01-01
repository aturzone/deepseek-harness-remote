package sim;

import android.view.MotionEvent;

/**
 * The same 60/120 Hz drag, with extra MOVEs arriving on the main thread while the render thread is inside a frame's
 * work (injected from the work-cost hook). This is the "moves during render" timing: they must wait for the next frame,
 * keep input order, and never make the view drop a refresh; after the finger lifts it must stay idle.
 */
public final class DragRender {
    public static void main(String[] args) throws Exception {
        int hz = args.length > 0 ? Integer.parseInt(args[0]) : 60;
        long period = 1_000_000_000L / hz;
        Sim.period = period;
        Sim.wake = loop -> loop == Sim.MAIN ? 1_000_000L : loop == Sim.WORK ? 500_000L : 0L;
        Fling.open();
        int first = App.FRAMES.size();
        long start = Sim.now() + 3_000_000L;
        long up = start + 120_000_000L;
        long[] upRef = {up};
        float[] injectedY = {900f};
        int[] injected = {0};
        App.blood = i -> {
            long now = Sim.now();
            if (now > start && now < upRef[0]) {
                injectedY[0] += 20f;
                long saveMain = Sim.MAIN.now;
                Sim.here = Sim.MAIN;
                Sim.MAIN.now = Math.max(Sim.MAIN.now, now);
                Fling.view.onTouchEvent(Hooks.touch(MotionEvent.ACTION_MOVE, 500, injectedY[0]));
                Sim.here = Sim.WORK;
                Sim.MAIN.now = Math.max(saveMain, Sim.MAIN.now);
                injected[0]++;
            }
            return 1_300_000L;
        };
        Fling.finger(start, MotionEvent.ACTION_DOWN, 768);
        long offset = hz == 60 ? 0L : 500_000L;
        int moves = 0;
        for (long t = Sim.vsyncAt(start) + period + offset; t < up; t += period) {
            Fling.finger(t, MotionEvent.ACTION_MOVE, 768 + moves * 25);
            moves++;
        }
        Fling.finger(up, MotionEvent.ACTION_UP, 1300);
        Sim.until(up + 200_000_000L);
        int dragFrames = App.FRAMES.size() - first;
        int idleFrom = App.FRAMES.size();
        Sim.until(up + 700_000_000L);
        int idleFrames = App.FRAMES.size() - idleFrom;
        int[] p = App.p5(first);
        int missedGaps = 0;
        StringBuilder trace = new StringBuilder();
        for (int i = first; i < App.FRAMES.size(); i++) {
            App.Frame f = App.FRAMES.get(i);
            if (i > first) {
                long gap = Math.round((f.ns - App.FRAMES.get(i - 1).ns) / (double) period);
                if (gap > 1) missedGaps++;
                trace.append(' ').append(gap);
            } else {
                trace.append(Math.round((f.ns - App.FRAMES.get(first).ns) / (double) period));
            }
        }
        System.out.println("dragRender " + hz + " Hz: moves " + moves + " inRender " + injected[0] + " frames "
                + dragFrames + " p5 " + java.util.Arrays.toString(p) + " gaps " + trace + " idleFrames " + idleFrames
                + " page " + App.page + " problems " + App.problems);
        if (App.problems != 0 || p[0] != 0 || p[1] != 0 || missedGaps != 0 || dragFrames < 5 || idleFrames != 0) System.exit(1);
    }
}
