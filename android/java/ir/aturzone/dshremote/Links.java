package ir.aturzone.dshremote;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Set;

/**
 * The {@code dshremote://} links that widgets send to MainActivity:
 * {@code dshremote://open|new|search|dictate|scan?server=<id>&session=<id>&ws=<id>}.
 *
 * <p>The manifest has no intent filter for the scheme, so a link arrives only in an explicit intent. But
 * MainActivity is exported for the launcher, and any app can send it such an intent. Every intent is
 * therefore read as hostile:
 *
 * <ul>
 *   <li>The link must have exactly the form that {@link #uri} writes. Its text is checked as it is and
 *       never decoded, so no second parser can read it differently.
 *   <li>A server id must name a saved server. Session and workspace ids are 1 to 128 characters of
 *       {@code [A-Za-z0-9_.:-]}.
 *   <li>{@code new} and {@code dictate} create a session and open the microphone. They need the extra
 *       {@link #EXTRA_TOKEN} with a value that is random per install and that only this app can read.
 *   <li>A link that fails any check gives no target, so the intent only opens the app.
 * </ul>
 *
 * <p>{@link #parse} and {@link #uri} use no Android class; android/tests/LinksTest.java checks them on a
 * plain JVM. The widgets build the same links and keep the same token in WidgetIntents.
 */
final class Links {
    static final String SCHEME = "dshremote";
    /** Extra of {@code new} and {@code dictate} links. */
    static final String EXTRA_TOKEN = "widget.token";
    /** The preferences file and key of the token, shared with WidgetIntents. */
    static final String PREFERENCES = "widget";
    static final String KEY_TOKEN = "token";
    /** The longest link {@link #uri} can write is shorter; a longer text is not parsed. */
    static final int MAX_LINK_LENGTH = 400;
    static final int MAX_ID_LENGTH = 128;

    private static final String PREFIX = SCHEME + "://";
    private static final String QUERY_SERVER = "server";
    private static final String QUERY_SESSION = "session";
    private static final String QUERY_WORKSPACE = "ws";
    /** Digits of the largest server id that is read; a long holds every value of this length. */
    private static final int MAX_SERVER_DIGITS = 18;

    enum Action {
        OPEN("open", false),
        NEW("new", true),
        SEARCH("search", false),
        DICTATE("dictate", true),
        SCAN("scan", false);

        /** The host of the link, and the first line of {@link #eventText}. */
        final String wire;
        /** The action changes something or records sound, so it needs the token. */
        final boolean guarded;

        Action(String wire, boolean guarded) {
            this.wire = wire;
            this.guarded = guarded;
        }

        /** The action with exactly this name, or null. */
        static Action of(String wire) {
            for (Action action : values()) {
                if (action.wire.equals(wire)) return action;
            }
            return null;
        }
    }

    /** What a checked link asks for. */
    static final class LinkTarget {
        final Action action;
        /** A saved server, or 0 for the current one. */
        final long serverId;
        /** Empty when the link names no session. */
        final String sessionId;
        /** Empty when the link names no workspace. */
        final String workspaceId;

        LinkTarget(Action action, long serverId, String sessionId, String workspaceId) {
            this.action = action;
            this.serverId = serverId;
            this.sessionId = sessionId;
            this.workspaceId = workspaceId;
        }
    }

    /** The saved servers. */
    interface Servers {
        boolean contains(long serverId);
    }

    private Links() {}

    /** The servers with the given ids. */
    static Servers among(Set<Long> ids) {
        return ids::contains;
    }

    // Reading

