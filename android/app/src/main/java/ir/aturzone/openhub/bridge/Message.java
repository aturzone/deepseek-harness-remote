package ir.aturzone.openhub.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** One whole body with its op and id: what is left after the frames are joined. */
public final class Message {
    public static final int MAX_BODY = 4 * 1024 * 1024;

    public final int op;
    /** 0 for an event that expects no answer. */
    public final long id;
    /** Empty when {@link #damaged}. */
    public final byte[] payload;
    /** A frame of this body was rejected. The body is lost, but its request must still end. */
    public final boolean damaged;

    public Message(int op, long id, byte[] payload) {
        this(op, id, payload, false);
    }

    private Message(int op, long id, byte[] payload, boolean damaged) {
        if (op < 1 || op > 0xFFFF) throw new IllegalArgumentException("op");
        if (payload.length > (id == 0 ? Frame.MAX_PAYLOAD : MAX_BODY)) throw new IllegalArgumentException("payload");
        this.op = op;
        this.id = id;
        this.payload = payload;
        this.damaged = damaged;
    }

    static Message damaged(int op, long id) {
        return new Message(op, id, new byte[0], true);
    }

    /** The frames to send, in order. Always at least one, also for an empty body. */
    public List<byte[]> encode() {
        List<byte[]> frames = new ArrayList<>();
        int at = 0;
        while (payload.length - at > Frame.MAX_PAYLOAD) {
            frames.add(new Frame(op, id, true, Arrays.copyOfRange(payload, at, at + Frame.MAX_PAYLOAD)).encode());
            at += Frame.MAX_PAYLOAD;
        }
        frames.add(new Frame(op, id, false, Arrays.copyOfRange(payload, at, payload.length)).encode());
        return frames;
    }
}
