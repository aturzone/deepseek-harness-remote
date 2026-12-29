package ir.aturzone.dshremote;

import ir.aturzone.dshremote.EdgeGesture.Side;
import ir.aturzone.dshremote.ShellDock.Dock;
import ir.aturzone.dshremote.ShellDock.Geometry;
import ir.aturzone.dshremote.ShellDock.Mode;
import java.util.ArrayList;
import java.util.List;

/**
 * Host-JVM tests for the motion of the dock: the spring and the slide of DockSpring, the touch rules of
 * EdgeGesture and the places of ShellDock.Geometry. None of them needs an Android class.
 */
final class DockSpringTest {
    private static int checks;

    public static void main(String[] arguments) {
        springTiming();
        springIsExactForAnyStep();
        springStaysFiniteOnBadTime();
        releaseRule();
        confinement();
        easing();
        animatorRunsToRest();
        animatorKeepsInsideItsRange();
        animatorSnapsWhenMotionIsReduced();
        animatorCancelAndReplace();
        animatorGlide();
        animatorFrameClock();
        edgeStrips();
        edgeClaim();
        scrimTouch();
        exclusionBand();
        dockPlaces();
        dockNames();
        System.out.println(checks + " checks passed");
    }

    // DockSpring: the rules

    private static double travelled(double seconds) {
        DockSpring.State state = new DockSpring.State(0, 0);
        DockSpring.step(state, 1.0, DockSpring.OMEGA, seconds);
        return state.position;
    }

    /** The plan names the spring by what the user sees: 90% of the way in about 140 ms, at rest in about 300 ms. */
    private static void springTiming() {
        close(28.0, DockSpring.OMEGA, 0);
        yes(travelled(0.130) < 0.90);
        yes(travelled(0.145) > 0.90);
        // A panel of 320 dp at 3 pixels per dp.
        DockSpring.State state = new DockSpring.State(0, 0);
        double seconds = 0;
        while (!DockSpring.atRest(state, 960) && seconds < 2) {
            DockSpring.step(state, 960, DockSpring.OMEGA, 1.0 / 120);
            seconds += 1.0 / 120;
        }
        yes(seconds > 0.25 && seconds < 0.40);
        // Critically damped: from rest it never passes the target.
        state = new DockSpring.State(0, 0);
        for (int i = 0; i < 600; i++) {
            DockSpring.step(state, 960, DockSpring.OMEGA, 1.0 / 240);
            yes(state.position <= 960 && state.velocity >= 0);
        }
        close(960, state.position, 1e-6);
    }

    private static void springIsExactForAnyStep() {
        DockSpring.State once = new DockSpring.State(40, -900);
        DockSpring.step(once, 960, DockSpring.OMEGA, 0.1);
        DockSpring.State at60 = new DockSpring.State(40, -900);
        for (int i = 0; i < 6; i++) DockSpring.step(at60, 960, DockSpring.OMEGA, 0.1 / 6);
        DockSpring.State at120 = new DockSpring.State(40, -900);
        for (int i = 0; i < 12; i++) DockSpring.step(at120, 960, DockSpring.OMEGA, 0.1 / 12);
        // A dropped frame: one long step among short ones.
        DockSpring.State uneven = new DockSpring.State(40, -900);
        for (double part : new double[] {0.008, 0.008, 0.05, 0.004, 0.03}) {
            DockSpring.step(uneven, 960, DockSpring.OMEGA, part);
        }
        for (DockSpring.State other : new DockSpring.State[] {at60, at120, uneven}) {
            close(once.position, other.position, 1e-7);
            close(once.velocity, other.velocity, 1e-6);
        }
        // The same start gives the same result, bit for bit.
        DockSpring.State again = new DockSpring.State(40, -900);
        DockSpring.step(again, 960, DockSpring.OMEGA, 0.1);
        yes(once.position == again.position && once.velocity == again.velocity);
        // A step that lasts very long lands on the target instead of oscillating.
        DockSpring.State late = new DockSpring.State(0, 5000);
        DockSpring.step(late, 960, DockSpring.OMEGA, 30);
        close(960, late.position, 1e-9);
        close(0, late.velocity, 1e-9);
    }

