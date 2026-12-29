package ir.aturzone.dshremote;

import static ir.aturzone.dshremote.FakeDshServer.object;

import ir.aturzone.dshremote.FakeDshServer.Fault;
import ir.aturzone.dshremote.HarnessAdapter.SignIn;
import ir.aturzone.dshremote.HarnessAdapter.Step;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Host-JVM tests for the DSH adapter: decoding, sign-in steps, failures and live updates. */
public final class DshAdapterTest {
    private static final TestCases t = new TestCases();
    private static final String LIST = "POST /api/session/list";
    private static final long NOW = 1_798_554_720_000L;

    public static void main(String[] args) {
        t.run("session list", DshAdapterTest::sessionList);
        t.run("workspace frames", DshAdapterTest::workspaceFrames);
        t.run("status frames", DshAdapterTest::statusFrames);
        t.run("title frames", DshAdapterTest::titleFrames);
        t.run("frames from a newer DSH", DshAdapterTest::unknownFrames);
        t.run("gateway password", DshAdapterTest::gateway);
        t.run("login links", DshAdapterTest::links);
        t.run("failure codes", DshAdapterTest::failures);
        t.run("unreachable server", DshAdapterTest::unreachable);
        t.run("create", DshAdapterTest::create);
        t.run("live updates", DshAdapterTest::live);
        t.run("lost updates", DshAdapterTest::lost);
        t.run("refused updates", DshAdapterTest::refused);
        t.run("an open session", DshAdapterTest::chat);
        t.run("messages and stop", DshAdapterTest::prompt);
        t.run("approvals and questions", DshAdapterTest::requests);
        t.finish();
    }

    private static Map<String, Object> summary(String id, Object... more) {
        Map<String, Object> out = object("agentAvailable", true, "sessionId", id, "updatedAt", NOW, "running", false, "blank", false);
        out.putAll(object(more));
        return out;
    }

    private static Map<String, Object> title(Object title) {
        return object("kind", "cached", "asOfSeq", 7L, "values", object("title", title));
    }

    private static SessionMerge.State state(SessionMerge.Batch... batches) {
        SessionMerge.State state = new SessionMerge.State(3, 0);
        for (SessionMerge.Batch batch : batches) SessionMerge.merge(state, batch);
        return state;
    }

    private static void sessionList() {
        SessionMerge.Batch batch = DshDecode.sessions(3, Arrays.asList(
                summary("s1", "projections", title("Fix login"), "cwd", "/w", "running", true),
                summary("s2", "projections", title(null), "blank", true),
                summary("s3", "origin", "subagent", "parentSessionId", "s1"),
                summary("bad id"), "noise"), NOW);
        t.equal(batch.fetchedAt, NOW, "time");
        SessionMerge.State state = state(batch);
        t.equal(state.sessions.size(), 3, "rows");
        t.equal(state.session("s1").title, "Fix login", "title");
        t.equal(state.session("s1").titleAsOf, 7L, "title order");
        t.check(state.session("s1").running && !state.session("s2").running, "running");
        t.check(state.session("s2").blank, "blank");
        t.equal(state.session("s3").origin, "subagent", "origin");
        t.equal(state.session("s3").parentId, "s1", "parent");

        // A list without projections says nothing about titles, and a list without a session removes it.
        SessionMerge.merge(state, DshDecode.sessions(3, Collections.singletonList(summary("s1")), NOW));
        t.equal(state.session("s1").title, "Fix login", "title kept");
        t.equal(state.sessions.size(), 1, "gone rows");
    }

    private static Map<String, Object> workspace(String id, String title, String... sessions) {
        return object("workspaceId", id, "defaultEnvironmentId", "e", "path", "/home/u/" + id, "title", title,
                "sessionIds", Arrays.asList(sessions), "createdAt", "2026-12-01T00:00:00Z", "updatedAt", "2026-12-02T00:00:00Z");
    }

    private static Map<String, Object> baseline(Object... workspaces) {
        return object("type", "baseline", "value", object("items", Arrays.asList(workspaces), "environments",
                Collections.emptyList(), "pinnedSessionIds", Collections.singletonList("s2"),
                "archivedSessionIds", Collections.singletonList("s3")));
    }

