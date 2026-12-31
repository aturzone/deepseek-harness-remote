package ir.aturzone.openhub.media;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Finds one QR code in a grey picture and reads it, turned in any direction, tilted, mirrored, or light on dark. The
 * work has a fixed upper limit, and a picture without a readable code gives null. Nothing of a picture is kept after
 * the call except in buffers that the next one overwrites. For one thread. It has no Android class, so host tests cover it.
 */
public final class QrReader {
    /** The ways to look at a picture. One is enough for most codes; a caller can spread them over several pictures. */
    public static final int PASSES = 4;
    /** Smaller pictures are not halved: a square of the code would vanish. */
    private static final int LEAST_HALVED = 240;
    /** The most large squares that are looked at, and the most threes of them. */
    private static final int MOST_FINDERS = 14;
    private static final int MOST_THREES = 14;

    private static final class Finder {
        double x;
        double y;
        /** The width of one module along the rows and along the columns of the picture. */
        double unit;
        int seen = 1;
    }

    /** Three large squares that can belong to one code, by their middles. */
    private static final class Three {
        Finder corner;
        Finder right;
        Finder below;
        double doubt;
    }

    private byte[] halved = new byte[0];
    private byte[] turned = new byte[0];
    private byte[] limits = new byte[0];

    // The picture of this pass.
    private byte[] luma;
    private int width;
    private int height;

    /** All passes. {@code grey} holds {@code width * height} pixels row by row. */
    public String read(byte[] grey, int width, int height) {
        for (int pass = 0; pass < PASSES; pass++) {
            String text = read(grey, width, height, pass);
            if (text != null) return text;
        }
        return null;
    }

    /**
     * One pass: 0 at half size, 1 at full size, 2 and 3 the same for a light code on a dark ground. The text, "" when
     * the code was read but holds no text, or null.
     */
    public String read(byte[] grey, int width, int height, int pass) {
        if (width < 21 || height < 21 || grey.length < (long) width * height) return null;
        luma = grey;
        this.width = width;
        this.height = height;
        if (pass % 2 == 0) {
            if (Math.min(width, height) < LEAST_HALVED) return null;
            halve();
        }
        if (pass >= 2) turnOver();
        threshold();
        String text = null;
        for (Three three : threes(finders())) {
            text = read(three);
            if (text != null) break;
        }
        luma = null;
        return text;
    }

    /** Lets go of the last picture. */
    public void forget() {
        halved = new byte[0];
        turned = new byte[0];
        limits = new byte[0];
    }

    // --- Dark and light

    private void halve() {
        int w = width / 2;
        int h = height / 2;
        if (halved.length < w * h) halved = new byte[w * h];
        for (int y = 0; y < h; y++) {
            int from = 2 * y * width;
            for (int x = 0; x < w; x++, from += 2) {
                halved[y * w + x] = (byte) ((luma[from] & 0xFF) + (luma[from + 1] & 0xFF)
                        + (luma[from + width] & 0xFF) + (luma[from + width + 1] & 0xFF) + 2 >> 2);
            }
        }
        luma = halved;
        width = w;
        height = h;
    }

    private void turnOver() {
        int size = width * height;
        if (turned.length < size) turned = new byte[size];
        for (int i = 0; i < size; i++) turned[i] = (byte) ~luma[i];
        luma = turned;
    }

    /** A pixel is dark when it is darker than the mean of a wide square around it, so a shadow does no harm. */
    private void threshold() {
        if (limits.length < width * height) limits = new byte[width * height];
        int reach = Math.max(8, Math.min(width, height) / 9);
        int[] columns = new int[width];
        int rows = 0;
        for (int y = 0; y < Math.min(reach, height); y++, rows++) {
            for (int x = 0; x < width; x++) columns[x] += luma[y * width + x] & 0xFF;
        }
        for (int y = 0; y < height; y++) {
            if (y + reach < height) {
                rows++;
                for (int x = 0; x < width; x++) columns[x] += luma[(y + reach) * width + x] & 0xFF;
            }
            if (y - reach - 1 >= 0) {
                rows--;
                for (int x = 0; x < width; x++) columns[x] -= luma[(y - reach - 1) * width + x] & 0xFF;
            }
            int sum = 0;
            int wide = 0;
            for (int x = 0; x < Math.min(reach, width); x++, wide++) sum += columns[x];
            for (int x = 0; x < width; x++) {
                if (x + reach < width) {
                    sum += columns[x + reach];
                    wide++;
                }
                if (x - reach - 1 >= 0) {
                    sum -= columns[x - reach - 1];
                    wide--;
                }
                int mean = sum / (rows * wide);
                limits[y * width + x] = (byte) Math.max(0, mean - 2 - (mean >> 5));
            }
        }
    }