    /**
     * Read the link of an intent that started or reached MainActivity. Returns null when the intent carries
     * no valid link; the activity then only opens.
     *
     * <p>An intent that Android delivers again from the recent apps is not read: a session must not be
     * created twice. For the same reason MainActivity must not read its first intent again when it is
     * recreated with saved state.
     */
    static LinkTarget fromIntent(Context context, Intent intent, Servers servers) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) return null;
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null;
        LinkTarget target = parse(intent.getDataString(), servers);
        if (target == null || !target.action.guarded) return target;
        return tokenMatches(tokenExtra(intent), storedToken(context)) ? target : null;
    }

    /**
     * Check a link and the token that came with it.
     *
     * @param token the value of {@link #EXTRA_TOKEN}, or null
     * @param installToken the token of this install, empty when none was created yet
     * @return null when the link is malformed, names an unknown server, or needs a token that does not match
     */
    static LinkTarget parse(String link, String token, String installToken, Servers servers) {
        LinkTarget target = parse(link, servers);
        if (target == null || !target.action.guarded) return target;
        return tokenMatches(token, installToken) ? target : null;
    }

    /** Check the form of a link and its ids, without the token. */
    private static LinkTarget parse(String link, Servers servers) {
        if (link == null || link.length() > MAX_LINK_LENGTH || !link.startsWith(PREFIX)) return null;
        int query = link.indexOf('?');
        // The host is the whole authority: a name with a user, a port, a path or a fragment is no action.
        Action action = Action.of(link.substring(PREFIX.length(), query < 0 ? link.length() : query));
        if (action == null) return null;

        long serverId = 0;
        String sessionId = null;
        String workspaceId = null;
        if (query >= 0) {
            // The limit keeps empty parts, which are then refused.
            for (String part : link.substring(query + 1).split("&", -1)) {
                int equals = part.indexOf('=');
                if (equals <= 0) return null;
                String key = part.substring(0, equals);
                String value = part.substring(equals + 1);
                // A key that appears twice could mean one thing here and another to the receiver.
                if (key.equals(QUERY_SERVER) && serverId == 0) {
                    serverId = serverId(value);
                    if (serverId == 0) return null;
                } else if (key.equals(QUERY_SESSION) && sessionId == null && validId(value)) {
                    sessionId = value;
                } else if (key.equals(QUERY_WORKSPACE) && workspaceId == null && validId(value)) {
                    workspaceId = value;
                } else {
                    return null;
                }
            }
        }
        if (serverId == 0 && (sessionId != null || workspaceId != null)) return null;
        if (serverId != 0 && (servers == null || !servers.contains(serverId))) return null;
        if (action == Action.SCAN) return new LinkTarget(action, 0, "", "");
        return new LinkTarget(action, serverId, sessionId == null ? "" : sessionId,
                workspaceId == null ? "" : workspaceId);
    }

    /** A positive decimal number as {@link #uri} writes it, or 0 for any other text. */
    private static long serverId(String text) {
        int length = text.length();
        if (length == 0 || length > MAX_SERVER_DIGITS || text.charAt(0) == '0') return 0;
        long value = 0;
        for (int i = 0; i < length; i++) {
            char digit = text.charAt(i);
            if (digit < '0' || digit > '9') return 0;
            value = value * 10 + (digit - '0');
        }
        return value;
    }

    /** An id of a session or workspace: 1 to 128 characters of {@code [A-Za-z0-9_.:-]}. */
    static boolean validId(String id) {
        if (id == null || id.isEmpty() || id.length() > MAX_ID_LENGTH) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            boolean allowed = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '.' || c == ':' || c == '-';
            if (!allowed) return false;
        }
        return true;
    }

    /** Whether {@code token} is the token of this install. No token was created yet: nothing matches. */
    static boolean tokenMatches(String token, String installToken) {
        if (token == null || token.isEmpty() || installToken == null || installToken.isEmpty()) return false;
        // The comparison takes the same time wherever the first difference is.
        return MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                installToken.getBytes(StandardCharsets.UTF_8));
    }

    /** The text of the event ON_LINK: {@code action\nserver\nsession\nworkspace}. */
    static String eventText(LinkTarget target) {
        return target.action.wire + "\n" + target.serverId + "\n" + target.sessionId + "\n" + target.workspaceId;
    }

    private static String tokenExtra(Intent intent) {
        try {
            return intent.getStringExtra(EXTRA_TOKEN);
        } catch (RuntimeException unreadable) {
            // The sender packed an object of a class this app does not have, so no extra can be read.
            return null;
        }
    }

    // Writing

    /**
     * The link for an action, the same text as WidgetIntents.uriString. A server id that is not positive and
     * ids that are not valid are left out.
     */
    static String uri(Action action, long serverId, String sessionId, String workspaceId) {
        StringBuilder link = new StringBuilder(PREFIX).append(action.wire);
        char separator = '?';
        if (serverId > 0) {
            link.append(separator).append(QUERY_SERVER).append('=').append(serverId);
            separator = '&';
        }
        if (validId(sessionId)) {
            link.append(separator).append(QUERY_SESSION).append('=').append(sessionId);
            separator = '&';
        }
        if (validId(workspaceId)) link.append(separator).append(QUERY_WORKSPACE).append('=').append(workspaceId);
        return link.toString();
    }

    /**
     * An intent that only MainActivity of this app receives. Its data is the link, so two links are two
     * different intents to Android; {@code new} and {@code dictate} carry the token.
     */
    static Intent intent(Context context, Action action, long serverId, String sessionId, String workspaceId) {
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setClass(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .setData(Uri.parse(uri(action, serverId, sessionId, workspaceId)));
        if (action.guarded) intent.putExtra(EXTRA_TOKEN, token(context));
        return intent;
    }

    /** The intent of {@link #intent} for a widget or shortcut to send; the sender cannot change it. */
    static PendingIntent pending(Context context, Action action, long serverId, String sessionId,
            String workspaceId) {
        Intent intent = intent(context, action, serverId, sessionId, workspaceId);
        // Android tells pending intents apart by the link; the request code only repeats that.
        int requestCode = uri(action, serverId, sessionId, workspaceId).hashCode();
        return PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // The token

    /** The token of this install, or an empty text when no link has needed one yet. */
    static String storedToken(Context context) {
        String value = preferences(context).getString(KEY_TOKEN, "");
        return value == null ? "" : value;
    }

    /** The token of this install: 128 random bits, created at the first use and kept in private preferences. */
    static String token(Context context) {
        // WidgetIntents.token creates the same value under this lock, so only one of the two ever writes.
        synchronized (WidgetIntents.class) {
            String existing = storedToken(context);
            if (!existing.isEmpty()) return existing;
            byte[] random = new byte[16];
            new SecureRandom().nextBytes(random);
            StringBuilder hex = new StringBuilder(random.length * 2);
            for (byte value : random) {
                hex.append(Character.forDigit((value >> 4) & 0xF, 16)).append(Character.forDigit(value & 0xF, 16));
            }
            String created = hex.toString();
            // Written before it is used: a link whose token was lost with the process would do nothing.
            preferences(context).edit().putString(KEY_TOKEN, created).commit();
            return created;
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
    }
}
