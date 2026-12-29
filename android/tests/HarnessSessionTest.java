package ir.aturzone.dshremote;

import ir.aturzone.dshremote.HarnessAdapter.SignIn;
import ir.aturzone.dshremote.HarnessAdapter.Step;
import ir.aturzone.dshremote.HarnessFailure.HarnessException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/** Host-JVM tests for the connection state machine, with a scripted adapter and a manual clock. */
public final class HarnessSessionTest {
    private static final TestCases t = new TestCases();

    public static void main(String[] args) {
        t.run("connects with saved cookies", HarnessSessionTest::saved);
        t.run("asks for a password", HarnessSessionTest::password);
        t.run("keeps the form when the network fails", HarnessSessionTest::passwordOffline);
        t.run("redeems a login link once", HarnessSessionTest::link);
        t.run("takes over a web sign-in", HarnessSessionTest::borrow);
        t.run("retries with longer pauses", HarnessSessionTest::backoff);
        t.run("does not retry a bad certificate", HarnessSessionTest::certificate);
        t.run("connects again after a loss", HarnessSessionTest::loss);
        t.run("ignores an earlier connection", HarnessSessionTest::stale);
        t.run("signed out while connected", HarnessSessionTest::expired);
        t.run("works without live updates", HarnessSessionTest::noStream);
        t.run("collects updates", HarnessSessionTest::batches);
        t.run("reads the list again", HarnessSessionTest::lists);
        t.run("background", HarnessSessionTest::background);
        t.run("creates a session", HarnessSessionTest::create);
        t.run("closing is silent", HarnessSessionTest::close);
        t.finish();
    }

    /** Runs tasks at once, unless one is running; delayed tasks wait for {@link #pass}. */
    private static final class Clock implements HarnessSession.Timer {
        private static final class Due {
            final long at;
            final Runnable task;

            Due(long at, Runnable task) {
                this.at = at;
                this.task = task;
            }
        }

        long now = 1_000_000;
        private final Deque<Runnable> queue = new ArrayDeque<>();
        private final List<Due> later = new ArrayList<>();
        private boolean busy;

        @Override public void run(Runnable task) {
            queue.add(task);
            if (busy) return;
            busy = true;
            while (!queue.isEmpty()) queue.remove().run();
            busy = false;
        }

        @Override public void later(long delayMs, Runnable task) { later.add(new Due(now + delayMs, task)); }

        void pass(long ms) {
            long end = now + ms;
            while (true) {
                Due next = later.stream().filter(due -> due.at <= end).min(Comparator.comparingLong(due -> due.at)).orElse(null);
                if (next == null) break;
                later.remove(next);
                now = Math.max(now, next.at);
                run(next.task);
            }
            now = end;
        }
    }

    /** Answers from a script; an empty script means success. Records the calls. */
    private static final class Server implements HarnessAdapter {
        final List<String> calls = new ArrayList<>();
        final Deque<Object> opens = new ArrayDeque<>();
        final Deque<Integer> lists = new ArrayDeque<>();
        final Deque<Integer> follows = new ArrayDeque<>();
        final Deque<Integer> creates = new ArrayDeque<>();
        Events events;

        private SignIn answer() throws HarnessException {
            Object next = opens.isEmpty() ? new SignIn(Step.READY, HarnessFailure.NONE, "") : opens.remove();
            if (next instanceof Integer) throw new HarnessException((Integer) next, "");
            return (SignIn) next;
        }

        private static void fail(Deque<Integer> script) throws HarnessException {
            if (!script.isEmpty()) {
                int failure = script.remove();
                if (failure != HarnessFailure.NONE) throw new HarnessException(failure, "");
            }
        }

        @Override public SignIn open(String link) throws HarnessException {
            calls.add("open" + (link.isEmpty() ? "" : " link"));
            return answer();
        }

        @Override public SignIn signIn(String user, String password) throws HarnessException {
            calls.add("signIn " + user);
            return answer();
        }

