package ir.aturzone.dshremote;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Host-JVM tests for Json and the pure Book compatibility parser. */
final class JsonTest {
    private static int checks;

    public static void main(String[] arguments) {
        parsing();
        serializing();
        limitsAndMalformed();
        helpers();
        bookCompatibility();
        System.out.println(checks + " checks passed");
    }

    private static void parsing() {
        equal(null, Json.parse("null"));
        equal(Boolean.TRUE, Json.parse("true"));
        equal(Boolean.FALSE, Json.parse("false"));
        equal(0L, Json.parse("0"));
        equal(-12L, Json.parse("-12"));
        equal(42L, Json.parse("42"));
        equal(1.5d, Json.parse("1.5"));
        equal(-0.25d, Json.parse("-0.25"));
        equal(1200.0d, Json.parse("1.2e3"));
        equal(0.0012d, Json.parse("12E-4"));
        equal("", Json.parse("\"\""));
        equal("quote\" slash/ back\\", Json.parse("\"quote\\\" slash\\/ back\\\\\""));
        equal("\b\f\n\r\t", Json.parse("\"\\b\\f\\n\\r\\t\""));
        equal("A\u0633\u06cc", Json.parse("\"A\\u0633\\u06cc\""));
        equal("\uD83D\uDE00", Json.parse("\"\\uD83D\\uDE00\""));
        equal("line1\nline2", Json.parse("  \"line1\\nline2\" \n"));

        Object nested = Json.parse("{\"a\":[1,{\"b\":\"c\"},true,null],\"z\":{\"k\":-2}}");
        Map<?, ?> root = Json.map(nested);
        yes(root != null);
        List<?> list = Json.list(root.get("a"));
        yes(list != null);
        equal(4, list.size());
        equal(1L, list.get(0));
        equal("c", Json.map(list.get(1)).get("b"));
        equal(Boolean.TRUE, list.get(2));
        equal(null, list.get(3));
        equal(-2L, Json.map(root.get("z")).get("k"));
        equal("a", firstKey(root));

        Map<?, ?> duplicate = Json.map(Json.parse("{\"x\":1,\"x\":2}"));
        equal(2L, duplicate.get("x"));
        Map<?, ?> order = Json.map(Json.parse("{\"b\":1,\"a\":2}"));
        equal("b", firstKey(order));
    }

