package ir.aturzone.dshremote;

/**
 * The arithmetic that turns a picked picture into the 256 by 256 image of a server: limits, the sample size of
 * the decoder, the orientation that a camera wrote into a JPEG file, and the one transform that turns,
 * crops and scales. {@link ServerImages} applies it to bitmaps.
 *
 * <p>Uses no Android class, so android/tests/CropMathTest.java checks it on a plain JVM.
 */
final class CropMath {
    /** Side of the stored image in pixels. */
    static final int OUTPUT = 256;
    /** Side of the image that is drawn first and then halved, which blends four pixels into one. */
    static final int DRAFT = 2 * OUTPUT;
    /** A picked file larger than this is refused before it is decoded. */
    static final long MAX_BYTES = 25L * 1024 * 1024;
    /** A picture with more pixels than this is refused. */
    static final long MAX_PIXELS = 40_000_000L;
    /**
     * The decoder never holds more pixels than this, 32 MB as ARGB. Only a picture much longer than high
     * reaches it; it then loses detail instead of memory.
     */
    static final long MAX_DECODED_PIXELS = 8_000_000L;
    /** How much of the start of a file {@link #exifOrientation} needs: two segments of the largest size. */
    static final int EXIF_HEAD_BYTES = 2 * 65_536 + 64;

    /** The picture is stored upright. Also the answer for a file without a readable orientation. */
    static final int UPRIGHT = 1;

    private static final int TAG_ORIENTATION = 0x0112;
    private static final int TYPE_SHORT = 3;

    private CropMath() {}

    /** Whether a picture of this size may be decoded at all. */
    static boolean acceptable(int width, int height) {
        return width > 0 && height > 0 && (long) width * height <= MAX_PIXELS;
    }

    /**
     * The largest power of two by which the decoder may shrink the picture and still leave its shorter side
     * at {@link #DRAFT} pixels or more; larger still when the result would pass {@link #MAX_DECODED_PIXELS}.
     */
    static int sampleSize(int width, int height) {
        int sample = 1;
        while (sample < 1024 && Math.min(width, height) / (sample * 2) >= DRAFT) sample *= 2;
        while (sample < 1024 && ((long) width / sample) * ((long) height / sample) > MAX_DECODED_PIXELS) sample *= 2;
        return sample;
    }

    /** Side of the image to draw first for a square of {@code side} source pixels: a draft to halve, or the result. */
    static int firstPass(float side) {
        return side >= DRAFT ? DRAFT : OUTPUT;
    }

    /** Whether the orientation turns the picture by a quarter, so that its width and height change places. */
    static boolean swapsAxes(int orientation) {
        return orientation >= 5 && orientation <= 8;
    }

    /**
     * The transform from the pixels of a decoded picture to an upright square of {@code out} pixels that shows
     * the largest centered square of the picture. One draw with it turns, mirrors, crops and scales.
     *
     * @param orientation EXIF orientation, 1 to 8; any other value counts as upright
     * @return nine values in the row order of android.graphics.Matrix.setValues
     */
    static float[] squareTransform(int width, int height, int orientation, int out) {
        // Upright x and y, each as a * x + b * y + c of the stored pixel (x, y).
        float[] ux;
        float[] uy;
        float w = width;
        float h = height;
        switch (orientation) {
            case 2: // mirrored left to right
                ux = row(-1, 0, w);
                uy = row(0, 1, 0);
                break;
            case 3: // upside down
                ux = row(-1, 0, w);
                uy = row(0, -1, h);
                break;
            case 4: // mirrored top to bottom
                ux = row(1, 0, 0);
                uy = row(0, -1, h);
                break;
            case 5: // mirrored along the diagonal from the top left
                ux = row(0, 1, 0);
                uy = row(1, 0, 0);
                break;
            case 6: // needs a quarter turn clockwise
                ux = row(0, -1, h);
                uy = row(1, 0, 0);
                break;
            case 7: // mirrored along the diagonal from the top right
                ux = row(0, -1, h);
                uy = row(-1, 0, w);
                break;
            case 8: // needs a quarter turn counterclockwise
                ux = row(0, 1, 0);
                uy = row(-1, 0, w);
                break;
            default:
                ux = row(1, 0, 0);
                uy = row(0, 1, 0);
        }
        float uprightWidth = swapsAxes(orientation) ? h : w;
        float uprightHeight = swapsAxes(orientation) ? w : h;
        float side = Math.min(uprightWidth, uprightHeight);
        float left = (uprightWidth - side) / 2f;
        float top = (uprightHeight - side) / 2f;
        float scale = out / side;
        return new float[] {
            ux[0] * scale, ux[1] * scale, (ux[2] - left) * scale,
            uy[0] * scale, uy[1] * scale, (uy[2] - top) * scale,
            0f, 0f, 1f
        };
    }

