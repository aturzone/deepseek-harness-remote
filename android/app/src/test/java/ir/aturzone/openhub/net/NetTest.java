package ir.aturzone.openhub.net;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.hex;
import static ir.aturzone.openhub.HostTests.refused;
import static ir.aturzone.openhub.HostTests.rest;
import static ir.aturzone.openhub.HostTests.test;
import static ir.aturzone.openhub.HostTests.unhex;

import ir.aturzone.openhub.HostTests;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Router;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.net.ServerSocketFactory;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/** The transport against real sockets on loopback. */
public final class NetTest {
    private NetTest() {}

    public static void run(List<String> vectors) throws Exception {
        codecs(vectors);
        policy();
        events();
        http();
        flow();
        sockets();
        tls();
    }

    // --- Payloads

    private static void codecs(List<String> vectors) {
        for (String line : vectors) {
            String[] words = line.trim().split("\\s+");
            if (!words[0].equals("payload") || !words[1].startsWith("net_")) continue;
            String bytes = rest(words, words.length > 2 ? 2 : words.length);
            if (words[1].equals("net_request")) test("net request", () -> {
                NetCodec.Request request = NetCodec.request(unhex(bytes));
                equal(NetCodec.EVENTS, request.answer);
                equal(40000, request.silence);
                equal("POST", request.method);
                equal("http://a/b", request.url);
                equal(1, request.headers.size());
                equal("accept", request.headers.get(0).name);
                equal("x", request.headers.get(0).value);
                equal("7b7d", hex(request.body));
                equal("", request.pin);
            });
            else if (words[1].equals("net_head")) test("net head", () -> equal(bytes,
                    hex(NetCodec.head(401, List.of(new NetCodec.Header("a", "é"), new NetCodec.Header("b", ""))))));
            else if (words[1].equals("net_events")) test("net events", () -> equal(bytes,
                    hex(NetCodec.events(List.of(new NetCodec.Event("7", "", "{}"), new NetCodec.Event("", "n", "ش"))))));
            else throw new AssertionError("no test for " + words[1]);
        }
        test("a header cannot carry a second line", () -> refused(() -> NetCodec.request(
                request(0, 1000, "GET", "http://127.0.0.1/", "a", "x\r\nb: y"))));
        test("the headers of the transport are its own", () -> {
            for (String name : new String[] {"Host", "content-length", "Transfer-Encoding", "Connection", "Upgrade"}) {
                refused(() -> NetCodec.request(request(0, 1000, "GET", "http://127.0.0.1/", name, "x")));
            }
        });
        test("a cut request is refused", () -> {
            byte[] whole = request(0, 1000, "GET", "http://127.0.0.1/", "a", "b");
            for (int size = 0; size < whole.length; size++) {
                byte[] cut = Arrays.copyOf(whole, size);
                refused(() -> NetCodec.request(cut));
            }
        });
    }

    private static byte[] request(int answer, int silence, String method, String url, String... headers) {
        return request(answer, silence, method, url, new byte[0], headers);
    }

