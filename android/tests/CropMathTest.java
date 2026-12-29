package ir.aturzone.dshremote;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Host-JVM tests for the arithmetic of server images: limits, sample size, the crop transform and EXIF. */
final class CropMathTest {
    private static int checks;

    public static void main(String[] arguments) {
        limits();
        sampleSizes();
        uprightCrop();
        turnedCrop();
        exifOrientation();
        exifRefusals();
        System.out.println(checks + " checks passed");
    }

    private static void limits() {
        equal(256, CropMath.OUTPUT);
        equal(512, CropMath.DRAFT);
        yes(CropMath.MAX_BYTES == 25L * 1024 * 1024);
        yes(CropMath.MAX_PIXELS == 40_000_000L);
        yes(CropMath.acceptable(1, 1));
        yes(CropMath.acceptable(4000, 3000));
        yes(CropMath.acceptable(8000, 5000));
        no(CropMath.acceptable(8000, 5001));
        no(CropMath.acceptable(0, 100));
        no(CropMath.acceptable(100, -1));
        // The product of two large sides does not overflow into an accepted size.
        no(CropMath.acceptable(65_536, 65_536));
        no(CropMath.acceptable(Integer.MAX_VALUE, Integer.MAX_VALUE));
        yes(CropMath.swapsAxes(5) && CropMath.swapsAxes(6) && CropMath.swapsAxes(7) && CropMath.swapsAxes(8));
        no(CropMath.swapsAxes(1) || CropMath.swapsAxes(2) || CropMath.swapsAxes(3) || CropMath.swapsAxes(4));
        no(CropMath.swapsAxes(0) || CropMath.swapsAxes(9));
    }

    /** The decoder shrinks by a power of two and leaves the shorter side at 512 pixels or more. */
    private static void sampleSizes() {
        // A 12-megapixel photo.
        equal(4, CropMath.sampleSize(4000, 3000));
        equal(4, CropMath.sampleSize(3000, 4000));
        equal(1, CropMath.sampleSize(1023, 4000));
        equal(2, CropMath.sampleSize(1024, 1024));
        equal(1, CropMath.sampleSize(512, 512));
        equal(1, CropMath.sampleSize(100, 80));
        equal(8, CropMath.sampleSize(7300, 5480));
        equal(8, CropMath.sampleSize(8000, 5000));
        for (int[] size : new int[][] {{4000, 3000}, {640, 480}, {5000, 8000}, {1024, 1024}, {2047, 9000}, {513, 513}}) {
            int sample = CropMath.sampleSize(size[0], size[1]);
            int shorter = Math.min(size[0], size[1]);
            yes(Integer.bitCount(sample) == 1);
            yes(shorter < CropMath.DRAFT ? sample == 1 : shorter / sample >= CropMath.DRAFT);
            // And no smaller than needed: one more halving would fall below 512.
            yes(shorter / (sample * 2) < CropMath.DRAFT);
        }
        // A picture far longer than high: fewer pixels count more than a sharp short side.
        equal(4, CropMath.sampleSize(20_000, 2000));
        equal(4, CropMath.sampleSize(1000, 39_000));
        for (int[] size : new int[][] {{20_000, 2000}, {1000, 39_000}, {40_000, 1000}, {6324, 6324}}) {
            int sample = CropMath.sampleSize(size[0], size[1]);
            yes((long) (size[0] / sample) * (size[1] / sample) <= CropMath.MAX_DECODED_PIXELS);
        }
        // What is drawn first: a draft to halve when there are pixels for it, else the result itself.
        equal(512, CropMath.firstPass(750));
        equal(512, CropMath.firstPass(512));
        equal(256, CropMath.firstPass(511));
        equal(256, CropMath.firstPass(40));
    }

    private static float[] map(float[] m, float x, float y) {
        return new float[] {m[0] * x + m[1] * y + m[2], m[3] * x + m[4] * y + m[5]};
    }

    private static void point(float[] matrix, float x, float y, float expectedX, float expectedY) {
        float[] at = map(matrix, x, y);
        close(expectedX, at[0], 1e-3);
        close(expectedY, at[1], 1e-3);
    }

