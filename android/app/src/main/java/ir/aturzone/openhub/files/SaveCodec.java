package ir.aturzone.openhub.files;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Payloads of FILE_SAVE, equal to core/port/file.blood. It has no Android class, so host tests cover it. */
public final class SaveCodec {
    /** Bytes of one file. */
    public static final int MOST_BYTES = 16 * 1024 * 1024;

    public final int size;
    public final String name;
    public final String type;

    private SaveCodec(int size, String name, String type) {
        this.size = size;
        this.name = name;
        this.type = type;
    }

    /** Size, then name and type with their sizes, u32 each. */
    public static SaveCodec ask(byte[] payload) {
        try {
            ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
            int size = in.getInt();
            if (size <= 0 || size > MOST_BYTES) throw new IllegalArgumentException("size");
            SaveCodec ask = new SaveCodec(size, text(in), text(in));
            if (in.hasRemaining()) throw new IllegalArgumentException("rest");
            return ask;
        } catch (java.nio.BufferUnderflowException e) {
            throw new IllegalArgumentException("short", e);
        }
    }

    private static String text(ByteBuffer in) {
        int size = in.getInt();
        if (size < 0 || size > in.remaining()) throw new IllegalArgumentException("text");
        byte[] bytes = new byte[size];
        in.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
