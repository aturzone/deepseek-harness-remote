package ir.aturzone.openhub.bridge;

import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicLong;
import org.bloodlang.ui.BloodView;

/** Moves frames between Blood's thread and the main thread. It gives them no meaning. */
public final class Bridge {
    /** Called on the main thread. Returns false for an op it does not know. */
    public interface Receiver {
        boolean onFrame(Frame frame);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicLong REJECTED = new AtomicLong();
    /** Main thread only. */
    private static Receiver receiver;

    private Bridge() {}

    /** Main thread only. */
    public static void attach(Receiver next) {
        receiver = next;
    }

    /** Main thread only. Keeps a receiver that has already replaced {@code old}. */
    public static void detach(Receiver old) {
        if (receiver == old) receiver = null;
    }

    /** Queues a frame for Blood. False when the view is not attached to a window. */
    public static boolean send(BloodView view, Frame frame) {
        return view.postEvent(frame.op, frame.encode());
    }

    /** Frames from Blood that were damaged or unknown. */
    public static long rejected() {
        return REJECTED.get();
    }

    /** Called by bridge.c on Blood's thread. */
    static void receive(byte[] bytes) {
        Frame frame = Frame.decode(bytes);
        if (frame == null) {
            REJECTED.incrementAndGet();
            return;
        }
        MAIN.post(() -> {
            if (receiver != null && !receiver.onFrame(frame)) REJECTED.incrementAndGet();
        });
    }
}
