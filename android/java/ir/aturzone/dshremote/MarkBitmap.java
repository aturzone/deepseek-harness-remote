package ir.aturzone.dshremote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;
import java.nio.charset.StandardCharsets;

/**
 * Deterministic server marks and cached server images for the Android widgets. The dot pattern is the
 * same algorithm as {@code mark_dots} in core/art.blood; the pure pattern methods run on a plain JVM.
 */
final class MarkBitmap {
    static final int SIDE = 5;
    static final int MAX_SIZE = 96;
    static final int MIN_SIZE = 16;

    private static final int COLOR_LABEL_DIM = 0xFF43454A;
    private static final int COLOR_LABEL_3 = 0xFFADB2B8;
    private static final int COLOR_LABEL_1 = 0xFFF9FAFB;
    private static final long MAX_IMAGE_BYTES = 512L * 1024L;
    private static final int MAX_SOURCE_SIDE = 4096;
    private static final long MAX_SOURCE_PIXELS = 12_000_000L;
    private static final String IMAGE_DIR = "server-images";

    private MarkBitmap() {}

    /** The 5 by 5 mark of {@code address}: unlit (0), soft (1) or bright (2), row by row. */
    static byte[] dots(String address) {
        String text = address == null ? "" : address;
        long bits = fingerprint(text);
        for (int attempt = 0; attempt < 16; attempt++) {
            int lit = 0;
            for (int cell = 0; cell < 15; cell++) {
                if (level(bits, cell) > 0) lit++;
            }
            if (lit >= 5 && lit <= 10) break;
            bits = scramble((bits + 0x9E3779B9L) & 0xFFFFFFFFL);
        }
        byte[] out = new byte[SIDE * SIDE];
        for (int row = 0; row < SIDE; row++) {
            for (int col = 0; col < SIDE; col++) {
                int source = col < 3 ? col : SIDE - 1 - col;
                out[row * SIDE + col] = (byte) level(bits, row * 3 + source);
            }
        }
        return out;
    }

    /** The mark of {@code address} as 25 digits, so that a file can keep the mark without the address. */
    static String code(String address) {
        byte[] dots = dots(address);
        StringBuilder out = new StringBuilder(dots.length);
        for (byte dot : dots) out.append((char) ('0' + dot));
        return out.toString();
    }

    /** The dots of a {@link #code}, or null when {@code code} is not one. */
    static byte[] decode(String code) {
        if (code == null || code.length() != SIDE * SIDE) return null;
        byte[] out = new byte[SIDE * SIDE];
        for (int i = 0; i < out.length; i++) {
            char digit = code.charAt(i);
            if (digit < '0' || digit > '2') return null;
            out[i] = (byte) (digit - '0');
        }
        return out;
    }

    /** Clamp a bitmap edge to the widget memory budget (16 to 96 pixels). */
    static int clampSize(int size) {
        if (size < MIN_SIZE) return MIN_SIZE;
        if (size > MAX_SIZE) return MAX_SIZE;
        return size;
    }

