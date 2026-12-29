package ir.aturzone.dshremote;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * One connection to one server: signs in, lists the sessions, follows updates and connects again after a loss. It
 * knows no harness, no Android class and no user interface.
 *
 * <p>All work runs in order on the {@link Timer}. Every public method returns at once and may be called from any
 * thread. A failure never sends a batch, so rows from the cache stay as they are.
 */
final class HarnessSession {
    /** One worker thread with a clock. */
    interface Timer {
        void run(Runnable task);

        void later(long delayMs, Runnable task);
    }

    /** Called on the worker. */
    interface Sink {
        void step(HarnessAdapter.Step step, int failure, String detail);

        /** {@code state} is a {@link SessionSync} state; {@code okAt} is when the server last answered, or 0. */
        void sync(String state, int failure, long okAt);

        void batches(List<SessionMerge.Batch> batches);

        void created(String sessionId, int failure);

        /** Take over a sign-in from the web view. False when there is nothing to take over. */
        boolean borrow();

        boolean online();

        /** The address that answered. */
        void address(String base);
    }

    /** Collects updates for one drawing of the list. */
    static final long BATCH_MS = 150;
    /** A lost connection that lasted this long starts again with the shortest delay. */
    static final long STEADY_MS = 30_000;
    /** How long the connection survives in the background. The QR scanner also hides the app. */
    static final long BACKGROUND_MS = 30_000;
    static final long LIST_SOON_MS = 2_000;
    static final long LIST_GAP_MS = 15_000;
    static final long LIST_AGE_MS = 120_000;

    private final HarnessAdapter adapter;
    private final Timer timer;
    private final Sink sink;
    private final LongSupplier clock;
    private volatile boolean closed;

    // Used only on the worker.
    private boolean started;
    private boolean foreground = true;
    /** The server accepted this client at least once. */
    private boolean signedIn;
    /** The user has to act before another try makes sense. */
    private boolean waiting;
    private boolean live;
    private boolean borrowed;
    private boolean listPlanned;
    /** Changes with every connection, so that events and timers of an earlier one are ignored. */
    private int round;
    private int visit;
    private int attempt;
    private long liveAt;
    private long listedAt;
    private long okAt;

    private final Object lock = new Object();
    private List<SessionMerge.Batch> pending = new ArrayList<>();

    HarnessSession(HarnessAdapter adapter, Timer timer, Sink sink, LongSupplier clock) {
        this.adapter = adapter;
        this.timer = timer;
        this.sink = sink;
        this.clock = clock;
    }

    /** Connect, or connect again. A login link is used only if the server asks for it. */
    void start(String link) {
        String entry = link == null ? "" : link;
        post(() -> {
            started = true;
            borrowed = false;
            attempt = 0;
            if (entry.isEmpty()) resume();
            else connect(entry);
        });
    }

    void signIn(String user, String password) { post(() -> submit(user, password)); }

    /** Read the session list now, or connect now if there is no connection. */
    void refresh() {
        post(() -> {
            if (live) {
                list();
                return;
            }
            borrowed = false;
            attempt = 0;
            resume();
        });
    }

    void create(String workspaceId) {
        post(() -> {
            try {
                String id = adapter.create(workspaceId);
                sink.created(id, HarnessFailure.NONE);
            } catch (HarnessFailure.HarnessException failed) {
                int failure = classify(failed.failure);
                sink.created("", failure);
                if (HarnessFailure.needsSignIn(failure)) connect("");
                return;
            }
            if (live) list();
        });
    }

    void foreground(boolean shown) {
        post(() -> {
            if (foreground == shown) return;
            foreground = shown;
            int mine = ++visit;
            if (!shown) {
                timer.later(BACKGROUND_MS, guarded(() -> {
                    if (mine == visit) begin();
                }));
            } else if (live) {
                if (clock.getAsLong() - listedAt > BACKGROUND_MS) list();
            } else if (started && !waiting) {
                attempt = 0;
                resume();
            }
        });
    }

    /** The device has a network again. */
    void networkAvailable() {
        post(() -> {
            if (!started || live || waiting || !foreground) return;
            attempt = 0;
            resume();
        });
    }

