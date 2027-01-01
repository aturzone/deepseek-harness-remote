package sim;

import android.view.MotionEvent;

/**
 * A 60 Hz drag with a move every millisecond, as a finger on the phone sends them, and thread wake costs of 1 ms on the
 * main thread and 0.5 ms on the render thread. The first patch 8 deferred the frame again and again while new moves
 * arrived, leaving gaps of two or three refreshes during the drag (the phone's 60 Hz missed clusters); the fixed view
 * draws every refresh like the old main-thread view.
 */
public final class Drag {
    public static void main(String[] args) throws Exception {
        Sim.period = 1_000_000_000L / 60;
        Sim.wake = loop -> loop == Sim.MAIN ? 1_000_000L : loop == Sim.WORK ? 500_000L : 0L;
        Fling.open();
        int first = App.FRAMES.size();
        long start = Sim.now() + 3_000_000L;
        Fling.finger(start, MotionEvent.ACTION_DOWN, 768);
        long up = start + 120_000_000L;
        int moves = 0;
        for (long t = Sim.vsyncAt(start) + Sim.period + 500_000L; t < up; t += 1_000_000L) {
            Fling.finger(t, MotionEvent.ACTION_MOVE, 768 + moves * 25);
            moves++;
        }
        Fling.finger(up, MotionEvent.ACTION_UP, 1300);
        Sim.until(up + 3_000_000_000L);
        int[] p = App.p5(first);
        StringBuilder trace = new StringBuilder();
        for (int i = first; i < App.FRAMES.size(); i++) {
            if (i > first) trace.append(' ');
            trace.append(String.format("%.1f", (App.FRAMES.get(i).ns - App.FRAMES.get(first).ns) / (double) Sim.period));
        }
        System.out.println("drag 60 Hz: moves " + moves + " frames " + (App.FRAMES.size() - first) + " p5 "
                + java.util.Arrays.toString(p) + " refreshes " + trace + " problems " + App.problems);
        if (App.problems != 0 || p[0] != 0 || p[1] != 0 || App.FRAMES.size() - first != 7) System.exit(1);
    }
}
