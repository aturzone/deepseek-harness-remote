package ir.aturzone.openhub;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.LinkCodec;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Ops;
import ir.aturzone.openhub.bridge.Requests;
import ir.aturzone.openhub.bridge.Router;

/** Hands a page to the browser of the user, and opens the settings of the phone. The app itself shows neither. */
final class Links implements Router.Worker {
    private final Activity activity;

    Links(Activity activity) {
        this.activity = activity;
    }

    @Override public boolean start(Message message, Requests.Request request) {
        if (message.op == Ops.SYSTEM_SETTINGS) {
            Uri self = Uri.fromParts("package", activity.getPackageName(), null);
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self), request);
            return true;
        }
        if (message.op != Ops.SYSTEM_OPEN_LINK) return false;
        String address;
        try {
            address = LinkCodec.address(message.payload);
        } catch (IllegalArgumentException e) {
            request.fail(Failures.BAD_REQUEST);
            return true;
        }
        open(new Intent(Intent.ACTION_VIEW, Uri.parse(address)).addCategory(Intent.CATEGORY_BROWSABLE), request);
        return true;
    }

    private void open(Intent intent, Requests.Request request) {
        activity.runOnUiThread(() -> {
            try {
                activity.startActivity(intent);
                request.done(new byte[0]);
            } catch (ActivityNotFoundException | SecurityException e) {
                request.fail(Failures.UNAVAILABLE);
            }
        });
    }
}
