package ir.aturzone.dshremote;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.net.URISyntaxException;

/** Opens links outside the app. */
final class ExternalLinks {
    private ExternalLinks() {}

    static void openBrowser(Activity activity, Uri url) {
        launch(activity, new Intent(Intent.ACTION_VIEW, url));
    }

    /** Open mailto:, tel:, intent: and other app links, limited to activities that accept browser links. */
    static void openApp(Activity activity, Uri url) {
        if (!"intent".equalsIgnoreCase(url.getScheme())) {
            launch(activity, new Intent(Intent.ACTION_VIEW, url));
            return;
        }
        Intent intent;
        try {
            intent = Intent.parseUri(url.toString(), Intent.URI_INTENT_SCHEME);
        } catch (URISyntaxException malformed) {
            toastNoApp(activity);
            return;
        }
        // The page chose this intent: it must not select a component, carry a file, or grant access.
        intent.setComponent(null);
        intent.setSelector(null);
        intent.setClipData(null);
        Uri data = intent.getData();
        String scheme = data == null ? null : data.getScheme();
        if ("file".equalsIgnoreCase(scheme) || "content".equalsIgnoreCase(scheme)) return;
        String fallback = intent.getStringExtra("browser_fallback_url");
        if (start(activity, intent)) return;
        Uri web = fallback == null ? null : Uri.parse(fallback);
        if (web != null && LinkPolicy.isWeb(web.getScheme())) openBrowser(activity, web);
        else toastNoApp(activity);
    }

    private static void launch(Activity activity, Intent intent) {
        if (!start(activity, intent)) toastNoApp(activity);
    }

    private static boolean start(Activity activity, Intent intent) {
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            // SecurityException: the only match is an activity that other apps may not start.
            return false;
        }
    }

    private static void toastNoApp(Activity activity) {
        Toast.makeText(activity, R.string.link_no_app, Toast.LENGTH_LONG).show();
    }
}
