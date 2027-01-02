package ir.aturzone.openhub.net;

import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import javax.net.ssl.SSLSocketFactory;

/** One client socket of RFC 6455 without extensions. Pings are answered here and never wake Blood. */
final class WebSocket {
    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final int PING = 9;
    private static final int PONG = 10;
    private static final int MAX_MESSAGE = 1024 * 1024;
    /** Messages that wait for a slow connection. */
    private static final int MAX_WAITING = 256;
    private static final byte[] END = new byte[0];

    private final Wire wire;
    private final Window window;
    private final Requests.Request request;
    private final SecureRandom random = new SecureRandom();
    private final LinkedBlockingQueue<byte[]> waiting = new LinkedBlockingQueue<>(MAX_WAITING);

    WebSocket(Wire wire, Window window, Requests.Request request) {
        this.wire = wire;
        this.window = window;
        this.request = request;
    }

    /** Blood's thread. The payload of NET_SEND. */
    void send(byte[] payload) {
        if (payload.length == 0 || payload.length > MAX_MESSAGE) throw new IllegalArgumentException("size");
        int kind = payload[0];
        if (kind != NetCodec.TEXT && kind != NetCodec.BINARY && kind != NetCodec.CLOSE) {
            throw new IllegalArgumentException("kind");
        }
        if (!waiting.offer(frame(kind, Arrays.copyOfRange(payload, 1, payload.length)))) {
            throw new IllegalArgumentException("full");
        }
    }

    /** Lets the writing thread end. */
    void stop() {
        waiting.clear();
        waiting.offer(END);
    }

    /** Returns when the socket was closed in order. */
    void run(NetCodec.Request what, Wire.Names names, SSLSocketFactory tls, ExecutorService threads)
            throws IOException {
        NetPolicy.Target target = NetPolicy.parse(what.url, "ws", "wss");
        if (!what.method.equals("GET") || what.body.length > 0) throw new IllegalArgumentException("method");
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        String key = Base64.getEncoder().encodeToString(nonce);
        wire.connect(target, what.silence, names, tls, what.pin);
        List<NetCodec.Header> own = new ArrayList<>();
        own.add(new NetCodec.Header("Connection", "Upgrade"));
        own.add(new NetCodec.Header("Upgrade", "websocket"));
        own.add(new NetCodec.Header("Sec-WebSocket-Version", "13"));
        own.add(new NetCodec.Header("Sec-WebSocket-Key", key));
        wire.send(target, what, own);
        wire.readHead();
        if (wire.status == 101 && (!wire.header("upgrade").equalsIgnoreCase("websocket")
                || !wire.header("sec-websocket-accept").equals(accept(key))
                || !wire.header("sec-websocket-extensions").isEmpty())) {
            throw new Wire.Broken();
        }
        request.progress(Ops.NET_HEAD, NetCodec.head(wire.status, wire.headers));
        // A refusal is an answer. Blood reads the status.
        if (wire.status != 101) return;
        threads.execute(this::write);
        read(wire.raw());
    }

    private void write() {
        try {
            for (byte[] next = waiting.take(); next != END; next = waiting.take()) wire.write(next);
        } catch (IOException e) {
            wire.close();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String accept(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return Base64.getEncoder().encodeToString(digest.digest((key + GUID).getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] frame(int kind, byte[] body) {
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        ByteBuffer out = ByteBuffer.allocate(14 + body.length);
        out.put((byte) (0x80 | kind));
        if (body.length < 126) {
            out.put((byte) (0x80 | body.length));
        } else if (body.length < 65536) {
            out.put((byte) (0x80 | 126)).putShort((short) body.length);
        } else {
            out.put((byte) (0x80 | 127)).putLong(body.length);
        }
        out.put(mask);
        for (int i = 0; i < body.length; i++) out.put((byte) (body[i] ^ mask[i & 3]));
        return Arrays.copyOf(out.array(), out.position());
    }

    private void read(InputStream in) throws IOException {
        int kind = 0;
        ByteArrayOutputStream whole = new ByteArrayOutputStream();
        while (true) {
            int first = one(in);
            int second = one(in);
            boolean last = (first & 0x80) != 0;
            int op = first & 0x0f;
            if ((first & 0x70) != 0 || (second & 0x80) != 0) throw new Wire.Broken();
            long size = second & 0x7f;
            if (size == 126) size = one(in) << 8 | one(in);
            else if (size == 127) {
                size = 0;
                for (int i = 0; i < 8; i++) size = size << 8 | one(in);
            }
            if (size < 0 || size > MAX_MESSAGE - 1 - whole.size()) throw new Wire.Broken();
            if (op >= 8 && (!last || size > 125)) throw new Wire.Broken();
            byte[] body = new byte[(int) size];
            for (int at = 0; at < body.length; ) {
                int got = in.read(body, at, body.length - at);
                if (got < 0) throw new EOFException();
                at += got;
            }
            if (op == PING) {
                if (!waiting.offer(frame(PONG, body))) throw new IOException("full");
            } else if (op == NetCodec.CLOSE) {
                deliver(NetCodec.CLOSE, body);
                wire.write(frame(NetCodec.CLOSE, body.length >= 2 ? Arrays.copyOf(body, 2) : new byte[0]));
                return;
            } else if (op <= NetCodec.BINARY) {
                if ((op == 0) == (kind == 0)) throw new Wire.Broken();
                if (op != 0) kind = op;
                whole.write(body);
                if (!last) continue;
                deliver(kind, whole.toByteArray());
                whole.reset();
                kind = 0;
            } else if (op != PONG) {
                throw new Wire.Broken();
            }
        }
    }

    private void deliver(int kind, byte[] body) throws IOException {
        if (kind == NetCodec.TEXT) {
            try {
                StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body));
            } catch (CharacterCodingException e) {
                throw new Wire.Broken();
            }
        }
        byte[] payload = new byte[1 + body.length];
        payload[0] = (byte) kind;
        System.arraycopy(body, 0, payload, 1, body.length);
        window.enter(payload.length);
        request.progress(Ops.NET_MESSAGE, payload);
    }

    private static int one(InputStream in) throws IOException {
        int value = in.read();
        if (value < 0) throw new EOFException();
        return value;
    }
}