    private static void springStaysFiniteOnBadTime() {
        for (double seconds : new double[] {0, -1, Double.NaN, Double.NEGATIVE_INFINITY}) {
            DockSpring.State state = new DockSpring.State(12, 34);
            DockSpring.step(state, 960, DockSpring.OMEGA, seconds);
            yes(state.position == 12 && state.velocity == 34);
        }
        yes(DockSpring.atRest(new DockSpring.State(959.7, 5), 960));
        no(DockSpring.atRest(new DockSpring.State(959.4, 0), 960));
        // A fast spring that only crosses its target has not arrived.
        no(DockSpring.atRest(new DockSpring.State(960, 400), 960));
    }

    /** A panel opens when its place in 150 ms at the speed of the finger lies past half its width. */
    private static void releaseRule() {
        close(0.150, DockSpring.PROJECT_SECONDS, 0);
        double half = 480;
        yes(DockSpring.opens(481, 0, half));
        no(DockSpring.opens(480, 0, half));
        no(DockSpring.opens(479, 0, half));
        // A quick flick from the edge opens; a slow one does not.
        yes(DockSpring.opens(30, 3100, half));
        no(DockSpring.opens(30, 2900, half));
        // Nearly open, but thrown back.
        no(DockSpring.opens(900, -3000, half));
        yes(DockSpring.opens(900, -2700, half));
    }

    private static void confinement() {
        DockSpring.State above = new DockSpring.State(970, 300);
        DockSpring.confine(above, 0, 960);
        yes(above.position == 960 && above.velocity == 0);
        DockSpring.State below = new DockSpring.State(-4, -80);
        DockSpring.confine(below, 0, 960);
        yes(below.position == 0 && below.velocity == 0);
        // Speed that leads back inside is kept.
        DockSpring.State returning = new DockSpring.State(-4, 80);
        DockSpring.confine(returning, 0, 960);
        yes(returning.position == 0 && returning.velocity == 80);
        DockSpring.State inside = new DockSpring.State(500, -80);
        DockSpring.confine(inside, 0, 960);
        yes(inside.position == 500 && inside.velocity == -80);
    }

    /** cubic-bezier(0.4, 0, 0.2, 1), compared with points of the curve itself. */
    private static void easing() {
        yes(DockSpring.ease(0) == 0 && DockSpring.ease(1) == 1);
        yes(DockSpring.ease(-3) == 0 && DockSpring.ease(7) == 1 && DockSpring.ease(Double.NaN) == 0);
        double before = 0;
        for (int i = 1; i <= 200; i++) {
            double now = DockSpring.ease(i / 200.0);
            yes(now >= before && now <= 1);
            before = now;
        }
        for (int i = 1; i < 50; i++) {
            double s = i / 50.0;
            double rest = 1 - s;
            double x = 3 * rest * rest * s * 0.4 + 3 * rest * s * s * 0.2 + s * s * s;
            double y = 3 * rest * s * s + s * s * s;
            close(y, DockSpring.ease(x), 1e-6);
        }
        // Slow at both ends, fast in the middle.
        yes(DockSpring.ease(0.1) < 0.05 && DockSpring.ease(0.5) > 0.7 && DockSpring.ease(0.9) > 0.98);
    }

    // DockSpring: one move with frames stepped by hand

    private static final class Frames implements DockSpring.Frames {
        DockSpring.Tick waiting;
        long nanos = 5_000_000_000L;
        int requests;
        int cancels;

        @Override
        public void request(DockSpring.Tick tick) {
            waiting = tick;
            requests++;
        }

        @Override
        public void cancel() {
            if (waiting != null) cancels++;
            waiting = null;
        }

        /** Deliver one frame, {@code millis} after the one before. Returns false when none was asked for. */
        boolean frame(double millis) {
            DockSpring.Tick tick = waiting;
            if (tick == null) return false;
            waiting = null;
            nanos += Math.round(millis * 1_000_000);
            tick.onFrame(nanos);
            return true;
        }
    }

    private static final class Trace implements DockSpring.Listener {
        final List<Float> moves = new ArrayList<>();
        final List<Float> rests = new ArrayList<>();
        Runnable onMove;

        @Override
        public void onMove(float position) {
            moves.add(position);
            if (onMove != null) onMove.run();
        }

        @Override
        public void onRest(float position) {
            rests.add(position);
        }

        float last() {
            return moves.get(moves.size() - 1);
        }
    }

