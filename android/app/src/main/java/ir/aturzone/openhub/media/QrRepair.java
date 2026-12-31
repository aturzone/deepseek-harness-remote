package ir.aturzone.openhub.media;

/**
 * Reed-Solomon codes over GF(256) with the polynomial 0x11D and the generator 2, as QR codes use them. It has no Android
 * class, so host tests cover it.
 */
final class QrRepair {
    private static final int[] POWER = new int[510];
    private static final int[] LOG = new int[256];

    static {
        int value = 1;
        for (int i = 0; i < 255; i++) {
            POWER[i] = value;
            POWER[i + 255] = value;
            LOG[value] = i;
            value <<= 1;
            if (value > 255) value ^= 0x11D;
        }
    }

    private QrRepair() {}

    private static int times(int a, int b) {
        return a == 0 || b == 0 ? 0 : POWER[LOG[a] + LOG[b]];
    }

    private static int over(int a, int b) {
        return a == 0 ? 0 : POWER[LOG[a] + 255 - LOG[b]];
    }

    /**
     * Corrects {@code block} in place. Its last {@code checks} bytes are the check bytes. False when more than
     * {@code most} bytes are wrong; the block is then of no use.
     */
    static boolean repair(int[] block, int checks, int most) {
        int[] syndromes = new int[checks];
        if (clean(block, syndromes)) return true;

        // Berlekamp-Massey: the shortest register that makes the syndromes. locator[0] is the constant term.
        int[] locator = new int[checks + 1];
        int[] before = new int[checks + 1];
        locator[0] = 1;
        before[0] = 1;
        int length = 0;
        int shift = 1;
        int scale = 1;
        for (int n = 0; n < checks; n++) {
            int gap = syndromes[n];
            for (int i = 1; i <= length; i++) gap ^= times(locator[i], syndromes[n - i]);
            if (gap == 0) {
                shift++;
                continue;
            }
            int[] old = 2 * length <= n ? locator.clone() : null;
            int factor = over(gap, scale);
            for (int i = 0; i + shift <= checks; i++) locator[i + shift] ^= times(factor, before[i]);
            if (old == null) {
                shift++;
            } else {
                length = n + 1 - length;
                before = old;
                scale = gap;
                shift = 1;
            }
        }
        if (length > most) return false;

        // evaluator = syndromes * locator, without what is above the check bytes.
        int[] evaluator = new int[checks];
        for (int i = 0; i < checks; i++) {
            for (int k = 0; k <= Math.min(i, length); k++) evaluator[i] ^= times(locator[k], syndromes[i - k]);
        }
        int found = 0;
        for (int place = 0; place < block.length; place++) {
            int inverse = (255 - place % 255) % 255;
            if (at(locator, length, inverse) != 0) continue;
            // Forney. In characteristic 2 the derivative keeps the odd terms only.
            int slope = 0;
            for (int i = 1; i <= length; i += 2) slope ^= times(locator[i], POWER[inverse * (i - 1) % 255]);
            if (slope == 0) return false;
            int value = over(at(evaluator, checks - 1, inverse), slope);
            block[block.length - 1 - place] ^= times(value, POWER[place % 255]);
            found++;
        }
        return found == length && clean(block, syndromes);
    }

    /** The value of a polynomial at 2^{@code power}. */
    private static int at(int[] terms, int degree, int power) {
        int sum = 0;
        for (int i = 0; i <= degree; i++) sum ^= times(terms[i], POWER[power * i % 255]);
        return sum;
    }

    /** Fills {@code syndromes}. True when all are zero, so that the block is whole. */
    private static boolean clean(int[] block, int[] syndromes) {
        boolean whole = true;
        for (int i = 0; i < syndromes.length; i++) {
            int sum = 0;
            for (int each : block) sum = times(sum, POWER[i]) ^ each;
            syndromes[i] = sum;
            whole &= sum == 0;
        }
        return whole;
    }
}
