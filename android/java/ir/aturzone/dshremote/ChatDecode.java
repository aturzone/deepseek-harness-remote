package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns DSH {@code session/follow} frames into a small harness-neutral transcript. Pure Java, bounded, and tolerant
 * of unknown event kinds. It never logs message text. A {@link State} belongs to one thread or one lock; the
 * {@link View} of it can go anywhere.
 */
final class ChatDecode {
    static final int USER = 1;
    static final int ASSISTANT = 2;
    static final int THINKING = 3;
    static final int TOOL = 4;
    static final int ERROR = 5;
    /** A remark about the turn, such as "Stopped". */
    static final int NOTE = 6;

    static final int MAX_ENTRIES = 300;
    static final int MAX_TEXT = 64 * 1024;
    static final int TOOL_PREVIEW = 400;
    /** Limits of {@link Input}, and how many tools can wait at a time. */
    static final int MAX_COMMAND = 8_000;
    static final int MAX_REST = 4_000;
    static final int MAX_INPUTS = 40;

    /** The argument of a tool that says most about the call, in this order. */
    private static final String[] TOOL_KEYS = {"command", "cmd", "file_path", "filePath", "path", "pattern", "query",
            "url", "description", "prompt", "name"};

    /** One row. It never changes: an update puts another entry with the same id in its place. */
    static final class Entry {
        /** Stays the same from the first streamed word to the saved message. Never empty. */
        final String id;
        final int kind;
        final long seq;
        final String text;
        /** The name of a tool, otherwise empty. */
        final String name;
        /** The result of a tool, otherwise empty. */
        final String result;
        /** More of this row is on its way: an answer that is written, or a tool that runs. */
        final boolean streaming;
        final boolean failed;
        /** The id that the client gave to this prompt, or empty. */
        final String request;

        private Entry(String id, int kind, long seq, String text, String name, String result, boolean streaming,
                boolean failed, String request) {
            this.id = id;
            this.kind = kind;
            this.seq = seq;
            this.text = bound(text);
            this.name = name;
            this.result = result;
            this.streaming = streaming;
            this.failed = failed;
            this.request = request;
        }

        static Entry of(String id, int kind, long seq, String text) {
            return new Entry(id, kind, seq, text, "", "", false, false, "");
        }

        static Entry saved(String id, int kind, long seq, String text, String name, String result, boolean failed,
                String request) {
            return new Entry(id, kind, seq, text, name, result, false, failed, request);
        }

        private Entry with(String next, boolean live) {
            return new Entry(id, kind, seq, next, name, result, live, failed, request);
        }

        private Entry answered(String output, boolean bad) {
            return new Entry(id, kind, seq, text, name, output, false, bad, request);
        }
    }

    /** What a tool call that has no result yet is going to do, for the user who has to approve it. */
    static final class Input {
        /** The shell command as it is, or empty. */
        final String command;
        /** Every other argument: a name and a JSON value on each line, so that no value can look like another one. */
        final String rest;
        final boolean cut;

        private Input(String command, String rest) {
            String line = PageText.visible(command);
            String more = PageText.visible(rest);
            this.command = ChatDecode.cut(line, MAX_COMMAND);
            this.rest = ChatDecode.cut(more, MAX_REST);
            this.cut = line.length() > MAX_COMMAND || more.length() > MAX_REST;
        }

        static Input of(Object arguments) {
            Object value = parsed(arguments);
            Map<?, ?> map = Json.map(value);
            if (map == null) return new Input(value instanceof String ? (String) value : "", value == null || value instanceof String
                    ? "" : Json.write(value));
            String main = map.get("command") instanceof String ? "command" : map.get("cmd") instanceof String ? "cmd" : "";
            StringBuilder rest = new StringBuilder();
            for (Map.Entry<?, ?> field : map.entrySet()) {
                if (main.equals(field.getKey())) continue;
                if (rest.length() > 0) rest.append('\n');
                rest.append(String.valueOf(field.getKey()).replace('\n', ' ')).append(": ").append(Json.write(field.getValue()));
            }
            return new Input(main.isEmpty() ? "" : (String) map.get(main), rest.toString());
        }
    }

    /** A transcript at one moment. */
    static final class View {
        static final View EMPTY = new View(Collections.emptyList(), false, false, Collections.emptySet());

