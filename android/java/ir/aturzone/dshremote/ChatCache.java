package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The end of a transcript as JSON, for the time before the server answers. Pure Java. */
final class ChatCache {
    static final int MAX_ENTRIES = 120;
    static final int MAX_CHARS = 120_000;
    private static final int FORMAT = 1;

    private ChatCache() {}

    /** Entries that are not finished are left out: when they are shown again, nothing would finish them. */
    static String encode(ChatDecode.View view) {
        List<Object> entries = new ArrayList<>();
        boolean more = view.more;
        int size = 0;
        for (int i = view.entries.size() - 1; i >= 0; i--) {
            ChatDecode.Entry entry = view.entries.get(i);
            if (entry.streaming) continue;
            String text = ChatDecode.cut(entry.text, ChatRoom.MAX_ROW_TEXT);
            size += text.length() + entry.result.length();
            if (entries.size() == MAX_ENTRIES || size > MAX_CHARS) {
                more = true;
                break;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("i", entry.id);
            row.put("k", entry.kind);
            row.put("q", entry.seq);
            row.put("t", text);
            if (!entry.name.isEmpty()) row.put("n", entry.name);
            if (!entry.result.isEmpty()) row.put("r", entry.result);
            if (entry.failed) row.put("x", true);
            if (!entry.request.isEmpty()) row.put("p", entry.request);
            entries.add(row);
        }
        Collections.reverse(entries);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("v", FORMAT);
        root.put("more", more);
        root.put("entries", entries);
        return Json.write(root);
    }

    /** The transcript, or null when the text is not one of this version. */
    static ChatDecode.View decode(String text) {
        if (text == null || text.isEmpty()) return null;
        Map<?, ?> root;
        try {
            root = Json.map(Json.parse(text));
        } catch (Json.ParseException damaged) {
            return null;
        }
        if (root == null || number(root.get("v")) != FORMAT || !(root.get("entries") instanceof List)) return null;
        List<ChatDecode.Entry> entries = new ArrayList<>();
        for (Object item : (List<?>) root.get("entries")) {
            Map<?, ?> row = Json.map(item);
            String id = row == null ? null : Json.string(row.get("i"));
            if (id == null || id.isEmpty()) return null;
            entries.add(ChatDecode.Entry.saved(id, (int) number(row.get("k")), number(row.get("q")), text(row, "t"),
                    text(row, "n"), text(row, "r"), Boolean.TRUE.equals(row.get("x")), text(row, "p")));
        }
        return new ChatDecode.View(entries, false, Boolean.TRUE.equals(root.get("more")), Collections.emptySet());
    }

    private static String text(Map<?, ?> row, String key) {
        String value = Json.string(row.get(key));
        return value == null ? "" : value;
    }

    private static long number(Object value) { return value instanceof Number ? ((Number) value).longValue() : -1; }
}
