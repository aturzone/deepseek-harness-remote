package ir.aturzone.openhub.bridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * One message between Blood and Java: a little-endian header of len u32, op u16, ver u16 and id u64,
 * then {@code len} bytes of payload.
 */
public final class Frame {
    public static final int HEADER = 16;
    public static final int MAX_PAYLOAD = 256 * 1024;
    public static final int VERSION = 1;

    public final int op;
    public final long id;
    public final byte[] payload;

    public Frame(int op, long id, byte[] payload) {
        if (op < 0 || op > 0xFFFF) throw new IllegalArgumentException("op");
        if (payload.length > MAX_PAYLOAD) throw new IllegalArgumentException("payload");
        this.op = op;
        this.id = id;
        this.payload = payload;
    }

    public byte[] encode() {
        return ByteBuffer.allocate(HEADER + payload.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(payload.length).putShort((short) op).putShort((short) VERSION).putLong(id)
                .put(payload).array();
    }

    /** Returns null when the size, the length field or the version is wrong. */
    public static Frame decode(byte[] bytes) {
        if (bytes == null || bytes.length < HEADER || bytes.length > HEADER + MAX_PAYLOAD) return null;
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int length = in.getInt();
        int op = Short.toUnsignedInt(in.getShort());
        int version = Short.toUnsignedInt(in.getShort());
        long id = in.getLong();
        if (length != in.remaining() || version != VERSION) return null;
        byte[] payload = new byte[length];
        in.get(payload);
        return new Frame(op, id, payload);
    }
}
