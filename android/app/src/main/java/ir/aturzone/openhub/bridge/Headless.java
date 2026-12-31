package ir.aturzone.openhub.bridge;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Runs Blood without a view: one message goes in, Blood asks for what it needs, and one event ends the run. Blood
 * calls back inside {@link #accept}, so answers wait in a queue and never enter Blood from a callback.
 */
public final class Headless {
    // The library is not loaded in a static block. Loading it initialises this class, so a second thread that
    // loads it at the same time would wait for this one, and this one for it.
    private static final Object ONE_RUN = new Object();
    private static volatile Router router;

    private Headless() {}

    /**
     * Blocks the calling thread, for {@code millis} at most. Null when Blood did not send the event {@code last}: it
     * took too long, refused a message, or is broken in this process.
     */
    public static Message run(Message first, int last, Router.Worker worker, long millis) {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        synchronized (ONE_RUN) {
            System.loadLibrary("openhub");
            BlockingQueue<Message> replies = new LinkedBlockingQueue<>();
            Message[] result = new Message[1];
            Router next = new Router(replies::add, event -> {
                if (event.op == last && result[0] == null) result[0] = event;
            });
            next.serve(worker);
            router = next;
            long handle = open();
            try {
                Message message = first;
                while (handle != 0 && message != null && give(handle, message)) {
                    if (result[0] != null) return result[0];
                    long left = end - System.nanoTime();
                    if (left <= 0) return null;
                    message = replies.poll(left, TimeUnit.NANOSECONDS);
                }
                return null;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } finally {
                router = null;
                next.serve(null); // Work that nobody waits for any more is cancelled.
                close(handle);
            }
        }
    }

    private static boolean give(long handle, Message message) {
        for (byte[] frame : message.encode()) {
            if (!accept(handle, frame)) return false;
        }
        return true;
    }

    /** Called by bridge.c inside {@link #accept}, on the same thread. */
    static void receive(byte[] bytes) {
        Router current = router;
        if (current != null) current.receive(bytes);
    }

    /** 0 when it cannot run. */
    static native long open();

    static native boolean accept(long handle, byte[] frame);

    /** Does nothing for 0. */
    static native void close(long handle);
}