    private static SessionMerge.Batch frame(String endpoint, Object value) { return DshDecode.item(3, endpoint, value); }

    private static void workspaceFrames() {
        String follow = DshClient.STREAM_WORKSPACES;
        SessionMerge.State state = state(frame(follow, baseline(workspace("w1", "One", "s1", "s2"), workspace("w2", "Two", "s3"))));
        t.equal(state.workspace("w1").title, "One", "title");
        t.equal(state.session("s2").workspaceId, "w1", "membership");
        t.check(state.session("s2").pinned && state.session("s3").archived, "flags");
        SessionMerge.merge(state, frame(follow, object("type", "upsert", "workspace", workspace("w3", "Three", "s4"))));
        t.equal(state.session("s4").workspaceId, "w3", "upsert");
        SessionMerge.merge(state, frame(follow, object("type", "order", "workspaceIds", Arrays.asList("w3", "w2", "w1"))));
        t.equal(state.workspace("w3").position, 0, "order");
        SessionMerge.merge(state, frame(follow, object("type", "remove", "workspaceId", "w2")));
        t.equal(state.workspace("w2"), null, "remove");
        SessionMerge.merge(state, frame(follow, object("type", "pinned", "pinnedSessionIds", Collections.emptyList())));
        t.check(!state.session("s2").pinned, "unpinned");
        SessionMerge.merge(state, frame(follow, object("type", "archived", "archivedSessionIds", Arrays.asList("s1"))));
        t.check(state.session("s1").archived && !state.session("s3").archived, "archived");
    }

    private static void statusFrames() {
        String follow = DshClient.STREAM_STATUS;
        SessionMerge.State state = state(frame(follow, object("type", "baseline", "items", Arrays.asList(
                object("sessionId", "s1", "completedTurn", 4L, "failed", false, "readTurn", 3L, "manualUnread", false)))));
        t.check(state.session("s1").unread(), "unread");
        SessionMerge.merge(state, frame(follow, object("type", "changed", "state",
                object("sessionId", "s1", "completedTurn", 5L, "failed", true, "readTurn", 5L, "manualUnread", false))));
        t.check(!state.session("s1").unread() && state.session("s1").failed, "changed");
    }

    private static void titleFrames() {
        String control = DshClient.STREAM_CONTROL;
        SessionMerge.State state = state(frame(control, object("type", "baseline", "value", object("projections", object(
                "s1", object("asOfSeq", 3L, "values", object("title", "First", "turn", 2L)),
                "s2", object("asOfSeq", 3L, "values", object("turn", 2L)))))));
        t.equal(state.session("s1").title, "First", "baseline");
        t.equal(state.session("s2"), null, "unknown title");
        SessionMerge.merge(state, frame(control, object("type", "projection", "sessionId", "s1", "seq", 9L, "changes",
                Arrays.asList(object("key", "turn", "val", 3L), object("key", "title", "val", "Second")))));
        t.equal(state.session("s1").title, "Second", "changed");
        t.equal(frame(control, object("type", "projection", "sessionId", "s1", "seq", 10L, "changes",
                Arrays.asList(object("key", "turn", "val", 4L)))), null, "other projections");
    }

    private static void unknownFrames() {
        for (String endpoint : new String[] {DshClient.STREAM_WORKSPACES, DshClient.STREAM_STATUS, DshClient.STREAM_CONTROL, "x"}) {
            t.equal(frame(endpoint, object("type", "future")), null, "new type on " + endpoint);
            t.equal(frame(endpoint, object("type", "baseline")), null, "empty baseline on " + endpoint);
            t.equal(frame(endpoint, "text"), null, "text on " + endpoint);
        }
        t.equal(frame(DshClient.STREAM_WORKSPACES, object("type", "environment")), null, "environment");
        // A frame without its list must not clear the cached flags.
        t.equal(frame(DshClient.STREAM_WORKSPACES, object("type", "pinned")), null, "pinned without ids");
    }