    private static void animatorRunsToRest() {
        Frames frames = new Frames();
        Trace trace = new Trace();
        DockSpring spring = new DockSpring(frames, trace);
        spring.setFrameSeconds(1.0 / 120);
        spring.setRange(0, 960);
        no(spring.running());
        spring.spring(0, 0, 960, false);
        yes(spring.running());
        // Nothing moves before a frame, and the first frame already moves.
        equal(0, trace.moves.size());
        yes(frames.frame(8.333));
        equal(1, trace.moves.size());
        yes(trace.last() > 0);
        int count = 1;
        float before = trace.last();
        while (frames.frame(8.333)) {
            count++;
            yes(trace.last() >= before && trace.last() <= 960);
            before = trace.last();
            yes(count < 200);
        }
        // About 300 ms at 120 Hz.
        yes(count >= 30 && count <= 48);
        no(spring.running());
        equal(1, trace.rests.size());
        yes(trace.rests.get(0) == 960f && trace.last() == 960f && spring.position() == 960f);
        yes(spring.velocity() == 0f && spring.target() == 960f);
        // At rest no frame is asked for.
        yes(frames.waiting == null);
        equal(count, frames.requests);
        // A move to where the spring already is arrives at once, and still reports it.
        spring.spring(960, 0, 960, false);
        equal(2, trace.rests.size());
        yes(frames.waiting == null);
    }

    private static void animatorKeepsInsideItsRange() {
        Frames frames = new Frames();
        Trace trace = new Trace();
        DockSpring spring = new DockSpring(frames, trace);
        spring.setRange(0, 960);
        // Thrown open at 9000 pixels per second from close to the end: a free spring would pass 960.
        DockSpring.State free = new DockSpring.State(900, 9000);
        DockSpring.step(free, 960, DockSpring.OMEGA, 1.0 / 60);
        yes(free.position > 960);
        spring.spring(900, 9000, 960, false);
        while (frames.frame(16.667)) yes(trace.last() <= 960f);
        equal(1, trace.rests.size());
        yes(trace.last() == 960f);
        // The panel stopped at its edge on the first frame and did not wait there for the spring.
        equal(1, frames.requests);

        // Thrown shut the same way.
        trace.moves.clear();
        spring.spring(60, -9000, 0, false);
        while (frames.frame(16.667)) yes(trace.last() >= 0f);
        yes(trace.last() == 0f);
        equal(2, trace.rests.size());

        // The release speed is used: a throw arrives sooner than a release at rest.
        equal(framesToRest(0, 0), framesToRest(0, 0));
        yes(framesToRest(0, 4000) < framesToRest(0, 0));
        // Released while moving the other way, the panel first goes on that way, then turns.
        Frames turning = new Frames();
        Trace turn = new Trace();
        DockSpring back = new DockSpring(turning, turn);
        back.setRange(0, 960);
        back.spring(900, -3000, 960, false);
        turning.frame(16.667);
        yes(turn.last() < 900f);
        while (turning.frame(16.667)) yes(turn.last() >= 0f);
        yes(turn.last() == 960f);
    }

    private static int framesToRest(float from, float velocity) {
        Frames frames = new Frames();
        DockSpring spring = new DockSpring(frames, new Trace());
        spring.setRange(0, 960);
        spring.spring(from, velocity, 960, false);
        int count = 0;
        while (frames.frame(8.333)) count++;
        return count;
    }

    private static void animatorSnapsWhenMotionIsReduced() {
        Frames frames = new Frames();
        Trace trace = new Trace();
        DockSpring spring = new DockSpring(frames, trace);
        spring.spring(0, 2500, 960, true);
        no(spring.running());
        equal(0, frames.requests);
        equal(1, trace.moves.size());
        equal(1, trace.rests.size());
        yes(trace.last() == 960f && trace.rests.get(0) == 960f && spring.velocity() == 0f);
        spring.glide(960, 0, true);
        equal(0, frames.requests);
        equal(2, trace.rests.size());
        yes(trace.last() == 0f);
    }