    private boolean dark(int at) {
        return (luma[at] & 0xFF) < (limits[at] & 0xFF);
    }

    private boolean dark(double x, double y) {
        int column = (int) Math.floor(x);
        int row = (int) Math.floor(y);
        return column >= 0 && row >= 0 && column < width && row < height && dark(row * width + column);
    }

    // --- The three large squares

    /** Every line through the middle of such a square crosses dark, light, dark, light, dark as 1, 1, 3, 1, 1. */
    private static boolean isFinder(double a, double b, double c, double d, double e) {
        double unit = (a + b + c + d + e) / 7;
        double most = unit * 0.7;
        return unit >= 1 && Math.abs(a - unit) < most && Math.abs(b - unit) < most && Math.abs(c - 3 * unit) < 1.8 * most
                && Math.abs(d - unit) < most && Math.abs(e - unit) < most;
    }

    private List<Finder> finders() {
        List<Finder> found = new ArrayList<>();
        int step = Math.max(1, Math.min(width, height) / 240);
        int[] run = new int[5];
        for (int y = step / 2; y < height; y += step) {
            Arrays.fill(run, 0);
            boolean last = false;
            int from = y * width;
            for (int x = 0; x <= width; x++) {
                boolean now = x < width && dark(from + x);
                if (now == last && x < width) {
                    run[4]++;
                    continue;
                }
                // A dark run has ended, and it can be the fifth.
                if (last && run[0] > 0 && isFinder(run[0], run[1], run[2], run[3], run[4])) {
                    note(found, x - run[4] - run[3] - run[2] / 2.0, y + 0.5);
                }
                run[0] = run[1];
                run[1] = run[2];
                run[2] = run[3];
                run[3] = run[4];
                run[4] = 1;
                last = now;
            }
        }
        found.sort((a, b) -> b.seen - a.seen);
        return found.size() > MOST_FINDERS ? new ArrayList<>(found.subList(0, MOST_FINDERS)) : found;
    }

    private void note(List<Finder> found, double x, double y) {
        double[] down = span(x, y, 0, 1);
        if (down == null) return;
        y += (down[1] - down[0]) / 2;
        double[] across = span(x, y, 1, 0);
        if (across == null) return;
        x += (across[1] - across[0]) / 2;
        double high = down[0] + down[1];
        double wide = across[0] + across[1];
        if (high > 3 * wide || wide > 3 * high) return;
        double unit = (high + wide) / 14;
        for (Finder each : found) {
            if (Math.abs(each.x - x) > 1.5 * unit || Math.abs(each.y - y) > 1.5 * unit) continue;
            each.x = (each.x * each.seen + x) / (each.seen + 1);
            each.y = (each.y * each.seen + y) / (each.seen + 1);
            each.unit = (each.unit * each.seen + unit) / (each.seen + 1);
            each.seen++;
            return;
        }
        Finder next = new Finder();
        next.x = x;
        next.y = y;
        next.unit = unit;
        found.add(next);
    }

    /**
     * How far a large square reaches from a point near its middle, against the direction and along it. Null when the
     * line does not cross one.
     */
    private double[] span(double x, double y, double dx, double dy) {
        double longest = Math.max(Math.abs(dx), Math.abs(dy));
        dx /= longest;
        dy /= longest;
        double[] ends = new double[6];
        for (int side = 0; side < 2; side++) {
            double sign = side == 0 ? -1 : 1;
            boolean want = true;
            int crossed = 0;
            for (int i = 0; crossed < 3; i++) {
                double px = x + sign * i * dx;
                double py = y + sign * i * dy;
                boolean inside = px >= 0 && py >= 0 && px < width && py < height;
                if (inside && dark(px, py) == want) continue;
                if (i == 0) return null;
                // The outer edge can be that of the picture.
                if (!inside && crossed < 2) return null;
                ends[side * 3 + crossed++] = i - 0.5;
                want = !want;
            }
        }
        if (!isFinder(ends[2] - ends[1], ends[1] - ends[0], ends[0] + ends[3], ends[4] - ends[3], ends[5] - ends[4])) return null;
        double length = Math.hypot(dx, dy);
        return new double[] {ends[2] * length, ends[5] * length};
    }

