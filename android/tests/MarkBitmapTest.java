package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Host-JVM tests for the deterministic server mark pattern and bitmap pixels (no Android runtime). */
final class MarkBitmapTest {
    private static int checks;

    public static void main(String[] arguments) {
        vectors();
        properties();
        pixels();
        System.out.println(checks + " checks passed");
    }

    private static void vectors() {
        String[][] expected = {
            {"https://dsh.example.com", "0000022022200021222100200"},
            {"http://192.168.1.20:3000", "2202200000100010101002220"},
            {"http://192.168.1.20:4000", "0202000200020202020210001"},
            {"https://a.example", "0010020002100011000110101"},
            {"https://b.example", "0010010101201020121010001"},
            {"http://10.0.0.2:8080/dsh", "0202000000021202000201010"},
            {"https://xn--mgbh0fb.example", "0222020102200022000200000"},
            {"", "2101200200201022202221112"},
        };
        for (String[] row : expected) {
            equal(row[1], pattern(MarkBitmap.dots(row[0])));
        }
        // Blood hashes the UTF-8 bytes of the address; null behaves like an empty address.
        equal(pattern(MarkBitmap.dots("")), pattern(MarkBitmap.dots(null)));
        equal(pattern(MarkBitmap.dots("https://bücher.example")), pattern(MarkBitmap.dots("https://bücher.example")));
        yes(MarkBitmap.dots("https://bücher.example").length == 25);
    }

    private static void properties() {
        String[] addresses = {
            "https://dsh.example.com", "http://192.168.1.20:3000", "http://192.168.1.20:4000",
            "https://a.example", "https://b.example", "http://10.0.0.2:8080/dsh",
            "https://xn--mgbh0fb.example", "",
        };
        Set<String> distinct = new HashSet<>();
        for (String address : addresses) {
            byte[] dots = MarkBitmap.dots(address);
            equal(25, dots.length);
            int lit = 0;
            for (int i = 0; i < dots.length; i++) {
                byte value = dots[i];
                yes(value >= 0 && value <= 2);
                int row = i / 5;
                int col = i % 5;
                equal(dots[row * 5 + (4 - col)], value);
                if (col < 3 && value > 0) lit++;
            }
            yes(lit >= 5 && lit <= 10);
            equal(pattern(dots), pattern(MarkBitmap.dots(address)));
            distinct.add(pattern(dots));
            equal(96, MarkBitmap.clampSize(200));
            equal(96, MarkBitmap.clampSize(96));
            equal(48, MarkBitmap.clampSize(48));
            equal(16, MarkBitmap.clampSize(4));
            equal(16, MarkBitmap.clampSize(-1));
        }
        equal(addresses.length, distinct.size());
    }

    private static void pixels() {
        byte[] dots = MarkBitmap.dots("https://dsh.example.com");
        int[] first = MarkBitmap.render(dots, 96);
        int[] second = MarkBitmap.render(dots, 96);
        equal(96 * 96, first.length);
        equal(true, java.util.Arrays.equals(first, second));
        equal(0, first[0]); // the corner is transparent
        int opaque = 0;
        Set<Integer> colors = new HashSet<>();
        for (int pixel : first) {
            int alpha = (pixel >>> 24) & 0xFF;
            if (alpha > 0) opaque++;
            if (alpha == 0xFF) colors.add(pixel | 0xFF000000);
        }
        yes(opaque > 0 && opaque < first.length);
        yes(colors.contains(0xFFF9FAFB));
        yes(colors.contains(0xFFADB2B8));
        yes(colors.contains(0xFF43454A));
        // Size is clamped; the 16 px render still produces the same deterministic pattern at its scale.
        int[] tiny = MarkBitmap.render("https://dsh.example.com", 1);
        equal(16 * 16, tiny.length);
        equal(true, java.util.Arrays.equals(tiny, MarkBitmap.render("https://dsh.example.com", 16)));
        int[] large = MarkBitmap.render(dots, 512);
        equal(96 * 96, large.length);
        equal(true, java.util.Arrays.equals(first, large));
        int[] different = MarkBitmap.render("https://b.example", 96);
        no(java.util.Arrays.equals(first, different));
        List<Integer> alphas = new ArrayList<>();
        for (int pixel : first) alphas.add((pixel >>> 24) & 0xFF);
        // Partial coverage creates antialiased edge pixels.
        yes(alphas.contains(1) || alphas.stream().anyMatch(a -> a > 0 && a < 255));
    }

    private static String pattern(byte[] dots) {
        StringBuilder out = new StringBuilder(dots.length);
        for (byte dot : dots) out.append((char) ('0' + dot));
        return out.toString();
    }

    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + " but got " + actual);
        checks++;
    }

    private static void yes(boolean value) {
        equal(true, value);
    }

    private static void no(boolean value) {
        equal(false, value);
    }
}
