package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure formatting and parsing for the voice events and state of {@link VoiceController}.
 *
 * <p>No Android classes are used, so the state line, level bytes, transcript events and history
 * record rules run on a plain host JVM. Event payloads follow Contract.java: ON_VOICE carries one
 * tab-separated key=value state line, ON_VOICE_LEVEL carries exactly 32 level bytes, and
 * ON_VOICE_TEXT carries {@code partial|final\ntext}.
 */
final class VoiceEvents {
    private VoiceEvents() {}

    static final int LEVEL_BARS = 32;
    static final int HISTORY_LIMIT = 50;
    static final String STATE_VERSION = "V1";

    static final String PHASE_IDLE = "idle";
    static final String PHASE_LOADING = "loading";
    static final String PHASE_LISTENING = "listening";
    static final String PHASE_PAUSED = "paused";
    static final String PHASE_FINISHING = "finishing";
    static final String PHASE_ERROR = "error";
    static final String PHASE_DISABLED = "disabled";

    static final String PACK_ABSENT = "absent";
    static final String PACK_PARTIAL = "partial";
    static final String PACK_READY = "ready";

    static final String OP_NONE = "none";
    static final String OP_DOWNLOAD = "download";
    static final String OP_IMPORT = "import";
    static final String OP_DELETE = "delete";

    static final String DELIVERED_NONE = "none";
    static final String DELIVERED_INSERTED = "inserted";
    static final String DELIVERED_CLIPBOARD = "clipboard";

    static final String NOTICE_NONE = "none";
    static final String NOTICE_GUARD = "guard";
    static final String NOTICE_PERMISSION = "permission-denied";
    static final String NOTICE_BUSY = "mic-busy";
    static final String NOTICE_NO_SOUND = "no-sound";
    static final String NOTICE_CONSENT = "consent-required";
    static final String NOTICE_MODEL_MISSING = "model-missing";
    static final String NOTICE_MODEL_INVALID = "model-invalid";
    static final String NOTICE_DOWNLOAD_FAILED = "download-failed";
    static final String NOTICE_HASH_MISMATCH = "hash-mismatch";
    static final String NOTICE_IMPORT_FAILED = "import-failed";
    static final String NOTICE_DOWNLOAD_DONE = "download-ok";
    static final String NOTICE_IMPORT_DONE = "import-ok";
    static final String NOTICE_DELETED = "deleted";
    static final String NOTICE_INSERTED = "inserted";
    static final String NOTICE_CLIPBOARD = "clipboard";
    static final String NOTICE_LIMIT = "limit";
    static final String NOTICE_ERROR = "error";
    static final String NOTICE_HISTORY_MISSING = "history-missing";
    static final String NOTICE_BUSY_RECORDING = "recording";
    static final String NOTICE_NETWORK = "network";
    static final String NOTICE_IO = "io";
    static final String NOTICE_CANCELLED = "cancelled";
    static final String NOTICE_ENGINE = "engine-unavailable";
    static final String NOTICE_NO_SPACE = "no-space";
    static final String NOTICE_WRONG_PACK = "wrong-pack";

    /** One ON_VOICE state line. Fields are limited to codes, ids, counts and booleans. */
    static final class State {
        String phase = PHASE_IDLE;
        String lang = "fa";
        boolean loaded;
        boolean consent;
        boolean library = true;
        String packFa = PACK_ABSENT;
        String packEn = PACK_ABSENT;
        boolean vad;
        boolean guard;
        String op = OP_NONE;
        String pack = "";
        int progress = -1;
        String notice = NOTICE_NONE;
        String delivered = DELIVERED_NONE;
        int history;

