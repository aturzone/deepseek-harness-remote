package ir.aturzone.openhub.media;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * The text in the data bytes of a QR code: digits, letters, bytes and kanji, with the usual character sets. Null for
 * everything else, such as one part of a code in several parts. It has no Android class, so host tests cover it.
 */
final class QrText {
    private static final String LETTERS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    private final byte[] data;
    /** In bits. */
    private int at;

    private QrText(byte[] data) {
        this.data = data;
    }

    static String read(byte[] data, int version) {
        return new QrText(data).read(version);
    }

    private int left() {
        return data.length * 8 - at;
    }

    private int take(int bits) {
        int value = 0;
        for (int i = 0; i < bits; i++, at++) value = value << 1 | data[at >> 3] >> (7 - (at & 7)) & 1;
        return value;
    }

    private String read(int version) {
        int range = version < 10 ? 0 : version < 27 ? 1 : 2;
        StringBuilder out = new StringBuilder();
        Charset named = null;
        while (left() >= 4) {
            int mode = take(4);
            if (mode == 0) break;
            if (mode == 7) {
                named = charset();
                if (named == null) return null;
                continue;
            }
            // First position of an industry format. What follows is ordinary.
            if (mode == 5) continue;
            int size;
            if (mode == 1) size = 10 + 2 * range;
            else if (mode == 2) size = 9 + 2 * range;
            else if (mode == 4) size = range == 0 ? 8 : 16;
            else if (mode == 8) size = 8 + 2 * range;
            else return null;
            if (left() < size) return null;
            int count = take(size);
            boolean good = mode == 1 ? digits(count, out)
                    : mode == 2 ? letters(count, out) : mode == 4 ? bytes(count, named, out) : kanji(count, out);
            if (!good) return null;
        }
        return out.length() == 0 ? null : out.toString();
    }

    private boolean digits(int count, StringBuilder out) {
        if (left() < count / 3 * 10 + (count % 3 == 0 ? 0 : count % 3 * 3 + 1)) return false;
        for (int rest = count; rest > 0; rest -= 3) {
            int size = Math.min(rest, 3);
            int value = take(size * 3 + 1);
            int limit = size == 3 ? 1000 : size == 2 ? 100 : 10;
            if (value >= limit) return false;
            for (int unit = limit / 10; unit > 0; unit /= 10) out.append((char) ('0' + value / unit % 10));
        }
        return true;
    }

    private boolean letters(int count, StringBuilder out) {
        if (left() < count / 2 * 11 + count % 2 * 6) return false;
        for (int rest = count; rest > 1; rest -= 2) {
            int value = take(11);
            if (value >= 45 * 45) return false;
            out.append(LETTERS.charAt(value / 45)).append(LETTERS.charAt(value % 45));
        }
        if (count % 2 == 1) {
            int value = take(6);
            if (value >= 45) return false;
            out.append(LETTERS.charAt(value));
        }
        return true;
    }

    private boolean bytes(int count, Charset named, StringBuilder out) {
        if (left() / 8 < count) return false;
        byte[] raw = new byte[count];
        for (int i = 0; i < count; i++) raw[i] = (byte) take(8);
        if (named != null) return append(raw, named, out);
        // The standard says Latin-1, and nearly every maker of codes writes UTF-8.
        return append(raw, StandardCharsets.UTF_8, out) || append(raw, StandardCharsets.ISO_8859_1, out);
    }

    private boolean kanji(int count, StringBuilder out) {
        if (left() / 13 < count) return false;
        byte[] raw = new byte[count * 2];
        for (int i = 0; i < count; i++) {
            int value = take(13);
            int pair = value / 0xC0 << 8 | value % 0xC0;
            pair += pair < 0x1F00 ? 0x8140 : 0xC140;
            raw[2 * i] = (byte) (pair >> 8);
            raw[2 * i + 1] = (byte) pair;
        }
        Charset shift = find("Shift_JIS");
        return shift != null && append(raw, shift, out);
    }

    private static boolean append(byte[] raw, Charset charset, StringBuilder out) {
        try {
            out.append(charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    /** The character set of the bytes that follow. Null for one that is not known. */
    private Charset charset() {
        if (left() < 8) return null;
        int first = take(8);
        int more = (first & 0x80) == 0 ? 0 : (first & 0x40) == 0 ? 1 : (first & 0x20) == 0 ? 2 : -1;
        if (more < 0 || left() < more * 8) return null;
        int number = first & (0x7F >> more);
        for (int i = 0; i < more; i++) number = number << 8 | take(8);
        if (number == 26) return StandardCharsets.UTF_8;
        if (number == 1 || number == 3) return StandardCharsets.ISO_8859_1;
        if (number == 25) return StandardCharsets.UTF_16BE;
        if (number == 27 || number == 170) return StandardCharsets.US_ASCII;
        if (number == 20) return find("Shift_JIS");
        if (number >= 4 && number <= 18) return find("ISO-8859-" + (number - 2));
        if (number >= 21 && number <= 24) return find("windows-" + (number == 24 ? 1256 : number + 1229));
        return null;
    }

    private static Charset find(String name) {
        try {
            return Charset.forName(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
