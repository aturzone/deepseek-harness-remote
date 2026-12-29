package ir.aturzone.dshremote;

import ir.aturzone.dshremote.FakeDshServer.Fault;
import ir.aturzone.dshremote.FakeDshServer.Peer;
import ir.aturzone.dshremote.TestCases.Events;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Host-JVM tests for the minimal WebSocket client. */
public final class DshSocketTest {
    private static final TestCases t = new TestCases();
    /** close() must not wait for the network. The old implementation waited 500 ms for its reader thread. */
    private static final long PROMPT_MS = 300;

    public static void main(String[] args) throws Exception {
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.setDefaultUncaughtExceptionHandler((thread, problem) -> uncaught.compareAndSet(null, problem));
        t.run("handshake, pong and fragments", DshSocketTest::basics);
        t.run("message sizes", DshSocketTest::messageSizes);
        t.run("close during the handshake", DshSocketTest::closeDuringHandshake);
        t.run("close before connect", DshSocketTest::closeBeforeConnect);
        t.run("close sends a close frame", DshSocketTest::closeFrame);
        t.run("close does not wait for a busy listener", DshSocketTest::closeWithBusyListener);
        t.run("pongs do not wait for a busy listener", DshSocketTest::pongWithBusyListener);
        t.run("messages before a server close are delivered", DshSocketTest::drain);
        t.run("failing callbacks", DshSocketTest::failingCallbacks);
        t.run("refused upgrades", DshSocketTest::refusedUpgrades);
        t.run("failed handshakes close the socket", DshSocketTest::failedHandshakes);
        t.run("invalid frames", DshSocketTest::invalidFrames);
        t.run("lost connections", DshSocketTest::lostConnections);
        t.run("no uncaught exception", () -> t.equal(uncaught.get(), null, "uncaught exception"));
        t.finish();
    }

    private static DshSocket.Listener recorder(Events events) {
        return new DshSocket.Listener() {
            @Override public void onOpen() { events.add("open"); }
            @Override public void onText(String message) { events.add("text:" + message); }
            @Override public void onClosed(String reason) { events.add("closed:" + reason); }
        };
    }

    private static DshSocket socket(FakeDshServer server, DshSocket.Listener listener) {
        return new DshSocket(server.base(), "http://127.0.0.1:" + server.port(), "sid=abc", listener);
    }

