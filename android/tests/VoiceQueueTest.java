package ir.aturzone.dshremote;

import java.util.concurrent.atomic.AtomicReference;

/** Host tests for {@link VoiceQueue}. */
public final class VoiceQueueTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        VoiceQueue queue = new VoiceQueue(3);
        yes(queue.offer(new short[] {1}));
        yes(queue.offer(new short[0]));
        yes(queue.offer(new short[] {2}));
        yes(queue.offer(new short[] {3}));
        // The memory limit: a full queue refuses, and still ends after its waiting chunks.
        no(queue.offer(new short[] {4}));
        queue.finish();
        yes(queue.offer(new short[] {5}));
        equal(1, queue.take()[0]);
        equal(2, queue.take()[0]);
        equal(3, queue.take()[0]);
        equal(null, queue.take());
        equal(null, queue.take());
        no(queue.isCancelled());

        VoiceQueue dropped = new VoiceQueue(2);
        dropped.offer(new short[] {1});
        dropped.offer(new short[] {2});
        dropped.cancel();
        yes(dropped.isCancelled());
        yes(dropped.offer(new short[] {3}));
        equal(null, dropped.take());

        VoiceQueue stopped = new VoiceQueue(2);
        stopped.offer(new short[] {1});
        stopped.finish();
        stopped.cancel();
        equal(null, stopped.take());

        // finish() and cancel() wake a reader that waits.
        for (boolean cancel : new boolean[] {false, true}) {
            VoiceQueue empty = new VoiceQueue(2);
            AtomicReference<Object> got = new AtomicReference<>("waiting");
            Thread reader = new Thread(() -> {
                try {
                    got.set(empty.take());
                } catch (InterruptedException interrupted) {
                    got.set(interrupted);
                }
            });
            reader.start();
            Thread.sleep(20);
            if (cancel) empty.cancel();
            else empty.finish();
            reader.join(5_000);
            equal(null, got.get());
        }
        System.out.println(checks + " checks passed");
    }

    private static void equal(Object expected, Object actual) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual instanceof Short ? ((Short) actual).intValue() : actual)) {
            throw new AssertionError("expected " + expected + " but got " + actual);
        }
    }

    private static void yes(boolean value) {
        equal(true, value);
    }

    private static void no(boolean value) {
        equal(false, value);
    }
}
