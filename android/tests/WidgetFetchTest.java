package ir.aturzone.dshremote;

import static ir.aturzone.dshremote.FakeDshServer.object;

import ir.aturzone.dshremote.FakeDshServer.Fault;
import java.io.File;
import java.util.Arrays;

/** Host-JVM tests for the read of the session list that the home-screen widgets start. */
final class WidgetFetchTest {
    private static final TestCases t = new TestCases();
    private static final String LIST = "POST /api/session/list";
    private static final long NOW = 1_798_554_720_000L;

    public static void main(String[] args) {
        t.run("sessions", WidgetFetchTest::sessions);
        t.run("signed out", WidgetFetchTest::signedOut);
        t.run("failures", WidgetFetchTest::failures);
        t.finish();
    }

    private static WidgetFetch read(String base, File cookies) { return WidgetFetch.run(HarnessProfile.of(""), 3, base, cookies, () -> NOW); }

    private static void sessions() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().token("T").start()) {
            String base = server.base().toString();
            File cookies = TestCases.jar();
            // The client signed in and kept its cookie.
            new DshAdapter(3, new DshHttp(base, cookies), () -> NOW).open(server.tokenLink());
            server.onRpc("session/list", args -> object("items", Arrays.asList(
                    object("sessionId", "s1", "agentAvailable", true, "updatedAt", NOW, "running", true, "blank", false))));
            WidgetFetch read = read(base, cookies);
            t.equal(read.state, SessionSync.LIVE, "state");
            t.equal(read.failure, HarnessFailure.NONE, "failure");
            t.equal(read.batch.fetchedAt, NOW, "time");
            SessionMerge.State state = new SessionMerge.State(3, 0);
            SessionMerge.merge(state, read.batch);
            t.check(state.session("s1").running, "row");

            server.fault(LIST, Fault.status(502));
            WidgetFetch down = read(base, cookies);
            t.check(down.batch == null && !SessionSync.LIVE.equals(down.state), "no sessions after a failure: " + down.state);
        }
    }

    private static void signedOut() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().token("T").start()) {
            WidgetFetch read = read(server.base().toString(), TestCases.jar());
            t.equal(read.state, SessionSync.UNAUTHORIZED, "state");
            t.check(read.batch == null && HarnessFailure.needsSignIn(read.failure), "failure " + read.failure);
        }
    }

    private static void failures() throws Exception {
        String base;
        try (FakeDshServer server = FakeDshServer.builder().start()) { base = server.base().toString(); }
        t.equal(read(base, TestCases.jar()).state, SessionSync.OFFLINE, "nothing listens");
        t.check(read("not an address", TestCases.jar()).batch == null, "a damaged address");
        t.equal(WidgetFetch.failed(HarnessFailure.NONE).secureBase, "", "no new address");
    }
}