    private static byte[] bytes(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    private static void basics() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshSocket socket = socket(server, recorder(events));
            socket.connect();
            Peer peer = server.awaitPeer(0);
            t.equal(peer.request.route(), FakeDshServer.MUX, "path below the base prefix");
            t.equal(peer.request.header("Cookie"), "sid=abc", "cookie header");
            t.equal(peer.request.header("Origin"), "http://127.0.0.1:" + server.port(), "origin header");
            peer.ping("hi");
            peer.awaitPong("hi");
            peer.frame(0x01, bytes("hello "));
            peer.ping("between");
            peer.frame(0x00, bytes("wor"));
            peer.frame(0x80, bytes("ld"));
            peer.frame(0x8A, bytes("unasked pong"));
            peer.frame(0x88, new byte[] {3, (byte) 0xE8});
            events.await("closed:");
            t.equal(events.all(), List.of("open", "text:hello world", "closed:close"), "events");
            peer.awaitPong("between");
            peer.awaitClosed();
            t.equal(peer.closeCode(), 1000, "close code returned");
            t.check(!socket.sendText("{}"), "send after close fails");
            t.equal(peer.violation(), null, "client frames follow RFC 6455");
        }
    }

    private static void messageSizes() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshSocket socket = socket(server, recorder(events));
            socket.connect();
            Peer peer = server.awaitPeer(0);
            int received = 0;
            for (int size : new int[] {0, 1, 125, 126, 65_535, 65_536, 2_000_000}) {
                String text = TestCases.repeat('x', size);
                peer.text(text);
                events.await("text:", ++received);
                t.check(events.all().get(received).equals("text:" + text), size + " bytes received");
            }
            for (int size : new int[] {125, 126, 65_535, 65_536}) {
                String text = "{\"p\":\"" + TestCases.repeat('y', size - 8) + "\"}";
                t.check(socket.sendText(text), size + " bytes sent");
                peer.awaitText(text);
            }
            t.equal(peer.violation(), null, "client frames follow RFC 6455");
            socket.close();
        }
    }

    private static void closeDuringHandshake() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            CountDownLatch release = new CountDownLatch(1);
            server.fault(FakeDshServer.MUX, Fault.hold(release));
            Events events = new Events();
            DshSocket socket = socket(server, recorder(events));
            CountDownLatch returned = new CountDownLatch(1);
            Thread connecting = new Thread(() -> {
                try {
                    socket.connect();
                    events.add("connected");
                } catch (IOException aborted) {
                    events.add("aborted");
                }
                returned.countDown();
            });
            connecting.start();
            server.await(FakeDshServer.MUX);
            socket.close();
            boolean early = returned.await(2, TimeUnit.SECONDS);
            release.countDown();
            t.check(early, "close aborts a pending connect");
            t.equal(events.all(), List.of("aborted"), "no other callback");
            server.awaitIdle();
            t.check(!socket.sendText("{}"), "still closed");
        }
    }

    private static void closeBeforeConnect() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            DshSocket closed = socket(server, recorder(new Events()));
            closed.close();
            try {
                closed.connect();
                t.check(false, "connect after close must fail");
            } catch (IOException expected) {
                t.equal(server.requests().size(), 0, "requests");
            }
            DshSocket used = socket(server, recorder(new Events()));
            used.connect();
            try {
                used.connect();
                t.check(false, "a second connect must fail");
            } catch (IOException expected) {
                t.check(used.sendText("{}"), "the first connection stays usable");
            }
            used.close();
        }
    }

    private static void closeFrame() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            DshSocket socket = socket(server, recorder(events));
            socket.connect();
            Peer peer = server.awaitPeer(0);
            socket.close();
            socket.close();
            peer.awaitClosed();
            t.equal(peer.closeCode(), 1000, "close frame");
            events.await("closed:");
            server.awaitIdle();
            t.equal(events.all(), List.of("open", "closed:closed"), "one closed callback");
        }
    }

    private static void closeWithBusyListener() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            CountDownLatch release = new CountDownLatch(1);
            DshSocket socket = socket(server, busy(events, release));
            socket.connect();
            Peer peer = server.awaitPeer(0);
            peer.text("one");
            peer.text("two");
            events.await("text:one");
            long start = System.nanoTime();
            socket.close();
            long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            peer.awaitClosed();
            release.countDown();
            t.check(took < PROMPT_MS, "close took " + took + " ms");
            events.await("closed:");
            t.equal(events.count("text:two"), 0, "messages after close");
        }
    }

    private static void pongWithBusyListener() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            CountDownLatch release = new CountDownLatch(1);
            DshSocket socket = socket(server, busy(events, release));
            socket.connect();
            Peer peer = server.awaitPeer(0);
            peer.text("one");
            events.await("text:one");
            try {
                peer.ping("alive");
                peer.awaitPong("alive");
            } finally {
                release.countDown();
            }
            socket.close();
        }
    }

    private static DshSocket.Listener busy(Events events, CountDownLatch release) {
        return new DshSocket.Listener() {
            @Override public void onOpen() { events.add("open"); }
            @Override public void onText(String message) {
                events.add("text:" + message);
                try {
                    release.await(2 * FakeDshServer.WAIT_MS, TimeUnit.MILLISECONDS);
                } catch (InterruptedException interrupted) {
                    events.add("interrupted");
                }
            }
            @Override public void onClosed(String reason) { events.add("closed:" + reason); }
        };
    }

    private static void drain() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            socket(server, recorder(events)).connect();
            Peer peer = server.awaitPeer(0);
            for (int i = 0; i < 500; i++) peer.text("m" + i);
            peer.frame(0x88, new byte[0]);
            events.await("closed:");
            List<String> all = events.all();
            boolean ordered = all.size() == 502;
            for (int i = 0; ordered && i < 500; i++) ordered = all.get(i + 1).equals("text:m" + i);
            t.check(ordered, "500 messages in order, then closed");
        }
    }

    private static void failingCallbacks() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            socket(server, new DshSocket.Listener() {
                @Override public void onOpen() { }
                @Override public void onText(String message) {
                    events.add("text:" + message);
                    throw new IllegalStateException("scripted");
                }
                @Override public void onClosed(String reason) {
                    events.add("closed:" + reason);
                    throw new IllegalStateException("scripted");
                }
            }).connect();
            Peer peer = server.awaitPeer(0);
            peer.text("one");
            events.await("closed:");
            peer.awaitClosed();
            t.equal(events.all(), List.of("text:one", "closed:listener-failed"), "events");

            DshSocket failing = socket(server, new DshSocket.Listener() {
                @Override public void onOpen() { throw new IllegalStateException("scripted"); }
                @Override public void onText(String message) { }
                @Override public void onClosed(String reason) { events.add("unexpected"); }
            });
            try {
                failing.connect();
                t.check(false, "connect must fail");
            } catch (IOException expected) {
                server.awaitPeer(1).awaitClosed();
            }
            t.equal(events.count("unexpected"), 0, "no closed callback after a failed connect");
        }
    }

    private static void refusedUpgrades() throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            for (int status : new int[] {401, 403, 503}) {
                server.fault(FakeDshServer.MUX, Fault.refuseUpgrade(status));
                try {
                    socket(server, recorder(new Events())).connect();
                    t.check(false, "upgrade must be refused");
                } catch (DshSocket.RefusedException refused) {
                    t.equal(refused.status, status, "status");
                }
            }
        }
    }

    private static void failedHandshakes() throws Exception {
        String accept = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n";
        for (Fault answer : new Fault[] {
                Fault.raw("HTTP/1.1 200 OK\r\n\r\n").linger(),
                Fault.raw("SSH-2.0-server\r\n\r\n").linger(),
                Fault.raw(accept + "Sec-WebSocket-Accept: wrong\r\n\r\n").linger(),
                Fault.raw(accept + "X: " + TestCases.repeat('x', 40_000)).linger(),
                Fault.raw(accept).halfClose(),
                Fault.raw("").halfClose()}) {
            try (FakeDshServer server = FakeDshServer.builder().start()) {
                server.fault(FakeDshServer.MUX, answer);
                Events events = new Events();
                try {
                    socket(server, recorder(events)).connect();
                    t.check(false, "handshake must fail");
                } catch (IOException expected) {
                    server.awaitIdle();
                }
                t.equal(events.all(), List.of(), "no callback");
            }
        }
    }

    private static void invalidFrames() throws Exception {
        byte[] tooLong = {(byte) 0x81, 127, 0, 0, 1, 0, 0, 0, 0, 0};
        byte[] negative = {(byte) 0x81, 127, (byte) 0xFF, 0, 0, 0, 0, 0, 0, 0};
        byte[] masked = {(byte) 0x81, (byte) 0x81, 0, 0, 0, 0, 'x'};
        byte[] longPing = new byte[130];
        longPing[0] = (byte) 0x89;
        longPing[1] = 126;
        longPing[3] = 126;
        invalid("ping without FIN", new byte[] {0x09, 0}, 1002, "protocol");
        invalid("close without FIN", new byte[] {0x08, 0}, 1002, "protocol");
        invalid("ping over 125 bytes", longPing, 1002, "protocol");
        invalid("reserved bit", new byte[] {(byte) 0xC1, 1, 'x'}, 1002, "protocol");
        invalid("masked", masked, 1002, "protocol");
        invalid("reserved opcode", new byte[] {(byte) 0x83, 0}, 1002, "protocol");
        invalid("reserved control opcode", new byte[] {(byte) 0x8B, 0}, 1002, "protocol");
        invalid("continuation without a start", new byte[] {(byte) 0x80, 1, 'x'}, 1002, "protocol");
        invalid("text inside a fragmented message", new byte[] {0x01, 1, 'x', (byte) 0x81, 1, 'y'}, 1002, "protocol");
        invalid("binary", new byte[] {(byte) 0x82, 1, 'x'}, 1003, "protocol");
        invalid("invalid UTF-8", new byte[] {(byte) 0x81, 1, (byte) 0xFF}, 1007, "protocol");
        invalid("too long", tooLong, 1009, "message-too-large");
        invalid("negative length", negative, 1009, "message-too-large");
    }

    private static void invalid(String what, byte[] frame, int code, String reason) throws Exception {
        try (FakeDshServer server = FakeDshServer.builder().start()) {
            Events events = new Events();
            socket(server, recorder(events)).connect();
            Peer peer = server.awaitPeer(0);
            peer.raw(frame);
            events.await("closed:");
            t.equal(events.all(), List.of("open", "closed:" + reason), what);
            peer.awaitClosed();
            t.equal(peer.closeCode(), code, what + ", close code");
        }
    }

    private static void lostConnections() throws Exception {
        byte[] cutLength = {(byte) 0x81, 126, 1};
        for (int i = 0; i < 3; i++) {
            try (FakeDshServer server = FakeDshServer.builder().start()) {
                Events events = new Events();
                DshSocket socket = socket(server, recorder(events));
                socket.connect();
                Peer peer = server.awaitPeer(0);
                if (i == 0) peer.dropMidFrame();
                else {
                    if (i == 1) peer.raw(cutLength);
                    peer.drop();
                }
                events.await("closed:");
                t.equal(events.all(), List.of("open", "closed:eof"), "events of drop " + i);
                t.check(!socket.sendText("{}"), "send after a loss fails");
            }
        }
    }
}
