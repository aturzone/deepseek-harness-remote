package ir.aturzone.openhub.media;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Payloads of the CAMERA ops, equal to core/port/camera.blood. It has no Android class, so host tests cover it. */
public final class ScanCodec {
    /** The user is being asked for the camera. */
    public static final int ASKING = 0;
    /** The picture is on the screen, from a camera without a light. */
    public static final int LIVE = 1;
    /** The same, and the camera has a light. */
    public static final int LIVE_WITH_LIGHT = 2;

    /** The largest text that goes to Blood, in bytes. */
    public static final int MOST_TEXT = 4096;
    /** No screen is wider or higher, in sixteenths of a dp. */
    private static final int MOST_SIDE = 1 << 18;

    private ScanCodec() {}

    public static boolean flag(byte[] payload) {
        if (payload.length != 1 || payload[0] < 0 || payload[0] > 1) throw new IllegalArgumentException("flag");
        return payload[0] == 1;
    }

    /** Left, top, width, height and corner in sixteenths of a dp. Without width or height there is no place. */
    public static int[] place(byte[] payload) {
        if (payload.length != 20) throw new IllegalArgumentException("place");
        ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        int[] out = new int[5];
        for (int i = 0; i < out.length; i++) {
            out[i] = in.getInt();
            if (out[i] < 0 || out[i] > MOST_SIDE) throw new IllegalArgumentException("place");
        }
        return out;
    }

    public static byte[] state(int state) {
        return new byte[] {(byte) state};
    }

    /** Empty for a code without text, and for one that is too long to be of use. */
    public static byte[] text(String text) {
        // A character has at least one byte, so a text that is far too long is never copied.
        if (text.length() > MOST_TEXT) return new byte[0];
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return bytes.length > MOST_TEXT ? new byte[0] : bytes;
    }
}