    private static float[] row(float a, float b, float c) {
        return new float[] {a, b, c};
    }

    /**
     * The EXIF orientation of a JPEG file, 1 to 8, read from its first bytes. Every other file, and a file
     * whose metadata is cut off or malformed, is {@link #UPRIGHT}: the decoders of the other formats that
     * cameras write turn the picture themselves.
     *
     * @param head the start of the file
     * @param length how many bytes of {@code head} are valid
     */
    static int exifOrientation(byte[] head, int length) {
        if (head == null) return UPRIGHT;
        int end = Math.min(length, head.length);
        if (end < 4 || u8(head, 0) != 0xFF || u8(head, 1) != 0xD8) return UPRIGHT;
        int at = 2;
        while (at + 4 <= end) {
            if (u8(head, at) != 0xFF) return UPRIGHT;
            int marker = u8(head, at + 1);
            // Fill bytes may precede a marker.
            if (marker == 0xFF) {
                at++;
                continue;
            }
            // Markers without a length. After start of scan (DA) or the end (D9) no metadata follows.
            if (marker == 0xDA || marker == 0xD9) return UPRIGHT;
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                at += 2;
                continue;
            }
            int size = u16(head, at + 2, false);
            if (size < 2) return UPRIGHT;
            int body = at + 4;
            int next = at + 2 + size;
            // A segment that runs past the bytes at hand is read as far as they go.
            int limit = Math.min(next, end);
            if (marker == 0xE1 && isExif(head, body, limit)) return tiffOrientation(head, body + 6, limit);
            at = next;
        }
        return UPRIGHT;
    }

    /** An APP1 segment can also hold XMP; EXIF begins with "Exif" and two zero bytes. */
    private static boolean isExif(byte[] data, int from, int end) {
        return from + 6 <= end && u8(data, from) == 'E' && u8(data, from + 1) == 'x' && u8(data, from + 2) == 'i'
                && u8(data, from + 3) == 'f' && u8(data, from + 4) == 0 && u8(data, from + 5) == 0;
    }

    /** Read the orientation from the first directory of the TIFF block in {@code data[tiff..end)}. */
    private static int tiffOrientation(byte[] data, int tiff, int end) {
        if (tiff + 8 > end) return UPRIGHT;
        boolean little;
        if (u8(data, tiff) == 'I' && u8(data, tiff + 1) == 'I') little = true;
        else if (u8(data, tiff) == 'M' && u8(data, tiff + 1) == 'M') little = false;
        else return UPRIGHT;
        if (u16(data, tiff + 2, little) != 42) return UPRIGHT;
        long offset = u32(data, tiff + 4, little);
        if (offset < 8 || offset > end - tiff - 2) return UPRIGHT;
        int directory = tiff + (int) offset;
        int entries = u16(data, directory, little);
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + 12 * i;
            if (entry + 12 > end) return UPRIGHT;
            if (u16(data, entry, little) != TAG_ORIENTATION) continue;
            if (u16(data, entry + 2, little) != TYPE_SHORT || u32(data, entry + 4, little) != 1) return UPRIGHT;
            int value = u16(data, entry + 8, little);
            return value >= 1 && value <= 8 ? value : UPRIGHT;
        }
        return UPRIGHT;
    }

    private static int u8(byte[] data, int at) {
        return data[at] & 0xFF;
    }

    private static int u16(byte[] data, int at, boolean little) {
        return little ? u8(data, at) | u8(data, at + 1) << 8 : u8(data, at) << 8 | u8(data, at + 1);
    }

    private static long u32(byte[] data, int at, boolean little) {
        long low = u16(data, little ? at : at + 2, little);
        long high = u16(data, little ? at + 2 : at, little);
        return high << 16 | low;
    }
}
