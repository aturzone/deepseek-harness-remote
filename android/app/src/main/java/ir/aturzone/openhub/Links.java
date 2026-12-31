package ir.aturzone.openhub;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.LinkCodec;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;

/** Hands a page to the browser of the user. The app itself never shows one. */
final class Links implements Router.Worker {
    private final Activity activity;

    Links(Activity activity) {
        this.activity = activity;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op != Ops.SYSTEM_OPEN_LINK) return false;
        String address;
        try {
            address = LinkCodec.address(message.payload);
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
            return true;
        }
        activity.runOnUiThread(() -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE);
            try {
                activity.startActivity(intent);
                request.done(new byte[0]);
            } catch (ActivityNotFoundException | SecurityException e) {
                request.fail(Failures.UNAVAILABLE);
            }
        });
        return true;
    }
}
