package ir.aturzone.dshremote;

/** Host-JVM tests for when the home-screen widgets read a server. */
final class WidgetSyncTest {
    private static final TestCases t = new TestCases();
    private static final long MINUTE = 60_000L;

    public static void main(String[] args) {
        t.run("automatic reads", WidgetSyncTest::automatic);
        t.run("manual reads", WidgetSyncTest::manual);
        t.run("the app is shown", WidgetSyncTest::shown);
        t.finish();
    }

    private static void automatic() {
        t.check(!WidgetSync.begin(0, true, 0), "no server");
        t.check(WidgetSync.begin(1, false, 5 * MINUTE), "first read");
        t.check(!WidgetSync.running(1), "an automatic read is not shown");
        t.check(!WidgetSync.begin(1, true, 6 * MINUTE), "one read at a time");
        t.check(WidgetSync.begin(2, false, 6 * MINUTE), "another server");
        WidgetSync.end(1);
        WidgetSync.end(2);
        t.check(!WidgetSync.begin(1, false, 15 * MINUTE - 1), "too soon");
        t.check(WidgetSync.begin(1, false, 15 * MINUTE), "ten minutes later");
        WidgetSync.end(1);
    }

    private static void manual() {
        t.check(WidgetSync.begin(3, true, 0), "first read");
        t.check(WidgetSync.running(3), "shown");
        WidgetSync.hide(3);
        t.check(!WidgetSync.running(3), "no longer shown");
        t.check(!WidgetSync.begin(3, true, 1), "the slow read still runs");
        WidgetSync.end(3);
        t.check(WidgetSync.begin(3, true, 2), "the user does not wait ten minutes");
        WidgetSync.end(3);
        t.check(!WidgetSync.running(3), "ended");
    }

    private static void shown() {
        WidgetSync.appShown(true);
        t.check(!WidgetSync.begin(4, true, 0) && !WidgetSync.begin(4, false, 0), "the client reads the server itself");
        WidgetSync.appShown(false);
        t.check(WidgetSync.begin(4, false, 0), "the app was left");
        WidgetSync.end(4);
    }
}
