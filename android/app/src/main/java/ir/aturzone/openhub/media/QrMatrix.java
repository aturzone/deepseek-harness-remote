package ir.aturzone.openhub.media;

import java.util.Arrays;

/**
 * The squares of one QR code (Model 2, versions 1 to 40, every level and mask) and what they say. The numbers are facts
 * of ISO/IEC 18004; the code is our own. It has no Android class, so host tests cover it.
 */
final class QrMatrix {
    /** By level L, M, Q and H, then by version. */
    private static final String[] CHECKS = {
        "7 10 15 20 26 18 20 24 30 18 20 24 26 30 22 24 28 30 28 28 28 28 30 30 26 28 30 30 30 30 30 30 30 30 30 30 30 30 30 30",
        "10 16 26 18 24 16 18 22 22 26 30 22 22 24 24 28 28 26 26 26 26 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28 28",
        "13 22 18 26 18 24 18 22 20 24 28 26 24 20 30 24 28 28 26 30 28 30 30 30 30 28 30 30 30 30 30 30 30 30 30 30 30 30 30 30",
        "17 28 22 16 22 28 26 26 24 28 24 28 22 24 24 30 28 28 26 28 30 24 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30 30",
    };
    private static final String[] BLOCKS = {
        "1 1 1 1 1 2 2 2 2 4 4 4 4 4 6 6 6 6 7 8 8 9 9 10 12 12 12 13 14 15 16 17 18 19 19 20 21 22 24 25",
        "1 1 1 2 2 4 4 4 5 5 5 8 9 9 10 10 11 13 14 16 17 17 18 20 21 23 25 26 28 29 31 33 35 37 38 40 43 45 47 49",
        "1 1 2 2 4 4 6 6 8 8 8 10 12 16 12 17 16 18 21 20 23 23 25 27 29 34 34 35 38 40 43 45 48 51 53 56 59 62 65 68",
        "1 1 2 4 4 4 5 6 8 8 11 11 16 16 18 16 19 21 25 25 25 34 30 32 35 37 40 42 45 48 51 54 57 60 63 66 70 74 77 81",
    };
    private static final int[][] CHECK_BYTES = table(CHECKS);
    private static final int[][] BLOCK_COUNT = table(BLOCKS);
    /** The two bits of a level in the format, for L, M, Q and H. */
    private static final int[] LEVEL_BITS = {1, 0, 3, 2};

    private final int size;
    private final int version;
    private final boolean[] dark;

    /** {@code dark} row by row. The size is 21 to 177 and one more than a multiple of four. */
    QrMatrix(int size, boolean[] dark) {
        if (size < 21 || size > 177 || size % 4 != 1 || dark.length != size * size) throw new IllegalArgumentException("size");
        this.size = size;
        this.dark = dark;
        version = (size - 17) / 4;
    }

    private static int[][] table(String[] rows) {
        int[][] out = new int[rows.length][];
        for (int i = 0; i < rows.length; i++) out[i] = Arrays.stream(rows[i].split(" ")).mapToInt(Integer::parseInt).toArray();
        return out;
    }

