package ir.aturzone.dshremote;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorSpace;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The picture that the user chose for a server: one 256 by 256 JPEG file per server in
 * {@code <noBackupFilesDir>/server-images/<id>.<rev>.jpg}. Blood shows it in place of the dot mark and keeps
 * its revision in the Book; the widgets read the same file.
 *
 * <p>The revision of a server only grows. Every new picture gets the next number and replaces the file
 * before it, so a picture that Blood or a widget keeps under an old number is never shown for a new one.
 * Removing the picture leaves an empty file {@code <id>.<rev>.none}, which keeps the count.
 *
 * <p>A picked picture is untrusted and can be large. It is copied, measured, decoded at a reduced size,
 * turned upright, cropped to its centered square and drawn on the surface color on one worker thread; the
 * copy is deleted afterward and the stored file carries no metadata. Whatever goes wrong, the picture
 * before stays, and the reason is reported as a {@link Failure}. Nothing about the picture is logged.
 *
 * <p>The methods of an instance may be called on any thread and report on the main thread. The static
 * readers may be called on any thread; they answer null for a file that is missing or cannot be read, and
 * the caller shows the dot mark.
 */
final class ServerImages {
    static final String DIRECTORY = "server-images";
    /** SURFACE of core/tokens.blood, behind the transparent parts of a picture. */
    static final int SURFACE = 0xFF212123;
    /** The stored file is at most this large, at the best quality of {@link #QUALITIES} that allows it. */
    static final int TARGET_BYTES = 40 * 1024;
    /** The largest side in pixels that {@link #decodeBitmap} and {@link #readRgba} scale a picture to. */
    static final int MAX_READ_SIDE = 512;

    private static final String TAG = "DshRemote";
    private static final int[] QUALITIES = {88, 80, 72, 64, 56, 48, 40};
    private static final String IMAGE = ".jpg";
    private static final String REMOVED = ".none";
    private static final String PARTIAL = ".part";
    /** No stored file is larger; a larger file under this name was not written by this class. */
    private static final long MAX_STORED_BYTES = 1024 * 1024;

    /** Why a picture was not stored. */
    enum Failure {
        /** More than 25 MB or more than 40 megapixels. */
        TOO_LARGE,
        /** Not a picture that Android can decode, or the picker gave no access to it. */
        UNREADABLE,
        NO_MEMORY,
        /** The file could not be written. */
        STORAGE,
        /** The phone has no app that picks pictures. */
        NO_PICKER
    }

    /** Called on the main thread. */
    interface Callback {
        /**
         * The picture of a server changed; post the event ON_IMAGE with {@link #eventText}.
         *
         * @param rev its revision, or 0 when the server has no picture now
         */
        void onImage(long serverId, long rev);

        /** Nothing changed. Tell the user why. */
        void onImageFailed(long serverId, Failure failure);
    }

    /** A step refused the picture. */
    private static final class Refused extends Exception {
        final Failure failure;

        Refused(Failure failure) {
            super(null, null, false, false);
            this.failure = failure;
        }
    }

