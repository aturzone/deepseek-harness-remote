package ir.aturzone.openhub.files;

import ir.aturzone.openhub.bridge.Failures;
import ir.aturzone.openhub.bridge.Message;
import ir.aturzone.openhub.bridge.Requests;
import java.util.function.Consumer;

/**
 * Bytes that are too many for one message of the bridge, put together from FILE_PART. The size is said first, so
 * nothing grows without a limit. It has no Android class, so host tests cover it.
 */
public final class Parts {
    private byte[] bytes;
    private int filled;

    private Parts(int size) {
        bytes = new byte[size];
    }

    /**
     * Hands over the bytes of {@code request} once all of them are here, on Blood's thread. A part that is damaged or
     * too long ends the request.
     */
    public static void collect(Requests.Request request, int size, Consumer<byte[]> whole) {
        Parts parts = new Parts(size);
        request.onCancel(() -> request.fail(Failures.CANCELLED));
        request.onInput(message -> parts.add(message, request, whole));
    }

    private void add(Message message, Requests.Request request, Consumer<byte[]> whole) {
        if (bytes == null) return;
        byte[] next = message.payload;
        if (message.damaged || next.length == 0 || next.length > bytes.length - filled) {
            bytes = null;
            request.fail(Failures.BAD_REQUEST);
            return;
        }
        System.arraycopy(next, 0, bytes, filled, next.length);
        filled += next.length;
        if (filled < bytes.length) return;
        byte[] all = bytes;
        bytes = null;
        whole.accept(all);
    }
}
