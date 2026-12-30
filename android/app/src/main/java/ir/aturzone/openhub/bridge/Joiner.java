package ir.aturzone.openhub.bridge;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Turns frames back into messages and counts the ones it rejects (ARCHITECTURE §5). Bodies of different
 * ids may interleave. A body that lost a frame is remembered until its last frame, so its tail is never
 * taken for a whole body.
 */
public final class Joiner {
    /** Unfinished bodies at the same time. */
    static final int MAX_OPEN = 8;

    private static final class Part {
        final int op;
        /** Null once a frame of this body was rejected. */
        ByteArrayOutputStream body = new ByteArrayOutputStream(2 * Frame.MAX_PAYLOAD);

        Part(int op) {
            this.op = op;
        }
    }

    private final Map<Long, Part> parts = new HashMap<>();
    private long rejected;

    /** Returns the message that this frame completes, or null. */
    public synchronized Message accept(byte[] bytes) {
        Frame frame = Frame.decode(bytes);
        if (frame == null) {
            // It may have belonged to any unfinished body.
            for (Part part : parts.values()) part.body = null;
            rejected++;
            return null;
        }
        Part part = parts.get(frame.id);
        if (part == null) {
            if (!frame.more) return new Message(frame.op, frame.id, frame.payload);
            part = new Part(frame.op);
            if (parts.size() >= MAX_OPEN) part.body = null;
            parts.put(frame.id, part);
        } else if (part.op != frame.op) {
            // Not a frame of this body, so it does not end it either.
            part.body = null;
            rejected++;
            return null;
        }
        if (part.body != null && part.body.size() + frame.payload.length > Message.MAX_BODY) part.body = null;
        if (part.body == null) rejected++;
        else part.body.write(frame.payload, 0, frame.payload.length);
        if (frame.more) return null;
        parts.remove(frame.id);
        return part.body == null
                ? Message.damaged(frame.op, frame.id)
                : new Message(frame.op, frame.id, part.body.toByteArray());
    }

    public synchronized long rejected() {
        return rejected;
    }
}
