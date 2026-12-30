package ir.aturzone.openhub.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** The open requests. Each one ends once, with done or with fail; a later end is dropped. */
public final class Requests {
    /** One open request. Safe to use from any thread. */
    public final class Request {
        public final long id;
        private boolean cancelled;
        private Runnable hook;

        private Request(long id) {
            this.id = id;
        }

        /** The worker decides how a cancelled request ends, because the work may already be done. */
        public boolean cancelled() {
            synchronized (open) {
                return cancelled;
            }
        }

        /** Runs {@code next} on cancel, or at once when that has happened. */
        public void onCancel(Runnable next) {
            synchronized (open) {
                if (!cancelled) {
                    hook = next;
                    return;
                }
            }
            next.run();
        }

        /** False when the request has already ended. */
        public boolean done(byte[] result) {
            if (result.length > Message.MAX_BODY) return fail(Failures.TOO_LARGE);
            return end(new Message(Ops.SYSTEM_DONE, id, result));
        }

        /** False when the request has already ended. */
        public boolean fail(int code) {
            return end(new Message(Ops.SYSTEM_FAIL, id, new byte[] {(byte) code, (byte) (code >> 8)}));
        }

        private boolean end(Message reply) {
            synchronized (open) {
                if (!open.remove(id, this)) return false;
            }
            replies.accept(reply);
            return true;
        }
    }

    private final Map<Long, Request> open = new HashMap<>();
    private final Consumer<Message> replies;

    /** {@code replies} is called on the thread that ends a request. */
    public Requests(Consumer<Message> replies) {
        this.replies = replies;
    }

    /** Null for id 0 and for an id that is still open. */
    public Request start(long id) {
        synchronized (open) {
            if (id == 0 || open.containsKey(id)) return null;
            Request request = new Request(id);
            open.put(id, request);
            return request;
        }
    }

    /** An unknown id is normal: the end of that request was already on its way. */
    public void cancel(long id) {
        Runnable hook;
        synchronized (open) {
            Request request = open.get(id);
            if (request == null) return;
            request.cancelled = true;
            hook = request.hook;
            request.hook = null;
        }
        if (hook != null) hook.run();
    }

    public void cancelAll() {
        ArrayList<Long> ids;
        synchronized (open) {
            ids = new ArrayList<>(open.keySet());
        }
        for (long id : ids) cancel(id);
    }
}
