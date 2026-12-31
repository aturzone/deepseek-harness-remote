package ir.aturzone.openhub.surface;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Payloads of the WIDGET ops, equal to core/port/widget.blood. Lengths are in 64ths of a dp. It has no Android
 * class, so host tests cover it.
 */
public final class WidgetCodec {
    public static final int UNIT = 64;
    /** The longest side of a picture. */
    public static final int LARGEST = 4096 * UNIT;
    public static final int MOST_PLACES = 4;
    /** No limit to the width of a text. */
    public static final long ANY_ROOM = 0xFFFFFFFFL;
    private static final int MOST_ASKED = 256;
    /** Blood reads the minutes east of UTC without a sign. */
    private static final int ZONE_BASE = 1440;

    /** Which appearance of the phone a picture is for. */
    public enum Shown { ALWAYS, IN_LIGHT, IN_DARK }

    public static final class Size {
        public final int width;
        public final int height;

        public Size(int width, int height) {
            if (width < 1 || height < 1 || width > LARGEST || height > LARGEST) throw new IllegalArgumentException("size");
            this.width = width;
            this.height = height;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Size && ((Size) other).width == width && ((Size) other).height == height;
        }

        @Override public int hashCode() {
            return 31 * width + height;
        }
    }

    /** A text to measure. */
    public static final class Ask {
        /** An asset, or empty for the monospace face of the phone. */
        public final String font;
        public final int size;
        public final String text;
        /** What follows a beginning that had to be cut. */
        public final String tail;
        public final long room;

        Ask(String font, int size, String text, String tail, long room) {
            this.font = font;
            this.size = size;
            this.text = text;
            this.tail = tail;
            this.room = room;
        }
    }

    public static final class Measured {
        public final long width;
        /** Code points of the text that are left. */
        public final int kept;
        /** From the baseline up, and down. Both count from 0. */
        public final long ascent;
        public final long descent;

        public Measured(long width, int kept, long ascent, long descent) {
            this.width = width;
            this.kept = kept;
            this.ascent = ascent;
            this.descent = descent;
        }
    }

    public static final class Picture {
        /** Its index in the sizes of WIDGET_SHOW. */
        public final int place;
        public final Shown shown;
        /** For {@link DisplayList#decode}. */
        public final byte[] list;

        Picture(int place, Shown shown, byte[] list) {
            this.place = place;
            this.shown = shown;
            this.list = list;
        }
    }

    private WidgetCodec() {}

    /** {@code both}: a widget can hold a picture for each appearance. {@code zone}: minutes east of UTC. */
    public static byte[] show(boolean dark, boolean both, int zone, float fontScale, List<Size> sizes) {
        if (sizes.isEmpty() || sizes.size() > MOST_PLACES) throw new IllegalArgumentException("sizes");
        ByteBuffer out = ByteBuffer.allocate(10 + 8 * sizes.size()).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) ((dark ? 1 : 0) | (both ? 2 : 0))).putInt(zone + ZONE_BASE)
                .putInt(Math.round(fontScale * UNIT)).put((byte) sizes.size());
        for (Size size : sizes) out.putInt(size.width).putInt(size.height);
        return out.array();
    }

    public static List<Ask> asks(byte[] payload) {
        Reader in = new Reader(payload);
        int count = in.u16();
        if (count > MOST_ASKED) throw new IllegalArgumentException("count");
        List<Ask> asks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            asks.add(new Ask(in.text(payload.length), in.length(), in.text(payload.length), in.text(payload.length), in.u32()));
        }
        in.end();
        return asks;
    }

    public static byte[] measured(List<Measured> all) {
        ByteBuffer out = ByteBuffer.allocate(2 + 16 * all.size()).order(ByteOrder.LITTLE_ENDIAN).putShort((short) all.size());
        for (Measured each : all) {
            out.putInt((int) Math.min(each.width, ANY_ROOM)).putInt(each.kept)
                    .putInt((int) Math.min(each.ascent, ANY_ROOM)).putInt((int) Math.min(each.descent, ANY_ROOM));
        }
        return out.array();
    }

    /** Empty when nothing has to change. No picture comes twice. */
    public static List<Picture> pictures(byte[] payload) {
        Reader in = new Reader(payload);
        int count = in.u8();
        if (count > 2 * MOST_PLACES) throw new IllegalArgumentException("count");
        List<Picture> pictures = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int place = in.u8();
            int shown = in.u8();
            if (place >= MOST_PLACES || shown >= Shown.values().length) throw new IllegalArgumentException("picture");
            Picture next = new Picture(place, Shown.values()[shown], in.bytes(payload.length));
            for (Picture each : pictures) {
                if (each.place == place && each.shown == next.shown) throw new IllegalArgumentException("twice");
            }
            pictures.add(next);
        }
        in.end();
        return pictures;
    }

    /** Reads what Blood wrote. Everything that breaks a rule is an IllegalArgumentException. */
    static final class Reader {
        private final ByteBuffer in;

        Reader(byte[] payload) {
            in = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
        }

        int u8() {
            need(1);
            return Byte.toUnsignedInt(in.get());
        }

        int u16() {
            need(2);
            return Short.toUnsignedInt(in.getShort());
        }

        int i32() {
            need(4);
            return in.getInt();
        }

        long u32() {
            return Integer.toUnsignedLong(i32());
        }

        /** Of a side or a line: more than nothing, and no more than the largest picture. */
        int length() {
            int length = i32();
            if (length < 1 || length > LARGEST) throw new IllegalArgumentException("length");
            return length;
        }

        /** The size is checked against what is left before anything is allocated. */
        byte[] bytes(int most) {
            int size = i32();
            if (size < 0 || size > most) throw new IllegalArgumentException("size");
            need(size);
            byte[] out = new byte[size];
            in.get(out);
            return out;
        }

        String text(int most) {
            try {
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes(most))).toString();
            } catch (CharacterCodingException e) {
                throw new IllegalArgumentException("text", e);
            }
        }

        void end() {
            if (in.hasRemaining()) throw new IllegalArgumentException("trailing bytes");
        }

        private void need(int size) {
            if (size > in.remaining()) throw new IllegalArgumentException("short");
        }
    }
}
