package ir.aturzone.dshremote;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;

/**
 * Lets the user choose the picture of a server. From Android 13 the system photo picker opens, before that
 * whatever app offers pictures. Both lend this app the one chosen picture for the life of the activity, so
 * no storage permission is asked and no grant is kept: {@link ServerImages} reads the picture at once.
 *
 * <p>MainActivity calls {@link #pick} for the request PICK_IMAGE, hands {@link #onResult} the activity result
 * with {@link #REQUEST_CODE}, and calls {@link #save} and {@link #restore} with its saved state, because
 * Android may end the app's process while the picker is open.
 */
final class ImagePicker {
    static final int REQUEST_CODE = 104;
    private static final String STATE_SERVER = "ImagePicker.server";

    private final Activity activity;
    private final ServerImages images;
    /** The server that waits for a picture, or 0. */
    private long waiting;

    ImagePicker(Activity activity, ServerImages images) {
        this.activity = activity;
        this.images = images;
    }

    /** Open the picker for a server. A picker that is already open now answers for this server. */
    void pick(long serverId) {
        if (serverId <= 0) return;
        waiting = serverId;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && start(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"))) {
            return;
        }
        // Also for a phone on Android 13 whose maker left the photo picker out.
        if (start(new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"))) {
            return;
        }
        waiting = 0;
        images.fail(serverId, ServerImages.Failure.NO_PICKER);
    }

    /** The picker closed. Leaving it without a choice changes nothing. */
    void onResult(int resultCode, Intent data) {
        long serverId = waiting;
        waiting = 0;
        if (serverId == 0 || resultCode != Activity.RESULT_OK || data == null) return;
        Uri picked = data.getData();
        // A picker app could answer with a file: path into this app's private data.
        if (picked == null || !ContentResolver.SCHEME_CONTENT.equals(picked.getScheme())) {
            images.fail(serverId, ServerImages.Failure.UNREADABLE);
            return;
        }
        images.store(serverId, picked);
    }

    void save(Bundle state) {
        if (waiting != 0) state.putLong(STATE_SERVER, waiting);
    }

    /** @param state the saved state of the activity, or null */
    void restore(Bundle state) {
        if (state != null) waiting = state.getLong(STATE_SERVER, 0);
    }

    private boolean start(Intent intent) {
        try {
            activity.startActivityForResult(intent, REQUEST_CODE);
            return true;
        } catch (ActivityNotFoundException missing) {
            return false;
        }
    }
}