        @Override public SessionMerge.Batch sessions() throws HarnessException {
            calls.add("list");
            fail(lists);
            return new SessionMerge.Batch(3);
        }

        @Override public String create(String workspaceId) throws HarnessException {
            calls.add("create " + workspaceId);
            fail(creates);
            return "new-1";
        }

        @Override public void follow(Events next) throws HarnessException {
            calls.add("follow");
            fail(follows);
            events = next;
        }

        @Override public void unfollow() { }

        @Override public String address() { return "https://dsh.example/"; }

        int count(String call) { return (int) calls.stream().filter(call::equals).count(); }
    }

    private static final class Screen implements HarnessSession.Sink {
        final List<String> log = new ArrayList<>();
        int batches;
        boolean web;
        boolean online = true;

        @Override public void step(Step step, int failure, String detail) {
            log.add("step " + step.wire() + (failure == HarnessFailure.NONE ? "" : " " + failure));
        }

        @Override public void sync(String state, int failure, long okAt) {
            log.add(state + (failure == HarnessFailure.NONE ? "" : " " + failure));
        }

        @Override public void batches(List<SessionMerge.Batch> list) { batches += list.size(); }

        @Override public void created(String sessionId, int failure) { log.add("created " + sessionId + " " + failure); }

        @Override public boolean borrow() { return web; }

        @Override public boolean online() { return online; }

        @Override public void address(String base) { }

        void expect(String... lines) {
            t.equal(log, Arrays.asList(lines), "events");
            log.clear();
        }
    }

    private static final class Rig {
        final Clock clock = new Clock();
        final Server server = new Server();
        final Screen screen = new Screen();
        final HarnessSession session = new HarnessSession(server, clock, screen, () -> clock.now);

        Rig connected() {
            session.start("");
            screen.log.clear();
            server.calls.clear();
            return this;
        }
    }

    private static SignIn ask(Step step, int failure) { return new SignIn(step, failure, ""); }

    private static void saved() {
        Rig rig = new Rig();
        rig.session.start("");
        rig.screen.expect("step checking", "connecting", "step ready", "live");
        t.equal(rig.server.calls, Arrays.asList("list", "follow"), "no sign-in page needed");
        t.equal(rig.screen.batches, 1, "list stored");
    }