    private static void serializing() {
        equal("null", Json.write(null));
        equal("true", Json.write(Boolean.TRUE));
        equal("42", Json.write(42));
        equal("-7", Json.write(-7L));
        equal("1.25", Json.write(1.25d));
        equal("\"a\\\"b\\\\c\\n\"", Json.write("a\"b\\c\n"));
        equal("\"\\u0001\\b\\f\\r\\t\"", Json.write("\u0001\b\f\r\t"));
        equal("\"سلام\"", Json.write("سلام"));
        equal("\"\\uD83D\\uDE00\"".replace("\\uD83D\\uDE00", "\uD83D\uDE00"), Json.write("\uD83D\uDE00"));

        Map<String, Object> object = new LinkedHashMap<>();
        object.put("b", 1L);
        object.put("a", "x");
        List<Object> list = new ArrayList<>();
        list.add(Boolean.TRUE);
        list.add(null);
        object.put("list", list);
        String text = Json.write(object);
        equal("{\"b\":1,\"a\":\"x\",\"list\":[true,null]}", text);
        Map<?, ?> back = Json.map(Json.parse(text));
        equal(1L, back.get("b"));
        equal("x", back.get("a"));
        equal(2, Json.list(back.get("list")).size());
        equal(text, Json.write(back));

        byte[] utf8 = Json.writeUtf8(object);
        yes(utf8.length > 0);
        Map<?, ?> fromBytes = Json.map(Json.parseUtf8(utf8, 1024));
        equal("x", fromBytes.get("a"));

        boolean threw = false;
        try {
            Json.write(Double.NaN);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        yes(threw);
        threw = false;
        try {
            Json.write(Double.POSITIVE_INFINITY);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        yes(threw);
        Map<String, Object> badKey = new LinkedHashMap<>();
        badKey.put(null, 1);
        threw = false;
        try {
            Json.write(badKey);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        yes(threw);
        List<Object> cyclic = new ArrayList<>();
        cyclic.add(cyclic);
        threw = false;
        try {
            Json.write(cyclic);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        yes(threw);
        threw = false;
        try {
            Json.write(new Object());
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        yes(threw);
    }

    private static void limitsAndMalformed() {
        rejects("", "empty");
        rejects("   ", "space");
        rejects("{} trailing", "trailing");
        rejects("{\"a\":1,}", "trailing comma object");
        rejects("[1,]", "trailing comma array");
        rejects("01", "leading zero");
        rejects("+1", "leading plus");
        rejects(".5", "leading dot");
        rejects("1.", "trailing dot");
        rejects("1e", "bad exponent");
        rejects("1e9999", "out of range");
        rejects("\"unterminated", "unterminated string");
        rejects("\"bad\\x\"", "bad escape");
        rejects("\"\\u12\"", "short unicode escape");
        rejects("\"\\uZZZZ\"", "bad unicode escape");
        rejects("\"control\u0001\"", "control character");
        rejects("{\"a\" 1}", "missing colon");
        rejects("{\"a\":1 \"b\":2}", "missing comma");
        rejects("tru", "short literal");
        rejects("[1,2", "unterminated array");
        rejects("{\"missing\"", "unterminated object");
        rejects("nul", "bad null");
        rejects("1 2", "two values");
        rejects("\t\n\u00a0null", "non-json whitespace");

        boolean threw = false;
        try {
            Json.parse("{\"a\":{\"b\":{\"c\":1}}}", 2, 100);
        } catch (Json.ParseException expected) {
            threw = true;
            yes(expected.getMessage().contains("depth limit"));
        }
        yes(threw);
        equal(1L, Json.map(Json.parse("{\"a\":1}", 2, 100)).get("a"));

        threw = false;
        try {
            Json.parse("\"abcdef\"", 4, 4);
        } catch (Json.ParseException expected) {
            threw = true;
            yes(expected.getMessage().contains("too large"));
        }
        yes(threw);
        threw = false;
        try {
            Json.parseUtf8("سلام".getBytes(StandardCharsets.UTF_8), 4);
        } catch (Json.ParseException expected) {
            threw = true;
        }
        yes(threw);
        equal("سلام", Json.parseUtf8("\"سلام\"".getBytes(StandardCharsets.UTF_8), 64));

        // Parse errors never include page text in the exception message.
        String secret = "top-secret-title";
        try {
            Json.parse("{\"" + secret + "\":}");
        } catch (Json.ParseException expected) {
            yes(expected.getMessage().indexOf(secret) < 0);
        }
    }

    private static void helpers() {
        equal(0, Json.utf8Length(""));
        equal(5, Json.utf8Length("abcde"));
        equal(4, Json.utf8Length("\u00e9\u00e9"));
        equal(4, Json.utf8Length("\u0633\u06cc"));
        equal(4, Json.utf8Length("\uD83D\uDE00"));
        equal(3, Json.utf8Length("\uD800"));
        equal(10L, Json.longValue(10L, 99));
        equal(10L, Json.longValue(10.0d, 99));
        equal(99L, Json.longValue(10.5d, 99));
        equal(99L, Json.longValue("10", 99));
        equal(7, Json.intValue(7L, 0));
        equal(Integer.MAX_VALUE, Json.intValue(999999999999L, 0));
        equal(true, Json.booleanValue(Boolean.TRUE, false));
        equal(false, Json.booleanValue("true", false));
        equal(null, Json.map(new ArrayList<>()));
        equal(null, Json.list(new LinkedHashMap<>()));
        equal(null, Json.string(1L));
        equal("x", Json.string("x"));
    }

    private static void bookCompatibility() {
        String v1 = "{\"servers\":[{\"id\":2,\"name\":\"Work\",\"url\":\"https://host.example:8443/prefix/?token=SECRET\"},"
                + "{\"id\":5,\"name\":\"\",\"url\":\"http://192.168.1.4:3000/\"}],\"active\":2,\"next_id\":6}";
        Store.ParsedBook book = Store.parseBook(v1);
        yes(book.valid);
        equal(2, book.servers.size());
        equal(2L, book.servers.get(0).id);
        equal("Work", book.servers.get(0).name);
        equal("https://host.example:8443/prefix/", book.servers.get(0).base);
        equal(0L, book.servers.get(0).image);
        equal(0, book.servers.get(0).position);
        equal(5L, book.servers.get(1).id);
        equal("192.168.1.4", book.servers.get(1).name);
        equal("http://192.168.1.4:3000/", book.servers.get(1).base);
        equal(1, book.servers.get(1).position);
        equal(2L, book.active);
        equal(6L, book.nextId);
        yes(!v1.replace("SECRET", "kept").equals(v1) && v1.contains("SECRET"));
        yes(Store.parseBook(v1).servers.get(0).base.indexOf("SECRET") < 0);

        String v2 = "{\"schema\":2,\"servers\":[{\"id\":1,\"name\":\"A\",\"url\":\"https://a.example/\",\"image\":4,\"native\":true},"
                + "{\"id\":2,\"name\":\"B\",\"url\":\"https://b.example/\",\"image\":0}],\"active\":0,\"next_id\":3}";
        Store.ParsedBook upgraded = Store.parseBook(v2);
        yes(upgraded.valid);
        equal(2, upgraded.servers.size());
        equal(4L, upgraded.servers.get(0).image);
        equal(Store.OPEN_NATIVE, upgraded.servers.get(0).openMode());
        equal(Store.OPEN_AUTO, upgraded.servers.get(1).openMode());
        equal(0, upgraded.servers.get(0).position);
        equal(1, upgraded.servers.get(1).position);
        equal(0L, upgraded.servers.get(1).image);
        equal(0L, upgraded.active);

        Store.ParsedBook damaged = Store.parseBook("{\"servers\":["
                + "{\"id\":4,\"name\":\"\",\"url\":\"https://a.example/?token=x\"},"
                + "{\"id\":4,\"name\":\"dup\",\"url\":\"https://b.example/\"},"
                + "{\"id\":5,\"name\":\"bad\",\"url\":\"file:///x\"},"
                + "{\"id\":6,\"name\":\"\\u062e\\u0627\\u0646\\u0647\",\"url\":\"http://c.example:81/\"}],"
                + "\"active\":6,\"next_id\":1}");
        yes(damaged.valid);
        equal(2, damaged.servers.size());
        equal("https://a.example/", damaged.servers.get(0).base);
        equal("a.example", damaged.servers.get(0).name);
        equal(6, damaged.servers.get(1).id);
        equal("\u062e\u0627\u0646\u0647", damaged.servers.get(1).name);
        equal(7L, damaged.nextId);

        String look = "{\"schema\":2,\"servers\":[{\"id\":1,\"name\":\"A\",\"url\":\"https://a.example/\",\"image\":0,\"native\":true,\"theme\":2}],"
                + "\"active\":1,\"next_id\":2,\"appearance\":1}";
        for (String saved : new String[] {look, look.replace(",\"appearance\":1", "").replace(",\"theme\":2", ""),
                look.replace("\"appearance\":1", "\"appearance\":200")}) {
            Store.ParsedBook book3 = Store.parseBook(saved);
            yes(book3.valid);
            equal(1, book3.servers.size());
            equal(1L, book3.active);
            equal(2L, book3.nextId);
            equal(Store.OPEN_NATIVE, book3.servers.get(0).openMode());
            boolean set = saved.equals(look);
            equal(set ? 1 : 0, book3.appearance);
            equal(saved.contains("theme") ? 2 : 0, book3.servers.get(0).theme);
        }
        // The look and the themes that the widgets read back from the key-value table.
        String kept = Store.parseBook(look.replace("}],", "},{\"id\":12,\"name\":\"B\",\"url\":\"https://b.example/\"},"
                + "{\"id\":11,\"name\":\"C\",\"url\":\"https://c.example/\",\"theme\":1}],")).looks();
        equal("1,1:2,11:1", kept);
        equal(1, Store.lookOf(kept));
        equal(2, Store.themeOf(kept, 1));
        equal(1, Store.themeOf(kept, 11));
        equal(0, Store.themeOf(kept, 12));
        for (String damagedLook : new String[] {null, "", "9", "x,1:7", ",", "1:2:"}) {
            equal(0, Store.lookOf(damagedLook));
            equal(0, Store.themeOf(damagedLook, 1));
        }

        // The choices of the settings, and the kind of a server.
        yes(!Store.parseBook(look).notify);
        yes(Store.parseBook(look).hideTitles == null);
        equal("dsh", Store.parseBook(look).servers.get(0).harness);
        Store.ParsedBook chosen = Store.parseBook(look.replace("\"appearance\":1",
                "\"appearance\":1,\"notify\":true,\"hide_titles\":false,\"motion\":2,\"prewarm\":false"));
        yes(chosen.valid && chosen.notify && Boolean.FALSE.equals(chosen.hideTitles));
        yes(Boolean.TRUE.equals(Store.parseBook(look.replace("}],", "}],\"hide_titles\":true,")).hideTitles));
        yes(Store.parseBook(look.replace("}],", "}],\"hide_titles\":\"x\",\"notify\":3,")).hideTitles == null);
        Store.BookServer later = Store.parseBook(look.replace("}],", ",\"harness\":\"later\"}],")).servers.get(0);
        equal("later", later.harness);
        equal(Store.OPEN_AUTO, later.openMode());
        yes(Store.parseBook(look).harness(1).connects());
        yes(!Store.parseBook(look).harness(99).connects());

        yes(Store.parseBook("").valid);
        equal(0, Store.parseBook("").servers.size());
        yes(Store.parseBook("{not json").valid == false);
        yes(Store.parseBook("[]").valid == false);
    }

    private static String firstKey(Map<?, ?> map) {
        for (Object key : map.keySet()) return String.valueOf(key);
        return "";
    }

    private static void rejects(String text, String label) {
        boolean threw = false;
        try {
            Json.parse(text);
        } catch (Json.ParseException expected) {
            threw = true;
        }
        yes(threw);
    }

    private static void yes(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("expected true");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected " + expected + " but was " + actual);
        }
    }

    private static void equal(long expected, long actual) {
        checks++;
        if (expected != actual) throw new AssertionError("expected " + expected + " but was " + actual);
    }
}
