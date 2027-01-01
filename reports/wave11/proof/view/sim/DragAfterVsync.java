package sim;

import android.view.MotionEvent;

/**
 * The 60/120 Hz drag when one move reaches main just after the render-thread vsync. The previous frame
 * handled a drag move, so the render thread has already armed the next vsync; when the move is not on
 * main yet the old fix dropped that refresh and drew the move one refresh later. The view must wait for
 * that just-after-vsync move on main and draw it at the current vsync, keeping every refresh like the
 * old view did on the phone. Then it must stay idle after the finger lifts.
 */
public final class DragAfterVsync {
    public static void main(String[] args) throws Exception {
        int hz = args.length > 0 ? Integer.parseInt(args[0]) : 60;
        long period = 1_000_000_000L / hz;
        Sim.period = period;
        Sim.wake = loop -> loop == Sim.MAIN ? 1_000_000L : loop == Sim.WORK ? 500_000L : 0L;
        App.scrollWants = false;
        Fling.open();
        int first = App.FRAMES.size();
        long start = Sim.now() + 3_000_000L;
        Fling.finger(start, MotionEvent.ACTION_DOWN, 768);
        long up = start + 120_000_000L;
        long v0 = Sim.vsyncAt(start) + period;
        int moves = 0;
        for (int i = 0;; i++) {
            long v = v0 + i * period;
            // Moves just before the earlier vsyncs; the third is on main just after its vsync callback.
            long t = i == 2 ? v + 600_000L : v - 700_000L;
            if (t >= up) break;
            Fling.finger(t, MotionEvent.ACTION_MOVE, 900 + i * 25);
            moves++;
            if (v > up + period) break;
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
                trace.append(0);
            }
        }
        System.out.println("dragAfterVsync " + hz + " Hz: moves " + moves + " frames " + dragFrames
                + " p5 " + java.util.Arrays.toString(p) + " gaps " + trace + " idleFrames " + idleFrames
                + " page " + App.page + " problems " + App.problems);
        if (App.problems != 0 || p[0] != 0 || p[1] != 0 || missedGaps != 0 || dragFrames < 5
                || idleFrames != 0) System.exit(1);
    }
}
