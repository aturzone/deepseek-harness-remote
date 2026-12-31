package ir.aturzone.openhub.surface;

import java.text.BreakIterator;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.ToLongFunction;

/**
 * Finds how much of a text fits. Letters join, so a beginning is measured as the string that will be drawn, together
 * with its tail; widths of single characters say nothing. It has no Android class, so host tests cover it.
 */
public final class Fit {
    /** Letters that join can make a longer beginning narrower, so a few more are tried after the first that is too wide. */
    private static final int LOOK_AHEAD = 3;

    /** Of the string that will be drawn. */
    public final long width;
    /** Unicode code points of the text in it. */
    public final int kept;

    private Fit(long width, int kept) {
        this.width = width;
        this.kept = kept;
    }

    /** The whole text, else the longest beginning that fits with {@code tail}, else the tail alone, which may not fit. */
    public static Fit of(String text, String tail, long room, ToLongFunction<String> measure) {
        long whole = measure.applyAsLong(text);
        if (whole <= room) return new Fit(whole, text.codePointCount(0, text.length()));
        int[] ends = clusters(text);
        // The beginning up to ends[fits] is known to fit; -1 is none. The last end is the whole text, which does not.
        int fits = -1;
        int tooWide = ends.length - 1;
        while (tooWide - fits > 1) {
            int middle = (fits + tooWide) >>> 1;
            if (measure.applyAsLong(start(text, ends[middle]) + tail) <= room) fits = middle;
            else tooWide = middle;
        }
        for (int next = Math.min(tooWide + LOOK_AHEAD, ends.length - 2); next > tooWide; next--) {
            if (measure.applyAsLong(start(text, ends[next]) + tail) <= room) {
                fits = next;
                break;
            }
        }
        String start = fits < 0 ? "" : start(text, ends[fits]);
        return new Fit(measure.applyAsLong(start + tail), start.codePointCount(0, start.length()));
    }

    /** The end of each character as the user sees it. */
    private static int[] clusters(String text) {
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        int[] ends = new int[text.length()];
        int count = 0;
        for (int end = characters.next(); end != BreakIterator.DONE; end = characters.next()) ends[count++] = end;
        return Arrays.copyOf(ends, count);
    }

    /** Without the space at its end, so that the tail follows a letter. */
    private static String start(String text, int end) {
        int last = end;
        while (last > 0 && (Character.isWhitespace(text.charAt(last - 1)) || Character.isSpaceChar(text.charAt(last - 1)))) last--;
        return text.substring(0, last);
    }
}