    /** What the code says, "" when it holds something else than text, or null when it cannot be read. */
    String read() {
        String text = readOnce(dark);
        if (text != null) return text;
        // Seen in a mirror, or from behind a window.
        boolean[] turned = new boolean[dark.length];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++) turned[x * size + y] = dark[y * size + x];
        return readOnce(turned);
    }

    private String readOnce(boolean[] modules) {
        int format = format(modules);
        if (format < 0) return null;
        int level = 0;
        while (LEVEL_BITS[level] != format >> 3) level++;
        byte[] data = data(modules, level, format & 7);
        if (data == null) return null;
        String text = QrText.read(data, version);
        return text == null ? "" : text;
    }

    /** The version that a code of version 7 or more names itself, or 0. */
    int named() {
        if (version < 7) return 0;
        int above = 0;
        int beside = 0;
        for (int i = 17; i >= 0; i--) {
            int along = i / 3;
            int across = size - 11 + i % 3;
            above = above << 1 | (dark[along * size + across] ? 1 : 0);
            beside = beside << 1 | (dark[across * size + along] ? 1 : 0);
        }
        for (int each = 7; each <= 40; each++) {
            int code = coded(each, 12, 0x1F25);
            if (Integer.bitCount(code ^ above) <= 3 || Integer.bitCount(code ^ beside) <= 3) return each;
        }
        return 0;
    }

    /** {@code value} followed by {@code extra} check bits. */
    private static int coded(int value, int extra, int polynomial) {
        int rest = value << extra;
        int top = 31 - Integer.numberOfLeadingZeros(polynomial);
        for (int i = 31; i >= top; i--) if ((rest >>> i & 1) != 0) rest ^= polynomial << (i - top);
        return value << extra | rest;
    }

    /** Level bits and mask, or -1. The code has them twice. */
    private int format(boolean[] modules) {
        int first = 0;
        int second = 0;
        for (int i = 14; i >= 0; i--) {
            int x;
            int y;
            if (i < 8) {
                x = 8;
                y = i < 6 ? i : i + 1;
            } else {
                x = i == 8 ? 7 : 14 - i;
                y = 8;
            }
            first = first << 1 | (modules[y * size + x] ? 1 : 0);
            x = i < 8 ? size - 1 - i : 8;
            y = i < 8 ? 8 : size - 15 + i;
            second = second << 1 | (modules[y * size + x] ? 1 : 0);
        }
        int best = -1;
        int least = 4;
        for (int each = 0; each < 32; each++) {
            int code = coded(each, 10, 0x537) ^ 0x5412;
            int wrong = Math.min(Integer.bitCount(code ^ first), Integer.bitCount(code ^ second));
            if (wrong < least) {
                least = wrong;
                best = each;
            }
        }
        return best;
    }

    /** The middles of the small squares, along both axes. None in version 1. */
    static int[] alignment(int version) {
        if (version == 1) return new int[0];
        int count = version / 7 + 2;
        int last = 4 * version + 10;
        int step = version == 32 ? 26 : ((last - 6 + count - 2) / (count - 1) + 1) / 2 * 2;
        int[] out = new int[count];
        out[0] = 6;
        for (int i = count - 1; i > 0; i--) out[i] = last - (count - 1 - i) * step;
        return out;
    }

    /** Whether one of the small squares is there. The three large ones take the other corners. */
    static boolean hasAlignment(int count, int i, int k) {
        return !(i == 0 && k == 0 || i == 0 && k == count - 1 || i == count - 1 && k == 0);
    }

    /** What is drawn in every code of this version, so that it holds no data. */
    private boolean[] fixed() {
        boolean[] out = new boolean[size * size];
        fill(out, 0, 0, 9, 9);
        fill(out, size - 8, 0, 8, 9);
        fill(out, 0, size - 8, 9, 8);
        fill(out, 6, 0, 1, size);
        fill(out, 0, 6, size, 1);
        int[] middles = alignment(version);
        for (int i = 0; i < middles.length; i++) {
            for (int k = 0; k < middles.length; k++) {
                if (hasAlignment(middles.length, i, k)) fill(out, middles[i] - 2, middles[k] - 2, 5, 5);
            }
        }
        if (version >= 7) {
            fill(out, size - 11, 0, 3, 6);
            fill(out, 0, size - 11, 6, 3);
        }
        return out;
    }

    private void fill(boolean[] out, int x, int y, int width, int height) {
        for (int row = y; row < y + height; row++) Arrays.fill(out, row * size + x, row * size + x + width, true);
    }

    private static boolean masked(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            default: return ((x + y) % 2 + x * y % 3) % 2 == 0;
        }
    }

    /** The corrected data bytes, or null when too much is damaged. */
    private byte[] data(boolean[] modules, int level, int mask) {
        boolean[] fixed = fixed();
        int free = 0;
        for (boolean each : fixed) if (!each) free++;
        byte[] all = new byte[free / 8];
        int bit = 0;
        // Pairs of columns from the right, up and down in turn. The column of the dotted line is left out.
        for (int right = size - 1; right > 0; right -= 2) {
            if (right == 6) right = 5;
            boolean up = (right + 1 & 2) == 0;
            for (int i = 0; i < size; i++) {
                int y = up ? size - 1 - i : i;
                for (int x = right; x > right - 2; x--) {
                    int at = y * size + x;
                    if (fixed[at] || bit >= all.length * 8) continue;
                    if (modules[at] ^ masked(mask, x, y)) all[bit >> 3] |= (byte) (128 >> (bit & 7));
                    bit++;
                }
            }
        }

        int checks = CHECK_BYTES[level][version - 1];
        int blocks = BLOCK_COUNT[level][version - 1];
        int least = all.length / blocks - checks;
        int longer = all.length % blocks;
        // In the smallest codes some of the check bytes only tell that the reading is wrong.
        int kept = version == 1 ? (level == 0 ? 3 : level == 1 ? 2 : 1) : level == 0 && version == 2 ? 2 : level == 0 && version == 3 ? 1 : 0;
        byte[] out = new byte[all.length - blocks * checks];
        int filled = 0;
        for (int b = 0; b < blocks; b++) {
            // The last blocks are one byte longer.
            int own = least + (b >= blocks - longer ? 1 : 0);
            int[] block = new int[own + checks];
            for (int i = 0; i < own; i++) {
                block[i] = all[i < least ? i * blocks + b : least * blocks + b - (blocks - longer)] & 0xFF;
            }
            for (int i = 0; i < checks; i++) block[own + i] = all[out.length + i * blocks + b] & 0xFF;
            if (!QrRepair.repair(block, checks, (checks - kept) / 2)) return null;
            for (int i = 0; i < own; i++) out[filled++] = (byte) block[i];
        }
        return out;
    }
}