    private static void animatorCancelAndReplace() {
        Frames frames = new Frames();
        Trace trace = new Trace();
        DockSpring spring = new DockSpring(frames, trace);
        spring.spring(0, 0, 960, false);
        frames.frame(16.667);
        frames.frame(16.667);
        float at = spring.position();
        yes(at > 0 && at < 960 && spring.velocity() > 0);
        spring.cancel();
        no(spring.running());
        yes(frames.waiting == null && spring.position() == at && spring.velocity() == 0f);
        equal(0, trace.rests.size());
        no(frames.frame(16.667));
        spring.cancel();
        equal(1, frames.cancels);

        // A new move replaces the running one; only the new one arrives.
        spring.spring(at, 0, 960, false);
        frames.frame(16.667);
        spring.spring(spring.position(), spring.velocity(), 0, false);
        while (frames.frame(16.667)) yes(trace.last() >= 0f);
        equal(1, trace.rests.size());
        yes(trace.rests.get(0) == 0f);

        // A listener may start the next move from the last onMove; the first one then never came to rest.
        Frames chained = new Frames();
        Trace chain = new Trace();
        DockSpring first = new DockSpring(chained, chain);
        chain.onMove = () -> {
            if (chain.last() == 100f) first.spring(100, 0, 0, true);
        };
        first.spring(0, 0, 100, true);
        equal(1, chain.rests.size());
        yes(chain.rests.get(0) == 0f && first.position() == 0f);
        // A listener may also stop the move from onMove.
        Frames stopped = new Frames();
        Trace stop = new Trace();
        DockSpring halted = new DockSpring(stopped, stop);
        stop.onMove = halted::cancel;
        halted.spring(0, 0, 960, false);
        stopped.frame(16.667);
        no(halted.running());
        yes(stopped.waiting == null);
        equal(0, stop.rests.size());
    }

    /** Home slides in 200 ms on the curve of DSH, whatever the frame rate. */
    private static void animatorGlide() {
        close(0.200, DockSpring.GLIDE_SECONDS, 0);
        for (double millis : new double[] {16.667, 8.333, 11.111}) {
            Frames frames = new Frames();
            Trace trace = new Trace();
            DockSpring spring = new DockSpring(frames, trace);
            spring.setFrameSeconds(millis / 1000);
            spring.glide(0, 1080, false);
            double elapsed = 0;
            float before = 0;
            while (frames.frame(millis)) {
                elapsed += millis;
                yes(trace.last() >= before && trace.last() <= 1080f);
                before = trace.last();
                if (spring.running()) {
                    close(1080 * DockSpring.ease(elapsed / 200), trace.last(), 0.01);
                    yes(spring.velocity() > 0);
                }
            }
            yes(elapsed >= 200 && elapsed < 200 + millis + 0.001);
            equal(1, trace.rests.size());
            yes(trace.last() == 1080f);
        }
        // Back out again, and a slide of no length.
        Frames frames = new Frames();
        Trace trace = new Trace();
        DockSpring spring = new DockSpring(frames, trace);
        spring.glide(1080, 0, false);
        frames.frame(16.667);
        yes(trace.last() < 1080f && spring.velocity() < 0);
        while (frames.frame(16.667)) yes(trace.last() >= 0f);
        yes(trace.last() == 0f);
        spring.glide(0, 0, false);
        equal(2, trace.rests.size());
        yes(frames.waiting == null);
    }

    private static void animatorFrameClock() {
        // The first frame counts as one frame of the display, whenever it comes; later ones by their clock.
        Frames frames = new Frames();
        Trace trace = new Trace();
        DockSpring spring = new DockSpring(frames, trace);
        spring.setFrameSeconds(1.0 / 90);
        spring.spring(0, 0, 960, false);
        frames.frame(250);
        DockSpring.State expected = new DockSpring.State(0, 0);
        DockSpring.step(expected, 960, DockSpring.OMEGA, 1.0 / 90);
        close(expected.position, trace.last(), 1e-3);
        frames.frame(20);
        DockSpring.step(expected, 960, DockSpring.OMEGA, 0.020);
        close(expected.position, trace.last(), 1e-3);
        // A clock that repeats or runs backward moves nothing, and the move goes on afterward.
        float at = trace.last();
        frames.frame(0);
        yes(trace.last() == at && spring.running());
        frames.frame(-5);
        yes(trace.last() == at && spring.running());
        frames.frame(10);
        yes(trace.last() > at);
        // After a long stall the spring lands instead of jumping about.
        frames.frame(5000);
        no(spring.running());
        yes(trace.last() == 960f);
        // An unusable frame time falls back to 60 Hz.
        for (double bad : new double[] {0, -1, 5, Double.NaN}) {
            Frames other = new Frames();
            Trace moved = new Trace();
            DockSpring fallback = new DockSpring(other, moved);
            fallback.setFrameSeconds(bad);
            fallback.spring(0, 0, 960, false);
            other.frame(1);
            DockSpring.State sixty = new DockSpring.State(0, 0);
            DockSpring.step(sixty, 960, DockSpring.OMEGA, DockSpring.DEFAULT_FRAME_SECONDS);
            close(sixty.position, moved.last(), 1e-3);
        }
    }