        final List<Entry> entries;
        final boolean running;
        /** The session has older messages that this window leaves out. */
        final boolean more;
        /** Prompts that the server holds and has not shown to the model yet. */
        final Set<String> queued;
        /** The input of each tool call that has no result yet. */
        final Map<String, Input> inputs;

        View(List<Entry> entries, boolean running, boolean more, Set<String> queued) {
            this(entries, running, more, queued, Collections.emptyMap());
        }

        View(List<Entry> entries, boolean running, boolean more, Set<String> queued, Map<String, Input> inputs) {
            this.entries = entries;
            this.running = running;
            this.more = more;
            this.queued = queued;
            this.inputs = inputs;
        }
    }

    static final class State {
        private final List<Entry> entries = new ArrayList<>();
        private final Set<Long> seenSeqs = new HashSet<>();
        /** The entry id of each tool call. */
        private final Map<String, String> tools = new HashMap<>();
        private final Map<String, Input> inputs = new LinkedHashMap<>();
        private Set<String> queued = Collections.emptySet();
        private boolean more;
        /** The answer that is being written, or null. */
        private String attempt;
        private long nextIndex;
        private String thinkingId;
        private String answerId;
        private int minted;
        boolean running;
        long cursor = -1;

        List<Entry> entries() { return entries; }

        View view() { return new View(new ArrayList<>(entries), running, more, queued, new HashMap<>(inputs)); }

        private int find(String id) {
            if (id == null) return -1;
            for (int i = entries.size() - 1; i >= 0; i--) if (entries.get(i).id.equals(id)) return i;
            return -1;
        }

        private void add(Entry entry) {
            if (entries.size() >= MAX_ENTRIES) {
                entries.remove(0);
                more = true;
            }
            entries.add(entry);
        }

        private boolean remove(String id) {
            int at = find(id);
            if (at >= 0) entries.remove(at);
            return at >= 0;
        }

        private void clear() {
            entries.clear();
            seenSeqs.clear();
            tools.clear();
            inputs.clear();
            queued = Collections.emptySet();
            more = false;
            attempt = null;
            thinkingId = null;
            answerId = null;
            running = false;
            cursor = -1;
        }
    }

    private ChatDecode() {}

    static String bound(String text) { return cut(text, MAX_TEXT); }

    /** At most {@code limit} characters, and never half of a surrogate pair. */
    static String cut(String text, int limit) {
        if (text == null) return "";
        if (text.length() <= limit) return text;
        int end = Character.isHighSurrogate(text.charAt(limit - 1)) ? limit - 1 : limit;
        return text.substring(0, end) + "…";
    }

    /** Apply one item value from the {@code session/follow} stream. Returns whether the view changed. */
    static boolean apply(State state, Object value) {
        Map<?, ?> frame = value == null ? null : Json.map(value);
        String type = frame == null ? null : Json.string(frame.get("type"));
        if (type == null) return false;
        switch (type) {
            case "snapshot": return snapshot(state, frame);
            case "event": return event(state, frame.get("event"), false);
            case "assistant-stream": return stream(state, Json.map(frame.get("frame")));
            default: return false;
        }
    }

    private static boolean snapshot(State state, Map<?, ?> frame) {
        state.clear();
        state.cursor = Json.longValue(frame.get("cursor"), -1);
        List<?> records = Json.list(frame.get("records"));
        boolean turns = false;
        boolean work = false;
        if (records != null) {
            for (Object record : records) {
                Map<?, ?> entry = Json.map(record);
                Map<?, ?> event = entry == null ? null : Json.map(entry.get("event"));
                if (event == null) continue;
                String type = String.valueOf(event.get("type"));
                turns |= type.startsWith("turn/");
                work |= type.startsWith("step/") || type.startsWith("tool/") || type.startsWith("assistant/");
                event(state, event, true);
            }
        }
        // The window of a long turn can start after the event that started the turn. DSH closes every turn that
        // stopped, so work without the end of a turn is still going on.
        if (!turns && work) state.running = true;
        state.more |= Boolean.TRUE.equals(frame.get("hasMore"));
        Map<?, ?> projections = Json.map(frame.get("projections"));
        Map<?, ?> values = projections == null ? null : Json.map(projections.get("values"));
        if (values != null) {
            Set<String> ids = new HashSet<>();
            Map<?, ?> admitting = Json.map(values.get("admitting"));
            requests(values.get("inbox"), ids, 0);
            if (admitting != null) requests(admitting.get("admitting"), ids, 0);
            state.queued = ids;
        }
        Map<?, ?> assistant = Json.map(frame.get("assistantStream"));
        Map<?, ?> active = assistant == null ? null : Json.map(assistant.get("activeAttempt"));
        if (active != null) resumeStream(state, active);
        if (!state.running) settle(state);
        return true;
    }