    private final Context context;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** One thread that ends when idle. All changes of the directory run on it, in the order they were asked. */
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> new Thread(task, "DshImages"));
    private volatile boolean closed;

    ServerImages(Context context, Callback callback) {
        this.context = context.getApplicationContext();
        this.callback = callback;
    }

    /** The text of the event ON_IMAGE: {@code server\nrev}. */
    static String eventText(long serverId, long rev) {
        return serverId + "\n" + rev;
    }

    /**
     * Make the picture behind {@code picked} the picture of the server. The content is read right away on the
     * worker thread, while the grant of the picker still holds.
     */
    void store(long serverId, Uri picked) {
        if (serverId <= 0 || picked == null) return;
        worker.execute(() -> {
            try {
                report(serverId, process(serverId, picked), null);
            } catch (Refused refused) {
                report(serverId, 0, refused.failure);
            } catch (OutOfMemoryError tooBig) {
                report(serverId, 0, Failure.NO_MEMORY);
            } catch (RuntimeException broken) {
                // A decoder or a content provider failed in a way of its own; the picture before stays.
                report(serverId, 0, Failure.UNREADABLE);
            }
        });
    }

    /** Remove the picture of a server; the dot mark shows again. */
    void clearImage(long serverId) {
        if (serverId <= 0) return;
        worker.execute(() -> {
            try {
                remove(serverId);
                report(serverId, 0, null);
            } catch (Refused refused) {
                report(serverId, 0, refused.failure);
            } catch (RuntimeException broken) {
                report(serverId, 0, Failure.STORAGE);
            }
        });
    }

    /** The server was removed: delete every file of it. Nothing is reported. */
    void deleteServer(long serverId) {
        if (serverId <= 0) return;
        worker.execute(() -> {
            try {
                prune(directory(context), serverId, null);
            } catch (RuntimeException denied) {
                // The files stay until the app's data is cleared; no other server reads them.
                Log.w(TAG, "server image files not deleted");
            }
        });
    }

    /** Report a failure that happened before a picture reached this class, such as a missing picker. */
    void fail(long serverId, Failure failure) {
        report(serverId, 0, failure);
    }

    /** Stop reporting, when the activity that listens is destroyed. Work that was asked for still finishes. */
    void close() {
        closed = true;
    }

    private void report(long serverId, long rev, Failure failure) {
        if (failure != null) Log.w(TAG, "server image not changed: " + failure);
        main.post(() -> {
            if (closed) return;
            if (failure == null) callback.onImage(serverId, rev);
            else callback.onImageFailed(serverId, failure);
        });
    }

    // Reading

    /** The revision of the picture of a server, or 0 when it has none. */
    static long latest(Context context, long serverId) {
        if (context == null || serverId <= 0) return 0;
        try {
            String[] names = directory(context).list();
            return isImage(names, serverId) ? highest(names, serverId) : 0;
        } catch (RuntimeException denied) {
            return 0;
        }
    }

    /** The file of one revision; it may not exist. */
    static File file(Context context, long serverId, long rev) {
        return new File(directory(context), serverId + "." + rev + IMAGE);
    }

    /**
     * The picture of a server as {@code side * side * 4} bytes, rows from the top, each pixel as red, green,
     * blue and alpha in sRGB. Every pixel is opaque. This is the answer to the query Q_SERVER_IMAGE.
     *
     * @param side 1 to {@link #MAX_READ_SIDE}
     * @return null when the server has no picture or it cannot be read
     */
    static byte[] readRgba(Context context, long serverId, int side) {
        Bitmap bitmap = decodeBitmap(context, serverId, side);
        if (bitmap == null) return null;
        try {
            ByteBuffer pixels = ByteBuffer.allocate(side * side * 4);
            // The bytes of this format are in the order red, green, blue, alpha.
            bitmap.copyPixelsToBuffer(pixels);
            return pixels.array();
        } catch (OutOfMemoryError | RuntimeException failed) {
            return null;
        } finally {
            bitmap.recycle();
        }
    }

    /**
     * The picture of a server as a bitmap of {@code side} by {@code side} pixels, for a widget.
     *
     * @param side 1 to {@link #MAX_READ_SIDE}
     * @return null when the server has no picture or it cannot be read; the caller owns the bitmap
     */
    static Bitmap decodeBitmap(Context context, long serverId, int side) {
        if (side < 1 || side > MAX_READ_SIDE) return null;
        long rev = latest(context, serverId);
        if (rev == 0) return null;
        Bitmap decoded = null;
        try {
            File file = file(context, serverId, rev);
            long length = file.length();
            if (length <= 0 || length > MAX_STORED_BYTES) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            // The decoder halves a JPEG picture cheaply; the rest is scaled with a filter.
            int sample = 1;
            while (CropMath.OUTPUT / (sample * 2) >= side) sample *= 2;
            options.inSampleSize = sample;
            decoded = BitmapFactory.decodeFile(file.getPath(), options);
            if (decoded == null || decoded.getConfig() != Bitmap.Config.ARGB_8888) return null;
            Bitmap result = Bitmap.createScaledBitmap(decoded, side, side, true);
            if (result == decoded) decoded = null;
            return result;
        } catch (OutOfMemoryError | RuntimeException failed) {
            return null;
        } finally {
            if (decoded != null) decoded.recycle();
        }
    }

    // Storing, on the worker thread

    /** Returns the new revision. */
    private long process(long serverId, Uri picked) throws Refused {
        File directory = directory(context);
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new Refused(Failure.STORAGE);
        }
        File copy = new File(context.getCacheDir(), "server-image-" + serverId + ".pick");
        byte[] jpeg;
        try {
            copy(picked, copy);
            Bitmap image = render(copy);
            try {
                jpeg = encode(image);
            } finally {
                image.recycle();
            }
        } finally {
            if (!copy.delete() && copy.exists()) Log.w(TAG, "picked image copy not deleted");
        }
        long rev = highest(directory.list(), serverId) + 1;
        write(new File(directory, serverId + "." + rev + IMAGE), jpeg);
        prune(directory, serverId, serverId + "." + rev + IMAGE);
        return rev;
    }

    /** Copy the picked content into the app, so that it has a known size and can be read twice. */
    private void copy(Uri picked, File copy) throws Refused {
        InputStream source;
        try {
            source = context.getContentResolver().openInputStream(picked);
        } catch (IOException | SecurityException gone) {
            throw new Refused(Failure.UNREADABLE);
        }
        if (source == null) throw new Refused(Failure.UNREADABLE);
        try (InputStream in = source) {
            FileOutputStream out;
            try {
                out = new FileOutputStream(copy);
            } catch (IOException full) {
                throw new Refused(Failure.STORAGE);
            }
            try (FileOutputStream target = out) {
                byte[] buffer = new byte[64 * 1024];
                long total = 0;
                while (true) {
                    int count;
                    try {
                        count = in.read(buffer);
                    } catch (IOException | SecurityException gone) {
                        throw new Refused(Failure.UNREADABLE);
                    }
                    if (count < 0) break;
                    total += count;
                    if (total > CropMath.MAX_BYTES) throw new Refused(Failure.TOO_LARGE);
                    target.write(buffer, 0, count);
                }
            }
        } catch (IOException full) {
            // Reading has its own catch above, so this is the copy: the cache has no room, or closing failed.
            throw new Refused(Failure.STORAGE);
        }
    }

    /** Decode the copy and draw its centered square, upright and opaque, at {@link CropMath#OUTPUT} pixels. */
    private static Bitmap render(File copy) throws Refused {
        String path = copy.getPath();
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new Refused(Failure.UNREADABLE);
        if (!CropMath.acceptable(bounds.outWidth, bounds.outHeight)) throw new Refused(Failure.TOO_LARGE);
        // Android's JPEG decoder leaves the picture as the camera stored it; the others turn it themselves.
        int orientation = "image/jpeg".equals(bounds.outMimeType) ? orientation(copy) : CropMath.UPRIGHT;

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = CropMath.sampleSize(bounds.outWidth, bounds.outHeight);
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        // A picture in a wide color space is converted here, so the stored file needs no color profile.
        options.inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB);
        Bitmap decoded = BitmapFactory.decodeFile(path, options);
        if (decoded == null) throw new Refused(Failure.UNREADABLE);
        Bitmap draft = null;
        try {
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            int first = CropMath.firstPass(Math.min(width, height));
            draft = Bitmap.createBitmap(first, first, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(draft);
            canvas.drawColor(SURFACE);
            Matrix transform = new Matrix();
            transform.setValues(CropMath.squareTransform(width, height, orientation, first));
            canvas.drawBitmap(decoded, transform, new Paint(Paint.FILTER_BITMAP_FLAG));
            if (first == CropMath.OUTPUT) {
                Bitmap result = draft;
                draft = null;
                return result;
            }
            Bitmap result = Bitmap.createScaledBitmap(draft, CropMath.OUTPUT, CropMath.OUTPUT, true);
            if (result == draft) draft = null;
            return result;
        } finally {
            decoded.recycle();
            if (draft != null) draft.recycle();
        }
    }

    private static int orientation(File copy) {
        byte[] head = new byte[(int) Math.min(copy.length(), CropMath.EXIF_HEAD_BYTES)];
        int length = 0;
        try (FileInputStream in = new FileInputStream(copy)) {
            while (length < head.length) {
                int count = in.read(head, length, head.length - length);
                if (count < 0) break;
                length += count;
            }
        } catch (IOException unreadable) {
            // The decoder reads the same file next and reports it; without metadata the picture is upright.
            return CropMath.UPRIGHT;
        }
        return CropMath.exifOrientation(head, length);
    }

    private static byte[] encode(Bitmap image) throws Refused {
        ByteArrayOutputStream out = new ByteArrayOutputStream(TARGET_BYTES);
        for (int quality : QUALITIES) {
            out.reset();
            if (!image.compress(Bitmap.CompressFormat.JPEG, quality, out)) throw new Refused(Failure.UNREADABLE);
            if (out.size() <= TARGET_BYTES) break;
        }
        // A picture that is still larger at the lowest quality is stored as it is; it is far below any limit.
        return out.toByteArray();
    }

    /** Write under another name, force the bytes to the disk, then rename: a reader sees all of a file or none. */
    private static void write(File target, byte[] bytes) throws Refused {
        File part = new File(target.getPath() + PARTIAL);
        try {
            try (FileOutputStream out = new FileOutputStream(part)) {
                out.write(bytes);
                out.getFD().sync();
            }
            if (!part.renameTo(target)) throw new IOException();
        } catch (IOException full) {
            if (!part.delete() && part.exists()) Log.w(TAG, "partial server image not deleted");
            throw new Refused(Failure.STORAGE);
        }
    }

    /** Replace the picture of a server by the empty file that keeps its revision count. */
    private void remove(long serverId) throws Refused {
        File directory = directory(context);
        String[] names = directory.list();
        if (!isImage(names, serverId)) return;
        String marker = serverId + "." + (highest(names, serverId) + 1) + REMOVED;
        try {
            if (!new File(directory, marker).createNewFile()) throw new IOException();
        } catch (IOException full) {
            throw new Refused(Failure.STORAGE);
        }
        prune(directory, serverId, marker);
    }

    /** Delete the files of a server except the one named {@code keep}. */
    private static void prune(File directory, long serverId, String keep) {
        String[] names = directory.list();
        if (names == null) return;
        String prefix = serverId + ".";
        for (String name : names) {
            if (!name.startsWith(prefix) || name.equals(keep)) continue;
            if (!new File(directory, name).delete()) Log.w(TAG, "old server image not deleted");
        }
    }

    // File names: <id>.<rev>.jpg and <id>.<rev>.none

    private static File directory(Context context) {
        return new File(context.getNoBackupFilesDir(), DIRECTORY);
    }

    /** The highest revision that a file of the server names, 0 when it has none. */
    private static long highest(String[] names, long serverId) {
        long highest = 0;
        if (names == null) return 0;
        for (String name : names) {
            highest = Math.max(highest, Math.max(rev(name, serverId, IMAGE), rev(name, serverId, REMOVED)));
        }
        return highest;
    }

    /** Whether the newest file of the server is a picture, not the mark of a removed one. */
    private static boolean isImage(String[] names, long serverId) {
        if (names == null) return false;
        long image = 0;
        long removed = 0;
        for (String name : names) {
            image = Math.max(image, rev(name, serverId, IMAGE));
            removed = Math.max(removed, rev(name, serverId, REMOVED));
        }
        return image > removed;
    }

    /** The revision in a file name of this server with this ending, or 0 for any other name. */
    private static long rev(String name, long serverId, String ending) {
        String prefix = serverId + ".";
        if (!name.startsWith(prefix) || !name.endsWith(ending)) return 0;
        int end = name.length() - ending.length();
        int length = end - prefix.length();
        if (length < 1 || length > 18) return 0;
        long value = 0;
        for (int i = prefix.length(); i < end; i++) {
            char digit = name.charAt(i);
            if (digit < '0' || digit > '9') return 0;
            value = value * 10 + (digit - '0');
        }
        return value;
    }
}