    // EdgeGesture, at 3 pixels per dp: strips of 60, claim after 24, slop 24

    private static EdgeGesture gesture() {
        EdgeGesture gesture = new EdgeGesture(3f, 24f);
        gesture.setBounds(1080, 0, 0);
        return gesture;
    }

    private static void edgeStrips() {
        close(20, EdgeGesture.EDGE_DP, 0);
        close(8, EdgeGesture.CLAIM_DP, 0);
        EdgeGesture gesture = gesture();
        equal(Side.LEFT, gesture.edgeAt(0));
        equal(Side.LEFT, gesture.edgeAt(60));
        equal(Side.NONE, gesture.edgeAt(61));
        equal(Side.NONE, gesture.edgeAt(540));
        equal(Side.NONE, gesture.edgeAt(1019));
        equal(Side.RIGHT, gesture.edgeAt(1020));
        equal(Side.RIGHT, gesture.edgeAt(1080));
        equal(Side.NONE, gesture.edgeAt(-1));
        equal(Side.NONE, gesture.edgeAt(1081));
        // A navigation bar or a cutout at the side moves the strip inward and widens it by its own width.
        gesture.setBounds(2400, 130, 90);
        equal(Side.LEFT, gesture.edgeAt(100));
        equal(Side.LEFT, gesture.edgeAt(190));
        equal(Side.NONE, gesture.edgeAt(191));
        equal(Side.NONE, gesture.edgeAt(2249));
        equal(Side.RIGHT, gesture.edgeAt(2250));
        // No room for two strips: none.
        gesture.setBounds(100, 0, 0);
        equal(Side.NONE, gesture.edgeAt(10));
        equal(Side.NONE, gesture.edgeAt(95));
        gesture.setBounds(0, 0, 0);
        equal(Side.NONE, gesture.edgeAt(0));
    }

    private static void edgeClaim() {
        EdgeGesture gesture = gesture();
        // Away from the edges nothing is watched.
        equal(Side.NONE, gesture.downAtEdge(500, 900, 960));
        no(gesture.watching() || gesture.owned() || gesture.dragging());
        no(gesture.move(700, 900));

        // A tap in the strip stays with the page.
        equal(Side.LEFT, gesture.downAtEdge(20, 900, 960));
        yes(gesture.watching());
        no(gesture.owned());
        no(gesture.move(30, 905));
        yes(gesture.watching());
        gesture.end();
        no(gesture.watching());
        equal(Side.NONE, gesture.side());

        // A drag away from the left edge is claimed once, after 8 dp.
        gesture.downAtEdge(20, 900, 960);
        no(gesture.move(43, 900));
        yes(gesture.move(44, 900));
        yes(gesture.dragging() && gesture.owned());
        no(gesture.watching());
        no(gesture.move(60, 900));
        // The panel starts where the finger was when the drag began, and follows it pixel for pixel.
        close(0, gesture.open(44), 0);
        close(100, gesture.open(144), 0);
        close(0, gesture.open(10), 0);
        close(960, gesture.open(5000), 0);
        close(700, gesture.toward(700), 0);

        // The same at the right edge, mirrored.
        gesture.downAtEdge(1070, 900, 960);
        equal(Side.RIGHT, gesture.side());
        yes(gesture.move(1040, 905));
        close(0, gesture.open(1040), 0);
        close(250, gesture.open(790), 0);
        close(0, gesture.open(1079), 0);
        close(700, gesture.toward(-700), 0);

        // Mostly sideways means more than twice as far sideways as up or down.
        gesture.downAtEdge(20, 900, 960);
        no(gesture.move(42, 913));
        no(gesture.watching());
        // Decided once: the touch does not become a drag later.
        no(gesture.move(300, 912));
        no(gesture.dragging());
        gesture.downAtEdge(20, 900, 960);
        yes(gesture.move(46, 912));

        // A scroll of the page that begins in the strip, and a drag toward the edge, stay with the page.
        gesture.downAtEdge(20, 900, 960);
        no(gesture.move(22, 1000));
        no(gesture.watching() || gesture.dragging());
        gesture.downAtEdge(50, 900, 960);
        no(gesture.move(10, 900));
        no(gesture.dragging());
        gesture.downAtEdge(1070, 900, 960);
        no(gesture.move(1079, 930));
        no(gesture.dragging());

        // A second finger makes it a pinch of the page.
        gesture.downAtEdge(20, 900, 960);
        gesture.drop();
        no(gesture.watching());
        no(gesture.move(200, 900));
        // A drag that was already claimed is not dropped by a second finger.
        gesture.downAtEdge(20, 900, 960);
        yes(gesture.move(60, 900));
        gesture.drop();
        yes(gesture.dragging());
        gesture.end();
        no(gesture.dragging() || gesture.owned());
        close(0, gesture.toward(500), 0);
    }

