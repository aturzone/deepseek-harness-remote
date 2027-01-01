package sim;

import android.view.MotionEvent;

/**
 * A drag with one touch MOVE per display refresh and real thread wake costs (1 ms main, 0.5 ms render), as the
 * phone's touch stream and scheduling hit the view. At 60 Hz the moves land at the vsync boundary; at 120 Hz 0.5 ms
 * after it. The first patch 8 delivered only every second refresh (the phone's 2.0-period gaps during every drag):
 * its deferred main-thread flush swallowed moves that arrived after the vsync, then the next vsync, armed only by
 * activeInput, was dropped with pending=false. The fixed view delivers every refresh like the old main-thread view
 * and stops when the finger lifts. Pass the rate (60 or 120); default 60.
 */
public final class Drag {
    public static void main(String[] args) throws Exception {
        int hz = args.length > 0 ? Integer.parseInt(args[0]) : 60;
        long period = 1_000_000_000L / hz;
        Sim.period = period;
        Sim.wake = loop -> loop == Sim.MAIN ? 1_000_000L : loop == Sim.WORK ? 500_000L : 0L;
        Fling.open();
        int first = App.FRAMES.size();
        long start = Sim.now() + 3_000_000L;
        Fling.finger(start, MotionEvent.ACTION_DOWN, 768);
        long up = start + 120_000_000L;
        // One MOVE per refresh: at the vsync boundary at 60 Hz, just after it at 120 Hz.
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
        System.out.println("drag " + hz + " Hz: moves " + moves + " frames " + dragFrames + " p5 "
                + java.util.Arrays.toString(p) + " gaps " + trace + " idleFrames " + idleFrames
                + " problems " + App.problems);
        if (App.problems != 0 || p[0] != 0 || p[1] != 0 || missedGaps != 0 || dragFrames < 5 || idleFrames != 0) System.exit(1);
    }
}
