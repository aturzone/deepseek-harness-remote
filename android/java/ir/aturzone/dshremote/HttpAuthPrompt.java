package ir.aturzone.dshremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.webkit.HttpAuthHandler;
import android.widget.EditText;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Asks for the user name and password of a proxy in front of DSH. The credentials go only to WebView,
 * which keeps them in memory until the app process ends; the app does not store them.
 */
final class HttpAuthPrompt {
    private static final class Challenge {
        final String host;
        final boolean encrypted;
        /** One page load can raise the same challenge for several requests at once. */
        final List<HttpAuthHandler> handlers = new ArrayList<>();

        Challenge(String host, boolean encrypted) {
            this.host = host;
            this.encrypted = encrypted;
        }
    }

    private final Activity activity;
    private final Map<String, Challenge> waiting = new LinkedHashMap<>();
    private final Set<String> answered = new HashSet<>();
    private final Set<String> answeredHosts = new HashSet<>();
    private AlertDialog dialog;

    HttpAuthPrompt(Activity activity) {
        this.activity = activity;
    }

    void onChallenge(HttpAuthHandler handler, String host, String realm, boolean encrypted) {
        String key = host + '\n' + realm;
        Challenge challenge = waiting.get(key);
        if (challenge == null) {
            challenge = new Challenge(host, encrypted);
            waiting.put(key, challenge);
        }
        challenge.handlers.add(handler);
        showNext();
    }

    /** Whether requests to this host need credentials that only WebView has. */
    boolean usedFor(String host) {
        return host != null && answeredHosts.contains(host);
    }

    void cancel() {
        if (dialog != null) {
            dialog.setOnDismissListener(null);
            dialog.dismiss();
            dialog = null;
        }
        List<Challenge> open = new ArrayList<>(waiting.values());
        waiting.clear();
        for (Challenge challenge : open) {
            for (HttpAuthHandler handler : challenge.handlers) handler.cancel();
        }
    }

    private void showNext() {
        Iterator<Map.Entry<String, Challenge>> entries = waiting.entrySet().iterator();
        if (dialog != null || !entries.hasNext() || activity.isFinishing()) return;
        Map.Entry<String, Challenge> next = entries.next();
        String key = next.getKey();
        Challenge challenge = next.getValue();

        View content = activity.getLayoutInflater().inflate(R.layout.dialog_http_auth, null);
        EditText user = content.findViewById(R.id.http_auth_user);
        EditText password = content.findViewById(R.id.http_auth_password);
        TextView notice = content.findViewById(R.id.http_auth_notice);
        int warning = answered.contains(key) ? R.string.http_auth_rejected
                : challenge.encrypted ? 0 : R.string.http_auth_insecure;
        if (warning != 0) {
            notice.setText(warning);
            notice.setVisibility(View.VISIBLE);
        }
        boolean[] submitted = {false};
        dialog = new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.http_auth_title, challenge.host))
                .setView(content)
                .setPositiveButton(R.string.http_auth_submit, (shown, which) -> submitted[0] = true)
                .setNegativeButton(R.string.cancel, null)
                .create();
        // Dismissal is the single place that answers: buttons, Back and outside taps all end here.
        dialog.setOnDismissListener(shown -> {
            dialog = null;
            waiting.remove(key);
            if (submitted[0]) {
                answered.add(key);
                answeredHosts.add(challenge.host);
            }
            for (HttpAuthHandler handler : challenge.handlers) {
                if (submitted[0]) handler.proceed(user.getText().toString(), password.getText().toString());
                else handler.cancel();
            }
            showNext();
        });
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }
}
