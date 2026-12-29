package ir.aturzone.dshremote;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Small JSON parser and serializer used at the page, store and snapshot boundaries. It has no
 * Android or org.json dependency, so it also runs on a plain host JVM.
 *
 * <p>Parsed values are {@link LinkedHashMap} (objects), {@link ArrayList} (arrays), {@link String},
 * {@link Long} or {@link Double} (numbers), {@link Boolean} and {@code null}. Input and nesting are
 * bounded; malformed input, duplicate-free object keys (last value wins), and non-finite numbers
 * are rejected with a {@link ParseException} that carries only a position and a code, never any of
 * the parsed text. The serializer accepts maps with string keys, iterables and JSON primitives,
 * rejects cycles, non-finite numbers and excessive nesting, and emits compact UTF-8 text.
 */
final class Json {
    private Json() {}

    static final int DEFAULT_MAX_DEPTH = 64;
    static final int DEFAULT_MAX_CHARS = 1024 * 1024;
    static final int DEFAULT_MAX_BYTES = 1024 * 1024;
    private static final int MAX_WRITE_DEPTH = 64;

    /** A syntax or limit failure; the message contains only the reason and a numeric position. */
    static final class ParseException extends RuntimeException {
        final int position;

        ParseException(String reason, int position) {
            super(reason + " at " + position);
            this.position = position;
        }
    }

    /** Parse one complete JSON document with the default depth and size limits. */
    static Object parse(String text) {
        return parse(text, DEFAULT_MAX_DEPTH, DEFAULT_MAX_CHARS);
    }

    /** Parse one complete JSON document. */
    static Object parse(String text, int maxDepth, int maxChars) {
        if (text == null) throw new ParseException("null input", 0);
        if (maxDepth <= 0 || maxChars <= 0) throw new ParseException("invalid limit", 0);
        if (text.length() > maxChars) throw new ParseException("input too large", 0);
        Parser parser = new Parser(text, maxDepth);
        parser.skipSpace();
        Object value = parser.value(0);
        parser.skipSpace();
        if (!parser.atEnd()) throw new ParseException("trailing data", parser.pos);
        return value;
    }

    /** Parse UTF-8 bytes, rejecting input larger than {@code maxBytes} before decoding it. */
    static Object parseUtf8(byte[] utf8, int maxBytes) {
        if (utf8 == null) throw new ParseException("null input", 0);
        if (maxBytes <= 0 || utf8.length > maxBytes) throw new ParseException("input too large", 0);
        return parse(new String(utf8, StandardCharsets.UTF_8), DEFAULT_MAX_DEPTH, Math.max(1, utf8.length));
    }

    /** Serialize a JSON value as compact text. */
    static String write(Object value) {
        StringBuilder out = new StringBuilder(64);
        Writer writer = new Writer(out);
        writer.value(value, 0);
        return out.toString();
    }

    /** UTF-8 encoding of {@link #write(Object)}. */
    static byte[] writeUtf8(Object value) {
        return write(value).getBytes(StandardCharsets.UTF_8);
    }

    /** The map when {@code value} is a JSON object, otherwise null. */
    static Map<?, ?> map(Object value) {
        return value instanceof Map ? (Map<?, ?>) value : null;
    }

    /** The list when {@code value} is a JSON array, otherwise null. */
    static List<?> list(Object value) {
        return value instanceof List ? (List<?>) value : null;
    }

    /** The string when {@code value} is a string, otherwise null. */
    static String string(Object value) {
        return value instanceof String ? (String) value : null;
    }

    /** The finite whole number when {@code value} is one, otherwise {@code fallback}. */
    static long longValue(Object value, long fallback) {
        if (value instanceof Long) return (Long) value;
        if (value instanceof Integer) return ((Integer) value).longValue();
        if (value instanceof Double) {
            double d = (Double) value;
            if (Double.isFinite(d) && d == Math.rint(d) && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) {
                return (long) d;
            }
        }
        return fallback;
    }

