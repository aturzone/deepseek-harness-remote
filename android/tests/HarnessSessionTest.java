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
        t.run("follows an open session", HarnessSessionTest::chat);
        t.run("an open session over a loss", HarnessSessionTest::chatLoss);
        t.run("a session that cannot be opened", HarnessSessionTest::chatRefused);
        t.run("sends a message once", HarnessSessionTest::prompt);
        t.run("a message over a loss", HarnessSessionTest::promptLoss);
        t.run("a refused message", HarnessSessionTest::promptRefused);
        t.run("stops a turn", HarnessSessionTest::stop);
        t.run("requests of the open session", HarnessSessionTest::asks);
        t.run("requests over a loss", HarnessSessionTest::asksLoss);
        t.run("requests in the background", HarnessSessionTest::asksHidden);
        t.run("an answer that may be lost", HarnessSessionTest::answerLost);
        t.run("no permission for requests", HarnessSessionTest::asksRefused);
        t.run("messages of an earlier start", HarnessSessionTest::restored);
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
        final Deque<Integer> chats = new ArrayDeque<>();
        final Deque<Integer> prompts = new ArrayDeque<>();
        final Deque<Integer> cancels = new ArrayDeque<>();
        /** The calls for approvals and questions. */
        final List<String> requests = new ArrayList<>();
        final Deque<Integer> asks = new ArrayDeque<>();
        final Deque<Integer> answers = new ArrayDeque<>();
        Events events;
        ChatEvents chat;
        AskEvents ask;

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

        @Override public void openChat(String sessionId, ChatEvents next) throws HarnessException {
            calls.add("chat " + sessionId);
            fail(chats);
            chat = next;
        }

        @Override public void closeChat() { calls.add("closeChat"); }

        @Override public void openAsks(String sessionId, AskEvents next) throws HarnessException {
            requests.add("open " + sessionId);
            fail(asks);
            ask = next;
        }

        @Override public void closeAsks() { requests.add("close"); }

        @Override public void answer(Ask ask, Ask.Reply reply) throws HarnessException {
            requests.add("answer " + ask.id + " " + reply.code);
            fail(answers);
        }

        @Override public void prompt(String sessionId, String text, String requestId) throws HarnessException {
            calls.add("prompt " + sessionId + " " + text + " " + requestId);
            fail(prompts);
        }

        @Override public void cancel(String sessionId) throws HarnessException {
            calls.add("cancel " + sessionId);
            fail(cancels);
        }

        @Override public String address() { return "https://dsh.example/"; }

        int count(String call) { return (int) calls.stream().filter(call::equals).count(); }
    }

    private static final class Screen implements HarnessSession.Sink {
        final List<String> log = new ArrayList<>();
        int batches;
        int chats;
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

        @Override public void chatChanged() { chats++; }

        void expect(String... lines) {
            t.equal(log, Arrays.asList(lines), "events");
            log.clear();
        }
    }

    private static final class Rig {
        final Clock clock = new Clock();
        final Server server = new Server();
        final Screen screen = new Screen();
        final ChatRoom room = new ChatRoom(3, new TestCases.Kept());
        final AskRoom asks = new AskRoom(3);
        final HarnessSession session = new HarnessSession(server, room, asks, clock, screen, () -> clock.now);

        Rig connected() {
            session.start("");
            screen.log.clear();
            server.calls.clear();
            return this;
        }
    }

    private static SignIn ask(Step step, int failure) { return new SignIn(step, failure, ""); }

    private static ChatDecode.View says(boolean running, String text) {
        return new ChatDecode.View(Arrays.asList(ChatDecode.Entry.of("1", ChatDecode.USER, 1, text)), running, false,
                java.util.Collections.emptySet());
    }

    private static void chat() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        t.equal(rig.server.calls, Arrays.asList("chat s1"), "on the same connection");
        rig.server.chat.onChat(says(true, "Hi"));
        t.check(rig.room.take().contains("\tlive\t99\tr\t0\nR\t1\tu\t\t\tHi"), "transcript");
        int before = rig.screen.chats;
        rig.session.openChat("s1");
        t.equal(rig.server.count("chat s1"), 1, "one stream for a session");
        t.check(rig.screen.chats > before && rig.room.take().contains("Hi"), "the page comes again");
        HarnessAdapter.ChatEvents first = rig.server.chat;
        rig.session.openChat("s2");
        first.onChat(says(true, "late"));
        t.check(!rig.room.take().contains("late"), "an earlier session is ignored");
        rig.server.calls.clear();
        rig.session.closeChat("s1");
        t.equal(rig.server.count("closeChat"), 0, "not the open one");
        rig.session.closeChat("s2");
        t.equal(rig.server.count("closeChat"), 1, "back closes the stream");
        rig.server.chat.onChat(says(true, "late"));
        t.equal(rig.room.take(), null, "silent after back");
        rig.screen.expect();
    }

    private static void chatLoss() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.chat.onChat(says(true, "Hi"));
        rig.room.take();
        HarnessAdapter.ChatEvents old = rig.server.chat;
        rig.server.events.onDropped(HarnessFailure.CONNECT);
        t.check(rig.room.take().contains("\twait\t99\tr\t1\n"), "the rows stay");
        rig.clock.pass(1_000);
        t.equal(rig.server.count("chat s1"), 2, "followed again");
        old.onChat(says(true, "old"));
        rig.server.chat.onChat(says(false, "Hi there"));
        t.check(rig.room.take().contains("\tlive\t99\t\t0\nA\t1\t there"), "a new snapshot");
        rig.server.chat.onChatLost(HarnessFailure.SERVER);
        t.equal(rig.server.count("chat s1"), 2, "not at once");
        rig.clock.pass(1_000);
        t.equal(rig.server.count("chat s1"), 3, "a stream of its own can fail");
        t.equal(rig.server.count("follow"), 1, "without a new connection");
        rig.session.foreground(false);
        rig.clock.pass(HarnessSession.BACKGROUND_MS);
        rig.session.foreground(true);
        t.equal(rig.server.count("chat s1"), 4, "back from the background");
    }

    private static void chatRefused() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.chat.onChatLost(HarnessFailure.REJECTED);
        t.check(rig.room.take().contains("\tfailed\t20\t"), "reported");
        rig.clock.pass(100_000);
        t.equal(rig.server.count("chat s1"), 1, "waits for the user");
        rig.session.openChat("s1");
        t.equal(rig.server.count("chat s1"), 2, "tries again");
        for (int i = 0; i < 10; i++) {
            rig.server.chat.onChatLost(HarnessFailure.SERVER);
            rig.clock.pass(31_000);
        }
        t.equal(rig.server.count("chat s1"), 2 + HarnessSession.CHAT_TRIES, "gives up");
        t.check(rig.room.take().contains("\tfailed\t19\t"), "and says so");
    }

    private static void prompt() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.calls.clear();
        rig.session.prompt("s1", "Go", "r1");
        rig.session.prompt("s1", "Go", "r1");
        t.equal(rig.server.calls, Arrays.asList("prompt s1 Go r1"), "once for each id");
        t.check(rig.room.take().contains("R\tr1\tu\tq\t\tGo"), "accepted");
    }

    private static void promptLoss() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.prompts.add(HarnessFailure.TIMEOUT);
        rig.server.prompts.add(HarnessFailure.SERVER);
        rig.session.prompt("s1", "Go", "r1");
        t.check(rig.room.take().contains("R\tr1\tu\tpw\t\tGo"), "still waiting");
        rig.session.closeChat("s1");
        rig.clock.pass(10_000);
        t.equal(rig.server.count("prompt s1 Go r1"), 3, "the same id until it is accepted, also after leaving");
        rig.server.prompts.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.PASSWORD, HarnessFailure.NONE));
        rig.session.prompt("s1", "Third", "r3");
        rig.session.signIn("ada", "pw");
        rig.clock.pass(10_000);
        t.equal(rig.server.count("prompt s1 Third r3"), 2, "kept over a new sign-in");
        for (int i = 0; i < 20; i++) rig.server.prompts.add(HarnessFailure.SIGN_IN);
        rig.session.prompt("s1", "Fourth", "r4");
        t.equal(rig.server.count("prompt s1 Fourth r4"), HarnessSession.CHAT_TRIES, "no endless sign-in");
    }

    private static void promptRefused() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.prompts.add(HarnessFailure.REJECTED);
        rig.session.prompt("s1", "Go", "r1");
        t.check(rig.room.take().contains("R\tr1\tu\tx\t20\tGo"), "the text stays");
        rig.clock.pass(100_000);
        t.equal(rig.server.count("prompt s1 Go r1"), 1, "not sent again by itself");
        rig.session.promptAgain("r1");
        t.equal(rig.server.count("prompt s1 Go r1"), 2, "sent again with the same id");
        for (int i = 0; i < HarnessSession.CHAT_TRIES; i++) rig.server.prompts.add(HarnessFailure.SERVER);
        rig.session.prompt("s1", "Two", "r2");
        rig.clock.pass(100_000);
        t.check(rig.room.take().contains("R\tr2\tu\txu\t19\tTwo"), "gives up in the end");
    }

    private static void stop() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.chat.onChat(says(true, "Hi"));
        rig.session.stop("s1");
        t.equal(rig.server.count("cancel s1"), 1, "sent");
        t.check(rig.room.take().contains("\trs\t"), "stopping");
        rig.server.chat.onChat(says(false, "Hi"));
        t.check(rig.room.take().contains("\tlive\t99\t\t1"), "stopped");
        rig.server.chat.onChat(says(true, "Hi"));
        rig.server.cancels.add(HarnessFailure.REJECTED);
        rig.session.stop("s1");
        t.check(rig.room.take().contains("\tlive\t99\tr\t1"), "can be tried again after a failure");
        rig.session.stop("s1");
        t.check(rig.room.take().contains("\trs\t"), "stopping again");
        rig.clock.pass(HarnessSession.STOP_MS);
        t.check(rig.room.take().contains("\tr\t"), "nothing happened: can be tried again");
        rig.screen.expect();
    }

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

    private static Ask approval(String id) { return DshAsks.ask(AskRoomTest.approval(id, "s1", "c1")); }

    /** A connection whose session s1 is open and names one approval. */
    private static Rig asked() {
        Rig rig = new Rig().connected();
        rig.session.openChat("s1");
        rig.server.ask.onAsksReady();
        rig.server.ask.onAsk(approval("e1"));
        rig.server.requests.clear();
        return rig;
    }

    private static String page(Rig rig) { return rig.asks.take(callId -> null); }

    private static void asks() {
        Rig rig = new Rig().connected();
        t.equal(rig.server.requests, Arrays.asList(), "not without a session");
        rig.session.openChat("s1");
        rig.session.openChat("s1");
        t.equal(rig.server.requests, Arrays.asList("open s1"), "one subscription");
        rig.server.ask.onAsksReady();
        rig.server.ask.onAsk(approval("e1"));
        rig.server.ask.onAsk(approval("e2"));
        rig.session.answer("s1", "e1", "y");
        rig.session.answer("s1", "e1", "y");
        rig.session.answer("s1", "e1", "n");
        t.equal(rig.server.requests, Arrays.asList("open s1", "answer e1 y"), "one answer");
        t.check(page(rig).contains("\te1\ta\td\t"), "answered");
        rig.server.ask.onAskEnded("e2");
        t.check(page(rig).contains("\te2\ta\te\t"), "ended");
        rig.session.answer("s1", "e2", "y");
        t.equal(rig.server.requests.size(), 2, "no answer to a request that ended");
        rig.clock.pass(HarnessSession.ANSWERED_MS);
        t.check(!page(rig).contains("\te1\t"), "gone after a while");
        rig.clock.pass(HarnessSession.ENDED_MS);
        t.equal(page(rig), "Q1\t3\ts1\ton\t99\t\n", "both");
        HarnessAdapter.AskEvents old = rig.server.ask;
        rig.session.openChat("s2");
        t.equal(rig.server.requests.get(2), "open s2", "follows the open session");
        old.onAsk(approval("e3"));
        t.check(!page(rig).contains("e3"), "an earlier session is ignored");
        rig.session.closeChat("s2");
        t.equal(rig.server.requests.get(3), "close", "closed with the session");
        t.equal(rig.server.requests.size(), 4, "once");
        t.equal(page(rig), null, "silent");
    }

    private static void asksLoss() {
        Rig rig = asked();
        rig.server.ask.onAsk(approval("e2"));
        HarnessAdapter.AskEvents old = rig.server.ask;
        rig.server.events.onDropped(HarnessFailure.CONNECT);
        t.check(page(rig).startsWith("Q1\t3\ts1\toff") , "off");
        rig.session.answer("s1", "e1", "y");
        t.equal(rig.server.requests, Arrays.asList(), "no answer without a connection");
        rig.clock.pass(1_000);
        t.equal(rig.server.requests, Arrays.asList("open s1"), "again with the connection");
        old.onAskEnded("e1");
        rig.server.ask.onAsksReady();
        rig.server.ask.onAsk(approval("e1"));
        rig.clock.pass(HarnessSession.SETTLE_MS);
        String page = page(rig);
        t.check(page.contains("\te1\ta\to\t") && page.contains("\te2\ta\te\t"), "one still waits: " + page);
        rig.session.answer("s1", "e1", "n");
        t.equal(rig.server.requests, Arrays.asList("open s1", "answer e1 n"), "and gets one answer");
        rig.server.requests.clear();
        for (int i = 0; i < 10; i++) {
            rig.server.ask.onAsksLost(HarnessFailure.SERVER);
            rig.clock.pass(31_000);
        }
        t.equal(rig.server.requests.size(), HarnessSession.CHAT_TRIES, "a stream of its own can fail");
        t.check(page(rig).startsWith("Q1\t3\ts1\tfailed\t19"), "and it says so");
        t.equal(rig.server.count("chat s1"), 2, "the transcript goes on");
    }

    private static void asksHidden() {
        Rig rig = asked();
        rig.session.foreground(false);
        t.equal(rig.server.requests, Arrays.asList("close"), "closed at once");
        rig.session.answer("s1", "e1", "y");
        rig.session.openChat("s1");
        t.equal(rig.server.requests, Arrays.asList("close"), "nothing while nobody sees it");
        rig.session.foreground(true);
        t.equal(rig.server.requests, Arrays.asList("close", "open s1"), "back");
        rig.session.foreground(false);
        rig.clock.pass(HarnessSession.BACKGROUND_MS);
        rig.server.requests.clear();
        rig.session.foreground(true);
        t.equal(rig.server.requests, Arrays.asList("open s1"), "with a new connection");
    }

    private static void answerLost() {
        Rig rig = asked();
        rig.server.answers.add(HarnessFailure.TIMEOUT);
        rig.session.answer("s1", "e1", "y");
        t.check(page(rig).contains("\te1\ta\tc\t4\t"), "not known");
        rig.clock.pass(1_000);
        t.equal(rig.server.requests, Arrays.asList("answer e1 y", "open s1"), "never sent again by itself");
        rig.server.ask.onAsksReady();
        rig.clock.pass(HarnessSession.SETTLE_MS);
        t.check(page(rig).contains("\te1\ta\te\t"), "it arrived");

        rig = asked();
        rig.server.answers.add(HarnessFailure.REJECTED);
        rig.session.answer("s1", "e1", "y");
        t.equal(rig.server.requests, Arrays.asList("answer e1 y", "open s1"), "the server has the last word");
        rig.server.ask.onAsksReady();
        rig.server.ask.onAsk(approval("e1"));
        t.check(page(rig).contains("\te1\ta\to\t20\t"), "open again, with the reason");
        rig.server.answers.add(HarnessFailure.SIGN_IN);
        rig.server.opens.add(ask(Step.PASSWORD, HarnessFailure.NONE));
        rig.session.answer("s1", "e1", "y");
        rig.screen.expect("connecting", "step password", "unauthorized 11");
    }

    private static void asksRefused() {
        Rig rig = new Rig().connected();
        rig.server.asks.add(HarnessFailure.REJECTED);
        rig.session.openChat("s1");
        t.check(page(rig).startsWith("Q1\t3\ts1\tfailed\t20"), "the screen shows the way to the web view");
        rig.clock.pass(100_000);
        t.equal(rig.server.requests, Arrays.asList("open s1"), "waits for the user");
        rig.server.chat.onChat(says(false, "Hi"));
        rig.session.openChat("s1");
        t.equal(rig.server.requests, Arrays.asList("open s1", "open s1"), "opening again tries again");
    }

    private static void restored() {
        Rig rig = new Rig();
        rig.server.lists.add(HarnessFailure.CONNECT);
        rig.room.restore(Arrays.asList(new ChatRoom.Saved("r1", "s1", "Go", ChatRoom.SENDING, HarnessFailure.NONE, 3, rig.clock.now),
                new ChatRoom.Saved("r2", "s2", "No", ChatRoom.REFUSED, HarnessFailure.REJECTED, 0, rig.clock.now)), rig.clock.now);
        rig.session.start("");
        t.equal(rig.server.count("prompt s1 Go r1"), 0, "no connection yet");
        for (int i = 0; i < 9; i++) rig.server.prompts.add(HarnessFailure.SERVER);
        rig.clock.pass(100_000);
        t.equal(rig.server.count("prompt s1 Go r1"), 2, "the same id, and the tries of before count");
        t.equal(rig.server.count("prompt s2 No r2"), 0, "a refused one waits for the user");
        rig.server.prompts.clear();
        rig.session.promptAgain("r1");
        t.equal(rig.server.count("prompt s1 Go r1"), 3, "again");
    }
}