    private static void scrimTouch() {
        EdgeGesture gesture = gesture();
        // Beside the open drawer: a tap until the touch leaves the slop.
        gesture.downOnScrim(1000, 900, Side.LEFT, 960, 960);
        yes(gesture.owned() && gesture.tapping());
        no(gesture.dragging() || gesture.watching());
        no(gesture.move(1010, 910));
        yes(gesture.tapping());
        // Then a drag, which moves the panel from where it was.
        yes(gesture.move(970, 900));
        yes(gesture.dragging());
        no(gesture.tapping());
        close(960, gesture.open(970), 0);
        close(860, gesture.open(870), 0);
        close(960, gesture.open(1050), 0);
        close(0, gesture.open(-200), 0);
        close(-800, gesture.toward(-800), 0);

        // The quick panel closes toward the right.
        gesture.downOnScrim(60, 900, Side.RIGHT, 960, 960);
        yes(gesture.move(90, 900));
        close(960, gesture.open(90), 0);
        close(760, gesture.open(290), 0);
        close(960, gesture.open(20), 0);

        // A panel caught while it moves goes on from where it is.
        gesture.downOnScrim(700, 900, Side.LEFT, 400, 960);
        yes(gesture.move(700, 930));
        close(400, gesture.open(700), 0);
        close(500, gesture.open(800), 0);

        // No panel, no touch.
        gesture.downOnScrim(700, 900, Side.NONE, 400, 960);
        no(gesture.owned());
        // A second finger does not end a tap on the scrim.
        gesture.downOnScrim(1000, 900, Side.LEFT, 960, 960);
        gesture.drop();
        yes(gesture.tapping());
    }

    private static void exclusionBand() {
        close(200, EdgeGesture.EXCLUSION_DP, 0);
        float[] band = EdgeGesture.band(2400, 3f);
        close(900, band[0], 0);
        close(1500, band[1], 0);
        // A window lower than the band is covered whole.
        float[] low = EdgeGesture.band(500, 3f);
        close(0, low[0], 0);
        close(500, low[1], 0);
    }

    // ShellDock: places and names

