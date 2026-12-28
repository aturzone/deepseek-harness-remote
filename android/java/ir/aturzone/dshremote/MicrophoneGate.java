package ir.aturzone.dshremote;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;
import android.webkit.PermissionRequest;
import android.widget.Toast;
import java.util.Arrays;
import java.util.List;

/**
 * Grants microphone capture to the DSH server only; every other page capability is denied.
 *
 * <p>A page request that WebView withdraws during Android's prompt stays in the queue: WebView ignores a late
 * answer to it.
 */
final class MicrophoneGate {
    static final int REQUEST_CODE = 102;
    private static final String TAG = "DshRemote";
    private static final String[] AUDIO = {PermissionRequest.RESOURCE_AUDIO_CAPTURE};

    private final Activity activity;
    /** Android shows one permission prompt at a time and rejects a second one. */
    private final PromptQueue<PermissionRequest> queue = new PromptQueue<>();

    MicrophoneGate(Activity activity) {
        this.activity = activity;
    }

    void onRequest(PermissionRequest request, ServerAddress server) {
        Uri origin = request.getOrigin();
        boolean fromServer = server.isServerOrigin(origin.getScheme(), origin.getHost(), origin.getPort());
        boolean wantsAudio =
                Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
        if (!fromServer || !wantsAudio) {
            answer(request, false);
        } else if (allowed()) {
            answer(request, true);
        } else if (queue.add(request)) {
            activity.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_CODE);
        }
    }

    /** Whether Android's microphone prompt is open. It pauses the activity, although the page stays in view. */
    boolean isRequesting() {
        return queue.isOpen();
    }

    /** The user answered or dismissed the prompt. Android may report this before or after onResume. */
    void onResult() {
        List<PermissionRequest> requests = queue.close();
        if (requests.isEmpty()) return;
        boolean allowed = allowed();
        for (PermissionRequest request : requests) answer(request, allowed);
        if (!allowed) Toast.makeText(activity, R.string.microphone_denied, Toast.LENGTH_LONG).show();
    }

    /** Deny the waiting requests because their page is closing. An open prompt stays open. */
    void cancel() {
        for (PermissionRequest request : queue.drain()) answer(request, false);
    }

    private static void answer(PermissionRequest request, boolean allow) {
        try {
            if (allow) request.grant(AUDIO);
            else request.deny();
        } catch (IllegalStateException answered) {
            // WebView accepts one answer for each request; the first one stands.
            Log.w(TAG, "Microphone request was already answered", answered);
        }
    }

    private boolean allowed() {
        return activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }
}
