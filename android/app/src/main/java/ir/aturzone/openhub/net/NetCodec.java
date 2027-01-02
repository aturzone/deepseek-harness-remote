package ir.aturzone.openhub.net;

import java.io.ByteArrayOutputStream;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Payloads of the NET ops, equal to core/port/net.blood (ARCHITECTURE §5.3). Nothing here is logged. */
public final class NetCodec {
    public static final int BYTES = 0;
    public static final int EVENTS = 1;
    /** Kinds of a socket message. They are the opcodes of RFC 6455. */
    public static final int TEXT = 1;
    public static final int BINARY = 2;
    public static final int CLOSE = 8;

    public static final class Header {
        public final String name;
        public final String value;

        public Header(String name, String value) {
            this.name = name;
            this.value = value;
        }
    }

    public static final class Request {
        /** BYTES or EVENTS: how the body of the answer is handed over. */
        public int answer;
        /** How long the other side may stay silent, in milliseconds. */
        public int silence;
        public String method;
        public String url;
        public final List<Header> headers = new ArrayList<>();
        public byte[] body;
        /** SHA-256 (lower-case hex) of the leaf certificate to require, or empty. */
        public String pin = "";
    }

    /** One server-sent event. */
    public static final class Event {
        public final String id;
        public final String name;
        public final String data;

        public Event(String id, String name, String data) {
            this.id = id;
            this.name = name;
            this.data = data;
        }
    }

    private static final int MAX_HEADERS = 64;
    private static final int MAX_SILENCE = 10 * 60 * 1000;

    private NetCodec() {}

    /** The payload of NET_HTTP and NET_SOCKET. */
    public static Request request(byte[] payload) {
        ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        try {
            Request request = new Request();
            request.answer = in.get();
            if (request.answer != BYTES && request.answer != EVENTS) throw new IllegalArgumentException("answer");
            request.silence = in.getInt();
            if (request.silence < 1 || request.silence > MAX_SILENCE) throw new IllegalArgumentException("silence");
            request.method = text(in);
            if (!request.method.matches("[A-Z]{1,16}")) throw new IllegalArgumentException("method");
            request.url = text(in);
            int count = in.getShort() & 0xffff;
            if (count > MAX_HEADERS) throw new IllegalArgumentException("headers");
            for (int i = 0; i < count; i++) request.headers.add(header(text(in), text(in)));
            request.body = bytes(in);
            request.pin = text(in);
            if (!request.pin.isEmpty() && !request.pin.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("pin");
            }
            if (in.hasRemaining()) throw new IllegalArgumentException("rest");
            return request;
        } catch (BufferUnderflowException e) {
            throw new IllegalArgumentException("short", e);
        }
    }

    /** The transport itself writes the headers that say where a request goes and where it ends. */
    private static Header header(String name, String value) {
        if (!name.matches("[A-Za-z0-9!#$%&'*+.^_`|~-]{1,128}")) throw new IllegalArgumentException("name");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < ' ' || c >= 0x7f) throw new IllegalArgumentException("value");
        }
        switch (name.toLowerCase(Locale.ROOT)) {
            case "host":
            case "connection":
            case "content-length":
            case "transfer-encoding":
            case "upgrade":
            case "expect":
            case "te":
            case "trailer":
                throw new IllegalArgumentException("reserved");
            default:
                return new Header(name, value);
        }
    }

    /** The payload of NET_HEAD. */
    public static byte[] head(int status, List<Header> headers) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        u16(out, status);
        u16(out, headers.size());
        for (Header header : headers) {
            text(out, header.name);
            text(out, header.value);
        }
        return out.toByteArray();
    }

    /** The payload of NET_EVENTS. */
    public static byte[] events(List<Event> events) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        u16(out, events.size());
        for (Event event : events) {
            text(out, event.id);
            text(out, event.name);
            text(out, event.data);
        }
        return out.toByteArray();
    }

    /** The payload of NET_TAKEN. */
    public static int taken(byte[] payload) {
        if (payload.length != 4) throw new IllegalArgumentException("size");
        return ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    private static byte[] bytes(ByteBuffer in) {
        int size = in.getInt();
        if (size < 0 || size > in.remaining()) throw new IllegalArgumentException("size");
        byte[] out = new byte[size];
        in.get(out);
        return out;
    }

    private static String text(ByteBuffer in) {
        return new String(bytes(in), StandardCharsets.UTF_8);
    }

    private static void u16(ByteArrayOutputStream out, int value) {
        out.write(value);
        out.write(value >> 8);
    }

    private static void text(ByteArrayOutputStream out, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        u16(out, bytes.length);
        u16(out, bytes.length >> 16);
        out.write(bytes, 0, bytes.length);
    }
}