    /** The compact form of an answer that was being written when the snapshot was made. */
    private static void resumeStream(State state, Map<?, ?> active) {
        begin(state, Json.string(active.get("attemptId")));
        List<?> parts = Json.list(active.get("stream"));
        if (parts != null) {
            for (Object part : parts) {
                Map<?, ?> run = Json.map(part);
                String type = run == null ? "" : String.valueOf(run.get("type"));
                if (type.equals("chunk")) {
                    chunk(state, Json.map(run.get("chunk")));
                } else if (type.equals("text-chunks") || type.equals("reasoning-chunks")) {
                    List<?> texts = Json.list(run.get("texts"));
                    StringBuilder all = new StringBuilder();
                    if (texts != null) for (Object text : texts) if (text instanceof String) all.append((String) text);
                    append(state, type.startsWith("reasoning"), all.toString());
                }
            }
        }
        state.nextIndex = Json.longValue(active.get("nextIndex"), 0);
    }

    /** Collect the client's ids of the prompts anywhere in a projection. */
    private static void requests(Object value, Set<String> out, int depth) {
        if (depth > 6) return;
        if (Json.list(value) != null) {
            for (Object item : Json.list(value)) requests(item, out, depth + 1);
            return;
        }
        Map<?, ?> map = Json.map(value);
        if (map == null) return;
        if (map.get("rpcId") instanceof String) out.add((String) map.get("rpcId"));
        for (Object item : map.values()) requests(item, out, depth + 1);
    }

    private static boolean event(State state, Object raw, boolean snapshot) {
        Map<?, ?> event = Json.map(raw);
        String type = event == null ? null : Json.string(event.get("type"));
        if (type == null) return false;
        long seq = Json.longValue(event.get("seq"), -1);
        if (seq >= 0 && !state.seenSeqs.add(seq)) return false;
        state.cursor = Math.max(state.cursor, seq);
        Map<?, ?> data = Json.map(event.get("data"));
        if (data == null) return false;
        // A replacement changes what the model reads, not what was said, so the rows stay.
        Map<?, ?> placed = Json.map(event.get("surfaceOp"));
        if (placed != null && "replace".equals(placed.get("op"))) return false;
        String id = seq >= 0 ? Long.toString(seq) : "x" + state.minted++;
        switch (type) {
            case "user/message": return user(state, id, seq, data);
            case "assistant/message": return assistant(state, id, seq, data);
            case "assistant/attempt": return discard(state);
            case "tool/call": {
                Object arguments = data.get("arguments");
                return tool(state, id, seq, Json.string(data.get("callId")), Json.string(data.get("name")), arguments);
            }
            case "tool/result": return result(state, id, seq, data);
            case "turn/start": {
                boolean changed = !state.running;
                state.running = true;
                return changed;
            }
            case "turn/end": return end(state, id, seq, data);
            case "compaction/end":
                if (data.get("error") != null) return false;
                state.add(Entry.of(id, NOTE, seq, "Earlier messages were summarized for the model"));
                return true;
            default:
                if (snapshot || !type.contains("error")) return false;
                String text = errorText(data);
                if (text.isEmpty()) return false;
                state.add(Entry.of(id, ERROR, seq, text));
                return true;
        }
    }

    private static boolean user(State state, String id, long seq, Map<?, ?> data) {
        Map<?, ?> source = Json.map(data.get("source"));
        String kind = source == null ? null : Json.string(source.get("kind"));
        if (kind != null && !kind.equals("user") && !kind.equals("retry")) return false;
        String text = contentText(data.get("content"), "text");
        if (text.trim().isEmpty()) return false;
        String request = source == null ? null : Json.string(source.get("rpcId"));
        state.add(new Entry(id, USER, seq, text, "", "", false, false, request == null ? "" : request));
        return true;
    }

