package ir.aturzone.openhub.files;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Payloads of FILE_PICK, equal to core/port/file.blood. It has no Android class, so host tests cover it. */
public final class PickCodec {
    private PickCodec() {}

    /** The most bytes that Blood takes. */
    public static int most(byte[] payload) {
        if (payload.length != 4) throw new IllegalArgumentException("size");
        int most = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (most < 0) throw new IllegalArgumentException("size");
        return most;
    }

    /** Name and type with their sizes as u32, then the bytes. */
    public static byte[] picked(String name, String type, byte[] bytes) {
        byte[] first = name.getBytes(StandardCharsets.UTF_8);
        byte[] second = type.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(8 + first.length + second.length + bytes.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(first.length).put(first).putInt(second.length).put(second).put(bytes).array();
    }

    /** Null when there are more than {@code most} bytes. The size that a provider tells is not trusted. */
    public static byte[] read(InputStream in, int most) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[16384];
        for (int n = in.read(part); n >= 0; n = in.read(part)) {
            if (n > most - out.size()) return null;
            out.write(part, 0, n);
        }
        return out.toByteArray();
    }
}
