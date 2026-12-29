package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Requests that wait for the answer to one system prompt. Uses no Android classes so that it can be tested on
 * a plain JVM. One instance is shared by page microphone requests and native voice dictation.
 */
final class PromptQueue<R> {
    /** Selects the waiting requests to remove. */
    interface Filter<R> {
        boolean test(R value);
    }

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

    int waitingCount() {
        return waiting.size();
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

    /**
     * Removes and returns only the waiting requests matched by {@code filter}; an open prompt stays open.
     * Used when closing one server page while a native voice request may still wait for the same prompt.
     */
    List<R> drainIf(Filter<R> filter) {
        List<R> removed = new ArrayList<>();
        Iterator<R> iterator = waiting.iterator();
        while (iterator.hasNext()) {
            R request = iterator.next();
            if (filter.test(request)) {
                removed.add(request);
                iterator.remove();
            }
        }
        return removed;
    }
}
