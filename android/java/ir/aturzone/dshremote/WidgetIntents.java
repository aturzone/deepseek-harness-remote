package ir.aturzone.dshremote;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import java.security.SecureRandom;
import java.util.regex.Pattern;

/**
 * Explicit, immutable widget intents for the {@code dshremote://} links. MainActivity receives them
 * through {@code onCreate} or {@code onNewIntent}; the URI host is the action and the token guards new and dictate.
 */
final class WidgetIntents {
    static final String SCHEME = "dshremote";
    static final String INTENT_VIEW = "android.intent.action.VIEW";
    static final String ACTION_OPEN = "open";
    static final String ACTION_NEW = "new";
    static final String ACTION_SEARCH = "search";
    static final String ACTION_DICTATE = "dictate";
    static final String ACTION_SCAN = "scan";
    /** Not a link: a broadcast to {@link WidgetRefresh}, which works without opening the app. */
    static final String ACTION_REFRESH = "refresh";

    static final String QUERY_SERVER = "server";
    static final String QUERY_SESSION = "session";
    static final String QUERY_WS = "ws";

    /** Extra attached to new and dictate links: random per install, never in widget.json. */
    static final String EXTRA_WIDGET_TOKEN = "widget.token";
    static final String PREFERENCES = "widget";
    static final String KEY_TOKEN = "token";
    static final String MAIN_ACTIVITY = "ir.aturzone.dshremote.MainActivity";

    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_.:-]{1,128}$");
    private static final int PENDING_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private WidgetIntents() {}

    /** An id accepted in links and the widget snapshot: 1 to 128 characters of [A-Za-z0-9_.:-]. */
    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    static boolean validAction(String action) {
        return ACTION_OPEN.equals(action) || ACTION_NEW.equals(action) || ACTION_SEARCH.equals(action)
                || ACTION_DICTATE.equals(action) || ACTION_SCAN.equals(action);
    }

    static boolean tokenRequired(String action) {
        return ACTION_NEW.equals(action) || ACTION_DICTATE.equals(action);
    }

    /**
     * Build the link string for an action. Invalid session and workspace ids are omitted; the server id
     * is omitted when it is not positive.
     */
    static String uriString(String action, long serverId, String sessionId, String workspaceId) {
        if (!validAction(action)) throw new IllegalArgumentException("unknown widget action");
        StringBuilder link = new StringBuilder(SCHEME).append("://").append(action);
        char separator = '?';
        if (serverId > 0) {
            link.append(separator).append(QUERY_SERVER).append('=').append(serverId);
            separator = '&';
        }
        if (validId(sessionId)) {
            link.append(separator).append(QUERY_SESSION).append('=').append(sessionId);
            separator = '&';
        }
        if (validId(workspaceId)) {
            link.append(separator).append(QUERY_WS).append('=').append(workspaceId);
        }
        return link.toString();
    }

    /** An explicit Intent to MainActivity with a unique data URI and, for new and dictate, the token. */
    static Intent explicitIntent(Context context, String action, long serverId, String sessionId, String workspaceId) {
        Intent intent = new Intent(INTENT_VIEW);
        intent.setClassName(context.getPackageName(), MAIN_ACTIVITY);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.setData(Uri.parse(uriString(action, serverId, sessionId, workspaceId)));
        if (tokenRequired(action)) intent.putExtra(EXTRA_WIDGET_TOKEN, token(context));
        return intent;
    }

    /** An immutable PendingIntent for a widget target. */
    static PendingIntent pending(Context context, String action, long serverId, String sessionId, String workspaceId) {
        Intent intent = explicitIntent(context, action, serverId, sessionId, workspaceId);
        int requestCode = uriString(action, serverId, sessionId, workspaceId).hashCode();
        return PendingIntent.getActivity(context, requestCode, intent, PENDING_FLAGS);
    }

    static PendingIntent open(Context context, long serverId, String sessionId, String workspaceId) {
        return pending(context, ACTION_OPEN, serverId, sessionId, workspaceId);
    }

    static PendingIntent newSession(Context context, long serverId, String workspaceId) {
        return pending(context, ACTION_NEW, serverId, null, workspaceId);
    }

    static PendingIntent search(Context context, long serverId) {
        return pending(context, ACTION_SEARCH, serverId, null, null);
    }

    static PendingIntent dictate(Context context, long serverId, String workspaceId) {
        return pending(context, ACTION_DICTATE, serverId, null, workspaceId);
    }

    static PendingIntent scan(Context context) {
        return pending(context, ACTION_SCAN, 0, null, null);
    }

    /** Ask {@link WidgetRefresh} for the sessions of a server. The extra is private to this app, and so is the receiver. */
    static PendingIntent refresh(Context context, long serverId) {
        Intent intent = new Intent(context, WidgetRefresh.class).setAction(ACTION_REFRESH)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra(QUERY_SERVER, serverId);
        return PendingIntent.getBroadcast(context, Long.hashCode(serverId), intent, PENDING_FLAGS);
    }

    /** Existing per-install widget token, or an empty string when no widget has created one yet. */
    static String storedToken(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        String value = preferences.getString(KEY_TOKEN, "");
        return value == null ? "" : value;
    }

    /** The per-install widget token, generated once and kept in app-private preferences. */
    static synchronized String token(Context context) {
        String existing = storedToken(context);
        if (!existing.isEmpty()) return existing;
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            hex.append(Character.forDigit((value >>> 4) & 0xF, 16));
            hex.append(Character.forDigit(value & 0xF, 16));
        }
        String created = hex.toString();
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        preferences.edit().putString(KEY_TOKEN, created).commit();
        return created;
    }

    /** Compare a token supplied by an incoming link with the stored one. */
    static boolean matchesToken(Context context, String candidate) {
        if (candidate == null || candidate.isEmpty()) return false;
        return candidate.equals(storedToken(context));
    }
}
