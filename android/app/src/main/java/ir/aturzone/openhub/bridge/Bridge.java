package ir.aturzone.openhub.bridge;

import android.os.Handler;
import android.os.Looper;
import org.bloodlang.ui.BloodView;

/** Moves frames between Blood's thread and Android. It gives them no meaning; {@link Router} sorts them. */
public final class Bridge {
    /** Called on the main thread with events. Returns false for an op it does not know. */
    public interface Receiver {
        boolean onEvent(Message message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Router ROUTER = new Router(Bridge::send, message -> MAIN.post(() -> deliver(message)));
    private static volatile BloodView view;
    /** Main thread only. */
    private static Receiver receiver;

    private Bridge() {}

    /** Main thread only, before the view is attached to a window. */
    public static void attach(Receiver next, BloodView target, Router.Worker worker) {
        receiver = next;
        view = target;
        ROUTER.serve(worker);
    }

    /** Main thread only. Cancels open requests, but keeps a receiver that has already replaced {@code old}. */
    public static void detach(Receiver old) {
        if (receiver != old) return;
        receiver = null;
        view = null;
        ROUTER.serve(null);
    }

    /** Any thread. Queues a message for Blood; false when no view is attached to a window. */
    public static boolean send(Message message) {
        BloodView target = view;
        if (target == null) return false;
        for (byte[] frame : message.encode()) {
            if (!target.postEvent(message.op, frame)) return false;
        }
        return true;
    }

    /** Frames from Blood that were damaged or that nobody understood. */
    public static long rejected() {
        return ROUTER.rejected();
    }

    /** Called by bridge.c on Blood's thread. */
    static void receive(byte[] bytes) {
        ROUTER.receive(bytes);
    }

    private static void deliver(Message message) {
        if (receiver != null && !receiver.onEvent(message)) ROUTER.reject();
    }
}
