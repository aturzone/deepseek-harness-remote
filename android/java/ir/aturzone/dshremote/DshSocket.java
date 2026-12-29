package ir.aturzone.dshremote;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal RFC 6455 WebSocket client over TCP/TLS for the DSH stream mux (`api/remote.mux`).
 * No external dependencies; permessage-deflate is not offered, so frames stay plain UTF-8 JSON.
 *
 * <p>One object is one connection attempt: {@link #connect()} runs once, and {@link #close()} is final. A reader
 * thread answers pings and queues messages. A second thread calls the listener, so slow work there does not delay the
 * pongs. No lock is held during a callback.
 */
final class DshSocket {
    /**
     * {@link #onOpen} runs on the thread that called connect, before any message. The other callbacks run in order on
     * one thread. {@link #onClosed} is the last callback and comes once, but only if connect returned normally. An
     * unchecked exception from a callback closes the connection.
     */
    interface Listener {
        void onOpen();

        void onText(String message);

        void onClosed(String reason);
    }

    /** The server answered the upgrade with another status than 101. */
    static final class RefusedException extends IOException {
        final int status;
        /** As in {@link DshHttp.Response#authScheme}. */
        final String authScheme;

        RefusedException(int status, String authScheme) {
            super("upgrade refused: " + status);
            this.status = status;
            this.authScheme = authScheme;
        }
    }

    /** A frame that RFC 6455 or this client does not allow. */
    private static final class ProtocolException extends IOException {
        final int closeCode;

        ProtocolException(int closeCode, String reason) {
            super(reason);
            this.closeCode = closeCode;
        }
    }

    static final int MAX_MESSAGE_BYTES = 16 * 1024 * 1024;

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_HEADER_BYTES = 32 * 1024;
    private static final int MAX_QUEUED_CHARS = 2 * MAX_MESSAGE_BYTES;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int HANDSHAKE_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 45_000;
    /** How long close waits, on its own thread, for the server's close frame. */
    private static final int CLOSE_WAIT_MS = 1_000;

    private static final int CONTINUATION = 0x0;
    private static final int TEXT = 0x1;
    private static final int CLOSE = 0x8;
    private static final int PING = 0x9;
    private static final int PONG = 0xA;

    private final URI base;
    private final String origin;
    private final String cookieHeader;
    private final SSLSocketFactory tls;
    private final Listener listener;
    private final SecureRandom random = new SecureRandom();
    private final ReentrantLock writeLock = new ReentrantLock();
    private final CountDownLatch readerDone = new CountDownLatch(1);

    /** Guards the fields below. */
    private final Object state = new Object();
    private boolean started;
    private boolean closed;
    private Socket raw;
    private Socket secure;
    private OutputStream output;
    private final ArrayDeque<String> inbox = new ArrayDeque<>();
    private long inboxChars;
    /** Set when no more messages will arrive. */
    private String endReason;

    DshSocket(URI base, String origin, String cookieHeader, Listener listener) {
        this(base, origin, cookieHeader, null, listener);
    }

    /** {@code tls} replaces the platform's trusted certificates; null uses them. The host name is always checked. */
    DshSocket(URI base, String origin, String cookieHeader, SSLSocketFactory tls, Listener listener) {
        this.base = base;
        this.origin = origin;
        this.cookieHeader = cookieHeader == null ? "" : cookieHeader;
        this.tls = tls;
        this.listener = listener;
    }

    /**
     * Open the TCP/TLS connection, perform the HTTP upgrade, then start the read loop. If this throws, the connection
     * is closed and no other callback follows. {@link #close()} from another thread makes it throw.
     */
    void connect() throws IOException {
        synchronized (state) {
            if (closed) throw new IOException("closed");
            if (started) throw new IOException("already connected");
            started = true;
        }
        boolean connected = false;
        try {
            InputStream in = handshake();
            listener.onOpen();
            Thread reader = new Thread(() -> readLoop(in), "dsh-ws");
            reader.setDaemon(true);
            Thread delivery = new Thread(this::deliverLoop, "dsh-ws-events");
            delivery.setDaemon(true);
            delivery.start();
            reader.start();
            connected = true;
        } catch (RuntimeException failed) {
            throw new IOException("connect failed: " + failed.getClass().getSimpleName());
        } finally {
            if (!connected) {
                synchronized (state) { closed = true; }
                closeSockets();
            }
        }
    }

    private InputStream handshake() throws IOException {
        URI target = base.resolve("api/remote.mux");
        boolean isTls = "https".equalsIgnoreCase(target.getScheme());
        String host = target.getHost();
        int port = target.getPort();
        if (port == -1) port = isTls ? 443 : 80;
        Socket plain = new Socket();
        // Published before connecting, so that close() can abort every step from here on.
        publish(plain, null);
        plain.setTcpNoDelay(true);
        plain.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        plain.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
        Socket connection = plain;
        if (isTls) {
            SSLSocketFactory factory = tls != null ? tls : (SSLSocketFactory) SSLSocketFactory.getDefault();
            String name = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
            SSLSocket ssl = (SSLSocket) factory.createSocket(plain, name, port, true);
            publish(plain, ssl);
            ssl.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            SSLParameters params = ssl.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            ssl.setSSLParameters(params);
            ssl.startHandshake();
            connection = ssl;
        }
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        String key = Base64.getEncoder().encodeToString(nonce);
        boolean defaultPort = port == (isTls ? 443 : 80);
        StringBuilder request = new StringBuilder();
        request.append("GET ").append(target.getRawPath()).append(" HTTP/1.1\r\n");
        request.append("Host: ").append(host).append(defaultPort ? "" : ":" + port).append("\r\n");
        request.append("User-Agent: ").append(DshHttp.USER_AGENT).append("\r\n");
        request.append("Upgrade: websocket\r\n");
        request.append("Connection: Upgrade\r\n");
        request.append("Sec-WebSocket-Key: ").append(key).append("\r\n");
        request.append("Sec-WebSocket-Version: 13\r\n");
        if (origin != null && !origin.isEmpty()) request.append("Origin: ").append(origin).append("\r\n");
        if (!cookieHeader.isEmpty()) request.append("Cookie: ").append(cookieHeader).append("\r\n");
        request.append("\r\n");
        OutputStream out = connection.getOutputStream();
        out.write(request.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();
        InputStream in = new BufferedInputStream(connection.getInputStream());
        checkAnswer(readHeaders(in), key);
        connection.setSoTimeout(READ_TIMEOUT_MS);
        synchronized (state) {
            if (closed) throw new IOException("closed");
            output = out;
        }
        return in;
    }

    /** Make the sockets visible to close(), or close them if it already ran. */
    private void publish(Socket plain, Socket ssl) throws IOException {
        synchronized (state) {
            raw = plain;
            secure = ssl;
            if (!closed) return;
        }
        closeSockets();
        throw new IOException("closed");
    }

    private static void checkAnswer(String head, String key) throws IOException {
        String[] lines = head.split("\r\n");
        String[] start = lines[0].split(" ", 3);
        int status;
        try {
            status = start.length > 1 && start[0].startsWith("HTTP/1.") ? Integer.parseInt(start[1]) : 0;
        } catch (NumberFormatException invalid) {
            status = 0;
        }
        String accept = "";
        String extension = "";
        String authenticate = "";
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) continue;
            String value = lines[i].substring(colon + 1).trim();
            switch (lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT)) {
                case "sec-websocket-accept": accept = value; break;
                case "sec-websocket-extensions": extension = value; break;
                case "www-authenticate": if (authenticate.isEmpty()) authenticate = value; break;
                default: break;
            }
        }
        if (status == 0) throw new IOException("not an HTTP answer");
        if (status != 101) throw new RefusedException(status, DshHttp.authScheme(authenticate));
        String expected;
        try {
            expected = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((key + GUID).getBytes(StandardCharsets.ISO_8859_1)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-1 unavailable");
        }
        if (!expected.equals(accept)) throw new IOException("bad websocket accept");
        if (!extension.isEmpty()) throw new IOException("unexpected websocket extension");
    }

    private static String readHeaders(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            if (bytes.size() >= MAX_HEADER_BYTES) throw new IOException("handshake answer too large");
            int b = need(in);
            bytes.write(b);
            if (b == '\r') matched = matched == 2 ? 3 : 1;
            else if (b == '\n' && (matched == 1 || matched == 3)) matched++;
            else matched = 0;
        }
        return new String(bytes.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    // ---------------------------------------------------------------- reading

    private void readLoop(InputStream in) {
        String reason = "eof";
        try {
            readMessages(in);
            reason = "close";
        } catch (ProtocolException broken) {
            reason = broken.getMessage();
            sendFrame(CLOSE, closePayload(broken.closeCode));
        } catch (EOFException ended) {
            reason = "eof";
        } catch (SocketTimeoutException silent) {
            reason = "timeout";
        } catch (IOException failed) {
            reason = "io";
        } finally {
            readerDone.countDown();
            finish(reason);
        }
    }

    /** Read until the server's close frame. */
    private void readMessages(InputStream in) throws IOException {
        ByteArrayOutputStream message = new ByteArrayOutputStream();
        boolean fragmented = false;
        while (true) {
            int first = need(in);
            int second = need(in);
            boolean fin = (first & 0x80) != 0;
            int opcode = first & 0x0F;
            if ((first & 0x70) != 0 || (second & 0x80) != 0) throw new ProtocolException(1002, "protocol");
            long length = second & 0x7F;
            if (opcode >= CLOSE) {
                if (!fin || length > 125 || opcode > PONG) throw new ProtocolException(1002, "protocol");
                byte[] payload = readExactly(in, (int) length);
                if (opcode == PING) sendFrame(PONG, payload);
                if (opcode != CLOSE) continue;
                boolean answer;
                synchronized (state) { answer = !closed; }
                // After close() this frame is the server's answer to ours.
                if (answer) sendFrame(CLOSE, payload.length >= 2 ? new byte[] {payload[0], payload[1]} : new byte[0]);
                return;
            }
            if (length == 126) length = readLength(in, 2);
            else if (length == 127) length = readLength(in, 8);
            // DSH sends JSON in text messages only.
            if (opcode > TEXT) throw new ProtocolException(opcode == 0x2 ? 1003 : 1002, "protocol");
            if ((opcode == CONTINUATION) != fragmented) throw new ProtocolException(1002, "protocol");
            if (length < 0 || length > MAX_MESSAGE_BYTES - message.size()) throw new ProtocolException(1009, "message-too-large");
            message.write(readExactly(in, (int) length));
            fragmented = !fin;
            if (!fin) continue;
            String text;
            try {
                text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(message.toByteArray())).toString();
            } catch (CharacterCodingException invalid) {
                throw new ProtocolException(1007, "protocol");
            }
            message.reset();
            queue(text);
        }
    }

    private static long readLength(InputStream in, int bytes) throws IOException {
        long length = 0;
        for (int i = 0; i < bytes; i++) length = (length << 8) | need(in);
        return length;
    }

    private static int need(InputStream in) throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException();
        return b;
    }

    private static byte[] readExactly(InputStream in, int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(data, offset, length - offset);
            if (n < 0) throw new EOFException();
            offset += n;
        }
        return data;
    }

    // ---------------------------------------------------------------- delivery

    private void queue(String text) throws ProtocolException {
        synchronized (state) {
            if (closed || endReason != null) return;
            if (inboxChars + text.length() > MAX_QUEUED_CHARS) throw new ProtocolException(1008, "overflow");
            inbox.add(text);
            inboxChars += text.length();
            state.notifyAll();
        }
    }

    /** End the connection. Messages that are already queued still reach the listener, unless close() was called. */
    private void finish(String reason) {
        synchronized (state) {
            if (endReason == null) endReason = closed ? "closed" : reason;
            output = null;
            state.notifyAll();
        }
        closeSockets();
    }

    private void deliverLoop() {
        while (true) {
            String text;
            String reason;
            synchronized (state) {
                while (!closed && inbox.isEmpty() && endReason == null) {
                    try {
                        state.wait();
                    } catch (InterruptedException ignored) {
                        // Nothing interrupts this private thread; the loop condition decides when it ends.
                    }
                }
                text = closed ? null : inbox.poll();
                if (text != null) inboxChars -= text.length();
                reason = closed ? "closed" : endReason;
            }
            if (text == null) {
                try {
                    listener.onClosed(reason);
                } catch (RuntimeException ignored) {
                    // The connection has already ended, so there is nothing left to stop.
                }
                return;
            }
            try {
                listener.onText(text);
            } catch (RuntimeException failed) {
                synchronized (state) { inbox.clear(); }
                finish("listener-failed");
            }
        }
    }

    // ---------------------------------------------------------------- writing

    /** Send one text frame (masked, as clients must). Blocks on the network; returns false when it was not sent. */
    boolean sendText(String text) {
        synchronized (state) { if (closed) return false; }
        return text != null && sendFrame(TEXT, text.getBytes(StandardCharsets.UTF_8));
    }

    private boolean sendFrame(int opcode, byte[] payload) {
        writeLock.lock();
        try {
            return writeFrame(opcode, payload);
        } finally {
            writeLock.unlock();
        }
    }

    /** Needs the write lock. The payload array stays unchanged. */
    private boolean writeFrame(int opcode, byte[] payload) {
        OutputStream out;
        synchronized (state) { out = output; }
        if (out == null) return false;
        int length = payload.length;
        int extended = length <= 125 ? 0 : length <= 65535 ? 2 : 8;
        byte[] frame = new byte[2 + extended + 4 + length];
        frame[0] = (byte) (0x80 | opcode);
        frame[1] = (byte) (0x80 | (extended == 0 ? length : extended == 2 ? 126 : 127));
        for (int i = 0; i < extended; i++) frame[2 + i] = (byte) ((long) length >>> (8 * (extended - 1 - i)));
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        int start = 2 + extended + 4;
        System.arraycopy(mask, 0, frame, start - 4, 4);
        for (int i = 0; i < length; i++) frame[start + i] = (byte) (payload[i] ^ mask[i & 3]);
        try {
            out.write(frame);
            out.flush();
            return true;
        } catch (IOException failed) {
            // Part of the frame may be on the wire, so nothing can follow it.
            closeSockets();
            return false;
        }
    }

    private static byte[] closePayload(int code) { return new byte[] {(byte) (code >>> 8), (byte) code}; }

    /**
     * Close for good. Returns without waiting for the network, so any thread may call it. A pending connect() throws;
     * an open connection gets a close frame from a helper thread. No message is delivered after this returns, except
     * one whose callback is already running.
     */
    void close() {
        boolean open;
        synchronized (state) {
            if (closed) return;
            closed = true;
            open = output != null;
            inbox.clear();
            state.notifyAll();
        }
        Thread helper = new Thread(open ? this::sayGoodbye : this::closeSockets, "dsh-ws-close");
        helper.setDaemon(true);
        helper.start();
    }

    private void sayGoodbye() {
        try {
            // A writer can be blocked on a peer that does not read. Closing the socket below ends that write.
            if (writeLock.tryLock(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS)) {
                boolean sent;
                try {
                    sent = writeFrame(CLOSE, closePayload(1000));
                } finally {
                    writeLock.unlock();
                }
                if (sent) readerDone.await(CLOSE_WAIT_MS, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException ignored) {
            // Nothing interrupts this private thread; closing now is the right end in any case.
        } finally {
            closeSockets();
        }
    }

    private void closeSockets() {
        Socket plain;
        Socket ssl;
        synchronized (state) {
            plain = raw;
            ssl = secure;
            output = null;
        }
        // The TCP socket goes first: closing the TLS socket can wait for a writer that is blocked.
        closeQuietly(plain);
        closeQuietly(ssl);
    }

    private static void closeQuietly(Socket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException ignored) {
            // The connection is unusable either way.
        }
    }
}