    private static void uprightCrop() {
        // Landscape 1000 by 750: the square is columns 125 to 875.
        float[] wide = CropMath.squareTransform(1000, 750, 1, 512);
        point(wide, 125, 0, 0, 0);
        point(wide, 875, 0, 512, 0);
        point(wide, 125, 750, 0, 512);
        point(wide, 875, 750, 512, 512);
        point(wide, 500, 375, 256, 256);
        close(0, wide[6], 0);
        close(0, wide[7], 0);
        close(1, wide[8], 0);
        // Portrait 750 by 1000: rows 125 to 875.
        float[] tall = CropMath.squareTransform(750, 1000, 1, 256);
        point(tall, 0, 125, 0, 0);
        point(tall, 750, 875, 256, 256);
        // A square is only scaled, also up.
        float[] small = CropMath.squareTransform(100, 100, 1, 256);
        point(small, 0, 0, 0, 0);
        point(small, 100, 100, 256, 256);
        // An odd difference is split evenly, to half a pixel.
        float[] odd = CropMath.squareTransform(11, 10, 1, 10);
        point(odd, 0.5f, 0, 0, 0);
        point(odd, 10.5f, 10, 10, 10);
        // An unknown orientation counts as upright.
        for (int unknown : new int[] {0, 9, -3, 77}) {
            float[] same = CropMath.squareTransform(1000, 750, unknown, 512);
            for (int i = 0; i < 9; i++) close(wide[i], same[i], 0);
        }
    }

    /**
     * EXIF defines an orientation by where the first row and the first column of the stored picture belong
     * when it is seen upright. A stored picture of 4 by 2 pixels is turned by hand here and compared with
     * the transform.
     */
    private static void turnedCrop() {
        int w = 4;
        int h = 2;
        // Per orientation: where the stored corner (0, 0), then (w, 0), then (0, h) lies in the upright picture.
        float[][] corners = {
            null,
            {0, 0, w, 0, 0, h}, // 1: row 0 at the top, column 0 at the left
            {w, 0, 0, 0, w, h}, // 2: top, right
            {w, h, 0, h, w, 0}, // 3: bottom, right
            {0, h, w, h, 0, 0}, // 4: bottom, left
            {0, 0, 0, w, h, 0}, // 5: left, top
            {h, 0, h, w, 0, 0}, // 6: right, top
            {h, w, h, 0, 0, w}, // 7: right, bottom
            {0, w, 0, 0, h, w}, // 8: left, bottom
        };
        for (int orientation = 1; orientation <= 8; orientation++) {
            boolean turned = orientation >= 5;
            float uprightWidth = turned ? h : w;
            float uprightHeight = turned ? w : h;
            float side = Math.min(uprightWidth, uprightHeight);
            float left = (uprightWidth - side) / 2;
            float top = (uprightHeight - side) / 2;
            float scale = 256 / side;
            float[] matrix = CropMath.squareTransform(w, h, orientation, 256);
            float[] expected = corners[orientation];
            point(matrix, 0, 0, (expected[0] - left) * scale, (expected[1] - top) * scale);
            point(matrix, w, 0, (expected[2] - left) * scale, (expected[3] - top) * scale);
            point(matrix, 0, h, (expected[4] - left) * scale, (expected[5] - top) * scale);
            // The middle of the picture is the middle of the square, whichever way it is turned.
            point(matrix, w / 2f, h / 2f, 128, 128);
            // Turning and mirroring keep lengths: the matrix scales by the same factor in both directions.
            close(scale * scale, Math.abs(matrix[0] * matrix[4] - matrix[1] * matrix[3]), 1e-2);
            // A mirrored orientation flips the picture over, a turned one does not.
            boolean mirrored = orientation == 2 || orientation == 4 || orientation == 5 || orientation == 7;
            yes(matrix[0] * matrix[4] - matrix[1] * matrix[3] < 0 == mirrored);
        }
        // A phone photo taken upright: stored 4000 by 3000 with orientation 6, seen as 3000 by 4000. After
        // the decoder halves it twice it is 1000 by 750, and the square is the middle of its long side.
        float[] photo = CropMath.squareTransform(1000, 750, 6, 512);
        point(photo, 125, 750, 0, 0);
        point(photo, 125, 0, 512, 0);
        point(photo, 875, 750, 0, 512);
        point(photo, 875, 0, 512, 512);
    }