    private static List<Three> threes(List<Finder> all) {
        List<Three> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            for (int k = i + 1; k < all.size(); k++) {
                for (int m = k + 1; m < all.size(); m++) {
                    Three three = three(all.get(i), all.get(k), all.get(m));
                    if (three != null) out.add(three);
                }
            }
        }
        out.sort((a, b) -> Double.compare(a.doubt, b.doubt));
        return out.size() > MOST_THREES ? out.subList(0, MOST_THREES) : out;
    }

    private static double distance(Finder a, Finder b) {
        return Math.hypot(a.x - b.x, a.y - b.y);
    }

    /** Null when the three cannot be the corners of one code. */
    private static Three three(Finder a, Finder b, Finder c) {
        double least = Math.min(a.unit, Math.min(b.unit, c.unit));
        double most = Math.max(a.unit, Math.max(b.unit, c.unit));
        if (most > 2.2 * least) return null;
        double ab = distance(a, b);
        double bc = distance(b, c);
        double ca = distance(c, a);
        // The corner lies opposite the longest side.
        Finder corner = ab >= bc && ab >= ca ? c : bc >= ca ? a : b;
        Finder one = corner == a ? b : a;
        Finder two = corner == c ? b : c;
        double x1 = one.x - corner.x;
        double y1 = one.y - corner.y;
        double x2 = two.x - corner.x;
        double y2 = two.y - corner.y;
        double first = Math.hypot(x1, y1);
        double second = Math.hypot(x2, y2);
        if (Math.min(first, second) < 9 * least || Math.max(first, second) > 230 * most) return null;
        double stretch = Math.max(first, second) / Math.min(first, second);
        double slant = Math.abs(x1 * x2 + y1 * y2) / (first * second);
        if (stretch > 2.2 || slant > 0.65) return null;
        Three out = new Three();
        out.corner = corner;
        boolean ahead = x1 * y2 - y1 * x2 > 0;
        out.right = ahead ? one : two;
        out.below = ahead ? two : one;
        out.doubt = stretch - 1 + slant + (most / least - 1) - 0.02 * Math.min(10, Math.min(a.seen, Math.min(b.seen, c.seen)));
        return out;
    }

    // --- The grid

    private String read(Three three) {
        Finder a = three.corner;
        Finder b = three.right;
        Finder c = three.below;
        double across = unit(a, b);
        double down = unit(a, c);
        double guess = (distance(a, b) / across + distance(a, c) / down) / 2 + 7;
        int near = (int) Math.round((guess - 17) / 4);
        // The dotted lines between the large squares say the size exactly, when they can be counted.
        int[] versions = {
            dotted(a, b, c, down, unit(b, a, c)), dotted(a, c, b, across, unit(c, a, b)), near, near + 1, near - 1, near + 2, near - 2,
        };
        for (int i = 0; i < versions.length; i++) {
            int version = versions[i];
            boolean known = version < 1 || version > 40 || Math.abs(version - guess / 4 + 17 / 4.0) > 2 + version / 5.0;
            for (int k = 0; k < i; k++) known |= versions[k] == version;
            if (known) continue;
            String text = read(three, version);
            if (text != null) return text;
        }
        return null;
    }

    /** The length of a module on the way from one large square to another, measured at both. */
    private double unit(Finder from, Finder to) {
        return (unit(from, from, to) + unit(to, from, to)) / 2;
    }

    /** The same at {@code at} only. */
    private double unit(Finder at, Finder from, Finder to) {
        double[] span = span(at.x, at.y, to.x - from.x, to.y - from.y);
        return span == null ? at.unit : (span[0] + span[1]) / 7;
    }

    /** The version that the dotted line between two large squares tells, or 0. */
    private int dotted(Finder from, Finder to, Finder side, double near, double far) {
        double length = distance(from, side);
        double dx = (side.x - from.x) / length;
        double dy = (side.y - from.y) / length;
        double x1 = from.x + 3 * near * dx;
        double y1 = from.y + 3 * near * dy;
        double x2 = to.x + 3 * far * dx;
        double y2 = to.y + 3 * far * dy;
        int steps = (int) (2 * Math.hypot(x2 - x1, y2 - y1));
        boolean last = true;
        int crossed = 0;
        for (int i = 0; i <= steps; i++) {
            boolean now = dark(x1 + (x2 - x1) * i / steps, y1 + (y2 - y1) * i / steps);
            if (now != last) crossed++;
            last = now;
        }
        int size = crossed + 13;
        return size % 4 == 1 ? (size - 17) / 4 : 0;
    }

    private String read(Three three, int version) {
        String text = read(three, version, true);
        return text != null ? text : read(three, version, false);
    }

    private String read(Three three, int version, boolean tilted) {
        int size = 17 + 4 * version;
        double[] grid = grid(three, size, version, tilted);
        if (grid == null) return null;
        QrMatrix matrix = new QrMatrix(size, sample(grid, size));
        String text = matrix.read();
        if (text != null) return text;
        int named = matrix.named();
        if (named == 0 || Math.abs(named - version) > 4 || named == version) return null;
        size = 17 + 4 * named;
        grid = grid(three, size, named, tilted);
        return grid == null ? null : new QrMatrix(size, sample(grid, size)).read();
    }

    /** Where the modules lie: 8 numbers of a projection from modules to pixels. Null when no code is there. */
    private double[] grid(Three three, int size, int version, boolean tilted) {
        Finder a = three.corner;
        Finder b = three.right;
        Finder c = three.below;
        double far = size - 3.5;
        double[] from = {3.5, 3.5, far, 3.5, 3.5, far, far, far};
        double[] to = {a.x, a.y, b.x, b.y, c.x, c.y, b.x + c.x - a.x, b.y + c.y - a.y};
        if (tilted) {
            // What is farther away has smaller modules, and that tells where the lines of the code meet.
            double right = nearer(a, b);
            double below = nearer(a, c);
            double last = right + below - 1;
            if (last < 0.3) return null;
            to[6] = (right * b.x + below * c.x - a.x) / last;
            to[7] = (right * b.y + below * c.y - a.y) / last;
        }
        double[] best = projection(from, to);
        // The three squares and the dotted lines hardly depend on the fourth corner, so most wrong guesses end here.
        if (best == null || frame(best, size) < 0.7) return null;
        double x = x(best, size - 6.5, size - 6.5);
        double y = y(best, size - 6.5, size - 6.5);
        double ux = x(best, size - 5.5, size - 6.5) - x;
        double uy = y(best, size - 5.5, size - 6.5) - y;
        double vx = x(best, size - 6.5, size - 5.5) - x;
        double vy = y(best, size - 6.5, size - 5.5) - y;
        if (version >= 2) {
            double[] small = small(x, y, ux, uy, vx, vy, 3 + size / 9.0, 0.5);
            if (small != null) {
                double[] near = from.clone();
                double[] found = to.clone();
                near[6] = size - 6.5;
                near[7] = size - 6.5;
                found[6] = small[0];
                found[7] = small[1];
                double[] grid = projection(near, found);
                if (grid != null && version >= 7) grid = refined(grid, near, found, version);
                if (grid != null && frame(grid, size) >= 0.8) return grid;
            }
        }
        // Without a small square the fourth corner is where the modules look most even inside.
        if (size > 41) return frame(best, size) >= 0.8 ? best : null;
        double most = evenness(best, size);
        x = to[6];
        y = to[7];
        for (int i = -8; i <= 8; i++) {
            for (int k = -8; k <= 8; k++) {
                to[6] = x + (i * ux + k * vx) * 0.5;
                to[7] = y + (i * uy + k * vy) * 0.5;
                double[] next = projection(from, to);
                double even = next == null ? 0 : evenness(next, size);
                if (even > most) {
                    most = even;
                    best = next;
                }
            }
        }
        return frame(best, size) >= 0.8 ? best : null;
    }

    /** How much farther away the second square is than the first, from the module lengths on the line between them. */
    private double nearer(Finder from, Finder to) {
        return Math.max(0.6, Math.min(1.7, Math.sqrt(unit(from, from, to) / unit(to, from, to))));
    }

    /** The share of the large squares and dotted lines that is as it must be. */
    private double frame(double[] grid, int size) {
        int good = 0;
        int all = 0;
        for (int i = 0; i < 7; i++) {
            for (int k = 0; k < 7; k++) {
                int ring = Math.max(Math.abs(i - 3), Math.abs(k - 3));
                boolean want = ring != 2;
                if (dark(grid, i, k) == want) good++;
                if (dark(grid, size - 1 - i, k) == want) good++;
                if (dark(grid, i, size - 1 - k) == want) good++;
                all += 3;
            }
        }
        for (int i = 8; i < size - 8; i++, all += 2) {
            if (dark(grid, i, 6) == (i % 2 == 0)) good++;
            if (dark(grid, 6, i) == (i % 2 == 0)) good++;
        }
        return (double) good / all;
    }

    private boolean dark(double[] grid, double column, double row) {
        return dark(x(grid, column + 0.5, row + 0.5), y(grid, column + 0.5, row + 0.5));
    }

    /** How many modules have one colour in their middle and near their corners. */
    private double evenness(double[] grid, int size) {
        int even = 0;
        for (int row = 0; row < size; row++) {
            for (int column = 0; column < size; column++) {
                boolean middle = dark(grid, column, row);
                if (dark(grid, column - 0.3, row - 0.3) == middle) even++;
                if (dark(grid, column + 0.3, row - 0.3) == middle) even++;
                if (dark(grid, column - 0.3, row + 0.3) == middle) even++;
                if (dark(grid, column + 0.3, row + 0.3) == middle) even++;
            }
        }
        return even;
    }

    /** The middle of a small square near a place, or null. {@code u} and {@code v} are one module along each axis. */
    private double[] small(double x, double y, double ux, double uy, double vx, double vy, double reach, double step) {
        int most = 20;
        double nearest = 0;
        double[] best = null;
        int steps = (int) Math.ceil(reach / step);
        for (int i = -steps; i <= steps; i++) {
            for (int k = -steps; k <= steps; k++) {
                double px = x + (i * ux + k * vx) * step;
                double py = y + (i * uy + k * vy) * step;
                if (!dark(px, py)) continue;
                int good = 0;
                for (int row = -2; row <= 2 && good + (3 - row) * 5 > most; row++) {
                    for (int column = -2; column <= 2; column++) {
                        boolean want = Math.max(Math.abs(row), Math.abs(column)) != 1;
                        if (dark(px + column * ux + row * vx, py + column * uy + row * vy) == want) good++;
                    }
                }
                double away = Math.hypot(i, k);
                if (good > most || (good == most && best != null && away < nearest)) {
                    most = good;
                    nearest = away;
                    best = new double[] {px, py};
                }
            }
        }
        return best == null ? null : middle(best, ux, uy, vx, vy);
    }

    /** The middle of the one dark module around a point. */
    private double[] middle(double[] at, double ux, double uy, double vx, double vy) {
        double sumX = 0;
        double sumY = 0;
        int count = 0;
        for (double i = -1; i <= 1; i += 0.125) {
            for (double k = -1; k <= 1; k += 0.125) {
                if (Math.abs(i) + Math.abs(k) > 1.5) continue;
                double x = at[0] + i * ux + k * vx;
                double y = at[1] + i * uy + k * vy;
                if (!dark(x, y)) continue;
                sumX += x;
                sumY += y;
                count++;
            }
        }
        return count == 0 ? at : new double[] {sumX / count, sumY / count};
    }

    /** Uses every small square of a large code, because an error of the four corners grows between them. */
    private double[] refined(double[] grid, double[] from, double[] to, int version) {
        int[] middles = QrMatrix.alignment(version);
        int most = middles.length * middles.length + 1;
        double[] modules = new double[2 * most];
        double[] pixels = new double[2 * most];
        System.arraycopy(from, 0, modules, 0, 8);
        System.arraycopy(to, 0, pixels, 0, 8);
        int count = 4;
        // From the known corner outwards, so that each step begins close to the truth.
        for (int sum = 2 * middles.length - 3; sum > 0; sum--) {
            for (int i = Math.min(sum, middles.length - 1); i >= 0 && sum - i < middles.length; i--) {
                int k = sum - i;
                if (!QrMatrix.hasAlignment(middles.length, i, k)) continue;
                double column = middles[i] + 0.5;
                double row = middles[k] + 0.5;
                double x = x(grid, column, row);
                double y = y(grid, column, row);
                double ux = x(grid, column + 1, row) - x;
                double uy = y(grid, column + 1, row) - y;
                double vx = x(grid, column, row + 1) - x;
                double vy = y(grid, column, row + 1) - y;
                double[] small = small(x, y, ux, uy, vx, vy, 1.5, 0.25);
                if (small == null) continue;
                modules[2 * count] = column;
                modules[2 * count + 1] = row;
                pixels[2 * count] = small[0];
                pixels[2 * count + 1] = small[1];
                count++;
            }
            double[] next = projection(Arrays.copyOf(modules, 2 * count), Arrays.copyOf(pixels, 2 * count));
            if (next != null) grid = next;
        }
        return grid;
    }

    private static double x(double[] g, double column, double row) {
        return (g[0] * column + g[1] * row + g[2]) / (g[6] * column + g[7] * row + 1);
    }

    private static double y(double[] g, double column, double row) {
        return (g[3] * column + g[4] * row + g[5]) / (g[6] * column + g[7] * row + 1);
    }

    /** The projection that fits four or more pairs of points best, or null when there is none. */
    private static double[] projection(double[] from, double[] to) {
        double[][] sums = new double[8][9];
        double[] row = new double[9];
        // Numbers of a similar size keep the sums exact enough.
        double scale = 1 / 100.0;
        for (int i = 0; i < from.length; i += 2) {
            double u = from[i] * scale;
            double v = from[i + 1] * scale;
            for (int axis = 0; axis < 2; axis++) {
                double target = to[i + axis] * scale;
                Arrays.fill(row, 0);
                row[3 * axis] = u;
                row[3 * axis + 1] = v;
                row[3 * axis + 2] = 1;
                row[6] = -u * target;
                row[7] = -v * target;
                row[8] = target;
                for (int j = 0; j < 8; j++) for (int k = 0; k < 9; k++) sums[j][k] += row[j] * row[k];
            }
        }
        for (int i = 0; i < 8; i++) {
            int pivot = i;
            for (int k = i + 1; k < 8; k++) if (Math.abs(sums[k][i]) > Math.abs(sums[pivot][i])) pivot = k;
            double[] swap = sums[i];
            sums[i] = sums[pivot];
            sums[pivot] = swap;
            if (Math.abs(sums[i][i]) < 1e-12) return null;
            for (int k = 0; k < 8; k++) {
                if (k == i) continue;
                double factor = sums[k][i] / sums[i][i];
                for (int j = i; j < 9; j++) sums[k][j] -= factor * sums[i][j];
            }
        }
        double[] out = new double[8];
        for (int i = 0; i < 8; i++) out[i] = sums[i][8] / sums[i][i];
        out[2] /= scale;
        out[5] /= scale;
        out[6] *= scale;
        out[7] *= scale;
        return out;
    }

    /** Whether each module is dark, from five points around its middle. */
    private boolean[] sample(double[] grid, int size) {
        boolean[] out = new boolean[size * size];
        for (int row = 0; row < size; row++) {
            for (int column = 0; column < size; column++) {
                double sum = 2 * depth(grid, column + 0.5, row + 0.5);
                sum += depth(grid, column + 0.3, row + 0.5) + depth(grid, column + 0.7, row + 0.5);
                sum += depth(grid, column + 0.5, row + 0.3) + depth(grid, column + 0.5, row + 0.7);
                out[row * size + column] = sum > 0;
            }
        }
        return out;
    }

    /** How much darker than its surroundings the picture is there, between the pixels too. */
    private double depth(double[] grid, double column, double row) {
        double x = x(grid, column, row) - 0.5;
        double y = y(grid, column, row) - 0.5;
        int left = (int) Math.floor(x);
        int top = (int) Math.floor(y);
        if (left < 0 || top < 0 || left + 1 >= width || top + 1 >= height) return 0;
        double right = x - left;
        double low = y - top;
        int at = top * width + left;
        double above = depth(at) * (1 - right) + depth(at + 1) * right;
        double below = depth(at + width) * (1 - right) + depth(at + width + 1) * right;
        return above * (1 - low) + below * low;
    }

    private int depth(int at) {
        return (limits[at] & 0xFF) - (luma[at] & 0xFF);
    }
}
