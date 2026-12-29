package ir.aturzone.dshremote;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient.FileChooserParams;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Answers page file inputs and model imports with the system document picker, which needs no storage permission. */
final class FilePicker {
    static final int REQUEST_CODE = 101;

    private final Activity activity;
    /** WebView ignores every later file input until this callback has been answered exactly once. */
    private ValueCallback<Uri[]> pending;

    FilePicker(Activity activity) {
        this.activity = activity;
    }

    void open(ValueCallback<Uri[]> callback, FileChooserParams params) {
        cancel();
        pending = callback;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
        String[] types = mimeTypes(params.getAcceptTypes());
        intent.setType(types.length == 1 ? types[0] : "*/*");
        if (types.length > 1) intent.putExtra(Intent.EXTRA_MIME_TYPES, types);
        launch(intent);
    }

    /** Asks for one file of any type for the app itself. The answer is null when nothing was chosen. */
    void openOne(ValueCallback<Uri[]> callback) {
        cancel();
        pending = callback;
        launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"));
    }

    private void launch(Intent intent) {
        if (start(intent)) return;
        // Some devices ship without the document picker but still have a gallery or file manager.
        if (start(intent.setAction(Intent.ACTION_GET_CONTENT))) return;
        cancel();
        Toast.makeText(activity, R.string.file_picker_missing, Toast.LENGTH_LONG).show();
    }

    void onResult(int resultCode, Intent data) {
        ValueCallback<Uri[]> callback = pending;
        pending = null;
        if (callback == null) return;
        List<Uri> files = new ArrayList<>();
        if (resultCode == Activity.RESULT_OK && data != null) {
            ClipData clip = data.getClipData();
            if (clip == null) {
                add(files, data.getData());
            } else {
                for (int i = 0; i < clip.getItemCount(); i++) add(files, clip.getItemAt(i).getUri());
            }
        }
        callback.onReceiveValue(files.isEmpty() ? null : files.toArray(new Uri[0]));
    }

    /** Release the page's file input without a selection. */
    void cancel() {
        ValueCallback<Uri[]> callback = pending;
        pending = null;
        if (callback != null) callback.onReceiveValue(null);
    }

    private boolean start(Intent intent) {
        try {
            activity.startActivityForResult(intent, REQUEST_CODE);
            return true;
        } catch (ActivityNotFoundException missing) {
            return false;
        }
    }

    private static void add(List<Uri> files, Uri uri) {
        // A picker app could answer with a file: path into this app's private data.
        if (uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) files.add(uri);
    }

    /** Accept attributes as MIME types; one entry without a known type removes the filter. */
    private static String[] mimeTypes(String[] accepted) {
        Set<String> types = new LinkedHashSet<>();
        if (accepted != null) {
            for (String entry : accepted) {
                for (String part : entry.split(",")) {
                    String value = part.trim().toLowerCase(Locale.ROOT);
                    if (value.isEmpty()) continue;
                    String type = value.startsWith(".")
                            ? MimeTypeMap.getSingleton().getMimeTypeFromExtension(value.substring(1))
                            : value;
                    if (type == null || type.equals("*/*") || type.indexOf('/') <= 0) return new String[] {"*/*"};
                    types.add(type);
                }
            }
        }
        return types.isEmpty() ? new String[] {"*/*"} : types.toArray(new String[0]);
    }
}