    /** ARGB pixels of the mark, transparent outside the dots. Deterministic for a dot pattern and size. */
    static int[] render(byte[] dots, int size) {
        int n = clampSize(size);
        int[] pixels = new int[n * n];
        double cell = n / (double) SIDE;
        int count = Math.min(dots.length, SIDE * SIDE);
        for (int i = 0; i < count; i++) {
            int level = dots[i];
            if (level < 0) level = 0;
            if (level > 2) level = 2;
            double radius = radius(level) * cell;
            int color = level == 2 ? COLOR_LABEL_1 : level == 1 ? COLOR_LABEL_3 : COLOR_LABEL_DIM;
            int red = (color >> 16) & 0xFF;
            int green = (color >> 8) & 0xFF;
            int blue = color & 0xFF;
            double cx = ((i % SIDE) + 0.5) * cell;
            double cy = ((i / SIDE) + 0.5) * cell;
            double r2 = radius * radius;
            int x0 = Math.max(0, (int) Math.floor(cx - radius - 1.0));
            int x1 = Math.min(n - 1, (int) Math.ceil(cx + radius + 1.0));
            int y0 = Math.max(0, (int) Math.floor(cy - radius - 1.0));
            int y1 = Math.min(n - 1, (int) Math.ceil(cy + radius + 1.0));
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    int inside = 0;
                    for (int sy = 0; sy < 4; sy++) {
                        for (int sx = 0; sx < 4; sx++) {
                            double px = x + (sx + 0.5) / 4.0;
                            double py = y + (sy + 0.5) / 4.0;
                            double dx = px - cx;
                            double dy = py - cy;
                            if (dx * dx + dy * dy <= r2) inside++;
                        }
                    }
                    if (inside == 0) continue;
                    int alpha = (inside * 255 + 8) / 16;
                    int index = y * n + x;
                    pixels[index] = blend(pixels[index], red, green, blue, alpha);
                }
            }
        }
        return pixels;
    }

    /** ARGB pixels of the mark of {@code address}. */
    static int[] render(String address, int size) {
        return render(dots(address), size);
    }

    /** Bitmap of a mark, at most 96 pixels on a side. */
    static Bitmap patternBitmap(byte[] dots, int size) {
        int target = clampSize(size);
        int[] pixels = render(dots, target);
        return Bitmap.createBitmap(pixels, target, target, Bitmap.Config.ARGB_8888);
    }

    /** Cached server image at 96 px if present and valid, otherwise the motif bitmap. */
    static Bitmap forServer(Context context, long serverId, long imageRev, byte[] dots, int size) {
        int target = clampSize(size);
        Bitmap cached = loadCachedImage(context, serverId, imageRev, target);
        if (cached != null) return cached;
        return patternBitmap(dots, target);
    }

    /** Decode and center-crop {@code <noBackupFilesDir>/server-images/<id>.<rev>.jpg} to square pixels. */
    static Bitmap loadCachedImage(Context context, long serverId, long imageRev, int size) {
        if (context == null || serverId <= 0 || imageRev <= 0) return null;
        File file = cachedImageFile(context, serverId, imageRev);
        if (!file.isFile()) return null;
        long length = file.length();
        if (length <= 0 || length > MAX_IMAGE_BYTES) return null;
        int target = clampSize(size);
        Bitmap decoded = null;
        Bitmap cropped = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            int width = bounds.outWidth;
            int height = bounds.outHeight;
            if (width <= 0 || height <= 0 || width > MAX_SOURCE_SIDE || height > MAX_SOURCE_SIDE) return null;
            if ((long) width * height > MAX_SOURCE_PIXELS) return null;
            int sample = 1;
            while ((width / (sample * 2)) >= target && (height / (sample * 2)) >= target && sample < 64) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            decoded = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (decoded == null) return null;
            int side = Math.min(decoded.getWidth(), decoded.getHeight());
            if (side <= 0) return null;
            if (decoded.getWidth() == side && decoded.getHeight() == side) {
                cropped = decoded;
            } else {
                cropped = Bitmap.createBitmap(decoded, (decoded.getWidth() - side) / 2,
                        (decoded.getHeight() - side) / 2, side, side);
            }
            if (cropped == null) return null;
            if (cropped != decoded) decoded.recycle();
            decoded = null;
            if (cropped.getWidth() == target && cropped.getHeight() == target) {
                Bitmap result = cropped;
                cropped = null;
                return result;
            }
            Bitmap result = Bitmap.createScaledBitmap(cropped, target, target, true);
            if (result == null) return null;
            if (result != cropped) cropped.recycle();
            cropped = null;
            return result;
        } catch (OutOfMemoryError | RuntimeException failed) {
            // A broken or huge cached image falls back to the deterministic motif.
            return null;
        } finally {
            if (cropped != null) cropped.recycle();
            if (decoded != null) decoded.recycle();
        }
    }

    private static File cachedImageFile(Context context, long serverId, long imageRev) {
        return new File(new File(context.getNoBackupFilesDir(), IMAGE_DIR), serverId + "." + imageRev + ".jpg");
    }

    /** The 32-bit finalizer of MurmurHash3. */
    private static long scramble(long value) {
        long x = value & 0xFFFFFFFFL;
        x = x ^ (x >>> 16);
        x = (x * 0x85EBCA6BL) & 0xFFFFFFFFL;
        x = x ^ (x >>> 13);
        x = (x * 0xC2B2AE35L) & 0xFFFFFFFFL;
        x = x ^ (x >>> 16);
        return x & 0xFFFFFFFFL;
    }

    /** 32-bit FNV-1a of the UTF-8 bytes of {@code text}, scrambled. */
    private static long fingerprint(String text) {
        long hash = 0x811C9DC5L;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        for (byte value : bytes) {
            hash = ((hash ^ (value & 0xFF)) * 16_777_619L) & 0xFFFFFFFFL;
        }
        return scramble(hash);
    }

    /** Brightness of one of the 15 free dots, two bits each. */
    private static int level(long bits, int cell) {
        long value = (bits >>> (cell * 2)) & 3L;
        if (value == 3) return 2;
        if (value == 2) return 1;
        return 0;
    }

    private static double radius(int level) {
        if (level == 2) return 0.37;
        if (level == 1) return 0.24;
        return 0.12;
    }

    private static int blend(int destination, int red, int green, int blue, int sourceAlpha) {
        int destinationAlpha = (destination >>> 24) & 0xFF;
        if (destinationAlpha == 0) {
            return (sourceAlpha << 24) | (red << 16) | (green << 8) | blue;
        }
        int remaining = 255 - sourceAlpha;
        int outAlpha = sourceAlpha + destinationAlpha * remaining / 255;
        if (outAlpha <= 0) return 0;
        int destinationRed = (destination >> 16) & 0xFF;
        int destinationGreen = (destination >> 8) & 0xFF;
        int destinationBlue = destination & 0xFF;
        int outRed = (red * sourceAlpha + destinationRed * destinationAlpha * remaining / 255) / outAlpha;
        int outGreen = (green * sourceAlpha + destinationGreen * destinationAlpha * remaining / 255) / outAlpha;
        int outBlue = (blue * sourceAlpha + destinationBlue * destinationAlpha * remaining / 255) / outAlpha;
        return (outAlpha << 24) | ((outRed & 0xFF) << 16) | ((outGreen & 0xFF) << 8) | (outBlue & 0xFF);
    }
}