        String format() {
            return STATE_VERSION
                    + "\tstate=" + clean(phase)
                    + "\tlang=" + clean(lang)
                    + "\tloaded=" + bit(loaded)
                    + "\tconsent=" + bit(consent)
                    + "\tlib=" + bit(library)
                    + "\tfa=" + clean(packFa)
                    + "\ten=" + clean(packEn)
                    + "\tvad=" + bit(vad)
                    + "\tguard=" + bit(guard)
                    + "\top=" + clean(op)
                    + "\tpack=" + clean(pack)
                    + "\tprogress=" + progress
                    + "\tnotice=" + clean(notice)
                    + "\tdelivered=" + clean(delivered)
                    + "\thist=" + history;
        }

        static State parse(String line) {
            if (line == null) return null;
            String[] fields = line.split("\t", -1);
            if (fields.length == 0 || !STATE_VERSION.equals(fields[0])) return null;
            State state = new State();
            for (int i = 1; i < fields.length; i++) {
                String field = fields[i];
                int at = field.indexOf('=');
                if (at <= 0) continue;
                String key = field.substring(0, at);
                String value = field.substring(at + 1);
                switch (key) {
                    case "state":
                        state.phase = value;
                        break;
                    case "lang":
                        state.lang = value;
                        break;
                    case "loaded":
                        state.loaded = "1".equals(value);
                        break;
                    case "consent":
                        state.consent = "1".equals(value);
                        break;
                    case "lib":
                        state.library = "1".equals(value);
                        break;
                    case "fa":
                        state.packFa = value;
                        break;
                    case "en":
                        state.packEn = value;
                        break;
                    case "vad":
                        state.vad = "1".equals(value);
                        break;
                    case "guard":
                        state.guard = "1".equals(value);
                        break;
                    case "op":
                        state.op = value;
                        break;
                    case "pack":
                        state.pack = value;
                        break;
                    case "progress":
                        try {
                            state.progress = Integer.parseInt(value);
                        } catch (NumberFormatException ignored) {
                            state.progress = -1;
                        }
                        break;
                    case "notice":
                        state.notice = value;
                        break;
                    case "delivered":
                        state.delivered = value;
                        break;
                    case "hist":
                        try {
                            state.history = Math.max(0, Integer.parseInt(value));
                        } catch (NumberFormatException ignored) {
                            state.history = 0;
                        }
                        break;
                    default:
                        break;
                }
            }
            return state;
        }

        State copy() {
            State copy = new State();
            copy.phase = phase;
            copy.lang = lang;
            copy.loaded = loaded;
            copy.consent = consent;
            copy.library = library;
            copy.packFa = packFa;
            copy.packEn = packEn;
            copy.vad = vad;
            copy.guard = guard;
            copy.op = op;
            copy.pack = pack;
            copy.progress = progress;
            copy.notice = notice;
            copy.delivered = delivered;
            copy.history = history;
            return copy;
        }

        private static String bit(boolean value) {
            return value ? "1" : "0";
        }
    }

    /** Parsed ON_VOICE_TEXT payload. */
    static final class Text {
        final boolean finalText;
        final String text;

        Text(boolean finalText, String text) {
            this.finalText = finalText;
            this.text = text == null ? "" : text;
        }
    }

    static String formatText(boolean finalText, String text) {
        return (finalText ? "final" : "partial") + "\n" + (text == null ? "" : text);
    }

    static Text parseText(String payload) {
        if (payload == null) return null;
        int at = payload.indexOf('\n');
        if (at < 0) return null;
        String kind = payload.substring(0, at);
        boolean finalText;
        if ("final".equals(kind)) {
            finalText = true;
        } else if ("partial".equals(kind)) {
            finalText = false;
        } else {
            return null;
        }
        return new Text(finalText, payload.substring(at + 1));
    }

    /** Clamp bars to 0..255, pad missing bars with 0 and return exactly {@link #LEVEL_BARS} bytes. */
    static byte[] formatLevels(int[] bars) {
        byte[] out = new byte[LEVEL_BARS];
        if (bars == null) return out;
        int count = Math.min(bars.length, LEVEL_BARS);
        for (int i = 0; i < count; i++) {
            int value = bars[i];
            if (value < 0) value = 0;
            if (value > 255) value = 255;
            out[i] = (byte) value;
        }
        return out;
    }

