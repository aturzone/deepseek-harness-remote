package ir.aturzone.dshremote;

import android.view.Choreographer;

/**
 * Moves the dock of {@link ShellDock} along one axis: a critically damped spring for panels, which starts
 * with the speed of the finger, and a 200 ms curve for the slide between a page and Home.
 *
 * <p>The spring is solved in closed form, so a step is exact for any length of time: the same start gives
 * the same place at the same time at 60 Hz, at 120 Hz and after a dropped frame, and it cannot become
 * unstable. The numbers are those of docs/plans/VNEXT-PLAN.md A.3; core/motion.blood holds the same spring
 * for motion that Blood draws.
 *
 * <p>The static methods use no Android class, and the frames come through {@link Frames}, so
 * android/tests/DockSpringTest.java runs all of it on a plain JVM. All methods of an instance belong to one
 * thread, on Android the main thread.
 */
final class DockSpring {
    /** Natural frequency in rad/s: stiffness 784 at mass 1. 90% of the way in 140 ms, at rest in 300 ms. */
    static final double OMEGA = 28.0;
    /** The release rule looks this many seconds ahead along the speed of the finger. */
    static final double PROJECT_SECONDS = 0.150;
    /** Length of {@link #glide}, the DSH step of 200 ms. */
    static final double GLIDE_SECONDS = 0.200;
    /** A spring this close to its target, in pixels, and slower than {@link #REST_SPEED} has arrived. */
    static final double REST_DISTANCE = 0.5;
    /** In pixels per second. A spring that only crosses its target is faster than this and goes on. */
    static final double REST_SPEED = 30.0;
    /** Time credited to the first frame of a move, so that it already moves: one frame at 60 Hz. */
    static final double DEFAULT_FRAME_SECONDS = 1.0 / 60.0;

    /** Place and speed of a spring, in pixels and pixels per second. */
    static final class State {
        double position;
        double velocity;

        State(double position, double velocity) {
            this.position = position;
            this.velocity = velocity;
        }
    }

    /** Receives the motion. Both methods may run inside {@link #spring} and {@link #glide}. */
    interface Listener {
        void onMove(float position);

        /** The move arrived at its target, after the last {@link #onMove}. A cancelled move does not arrive. */
        void onRest(float position);
    }

    /** One display frame. */
    interface Tick {
        /** @param frameTimeNanos when the frame started, on a clock that only moves forward */
        void onFrame(long frameTimeNanos);
    }

    /** Source of display frames. A test steps through frames by hand. */
    interface Frames {
        /** Call {@code tick} once, at the next frame. A second request before that frame replaces the first. */
        void request(Tick tick);

        /** Withdraw the request that has not been answered, if any. */
        void cancel();
    }

    private static final int IDLE = 0;
    private static final int SPRING = 1;
    private static final int GLIDE = 2;

    private final Frames frames;
    private final Listener listener;
    private final Tick tick = this::frame;
    private final State state = new State(0, 0);
    private int motion = IDLE;
    private double target;
    private double glideFrom;
    private double glideElapsed;
    private double low = Double.NEGATIVE_INFINITY;
    private double high = Double.POSITIVE_INFINITY;
    private double frameSeconds = DEFAULT_FRAME_SECONDS;
    private boolean firstFrame;
    private long lastNanos;
    /** Counts the moves that were started or cancelled, so that a listener may start one from a callback. */
    private int moves;

    DockSpring(Frames frames, Listener listener) {
        this.frames = frames;
        this.listener = listener;
    }

    /** The frames of the display, delivered on the calling thread, which must have a Looper. */
    static Frames displayFrames() {
        return new DisplayFrames();
    }

    // The rules, without state.

    /**
     * Advance a critically damped spring by {@code seconds}. Splitting the time into several steps gives the
     * same result as one step. A time that is negative or not a number moves nothing.
     *
     * @param omega natural frequency in rad/s, {@link #OMEGA} for panels
     */
    static void step(State state, double target, double omega, double seconds) {
        if (!(seconds > 0)) return;
        double offset = state.position - target;
        double drift = state.velocity + omega * offset;
        double decay = Math.exp(-omega * seconds);
        state.position = target + (offset + drift * seconds) * decay;
        state.velocity = (state.velocity - omega * drift * seconds) * decay;
    }

    /** Whether a spring is close and slow enough to stop at {@code target}. */
    static boolean atRest(State state, double target) {
        return Math.abs(state.position - target) < REST_DISTANCE && Math.abs(state.velocity) < REST_SPEED;
    }

    /**
     * The release rule: a panel opens when the place it would reach in 150 ms at the speed of the finger
     * lies past the threshold, which is half its width.
     *
     * @param open how much of the panel is in view, in pixels
     * @param velocity speed toward open, in pixels per second; negative when the finger closes the panel
     */
    static boolean opens(double open, double velocity, double threshold) {
        return open + velocity * PROJECT_SECONDS > threshold;
    }

