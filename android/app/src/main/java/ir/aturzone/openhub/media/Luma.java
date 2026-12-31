package ir.aturzone.openhub.media;

import java.nio.ByteBuffer;

/** Copies the brightness of a part of a camera picture into rows without gaps. It has no Android class. */
public final class Luma {
    private byte[] pixels = new byte[0];

    /**
     * The part as {@code width * height} bytes at the start of the array, which the next call uses again. Null when the
     * picture has fewer bytes than it says.
     */
    public byte[] copy(ByteBuffer from, int rowStride, int pixelStride, int left, int top, int width, int height) {
        if (left < 0 || top < 0 || width <= 0 || height <= 0 || pixelStride <= 0 || rowStride <= 0) return null;
        long last = (long) (top + height - 1) * rowStride + (long) (left + width - 1) * pixelStride;
        if (last >= from.limit()) return null;
        if (pixels.length < width * height) pixels = new byte[width * height];
        ByteBuffer in = from.duplicate();
        for (int y = 0; y < height; y++) {
            int at = (top + y) * rowStride + left * pixelStride;
            if (pixelStride == 1) {
                in.position(at);
                in.get(pixels, y * width, width);
            } else {
                for (int x = 0; x < width; x++) pixels[y * width + x] = in.get(at + x * pixelStride);
            }
        }
        return pixels;
    }

    /** Nothing of a picture stays in memory. */
    public void forget() {
        pixels = new byte[0];
    }
}