    private static void dockPlaces() {
        // The same rule as panel_width in core/tokens.blood.
        close(304, Geometry.panelWidthDp(360), 0);
        close(320, Geometry.panelWidthDp(376), 0);
        close(320, Geometry.panelWidthDp(412), 0);
        close(320, Geometry.panelWidthDp(599), 0);
        close(360, Geometry.panelWidthDp(600), 0);
        close(360, Geometry.panelWidthDp(1280), 0);
        close(264, Geometry.panelWidthDp(320), 0);
        close(0, Geometry.panelWidthDp(56), 0);
        close(0, Geometry.panelWidthDp(20), 0);
        equal(912, Geometry.panelWidth(1080, 3f));
        equal(836, Geometry.panelWidth(990, 2.75f));
        equal(0, Geometry.panelWidth(1080, 0f));

        int w = 1080;
        int h = 2400;
        int d = Geometry.panelWidth(w, 3f);
        int strip = Math.round(ShellDock.VOICE_STRIP_DP * 3f);
        int inset = 72;
        int voice = strip + inset;
        equal(w, Geometry.extent(Dock.FULL, w, h, d, voice));
        equal(0, Geometry.extent(Dock.PARKED, w, h, d, voice));
        equal(d, Geometry.extent(Dock.LEFT, w, h, d, voice));
        equal(d, Geometry.extent(Dock.RIGHT, w, h, d, voice));
        equal(voice, Geometry.extent(Dock.VOICE, w, h, d, voice));
        equal(300, Geometry.extent(Dock.VOICE, w, 300, d, voice));

        // The table of the plan, with each dock fully in view.
        close(0, x(Dock.FULL, w, h, d, voice), 0);
        close(-w, Geometry.translationX(Dock.PARKED, w, 0), 0);
        close(-(w - d), x(Dock.LEFT, w, h, d, voice), 0);
        close(w - d, x(Dock.RIGHT, w, h, d, voice), 0);
        close(0, x(Dock.VOICE, w, h, d, voice), 0);
        close(h - inset - strip, Geometry.translationY(Dock.VOICE, h, voice), 0);
        for (Dock dock : new Dock[] {Dock.FULL, Dock.PARKED, Dock.LEFT, Dock.RIGHT}) {
            close(0, Geometry.translationY(dock, h, Geometry.extent(dock, w, h, d, voice)), 0);
        }
        // With nothing in view the surface lies beyond the edge from which its dock comes in.
        close(-w, Geometry.translationX(Dock.FULL, w, 0), 0);
        close(-w, Geometry.translationX(Dock.LEFT, w, 0), 0);
        close(w, Geometry.translationX(Dock.RIGHT, w, 0), 0);
        close(h, Geometry.translationY(Dock.VOICE, h, 0), 0);
        // Halfway, the visible part is half the panel on either side.
        close(-w + d / 2f, Geometry.translationX(Dock.LEFT, w, d / 2f), 0);
        close(w - d / 2f, Geometry.translationX(Dock.RIGHT, w, d / 2f), 0);

        // The scrim is black at half the open share, and only panels have one.
        close(0.5, Geometry.scrimAlpha(Dock.LEFT, d, d), 1e-6);
        close(0.25, Geometry.scrimAlpha(Dock.RIGHT, d / 2f, d), 1e-6);
        close(0, Geometry.scrimAlpha(Dock.LEFT, 0, d), 0);
        close(0.5, Geometry.scrimAlpha(Dock.LEFT, d + 40, d), 1e-6);
        close(0, Geometry.scrimAlpha(Dock.LEFT, -40, d), 0);
        close(0, Geometry.scrimAlpha(Dock.FULL, w, d), 0);
        close(0, Geometry.scrimAlpha(Dock.VOICE, voice, d), 0);
        close(0, Geometry.scrimAlpha(Dock.PARKED, 0, d), 0);
        close(0, Geometry.scrimAlpha(Dock.LEFT, 10, 0), 0);
    }

    private static float x(Dock dock, int w, int h, int d, int voice) {
        return Geometry.translationX(dock, w, Geometry.extent(dock, w, h, d, voice));
    }

    private static void dockNames() {
        equal(5, Dock.values().length);
        equal(Dock.FULL, Dock.parse("full"));
        equal(Dock.PARKED, Dock.parse("parked"));
        equal(Dock.LEFT, Dock.parse("left"));
        equal(Dock.RIGHT, Dock.parse("right"));
        equal(Dock.VOICE, Dock.parse("voice"));
        for (String unknown : new String[] {null, "", "Left", "left ", "bottom", "full\n"}) {
            equal(null, Dock.parse(unknown));
        }
        equal("prepare:right:7", Dock.RIGHT.prepareText(7));
        equal("prepare:voice:2147483647", Dock.VOICE.prepareText(Integer.MAX_VALUE));
        equal("settled:parked", Dock.PARKED.settledText());
        equal("settled:full", Dock.FULL.settledText());
        equal(Mode.TRANSLATE, Mode.parse("translate"));
        equal(Mode.ONTOP, Mode.parse("ontop"));
        equal(Mode.SWAP, Mode.parse("swap"));
        // An unknown setting is the default mode.
        equal(Mode.TRANSLATE, Mode.parse("sideways"));
        equal(Mode.TRANSLATE, Mode.parse(null));
        equal(32, ShellDock.READY_TIMEOUT_MS);
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("expected true");
    }

    private static void no(boolean condition) {
        checks++;
        if (condition) throw new AssertionError("expected false");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void equal(int expected, int actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }

    private static void close(double expected, double actual, double tolerance) {
        checks++;
        if (!(Math.abs(expected - actual) <= tolerance)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }
}