    private static DshAdapter adapter(FakeDshServer server) throws Exception {
        return new DshAdapter(3, TestCases.http(server), () -> NOW);
    }

    private static void step(SignIn answer, Step step, int failure) {
        t.equal(answer.step, step, "step");
        t.equal(answer.failure, failure, "failure");
        t.check(!answer.detail.contains("token") && !answer.detail.contains("://"), "nothing private in the detail");
    }

    private static void gateway() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().gateway("ada", "pw", 401).token("T").start()) {
            DshAdapter adapter = adapter(server);
            SignIn asked = adapter.open("");
            step(asked, Step.PASSWORD, HarnessFailure.NONE);
            t.equal(asked.detail, "http", "scheme for the warning");
            step(adapter.signIn("ada", "no"), Step.PASSWORD, HarnessFailure.WRONG_PASSWORD);
            step(adapter.signIn("ada", "pw"), Step.LINK, HarnessFailure.SIGN_IN);
            step(adapter.open(server.tokenLink()), Step.READY, HarnessFailure.NONE);
            step(adapter.open(""), Step.READY, HarnessFailure.NONE);
        }
    }

    private static void links() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().qr(FakeDshServer.QR).start()) {
            step(adapter(server).open(""), Step.LINK, HarnessFailure.SIGN_IN);
            step(adapter(server).open(server.qrLink()), Step.READY, HarnessFailure.NONE);
            step(adapter(server).open(server.qrLink()), Step.LINK, HarnessFailure.LINK_USED);
        }
    }

    private static int failureOf(TestCases.Body body) throws Exception {
        try {
            body.run();
        } catch (HarnessFailure.HarnessException failed) {
            return failed.failure;
        }
        return HarnessFailure.NONE;
    }

    private static void failures() throws Exception {
        String[] codes = {"network/UnknownHostException", "network/ConnectException", "network/SocketTimeoutException",
            "network/SSLHandshakeException", "network/redirect-loop", "network/cross-origin", "auth/sign-in", "auth/basic",
            "auth/forbidden", "login/expired", "server/not-dsh", "server/unsupported", "http/404", "http/502", "http/429",
            "http/418", "rpc/bad-json", "workspace_missing"};
        int[] expected = {HarnessFailure.HOST_LOOKUP, HarnessFailure.CONNECT, HarnessFailure.TIMEOUT, HarnessFailure.TLS,
            HarnessFailure.REDIRECT_LOOP, HarnessFailure.METHOD, HarnessFailure.SIGN_IN, HarnessFailure.METHOD,
            HarnessFailure.REFUSED, HarnessFailure.LINK_USED, HarnessFailure.NOT_SERVER, HarnessFailure.VERSION,
            HarnessFailure.NOT_SERVER, HarnessFailure.SERVER, HarnessFailure.SERVER, HarnessFailure.OTHER,
            HarnessFailure.NOT_SERVER, HarnessFailure.REJECTED};
        for (int i = 0; i < codes.length; i++) t.equal(DshAdapter.failure(codes[i]), expected[i], codes[i]);

        try (FakeDshServer server = FakeDshServer.builder().start()) {
            server.fault("GET /", Fault.status(502));
            SignIn answer = adapter(server).open("");
            step(answer, Step.FAILED, HarnessFailure.SERVER);
            t.equal(answer.detail, "HTTP 502", "status for a report");
            server.fault(LIST, Fault.status(401));
            t.equal(failureOf(() -> adapter(server).sessions()), HarnessFailure.SIGN_IN, "401 on the list");
        }
    }

    private static void unreachable() throws Exception {
        String base;
        try (FakeDshServer server = FakeDshServer.builder().start()) { base = server.base().toString(); }
        DshAdapter adapter = new DshAdapter(3, new DshHttp(base, TestCases.jar()), () -> NOW);
        t.equal(failureOf(() -> adapter.open("")), HarnessFailure.CONNECT, "closed port");
        t.equal(failureOf(() -> adapter.follow(new Recorder())), HarnessFailure.CONNECT, "closed port for updates");
    }

    private static void create() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshAdapter adapter = adapter(server);
            t.equal(adapter.create("w1"), "new-1", "id");
            t.check(server.await("POST /api/session/create").text().contains("\"workspaceId\":\"w1\""), "workspace sent");
            server.onRpc("session/create", args -> { throw new FakeDshServer.RpcFailure("workspace_missing", "no"); });
            t.equal(failureOf(() -> adapter.create("w9")), HarnessFailure.REJECTED, "refused by DSH");
            server.onRpc("session/create", args -> object());
            t.equal(failureOf(() -> adapter.create("")), HarnessFailure.VERSION, "no id in the answer");
        }
    }

    private static final class Recorder implements HarnessAdapter.Events {
        final TestCases.Events events = new TestCases.Events();
        final List<SessionMerge.Batch> batches = Collections.synchronizedList(new ArrayList<>());

        @Override public void onBatch(SessionMerge.Batch batch) {
            batches.add(batch);
            events.add("batch " + batch.stream);
        }

        @Override public void onStale() { events.add("stale"); }

        @Override public void onDropped(int failure) { events.add("dropped " + failure); }
    }

    private static Map<String, Object> activity(String id) {
        return object("type", "projection", "sessionId", id, "seq", 9L, "changes",
                Arrays.asList(object("key", "turn", "val", 3L)));
    }

    private static void live() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            server.baseline(DshClient.STREAM_WORKSPACES, baseline(workspace("w1", "One", "s1")));
            server.onRpc("session/list", args -> object("items", Arrays.asList(summary("s1", "running", true), summary("s2"))));
            DshAdapter adapter = adapter(server);
            adapter.sessions();
            Recorder recorder = new Recorder();
            adapter.follow(recorder);
            recorder.events.await("batch workspace/follow");
            server.emit(DshClient.STREAM_CONTROL, activity("s1"));
            server.emit(DshClient.STREAM_CONTROL, activity("s2"));
            recorder.events.await("stale");
            t.equal(recorder.events.count("stale"), 1, "only the session that was idle");

            adapter.unfollow();
            server.awaitOpenPeers(0);
            t.equal(recorder.events.count("dropped"), 0, "stopping is not a loss");
        }
    }

    private static final class ChatLog implements HarnessAdapter.ChatEvents {
        final TestCases.Events events = new TestCases.Events();

        @Override public void onChat(ChatDecode.View view) {
            StringBuilder line = new StringBuilder(view.running ? "running" : "idle");
            for (ChatDecode.Entry entry : view.entries) line.append('|').append(entry.text);
            events.add(line.toString());
        }

        @Override public void onChatLost(int failure) { events.add("lost " + failure); }
    }

    private static Map<String, Object> event(String type, long seq, Object data) {
        return object("type", "event", "event", object("type", type, "seq", seq, "time", NOW, "data", data));
    }

    private static Map<String, Object> message(long seq, String text) {
        return event("user/message", seq, object("content", Arrays.asList(object("type", "text", "text", text)),
                "source", object("kind", "user", "rpcId", "r" + seq)));
    }

    private static Map<String, Object> snapshot(Object... records) {
        return object("type", "snapshot", "cursor", 9L, "records", Arrays.asList(records), "hasMore", false,
                "projections", object("values", object()));
    }

    private static Map<String, Object> stream(Object... frame) {
        return object("type", "assistant-stream", "frame", object(frame));
    }

    private static void chat() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            server.baseline(DshClient.STREAM_SESSION, snapshot(message(1, "Hi")));
            DshAdapter adapter = adapter(server);
            t.equal(failureOf(() -> adapter.openChat("s1", new ChatLog())), HarnessFailure.CONNECT, "needs a connection");
            Recorder rows = new Recorder();
            adapter.follow(rows);
            ChatLog chat = new ChatLog();
            adapter.openChat("s1", chat);
            chat.events.await("idle|Hi");
            server.awaitPeer(0).awaitText("\"sessionId\":\"s1\"");
            server.emit(DshClient.STREAM_SESSION, event("turn/start", 10, object("turn", 1L)));
            server.emit(DshClient.STREAM_SESSION, stream("type", "start", "attemptId", "a"));
            for (String word : new String[] {"One", " two"}) {
                server.emit(DshClient.STREAM_SESSION, stream("type", "chunk", "attemptId", "a", "chunk",
                        object("type", "text-delta", "text", word)));
            }
            chat.events.await("running|Hi|One two");
            t.equal(server.openPeers(), 1, "one connection for the list and the session");

            // Another session takes the place of the first one, and the server hears of it.
            ChatLog next = new ChatLog();
            server.baseline(DshClient.STREAM_SESSION, snapshot(message(1, "Other")));
            adapter.openChat("s2", next);
            next.events.await("idle|Other");
            server.awaitPeer(0).awaitText("\"type\":\"cancel\"");
            t.equal(chat.events.count("idle|Other"), 0, "nothing of it arrives at the first one");
            server.failStream(DshClient.STREAM_SESSION, "session_not_found");
            next.events.await("lost " + HarnessFailure.REJECTED);
            t.equal(rows.events.count("dropped"), 0, "the list goes on");

            ChatLog last = new ChatLog();
            adapter.openChat("s1", last);
            last.events.await("idle|Other");
            server.awaitPeer(0).drop();
            rows.events.await("dropped " + HarnessFailure.CONNECT);
            t.equal(last.events.count("lost"), 0, "one report for a lost connection");
            t.equal(failureOf(() -> adapter.openChat("s1", last)), HarnessFailure.CONNECT, "until it is back");
        }
    }

    private static final class AskLog implements HarnessAdapter.AskEvents {
        final TestCases.Events events = new TestCases.Events();
        final List<Ask> asks = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override public void onAsksReady() { events.add("ready"); }

        @Override public void onAsk(Ask ask) {
            asks.add(ask);
            events.add("ask " + ask.id);
        }

        @Override public void onAskEnded(String id) { events.add("ended " + id); }

        @Override public void onAsksLost(int failure) { events.add("lost " + failure); }
    }

    private static void requests() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            server.baseline(DshClient.STREAM_EVENTS, object("type", "ready", "clientId", "client-7", "host", object("home", "/h")),
                    AskRoomTest.approval("e1", "s1", "c1"), AskRoomTest.approval("e2", "s2", "c2"));
            List<Object> answers = new java.util.concurrent.CopyOnWriteArrayList<>();
            server.onRpc("$events/result", args -> {
                answers.add(Json.write(args));
                return null;
            });
            DshAdapter adapter = adapter(server);
            Recorder rows = new Recorder();
            AskLog log = new AskLog();
            t.equal(failureOf(() -> adapter.openAsks("s1", log)), HarnessFailure.CONNECT, "needs a connection");
            adapter.follow(rows);
            adapter.openAsks("s1", log);
            log.events.await("ask e1");
            server.awaitPeer(0).awaitText("\"endpoint\":\"$events\",\"payload\":{\"args\":{}}");
            server.emit(DshClient.STREAM_EVENTS, object("type", "emit", "event", "x", "args", object()));
            server.emit(DshClient.STREAM_EVENTS, object("type", "cancel", "eventId", "e2"));
            log.events.await("ended e2");
            t.equal(log.events.all(), Arrays.asList("ready", "ask e1", "ended e2"), "requests of other sessions are left alone");
            Ask ask = log.asks.get(0);
            adapter.answer(ask, ask.read("y"));
            t.equal(answers, Arrays.asList("{\"clientId\":\"client-7\",\"eventId\":\"e1\",\"outcome\":"
                    + "{\"kind\":\"result\",\"value\":\"allowed-once\"}}"), "the exact answer, once");
            t.check(server.await("POST /api/$events/result").text().contains("\"method\":\"$events/result\""), "route");
            server.fault("POST /api/$events/result", Fault.status(503));
            t.equal(failureOf(() -> adapter.answer(ask, ask.read("n"))), HarnessFailure.SERVER, "503");
            t.equal(answers.size(), 1, "it does not try again by itself");
            t.equal(server.openPeers(), 1, "one connection for everything");

            String stream = server.awaitPeer(0).awaitStream(DshClient.STREAM_EVENTS);
            adapter.closeAsks();
            server.awaitPeer(0).awaitText("{\"type\":\"cancel\",\"streamId\":\"" + stream + "\"}");
            t.equal(failureOf(() -> adapter.answer(ask, ask.read("y"))), HarnessFailure.CONNECT, "no answer after closing");
            t.equal(answers.size(), 1, "nothing was sent");

            AskLog next = new AskLog();
            adapter.openAsks("s2", next);
            next.events.await("ask e2");
            t.equal(failureOf(() -> adapter.answer(ask, ask.read("y"))), HarnessFailure.CONNECT, "a request of another session");
            server.failStream(DshClient.STREAM_EVENTS, "gateway/interactions-forbidden");
            next.events.await("lost " + HarnessFailure.REJECTED);
            t.equal(rows.events.count("dropped"), 0, "the list goes on");
            server.baseline(DshClient.STREAM_EVENTS, object("type", "ready"));
            AskLog old = new AskLog();
            adapter.openAsks("s1", old);
            old.events.await("lost " + HarnessFailure.VERSION);
        }
    }

    private static void prompt() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshAdapter adapter = adapter(server);
            server.fault("POST /api/session/prompt", Fault.status(503));
            t.equal(failureOf(() -> adapter.prompt("s1", "Do\n\"it\"", "r1")), HarnessFailure.SERVER, "503");
            adapter.prompt("s1", "Do\n\"it\"", "r1");
            adapter.prompt("s1", "Do\n\"it\"", "r1");
            t.equal(server.prompts(), 1, "one message for one id");
            String sent = server.await("POST /api/session/prompt").text();
            t.check(sent.contains("\"mode\":\"queue\"") && sent.contains("\"text\":\"Do\\n\\\"it\\\"\""), "body");
            adapter.cancel("s1");
            t.check(server.await("POST /api/session/cancel").text().contains("\"sessionId\":\"s1\""), "stop");
            server.onRpc("session/prompt", args -> { throw new FakeDshServer.RpcFailure("session_archived", "no"); });
            t.equal(failureOf(() -> adapter.prompt("s1", "x", "r2")), HarnessFailure.REJECTED, "refused by DSH");
            server.fault("POST /api/session/cancel", Fault.status(401));
            t.equal(failureOf(() -> adapter.cancel("s1")), HarnessFailure.SIGN_IN, "signed out");
        }
    }

    private static void lost() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshAdapter adapter = adapter(server);
            Recorder first = new Recorder();
            adapter.follow(first);
            server.awaitPeer(0).drop();
            first.events.await("dropped " + HarnessFailure.CONNECT);
            Recorder second = new Recorder();
            adapter.follow(second);
            server.awaitPeer(1).awaitStream(DshClient.STREAM_CONTROL);
            server.failStream(DshClient.STREAM_WORKSPACES, "internal");
            second.events.await("dropped " + HarnessFailure.REJECTED);
            t.equal(second.events.count("dropped"), 1, "reported once");
            t.equal(first.events.count("dropped"), 1, "the first connection stays quiet");
            Recorder third = new Recorder();
            adapter.follow(third);
            server.awaitPeer(2).awaitStream(DshClient.STREAM_CONTROL);
            server.failStream(DshClient.STREAM_STATUS, "internal");
            third.events.await("dropped " + HarnessFailure.SERVER);
            adapter.unfollow();
        }
    }

    private static void refused() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshAdapter adapter = adapter(server);
            server.fault(FakeDshServer.MUX, Fault.refuseUpgrade(401));
            t.equal(failureOf(() -> adapter.follow(new Recorder())), HarnessFailure.SIGN_IN, "401");
            server.fault(FakeDshServer.MUX, Fault.refuseUpgrade(503));
            t.equal(failureOf(() -> adapter.follow(new Recorder())), HarnessFailure.SERVER, "503");
        }
    }
}
