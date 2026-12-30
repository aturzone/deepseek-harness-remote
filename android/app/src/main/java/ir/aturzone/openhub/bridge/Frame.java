package ir.aturzone.openhub.bridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * One frame on the wire (ARCHITECTURE §5): a little-endian header of len u32, op u16, ver u16 and
 * id u64, then {@code len} bytes of payload. The low 15 bits of ver are the payload version; the high
 * bit says that another frame of the same body follows.
 */
public final class Frame {
    public static final int HEADER = 16;
    public static final int MAX_PAYLOAD = 256 * 1024;
    public static final int VERSION = 1;
    public static final int MORE = 0x8000;

    public final int op;
    public final long id;
    public final boolean more;
    public final byte[] payload;

    Frame(int op, long id, boolean more, byte[] payload) {
        if (op < 1 || op > 0xFFFF) throw new IllegalArgumentException("op");
        if (payload.length > MAX_PAYLOAD) throw new IllegalArgumentException("payload");
        if (more && (id == 0 || payload.length != MAX_PAYLOAD)) throw new IllegalArgumentException("more");
        this.op = op;
        this.id = id;
        this.more = more;
        this.payload = payload;
    }

    public byte[] encode() {
        int version = more ? VERSION | MORE : VERSION;
        return ByteBuffer.allocate(HEADER + payload.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(payload.length).putShort((short) op).putShort((short) version).putLong(id)
                .put(payload).array();
    }

    /** Returns null for any frame that breaks a rule of ARCHITECTURE §5. */
    public static Frame decode(byte[] bytes) {
        if (bytes == null || bytes.length < HEADER || bytes.length > HEADER + MAX_PAYLOAD) return null;
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int length = in.getInt();
        int op = Short.toUnsignedInt(in.getShort());
        int version = Short.toUnsignedInt(in.getShort());
        long id = in.getLong();
        boolean more = (version & MORE) != 0;
        if (length != in.remaining() || op == 0 || (version & ~MORE) != VERSION) return null;
        if (more && (id == 0 || length != MAX_PAYLOAD)) return null;
        byte[] payload = new byte[length];
        in.get(payload);
        return new Frame(op, id, more, payload);
    }
}
