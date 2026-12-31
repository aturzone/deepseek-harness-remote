package ir.aturzone.openhub.bridge;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The payload of SYSTEM_OPEN_LINK, checked as in core/model/link.blood. Only pages open: an address of a file, of
 * another app or of a script never becomes an intent. It has no Android class, so host tests cover it.
 */
public final class LinkCodec {
    private static final int MOST_BYTES = 8192;

    private LinkCodec() {}

    public static String address(byte[] payload) {
        if (payload.length == 0 || payload.length > MOST_BYTES) throw new IllegalArgumentException("size");
        String address;
        try {
            address = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(payload)).toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("text", e);
        }
        int colon = address.indexOf("://");
        String scheme = colon < 0 ? "" : address.substring(0, colon).toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) throw new IllegalArgumentException("scheme");
        for (int i = 0; i < address.length(); i++) {
            char c = address.charAt(i);
            int type = Character.getType(c);
            if (c <= ' ' || c == '\\' || Character.isISOControl(c) || Character.isSpaceChar(c) || type == Character.FORMAT) {
                throw new IllegalArgumentException("hidden");
            }
        }
        boolean named = false;
        for (int i = colon + 3; i < address.length(); i++) {
            char c = address.charAt(i);
            if (c == '/' || c == '?' || c == '#') break;
            boolean plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
            if (!plain && (".-_:[]".indexOf(c) < 0 || (i == colon + 3 && c != '['))) throw new IllegalArgumentException("host");
            named |= plain;
        }
        if (!named) throw new IllegalArgumentException("host");
        return address;
    }
}