    /**
     * Keep a spring inside {@code [low, high]}. A fast release carries a critically damped spring past its
     * target once; a panel stops at its edge instead and shows nothing of the surface beyond it.
     */
    static void confine(State state, double low, double high) {
        if (state.position < low) {
            state.position = low;
            if (state.velocity < 0) state.velocity = 0;
        } else if (state.position > high) {
            state.position = high;
            if (state.velocity > 0) state.velocity = 0;
        }
    }

    /** The easing of DSH, cubic-bezier(0.4, 0, 0.2, 1): progress in [0, 1] at the time share {@code t}. */
    static double ease(double t) {
        if (!(t > 0)) return 0;
        if (t >= 1) return 1;
        // Find the curve parameter whose x is t. x rises with the parameter, so bisection always arrives.
        double from = 0;
        double to = 1;
        double at = t;
        for (int i = 0; i < 48; i++) {
            double x = bezier(at, 0.4, 0.2);
            if (Math.abs(x - t) < 1e-9) break;
            if (x < t) from = at;
            else to = at;
            at = (from + to) / 2;
        }
        return bezier(at, 0.0, 1.0);
    }

    /** One coordinate of a cubic Bézier curve from 0 to 1 with the control values {@code first}, {@code second}. */
    private static double bezier(double s, double first, double second) {
        double rest = 1 - s;
        return 3 * rest * rest * s * first + 3 * rest * s * s * second + s * s * s;
    }

    // One move at a time.

    /** Frame time credited to the first frame of a move; set it to the frame time of the display. */
    void setFrameSeconds(double seconds) {
        frameSeconds = seconds > 0 && seconds < 1 ? seconds : DEFAULT_FRAME_SECONDS;
    }

    /** Limits that a spring does not pass; see {@link #confine}. */
    void setRange(float low, float high) {
        this.low = Math.min(low, high);
        this.high = Math.max(low, high);
    }

    /**
     * Spring from {@code from} to {@code target}, starting with {@code velocity} pixels per second. It
     * replaces a running move.
     *
     * @param reduced the system has animations off: arrive at once, without frames
     */
    void spring(float from, float velocity, float target, boolean reduced) {
        begin(SPRING, from, velocity, target, reduced);
    }

    /** Move from {@code from} to {@code target} in 200 ms on the DSH curve. It replaces a running move. */
    void glide(float from, float target, boolean reduced) {
        begin(GLIDE, from, 0, target, reduced);
    }

    /** Stop where the move is. {@link Listener#onRest} is not called. */
    void cancel() {
        if (motion == IDLE) return;
        moves++;
        motion = IDLE;
        state.velocity = 0;
        frames.cancel();
    }

    boolean running() {
        return motion != IDLE;
    }

    float position() {
        return (float) state.position;
    }

    /** Speed of the running move in pixels per second, 0 at rest. */
    float velocity() {
        return (float) state.velocity;
    }

    float target() {
        return (float) target;
    }

    private void begin(int kind, float from, float velocity, float to, boolean reduced) {
        frames.cancel();
        moves++;
        state.position = from;
        state.velocity = velocity;
        target = to;
        glideFrom = from;
        glideElapsed = 0;
        firstFrame = true;
        boolean arrived = kind == SPRING ? atRest(state, target) : state.position == target;
        if (reduced || arrived) {
            arrive();
            return;
        }
        motion = kind;
        frames.request(tick);
    }

    private void frame(long nanos) {
        if (motion == IDLE) return;
        double seconds = firstFrame ? frameSeconds : (nanos - lastNanos) / 1e9;
        // A frame time that repeats or runs backward moves nothing.
        if (!(seconds > 0)) seconds = 0;
        firstFrame = false;
        lastNanos = nanos;
        boolean arrived;
        if (motion == SPRING) {
            step(state, target, OMEGA, seconds);
            confine(state, low, high);
            arrived = atRest(state, target);
        } else {
            glideElapsed += seconds;
            double before = state.position;
            state.position = glideFrom + (target - glideFrom) * ease(glideElapsed / GLIDE_SECONDS);
            // A spring that takes over, for example for a drag that catches the slide, starts with this speed.
            state.velocity = seconds > 0 ? (state.position - before) / seconds : state.velocity;
            arrived = glideElapsed >= GLIDE_SECONDS;
        }
        if (arrived) {
            arrive();
            return;
        }
        frames.request(tick);
        listener.onMove((float) state.position);
    }

    private void arrive() {
        motion = IDLE;
        state.position = target;
        state.velocity = 0;
        float at = (float) target;
        int move = moves;
        listener.onMove(at);
        // onMove may have started the next move; this one then never came to rest.
        if (move == moves) listener.onRest(at);
    }

    /** Frames of the display that shows the calling thread's windows. */
    private static final class DisplayFrames implements Frames, Choreographer.FrameCallback {
        private Tick waiting;

        @Override
        public void request(Tick tick) {
            if (waiting == null) Choreographer.getInstance().postFrameCallback(this);
            waiting = tick;
        }

        @Override
        public void cancel() {
            if (waiting == null) return;
            waiting = null;
            Choreographer.getInstance().removeFrameCallback(this);
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            Tick tick = waiting;
            waiting = null;
            if (tick != null) tick.onFrame(frameTimeNanos);
        }
    }
}
