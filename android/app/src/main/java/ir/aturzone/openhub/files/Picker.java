package ir.aturzone.openhub.files;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Lets the user choose one document of the phone and reads it once. The system shows the chooser, so the app
 * needs no permission and sees only what was chosen. Nothing is copied to storage.
 */
public final class Picker implements Router.Worker {
    private static final int CODE = 64;

    private final Activity activity;
    /** Main thread only. */
    private Requests.Request open;
    private int most;

    public Picker(Activity activity) {
        this.activity = activity;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.FILE_PICK) return false;
        int size;
        try {
            size = PickCodec.most(message.payload);
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
            return true;
        }
        activity.runOnUiThread(() -> show(request, size));
        return true;
    }

    private void show(Requests.Request request, int size) {
        if (open != null) {
            // The chooser is already there.
            request.fail(Failures.UNAVAILABLE);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            activity.startActivityForResult(intent, CODE);
        } catch (ActivityNotFoundException e) {
            request.fail(Failures.UNAVAILABLE);
            return;
        }
        open = request;
        most = size;
        request.onCancel(() -> request.fail(Failures.CANCELLED));
    }

    /** Main thread only. After the process was ended the request is gone, and so is the choice. */
    public void result(int code, int result, Intent data) {
        if (code != CODE || open == null) return;
        Requests.Request request = open;
        open = null;
        Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            request.done(new byte[0]);
            return;
        }
        int size = most;
        ContentResolver resolver = activity.getContentResolver();
        new Thread(() -> read(resolver, uri, size, request), "files").start();
    }

    private static void read(ContentResolver resolver, Uri uri, int most, Requests.Request request) {
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new FileNotFoundException();
            byte[] bytes = PickCodec.read(in, most);
            if (bytes == null) {
                request.fail(Failures.TOO_LARGE);
                return;
            }
            String type = resolver.getType(uri);
            request.done(PickCodec.picked(name(resolver, uri), type == null ? "" : type, bytes));
        } catch (IOException | RuntimeException e) {
            // A provider is another app, and it may throw anything.
            request.fail(Failures.UNAVAILABLE);
        }
    }

    private static String name(ContentResolver resolver, Uri uri) {
        try (Cursor row = resolver.query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            String name = row != null && row.moveToFirst() ? row.getString(0) : null;
            return name == null ? "" : name;
        }
    }
}