    /** Stop for good. A call that is already running finishes, but reports nothing. */
    void close() {
        closed = true;
        timer.run(adapter::unfollow);
    }

    private void post(Runnable task) { timer.run(guarded(task)); }

    private Runnable guarded(Runnable task) {
        return () -> {
            if (closed) return;
            try {
                task.run();
            } catch (RuntimeException unexpected) {
                fail(HarnessFailure.OTHER, unexpected.getClass().getSimpleName());
            }
        };
    }

    /** End the current connection and make its events and timers void. */
    private int begin() {
        round++;
        live = false;
        listPlanned = false;
        adapter.unfollow();
        synchronized (lock) { pending = new ArrayList<>(); }
        return round;
    }

    private void announce() {
        waiting = false;
        if (!signedIn) step(HarnessAdapter.Step.CHECKING, HarnessFailure.NONE, "");
        sync(SessionSync.CONNECTING, HarnessFailure.NONE);
    }

    /** Try with the cookies at hand. Only an answer that is not a session list needs the sign-in pages. */
    private void resume() {
        begin();
        announce();
        try {
            enter();
        } catch (HarnessFailure.HarnessException failed) {
            if (HarnessFailure.unreachable(failed.failure) || failed.failure == HarnessFailure.TLS) {
                fail(failed.failure, failed.detail);
            } else {
                probe("");
            }
        }
    }

    private void connect(String link) {
        begin();
        announce();
        probe(link);
    }

    private void probe(String link) {
        try {
            HarnessAdapter.SignIn answer = adapter.open(link);
            if (answer.step != HarnessAdapter.Step.READY && link.isEmpty() && !borrowed) {
                borrowed = true;
                if (sink.borrow()) answer = adapter.open("");
            }
            settle(answer);
        } catch (HarnessFailure.HarnessException failed) {
            fail(failed.failure, failed.detail);
        }
    }

    private void submit(String user, String password) {
        begin();
        HarnessAdapter.SignIn answer;
        try {
            answer = adapter.signIn(user, password);
        } catch (HarnessFailure.HarnessException failed) {
            // Keep the form: the user can send it again.
            ask(HarnessAdapter.Step.PASSWORD, classify(failed.failure), adapter.address().startsWith("https") ? "https" : "http");
            return;
        }
        try {
            settle(answer);
        } catch (HarnessFailure.HarnessException failed) {
            // The gateway accepted the password; a later failure must retry/report, not ask for it again.
            fail(failed.failure, failed.detail);
        }
    }

    private void settle(HarnessAdapter.SignIn answer) throws HarnessFailure.HarnessException {
        switch (answer.step) {
            case READY: enter(); break;
            case FAILED: fail(answer.failure, answer.detail); break;
            default: ask(answer.step, answer.failure, answer.detail); break;
        }
    }

    /** Wait for the user. */
    private void ask(HarnessAdapter.Step step, int failure, String detail) {
        signedIn = false;
        waiting = true;
        step(step, failure, detail);
        sync(SessionSync.UNAUTHORIZED, failure == HarnessFailure.NONE ? HarnessFailure.SIGN_IN : failure);
    }

    /** List and follow. The list comes first: only an answer to it shows that the server accepts this client. */
    private void enter() throws HarnessFailure.HarnessException {
        SessionMerge.Batch first = adapter.sessions();
        if (closed) return;
        sink.address(adapter.address());
        answered();
        listedAt = okAt;
        sink.batches(Collections.singletonList(first));
        signedIn = true;
        step(HarnessAdapter.Step.READY, HarnessFailure.NONE, "");
        int mine = round;
        try {
            adapter.follow(new HarnessAdapter.Events() {
                @Override public void onBatch(SessionMerge.Batch batch) { collect(mine, batch); }

                @Override public void onStale() { post(() -> { if (mine == round) planList(); }); }

                @Override public void onDropped(int failure) { post(() -> dropped(mine, failure)); }
            });
        } catch (HarnessFailure.HarnessException failed) {
            // The list works, so this is not a sign-in problem even if the stream answers 401.
            fail(HarnessFailure.needsSignIn(failed.failure) ? HarnessFailure.SERVER : failed.failure, failed.detail);
            return;
        }
        live = true;
        liveAt = clock.getAsLong();
        sync(SessionSync.LIVE, HarnessFailure.NONE);
        timer.later(LIST_AGE_MS, guarded(() -> renew(mine)));
    }

