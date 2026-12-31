package ir.aturzone.openhub.net;

import ir.aturzone.openhub.bridge.Message;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits a body into server-sent events, as the HTML standard describes. A comment gives no event, so a
 * heartbeat never wakes Blood.
 */
final class Sse {
    /** One event did not fit. */
    static final class TooLarge extends Exception {}

    static final int MAX_EVENT = Message.MAX_BODY / 2;

    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private final StringBuilder data = new StringBuilder();
    private boolean hasData;
    private boolean afterReturn;
    private boolean started;
    private String name = "";
    private String id = "";

    /** The events that these bytes complete, in order. */
    List<NetCodec.Event> add(byte[] bytes, int size) throws TooLarge {
        List<NetCodec.Event> out = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            byte b = bytes[i];
            if (b == '\n' && afterReturn) {
                afterReturn = false;
                continue;
            }
            afterReturn = b == '\r';
            if (b != '\n' && b != '\r') {
                line.write(b);
                if (line.size() > MAX_EVENT) throw new TooLarge();
                continue;
            }
            String text = new String(line.toByteArray(), StandardCharsets.UTF_8);
            line.reset();
            if (!started && text.startsWith("\uFEFF")) text = text.substring(1);
            started = true;
            if (text.isEmpty()) {
                if (hasData) out.add(new NetCodec.Event(id, name, data.toString()));
                data.setLength(0);
                hasData = false;
                name = "";
            } else {
                field(text);
            }
        }
        return out;
    }

    private void field(String text) throws TooLarge {
        int colon = text.indexOf(':');
        if (colon == 0) return;
        String key = colon < 0 ? text : text.substring(0, colon);
        String value = colon < 0 ? "" : text.substring(colon + 1);
        if (value.startsWith(" ")) value = value.substring(1);
        switch (key) {
            case "data":
                if (hasData) data.append('\n');
                data.append(value);
                hasData = true;
                if (data.length() > MAX_EVENT) throw new TooLarge();
                break;
            case "event":
                name = value;
                break;
            case "id":
                if (value.indexOf('\0') < 0) id = value;
                break;
            default:
                break;
        }
    }
}