    /** The whole number clamped to the int range, otherwise {@code fallback}. */
    static int intValue(Object value, int fallback) {
        long result = longValue(value, Long.MIN_VALUE);
        if (result == Long.MIN_VALUE) return fallback;
        if (result < Integer.MIN_VALUE) return Integer.MIN_VALUE;
        if (result > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        return (int) result;
    }

    /** The boolean when {@code value} is a boolean, otherwise {@code fallback}. */
    static boolean booleanValue(Object value, boolean fallback) {
        return value instanceof Boolean ? (Boolean) value : fallback;
    }

    /** UTF-8 length of a Java string, without allocating an encoded copy. */
    static int utf8Length(CharSequence text) {
        if (text == null) return 0;
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                total += 1;
            } else if (c < 0x800) {
                total += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < text.length()
                    && Character.isLowSurrogate(text.charAt(i + 1))) {
                total += 4;
                i++;
            } else {
                total += 3;
            }
        }
        return total;
    }

    private static final class Parser {
        final String text;
        final int maxDepth;
        int pos;

        Parser(String text, int maxDepth) {
            this.text = text;
            this.maxDepth = maxDepth;
        }

        boolean atEnd() {
            return pos >= text.length();
        }

        void skipSpace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
                else break;
            }
        }

        Object value(int depth) {
            if (atEnd()) throw error("unexpected end");
            char c = text.charAt(pos);
            switch (c) {
                case '{':
                    return object(depth + 1);
                case '[':
                    return array(depth + 1);
                case '"':
                    return string();
                case 't':
                    literal("true");
                    return Boolean.TRUE;
                case 'f':
                    literal("false");
                    return Boolean.FALSE;
                case 'n':
                    literal("null");
                    return null;
                default:
                    if (c == '-' || (c >= '0' && c <= '9')) return number();
                    throw error("unexpected character");
            }
        }

        Map<String, Object> object(int depth) {
            if (depth > maxDepth) throw error("depth limit");
            pos++;
            Map<String, Object> map = new LinkedHashMap<>();
            skipSpace();
            if (!atEnd() && text.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipSpace();
                if (atEnd() || text.charAt(pos) != '"') throw error("expected key");
                String key = string();
                skipSpace();
                if (atEnd() || text.charAt(pos) != ':') throw error("expected colon");
                pos++;
                skipSpace();
                Object value = value(depth);
                map.put(key, value);
                skipSpace();
                if (atEnd()) throw error("unexpected end");
                char next = text.charAt(pos);
                if (next == ',') {
                    pos++;
                    continue;
                }
                if (next == '}') {
                    pos++;
                    return map;
                }
                throw error("expected object separator");
            }
        }

        List<Object> array(int depth) {
            if (depth > maxDepth) throw error("depth limit");
            pos++;
            List<Object> list = new ArrayList<>();
            skipSpace();
            if (!atEnd() && text.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                skipSpace();
                list.add(value(depth));
                skipSpace();
                if (atEnd()) throw error("unexpected end");
                char next = text.charAt(pos);
                if (next == ',') {
                    pos++;
                    continue;
                }
                if (next == ']') {
                    pos++;
                    return list;
                }
                throw error("expected array separator");
            }
        }

        String string() {
            pos++;
            StringBuilder out = new StringBuilder();
            while (pos < text.length()) {
                char c = text.charAt(pos++);
                if (c == '"') return out.toString();
                if (c == '\\') {
                    if (pos >= text.length()) throw error("unterminated escape");
                    char e = text.charAt(pos++);
                    switch (e) {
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
                        case 'u':
                            out.append(unicodeEscape());
                            break;
                        default:
                            throw error("bad escape");
                    }
                } else if (c < 0x20) {
                    throw error("control character in string");
                } else {
                    out.append(c);
                }
            }
            throw error("unterminated string");
        }

        char unicodeEscape() {
            if (pos + 4 > text.length()) throw error("short unicode escape");
            int value = 0;
            for (int i = 0; i < 4; i++) {
                char c = text.charAt(pos++);
                int digit;
                if (c >= '0' && c <= '9') digit = c - '0';
                else if (c >= 'a' && c <= 'f') digit = c - 'a' + 10;
                else if (c >= 'A' && c <= 'F') digit = c - 'A' + 10;
                else throw error("bad unicode escape");
                value = (value << 4) | digit;
            }
            return (char) value;
        }

        void literal(String word) {
            if (!text.regionMatches(pos, word, 0, word.length())) throw error("bad literal");
            pos += word.length();
        }

        Object number() {
            int start = pos;
            if (text.charAt(pos) == '-') {
                pos++;
                if (pos >= text.length()) throw error("bad number");
            }
            if (text.charAt(pos) == '0') {
                pos++;
            } else if (text.charAt(pos) >= '1' && text.charAt(pos) <= '9') {
                while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
            } else {
                throw error("bad number");
            }
            boolean fractional = false;
            if (pos < text.length() && text.charAt(pos) == '.') {
                fractional = true;
                pos++;
                int digits = pos;
                while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
                if (pos == digits) throw error("bad fraction");
            }
            if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                fractional = true;
                pos++;
                if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) pos++;
                int digits = pos;
                while (pos < text.length() && text.charAt(pos) >= '0' && text.charAt(pos) <= '9') pos++;
                if (pos == digits) throw error("bad exponent");
            }
            String token = text.substring(start, pos);
            if (!fractional) {
                try {
                    return Long.parseLong(token);
                } catch (NumberFormatException overflow) {
                    // Fall through to a finite double; a number beyond doubles is rejected.
                }
            }
            double value;
            try {
                value = Double.parseDouble(token);
            } catch (NumberFormatException invalid) {
                throw error("bad number");
            }
            if (!Double.isFinite(value)) throw error("number out of range");
            return value;
        }

        ParseException error(String reason) {
            return new ParseException(reason, pos);
        }
    }

    private static final class Writer {
        final StringBuilder out;
        final IdentityHashMap<Object, Boolean> active = new IdentityHashMap<>();

        Writer(StringBuilder out) {
            this.out = out;
        }

        void indent(int depth) {
            if (depth == 0) return;
        }

        void value(Object value, int depth) {
            if (value == null) {
                out.append("null");
            } else if (value instanceof Boolean) {
                out.append(((Boolean) value) ? "true" : "false");
            } else if (value instanceof String) {
                string((String) value);
            } else if (value instanceof Character) {
                string(String.valueOf(value));
            } else if (value instanceof Number) {
                number((Number) value);
            } else if (value instanceof Map) {
                map((Map<?, ?>) value, depth);
            } else if (value instanceof Iterable) {
                iterable((Iterable<?>) value, depth);
            } else if (value instanceof Object[]) {
                array((Object[]) value, depth);
            } else {
                throw new IllegalArgumentException("unsupported JSON value");
            }
        }

        void map(Map<?, ?> map, int depth) {
            enter(map, depth);
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String)) {
                    active.remove(map);
                    throw new IllegalArgumentException("JSON object key must be a string");
                }
                if (!first) out.append(',');
                first = false;
                string((String) entry.getKey());
                out.append(':');
                value(entry.getValue(), depth + 1);
            }
            out.append('}');
            active.remove(map);
        }

        void iterable(Iterable<?> list, int depth) {
            enter(list, depth);
            out.append('[');
            boolean first = true;
            for (Object item : list) {
                if (!first) out.append(',');
                first = false;
                value(item, depth + 1);
            }
            out.append(']');
            active.remove(list);
        }

        void array(Object[] list, int depth) {
            enter(list, depth);
            out.append('[');
            for (int i = 0; i < list.length; i++) {
                if (i > 0) out.append(',');
                value(list[i], depth + 1);
            }
            out.append(']');
            active.remove(list);
        }

        void enter(Object container, int depth) {
            if (depth >= MAX_WRITE_DEPTH) throw new IllegalArgumentException("JSON depth limit");
            if (active.put(container, Boolean.TRUE) != null) {
                throw new IllegalArgumentException("JSON cycle");
            }
        }

        void number(Number value) {
            if (value instanceof Double) {
                double d = (Double) value;
                if (!Double.isFinite(d)) throw new IllegalArgumentException("non-finite number");
                out.append(Double.toString(d));
            } else if (value instanceof Float) {
                float f = (Float) value;
                if (!Float.isFinite(f)) throw new IllegalArgumentException("non-finite number");
                out.append(Float.toString(f));
            } else if (value instanceof Long || value instanceof Integer || value instanceof Short
                    || value instanceof Byte) {
                out.append(value.toString());
            } else {
                double d = value.doubleValue();
                if (!Double.isFinite(d)) throw new IllegalArgumentException("non-finite number");
                String text = value.toString();
                // Reject Number subclasses whose text could not be a JSON number.
                if (!validNumberText(text)) throw new IllegalArgumentException("unsupported number");
                out.append(text);
            }
        }

        void string(String text) {
            out.append('"');
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '"':
                        out.append("\\\"");
                        break;
                    case '\\':
                        out.append("\\\\");
                        break;
                    case '\b':
                        out.append("\\b");
                        break;
                    case '\f':
                        out.append("\\f");
                        break;
                    case '\n':
                        out.append("\\n");
                        break;
                    case '\r':
                        out.append("\\r");
                        break;
                    case '\t':
                        out.append("\\t");
                        break;
                    default:
                        if (c < 0x20) {
                            out.append("\\u");
                            String hex = Integer.toHexString(c).toUpperCase(Locale.ROOT);
                            for (int pad = hex.length(); pad < 4; pad++) out.append('0');
                            out.append(hex);
                        } else {
                            out.append(c);
                        }
                }
            }
            out.append('"');
        }
    }

    private static boolean validNumberText(String text) {
        if (text == null || text.isEmpty()) return false;
        int i = 0;
        if (text.charAt(i) == '-') i++;
        if (i >= text.length()) return false;
        if (text.charAt(i) == '0') {
            i++;
        } else if (text.charAt(i) >= '1' && text.charAt(i) <= '9') {
            while (i < text.length() && Character.isDigit(text.charAt(i))) i++;
        } else {
            return false;
        }
        if (i < text.length() && text.charAt(i) == '.') {
            i++;
            int start = i;
            while (i < text.length() && Character.isDigit(text.charAt(i))) i++;
            if (i == start) return false;
        }
        if (i < text.length() && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            i++;
            if (i < text.length() && (text.charAt(i) == '+' || text.charAt(i) == '-')) i++;
            int start = i;
            while (i < text.length() && Character.isDigit(text.charAt(i))) i++;
            if (i == start) return false;
        }
        return i == text.length();
    }
}