    private static byte[] request(int answer, int silence, String method, String url, byte[] body, String... headers) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(answer);
        u32(out, silence);
        text(out, method.getBytes(StandardCharsets.UTF_8));
        text(out, url.getBytes(StandardCharsets.UTF_8));
        out.write(headers.length / 2);
        out.write(0);
        for (String each : headers) text(out, each.getBytes(StandardCharsets.UTF_8));
        text(out, body);
        text(out, new byte[0]);
        return out.toByteArray();
    }

    private static byte[] pinned(int answer, int silence, String method, String url, String pin, String... headers) {
        byte[] plain = request(answer, silence, method, url, new byte[0], headers);
        byte[] tail = pin.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, plain.length - 4);
        text(out, tail);
        return out.toByteArray();
    }

    private static void u32(ByteArrayOutputStream out, int value) {
        for (int i = 0; i < 4; i++) out.write(value >> (8 * i));
    }

    private static void text(ByteArrayOutputStream out, byte[] bytes) {
        u32(out, bytes.length);
        out.write(bytes, 0, bytes.length);
    }

    // --- Policy

    private static void policy() {
        test("cleartext goes to private addresses only", () -> {
            for (String each : new String[] {"127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.1",
                "100.64.0.1", "100.127.255.255", "169.254.1.1", "::1", "fe80::1", "fd00::1", "::ffff:10.0.0.1"}) {
                check(NetPolicy.isPrivate(InetAddress.getByName(each)));
            }
            for (String each : new String[] {"8.8.8.8", "172.15.0.1", "172.32.0.1", "192.169.0.1", "100.63.0.1",
                "100.128.0.1", "0.0.0.0", "2001:db8::1", "::", "::ffff:8.8.8.8", "255.255.255.255"}) {
                check(!NetPolicy.isPrivate(InetAddress.getByName(each)));
            }
        });
        test("a mixed answer keeps the private address", () -> {
            InetAddress[] both = {InetAddress.getByName("8.8.8.8"), InetAddress.getByName("10.0.0.1")};
            equal(1, NetPolicy.allowed(both, false).size());
            equal("10.0.0.1", NetPolicy.allowed(both, false).get(0).getHostAddress());
            equal(2, NetPolicy.allowed(both, true).size());
        });
        test("an address is read in its parts", () -> {
            NetPolicy.Target t = NetPolicy.parse("HTTP://Host.local:4096/a?b=c#d", "http", "https");
            check(!t.secure);
            equal("Host.local", t.host);
            equal(4096, t.port);
            equal("/a?b=c", t.path);
            equal("Host.local:4096", t.authority());
            t = NetPolicy.parse("https://[fd00::1]?x", "http", "https");
            equal("fd00::1", t.host);
            equal("[fd00::1]", t.authority());
            equal("/?x", t.path);
            equal(443, t.port);
        });
        test("a doubtful address is refused", () -> {
            for (String each : new String[] {"", "http://", "http:///a", "ftp://a/", "http://u:p@a/", "http://a@b",
                "http://a b/", "http://a/\r\nx", "http://a\\@b/", "http://a:0/", "http://a:70000/", "http://a:+1/",
                "http://[::1/", "http://[a]/", "http://[::1]x/", "http://é/", "file:///etc", "javascript:x"}) {
                refused(() -> NetPolicy.parse(each, "http", "https"));
            }
        });
    }

    // --- Events

    private static String read(Sse sse, String text) throws Exception {
        StringBuilder out = new StringBuilder();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (NetCodec.Event e : sse.add(bytes, bytes.length)) {
            out.append('[').append(e.id).append('|').append(e.name).append('|').append(e.data).append(']');
        }
        return out.toString();
    }

    private static void events() {
        test("events are split at empty lines", () -> equal("[||a\nb][7|n|c]",
                read(new Sse(), "data: a\ndata:b\n\nid: 7\nevent: n\ndata: c\n\ndata: rest")));
        test("a comment gives no event", () -> equal("", read(new Sse(), ": heartbeat\n\n:\n\n")));
        test("all line ends count", () -> equal("[||a][||b][||c]", read(new Sse(), "data: a\r\n\r\ndata: b\r\rdata: c\n\n")));
        test("an event may arrive byte by byte", () -> {
            Sse sse = new Sse();
            StringBuilder out = new StringBuilder();
            for (byte b : "\uFEFFdata: سلام\r\n\r\n".getBytes(StandardCharsets.UTF_8)) {
                for (NetCodec.Event e : sse.add(new byte[] {b}, 1)) out.append(e.data).append(';');
            }
            equal("سلام;", out.toString());
        });
        test("an endless event stops", () -> {
            Sse sse = new Sse();
            byte[] piece = new byte[65536];
            Arrays.fill(piece, (byte) 'a');
            try {
                for (int i = 0; i < 100; i++) sse.add(piece, piece.length);
            } catch (Sse.TooLarge expected) {
                return;
            }
            throw new AssertionError("accepted");
        });
    }

    // --- Exchanges

    private interface Peer {
        void serve(Socket socket) throws Exception;
    }

    /** One connection at a time on loopback. */
    private static final class Server implements AutoCloseable {
        final ServerSocket socket;
        final LinkedBlockingQueue<String> seen = new LinkedBlockingQueue<>();
        volatile int connections;

        Server(ServerSocketFactory maker, Peer peer) throws IOException {
            socket = maker.createServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
            Thread thread = new Thread(() -> {
                while (true) {
                    try (Socket next = socket.accept()) {
                        connections++;
                        peer.serve(next);
                    } catch (Exception e) {
                        if (socket.isClosed()) return;
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        String at(String scheme, String path) {
            return scheme + "://127.0.0.1:" + socket.getLocalPort() + path;
        }

        @Override public void close() throws IOException {
            socket.close();
        }
    }

    private static String head(InputStream in) throws IOException {
        StringBuilder text = new StringBuilder();
        while (text.indexOf("\r\n\r\n") < 0) {
            int c = in.read();
            if (c < 0) break;
            text.append((char) c);
        }
        return text.toString();
    }

    private static void say(Socket socket, String text) throws IOException {
        socket.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
        socket.getOutputStream().flush();
    }

    /** Blood's side of the bridge. */
    private static final class Client {
        final LinkedBlockingQueue<Message> got = new LinkedBlockingQueue<>();
        final Router router = new Router(got::add, message -> {});

        Client(Http http) {
            router.serve(Router.first((message, request) -> false, http));
        }

        void send(int op, long id, byte[] payload) {
            for (byte[] frame : new Message(op, id, payload).encode()) router.receive(frame);
        }

        Message next() throws InterruptedException {
            Message message = got.poll(10, TimeUnit.SECONDS);
            if (message == null) throw new AssertionError("no answer");
            return message;
        }

        /** The messages of one exchange in short, chunks joined. */
        String all() throws InterruptedException {
            StringBuilder out = new StringBuilder();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            while (true) {
                Message m = next();
                if (m.op == Ops.NET_HEAD) out.append((m.payload[0] & 0xff) | (m.payload[1] & 0xff) << 8).append(' ');
                else if (m.op == Ops.NET_CHUNK) body.write(m.payload, 0, m.payload.length);
                else if (m.op == Ops.NET_EVENTS) out.append("events ").append(m.payload[0]).append(' ');
                else {
                    out.append(new String(body.toByteArray(), StandardCharsets.UTF_8));
                    return out + (m.op == Ops.SYSTEM_DONE ? " done" : " fail " + m.payload[0]);
                }
            }
        }

        String get(String url) throws InterruptedException {
            send(Ops.NET_HTTP, 1, request(0, 5000, "GET", url));
            return all();
        }

        String get(String url, String pin) throws InterruptedException {
            send(Ops.NET_HTTP, 1, pinned(0, 5000, "GET", url, pin));
            return all();
        }
    }

    private static Http plain() {
        return new Http(InetAddress::getAllByName, null);
    }

    private static void answers(String name, String expected, String response) {
        test(name, () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, response);
            })) {
                equal(expected, new Client(plain()).get(server.at("http", "/")));
            }
        });
    }

    private static void http() {
        answers("a body of a known size", "200 hello done", "HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhello");
        answers("a body in chunks", "200 hello done",
                "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n2;x=y\r\nhe\r\n3\r\nllo\r\n0\r\nT: 1\r\n\r\n");
        answers("a body until the end", "200 hello done", "HTTP/1.1 200 OK\r\n\r\nhello");
        answers("no body", "204  done", "HTTP/1.1 204 No Content\r\n\r\n");
        answers("an early answer is skipped", "200 a done",
                "HTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 200 OK\r\nContent-Length: 1\r\n\r\na");
        answers("a cut body is a failure", "200 he fail " + Failures.UNREACHABLE,
                "HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhe");
        answers("a cut chunk is a failure", "200 h fail " + Failures.UNREACHABLE,
                "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nh");
        answers("another protocol is a failure", " fail " + Failures.PROTOCOL, "SSH-2.0-x\r\n\r\n");
        answers("two sizes are a failure", "200  fail " + Failures.PROTOCOL,
                "HTTP/1.1 200 OK\r\nContent-Length: 1\r\nContent-Length: 2\r\n\r\nab");
        answers("an endless head is a failure", " fail " + Failures.PROTOCOL,
                "HTTP/1.1 200 OK\r\na: " + "x".repeat(70_000));
        test("a redirect is an answer and is not followed", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:1/\r\nContent-Length: 0\r\n\r\n");
            })) {
                equal("302  done", new Client(plain()).get(server.at("http", "/")));
                equal(1, server.connections);
            }
        });
        test("a request arrives as it was given", () -> {
            LinkedBlockingQueue<String> seen = new LinkedBlockingQueue<>();
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                InputStream in = socket.getInputStream();
                String text = head(in);
                byte[] body = new byte[2];
                check(in.read(body) == 2);
                seen.add(text + new String(body, StandardCharsets.UTF_8));
                say(socket, "HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n");
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_HTTP, 1, request(0, 5000, "POST", server.at("http", "/a?b=c"),
                        "{}".getBytes(StandardCharsets.UTF_8), "X-Test", "1"));
                equal("200  done", client.all());
                equal("POST /a?b=c HTTP/1.1\r\nHost: 127.0.0.1:" + server.socket.getLocalPort()
                        + "\r\nConnection: close\r\nX-Test: 1\r\nContent-Length: 2\r\n\r\n{}", seen.poll());
            }
        });
        test("cleartext to a public name is not sent", () -> {
            Http http = new Http(host -> new InetAddress[] {InetAddress.getByAddress(host, new byte[] {8, 8, 8, 8})}, null);
            equal(" fail " + Failures.INSECURE, new Client(http).get("http://public.example/"));
        });
        test("nobody listens", () -> {
            int port;
            try (ServerSocket gone = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                port = gone.getLocalPort();
            }
            equal(" fail " + Failures.UNREACHABLE, new Client(plain()).get("http://127.0.0.1:" + port + "/"));
        });
        test("silence ends an exchange", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> Thread.sleep(3000))) {
                Client client = new Client(plain());
                client.send(Ops.NET_HTTP, 1, request(0, 100, "GET", server.at("http", "/")));
                equal(" fail " + Failures.UNREACHABLE, client.all());
            }
        });
        test("an unreadable request is refused", () -> {
            Client client = new Client(plain());
            client.send(Ops.NET_HTTP, 1, new byte[] {9});
            equal(" fail " + Failures.BAD_REQUEST, client.all());
            equal(" fail " + Failures.BAD_REQUEST, client.get("http://a@b/"));
        });
    }

    private static void flow() {
        test("events come as events and heartbeats stay here", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream; charset=utf-8\r\n\r\n");
                say(socket, ": heartbeat\n\n");
                Thread.sleep(50);
                say(socket, "data: 1\n\ndata: 2\n\n");
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_HTTP, 1, request(1, 5000, "GET", server.at("http", "/")));
                equal("200 events 2  done", client.all());
            }
        });
        test("an error instead of events arrives as it is", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, "HTTP/1.1 401 No\r\nContent-Type: text/plain\r\nContent-Length: 2\r\n\r\nno");
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_HTTP, 1, request(1, 5000, "GET", server.at("http", "/")));
                equal("401 no done", client.all());
            }
        });
        test("a cancel ends a stream once and closes it", () -> {
            LinkedBlockingQueue<Integer> end = new LinkedBlockingQueue<>();
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n\r\ndata: 1\n\n");
                try {
                    end.add(socket.getInputStream().read());
                } catch (IOException e) {
                    end.add(-1);
                }
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_HTTP, 1, request(1, 60000, "GET", server.at("http", "/")));
                equal(Ops.NET_HEAD, client.next().op);
                equal(Ops.NET_EVENTS, client.next().op);
                client.send(Ops.SYSTEM_CANCEL, 1, new byte[0]);
                Message last = client.next();
                equal(Ops.SYSTEM_FAIL, last.op);
                equal(Failures.CANCELLED, (int) last.payload[0]);
                equal(-1, end.poll(5, TimeUnit.SECONDS));
                check(client.got.poll(100, TimeUnit.MILLISECONDS) == null);
            }
        });
        test("a slow reader holds the sender back", () -> {
            int size = 6 * 1024 * 1024;
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, "HTTP/1.1 200 OK\r\nContent-Length: " + size + "\r\n\r\n");
                OutputStream out = socket.getOutputStream();
                for (int i = 0; i < size / 65536; i++) out.write(new byte[65536]);
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_HTTP, 1, request(0, 5000, "GET", server.at("http", "/")));
                equal(Ops.NET_HEAD, client.next().op);
                Thread.sleep(300);
                int waiting = client.got.stream().mapToInt(m -> m.payload.length).sum();
                check(waiting > 0 && waiting <= Window.SIZE);
                int total = 0;
                while (true) {
                    Message m = client.next();
                    if (m.op == Ops.SYSTEM_DONE) break;
                    equal(Ops.NET_CHUNK, m.op);
                    total += m.payload.length;
                    ByteArrayOutputStream taken = new ByteArrayOutputStream();
                    u32(taken, m.payload.length);
                    client.send(Ops.NET_TAKEN, 1, taken.toByteArray());
                }
                equal(size, total);
            }
        });
    }

    // --- Sockets

    private static void upgrade(Socket socket, boolean right) throws IOException {
        String text = head(socket.getInputStream());
        int at = text.indexOf("Sec-WebSocket-Key: ") + 19;
        String key = text.substring(at, text.indexOf('\r', at));
        say(socket, "HTTP/1.1 101 Go\r\nUpgrade: WebSocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "
                + (right ? WebSocket.accept(key) : "x") + "\r\n\r\n");
    }

    /** One masked frame of the client: its opcode and body. */
    private static String frame(InputStream in) throws IOException {
        int op = in.read() & 0x0f;
        int size = in.read();
        check((size & 0x80) != 0);
        size &= 0x7f;
        if (size == 126) size = in.read() << 8 | in.read();
        byte[] mask = in.readNBytes(4);
        byte[] body = in.readNBytes(size);
        for (int i = 0; i < size; i++) body[i] ^= mask[i & 3];
        return op + ":" + new String(body, StandardCharsets.UTF_8);
    }

    private static void sockets() {
        test("the accept value of RFC 6455", () ->
                equal("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", WebSocket.accept("dGhlIHNhbXBsZSBub25jZQ==")));
        test("a socket carries messages both ways", () -> {
            LinkedBlockingQueue<String> seen = new LinkedBlockingQueue<>();
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                upgrade(socket, true);
                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream();
                seen.add(frame(in));
                seen.add(frame(in));
                out.write(new byte[] {(byte) 0x89, 1, 'p'});
                seen.add(frame(in));
                // One text message in two frames, then a binary one, then the close.
                out.write(new byte[] {0x01, 1, 'a', (byte) 0x80, 1, 'b', (byte) 0x82, 1, 0, (byte) 0x88, 2, 3, (byte) 0xe8});
                out.flush();
                seen.add(frame(in));
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_SOCKET, 1, request(0, 5000, "GET", server.at("ws", "/s")));
                equal(Ops.NET_HEAD, client.next().op);
                client.send(Ops.NET_SEND, 1, "\u0001hi".getBytes(StandardCharsets.UTF_8));
                client.send(Ops.NET_SEND, 1, ("\u0002" + "x".repeat(300)).getBytes(StandardCharsets.UTF_8));
                equal("016162", hex(client.next().payload));
                equal("0200", hex(client.next().payload));
                equal("0803e8", hex(client.next().payload));
                equal(Ops.SYSTEM_DONE, client.next().op);
                equal("1:hi", seen.poll(5, TimeUnit.SECONDS));
                equal("2:" + "x".repeat(300), seen.poll(5, TimeUnit.SECONDS));
                equal("10:p", seen.poll(5, TimeUnit.SECONDS));
                check(seen.poll(5, TimeUnit.SECONDS).startsWith("8:"));
            }
        });
        test("a wrong accept value is a failure", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> upgrade(socket, false))) {
                Client client = new Client(plain());
                client.send(Ops.NET_SOCKET, 1, request(0, 5000, "GET", server.at("ws", "/")));
                equal(" fail " + Failures.PROTOCOL, client.all());
            }
        });
        test("a refused socket is an answer", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                head(socket.getInputStream());
                say(socket, "HTTP/1.1 401 No\r\nContent-Length: 0\r\n\r\n");
            })) {
                Client client = new Client(plain());
                client.send(Ops.NET_SOCKET, 1, request(0, 5000, "GET", server.at("ws", "/")));
                equal("401  done", client.all());
            }
        });
    }

    // --- TLS

    private static void tls() throws Exception {
        Path dir = Files.createTempDirectory("openhub-tls");
        Path file = dir.resolve("test.p12");
        String word = "TEST-ONLY";
        int code = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-keystore", file.toString(), "-storetype", "PKCS12", "-storepass", word, "-alias", "a",
                "-keyalg", "EC", "-groupname", "secp256r1", "-dname", "CN=right.test", "-ext", "san=dns:right.test")
                .redirectErrorStream(true).redirectOutput(dir.resolve("log").toFile()).start().waitFor();
        equal(0, code);
        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(file)) {
            store.load(in, word.toCharArray());
        }
        for (String each : new String[] {"test.p12", "log"}) Files.delete(dir.resolve(each));
        Files.delete(dir);
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, word.toCharArray());
        SSLContext own = SSLContext.getInstance("TLS");
        own.init(keys.getKeyManagers(), null, null);
        KeyStore trust = KeyStore.getInstance("PKCS12");
        trust.load(null, null);
        trust.setCertificateEntry("a", store.getCertificate("a"));
        TrustManagerFactory managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        SSLContext friend = SSLContext.getInstance("TLS");
        friend.init(null, managers.getTrustManagers(), null);

        test("a trusted certificate with the right name", () -> equal("200 ok done", secure(own, friend.getSocketFactory(), "right.test")));
        test("a trusted certificate with another name", () -> equal(" fail " + Failures.CERTIFICATE,
                secure(own, friend.getSocketFactory(), "wrong.test")));
        test("a certificate that the system does not trust", () -> equal(" fail " + Failures.CERTIFICATE,
                secure(own, null, "right.test")));
        String pin = hex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(store.getCertificate("a").getEncoded()));
        test("a pinned certificate that matches", () -> equal("200 ok done",
                secure(own, friend.getSocketFactory(), "right.test", pin)));
        test("a pinned certificate that does not match", () -> equal(" fail " + Failures.CERTIFICATE,
                secure(own, friend.getSocketFactory(), "right.test", "0".repeat(64))));
        test("a server without TLS", () -> {
            try (Server server = new Server(ServerSocketFactory.getDefault(), socket -> {
                say(socket, "HTTP/1.1 400 Bad\r\n\r\n");
                socket.getInputStream().read(new byte[4096]);
            })) {
                equal(" fail " + Failures.PROTOCOL, new Client(plain()).get(server.at("https", "/")));
            }
        });
    }

    private static String secure(SSLContext own, SSLSocketFactory trusted, String name) throws Exception {
        return secure(own, trusted, name, "");
    }

    private static String secure(SSLContext own, SSLSocketFactory trusted, String name, String pin) throws Exception {
        LinkedBlockingQueue<String> seen = new LinkedBlockingQueue<>();
        try (Server server = new Server(own.getServerSocketFactory(), socket -> {
            seen.add(head(socket.getInputStream()));
            say(socket, "HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok");
        })) {
            Http http = new Http(host -> new InetAddress[] {InetAddress.getByName("127.0.0.1")}, trusted);
            String result = new Client(http).get("https://" + name + ":" + server.socket.getLocalPort() + "/", pin);
            // Nothing of a request may reach a server that was not accepted.
            if (result.contains("fail")) check(seen.isEmpty() || seen.poll().isEmpty());
            return result;
        }
    }
}