    /** The saved message takes the place of the streamed one and keeps its row ids. */
    private static boolean assistant(State state, String id, long seq, Map<?, ?> data) {
        Map<?, ?> message = Json.map(data.get("message"));
        Object content = message == null ? data.get("content") : message.get("content");
        String thinkingId = state.thinkingId;
        String answerId = state.answerId;
        boolean changed = discard(state);
        String thinking = contentText(content, "reasoning");
        if (!thinking.trim().isEmpty()) {
            state.add(Entry.of(thinkingId == null ? id + "t" : thinkingId, THINKING, seq, thinking));
            changed = true;
        }
        String text = contentText(content, "text");
        if (!text.trim().isEmpty()) {
            state.add(Entry.of(answerId == null ? id : answerId, ASSISTANT, seq, text));
            changed = true;
        }
        List<?> blocks = Json.list(content);
        if (blocks == null) return changed;
        int number = 0;
        for (Object raw : blocks) {
            Map<?, ?> block = Json.map(raw);
            if (block == null || !"tool-call".equals(block.get("type"))) continue;
            changed |= tool(state, id + "c" + number++, seq, Json.string(block.get("id")), Json.string(block.get("name")),
                    block.get("arguments"));
        }
        return changed;
    }

    /** A call is in the message and in an event of its own. Both are one row. */
    private static boolean tool(State state, String id, long seq, String callId, String name, Object arguments) {
        if (callId != null && state.tools.containsKey(callId)) return false;
        state.add(new Entry(id, TOOL, seq, summary(arguments), name == null || name.isEmpty() ? "tool" : name, "", true,
                false, ""));
        if (callId != null) {
            state.tools.put(callId, id);
            state.inputs.put(callId, Input.of(arguments));
            if (state.inputs.size() > MAX_INPUTS) state.inputs.remove(state.inputs.keySet().iterator().next());
        }
        return true;
    }

    private static boolean result(State state, String id, long seq, Map<?, ?> data) {
        Map<?, ?> message = Json.map(data.get("message"));
        if (message == null) return false;
        String callId = Json.string(message.get("toolCallId"));
        String output = cut(contentText(message.get("content"), "text").trim(), TOOL_PREVIEW);
        boolean failed = data.get("error") != null || Boolean.TRUE.equals(message.get("isError"));
        if (callId != null) state.inputs.remove(callId);
        int at = state.find(callId == null ? null : state.tools.get(callId));
        if (at < 0) {
            state.add(new Entry(id, TOOL, seq, "", "tool", output, false, failed, ""));
            if (callId != null) state.tools.put(callId, id);
        } else {
            state.entries.set(at, state.entries.get(at).answered(output, failed));
        }
        return true;
    }

    private static boolean end(State state, String id, long seq, Map<?, ?> data) {
        boolean changed = state.running;
        state.running = false;
        changed |= discard(state);
        changed |= settle(state);
        Map<?, ?> reason = Json.map(data.get("reason"));
        String kind = reason == null ? "" : String.valueOf(reason.get("kind"));
        String note = "";
        switch (kind) {
            case "error": {
                String text = errorText(reason);
                state.add(Entry.of(id, ERROR, seq, text.isEmpty() ? "The turn failed" : text));
                return true;
            }
            case "aborted": note = "Stopped"; break;
            case "blocked": note = "The turn was blocked"; break;
            case "max-tokens": note = "The answer reached the length limit"; break;
            case "interrupted": note = "The harness stopped before this turn ended"; break;
            default: break;
        }
        if (note.isEmpty()) return changed;
        state.add(Entry.of(id, NOTE, seq, note));
        return true;
    }

    /** No tool runs after its turn. */
    private static boolean settle(State state) {
        boolean changed = false;
        for (int i = 0; i < state.entries.size(); i++) {
            Entry entry = state.entries.get(i);
            if (!entry.streaming) continue;
            state.entries.set(i, entry.with(entry.text, false));
            changed = true;
        }
        return changed;
    }

