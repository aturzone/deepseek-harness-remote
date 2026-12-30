package ir.aturzone.dshremote;

/**
 * Whether the app is locked. One object serves the whole process, so a new Activity finds the state of the
 * one before, and a new process starts locked. Only {@link #answer} opens the app, and only for a question that
 * this process asked.
 *
 * <p>The app is locked when its last screen leaves the display. Screens of Android that the app opened itself,
 * such as the file picker, are announced with {@link #expect} and leave it open for {@link #GRACE_MS}.
 *
 * <p>Pure Java and safe for use on every thread: the Blood code reads the state on its own thread.
 */
final class LockState {
    /** Time to choose a file or to answer Android before the app locks after all. */
    static final long GRACE_MS = 120_000;

    interface Clock { long now(); }

    /** What the user confirms with the screen lock of the phone. */
    enum Question {
        OPEN("open"), TURN_ON("on"), TURN_OFF("off");

        /** The word in the request and in the event that answers it. */
        final String word;

        Question(String word) { this.word = word; }

        static Question of(String word) {
            for (Question question : values()) if (question.word.equals(word)) return question;
            return null;
        }
    }

    private final Clock clock;
    private boolean enabled;
    private boolean locked;
    private int shown;
    private boolean expected;
    private boolean away;
    private long leftAt;
    private Question question;

    LockState(boolean enabled, Clock clock) {
        this.enabled = enabled;
        this.locked = enabled;
        this.clock = clock;
    }

    synchronized boolean enabled() { return enabled; }

    synchronized boolean locked() { return locked; }

    /** Follow the saved setting. Turning it on keeps the app open, because the user is in it. */
    synchronized void setEnabled(boolean on) {
        if (on == enabled) return;
        enabled = on;
        away = false;
        if (!on) locked = false;
    }

    /** A screen of the app is on the display. */
    synchronized void started() {
        shown++;
        if (away && enabled && clock.now() - leftAt > GRACE_MS) locked = true;
        away = false;
    }

    /** A screen of the app left the display. {@code recreating} says that Android builds it again at once. */
    synchronized void stopped(boolean recreating) {
        if (shown > 0) shown--;
        if (shown > 0 || recreating || !enabled || locked) return;
        if (expected) {
            away = true;
            leftAt = clock.now();
        } else {
            locked = true;
        }
    }

    /** The app opens a screen of Android and waits for its result. */
    synchronized void expect() { expected = true; }

    /** The user is back in the app, or the other screen did not open. */
    synchronized void returned() { expected = false; }

    /** Android asks the user now. A question that was still open is replaced. */
    synchronized void ask(Question next) {
        question = next;
        expected = true;
    }

    /**
     * Android answered. Returns the question that the user confirmed, or null when there was none or the user did
     * not confirm it. Every confirmed question opens the app.
     */
    synchronized Question answer(boolean confirmed) {
        Question asked = question;
        question = null;
        expected = false;
        if (asked == null || !confirmed) return null;
        locked = false;
        if (asked == Question.TURN_ON) enabled = true;
        return asked;
    }

    /** A new start of the app has no question. */
    synchronized void forget() { question = null; }
}