    private static void password() {
        Rig rig = new Rig();
        rig.server.lists.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.PASSWORD, HarnessFailure.NONE));
        rig.session.start("");
        rig.screen.expect("step checking", "connecting", "step password", "unauthorized 11");
        rig.server.opens.add(ask(Step.PASSWORD, HarnessFailure.WRONG_PASSWORD));
        rig.session.signIn("ada", "no");
        rig.screen.expect("step password 10", "unauthorized 10");
        rig.session.signIn("ada", "pw");
        rig.screen.expect("step ready", "live");
        rig.clock.pass(600_000);
        t.equal(rig.server.count("signIn ada"), 2, "never sent again by itself");
    }

    private static void passwordOffline() {
        Rig rig = new Rig();
        rig.server.lists.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.PASSWORD, HarnessFailure.NONE));
        rig.session.start("");
        rig.screen.log.clear();
        rig.server.opens.add(HarnessFailure.TIMEOUT);
        rig.session.signIn("ada", "pw");
        rig.screen.expect("step password 4", "unauthorized 4");
        rig.session.networkAvailable();
        rig.session.foreground(false);
        rig.session.foreground(true);
        rig.screen.expect();
    }

    private static void link() {
        Rig rig = new Rig();
        rig.server.lists.add(HarnessFailure.CONNECT);
        rig.session.start("https://dsh.example/?token=T");
        rig.screen.expect("step checking", "connecting", "step failed 3", "offline 3");
        rig.clock.pass(1_000);
        rig.screen.expect("step checking", "connecting", "step ready", "live");
        t.equal(rig.server.calls, Arrays.asList("open link", "list", "list", "follow"), "the link is sent once");
        rig = new Rig();
        rig.server.opens.add(ask(Step.LINK, HarnessFailure.LINK_USED));
        rig.session.start("https://dsh.example/?token=T");
        rig.screen.expect("step checking", "connecting", "step link 12", "unauthorized 12");
        rig.clock.pass(600_000);
        t.equal(rig.server.calls.size(), 1, "waits for the user");
    }

    private static void borrow() {
        Rig rig = new Rig();
        rig.server.lists.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.LINK, HarnessFailure.SIGN_IN));
        rig.session.start("");
        rig.screen.log.clear();
        rig.screen.web = true;
        rig.server.lists.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.LINK, HarnessFailure.SIGN_IN));
        rig.session.refresh();
        rig.screen.expect("step checking", "connecting", "step ready", "live");
    }

    private static void backoff() {
        Rig rig = new Rig();
        rig.screen.online = false;
        for (int i = 0; i < 20; i++) rig.server.lists.add(HarnessFailure.HOST_LOOKUP);
        rig.session.start("");
        rig.screen.expect("step checking", "connecting", "step failed 1", "offline 1");
        long[] pauses = {1_000, 2_000, 5_000, 15_000, 30_000, 30_000};
        for (int i = 0; i < pauses.length; i++) {
            rig.clock.pass(pauses[i] - 1);
            t.equal(rig.server.count("list"), i + 1, "waits before try " + (i + 2));
            rig.clock.pass(1);
            t.equal(rig.server.count("list"), i + 2, "try " + (i + 2));
        }
        rig.server.lists.clear();
        rig.screen.online = true;
        rig.screen.log.clear();
        rig.session.networkAvailable();
        rig.screen.expect("step checking", "connecting", "step ready", "live");
        rig.session.networkAvailable();
        rig.screen.expect();
    }

    private static void certificate() {
        Rig rig = new Rig();
        rig.server.lists.add(HarnessFailure.TLS);
        rig.session.start("");
        rig.screen.expect("step checking", "connecting", "step failed 5", "error 5");
        rig.clock.pass(600_000);
        t.equal(rig.server.calls, Arrays.asList("list"), "one try");
        rig.session.refresh();
        rig.screen.expect("step checking", "connecting", "step ready", "live");
    }

    private static void loss() {
        Rig rig = new Rig().connected();
        rig.clock.pass(HarnessSession.STEADY_MS);
        rig.server.lists.add(HarnessFailure.TIMEOUT);
        rig.server.events.onDropped(HarnessFailure.CONNECT);
        rig.screen.expect("connecting 3");
        rig.clock.pass(1_000);
        rig.screen.expect("connecting", "offline 4");
        rig.clock.pass(2_000);
        rig.screen.expect("connecting", "step ready", "live");
        // A connection that keeps breaking does not start over with the shortest pause.
        rig.server.events.onDropped(HarnessFailure.CONNECT);
        rig.screen.log.clear();
        rig.clock.pass(4_999);
        rig.screen.expect();
        rig.clock.pass(1);
        rig.screen.expect("connecting", "step ready", "live");
    }

    private static void stale() {
        Rig rig = new Rig().connected();
        HarnessAdapter.Events old = rig.server.events;
        old.onDropped(HarnessFailure.CONNECT);
        rig.session.refresh();
        rig.screen.log.clear();
        int before = rig.screen.batches;
        old.onDropped(HarnessFailure.CONNECT);
        rig.clock.pass(20_000);
        rig.screen.expect();
        t.equal(rig.screen.batches, before, "no extra list");
    }

    private static void expired() {
        Rig rig = new Rig().connected();
        rig.server.lists.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.PASSWORD, HarnessFailure.NONE));
        int before = rig.screen.batches;
        rig.session.refresh();
        rig.screen.expect("connecting", "step password", "unauthorized 11");
        t.equal(rig.screen.batches, before, "cached rows are not touched");
    }

    private static void noStream() {
        Rig rig = new Rig();
        rig.server.follows.add(HarnessFailure.SIGN_IN);
        rig.session.start("");
        rig.screen.expect("step checking", "connecting", "step ready", "error 19");
        t.equal(rig.screen.batches, 1, "the list is there");
        rig.clock.pass(1_000);
        rig.screen.expect("connecting", "step ready", "live");
    }

    private static SessionMerge.Batch finished() {
        SessionMerge.Batch batch = new SessionMerge.Batch(3);
        batch.status = new SessionMerge.StatusUpdate();
        batch.status.mode = SessionMerge.STATUS_CHANGED;
        return batch;
    }

    private static void batches() {
        Rig rig = new Rig().connected();
        int before = rig.screen.batches;
        for (int i = 0; i < 5; i++) rig.server.events.onBatch(new SessionMerge.Batch(3));
        t.equal(rig.screen.batches, before, "waits");
        rig.clock.pass(HarnessSession.BATCH_MS);
        t.equal(rig.screen.batches, before + 5, "one delivery");
        rig.server.events.onBatch(new SessionMerge.Batch(3));
        rig.server.events.onDropped(HarnessFailure.CONNECT);
        t.equal(rig.screen.batches, before + 6, "the last update before a loss counts");
    }

    private static void lists() {
        Rig rig = new Rig().connected();
        for (int i = 0; i < 4; i++) rig.server.events.onStale();
        rig.clock.pass(HarnessSession.LIST_GAP_MS - 1);
        t.equal(rig.server.count("list"), 0, "not twice within the gap");
        rig.clock.pass(1);
        t.equal(rig.server.count("list"), 1, "once");
        rig.clock.pass(HarnessSession.LIST_GAP_MS);
        rig.server.events.onBatch(finished());
        rig.clock.pass(HarnessSession.BATCH_MS + HarnessSession.LIST_SOON_MS);
        t.equal(rig.server.count("list"), 2, "after a finished turn");
        rig.clock.pass(2 * HarnessSession.LIST_AGE_MS);
        t.equal(rig.server.count("list"), 3, "from time to time");
        rig.screen.log.clear();
        rig.server.lists.add(HarnessFailure.SERVER);
        rig.session.refresh();
        rig.session.refresh();
        rig.screen.expect("error 19", "live");
    }

    private static void background() {
        Rig rig = new Rig().connected();
        rig.session.foreground(false);
        rig.clock.pass(HarnessSession.BACKGROUND_MS - 1);
        rig.session.foreground(true);
        rig.clock.pass(HarnessSession.BACKGROUND_MS);
        rig.screen.expect();
        rig.session.foreground(false);
        rig.clock.pass(HarnessSession.BACKGROUND_MS);
        rig.clock.pass(3_600_000);
        t.equal(rig.server.calls, Arrays.asList(), "no work in the background");
        rig.session.foreground(true);
        rig.screen.expect("connecting", "step ready", "live");

        rig.session.foreground(false);
        rig.server.events.onDropped(HarnessFailure.CONNECT);
        rig.clock.pass(3_600_000);
        rig.screen.log.clear();
        rig.session.foreground(true);
        rig.screen.expect("connecting", "step ready", "live");
    }

    private static void create() {
        Rig rig = new Rig().connected();
        rig.session.create("w1");
        rig.screen.expect("created new-1 99", "live");
        t.equal(rig.server.calls, Arrays.asList("create w1", "list"), "the list follows");
        rig.server.creates.add(HarnessFailure.REJECTED);
        rig.session.create("w1");
        rig.screen.expect("created  20");
    }

    private static void close() {
        Rig rig = new Rig().connected();
        HarnessAdapter.Events events = rig.server.events;
        rig.session.close();
        events.onBatch(new SessionMerge.Batch(3));
        events.onDropped(HarnessFailure.CONNECT);
        rig.session.refresh();
        rig.clock.pass(3_600_000);
        rig.screen.expect();
        t.equal(rig.server.calls, Arrays.asList(), "no more calls");
    }
}
