package ir.aturzone.openhub.surface;

import static ir.aturzone.openhub.HostTests.check;
import static ir.aturzone.openhub.HostTests.equal;
import static ir.aturzone.openhub.HostTests.test;

import java.util.function.ToLongFunction;

/** Where a text is cut. The widths here are simple rules; the real fonts exist only on a phone. */
public final class FitTest {
    private static final String TAIL = "…";
    /** Ten for each code point that takes room by itself. */
    private static final ToLongFunction<String> TENS = text -> 10 * text.codePoints().filter(FitTest::isWide).count();

    private FitTest() {}

    public static void run() {
        test("a text that fits is whole, also without room to spare", () -> {
            fits("hello", 50, 50, "hello");
            fits("hello", Long.MAX_VALUE, 50, "hello");
            fits("", 0, 0, "");
            fits("سلام دنیا", 90, 90, "سلام دنیا");
        });
        test("the longest beginning is kept with its tail", () -> {
            fits("hello", 49, 40, "hel");
            fits("hello", 20, 20, "h");
            fits("سلام دنیا", 40, 40, "سلا");
        });
        test("no space comes before the tail", () -> {
            fits("ab cd", 40, 30, "ab");
            fits("ab \u00a0 cdef", 60, 30, "ab");
            fits("  abc", 40, 40, "  a");
            fits("  abc", 30, 10, "");
        });
        test("without room only the tail is left, also when it does not fit", () -> {
            fits("hello", 19, 10, "");
            fits("hello", 10, 10, "");
            fits("hello", 3, 10, "");
            fits("hello", 0, 10, "");
        });
        test("no tail", () -> {
            Fit fit = Fit.of("hello", "", 35, TENS);
            equal(3, fit.kept);
            equal(30L, fit.width);
        });
        test("what the user sees as one character stays whole", () -> {
            fits("e\u0301e\u0301e\u0301", 20, 20, "e\u0301");
            fits("سَلَام", 30, 30, "سَلَ");
            fits("می\u200cخواهم", 30, 30, "می\u200c");
            fits("a\ud83d\ude00b\ud83d\ude00", 30, 30, "a\ud83d\ude00");
        });
        test("an emoji of several is not taken apart", () -> {
            String family = "\ud83d\udc68\u200d\ud83d\udc69\u200d\ud83d\udc67";
            // Three people are 30 wide by the rule of this test, so with a letter and the tail they need 50.
            fits("a" + family + "bc", 49, 20, "a");
            fits("a" + family + "bc", 50, 50, "a" + family);
        });
        test("a beginning that gets narrower is found", () -> {
            // The last letter has a wide form until another one joins it.
            ToLongFunction<String> joining = text -> {
                String start = text.endsWith(TAIL) ? text.substring(0, text.length() - 1) : text;
                return TENS.applyAsLong(text) + (start.endsWith("س") ? 15 : 0);
            };
            Fit fit = Fit.of("ابسبابابا", TAIL, 50, joining);
            equal(4, fit.kept);
            equal(50L, fit.width);
            Fit before = Fit.of("ابسبابابا", TAIL, 45, joining);
            equal(2, before.kept);
            equal(30L, before.width);
        });
        test("every room gives the longest beginning, and few measures find it", () -> {
            String text = "Fix the نوار ابزار of the build 🙂 and more ".repeat(50).trim();
            for (long room = 0; room < TENS.applyAsLong(text); room += 7) {
                int[] asked = new int[1];
                long most = room;
                Fit fit = Fit.of(text, TAIL, room, each -> {
                    asked[0]++;
                    return TENS.applyAsLong(each);
                });
                check(fit.width <= Math.max(most, 10));
                check(asked[0] < 20);
                // One more letter, or a space and a letter, would be too much.
                check(fit.width > most - 20 || fit.kept == 0);
            }
        });
    }

    private static boolean isWide(int point) {
        int type = Character.getType(point);
        return type != Character.NON_SPACING_MARK && type != Character.FORMAT;
    }

    private static void fits(String text, long room, long width, String start) {
        Fit fit = Fit.of(text, TAIL, room, TENS);
        equal(start, text.substring(0, text.offsetByCodePoints(0, fit.kept)));
        equal(width, fit.width);
    }
}