    /** Running sessions are only in the list, so read it again from time to time. */
    private void renew(int mine) {
        if (mine != round || !live) return;
        if (foreground && clock.getAsLong() - listedAt >= LIST_AGE_MS) list();
        if (mine == round) timer.later(LIST_AGE_MS, guarded(() -> renew(mine)));
    }

    private void planList() {
        if (listPlanned || !live) return;
        listPlanned = true;
        int mine = round;
        timer.later(Math.max(LIST_SOON_MS, listedAt + LIST_GAP_MS - clock.getAsLong()), guarded(() -> {
            if (mine != round) return;
            listPlanned = false;
            if (live && foreground) list();
        }));
    }

    private void list() {
        try {
            SessionMerge.Batch batch = adapter.sessions();
            if (closed) return;
            answered();
            listedAt = okAt;
            sink.batches(Collections.singletonList(batch));
            sync(SessionSync.LIVE, HarnessFailure.NONE);
        } catch (HarnessFailure.HarnessException failed) {
            if (HarnessFailure.needsSignIn(failed.failure)) connect("");
            else if (HarnessFailure.unreachable(failed.failure)) dropped(round, failed.failure);
            else sync(SessionSync.ERROR, failed.failure);
        }
    }

    private void collect(int mine, SessionMerge.Batch batch) {
        synchronized (lock) {
            pending.add(batch);
            if (pending.size() > 1) return;
        }
        timer.later(BATCH_MS, guarded(() -> { if (mine == round) flush(); }));
    }

    private void flush() {
        List<SessionMerge.Batch> ready;
        synchronized (lock) {
            ready = pending;
            pending = new ArrayList<>();
        }
        if (ready.isEmpty()) return;
        answered();
        sink.batches(ready);
        for (SessionMerge.Batch batch : ready) {
            boolean finished = batch.status != null && SessionMerge.STATUS_CHANGED.equals(batch.status.mode);
            if (finished || (batch.workspaces != null && batch.workspaces.item != null)) planList();
        }
    }

    private void dropped(int mine, int failure) {
        if (mine != round) return;
        flush();
        if (!HarnessFailure.passes(classify(failure))) {
            fail(failure, "");
            return;
        }
        if (live && clock.getAsLong() - liveAt >= STEADY_MS) attempt = 0;
        begin();
        sync(SessionSync.CONNECTING, classify(failure));
        retry();
    }

    private void fail(int failure, String detail) {
        int kind = classify(failure);
        if (HarnessFailure.needsSignIn(kind)) {
            ask(HarnessAdapter.Step.LINK, kind, detail);
            return;
        }
        begin();
        // After a sign-in the list is on the screen, and the sync state says enough.
        if (!signedIn) step(HarnessAdapter.Step.FAILED, kind, detail);
        sync(HarnessFailure.unreachable(kind) ? SessionSync.OFFLINE : SessionSync.ERROR, kind);
        if (HarnessFailure.passes(kind)) retry();
    }

    private void retry() {
        if (!foreground) return;
        int mine = round;
        timer.later(SessionSync.reconnectDelayMs(attempt++), guarded(() -> {
            if (mine == round && foreground) resume();
        }));
    }

    private int classify(int failure) {
        return HarnessFailure.unreachable(failure) && !sink.online() ? HarnessFailure.OFFLINE : failure;
    }

    private void answered() { okAt = clock.getAsLong(); }

    // A closed connection may still finish a call. It must not report over the next one.
    private void step(HarnessAdapter.Step step, int failure, String detail) {
        if (!closed) sink.step(step, failure, detail);
    }

    private void sync(String state, int failure) {
        if (!closed) sink.sync(state, failure, okAt);
    }
}
