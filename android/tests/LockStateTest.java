package ir.aturzone.dshremote;

import ir.aturzone.dshremote.LockState.Question;

/** Host-JVM tests for the app lock: when it closes, what keeps it open, and that only a confirmed question opens it. */
public final class LockStateTest {
    private static final TestCases t = new TestCases();
    private static long now;

    public static void main(String[] args) {
        t.run("a new process", LockStateTest::process);
        t.run("leaving the app", LockStateTest::leaving);
        t.run("a new Activity", LockStateTest::recreated);
        t.run("the scanner", LockStateTest::scanner);
        t.run("screens of Android", LockStateTest::expected);
        t.run("questions", LockStateTest::questions);
        t.run("the setting", LockStateTest::setting);
        t.finish();
    }

    private static LockState state(boolean enabled) {
        now = 1_000;
        return new LockState(enabled, () -> now);
    }

    /** An app on the display that the user opened. */
    private static LockState open() {
        LockState state = state(true);
        state.started();
        state.ask(Question.OPEN);
        t.equal(state.answer(true), Question.OPEN, "confirmed");
        t.check(!state.locked(), "open");
        return state;
    }

    private static void process() {
        t.check(state(true).locked(), "starts locked when it is on");
        t.check(!state(false).locked(), "starts open when it is off");
        LockState off = state(false);
        off.started();
        off.stopped(false);
        off.started();
        t.check(!off.locked() && !off.enabled(), "never locks when it is off");
    }

    private static void leaving() {
        LockState state = open();
        state.stopped(false);
        t.check(state.locked(), "locked at once, before the user comes back");
        state.started();
        t.check(state.locked(), "coming back does not open it");
        state.stopped(false);
        state.started();
        t.check(state.locked(), "nor does a second time");
        // A stop without a start must not leave a count that keeps the app open.
        state = open();
        state.stopped(false);
        state.stopped(false);
        state.started();
        state.ask(Question.OPEN);
        state.answer(true);
        state.stopped(false);
        t.check(state.locked(), "an extra stop changes nothing");
    }

    private static void recreated() {
        LockState state = open();
        state.stopped(true);
        state.started();
        t.check(!state.locked(), "another language or density keeps it open");
        LockState locked = state(true);
        locked.started();
        locked.stopped(true);
        locked.started();
        t.check(locked.locked(), "and keeps it locked");
    }

    private static void scanner() {
        LockState state = open();
        // Android starts the new screen before it stops the old one.
        state.started();
        state.stopped(false);
        t.check(!state.locked(), "the scanner belongs to the app");
        now += LockState.GRACE_MS * 10;
        state.started();
        state.stopped(false);
        t.check(!state.locked(), "however long it is open");
        state.started();
        state.stopped(false);
        state.stopped(false);
        t.check(state.locked(), "leaving the scanner locks");
    }

    private static void expected() {
        LockState state = open();
        state.expect();
        state.stopped(false);
        t.check(!state.locked(), "a file picker keeps it open");
        now += LockState.GRACE_MS;
        state.started();
        state.returned();
        t.check(!state.locked(), "in the time for it");
        state.stopped(false);
        t.check(state.locked(), "once");

        state = open();
        state.expect();
        state.stopped(false);
        now += LockState.GRACE_MS + 1;
        state.started();
        t.check(state.locked(), "not longer");

        state = open();
        state.expect();
        state.returned();
        state.stopped(false);
        t.check(state.locked(), "a picker that did not open gives no time");

        state = state(true);
        state.started();
        state.expect();
        state.stopped(false);
        state.started();
        t.check(state.locked(), "a locked app stays locked");
    }

    private static void questions() {
        LockState state = state(true);
        state.started();
        t.equal(state.answer(true), null, "an answer without a question");
        t.check(state.locked(), "opens nothing");
        state.ask(Question.OPEN);
        state.stopped(false);
        state.started();
        t.equal(state.answer(false), null, "cancelled");
        t.check(state.locked(), "stays locked");
        t.equal(state.answer(true), null, "the question is used up");
        t.check(state.locked(), "stays locked again");
        state.ask(Question.OPEN);
        state.forget();
        t.equal(state.answer(true), null, "a forgotten question");
        t.check(state.locked(), "a new start of the app needs a new question");
        state.ask(Question.OPEN);
        state.ask(Question.OPEN);
        t.equal(state.answer(true), Question.OPEN, "the newest question");
        t.check(!state.locked(), "opens");
        state.stopped(false);
        t.check(state.locked(), "and the time for the question is over");
        for (Question question : Question.values()) t.equal(Question.of(question.word), question, "word");
        t.equal(Question.of("settings"), null, "unknown word");
    }

    private static void setting() {
        LockState state = state(false);
        state.started();
        state.ask(Question.TURN_ON);
        t.equal(state.answer(false), null, "not confirmed");
        t.check(!state.enabled(), "stays off");
        state.ask(Question.TURN_ON);
        t.equal(state.answer(true), Question.TURN_ON, "confirmed");
        t.check(state.enabled() && !state.locked(), "on, and the user goes on");
        state.setEnabled(true);
        t.check(!state.locked(), "the saved setting changes nothing");

        // The question took so long that the app locked behind it.
        state.ask(Question.TURN_OFF);
        state.stopped(false);
        now += LockState.GRACE_MS + 1;
        state.started();
        t.check(state.locked(), "locked behind the question");
        t.equal(state.answer(true), Question.TURN_OFF, "confirmed late");
        t.check(!state.locked() && state.enabled(), "open, and on until the setting is saved");
        state.setEnabled(false);
        state.stopped(false);
        t.check(!state.locked() && !state.enabled(), "off");
        state.setEnabled(true);
        state.setEnabled(false);
        t.check(!state.locked(), "turning it off opens the app");
    }
}
