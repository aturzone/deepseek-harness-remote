package ir.aturzone.openhub.files;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;

/**
 * Writes one file to the place that the user chooses. The system shows the chooser, so the app needs no permission and
 * reaches nothing else. The bytes stay in memory until then; no copy is left in the app.
 */
public final class Saver implements Router.Worker {
    private static final int CODE = 67;

    private final Activity activity;
    /** Main thread only, both. */
    private Requests.Request open;
    private byte[] held;

    public Saver(Activity activity) {
        this.activity = activity;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.FILE_SAVE) return false;
        SaveCodec ask;
        try {
            ask = SaveCodec.ask(message.payload);
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
            return true;
        }
        Parts.collect(request, ask.size, bytes -> activity.runOnUiThread(() -> show(request, ask, bytes)));
        return true;
    }

    private void show(Requests.Request request, SaveCodec ask, byte[] bytes) {
        if (open != null) {
            // The chooser is already there.
            request.fail(Failures.UNAVAILABLE);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(ask.type).putExtra(Intent.EXTRA_TITLE, ask.name);
        try {
            activity.startActivityForResult(intent, CODE);
        } catch (ActivityNotFoundException e) {
            request.fail(Failures.UNAVAILABLE);
            return;
        }
        open = request;
        held = bytes;
    }

    /** Main thread only. After the process was ended the bytes are gone, and the chosen file stays empty. */
    public void result(int code, int result, Intent data) {
        if (code != CODE || open == null) return;
        Requests.Request request = open;
        byte[] bytes = held;
        open = null;
        held = null;
        Uri uri = result == Activity.RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            request.done(new byte[0]);
            return;
        }
        ContentResolver resolver = activity.getContentResolver();
        new Thread(() -> write(resolver, uri, bytes, request), "files").start();
    }

    private static void write(ContentResolver resolver, Uri uri, byte[] bytes, Requests.Request request) {
        // The user may have chosen a file that was there and is longer.
        try (OutputStream out = resolver.openOutputStream(uri, "wt")) {
            if (out == null) throw new FileNotFoundException();
            out.write(bytes);
        } catch (IOException | RuntimeException e) {
            // A provider is another app, and it may throw anything.
            request.fail(Failures.UNAVAILABLE);
            return;
        }
        // Only now: some providers fail when the file is closed.
        request.done(new byte[] {1});
    }
}