    private static boolean stream(State state, Map<?, ?> frame) {
        String type = frame == null ? null : Json.string(frame.get("type"));
        String attempt = type == null ? null : Json.string(frame.get("attemptId"));
        if (attempt == null) return false;
        if (type.equals("start")) {
            discard(state);
            begin(state, attempt);
            return true;
        }
        // The saved message can arrive before the last frames of its stream.
        if (!attempt.equals(state.attempt)) return false;
        if (type.equals("chunk")) {
            long index = Json.longValue(frame.get("index"), -1);
            if (index >= 0 && index < state.nextIndex) return false;
            if (index >= 0) state.nextIndex = index + 1;
            return chunk(state, Json.map(frame.get("chunk")));
        }
        if (!type.equals("end")) return false;
        Map<?, ?> outcome = Json.map(frame.get("outcome"));
        // Keep the text until the saved message replaces it. Any other outcome has no message.
        if (outcome != null && "assistant/message".equals(outcome.get("eventType"))) return false;
        return discard(state);
    }

    private static void begin(State state, String attempt) {
        state.attempt = attempt == null ? "" : attempt;
        state.nextIndex = 0;
        state.running = true;
    }

    private static boolean chunk(State state, Map<?, ?> chunk) {
        String type = chunk == null ? "" : String.valueOf(chunk.get("type"));
        boolean thinking = type.equals("reasoning-delta");
        return (thinking || type.equals("text-delta")) && append(state, thinking, Json.string(chunk.get("text")));
    }

    private static boolean append(State state, boolean thinking, String text) {
        if (text == null || text.isEmpty()) return false;
        int at = state.find(thinking ? state.thinkingId : state.answerId);
        if (at >= 0) {
            Entry entry = state.entries.get(at);
            if (entry.text.length() >= MAX_TEXT) return false;
            state.entries.set(at, entry.with(entry.text + text, true));
            return true;
        }
        String id = "s" + state.minted++;
        if (thinking) state.thinkingId = id;
        else {
            // The answer has begun, so the thinking is complete.
            int thought = state.find(state.thinkingId);
            if (thought >= 0) state.entries.set(thought, state.entries.get(thought).with(state.entries.get(thought).text, false));
            state.answerId = id;
        }
        state.add(new Entry(id, thinking ? THINKING : ASSISTANT, -1, text, "", "", true, false, ""));
        return true;
    }

    /** Remove the rows of the answer that is being written. */
    private static boolean discard(State state) {
        boolean changed = state.remove(state.thinkingId) | state.remove(state.answerId);
        state.attempt = null;
        state.thinkingId = null;
        state.answerId = null;
        return changed;
    }

    private static String contentText(Object content, String wanted) {
        List<?> blocks = Json.list(content);
        if (blocks == null) return content instanceof String && wanted.equals("text") ? (String) content : "";
        StringBuilder out = new StringBuilder();
        for (Object raw : blocks) {
            Map<?, ?> block = Json.map(raw);
            if (block == null) continue;
            String type = String.valueOf(block.get("type"));
            String text = type.equals(wanted) ? Json.string(block.get("text")) : null;
            if (wanted.equals("text") && type.equals("image")) text = "[Image]";
            if (wanted.equals("text") && type.equals("file")) text = "[File]";
            if (text == null || text.isEmpty()) continue;
            if (out.length() > 0) out.append('\n');
            out.append(text);
        }
        return out.toString();
    }

    /** Arguments can be JSON, or JSON in a text. */
    private static Object parsed(Object arguments) {
        if (!(arguments instanceof String)) return arguments;
        try {
            return Json.parse((String) arguments);
        } catch (Json.ParseException text) {
            return arguments;
        }
    }

    /** One line that says what a tool call does. */
    private static String summary(Object arguments) {
        Object value = parsed(arguments);
        Map<?, ?> map = Json.map(value);
        if (map != null) {
            if (map.isEmpty()) return "";
            for (String key : TOOL_KEYS) {
                Object said = map.get(key);
                if (said instanceof String && !((String) said).trim().isEmpty()) return cut(((String) said).trim(), TOOL_PREVIEW);
            }
        }
        if (value == null) return "";
        return cut(value instanceof String ? ((String) value).trim() : Json.write(value), TOOL_PREVIEW);
    }

    private static String errorText(Map<?, ?> data) {
        for (String key : new String[] {"message", "error", "reason"}) {
            Object value = data.get(key);
            if (value instanceof String) return bound((String) value);
            Map<?, ?> map = Json.map(value);
            if (map == null) continue;
            String message = Json.string(map.get("message"));
            if (message != null && !message.isEmpty()) return bound(message);
            String code = Json.string(map.get("code"));
            if (code != null) return bound(code);
        }
        return "";
    }
}
