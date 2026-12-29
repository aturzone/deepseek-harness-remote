package ir.aturzone.dshremote;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The recorded sound between the capture thread and the recognition thread. It holds a fixed number of chunks, so a
 * slow phone can't fill the memory. {@link #finish()} and {@link #cancel()} work on a full queue too.
 */
final class VoiceQueue {
    /** The longest dictation in reads of 40 ms, and some room for shorter reads. */
    static final int CAPACITY = 8_192;
    private static final short[] WAKE = {};

    private final LinkedBlockingQueue<short[]> chunks;
    private volatile boolean finished;
    private volatile boolean cancelled;

    VoiceQueue(int capacity) {
        chunks = new LinkedBlockingQueue<>(capacity);
    }

    /** Adds a chunk. Returns false when the queue is full. A chunk after the end is dropped. */
    boolean offer(short[] pcm) {
        if (finished || cancelled || pcm.length == 0) return true;
        return chunks.offer(pcm);
    }

    /** No more chunks follow; {@link #take()} still returns the waiting ones. */
    void finish() {
        finished = true;
        chunks.offer(WAKE);
    }

    /** Drops the waiting chunks and ends the queue. */
    void cancel() {
        cancelled = true;
        chunks.clear();
        chunks.offer(WAKE);
    }

    boolean isCancelled() {
        return cancelled;
    }

    /** Waits for the next chunk. Returns null at the end. */
    short[] take() throws InterruptedException {
        while (!cancelled && !(finished && chunks.isEmpty())) {
            // The time limit covers a queue that was full when it ended, where no wake-up fits.
            short[] next = chunks.poll(100, TimeUnit.MILLISECONDS);
            if (next != null && next.length > 0 && !cancelled) return next;
        }
        return null;
    }
}
