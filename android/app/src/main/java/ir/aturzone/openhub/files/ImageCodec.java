package ir.aturzone.openhub.files;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Payloads and limits of FILE_DECODE, equal to core/port/file.blood. It has no Android class, so host tests cover it. */
public final class ImageCodec {
    /** Bytes of one encoded picture. */
    public static final int MOST_BYTES = 8 * 1024 * 1024;
    /**
     * Pixels of a source picture. The decoder scales while it reads, but some forms of JPEG keep the whole picture in
     * memory meanwhile, and a few bytes can claim any size.
     */
    public static final long MOST_SOURCE = 40_000_000L;

    private static final int[] PNG = {0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int[] JPEG = {0xFF, 0xD8, 0xFF};
    private static final int[] GIF = {'G', 'I', 'F', '8'};
    private static final int[] RIFF = {'R', 'I', 'F', 'F'};
    private static final int[] WEBP = {'W', 'E', 'B', 'P'};

    /** What Blood asks for. */
    public static final class Ask {
        public final int size;
        public final int side;
        public final int pixels;

        private Ask(int size, int side, int pixels) {
            this.size = size;
            this.side = side;
            this.pixels = pixels;
        }
    }

    private ImageCodec() {}

    public static Ask ask(byte[] payload) {
        if (payload.length != 12) throw new IllegalArgumentException("size");
        ByteBuffer in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        Ask ask = new Ask(in.getInt(), in.getInt(), in.getInt());
        if (ask.size <= 0 || ask.size > MOST_BYTES || ask.side <= 0 || ask.pixels <= 0) {
            throw new IllegalArgumentException("limits");
        }
        return ask;
    }

    /** Only PNG, JPEG, WebP and GIF, by their first bytes: what a server calls a file is not trusted. */
    public static boolean known(byte[] bytes) {
        return starts(bytes, PNG, 0) || starts(bytes, JPEG, 0) || starts(bytes, GIF, 0)
                || (starts(bytes, RIFF, 0) && starts(bytes, WEBP, 8));
    }

    private static boolean starts(byte[] bytes, int[] with, int at) {
        if (bytes.length < at + with.length) return false;
        for (int i = 0; i < with.length; i++) {
            if ((bytes[at + i] & 0xFF) != with[i]) return false;
        }
        return true;
    }

    /** The largest size of the same shape within the limits, never larger than the picture. Null when it has too many pixels. */
    public static int[] fit(int width, int height, int side, int pixels) {
        if (width <= 0 || height <= 0 || (long) width * height > MOST_SOURCE) return null;
        double scale = Math.min(1.0, (double) side / Math.max(width, height));
        scale = Math.min(scale, Math.sqrt((double) pixels / ((double) width * height)));
        int w = Math.max(1, (int) (width * scale));
        int h = Math.max(1, (int) (height * scale));
        // A side of one pixel was rounded up, so the other one has to give way.
        if (w > pixels / h) {
            if (w > h) w = pixels / h; else h = pixels / w;
        }
        return new int[] {w, h};
    }

    /** Width and height as u32, then red, green, blue and alpha of every pixel. {@code argb} is not premultiplied. */
    public static byte[] decoded(int width, int height, int[] argb) {
        byte[] out = new byte[8 + argb.length * 4];
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).putInt(width).putInt(height);
        int at = 8;
        for (int color : argb) {
            out[at++] = (byte) (color >> 16);
            out[at++] = (byte) (color >> 8);
            out[at++] = (byte) color;
            out[at++] = (byte) (color >> 24);
        }
        return out;
    }
}
