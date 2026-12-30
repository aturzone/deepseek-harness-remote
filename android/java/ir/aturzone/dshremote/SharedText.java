package ir.aturzone.dshremote;

import android.content.Intent;

/**
 * A text that another app shared. Any app can send one, so it is read as hostile: only plain text, no control
 * characters, at most {@link #MAX} characters. The app shows it to the user and never sends it by itself. It is
 * not written to a log or a notification.
 *
 * <p>{@link #parse} uses no Android class; android/tests/ShareTest.java checks it on a plain JVM.
 */
final class SharedText {
    static final int MAX = 20_000;
    /** What the sheet shows of the text. */
    static final int PREVIEW = 300;

    final String text;
    /** The text was longer. */
    final boolean cut;

    private SharedText(String text, boolean cut) {
        this.text = text;
        this.cut = cut;
    }

    static boolean isShare(Intent intent) {
        // Android delivers the first intent again from the recent apps. That text was shared once.
        return intent != null && Intent.ACTION_SEND.equals(intent.getAction())
                && (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0;
    }

    /** The text of a share intent, or null when it has none, for example because a file was shared. */
    static SharedText fromIntent(Intent intent) {
        if (!isShare(intent)) return null;
        CharSequence text;
        try {
            text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        } catch (RuntimeException unreadable) {
            // The sender packed an object of a class this app does not have, so no extra can be read.
            return null;
        }
        return parse(intent.getType(), text);
    }

    static SharedText parse(String type, CharSequence raw) {
        if (type == null || raw == null) return null;
        int parameters = type.indexOf(';');
        if (!(parameters < 0 ? type : type.substring(0, parameters)).trim().equalsIgnoreCase("text/plain")) return null;
        // Only the start of a huge text is read, with room for the characters that are removed.
        boolean cut = raw.length() > MAX * 2;
        String text = clean(cut ? raw.subSequence(0, MAX * 2).toString() : raw.toString()).trim();
        if (text.length() > MAX) {
            cut = true;
            text = SessionMerge.bound(text, MAX);
        }
        return text.isEmpty() ? null : new SharedText(text, cut);
    }

    /** The text of a saved state, which was checked when it arrived. */
    static SharedText restore(String text, boolean cut) {
        return text == null || text.isEmpty() ? null : new SharedText(text, cut);
    }

    private static String clean(String raw) {
        String lines = raw.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder out = new StringBuilder(lines.length());
        for (int i = 0; i < lines.length(); i++) {
            char c = lines.charAt(i);
            if (c == '\n' || c == '\t' || !Character.isISOControl(c)) out.append(c);
        }
        return out.toString();
    }

    /** The text of ON_SHARE. Blood gets the start only; the whole text goes to the chosen session. */
    String eventText() {
        return text.codePointCount(0, text.length()) + "\n" + (cut ? 1 : 0) + "\n" + SessionMerge.bound(text, PREVIEW);
    }
}
