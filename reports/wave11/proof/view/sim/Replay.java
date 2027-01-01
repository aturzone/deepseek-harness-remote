package sim;

import java.nio.file.*;
import java.util.*;

/** Plays the scrolls of costs.py through the real view: each frame costs what the frame at its place cost on the phone. */
public final class Replay {
    public static void main(String[] args) throws Exception {
        List<long[][]> scrolls = new ArrayList<>();
        List<long[]> now = null;
        long hand = 0;
        for (String line : Files.readAllLines(Path.of(args[0]))) {
            String[] w = line.split(" ");
            if (w[0].equals("period")) { Sim.period = Long.parseLong(w[1]); hand = Long.parseLong(w[3]) * 1000; continue; }
            if (w[0].equals("scroll")) { if (now != null) scrolls.add(now.toArray(new long[0][])); now = new ArrayList<>(); continue; }
            now.add(Arrays.stream(w).mapToLong(x -> Long.parseLong(x) * 1000).toArray());
        }
        scrolls.add(now.toArray(new long[0][]));
        Fling.open();
        int[] sum = new int[5];
        long middle = hand;
        boolean down = false;
        for (long[][] scroll : scrolls) {
            int first = App.FRAMES.size();
            java.util.function.IntFunction<long[]> cost = i -> scroll[Math.max(0, Math.min(i - first, scroll.length - 1))];
            App.blood = i -> cost.apply(i)[0];
            App.host = i -> cost.apply(i)[1];
            App.scroll = i -> cost.apply(i)[2];
            // The vsync reaches the main thread as late as it did on the phone. It reaches the render thread late by what its hand-over was above normal.
            Sim.vsyncLate = l -> l == Sim.MAIN ? cost.apply(App.FRAMES.size())[3] : 200_000 + Math.max(0, cost.apply(App.FRAMES.size())[4] - middle);
            Sim.wake = l -> l == Sim.WORK && !l.nextIsVsync() ? cost.apply(App.FRAMES.size())[4] : 0L;
            Fling.swipe(Sim.now() + 3_000_000L, down = !down);
            Sim.until(Sim.now() + 2_600_000_000L);
            int[] p = App.p5(first);
            for (int i = 0; i < 4; i++) sum[i] += p[i];
            for (int i = first; i < App.FRAMES.size(); i++) {
                App.Frame f = App.FRAMES.get(i);
                if (f.ns - App.FRAMES.get(first).ns < 135_000_000L && f.done - f.wait - f.ns > Sim.period) sum[4]++;
            }
        }
        System.out.printf("%-34s over %5.2f%%  late %3d (finger %2d) missed %3d of %d, display stood %3d, problems %d%n", Path.of(args[0]).getFileName(),
                100.0 * (sum[0] + sum[1]) / (sum[2] + sum[1]), sum[0], sum[4], sum[1], sum[2], sum[3], App.problems);
    }
}