    // EXIF

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) out[i] = (byte) values[i];
        return out;
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }

    private static byte[] number(int value, int size, boolean little) {
        byte[] out = new byte[size];
        for (int i = 0; i < size; i++) {
            int shift = 8 * (little ? i : size - 1 - i);
            out[i] = (byte) (value >>> shift);
        }
        return out;
    }

    private static byte[] entry(int tag, int type, int count, int value, boolean little) {
        // A SHORT value sits in the first two bytes of the four value bytes.
        return join(number(tag, 2, little), number(type, 2, little), number(count, 4, little),
                number(value, 2, little), number(0, 2, little));
    }

    /** A TIFF block whose first directory holds the entries, at the usual offset 8. */
    private static byte[] tiff(boolean little, byte[]... entries) {
        byte[] order = little ? bytes('I', 'I') : bytes('M', 'M');
        return join(order, number(42, 2, little), number(8, 4, little), number(entries.length, 2, little),
                join(entries), number(0, 4, little));
    }

    private static byte[] segment(int marker, byte[] body) {
        return join(bytes(0xFF, marker), number(body.length + 2, 2, false), body);
    }

    private static byte[] exif(byte[] tiff) {
        return segment(0xE1, join("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), tiff));
    }

    private static final byte[] SOI = bytes(0xFF, 0xD8);
    private static final byte[] JFIF = segment(0xE0, bytes('J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1, 0, 1, 0, 0));
    private static final byte[] SCAN = join(bytes(0xFF, 0xDA, 0, 8, 1, 1, 0, 0, 0x3F, 0), bytes(0x12, 0x34, 0xFF, 0xD9));

    private static byte[] jpeg(boolean little, int orientation) {
        byte[] make = entry(0x010F, 2, 4, 0x4141, little);
        byte[] turned = entry(0x0112, 3, 1, orientation, little);
        return join(SOI, exif(tiff(little, make, turned)), SCAN);
    }

    private static int read(byte[] file) {
        return CropMath.exifOrientation(file, file.length);
    }

    private static void exifOrientation() {
        for (int orientation = 1; orientation <= 8; orientation++) {
            equal(orientation, read(jpeg(true, orientation)));
            equal(orientation, read(jpeg(false, orientation)));
        }
        byte[] turned = tiff(false, entry(0x0112, 3, 1, 6, false));
        // After a JFIF segment, as most cameras and editors write it.
        equal(6, read(join(SOI, JFIF, exif(turned), SCAN)));
        // After an XMP segment, which uses the same marker.
        byte[] xmp = segment(0xE1, "http://ns.adobe.com/xap/1.0/\0<x/>".getBytes(StandardCharsets.ISO_8859_1));
        equal(6, read(join(SOI, xmp, exif(turned), SCAN)));
        // After a comment of the largest size and fill bytes before the marker.
        equal(6, read(join(SOI, segment(0xFE, new byte[65_533]), bytes(0xFF, 0xFF, 0xFF), exif(turned), SCAN)));
        // Two segments of the largest size before it still leave it inside the part of a file that is read.
        byte[] late = join(SOI, segment(0xFE, new byte[65_533]), segment(0xE0, new byte[65_533]), exif(turned),
                new byte[1000]);
        yes(late.length > CropMath.EXIF_HEAD_BYTES);
        equal(6, CropMath.exifOrientation(late, CropMath.EXIF_HEAD_BYTES));
        // The directory need not start right after the header.
        byte[] far = join(bytes('I', 'I', 42, 0, 12, 0, 0, 0, 9, 9, 9, 9, 1, 0), entry(0x0112, 3, 1, 8, true));
        equal(8, read(join(SOI, exif(far), SCAN)));
        // Only the bytes that are said to be valid count.
        byte[] padded = join(jpeg(true, 3), new byte[500]);
        equal(3, CropMath.exifOrientation(padded, padded.length - 500));
        equal(3, CropMath.exifOrientation(padded, padded.length + 9000));
        // The file goes on after the bytes at hand: the segment is read as far as they reach.
        byte[] cut = join(SOI, exif(join(turned, new byte[4000])));
        equal(6, CropMath.exifOrientation(cut, 60));
    }

    /** Whatever is wrong with the file, the answer is upright and nothing is read outside the array. */
    private static void exifRefusals() {
        equal(1, CropMath.exifOrientation(null, 10));
        equal(1, read(new byte[0]));
        equal(1, read(SOI));
        equal(1, read(bytes(0x89, 'P', 'N', 'G', 13, 10, 26, 10)));
        equal(1, read(join(SOI, JFIF, SCAN)));
        // Metadata after the picture data began is not looked for.
        equal(1, read(join(SOI, SCAN, exif(tiff(true, entry(0x0112, 3, 1, 6, true))))));
        // Values outside 1 to 8, another type, another count.
        equal(1, read(jpeg(true, 0)));
        equal(1, read(jpeg(false, 9)));
        equal(1, read(jpeg(true, 0x0106)));
        equal(1, read(join(SOI, exif(tiff(true, entry(0x0112, 4, 1, 6, true))), SCAN)));
        equal(1, read(join(SOI, exif(tiff(true, entry(0x0112, 3, 2, 6, true))), SCAN)));
        // No orientation among the entries.
        equal(1, read(join(SOI, exif(tiff(true, entry(0x010F, 2, 4, 6, true))), SCAN)));
        equal(1, read(join(SOI, exif(tiff(true)), SCAN)));
        // A wrong byte order mark, a wrong magic number, a directory offset inside the header or outside the block.
        equal(1, read(join(SOI, exif(join(bytes('X', 'X', 42, 0, 8, 0, 0, 0, 1, 0), entry(0x0112, 3, 1, 6, true))))));
        equal(1, read(join(SOI, exif(join(bytes('I', 'I', 43, 0, 8, 0, 0, 0, 1, 0), entry(0x0112, 3, 1, 6, true))))));
        equal(1, read(join(SOI, exif(join(bytes('I', 'I', 42, 0, 4, 0, 0, 0, 1, 0), entry(0x0112, 3, 1, 6, true))))));
        equal(1, read(join(SOI, exif(bytes('I', 'I', 42, 0, 0xF0, 0xFF, 0xFF, 0x7F, 1, 0)))));
        equal(1, read(join(SOI, exif(bytes('M', 'M', 0, 42, 0xFF, 0xFF, 0xFF, 0xFF, 0, 1)))));
        // A directory that claims more entries than there are bytes.
        equal(1, read(join(SOI, exif(bytes('I', 'I', 42, 0, 8, 0, 0, 0, 0xFF, 0xFF, 1, 2, 3)))));
        // A segment length below its own two bytes, and a byte that is not a marker.
        equal(1, read(join(SOI, bytes(0xFF, 0xE1, 0, 1), exif(tiff(true, entry(0x0112, 3, 1, 6, true))))));
        equal(1, read(join(SOI, bytes(0x00, 0x11), exif(tiff(true, entry(0x0112, 3, 1, 6, true))))));
        // Every cut of a valid file, and every single wrong byte in it, is read without an exception.
        byte[] whole = join(SOI, JFIF, exif(tiff(false, entry(0x010F, 2, 4, 0x4141, false), entry(0x0112, 3, 1, 5, false))),
                SCAN);
        equal(5, read(whole));
        for (int length = 0; length <= whole.length; length++) {
            int value = CropMath.exifOrientation(whole, length);
            yes(value == 1 || value == 5);
        }
        for (int at = 0; at < whole.length; at++) {
            for (int wrong : new int[] {0x00, 0x7F, 0xFF}) {
                byte[] damaged = whole.clone();
                damaged[at] = (byte) wrong;
                int value = read(damaged);
                yes(value >= 1 && value <= 8);
            }
        }
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("expected true");
    }

    private static void no(boolean condition) {
        checks++;
        if (condition) throw new AssertionError("expected false");
    }

    private static void equal(int expected, int actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }

    private static void close(double expected, double actual, double tolerance) {
        checks++;
        if (!(Math.abs(expected - actual) <= tolerance)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }
}
