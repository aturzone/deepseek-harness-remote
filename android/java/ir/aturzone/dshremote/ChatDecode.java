package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns DSH {@code session/follow} frames into a small harness-neutral transcript. Pure Java,
 * bounded, and tolerant of unknown event kinds. It never logs message text.
 */
final class ChatDecode {
    static final int USER = 1;
    static final int ASSISTANT = 2;
    static final int THINKING = 3;
    static final int TOOL = 4;
    static final int ERROR = 5;

    static final int MAX_ENTRIES = 300;
    static final int MAX_TEXT = 64 * 1024;
    static final int TOOL_PREVIEW = 400;

    static final class Entry {
        final int kind;
        final long seq;
        String text;
        String name = "";
        boolean streaming;

        Entry(int kind, long seq, String text) {
            this.kind = kind;
            this.seq = seq;
            this.text = bound(text);
        }
    }

    static final class State {
        final List<Entry> entries = new ArrayList<>();
        final Set<Long> seenSeqs = new HashSet<>();
        final Map<String, Entry> streaming = new HashMap<>();
        final Map<String, Entry> tools = new HashMap<>();
        boolean running;
        int cursor = -1;

        List<Entry> entries() { return entries; }
    }

    private ChatDecode() {}

    static String bound(String text) {
        if (text == null) return "";
        return text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT) + "…";
    }

    /** Apply one item value from the {@code session/follow} stream. Returns whether the view changed. */
    static boolean apply(State state, Object value) {
        if (state == null || value == null) return false;
        Map<?, ?> frame = Json.map(value);
        if (frame == null) return false;
        String type = Json.string(frame.get("type"));
        if ("snapshot".equals(type)) {
            boolean changed = false;
            state.entries.clear();
            state.seenSeqs.clear();
            state.streaming.clear();
            state.tools.clear();
            state.running = false;
            long cursor = Json.longValue(frame.get("cursor"), -1);
            state.cursor = (int) Math.min(cursor, Integer.MAX_VALUE);
            List<?> records = Json.list(frame.get("records"));
            if (records != null) {
                for (Object record : records) {
                    Map<?, ?> r = Json.map(record);
                    if (r == null) continue;
                    Object event = r.get("event") != null ? r.get("event") : record;
                    changed |= applyEvent(state, event, true);
                }
            }
            Map<?, ?> projection = Json.map(frame.get("projections"));
            Map<?, ?> values = projection == null ? null : Json.map(projection.get("values"));
            if (values != null) {
                Object status = values.get("status");
                Map<?, ?> statusMap = Json.map(status);
                if (statusMap != null) {
                    String kind = Json.string(statusMap.get("kind"));
                    if ("running".equals(kind) || "working".equals(kind)) state.running = true;
                }
            }
            return changed || !state.entries.isEmpty();
        }
        if ("event".equals(type)) return applyEvent(state, frame.get("event") != null ? frame.get("event") : frame, false);
        if ("assistant-stream".equals(type)) {
            Map<?, ?> inner = Json.map(frame.get("frame"));
            return inner != null && applyAssistant(state, inner);
        }
        return false;
    }

    private static boolean applyEvent(State state, Object rawEvent, boolean snapshot) {
        Map<?, ?> event = Json.map(rawEvent);
        if (event == null) return false;
        long seq = Json.longValue(event.get("seq"), -1);
        if (seq >= 0 && !state.seenSeqs.add(seq)) return false;
        String type = Json.string(event.get("type"));
        if (type == null) return false;
        Map<?, ?> data = Json.map(event.get("data"));
        if (data == null) data = Json.map(event);

        if ("user/message".equals(type)) {
            Map<?, ?> source = Json.map(data.get("source"));
            String kind = source == null ? null : Json.string(source.get("kind"));
            if (source != null && kind != null && !"user".equals(kind) && !"retry".equals(kind)) return false;
            String text = contentText(data.get("content"), false);
            if (text.isEmpty()) return false;
            add(state, USER, seq, text);
            return true;
        }
        if ("assistant/message".equals(type)) {
            Map<?, ?> message = Json.map(data.get("message"));
            Object content = message == null ? data.get("content") : message.get("content");
            String text = contentText(content, false);
            String reason = contentText(content, true);
            boolean changed = false;
            // Replace the ephemeral stream with the durable assistant entry.
            if (!state.streaming.isEmpty()) {
                for (Entry streamed : state.streaming.values()) state.entries.remove(streamed);
                state.streaming.clear();
                changed = true;
            }
            if (!reason.isEmpty()) { add(state, THINKING, seq, reason); changed = true; }
            if (!text.isEmpty()) {
                add(state, ASSISTANT, seq, text);
                changed = true;
            }
            List<?> blocks = Json.list(content);
            if (blocks != null) {
                for (Object block : blocks) {
                    Map<?, ?> b = Json.map(block);
                    if (b == null || !"tool-call".equals(Json.string(b.get("type")))) continue;
                    String name = Json.string(b.get("name"));
                    if (name == null) name = "tool";
                    String args = Json.string(b.get("arguments"));
                    addTool(state, seq, String.valueOf(b.get("id")), name, preview(args));
                    changed = true;
                }
            }
            return changed;
        }
        if ("tool/call".equals(type)) {
            String name = Json.string(data.get("name"));
            if (name == null) name = "tool";
            String args = data.get("arguments") instanceof String ? (String) data.get("arguments") : safeWrite(data.get("arguments"));
            addTool(state, seq, String.valueOf(data.get("callId")), name, preview(args));
            return true;
        }
        if ("tool/result".equals(type)) {
            Map<?, ?> message = Json.map(data.get("message"));
            String callId = message == null ? null : Json.string(message.get("toolCallId"));
            Entry entry = callId == null ? null : state.tools.get(callId);
            String result = message == null ? "" : contentText(message.get("content"), false);
            if (entry == null) {
                addTool(state, seq, callId, "result", preview(result));
            } else if (!result.isEmpty()) {
                entry.text = bound(entry.text + (entry.text.isEmpty() ? "" : "\n") + preview(result));
            }
            return true;
        }
        if ("turn/start".equals(type)) {
            if (!state.running) { state.running = true; return true; }
            return false;
        }
        if ("turn/end".equals(type)) {
            if (state.running) { state.running = false; return true; }
            return false;
        }
        if (type.contains("error") && !snapshot) {
            String text = textFromError(data);
            if (!text.isEmpty()) { add(state, ERROR, seq, text); return true; }
        }
        return false;
    }

    private static boolean applyAssistant(State state, Map<?, ?> frame) {
        String type = Json.string(frame.get("type"));
        String attempt = Json.string(frame.get("attemptId"));
        if (attempt == null) attempt = "";
        if ("start".equals(type)) {
            Entry entry = new Entry(ASSISTANT, -1, "");
            entry.streaming = true;
            entry.name = attempt;
            synchronized (state) {
                state.streaming.put(attempt, entry);
                state.running = true;
                add(state, entry);
            }
            return true;
        }
        Entry entry = null;
        synchronized (state) { entry = state.streaming.get(attempt); }
        if ("chunk".equals(type)) {
            Map<?, ?> chunk = Json.map(frame.get("chunk"));
            if (chunk == null) return false;
            String chunkType = Json.string(chunk.get("type"));
            String text = Json.string(chunk.get("text"));
            boolean thinking = "reasoning-delta".equals(chunkType);
            if (!"text-delta".equals(chunkType) && !thinking) return false;
            if (text == null || text.isEmpty()) return false;
            synchronized (state) {
                if (entry == null) {
                    entry = new Entry(thinking ? THINKING : ASSISTANT, -1, "");
                    entry.streaming = true;
                    entry.name = attempt;
                    state.streaming.put(attempt, entry);
                    add(state, entry);
                }
                entry.text = bound(entry.text + text);
            }
            return true;
        }
        if ("end".equals(type)) {
            synchronized (state) {
                if (entry != null) {
                    boolean empty = entry.text.isEmpty();
                    entry.streaming = false;
                    if (empty) state.entries.remove(entry);
                    state.streaming.remove(attempt);
                    if (state.streaming.isEmpty()) state.running = false;
                    return true;
                }
            }
        }
        return false;
    }

    private static void add(State state, int kind, long seq, String text) {
        synchronized (state) {
            if (state.entries.size() >= MAX_ENTRIES) state.entries.remove(0);
            state.entries.add(new Entry(kind, seq, text));
        }
    }

    private static void add(State state, Entry entry) {
        if (state.entries.size() >= MAX_ENTRIES) state.entries.remove(0);
        state.entries.add(entry);
    }

    private static void addTool(State state, long seq, String callId, String name, String args) {
        Entry entry = new Entry(TOOL, seq, args == null ? "" : args);
        entry.name = name == null ? "tool" : name;
        synchronized (state) {
            state.entries.add(entry);
            while (state.entries.size() > MAX_ENTRIES) state.entries.remove(0);
            if (callId != null && !"null".equals(callId)) state.tools.put(callId, entry);
        }
    }

    private static String contentText(Object content, boolean reasoning) {
        StringBuilder out = new StringBuilder();
        List<?> blocks = Json.list(content);
        if (blocks == null) {
            if (content instanceof String) return (String) content;
            return "";
        }
        for (Object raw : blocks) {
            Map<?, ?> block = Json.map(raw);
            if (block == null) continue;
            String type = Json.string(block.get("type"));
            if (reasoning) {
                if (!"reasoning".equals(type)) continue;
            } else if (!"text".equals(type)) {
                continue;
            }
            String text = Json.string(block.get("text"));
            if (text == null || text.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(text);
        }
        return bound(out.toString());
    }

    private static String safeWrite(Object value) {
        if (value == null) return "";
        try { return Json.write(value); } catch (RuntimeException bad) { return ""; }
    }

    private static String preview(String args) {
        if (args == null) return "";
        return args.length() <= TOOL_PREVIEW ? args : args.substring(0, TOOL_PREVIEW) + "…";
    }

    private static String textFromError(Map<?, ?> data) {
        for (String key : new String[] {"message", "error", "reason"}) {
            Object value = data.get(key);
            if (value instanceof String) return bound((String) value);
            Map<?, ?> map = Json.map(value);
            if (map != null) {
                String message = Json.string(map.get("message"));
                if (message != null) return bound(message);
                String code = Json.string(map.get("code"));
                if (code != null) return bound(code);
            }
        }
        return "";
    }
}
