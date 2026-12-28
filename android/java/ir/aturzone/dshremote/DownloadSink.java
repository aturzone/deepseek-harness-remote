package ir.aturzone.dshremote;

import android.app.DownloadManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Destination of one file read from the page. Nothing is visible to the user until {@link #commit()};
 * {@link #abort()} removes the partial file. Methods do blocking I/O and run on the download thread.
 */
abstract class DownloadSink {
    private static final String BINARY = "application/octet-stream";

    private final OutputStream output;

    private DownloadSink(OutputStream output) {
        this.output = output;
    }

    static DownloadSink create(Context context, String name) throws IOException {
        // The name decides the type: MediaStore appends another extension when the two disagree.
        String known = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(FileNames.extension(name).toLowerCase(Locale.ROOT));
        String type = known == null ? BINARY : known;
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? SharedDownloads.open(context.getContentResolver(), name, type)
                : AppDownloads.open(context, name, type);
    }

    final void write(byte[] piece) throws IOException {
        output.write(piece);
    }

    final void commit() throws IOException {
        output.close();
        publish();
    }

    final void abort() {
        try {
            output.close();
        } catch (IOException unusable) {
            // The partial file is deleted next, so a failed close loses nothing.
        }
        discard();
    }

    abstract void publish() throws IOException;

    abstract void discard();

    /** Android 10 and later: the shared Downloads collection, without a storage permission. */
    private static final class SharedDownloads extends DownloadSink {
        private final ContentResolver resolver;
        private final Uri item;

        private SharedDownloads(OutputStream output, ContentResolver resolver, Uri item) {
            super(output);
            this.resolver = resolver;
            this.item = item;
        }

        static DownloadSink open(ContentResolver resolver, String name, String type) throws IOException {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, type);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri item = null;
            OutputStream output;
            try {
                item = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                output = item == null ? null : resolver.openOutputStream(item);
            } catch (IOException | IllegalArgumentException | IllegalStateException refused) {
                // MediaStore reports a refused name or unavailable storage with the unchecked types.
                if (item != null) resolver.delete(item, null, null);
                throw new IOException(refused);
            }
            if (output == null) throw new IOException("MediaStore is unavailable");
            return new SharedDownloads(output, resolver, item);
        }

        @Override
        void publish() throws IOException {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try {
                resolver.update(item, values, null, null);
            } catch (IllegalArgumentException | IllegalStateException refused) {
                throw new IOException(refused);
            }
        }

        @Override
        void discard() {
            resolver.delete(item, null, null);
        }
    }

    /**
     * Android 8 and 9: this app's own external Download directory, because the shared one would need a
     * storage permission. DownloadManager lists the file so that it can be opened from the notification.
     */
    private static final class AppDownloads extends DownloadSink {
        private final Context context;
        private final File file;
        private final String type;

        private AppDownloads(OutputStream output, Context context, File file, String type) {
            super(output);
            this.context = context;
            this.file = file;
            this.type = type;
        }

        static DownloadSink open(Context context, String name, String type) throws IOException {
            File directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (directory == null) throw new IOException("External storage is unavailable");
            String extension = FileNames.extension(name);
            String suffix = extension.isEmpty() ? "" : "." + extension;
            String stem = name.substring(0, name.length() - suffix.length());
            File file = new File(directory, name);
            for (int copy = 1; !file.createNewFile(); copy++) {
                file = new File(directory, stem + " (" + copy + ")" + suffix);
            }
            return new AppDownloads(new FileOutputStream(file), context, file, type);
        }

        @Override
        void publish() {
            DownloadManager manager = context.getSystemService(DownloadManager.class);
            if (manager == null) return;
            try {
                manager.addCompletedDownload(file.getName(), file.getName(), true, type, file.getPath(),
                        Math.max(file.length(), 1), true);
            } catch (IllegalArgumentException | SecurityException unlisted) {
                // The file is saved; only its entry in the system Downloads list is missing.
            }
        }

        @Override
        void discard() {
            file.delete();
        }
    }
}
