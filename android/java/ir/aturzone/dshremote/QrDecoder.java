package ir.aturzone.dshremote;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/**
 * Finds one code in the middle square of camera frames. Uses no Android classes so that it can be tested on
 * a plain JVM. Not thread-safe.
 */
final class QrDecoder {
    /** Every fourth frame also looks for the other formats, which takes longer. */
    private static final int OTHER_FORMATS_EVERY = 4;

    private final MultiFormatReader qr = reader(EnumSet.of(BarcodeFormat.QR_CODE), false);
    private final MultiFormatReader any = reader(EnumSet.of(BarcodeFormat.QR_CODE, BarcodeFormat.AZTEC,
            BarcodeFormat.DATA_MATRIX, BarcodeFormat.PDF_417, BarcodeFormat.CODE_128), true);
    private byte[] upright = new byte[0];
    private int frame;

    /**
     * @param luminance one byte for each pixel, row by row; bytes after width × height are ignored
     * @param rotation clockwise degrees that turn the frame upright: 0, 90, 180 or 270. Bar codes are read
     *     along the rows, so they need it; QR codes do not.
     * @return the text, or null when the frame shows no readable code
     */
    String decode(byte[] luminance, int width, int height, int rotation) {
        int side = Math.min(width, height);
        if (upright.length < side * side) upright = new byte[side * side];
        cropUpright(luminance, width, (width - side) / 2, (height - side) / 2, side, rotation, upright);
        LuminanceSource source = new PlanarYUVLuminanceSource(upright, side, side, 0, 0, side, side, false);
        frame++;
        String text = read(qr, source);
        // Light modules on a dark background occur on screens in dark mode.
        if (text == null && frame % 2 == 0) text = read(qr, source.invert());
        if (text == null && frame % OTHER_FORMATS_EVERY == 0) text = read(any, source);
        return text;
    }

    private static String read(MultiFormatReader reader, LuminanceSource source) {
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source))).getText();
        } catch (NotFoundException nothing) {
            return null;
        } finally {
            reader.reset();
        }
    }

    static void cropUpright(byte[] in, int stride, int left, int top, int side, int rotation, byte[] out) {
        for (int y = 0; y < side; y++) {
            int row = (top + y) * stride + left;
            for (int x = 0; x < side; x++) {
                int at;
                switch (rotation) {
                    case 90:
                        at = x * side + (side - 1 - y);
                        break;
                    case 180:
                        at = (side - 1 - y) * side + (side - 1 - x);
                        break;
                    case 270:
                        at = (side - 1 - x) * side + y;
                        break;
                    default:
                        at = y * side + x;
                }
                out[at] = in[row + x];
            }
        }
    }

    private static MultiFormatReader reader(EnumSet<BarcodeFormat> formats, boolean harder) {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        if (harder) hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        MultiFormatReader reader = new MultiFormatReader();
        reader.setHints(hints);
        return reader;
    }
}
