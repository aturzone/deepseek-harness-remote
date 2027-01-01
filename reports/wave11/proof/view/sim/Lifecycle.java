package sim;

import org.bloodlang.ui.BloodView;

/** Checks that the render-thread frame loop stays idle, keeps input order, and stops on hide and detach. */
public final class Lifecycle {
    private static void check(boolean ok, String what) {
        if (!ok) { App.problems++; System.err.println("WRONG: " + what); }
    }

    public static void main(String[] args) throws Exception {
        BloodView view = Fling.open();
        Sim.until(Sim.now() + 300_000_000L);
        int idleFrom = App.FRAMES.size();
        // No input: no frame and no timer.
        Sim.until(Sim.now() + 1_000_000_000L);
        check(App.FRAMES.size() == idleFrom, "idle drew " + (App.FRAMES.size() - idleFrom) + " frame(s)");
        check(Sim.MAIN.queue.isEmpty(), "idle left main messages: " + Sim.MAIN.queue.size());
        check(Sim.WORK.queue.isEmpty(), "idle left render messages: " + Sim.WORK.queue.size());

        // One fling through the real view, frame by frame, as tools/measure swipes.
        int first = App.FRAMES.size();
        long start = Sim.now() + 3_000_000L;
        Fling.swipe(start, true);
        Sim.until(start + 3_000_000_000L);
        int[] p = App.p5(first);
        // The same synthetic fling has two missed refreshes and no late frames at rest.
        check(p[0] == 0 && p[1] == 2 && p[2] == 163 && p[3] == 2, "fling p5 " + java.util.Arrays.toString(p));
        check(App.problems == 0, "problems during fling");

        // Hidden: stops drawing and leaves no callback behind.
        view.onVisibilityAggregated(false);
        Sim.until(Sim.now() + 50_000_000L);
        int hiddenFrom = App.FRAMES.size();
        Sim.until(Sim.now() + 500_000_000L);
        check(App.FRAMES.size() == hiddenFrom, "hidden drew " + (App.FRAMES.size() - hiddenFrom) + " frame(s)");
        check(Sim.WORK.queue.isEmpty(), "hidden left render messages: " + Sim.WORK.queue.size());

        // Shown again with a new touch: frames resume in order.
        view.onVisibilityAggregated(true);
        Sim.until(Sim.now() + 30_000_000L);
        int again = App.FRAMES.size();
        long second = Sim.now() + 3_000_000L;
        Fling.swipe(second, false);
        Sim.until(second + 3_000_000_000L);
        check(App.FRAMES.size() > again + 100, "no frames after showing again");
        check(App.problems == 0, "problems after showing again");

        // Detach closes the runtime once and draws nothing afterwards.
        var detach = BloodView.class.getDeclaredMethod("onDetachedFromWindow");
        detach.setAccessible(true);
        detach.invoke(view);
        Sim.until(Sim.now() + 200_000_000L);
        check(App.closed == App.opened && App.opened > 0, "token not closed: opened " + App.opened + " closed " + App.closed);
        int detached = App.FRAMES.size();
        Sim.until(Sim.now() + 500_000_000L);
        check(App.FRAMES.size() == detached, "detached drew " + (App.FRAMES.size() - detached) + " frame(s)");
        check(Sim.WORK.queue.isEmpty(), "detached left render messages: " + Sim.WORK.queue.size());
        check(App.problems == 0, "problems at detach");
        System.out.println("lifecycle: ok frames " + App.FRAMES.size() + " problems " + App.problems);
    }
}
