package sim;

import android.view.MotionEvent;

/**
 * A stationary finger after a drag must not keep drawing: only a refresh with a drag move may keep
 * the next vsync pending, so hold draws nothing until the finger moves again, and lifting it stays idle.
 */
public final class Hold {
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
        long v0 = Sim.vsyncAt(start) + period;
        for (int i = 0; i < 4; i++) Fling.finger(v0 + i * period - 700_000L, MotionEvent.ACTION_MOVE, 900 + i * 25);
        Sim.until(v0 + 5 * period);
        int holdFrom = App.FRAMES.size();
        Sim.until(v0 + 35 * period);
        int holdFrames = App.FRAMES.size() - holdFrom;
        Fling.finger(Sim.now() + period / 2, MotionEvent.ACTION_MOVE, 1100);
        Sim.until(Sim.now() + 5 * period);
        int resumed = App.FRAMES.size() - holdFrom - holdFrames;
        Fling.finger(Sim.now() + period / 2, MotionEvent.ACTION_UP, 1300);
        Sim.until(Sim.now() + 20 * period);
        int idleFrom = App.FRAMES.size();
        Sim.until(Sim.now() + 50 * period);
        int idleFrames = App.FRAMES.size() - idleFrom;
        System.out.println("hold " + hz + " Hz: frames " + (App.FRAMES.size() - first) + " holdFrames "
                + holdFrames + " resumed " + resumed + " idleFrames " + idleFrames + " problems " + App.problems);
        if (App.problems != 0 || holdFrames != 0 || resumed < 1 || idleFrames != 0) System.exit(1);
    }
}
