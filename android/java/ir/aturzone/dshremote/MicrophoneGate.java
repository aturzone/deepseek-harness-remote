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
 * Grants microphone capture to the DSH server or native voice dictation; every other page capability is denied.
 *
 * <p>Android shows one permission prompt at a time, so page requests and native voice requests share one
 * {@link PromptQueue}. A page request that WebView withdraws during Android's prompt stays in the queue: WebView
 * ignores a late answer to it. Native capture denies page microphone requests until it stops, and
 * {@link VoiceCapture} refuses to start while Android reports another active recording configuration.
 */
final class MicrophoneGate {
    static final int REQUEST_CODE = 102;
    /** Request code for native voice dictation permission. */
    static final int VOICE_REQUEST_CODE = 105;
    private static final String TAG = "DshRemote";
    private static final String[] AUDIO = {PermissionRequest.RESOURCE_AUDIO_CAPTURE};

    /** Result callback for a native voice microphone permission request. Called on the main thread. */
    interface VoiceResult {
        void onResult(boolean granted);
    }

    private interface Waiter {
        void answer(boolean granted);

        boolean isPage();
    }

    private final Activity activity;
    /** Android shows one permission prompt at a time and rejects a second one. */
    private final PromptQueue<Waiter> queue = new PromptQueue<>();
    private volatile boolean nativeCaptureActive;

    MicrophoneGate(Activity activity) {
        this.activity = activity;
    }

    void onRequest(PermissionRequest request, ServerAddress server) {
        Uri origin = request.getOrigin();
        boolean fromServer = server.isServerOrigin(origin.getScheme(), origin.getHost(), origin.getPort());
        boolean wantsAudio =
                Arrays.asList(request.getResources()).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE);
        if (!fromServer || !wantsAudio || nativeCaptureActive) {
            answer(request, false);
        } else if (allowed()) {
            answer(request, true);
        } else if (queue.add(pageWaiter(request))) {
            activity.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_CODE);
        }
    }

    /**
     * Request RECORD_AUDIO for native voice dictation, sharing the queue used by page microphone requests.
     * Must be called on the main thread. The callback is invoked immediately when permission is already
     * granted or a native capture is active, otherwise after the system prompt is answered.
     */
    void requestVoice(VoiceResult result) {
        if (result == null) return;
        if (nativeCaptureActive) {
            result.onResult(false);
            return;
        }
        if (allowed()) {
            result.onResult(true);
            return;
        }
        Waiter waiter = new Waiter() {
            @Override
            public void answer(boolean granted) {
                try {
                    result.onResult(granted);
                } catch (RuntimeException ignored) {
                    // A dismissed controller must not break the shared prompt queue.
                }
            }

            @Override
            public boolean isPage() {
                return false;
            }
        };
        if (queue.add(waiter)) {
            activity.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, VOICE_REQUEST_CODE);
        }
    }

    /** Deny a waiting native voice permission request when its controller is destroyed. */
    void cancelVoice() {
        for (Waiter waiter : queue.drainIf(value -> !value.isPage())) waiter.answer(false);
    }

    /** Tell the gate whether native dictation currently owns the microphone. */
    void setNativeCaptureActive(boolean active) {
        nativeCaptureActive = active;
    }

    boolean isNativeCaptureActive() {
        return nativeCaptureActive;
    }

    /** Whether Android's microphone prompt is open. It pauses the activity, although the page stays in view. */
    boolean isRequesting() {
        return queue.isOpen();
    }

    /** The user answered or dismissed the prompt. Android may report this before or after onResume. */
    void onResult() {
        List<Waiter> requests = queue.close();
        if (requests.isEmpty()) return;
        boolean allowed = allowed();
        boolean page = false;
        for (Waiter request : requests) {
            page |= request.isPage();
            request.answer(allowed);
        }
        // Voice typing says it on its own screen.
        if (!allowed && page) Toast.makeText(activity, R.string.microphone_denied, Toast.LENGTH_LONG).show();
    }

    /** Deny the waiting page requests because their page is closing. An open prompt and native waiter stay. */
    void cancel() {
        for (Waiter request : queue.drainIf(Waiter::isPage)) request.answer(false);
    }

    private Waiter pageWaiter(PermissionRequest request) {
        return new Waiter() {
            @Override
            public void answer(boolean granted) {
                MicrophoneGate.answer(request, granted);
            }

            @Override
            public boolean isPage() {
                return true;
            }
        };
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
