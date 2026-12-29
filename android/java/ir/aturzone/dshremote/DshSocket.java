package ir.aturzone.dshremote;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal RFC 6455 WebSocket client over TCP/TLS for the DSH stream mux (`api/remote.mux`).
 * No external dependencies; permessage-deflate is not offered, so frames stay plain UTF-8 JSON.
 * All network work runs on the caller's read thread; sendText is safe from other threads.
 */
final class DshSocket {
    interface Listener {
        void onOpen();

        void onText(String message);

        void onClosed(String reason);
    }

    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int MAX_FRAME_BYTES = 16 * 1024 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 45_000;

    private final URI base;
    private final String origin;
    private final String cookieHeader;
    private final Listener listener;
    private final Object writeLock = new Object();
    private volatile Socket socket;
    private volatile InputStream input;
    private volatile OutputStream output;
    private volatile boolean closed;
    private Thread reader;
    private final SecureRandom random = new SecureRandom();

    DshSocket(URI base, String origin, String cookieHeader, Listener listener) {
        this.base = base;
        this.origin = origin;
        this.cookieHeader = cookieHeader == null ? "" : cookieHeader;
        this.listener = listener;
    }

    /** Open the TCP/TLS connection, perform the HTTP upgrade, then start the read loop. */
    void connect() throws IOException {
        if (socket != null) throw new IOException("already connected");
        URI target = base.resolve("api/remote.mux");
        String scheme = target.getScheme() == null ? "http" : target.getScheme().toLowerCase(Locale.ROOT);
        boolean tls = "https".equals(scheme);
        String host = target.getHost();
        int port = target.getPort();
        if (port == -1) port = tls ? 443 : 80;
        Socket raw = new Socket();
        raw.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        raw.setSoTimeout(READ_TIMEOUT_MS);
        raw.setTcpNoDelay(true);
        Socket connection;
        if (tls) {
            SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                    .createSocket(raw, host, port, true);
            ssl.setSoTimeout(READ_TIMEOUT_MS);
            SSLParameters params = ssl.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            ssl.setSSLParameters(params);
            ssl.startHandshake();
            connection = ssl;
        } else {
            connection = raw;
        }
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        String key = Base64.getEncoder().encodeToString(nonce);
        String path = target.getRawPath();
        if (path == null || path.isEmpty()) path = "/";
        if (target.getRawQuery() != null) path += "?" + target.getRawQuery();
        String hostHeader = host + ((port == 80 && !tls) || (port == 443 && tls) ? "" : ":" + port);
        StringBuilder request = new StringBuilder();
        request.append("GET ").append(path).append(" HTTP/1.1\r\n");
        request.append("Host: ").append(hostHeader).append("\r\n");
        request.append("User-Agent: DSHRemote/0.0.4\r\n");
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
        String headers = readHeaders(in);
        String[] lines = headers.split("\r\n");
        if (lines.length == 0 || !lines[0].contains(" 101 ")) {
            connection.close();
            throw new IOException("upgrade refused: " + (lines.length == 0 ? "" : lines[0]));
        }
        String accept = null;
        String extension = null;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) continue;
            String name = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = lines[i].substring(colon + 1).trim();
            if (name.equals("sec-websocket-accept")) accept = value;
            else if (name.equals("sec-websocket-extensions")) extension = value;
        }
        String expected;
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            expected = Base64.getEncoder().encodeToString(sha1.digest((key + GUID).getBytes(StandardCharsets.ISO_8859_1)));
        } catch (Exception impossible) {
            connection.close();
            throw new IOException("SHA-1 unavailable");
        }
        if (!expected.equals(accept)) {
            connection.close();
            throw new IOException("bad websocket accept");
        }
        if (extension != null && !extension.isEmpty()) {
            connection.close();
            throw new IOException("unexpected websocket extension");
        }
        this.closed = false;
        this.socket = connection;
        this.input = in;
        this.output = out;
        listener.onOpen();
        reader = new Thread(this::readLoop, "dsh-ws");
        reader.setDaemon(true);
        reader.start();
    }

    private static String readHeaders(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int state = 0;
        while (bytes.size() < 32 * 1024) {
            int b = in.read();
            if (b < 0) throw new IOException("connection closed during handshake");
            bytes.write(b);
            if ((state == 0 && b == '\r') || (state == 2 && b == '\r')) state++;
            else if ((state == 1 || state == 3) && b == '\n') state++;
            else state = b == '\r' ? 1 : 0;
            if (state == 4) break;
        }
        return new String(bytes.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private void readLoop() {
        String reason = "closed";
        try {
            while (!closed) {
                int b0 = input.read();
                int b1 = input.read();
                if (b0 < 0 || b1 < 0) { reason = "eof"; break; }
                boolean fin = (b0 & 0x80) != 0;
                int opcode = b0 & 0x0F;
                boolean masked = (b1 & 0x80) != 0;
                long length = b1 & 0x7F;
                if (length == 126) {
                    length = ((long) input.read() << 8) | input.read();
                } else if (length == 127) {
                    length = 0;
                    for (int i = 0; i < 8; i++) length = (length << 8) | input.read();
                }
                if (length < 0 || length > MAX_FRAME_BYTES) { reason = "frame-too-large"; break; }
                byte[] mask = null;
                if (masked) {
                    mask = readExactly(4);
                }
                byte[] payload = readExactly((int) length);
                if (masked) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i & 3];
                if (opcode == 0x8) { // close
                    sendFrame(0x8, payload, true);
                    reason = "close";
                    break;
                } else if (opcode == 0x9) { // ping
                    sendFrame(0xA, payload, true);
                } else if (opcode == 0xA) { // pong
                    continue;
                } else if (opcode == 0x1 || opcode == 0x0) { // text / continuation
                    fragments.write(payload);
                    if (fragments.size() > MAX_FRAME_BYTES) { reason = "message-too-large"; break; }
                    if (fin) {
                        byte[] all = fragments.toByteArray();
                        fragments.reset();
                        listener.onText(new String(all, StandardCharsets.UTF_8));
                    }
                } else if (opcode == 0x2) {
                    // Binary frames are not part of the mux protocol.
                }
            }
        } catch (IOException failed) {
            reason = closed ? "closed" : "io";
        } finally {
            closeQuietly();
            listener.onClosed(reason);
        }
    }

    private final ByteArrayOutputStream fragments = new ByteArrayOutputStream();

    private byte[] readExactly(int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = input.read(data, offset, length - offset);
            if (n < 0) throw new IOException("eof");
            offset += n;
        }
        return data;
    }

    /** Send one text frame (masked, as clients must). */
    boolean sendText(String text) {
        if (text == null) return false;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return sendFrame(0x1, bytes, true);
    }

    private boolean sendFrame(int opcode, byte[] payload, boolean mask) {
        OutputStream out = output;
        if (out == null || closed) return false;
        synchronized (writeLock) {
            try {
                out.write(0x80 | (opcode & 0x0F));
                int length = payload.length;
                int maskBit = mask ? 0x80 : 0;
                if (length <= 125) {
                    out.write(maskBit | length);
                } else if (length <= 65535) {
                    out.write(maskBit | 126);
                    out.write((length >>> 8) & 0xFF);
                    out.write(length & 0xFF);
                } else {
                    out.write(maskBit | 127);
                    long l = length;
                    for (int i = 7; i >= 0; i--) out.write((int) ((l >>> (8 * i)) & 0xFF));
                }
                if (mask) {
                    byte[] key = new byte[4];
                    random.nextBytes(key);
                    out.write(key);
                    for (int i = 0; i < length; i++) payload[i] ^= key[i & 3];
                }
                out.write(payload);
                out.flush();
                return true;
            } catch (IOException failed) {
                return false;
            }
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        try { sendFrame(0x8, new byte[0], true); } catch (RuntimeException ignored) { }
        closeQuietly();
        try { if (reader != null && reader != Thread.currentThread()) reader.join(500); } catch (InterruptedException ignored) { }
    }

    private void closeQuietly() {
        closed = true;
        Socket s = socket;
        socket = null;
        output = null;
        if (s != null) try { s.close(); } catch (IOException ignored) { }
    }
}
