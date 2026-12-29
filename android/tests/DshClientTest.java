package ir.aturzone.dshremote;

import ir.aturzone.dshremote.FakeDshServer.Fault;
import ir.aturzone.dshremote.FakeDshServer.Peer;
import ir.aturzone.dshremote.TestCases.Events;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Host-JVM tests for the native DSH client: stream mux, reconnects and RPC calls. */
public final class DshClientTest {
    private static final TestCases t = new TestCases();
    private static final String WORKSPACES = DshClient.STREAM_WORKSPACES;
    private static final String STATUS = DshClient.STREAM_STATUS;
    private static final String CONTROL = DshClient.STREAM_CONTROL;

    public static void main(String[] args) {
        t.run("baselines and items", DshClientTest::baselines);
        t.run("rpc calls", DshClientTest::rpcCalls);
        t.run("a late close of the old socket is ignored", DshClientTest::lateClose);
        t.run("reconnect closes the old socket", DshClientTest::reconnectClosesOld);
        t.run("reconnect after a loss", DshClientTest::reconnectAfterLoss);
        t.run("close during connect", DshClientTest::closeDuringConnect);
        t.run("close before connect", DshClientTest::closeBeforeConnect);
        t.run("close with a busy listener", DshClientTest::closeWithBusyListener);
        t.run("callbacks hold no lock", DshClientTest::callbacksHoldNoLock);
        t.run("frames over 1 Mi characters", DshClientTest::largeFrame);
        t.run("malformed frames", DshClientTest::malformedFrames);
        t.run("lost baseline streams", DshClientTest::lostStreams);
        t.run("a baseline that cannot be opened", DshClientTest::openFails);
        t.run("refused upgrades", DshClientTest::refusedUpgrades);
        t.run("session list problems", DshClientTest::sessionListProblems);
        t.run("injected transport", DshClientTest::injectedTransport);
        t.finish();
    }

    private static DshClient.Listener recorder(Events events) {
        return new DshClient.Listener() {
            @Override public void onSocketOpen() { events.add("open"); }
            @Override public void onSocketClosed(String reason) { events.add("closed:" + reason); }
            @Override public void onSessions(List<?> items) { events.add("sessions:" + items.size()); }
            @Override public void onStreamItem(String endpoint, Object value) { events.add("item:" + endpoint + ":" + Json.write(value)); }
            @Override public void onStreamError(String endpoint, String code, String message) { events.add("error:" + endpoint + ":" + code); }
            @Override public void onStreamEnd(String endpoint) { events.add("end:" + endpoint); }
            @Override public void onError(String code) { events.add("problem:" + code); }
        };
    }