    /** Scale floats in 0..1 to 32 level bytes, clamping values outside the range. */
    static byte[] levelsFromFloats(float[] levels) {
        byte[] out = new byte[LEVEL_BARS];
        if (levels == null) return out;
        int count = Math.min(levels.length, LEVEL_BARS);
        for (int i = 0; i < count; i++) {
            float value = levels[i];
            if (Float.isNaN(value) || value <= 0.0f) {
                out[i] = 0;
            } else if (value >= 1.0f) {
                out[i] = (byte) 255;
            } else {
                out[i] = (byte) Math.round(value * 255.0f);
            }
        }
        return out;
    }

    static byte[] copyLevels(byte[] payload) {
        if (payload == null || payload.length != LEVEL_BARS) {
            throw new IllegalArgumentException("ON_VOICE_LEVEL needs exactly 32 bytes");
        }
        byte[] copy = new byte[LEVEL_BARS];
        System.arraycopy(payload, 0, copy, 0, LEVEL_BARS);
        return copy;
    }

    private static String clean(String value) {
        if (value == null) return "";
        if (value.length() > 64) value = value.substring(0, 64);
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            out.append(c == '\t' || c == '\n' || c == '\r' || c == '=' ? '_' : c);
        }
        return out.toString();
    }

    /**
     * Folds tinyasr JSON events into committed and partial text.
     *
     * <p>Handles live session events ({@code commit}, {@code replace}, {@code partial} with
     * {@code open}/{@code tail}, {@code eou}) and recorded file pieces (arrays of word objects).
     * A word with {@code join:true} has no space before it; newline words keep their line breaks.
     */
    static final class Transcript {
        private StringBuilder committed = new StringBuilder();
        private String partial;

        void reset() {
            committed = new StringBuilder();
            partial = null;
        }

        String committed() {
            return committed.toString();
        }

        /** Text to show above the waveform: the active partial when present, else committed text. */
        String preview() {
            return partial != null ? partial : committed.toString();
        }

        boolean hasPartial() {
            return partial != null;
        }

        String finishText() {
            partial = null;
            return normalizeFinal(committed.toString());
        }

        /** Apply one JSON array of live events. Returns false and changes nothing on bad JSON. */
        boolean consume(String json) {
            if (json == null || json.trim().isEmpty()) return true;
            Object parsed;
            try {
                parsed = new Json(json).parse();
            } catch (RuntimeException bad) {
                return false;
            }
            if (!(parsed instanceof List)) return false;
            String oldCommitted = committed.toString();
            String oldPartial = partial;
            @SuppressWarnings("unchecked")
            List<Object> events = (List<Object>) parsed;
            try {
                for (Object raw : events) {
                    if (!(raw instanceof java.util.Map)) continue;
                    @SuppressWarnings("unchecked")
                    java.util.Map<String, Object> event = (java.util.Map<String, Object>) raw;
                    Object type = event.get("type");
                    if (!(type instanceof String)) continue;
                    switch ((String) type) {
                        case "commit": {
                            List<Object> words = wordsOf(event.get("words"));
                            if (words != null) {
                                for (Object word : words) appendWord(committed, word);
                            }
                            partial = null;
                            break;
                        }
                        case "replace": {
                            committed = new StringBuilder();
                            List<Object> words = wordsOf(event.get("words"));
                            if (words != null) {
                                for (Object word : words) appendWord(committed, word);
                            }
                            partial = null;
                            break;
                        }
                        case "partial": {
                            StringBuilder shown = new StringBuilder(committed);
                            List<Object> open = wordsOf(event.get("open"));
                            List<Object> tail = wordsOf(event.get("tail"));
                            if (open != null) {
                                for (Object word : open) appendWord(shown, word);
                            }
                            if (tail != null) {
                                for (Object word : tail) appendWord(shown, word);
                            }
                            partial = shown.toString();
                            break;
                        }
                        case "eou":
                        default:
                            break;
                    }
                }
            } catch (RuntimeException bad) {
                committed = new StringBuilder(oldCommitted);
                partial = oldPartial;
                return false;
            }
            return true;
        }

        /** Apply one JSON array of file words returned by tinyasr_file_next. */
        boolean consumeFileWords(String json) {
            if (json == null || json.trim().isEmpty()) return true;
            Object parsed;
            try {
                parsed = new Json(json).parse();
            } catch (RuntimeException bad) {
                return false;
            }
            if (!(parsed instanceof List)) return false;
            String oldCommitted = committed.toString();
            @SuppressWarnings("unchecked")
            List<Object> words = (List<Object>) parsed;
            try {
                for (Object word : words) appendWord(committed, word);
            } catch (RuntimeException bad) {
                committed = new StringBuilder(oldCommitted);
                return false;
            }
            return true;
        }

        private static List<Object> wordsOf(Object value) {
            if (!(value instanceof List)) return null;
            @SuppressWarnings("unchecked")
            List<Object> words = (List<Object>) value;
            return words;
        }

        private static void appendWord(StringBuilder out, Object raw) {
            if (!(raw instanceof java.util.Map)) return;
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> word = (java.util.Map<String, Object>) raw;
            Object textValue = word.get("text");
            if (!(textValue instanceof String)) return;
            String text = (String) textValue;
            if (text.isEmpty()) return;
            boolean join = Boolean.TRUE.equals(word.get("join"));
            boolean needSpace = !join && out.length() > 0;
            if (needSpace) {
                char last = out.charAt(out.length() - 1);
                char first = text.charAt(0);
                if (last == '\n' || last == '\r' || last == ' ' || last == '\u00A0'
                        || first == '\n' || first == '\r' || first == ' ') {
                    needSpace = false;
                }
            }
            if (needSpace) out.append(' ');
            out.append(text);
        }

        private static String normalizeFinal(String value) {
            int start = 0;
            int end = value.length();
            while (start < end && isEdgeSpace(value.charAt(start))) start++;
            while (end > start && isEdgeSpace(value.charAt(end - 1))) end--;
            return value.substring(start, end);
        }

        private static boolean isEdgeSpace(char c) {
            return c == ' ' || c == '\t' || c == '\n' || c == '\r';
        }
    }

    /** Minimal JSON reader for the arrays tinyasr returns; no org.json or Android dependencies. */
    private static final class Json {
        private final String text;
        private int at;

        Json(String text) {
            this.text = text;
        }

        Object parse() {
            Object value = parseValue();
            skipSpace();
            if (at != text.length()) throw new IllegalArgumentException("trailing JSON");
            return value;
        }

        private Object parseValue() {
            skipSpace();
            if (at >= text.length()) throw new IllegalArgumentException("missing JSON value");
            char c = text.charAt(at);
            switch (c) {
                case '{':
                    return parseObject();
                case '[':
                    return parseArray();
                case '"':
                    return parseString();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return parseNumber();
            }
        }

        private java.util.Map<String, Object> parseObject() {
            at++;
            java.util.LinkedHashMap<String, Object> out = new java.util.LinkedHashMap<>();
            skipSpace();
            if (consume('}')) return out;
            while (true) {
                skipSpace();
                if (at >= text.length() || text.charAt(at) != '"') {
                    throw new IllegalArgumentException("expected object key");
                }
                String key = parseString();
                skipSpace();
                if (!consume(':')) throw new IllegalArgumentException("expected colon");
                out.put(key, parseValue());
                skipSpace();
                if (consume(',')) continue;
                if (consume('}')) return out;
                throw new IllegalArgumentException("expected object end");
            }
        }

        private List<Object> parseArray() {
            at++;
            List<Object> out = new ArrayList<>();
            skipSpace();
            if (consume(']')) return out;
            while (true) {
                out.add(parseValue());
                skipSpace();
                if (consume(',')) continue;
                if (consume(']')) return out;
                throw new IllegalArgumentException("expected array end");
            }
        }

        private String parseString() {
            if (!consume('"')) throw new IllegalArgumentException("expected quote");
            StringBuilder out = new StringBuilder();
            while (at < text.length()) {
                char c = text.charAt(at++);
                if (c == '"') return out.toString();
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (at >= text.length()) throw new IllegalArgumentException("unfinished escape");
                char escape = text.charAt(at++);
                switch (escape) {
                    case '"':
                        out.append('"');
                        break;
                    case '\\':
                        out.append('\\');
                        break;
                    case '/':
                        out.append('/');
                        break;
                    case 'b':
                        out.append('\b');
                        break;
                    case 'f':
                        out.append('\f');
                        break;
                    case 'n':
                        out.append('\n');
                        break;
                    case 'r':
                        out.append('\r');
                        break;
                    case 't':
                        out.append('\t');
                        break;
                    case 'u': {
                        if (at + 4 > text.length()) throw new IllegalArgumentException("short unicode escape");
                        int value = 0;
                        for (int i = 0; i < 4; i++) {
                            int digit = Character.digit(text.charAt(at++), 16);
                            if (digit < 0) throw new IllegalArgumentException("bad unicode escape");
                            value = (value << 4) | digit;
                        }
                        out.append((char) value);
                        break;
                    }
                    default:
                        throw new IllegalArgumentException("unknown escape");
                }
            }
            throw new IllegalArgumentException("unterminated string");
        }

        private Number parseNumber() {
            int start = at;
            if (consume('-')) {
                if (at >= text.length()) throw new IllegalArgumentException("bad number");
            }
            while (at < text.length()) {
                char c = text.charAt(at);
                if ((c >= '0' && c <= '9') || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') at++;
                else break;
            }
            if (at == start) throw new IllegalArgumentException("unexpected character");
            String number = text.substring(start, at);
            try {
                if (number.indexOf('.') < 0 && number.indexOf('e') < 0 && number.indexOf('E') < 0) {
                    return Long.parseLong(number);
                }
                return Double.parseDouble(number);
            } catch (NumberFormatException bad) {
                throw new IllegalArgumentException("bad number");
            }
        }

        private void expect(String word) {
            if (!text.startsWith(word, at)) throw new IllegalArgumentException("unexpected literal");
            at += word.length();
        }

        private boolean consume(char c) {
            if (at < text.length() && text.charAt(at) == c) {
                at++;
                return true;
            }
            return false;
        }

        private void skipSpace() {
            while (at < text.length()) {
                char c = text.charAt(at);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') at++;
                else break;
            }
        }
    }

    /** One dictation history record; mirrors the voice_history columns of schema v1. */
    static final class HistoryEntry {
        final long id;
        final long createdAt;
        final long serverId;
        final String sessionId;
        final String lang;
        final String model;
        final long durationMs;
        final String text;
        final String delivered;

        HistoryEntry(long id, long createdAt, long serverId, String sessionId, String lang, String model,
                long durationMs, String text, String delivered) {
            this.id = id;
            this.createdAt = createdAt;
            this.serverId = serverId;
            this.sessionId = sessionId == null ? "" : sessionId;
            this.lang = lang == null ? "" : lang;
            this.model = model == null ? "" : model;
            this.durationMs = Math.max(0L, durationMs);
            this.text = text == null ? "" : text;
            this.delivered = delivered(delivered);
        }

        private static String delivered(String value) {
            if (DELIVERED_INSERTED.equals(value) || DELIVERED_CLIPBOARD.equals(value)) return value;
            return DELIVERED_NONE;
        }
    }

    /** Newest-first history capped at {@link #HISTORY_LIMIT}, with injective line encoding. */
    static final class History {
        private final ArrayList<HistoryEntry> entries = new ArrayList<>();
        private long nextId = 1;

        int size() {
            return entries.size();
        }

        List<HistoryEntry> entries() {
            return Collections.unmodifiableList(new ArrayList<>(entries));
        }

        HistoryEntry find(long id) {
            for (HistoryEntry entry : entries) {
                if (entry.id == id) return entry;
            }
            return null;
        }

        HistoryEntry record(long createdAt, long serverId, String sessionId, String lang, String model,
                long durationMs, String text, String delivered) {
            HistoryEntry entry = new HistoryEntry(nextId++, createdAt, serverId, sessionId, lang, model,
                    durationMs, text, delivered);
            entries.add(0, entry);
            while (entries.size() > HISTORY_LIMIT) entries.remove(entries.size() - 1);
            return entry;
        }

        void updateDelivered(long id, String delivered) {
            for (int i = 0; i < entries.size(); i++) {
                HistoryEntry entry = entries.get(i);
                if (entry.id == id) {
                    entries.set(i, new HistoryEntry(entry.id, entry.createdAt, entry.serverId, entry.sessionId,
                            entry.lang, entry.model, entry.durationMs, entry.text, delivered));
                    return;
                }
            }
        }

        void clear() {
            entries.clear();
        }

        String encode() {
            StringBuilder out = new StringBuilder();
            for (HistoryEntry entry : entries) {
                if (out.length() > 0) out.append('\n');
                out.append(entry.id).append('\t')
                        .append(entry.createdAt).append('\t')
                        .append(entry.serverId).append('\t')
                        .append(escape(entry.sessionId)).append('\t')
                        .append(escape(entry.lang)).append('\t')
                        .append(escape(entry.model)).append('\t')
                        .append(entry.durationMs).append('\t')
                        .append(entry.delivered).append('\t')
                        .append(escape(entry.text));
            }
            return out.toString();
        }

        static History decode(String encoded) {
            History history = new History();
            if (encoded == null || encoded.isEmpty()) return history;
            String[] lines = encoded.split("\n", -1);
            for (String line : lines) {
                if (line.isEmpty()) continue;
                String[] parts = line.split("\t", -1);
                if (parts.length < 9) continue;
                try {
                    long id = Long.parseLong(parts[0]);
                    long createdAt = Long.parseLong(parts[1]);
                    long serverId = Long.parseLong(parts[2]);
                    long duration = Long.parseLong(parts[6]);
                    HistoryEntry entry = new HistoryEntry(id, createdAt, serverId, unescape(parts[3]),
                            unescape(parts[4]), unescape(parts[5]), duration, unescape(parts[8]), parts[7]);
                    if (history.find(id) != null) continue;
                    if (history.entries.size() >= HISTORY_LIMIT) break;
                    history.entries.add(entry);
                    if (id >= history.nextId) history.nextId = id + 1;
                } catch (NumberFormatException ignored) {
                    // A damaged line is skipped; dictation history is not essential state.
                }
            }
            return history;
        }

        private static String escape(String value) {
            StringBuilder out = new StringBuilder(value.length());
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '\\':
                        out.append("\\\\");
                        break;
                    case '\t':
                        out.append("\\t");
                        break;
                    case '\n':
                        out.append("\\n");
                        break;
                    case '\r':
                        out.append("\\r");
                        break;
                    default:
                        out.append(c);
                        break;
                }
            }
            return out.toString();
        }

        private static String unescape(String value) {
            if (value.indexOf('\\') < 0) return value;
            StringBuilder out = new StringBuilder(value.length());
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c != '\\' || i + 1 >= value.length()) {
                    out.append(c);
                    continue;
                }
                char next = value.charAt(++i);
                switch (next) {
                    case 't':
                        out.append('\t');
                        break;
                    case 'n':
                        out.append('\n');
                        break;
                    case 'r':
                        out.append('\r');
                        break;
                    default:
                        out.append(next);
                        break;
                }
            }
            return out.toString();
        }
    }
}
