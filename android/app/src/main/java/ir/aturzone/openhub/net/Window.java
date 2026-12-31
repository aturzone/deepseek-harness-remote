package ir.aturzone.openhub.net;

import java.io.IOException;

/**
 * How much may be on its way to Blood. A net thread waits here instead of filling memory, and the other
 * side then feels it through TCP.
 */
final class Window {
    static final int SIZE = 1024 * 1024;

    private long open;
    private boolean closed;

    /** Waits until there is room. One payload larger than the window may pass alone. */
    synchronized void enter(int size) throws IOException {
        while (!closed && open > 0 && open + size > SIZE) {
            try {
                wait();
            } catch (InterruptedException e) {
                closed = true;
            }
        }
        if (closed) throw new IOException("closed");
        open += size;
    }

    synchronized void taken(int size) {
        if (size <= 0) return;
        open = Math.max(0, open - size);
        notifyAll();
    }

    synchronized void close() {
        closed = true;
        notifyAll();
    }
}