    private static void baselines() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().token("T").start()) {
            DshHttp http = TestCases.http(server);
            http.get("?token=T");
            Events events = new Events();
            DshClient client = new DshClient(http, recorder(events));
            client.connect();
            t.check(client.isOpen(), "open");
            for (String endpoint : new String[] {WORKSPACES, STATUS, CONTROL}) events.await("item:" + endpoint);
            t.equal(events.all().get(0), "open", "open comes first");
            server.emit(CONTROL, FakeDshServer.object("n", 1L));
            events.await("item:" + CONTROL + ":{\"n\":1}");
            String id = client.openStream("session/events", FakeDshServer.object("sessionId", "s1"));
            Peer peer = server.awaitPeer(0);
            t.equal(peer.awaitStream("session/events"), id, "stream id");
            peer.awaitText("\"payload\":{\"args\":{\"sessionId\":\"s1\"}}");
            peer.item("session/events", "x");
            events.await("item:session/events:\"x\"");
            client.cancelStream(id);
            client.cancelStream(id);
            client.cancelStream("unknown");
            peer.awaitText("\"type\":\"cancel\"");
            peer.text("{\"type\":\"item\",\"streamId\":\"" + id + "\",\"value\":\"late\"}");
            server.emit(CONTROL, "after");
            events.await("item:" + CONTROL + ":\"after\"");
            t.equal(events.count("item:session/events:\"late\""), 0, "items of a cancelled stream");
            int cancels = 0;
            for (String frame : peer.received()) if (frame.contains("\"cancel\"")) cancels++;
            t.equal(cancels, 1, "cancel frames");
            client.close();
            t.check(!client.isOpen() && client.openStream(CONTROL, null) == null, "closed");
            peer.awaitClosed();
            t.equal(events.count("closed:"), 0, "no closed callback after close()");
        }
    }

    private static void rpcCalls() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            client.sessionList();
            t.equal(events.all(), List.of("sessions:1"), "session list");
            t.equal(client.createSession("w1"), "new-1", "create session");
            t.equal(request(server, "create").get("workspaceId"), "w1", "workspace id");
            t.check(client.prompt("s1", "hello", "r1", null) && client.prompt("s1", "hello", "r1", null), "prompt accepted");
            Map<?, ?> prompt = request(server, "prompt");
            t.equal(prompt.get("requestId"), "r1", "request id");
            t.equal(prompt.get("mode"), "queue", "default mode");
            t.equal(Json.write(prompt.get("content")), "[{\"type\":\"text\",\"text\":\"hello\"}]", "content");
            t.equal(server.prompts(), 1, "a retry with the same request id is one prompt");
            t.check(client.cancel("s1"), "cancel accepted");
            t.equal(request(server, "cancel").get("sessionId"), "s1", "session id");
        }
    }

    private static Map<?, ?> request(FakeDshServer server, String method) {
        Map<?, ?> envelope = Json.map(Json.parse(server.await("POST /api/session/" + method).text()));
        return Json.map(Json.map(Json.map(envelope.get("payload")).get("args")).get("request"));
    }

    private static void lateClose() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            client.connect();
            Peer first = server.awaitPeer(0);
            first.awaitStream(CONTROL);
            client.connect();
            Peer second = server.awaitPeer(1);
            second.awaitStream(CONTROL);
            first.drop();
            first.awaitClosed();
            second.item(CONTROL, "new");
            events.await("item:" + CONTROL + ":\"new\"");
            // A callback of the first socket would need a moment to arrive; the next round trip gives it that time.
            second.ping("later");
            second.awaitPong("later");
            t.check(client.isOpen(), "the new connection stays open");
            t.equal(events.count("closed:"), 0, "closed callbacks");
            t.check(client.openStream("x/y", null) != null, "the new connection accepts streams");
            client.close();
        }
    }

    private static void reconnectClosesOld() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            for (int i = 0; i < 4; i++) {
                client.connect();
                server.awaitPeer(i).awaitStream(CONTROL);
            }
            server.awaitOpenPeers(1);
            t.check(server.awaitPeer(3).isOpen(), "the last connection is the open one");
            t.equal(server.awaitPeer(0).closeCode(), 1000, "close frame on the first connection");
            t.equal(events.count("closed:"), 0, "a replaced connection is not a loss");
            client.close();
            server.awaitOpenPeers(0);
        }
    }

    private static void reconnectAfterLoss() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            for (int i = 0; i < 3; i++) {
                client.connect();
                events.await("item:" + CONTROL, i + 1);
                server.awaitPeer(i).dropMidFrame();
                events.await("closed:", i + 1);
                t.check(!client.isOpen(), "not open after a loss");
            }
            t.equal(events.count("closed:"), 3, "one closed callback for each loss");
        }
    }

    private static void closeDuringConnect() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            CountDownLatch release = new CountDownLatch(1);
            server.fault(FakeDshServer.MUX, Fault.hold(release));
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            Thread connecting = new Thread(() -> {
                try {
                    client.connect();
                    events.add("connected");
                } catch (IOException | DshHttp.DshException aborted) {
                    events.add("aborted");
                }
            });
            connecting.start();
            server.await(FakeDshServer.MUX);
            client.close();
            connecting.join(2_000);
            boolean early = !connecting.isAlive();
            release.countDown();
            t.check(early, "close aborts a pending connect");
            server.awaitIdle();
            t.equal(events.all(), List.of("aborted"), "events");
            t.check(!client.isOpen(), "not open");
        }
    }

    private static void closeBeforeConnect() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            client.close();
            try {
                client.connect();
                t.check(false, "connect after close must fail");
            } catch (IOException expected) {
                t.equal(server.requests().size(), 0, "requests");
            }
            t.check(!client.isOpen() && events.all().isEmpty(), "no callback");
        }
    }

    private static void closeWithBusyListener() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            DshClient client = new DshClient(TestCases.http(server), new DshClient.Listener() {
                @Override public void onStreamItem(String endpoint, Object value) {
                    entered.countDown();
                    hold(release);
                }
            });
            client.connect();
            t.check(entered.await(FakeDshServer.WAIT_MS, TimeUnit.MILLISECONDS), "callback running");
            CountDownLatch closed = new CountDownLatch(1);
            Thread closing = new Thread(() -> { client.close(); closed.countDown(); });
            closing.start();
            boolean prompt = closed.await(300, TimeUnit.MILLISECONDS);
            release.countDown();
            t.check(prompt, "close returned while a callback was running");
            server.awaitOpenPeers(0);
        }
    }

    private static void callbacksHoldNoLock() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            AtomicReference<DshClient> self = new AtomicReference<>();
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), new DshClient.Listener() {
                @Override public void onStreamItem(String endpoint, Object value) {
                    if (!endpoint.equals(CONTROL)) return;
                    CountDownLatch opened = new CountDownLatch(1);
                    Thread other = new Thread(() -> { self.get().openStream("x/y", null); opened.countDown(); });
                    other.start();
                    events.add(hold(opened) ? "free" : "locked");
                }
            });
            self.set(client);
            client.connect();
            events.await("");
            t.equal(events.all(), List.of("free"), "another thread can use the client during a callback");
            client.close();
        }
    }

    /** Wait for the latch for at most two seconds. */
    private static boolean hold(CountDownLatch latch) {
        try {
            return latch.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            return false;
        }
    }

    private static void largeFrame() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            client.connect();
            String large = TestCases.repeat('x', 3_000_000);
            server.awaitPeer(0).item(CONTROL, large);
            events.await("item:" + CONTROL + ":\"xxx");
            t.check(client.isOpen(), "still open");
            t.check(events.all().contains("item:" + CONTROL + ":\"" + large + "\""), "whole value");
            client.close();
        }
    }

    private static void malformedFrames() throws Exception {
        for (String text : new String[] {"not json", "[]", "{\"type\":"}) {
            try (FakeDshServer server = FakeDshServer.builder().start()) {
                Events events = new Events();
                DshClient client = new DshClient(TestCases.http(server), recorder(events));
                client.connect();
                Peer peer = server.awaitPeer(0);
                peer.text("{\"type\":\"item\",\"streamId\":\"unknown\",\"value\":1}");
                peer.text("{\"type\":\"later-version\",\"streamId\":\"s1\"}");
                peer.awaitStream(CONTROL);
                t.check(client.isOpen(), "unknown streams and types are ignored");
                peer.text(text);
                events.await("closed:bad-json");
                t.equal(events.count("problem:stream/bad-json"), 1, "reported");
                t.check(!client.isOpen(), "not open");
                peer.awaitClosed();
                t.equal(events.count("closed:"), 1, "closed callbacks");
                client.connect();
                events.await("open", 2);
                client.close();
            }
        }
    }

    private static void lostStreams() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            client.connect();
            events.await("item:" + STATUS);
            server.failStream(STATUS, "gateway/uplink-overflow");
            events.await("closed:stream-lost");
            t.equal(events.count("error:" + STATUS + ":gateway/uplink-overflow"), 1, "stream error");
            client.connect();
            events.await("item:" + STATUS, 2);
            server.awaitPeer(1).end(STATUS);
            events.await("closed:stream-lost", 2);
            t.equal(events.count("end:" + STATUS), 1, "stream end");

            server.baseline(STATUS);
            client.connect();
            server.awaitPeer(2).fail(STATUS, "gateway/method-unavailable");
            events.await("error:" + STATUS + ":gateway/method-unavailable");
            server.awaitPeer(2).item(CONTROL, "still here");
            events.await("item:" + CONTROL + ":\"still here\"");
            t.check(client.isOpen(), "a stream this server does not have leaves the connection open");

            String id = client.openStream("session/events", null);
            server.awaitPeer(2).item("session/events", 1L);
            server.awaitPeer(2).fail("session/events", "x");
            events.await("error:session/events:x");
            server.awaitPeer(2).text("{\"type\":\"item\",\"streamId\":\"" + id + "\",\"value\":2}");
            server.awaitPeer(2).item(CONTROL, "last");
            events.await("item:" + CONTROL + ":\"last\"");
            t.equal(events.count("item:session/events"), 1, "a failed stream id is forgotten");
            t.check(client.isOpen(), "losing another stream leaves the connection open");
            client.close();
        }
    }

    private static void openFails() throws Exception {
        Events events = new Events();
        DshClient client = new DshClient(new DshHttp("http://127.0.0.1/", null), recorder(events), new DshClient.Transport() {
            @Override public void connect() { }
            @Override public boolean sendText(String text) { return !text.contains(STATUS); }
            @Override public void close() { events.add("transport-closed"); }
        });
        client.connect();
        client.socketOpen();
        t.equal(events.all(), List.of("open", "transport-closed", "closed:send-failed"), "events");
        t.check(!client.isOpen(), "not open");
    }

    private static void refusedUpgrades() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            server.fault(FakeDshServer.MUX, Fault.refuseUpgrade(401));
            t.code("auth/sign-in", client::connect);
            server.fault(FakeDshServer.MUX, Fault.redirect(302, "/login"));
            t.code("auth/sign-in", client::connect);
            server.fault(FakeDshServer.MUX, Fault.answer(401, "text/plain", "", "WWW-Authenticate: Basic realm=\"x\""));
            t.code("auth/basic", client::connect);
            server.fault(FakeDshServer.MUX, Fault.refuseUpgrade(403));
            t.code("auth/forbidden", client::connect);
            server.fault(FakeDshServer.MUX, Fault.refuseUpgrade(503));
            t.code("http/503", client::connect);
            t.equal(events.all(), List.of(), "no callback");
            client.connect();
            t.check(client.isOpen(), "a later connect works");
            client.close();
        }
    }

    private static void sessionListProblems() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshClient client = new DshClient(TestCases.http(server), recorder(events));
            server.onRpc("session/list", args -> FakeDshServer.object("other", 1L));
            t.code("rpc/bad-value", client::sessionList);
            t.equal(events.all(), List.of(), "a reply without a list is not an empty list");
            server.onRpc("session/list", args -> { throw new FakeDshServer.RpcFailure("session/busy", "no"); });
            t.code("session/busy", client::sessionList);
            t.equal(events.all(), List.of("problem:session/busy"), "business error reported");
            server.onRpc("session/list", args -> {
                client.close();
                return FakeDshServer.object("items", new ArrayList<>());
            });
            client.sessionList();
            t.equal(events.count("sessions:"), 0, "no result after close");
        }
    }

    private static void injectedTransport() throws Exception {
        Events events = new Events();
        List<String> sent = new ArrayList<>();
        DshClient client = new DshClient(new DshHttp("http://127.0.0.1/", null), recorder(events), new DshClient.Transport() {
            @Override public void connect() { }
            @Override public boolean sendText(String text) { return sent.add(text); }
            @Override public void close() { }
        });
        t.equal(client.openStream(CONTROL, null), null, "no stream before the connection");
        client.connect();
        client.socketOpen();
        t.equal(sent.size(), 3, "three baselines");
        t.equal(sent.get(0), "{\"type\":\"open\",\"streamId\":\"s1\",\"endpoint\":\"workspace/follow\",\"payload\":{\"args\":{}}}", "open frame");
        client.socketText("{\"type\":\"item\",\"streamId\":\"s1\",\"value\":1}");
        client.socketText("{\"type\":\"error\",\"streamId\":\"s2\"}");
        client.socketText("{\"type\":\"end\",\"streamId\":\"s3\"}");
        client.socketClosed(null);
        client.socketText("{\"type\":\"item\",\"streamId\":\"s1\",\"value\":2}");
        t.equal(events.all(), List.of("open", "item:" + WORKSPACES + ":1", "error:" + STATUS + ":stream/error",
                "end:" + CONTROL, "closed:closed"), "events");
        client.close();
    }
}
