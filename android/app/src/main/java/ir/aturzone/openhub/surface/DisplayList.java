package ir.aturzone.openhub.surface;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One picture as Blood describes it, equal to core/surface/displaylist.blood: shapes and texts from back to front,
 * and the places that can be pressed. Lengths are in 64ths of a dp. It has no Android class, so host tests cover it.
 */
public final class DisplayList {
    public static final int MOVE = 1;
    public static final int LINE = 2;
    public static final int CUBIC = 3;
    public static final int CLOSE = 4;

    private static final int VERSION = 1;
    private static final int MOST_OPS = 512;
    private static final int MOST_VERBS = 1024;
    private static final int MOST_TEXT = 2048;
    private static final int MOST_HITS = 16;
    private static final int MOST_FONTS = 8;

    /** The first verb is MOVE. What lies inside is decided by the even-odd rule. */
    public static final class Shape {
        public final byte[] verbs;
        /** Two for MOVE and LINE, six for CUBIC and none for CLOSE, one verb after the other. */
        public final int[] points;

        Shape(byte[] verbs, int[] points) {
            this.verbs = verbs;
            this.points = points;
        }
    }

    /** A shape or a text. */
    public static final class Op {
        public final int argb;
        /** Null for a text. */
        public final Shape shape;
        /** Of the line along the shape. 0 when it is filled. */
        public final int stroke;
        /** Null for a shape. */
        public final String text;
        /** An asset, or empty for the monospace face of the phone. */
        public final String font;
        public final int size;
        /** The left end of the text. */
        public final int x;
        public final int baseline;

        private Op(int argb, Shape shape, int stroke, String text, String font, int size, int x, int baseline) {
            this.argb = argb;
            this.shape = shape;
            this.stroke = stroke;
            this.text = text;
            this.font = font;
            this.size = size;
            this.x = x;
            this.baseline = baseline;
        }
    }

    /** A place that can be pressed. A later one lies on top of an earlier one. */
    public static final class Hit {
        public final int x;
        public final int y;
        public final int width;
        public final int height;
        /** Read by TalkBack. */
        public final String label;
        /** Only Blood knows what it means. */
        public final String target;

        Hit(int x, int y, int width, int height, String label, String target) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.label = label;
            this.target = target;
        }
    }

    public final int width;
    public final int height;
    public final List<Op> ops;
    public final List<Hit> hits;

    private DisplayList(int width, int height, List<Op> ops, List<Hit> hits) {
        this.width = width;
        this.height = height;
        this.ops = Collections.unmodifiableList(ops);
        this.hits = Collections.unmodifiableList(hits);
    }

    /** Throws IllegalArgumentException for a list that breaks a rule. Nothing of such a list is drawn. */
    public static DisplayList decode(byte[] bytes) {
        WidgetCodec.Reader in = new WidgetCodec.Reader(bytes);
        if (in.u16() != VERSION) throw new IllegalArgumentException("version");
        int width = in.length();
        int height = in.length();
        String[] fonts = new String[upTo(MOST_FONTS, in.u8())];
        for (int i = 0; i < fonts.length; i++) fonts[i] = in.text(MOST_TEXT);
        List<Op> ops = new ArrayList<>();
        for (int left = upTo(MOST_OPS, in.u16()); left > 0; left--) ops.add(op(in, fonts));
        List<Hit> hits = new ArrayList<>();
        for (int left = upTo(MOST_HITS, in.u8()); left > 0; left--) hits.add(hit(in, width, height));
        in.end();
        return new DisplayList(width, height, ops, hits);
    }

    private static int upTo(int most, int count) {
        if (count > most) throw new IllegalArgumentException("count");
        return count;
    }

    private static Op op(WidgetCodec.Reader in, String[] fonts) {
        switch (in.u8()) {
            case 1:
                return new Op(in.i32(), shape(in), 0, null, null, 0, 0, 0);
            case 2: {
                int argb = in.i32();
                int stroke = in.length();
                return new Op(argb, shape(in), stroke, null, null, 0, 0, 0);
            }
            case 3: {
                int font = in.u8();
                if (font >= fonts.length) throw new IllegalArgumentException("font");
                int size = in.length();
                int argb = in.i32();
                int x = in.i32();
                int baseline = in.i32();
                return new Op(argb, null, 0, in.text(MOST_TEXT), fonts[font], size, x, baseline);
            }
            default:
                throw new IllegalArgumentException("op");
        }
    }

    private static Shape shape(WidgetCodec.Reader in) {
        byte[] verbs = new byte[upTo(MOST_VERBS, in.u16())];
        if (verbs.length == 0) throw new IllegalArgumentException("empty shape");
        int[] points = new int[6 * verbs.length];
        int filled = 0;
        for (int i = 0; i < verbs.length; i++) {
            int verb = in.u8();
            if (verb < MOVE || verb > CLOSE || (i == 0 && verb != MOVE)) throw new IllegalArgumentException("verb");
            verbs[i] = (byte) verb;
            for (int left = verb == CLOSE ? 0 : verb == CUBIC ? 6 : 2; left > 0; left--) points[filled++] = in.i32();
        }
        return new Shape(verbs, Arrays.copyOf(points, filled));
    }

    private static Hit hit(WidgetCodec.Reader in, int width, int height) {
        int x = in.i32();
        int y = in.i32();
        int w = in.length();
        int h = in.length();
        if (x < 0 || y < 0 || w > width - x || h > height - y) throw new IllegalArgumentException("hit");
        return new Hit(x, y, w, h, in.text(MOST_TEXT), in.text(MOST_TEXT));
    }
}
