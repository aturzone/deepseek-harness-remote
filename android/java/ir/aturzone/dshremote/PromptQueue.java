package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.List;

/**
 * Requests that wait for the answer to one system prompt. Uses no Android classes so that it can be tested on
 * a plain JVM.
 */
final class PromptQueue<R> {
    private final List<R> waiting = new ArrayList<>();
    private boolean open;

    /** Adds a request and returns whether the caller must open the prompt, because none is open yet. */
    boolean add(R request) {
        waiting.add(request);
        boolean first = !open;
        open = true;
        return first;
    }

    boolean isOpen() {
        return open;
    }

    /** The prompt was answered. Returns the requests that the answer applies to. */
    List<R> close() {
        open = false;
        return drain();
    }

    /** Removes and returns the waiting requests; an open prompt stays open. */
    List<R> drain() {
        List<R> requests = new ArrayList<>(waiting);
        waiting.clear();
        return requests;
    }
}
