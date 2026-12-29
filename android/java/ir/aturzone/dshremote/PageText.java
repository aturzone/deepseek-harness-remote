package ir.aturzone.dshremote;

/** Text in the pages for the native screens, whose lines have fields between tabs. Pure Java. */
final class PageText {
    private PageText() {}

    /** Append a field with {@code \\n}, {@code \\t} and {@code \\\\} escaped, and without other control characters. */
    static StringBuilder escape(StringBuilder out, String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') out.append("\\\\");
            else if (c == '\n') out.append("\\n");
            else if (c == '\t') out.append("\\t");
            else if (c >= ' ' && c != 0x7F) out.append(c);
        }
        return out;
    }

    static String unescape(String text) {
        if (text.indexOf('\\') < 0) return text;
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\' || i + 1 == text.length()) {
                out.append(c);
                continue;
            }
            char next = text.charAt(++i);
            out.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
        }
        return out.toString();
    }

    /**
     * Write characters that can't be seen, or that change the order of the others, as {@code \\uXXXX}. A command that
     * the user approves must look like what runs.
     */
    static String visible(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean hidden = hidden(c);
            if (hidden && out == null) out = new StringBuilder(text.length() + 16).append(text, 0, i);
            if (out == null) continue;
            if (hidden) out.append(String.format("\\u%04X", (int) c));
            else out.append(c);
        }
        return out == null ? text : out.toString();
    }

    private static boolean hidden(char c) {
        if (c == '\n' || c == '\t') return false;
        if (c < ' ' || (c >= 0x7F && c < 0xA0) || c == 0xAD) return true;
        // Tag characters U+E0000 to U+E007F are the pairs that start with DB40.
        return c == 0xDB40 || c == 0x061C || (c >= 0x200B && c <= 0x200F) || (c >= 0x2028 && c <= 0x202E)
                || (c >= 0x2060 && c <= 0x206F) || c == 0xFEFF || c == 0x3164;
    }
}
