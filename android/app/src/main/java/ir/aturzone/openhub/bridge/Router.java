package ir.aturzone.openhub.bridge;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Decides where a frame from Blood goes, by its id and op only. Id 0 is an event; any other id is a
 * request, or the cancel of one. It has no Android class, so host tests cover it.
 */
public final class Router {
    /** Serves requests. */
    public interface Worker {
        /** Must not block. Returns false for an op that is not its own; otherwise it ends the request. */
        boolean start(Message message, Requests.Request request);
    }

    /** The first of {@code workers} that knows an op serves it. */
    public static Worker first(Worker... workers) {
        return (message, request) -> {
            for (Worker each : workers) {
                if (each.start(message, request)) return true;
            }
            return false;
        };
    }

    private final Joiner joiner = new Joiner();
    private final Requests requests;
    private final Consumer<Message> events;
    private final AtomicLong rejected = new AtomicLong();
    private volatile Worker worker;

    public Router(Consumer<Message> replies, Consumer<Message> events) {
        requests = new Requests(replies);
        this.events = events;
    }

    /** Null while nothing can serve requests. */
    public void serve(Worker next) {
        worker = next;
        if (next == null) requests.cancelAll();
    }

    public void receive(byte[] bytes) {
        Message message = joiner.accept(bytes);
        if (message == null) return;
        if (message.id == 0) {
            events.accept(message);
            return;
        }
        if (message.op == Ops.SYSTEM_CANCEL) {
            // A damaged one was counted when its frame was rejected.
            if (message.payload.length != 0) reject();
            else if (!message.damaged) requests.cancel(message.id);
            return;
        }
        if (message.op == Ops.NET_TAKEN || message.op == Ops.NET_SEND
                || message.op == Ops.CAMERA_PLACE || message.op == Ops.CAMERA_TORCH) {
            // More for a request that is already open. A damaged one was counted.
            if (!message.damaged) requests.input(message);
            return;
        }
        if (message.op == Ops.FILE_PART) {
            // The bytes are of no use with a hole in them, so the worker hears of a damaged part too.
            requests.input(message);
            return;
        }
        Requests.Request request = requests.start(message.id);
        if (request == null) {
            // The first request keeps the id, so this one cannot be answered.
            reject();
            return;
        }
        if (message.damaged) {
            request.fail(Failures.BAD_REQUEST);
            return;
        }
        Worker current = worker;
        if (current == null || !current.start(message, request)) {
            reject();
            request.fail(Failures.UNSUPPORTED);
        }
    }

    /** Counts a message that nobody understood. */
    public void reject() {
        rejected.incrementAndGet();
    }

    public long rejected() {
        return rejected.get() + joiner.rejected();
    }
}
