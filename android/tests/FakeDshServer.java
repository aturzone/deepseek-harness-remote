package ir.aturzone.dshremote;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * A DSH server for host tests: HTTP, the {@code api/remote.mux} WebSocket and optional TLS on one loopback port,
 * behind an optional gateway sign-in form. It listens on 127.0.0.1 only and closes every HTTP connection after one
 * response.
 *
 * <p>Routes in {@link #fault}, {@link #await} and {@link #count} are the method and the path below the prefix, without
 * the query: {@code "GET /"}, {@code "POST /api/session/list"}, {@code "GET /api/remote.mux"}. Waits use monitors and
 * latches and fail the test after {@link #WAIT_MS}.
 */
final class FakeDshServer implements AutoCloseable {
    static final long WAIT_MS = 5_000;
    /** A QR token with the length and alphabet that DSH uses. */
    static final String QR = "Abcdefghijklmnopqrstuvwxyz0123456789-_ABCDE";
    static final String MUX = "GET /api/remote.mux";

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final String GATEWAY_COOKIE = "gw=1";
    private static final String DSH_COOKIE = "dsh-auth-test=v1";

    // ---------------------------------------------------------------- configuration

    static final class Builder {
        private String prefix = "/dsh/";
        private String gatewayUser;
        private String gatewayPassword;
        private int formStatus = 401;
        private int acceptStatus = 303;
        private String acceptLocation;
        private String token;
        private String qr;
        private boolean pairing;
        private boolean plainSignIn;
        private SSLContext tls;

        Builder prefix(String value) { prefix = value; return this; }

        /**
         * Put a sign-in form in front of every path. {@code status} is the status of the form for a request that is
         * not signed in and for a wrong password; 302 redirects to a separate form page that has status 200.
         */
        Builder gateway(String user, String password, int status) {
            gatewayUser = user;
            gatewayPassword = password;
            formStatus = status;
            return this;
        }

        /** The gateway's answer to the right password: 303 to {@code location}, or a page of its own with 200. */
        Builder gatewayAccepts(int status, String location) {
            acceptStatus = status;
            acceptLocation = location;
            return this;
        }

        /** Require DSH sign-in and accept {@code GET /?token=value}. */
        Builder token(String value) { token = value; return this; }

        /** Require DSH sign-in and accept {@code POST /?login=qr} with this body once. */
        Builder qr(String value) { qr = value; return this; }

        /** Require DSH sign-in and show the device pairing element. */
        Builder pairing() { pairing = true; return this; }

        /** Answer an unauthenticated {@code GET /} with text/plain, as older DSH versions do. */
        Builder plainSignIn() { plainSignIn = true; return this; }

        Builder tls(SSLContext context) { tls = context; return this; }

        FakeDshServer start() throws IOException { return new FakeDshServer(this); }
    }

    static Builder builder() { return new Builder(); }

    // ---------------------------------------------------------------- faults

    /** A one-shot change to the answer of one route. */
    static final class Fault {
        private final byte[] raw;
        private final CountDownLatch hold;
        private final int dropAfter;
        private boolean linger;
        private boolean halfClose;

        private Fault(byte[] raw, CountDownLatch hold, int dropAfter) {
            this.raw = raw;
            this.hold = hold;
            this.dropAfter = dropAfter;
        }

        /** After the answer, keep the connection open until the client closes it. */
        Fault linger() {
            linger = true;
            return this;
        }

        /** After the answer, send no more and keep reading until the client closes the connection. */
        Fault halfClose() {
            halfClose = true;
            return linger();
        }

        /** Answer with this status and body instead of the normal answer. Each header is one "Name: value" line. */
        static Fault answer(int status, String type, String body, String... headers) {
            return new Fault(response(status, type, body.getBytes(StandardCharsets.UTF_8), headers), null, -1);
        }

        static Fault status(int status) { return answer(status, "text/plain", "status " + status); }

        static Fault redirect(int status, String location) {
            return answer(status, "text/plain", "", "Location: " + location);
        }

        /** Answer 200 with this many bytes that are not JSON. */
        static Fault body(int size) {
            byte[] filler = new byte[size];
            Arrays.fill(filler, (byte) 'x');
            return new Fault(response(200, "application/json", filler), null, -1);
        }

        /** Answer 200 with a Content-Length that is this much larger than the four bytes that follow. */
        static Fault shortBody(int missing) {
            return new Fault(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + (4 + missing)
                    + "\r\nConnection: close\r\n\r\nhalf").getBytes(StandardCharsets.UTF_8), null, -1);
        }

        /** Wait for the latch, then give the normal answer. */
        static Fault hold(CountDownLatch release) { return new Fault(null, release, -1); }

        /** Handle the request normally, but send only this many bytes of the answer and close the connection. */
        static Fault dropAfter(int bytes) { return new Fault(null, null, bytes); }

        /** Refuse the WebSocket upgrade with this status. */
        static Fault refuseUpgrade(int status) { return status(status); }

        /** Send these bytes as the whole answer. */
        static Fault raw(String bytes) {
            return new Fault(bytes.getBytes(StandardCharsets.ISO_8859_1), null, -1);
        }
    }

    /** Thrown by an {@link #onRpc} handler to answer with a DSH business error. */
    static final class RpcFailure extends RuntimeException {
        final String code;

        RpcFailure(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    // ---------------------------------------------------------------- recorded traffic

    static final class Request {
        final String method;
        /** Path below the prefix, starting with a slash, without the query. */
        final String path;
        final String query;
        final Map<String, String> headers;
        final byte[] body;

        Request(String method, String path, String query, Map<String, String> headers, byte[] body) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.body = body;
        }

        String route() { return method + " " + path; }

        String text() { return new String(body, StandardCharsets.UTF_8); }

        /** The header value, or an empty string. */
        String header(String name) { return headers.getOrDefault(name.toLowerCase(Locale.ROOT), ""); }

        boolean hasCookie(String pair) {
            for (String item : header("Cookie").split(";")) if (item.trim().equals(pair)) return true;
            return false;
        }

        private Map<String, String> fields(String encoded) {
            Map<String, String> out = new LinkedHashMap<>();
            for (String pair : encoded.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0) out.put(decode(pair.substring(0, eq)), decode(pair.substring(eq + 1)));
            }
            return out;
        }

        Map<String, String> form() { return fields(text()); }

        Map<String, String> params() { return fields(query); }
    }

    /** One accepted WebSocket. */
    final class Peer {
        final int index;
        final Request request;
        private final Socket socket;
        private final OutputStream out;
        private final Map<String, String> streams = new LinkedHashMap<>();
        private final List<String> received = new ArrayList<>();
        private final List<String> pongs = new ArrayList<>();
        private int closeCode = -1;
        private boolean ended;
        private String violation;

        Peer(int index, Request request, Socket socket, OutputStream out) {
            this.index = index;
            this.request = request;
            this.socket = socket;
            this.out = out;
        }

        /** Wait until the client has opened this endpoint, and return the stream id. */
        String awaitStream(String endpoint) {
            waitFor(() -> streamOf(endpoint) != null, "stream " + endpoint + " opened");
            synchronized (monitor) { return streamOf(endpoint); }
        }

        private String streamOf(String endpoint) {
            for (Map.Entry<String, String> entry : streams.entrySet()) {
                if (entry.getValue().equals(endpoint)) return entry.getKey();
            }
            return null;
        }

        void item(String endpoint, Object value) throws IOException {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("type", "item");
            frame.put("streamId", awaitStream(endpoint));
            frame.put("value", value);
            text(Json.write(frame));
        }

        void fail(String endpoint, String code) throws IOException {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("code", code);
            error.put("message", "scripted failure");
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("type", "error");
            frame.put("streamId", forget(endpoint));
            frame.put("error", error);
            text(Json.write(frame));
        }

        void end(String endpoint) throws IOException {
            Map<String, Object> frame = new LinkedHashMap<>();
            frame.put("type", "end");
            frame.put("streamId", forget(endpoint));
            text(Json.write(frame));
        }

        private String forget(String endpoint) {
            String id = awaitStream(endpoint);
            synchronized (monitor) { streams.remove(id); }
            return id;
        }

        void text(String text) throws IOException { frame(0x81, text.getBytes(StandardCharsets.UTF_8)); }

        void ping(String data) throws IOException { frame(0x89, data.getBytes(StandardCharsets.UTF_8)); }

        void awaitPong(String data) {
            waitFor(() -> pongs.contains(data), "pong received");
        }

        /** Send one frame whose first byte is {@code first}: FIN, reserved bits and opcode. */
        void frame(int first, byte[] payload) throws IOException {
            ByteArrayOutputStream frame = new ByteArrayOutputStream();
            frame.write(first);
            if (payload.length <= 125) frame.write(payload.length);
            else if (payload.length <= 65535) {
                frame.write(126);
                frame.write(payload.length >>> 8);
                frame.write(payload.length);
            } else {
                frame.write(127);
                for (int shift = 56; shift >= 0; shift -= 8) frame.write((int) ((long) payload.length >>> shift));
            }
            frame.write(payload);
            raw(frame.toByteArray());
        }

        void raw(byte[] bytes) throws IOException {
            synchronized (out) {
                out.write(bytes);
                out.flush();
            }
        }

        /** Close the connection without a close frame. */
        void drop() {
            try { socket.close(); } catch (IOException ignored) { /* the client may have closed it first */ }
        }

        /** Announce a 100-byte text frame, send 10 bytes of it, and close the connection. */
        void dropMidFrame() throws IOException {
            byte[] part = new byte[12];
            part[0] = (byte) 0x81;
            part[1] = 100;
            raw(part);
            drop();
        }

        /** Wait until the client's side of the connection has ended. */
        void awaitClosed() { waitFor(() -> ended, "peer " + index + " closed"); }

        boolean isOpen() { synchronized (monitor) { return !ended; } }

        /** The status code of the client's close frame: 0 for a frame without a code, -1 when there was no frame. */
        int closeCode() { synchronized (monitor) { return closeCode; } }

        /** What the client did against RFC 6455, or null. */
        String violation() { synchronized (monitor) { return violation; } }

        List<String> received() { synchronized (monitor) { return new ArrayList<>(received); } }

        void awaitText(String part) {
            waitFor(() -> {
                for (String text : received) if (text.contains(part)) return true;
                return false;
            }, "client frame with " + part);
        }

        private void run(InputStream in) {
            try {
                while (true) {
                    int first = need(in);
                    int second = need(in);
                    long length = second & 0x7F;
                    if (length == 126) length = (need(in) << 8) | need(in);
                    else if (length == 127) {
                        length = 0;
                        for (int i = 0; i < 8; i++) length = (length << 8) | need(in);
                    }
                    if ((second & 0x80) == 0) violate("unmasked frame");
                    byte[] mask = exactly(in, 4);
                    byte[] payload = exactly(in, (int) length);
                    for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
                    if ((first & 0x80) == 0) violate("fragmented frame");
                    int opcode = first & 0x0F;
                    if (opcode == 0x8) {
                        synchronized (monitor) {
                            closeCode = payload.length < 2 ? 0 : ((payload[0] & 0xFF) << 8) | (payload[1] & 0xFF);
                        }
                        frame(0x88, payload);
                        return;
                    }
                    if (opcode == 0xA) {
                        synchronized (monitor) {
                            pongs.add(new String(payload, StandardCharsets.UTF_8));
                            monitor.notifyAll();
                        }
                    } else if (opcode == 0x1) receive(new String(payload, StandardCharsets.UTF_8));
                    else violate("opcode " + opcode);
                }
            } catch (IOException closed) {
                // The connection ended; isOpen and awaitClosed report it.
            } finally {
                synchronized (monitor) {
                    ended = true;
                    monitor.notifyAll();
                }
            }
        }

        private void violate(String what) throws IOException {
            synchronized (monitor) { if (violation == null) violation = what; }
            throw new IOException(what);
        }

        private void receive(String text) throws IOException {
            Map<?, ?> frame = Json.map(Json.parse(text));
            String id = Json.string(frame.get("streamId"));
            String endpoint = null;
            List<Object> first = Collections.emptyList();
            synchronized (monitor) {
                received.add(text);
                if ("open".equals(frame.get("type"))) {
                    endpoint = Json.string(frame.get("endpoint"));
                    if (streams.containsKey(id)) violate("duplicate stream id");
                    streams.put(id, endpoint);
                    first = baselines.getOrDefault(endpoint, Collections.emptyList());
                } else if ("cancel".equals(frame.get("type"))) streams.remove(id);
                monitor.notifyAll();
            }
            for (Object value : first) item(endpoint, value);
        }
    }

    // ---------------------------------------------------------------- server state

    private final Builder config;
    private final ServerSocket server;
    private final Object monitor = new Object();
    private final List<Request> requests = new ArrayList<>();
    private final List<Peer> peers = new ArrayList<>();
    private final Set<Socket> sockets = new HashSet<>();
    private final Map<String, Deque<Fault>> faults = new HashMap<>();
    private final Map<String, Function<Map<?, ?>, Object>> rpcs = new HashMap<>();
    private final Map<String, List<Object>> baselines = new HashMap<>();
    private final Set<String> promptIds = new HashSet<>();
    private boolean qrUsed;
    private int created;
    private String pairId;
    private String pairSecret;
    private String pairStatus = "none";
    private volatile boolean stopped;

    private FakeDshServer(Builder config) throws IOException {
        this.config = config;
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        server = config.tls == null ? new ServerSocket(0, 50, loopback)
                : config.tls.getServerSocketFactory().createServerSocket(0, 50, loopback);
        onRpc("session/list", args -> object("items", Collections.singletonList(
                object("sessionId", "s1", "updatedAt", 1L, "running", false, "blank", false, "agentAvailable", true))));
        onRpc("session/create", args -> {
            synchronized (monitor) { return object("sessionId", "new-" + ++created); }
        });
        onRpc("session/prompt", args -> {
            synchronized (monitor) { promptIds.add(String.valueOf(Json.map(args.get("request")).get("requestId"))); }
            return object("accepted", true);
        });
        onRpc("session/cancel", args -> object("accepted", true));
        baseline("workspace/follow", object("type", "baseline", "workspaces", Collections.emptyList()));
        baseline("sessionStatus/follow", object("type", "baseline", "sessions", Collections.emptyList()));
        baseline("session/control", object("type", "baseline"));
        Thread accept = new Thread(this::acceptLoop, "fake-dsh-accept");
        accept.setDaemon(true);
        accept.start();
    }

    /** A JSON object from alternating keys and values. */
    static Map<String, Object> object(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) out.put((String) pairs[i], pairs[i + 1]);
        return out;
    }

    int port() { return server.getLocalPort(); }

    URI base() {
        return URI.create((config.tls == null ? "http" : "https") + "://127.0.0.1:" + port() + config.prefix);
    }

    /** The link DSH shows as a QR code. */
    String qrLink() { return base() + "?login=qr#" + config.qr; }

    String tokenLink() { return base() + "?token=" + config.token; }

    void onRpc(String method, Function<Map<?, ?>, Object> reply) {
        synchronized (monitor) { rpcs.put(method, reply); }
    }

    /** Replace the values sent when a client opens this stream. No values means that the stream stays silent. */
    void baseline(String endpoint, Object... values) {
        synchronized (monitor) { baselines.put(endpoint, Arrays.asList(values)); }
    }

    /** Send one item to every open connection. */
    void emit(String endpoint, Object value) throws IOException {
        for (Peer peer : live()) peer.item(endpoint, value);
    }

    /** End this stream with an error on every open connection. */
    void failStream(String endpoint, String code) throws IOException {
        for (Peer peer : live()) peer.fail(endpoint, code);
    }

    /** Queue a fault for the next request on this route. */
    void fault(String route, Fault fault) {
        synchronized (monitor) { faults.computeIfAbsent(route, key -> new ArrayDeque<>()).add(fault); }
    }

    List<Request> requests() { synchronized (monitor) { return new ArrayList<>(requests); } }

    int count(String route) {
        int count = 0;
        for (Request request : requests()) if (request.route().equals(route)) count++;
        return count;
    }

    /** Wait for a request on this route and return the most recent one. */
    Request await(String route) {
        waitFor(() -> last(route) != null, route);
        synchronized (monitor) { return last(route); }
    }

    private Request last(String route) {
        for (int i = requests.size() - 1; i >= 0; i--) if (requests.get(i).route().equals(route)) return requests.get(i);
        return null;
    }

    /** Wait for the WebSocket with this number; the first one is 0. */
    Peer awaitPeer(int index) {
        waitFor(() -> peers.size() > index, "peer " + index);
        synchronized (monitor) { return peers.get(index); }
    }

    private List<Peer> live() {
        synchronized (monitor) {
            List<Peer> out = new ArrayList<>();
            for (Peer peer : peers) if (!peer.ended) out.add(peer);
            return out;
        }
    }

    int openPeers() { return live().size(); }

    void awaitOpenPeers(int count) {
        waitFor(() -> {
            int open = 0;
            for (Peer peer : peers) if (!peer.ended) open++;
            return open == count;
        }, count + " open peers");
    }

    /** Wait until no accepted TCP connection is open. */
    void awaitIdle() { waitFor(sockets::isEmpty, "every connection closed"); }

    /** Number of prompts with a different requestId. */
    int prompts() { synchronized (monitor) { return promptIds.size(); } }

    /** Set the answer to the next {@code pairing/status}: pending, denied, expired or completed. */
    void pairStatus(String status) { synchronized (monitor) { pairStatus = status; } }

    private void waitFor(BooleanSupplier ready, String what) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
        synchronized (monitor) {
            while (!ready.getAsBoolean()) {
                long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (left <= 0) throw new AssertionError("timed out: " + what);
                try {
                    monitor.wait(left);
                } catch (InterruptedException interrupted) {
                    throw new AssertionError("interrupted: " + what);
                }
            }
        }
    }

    @Override public void close() throws IOException {
        stopped = true;
        server.close();
        List<Socket> open;
        synchronized (monitor) { open = new ArrayList<>(sockets); }
        for (Socket socket : open) socket.close();
    }

    // ---------------------------------------------------------------- HTTP

    private void acceptLoop() {
        while (!stopped) {
            Socket socket;
            try {
                socket = server.accept();
            } catch (IOException closed) {
                return;
            }
            synchronized (monitor) { sockets.add(socket); }
            Thread thread = new Thread(() -> serve(socket), "fake-dsh-connection");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private void serve(Socket socket) {
        try (Socket connection = socket) {
            connection.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(connection.getInputStream());
            OutputStream out = connection.getOutputStream();
            Request request = read(in);
            Fault fault;
            synchronized (monitor) {
                requests.add(request);
                Deque<Fault> queue = faults.get(request.route());
                fault = queue == null ? null : queue.poll();
                monitor.notifyAll();
            }
            if (fault != null && fault.hold != null) fault.hold.await(WAIT_MS, TimeUnit.MILLISECONDS);
            byte[] answer = fault != null && fault.raw != null ? fault.raw : answer(request);
            boolean upgrade = answer == null;
            if (upgrade) answer = upgrade(request);
            if (fault != null && fault.dropAfter >= 0) {
                out.write(answer, 0, Math.min(fault.dropAfter, answer.length));
                out.flush();
                return;
            }
            Peer peer = null;
            if (upgrade) {
                synchronized (monitor) { peer = new Peer(peers.size(), request, connection, out); }
            }
            out.write(answer);
            out.flush();
            if (fault != null && fault.linger) {
                if (fault.halfClose) connection.shutdownOutput();
                while (in.read() >= 0) { /* discard until the client closes */ }
                return;
            }
            if (peer != null) {
                synchronized (monitor) {
                    peers.add(peer);
                    monitor.notifyAll();
                }
                peer.run(in);
            }
        } catch (IOException | InterruptedException ended) {
            // A client that closes early is part of several tests; their assertions report the effect.
        } finally {
            synchronized (monitor) {
                sockets.remove(socket);
                monitor.notifyAll();
            }
        }
    }

    private Request read(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int b = need(in);
            head.write(b);
            matched = b == "\r\n\r\n".charAt(matched) ? matched + 1 : b == '\r' ? 1 : 0;
        }
        String[] lines = head.toString(StandardCharsets.ISO_8859_1).split("\r\n");
        String[] start = lines[0].split(" ");
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) headers.put(lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT), lines[i].substring(colon + 1).trim());
        }
        byte[] body = exactly(in, Integer.parseInt(headers.getOrDefault("content-length", "0")));
        String target = start.length > 1 ? start[1] : "/";
        int question = target.indexOf('?');
        String path = question < 0 ? target : target.substring(0, question);
        // A path outside the prefix is recorded whole, so that it cannot match a route of this server.
        path = path.startsWith(config.prefix) ? "/" + path.substring(config.prefix.length()) : "outside:" + path;
        return new Request(start[0], path, question < 0 ? "" : target.substring(question + 1), headers, body);
    }

    /** The complete response, or null when the request is to become a WebSocket. */
    private byte[] answer(Request request) {
        if (config.gatewayUser != null && !request.hasCookie(GATEWAY_COOKIE)) return gateway(request);
        if (request.route().equals("GET /") || request.route().equals("POST /")) return root(request);
        if (request.path.startsWith("/pairing/") && config.pairing) return pair(request);
        if (request.path.startsWith("/api/")) {
            if (!signedIn(request)) return response(401, "text/plain", "unauthorized");
            if (request.route().equals(MUX)) return null;
            return rpc(request);
        }
        return response(404, "text/plain", "not found");
    }

    private byte[] gateway(Request request) {
        if (request.route().equals("POST /gateway/login")) {
            Map<String, String> form = request.form();
            if (config.gatewayUser.equals(form.get("user")) && config.gatewayPassword.equals(form.get("pass"))
                    && "a b&c".equals(form.get("csrf"))) {
                String cookie = "Set-Cookie: " + GATEWAY_COOKIE + "; Path=/; HttpOnly";
                if (config.acceptStatus == 200) return response(200, "text/html", "<html><body>Signed in</body></html>", cookie);
                String location = config.acceptLocation == null ? config.prefix : config.acceptLocation;
                return response(config.acceptStatus, "text/plain", "", cookie, "Location: " + location);
            }
            return gatewayForm("Wrong user name or password");
        }
        if (config.formStatus == 302 && !request.path.equals("/gateway/login")) {
            return response(302, "text/plain", "", "Location: " + config.prefix + "gateway/login?next=" + config.prefix);
        }
        return gatewayForm("Remote access");
    }

    private byte[] gatewayForm(String title) {
        return response(config.formStatus == 302 ? 200 : config.formStatus, "text/html", "<html><body><h1>" + title
                + "</h1><form method=\"post\" action=\"" + config.prefix + "gateway/login\">"
                + "<input type=\"text\" name=\"user\"><input type=\"password\" name=\"pass\">"
                + "<input type=\"hidden\" name=\"csrf\" value=\"a b&amp;c\"><button>Sign in</button></form></body></html>");
    }

    private boolean signedIn(Request request) {
        boolean required = config.token != null || config.qr != null || config.pairing;
        return !required || request.hasCookie(DSH_COOKIE);
    }

    private byte[] root(Request request) {
        String cookie = "Set-Cookie: " + DSH_COOKIE + "; Max-Age=2592000; Path=" + config.prefix
                + "; Expires=Thu, 01 Jan 2099 00:00:00 GMT; HttpOnly; SameSite=Strict" + (config.tls == null ? "" : "; Secure");
        Map<String, String> params = request.params();
        boolean qr = "qr".equals(params.get("login"));
        if (request.method.equals("POST")) {
            if (!qr) return response(404, "text/plain", "not found");
            synchronized (monitor) {
                if (config.qr == null || request.body.length != 43) return response(400, "text/plain", "malformed");
                if (qrUsed || !config.qr.equals(request.text())) return response(410, "text/plain", "expired");
                qrUsed = true;
            }
            return response(204, null, "", cookie);
        }
        if (params.containsKey("token")) {
            if (config.token != null && config.token.equals(params.get("token"))) {
                return response(303, "text/plain", "", "Location: ./", cookie);
            }
            return response(401, "text/plain", "dsh web authentication required; open the link that dsh printed");
        }
        if (qr) return response(200, "text/html", signInPage());
        if (signedIn(request)) {
            return response(200, "text/html", "<!doctype html><html><head><title>DSH</title></head><body><div id=\"root\"></div>"
                    + "<script>window.__DSH_BOOT__={\"plugins\":[]}</script></body></html>");
        }
        if (config.plainSignIn) {
            return response(401, "text/plain", "dsh web authentication required; open the link that dsh printed");
        }
        return response(401, "text/html", signInPage());
    }

    private String signInPage() {
        return "<!doctype html><html><head><title>DSH</title></head><body>"
                + (config.pairing ? "<dsh-device-pairing></dsh-device-pairing>" : "")
                + "<form id=\"token-form\" action=\"./\" method=\"get\" class=\"token\"><label for=\"token\">Access token</label>"
                + "<input id=\"token\" type=\"password\" name=\"token\" autocomplete=\"off\" required><button>Sign in</button></form>"
                + "</body></html>";
    }

    private byte[] pair(Request request) {
        if (!request.method.equals("POST")) return response(405, "text/plain", "method");
        Map<?, ?> body;
        try {
            body = Json.map(Json.parse(request.text()));
        } catch (Json.ParseException bad) {
            return response(400, "text/plain", "malformed");
        }
        synchronized (monitor) {
            String id = String.valueOf(body.get("id"));
            String secret = String.valueOf(body.get("secret"));
            if (request.path.equals("/pairing/request")) {
                pairId = id;
                pairSecret = secret;
                pairStatus = "pending";
                return json(object("code", "123456", "authority", "127.0.0.1:" + port(), "sourceIp", "127.0.0.1",
                        "expiresInMs", 120_000L, "pollIntervalMs", 1_000L));
            }
            if (!id.equals(pairId) || !secret.equals(pairSecret)) return response(404, "text/plain", "unknown request");
            if (request.path.equals("/pairing/cancel")) pairStatus = "cancelled";
            else if (!request.path.equals("/pairing/status")) return response(404, "text/plain", "not found");
            byte[] status = Json.writeUtf8(object("status", pairStatus));
            return pairStatus.equals("completed")
                    ? response(200, "application/json", status, "Set-Cookie: " + DSH_COOKIE + "; Path=" + config.prefix + "; HttpOnly")
                    : response(200, "application/json", status);
        }
    }

    private byte[] rpc(Request request) {
        if (!request.method.equals("POST")) return response(404, "text/plain", "not found");
        String method = request.path.substring("/api/".length());
        Function<Map<?, ?>, Object> reply;
        synchronized (monitor) { reply = rpcs.get(method); }
        if (reply == null) return response(404, "text/plain", "not found");
        Map<?, ?> envelope;
        try {
            envelope = Json.map(Json.parse(request.text()));
        } catch (Json.ParseException bad) {
            return response(400, "text/plain", "malformed");
        }
        Map<?, ?> payload = envelope == null ? null : Json.map(envelope.get("payload"));
        Map<?, ?> args = payload == null ? null : Json.map(payload.get("args"));
        if (args == null || !"client-request".equals(envelope.get("type")) || !method.equals(envelope.get("method"))) {
            return response(400, "text/plain", "malformed");
        }
        Object result;
        try {
            result = object("ok", true, "value", reply.apply(args));
        } catch (RpcFailure failure) {
            result = object("ok", false, "error", object("code", failure.code, "message", failure.getMessage()));
        }
        return json(object("type", "server-response", "rpcId", envelope.get("rpcId"), "result", result));
    }

    private static byte[] upgrade(Request request) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(
                    (request.header("Sec-WebSocket-Key") + GUID).getBytes(StandardCharsets.ISO_8859_1));
            return ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + Base64.getEncoder().encodeToString(digest) + "\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static byte[] json(Object value) { return response(200, "application/json", Json.writeUtf8(value)); }

    private static byte[] response(int status, String type, String body, String... headers) {
        return response(status, type, body.getBytes(StandardCharsets.UTF_8), headers);
    }

    private static byte[] response(int status, String type, byte[] body, String... headers) {
        StringBuilder head = new StringBuilder("HTTP/1.1 ").append(status).append(" Test\r\nConnection: close\r\n");
        if (type != null) head.append("Content-Type: ").append(type).append("; charset=utf-8\r\n");
        if (status != 204) head.append("Content-Length: ").append(body.length).append("\r\n");
        for (String header : headers) head.append(header).append("\r\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] start = head.append("\r\n").toString().getBytes(StandardCharsets.ISO_8859_1);
        out.write(start, 0, start.length);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static int need(InputStream in) throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException();
        return b;
    }

    private static byte[] exactly(InputStream in, int length) throws IOException {
        byte[] data = in.readNBytes(length);
        if (data.length < length) throw new EOFException();
        return data;
    }

    // ---------------------------------------------------------------- TLS

    /** A server certificate for one name, and a client that trusts that certificate. */
    static final class Tls {
        final SSLContext server;
        final SSLSocketFactory client;

        private Tls(SSLContext server, SSLSocketFactory client) {
            this.server = server;
            this.client = client;
        }

        /**
         * Make a certificate with the JDK's keytool. {@code names} is a subject alternative name list such as
         * {@code ip:127.0.0.1}. Returns null when keytool is unavailable, so that the caller can skip its TLS checks.
         */
        static Tls create(String names) throws Exception {
            File tool = new File(System.getProperty("java.home"), "bin/keytool");
            if (!tool.canExecute()) return null;
            File dir = Files.createTempDirectory("dshtls").toFile();
            File store = new File(dir, "server.p12");
            char[] password = "test-only".toCharArray();
            try {
                Process process = new ProcessBuilder(tool.getPath(), "-genkeypair", "-alias", "server", "-keyalg", "EC",
                        "-groupname", "secp256r1", "-dname", "CN=dsh-test", "-ext", "san=" + names, "-validity", "2",
                        "-storetype", "PKCS12", "-keystore", store.getPath(), "-storepass", new String(password))
                        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    return null;
                }
                if (process.exitValue() != 0 || !store.isFile()) return null;
                KeyStore keys = KeyStore.getInstance("PKCS12");
                try (InputStream in = new FileInputStream(store)) { keys.load(in, password); }
                KeyManagerFactory own = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
                own.init(keys, password);
                KeyStore trusted = KeyStore.getInstance("PKCS12");
                trusted.load(null, null);
                trusted.setCertificateEntry("server", keys.getCertificate("server"));
                TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                trust.init(trusted);
                SSLContext server = SSLContext.getInstance("TLS");
                server.init(own.getKeyManagers(), null, null);
                SSLContext client = SSLContext.getInstance("TLS");
                client.init(null, trust.getTrustManagers(), null);
                return new Tls(server, client.getSocketFactory());
            } finally {
                store.delete();
                dir.delete();
            }
        }
    }
}
