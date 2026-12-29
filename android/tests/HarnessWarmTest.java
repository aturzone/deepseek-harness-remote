package ir.aturzone.dshremote;

import java.util.Arrays;

/** Host-JVM tests for the connection that is made before the user opens the server. */
public final class HarnessWarmTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("when to connect ahead", HarnessWarmTest::plan);
        t.run("a connection that the user made", HarnessWarmTest::loud);
        t.run("a quiet one until the user opens it", HarnessWarmTest::quiet);
        t.run("a server that wants a sign-in", HarnessWarmTest::signIn);
        t.run("a server that can't be reached", HarnessWarmTest::unreachable);
        t.finish();
    }

    private static void plan() {
        HarnessWarm.Plan plan = new HarnessWarm.Plan();
        t.check(!plan.starts(true, false), "nothing wanted");
        plan.want(3, "https://a/");
        t.check(plan.starts(true, false), "wanted");
        t.check(!plan.starts(true, true), "never a second connection");
        t.check(!plan.starts(false, false), "not behind another app or a web page");
        t.check(plan.starts(true, false), "again when the app is back");
        plan.want(4, "https://b/");
        t.equal(plan.id() + plan.base(), "4https://b/", "the last server");
        plan.drop();
        t.check(!plan.starts(true, false), "cancelled");
    }

    private static void loud() {
        HarnessWarm warm = new HarnessWarm(false);
        t.check(warm.auth(HarnessAdapter.Step.PASSWORD, "a") && warm.sync(SessionSync.OFFLINE, "s"), "everything is shown");
        t.check(warm.borrow() && !warm.over(), "it can ask the web view and goes on");
        t.equal(warm.adopt(), null, "nothing to take over");
    }

    private static void quiet() {
        HarnessWarm warm = new HarnessWarm(true);
        t.check(!warm.auth(HarnessAdapter.Step.CHECKING, "a1") && !warm.sync(SessionSync.CONNECTING, "s1"), "nothing is shown");
        t.check(!warm.auth(HarnessAdapter.Step.READY, "a2") && !warm.sync(SessionSync.LIVE, "s2"), "nor this");
        t.check(warm.quiet() && !warm.over(), "goes on");
        t.equal(Arrays.toString(warm.adopt()), "[a2, s2]", "the last state");
        t.check(!warm.quiet() && warm.sync(SessionSync.OFFLINE, "s3") && !warm.over(), "from now on like any other");
        t.equal(warm.adopt(), null, "once");
        t.equal(Arrays.toString(new HarnessWarm(true).adopt()), "[null, null]", "before its first state");
    }

    private static void signIn() {
        for (HarnessAdapter.Step step : new HarnessAdapter.Step[] {HarnessAdapter.Step.PASSWORD, HarnessAdapter.Step.LINK,
                HarnessAdapter.Step.PAIRING, HarnessAdapter.Step.FAILED}) {
            HarnessWarm warm = new HarnessWarm(true);
            t.check(!warm.auth(step, "a") && warm.over(), "over at once: " + step);
            t.equal(warm.adopt(), null, "the user gets a new connection: " + step);
        }
        HarnessWarm warm = new HarnessWarm(true);
        t.check(!warm.borrow() && warm.over(), "the sign-in of the web view is not taken without the user");
    }

    private static void unreachable() {
        for (String state : new String[] {SessionSync.OFFLINE, SessionSync.ERROR, SessionSync.UNAUTHORIZED}) {
            HarnessWarm warm = new HarnessWarm(true);
            warm.sync(SessionSync.LIVE, "s1");
            t.check(!warm.sync(state, "s2") && warm.over(), "no second try: " + state);
            t.equal(warm.adopt(), null, "the user gets a new connection: " + state);
        }
    }
}
