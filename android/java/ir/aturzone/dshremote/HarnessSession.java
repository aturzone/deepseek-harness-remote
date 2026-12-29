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

        /** {@link ChatRoom#take} has something new. Called from any thread, and must return at once. */
        void chatChanged();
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
    /** How often a message or an open session is tried again before the user has to act. */
    static final int CHAT_TRIES = 5;
    /** After this time without an effect, the user can stop a turn again. */
    static final long STOP_MS = 10_000;
    /** After this time the server has named every request that still waits. */
    static final long SETTLE_MS = 1_500;
    /** How long an answered request and one that ended stay on the screen. */
    static final long ANSWERED_MS = 5_000;
    static final long ENDED_MS = 30_000;

    private final HarnessAdapter adapter;
    private final Timer timer;
    private final Sink sink;
    private final LongSupplier clock;
    private final ChatRoom chat;
    private final AskRoom asks;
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
    private int chatAttempt;
    private int askAttempt;
    private long liveAt;
    private long listedAt;
    private long okAt;

    private final Object lock = new Object();
    private List<SessionMerge.Batch> pending = new ArrayList<>();

    HarnessSession(HarnessAdapter adapter, ChatRoom chat, AskRoom asks, Timer timer, Sink sink, LongSupplier clock) {
        this.chat = chat;
        this.asks = asks;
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

    /** Open a session and follow it until it is closed, also over a lost connection. */
    void openChat(String sessionId) {
        boolean follow = chat.open(sessionId);
        asks.open(sessionId);
        sink.chatChanged();
        post(() -> {
            if (!live || !sessionId.equals(chat.session())) return;
            if (follow) {
                chatAttempt = 0;
                followChat();
            }
            if (!asks.following()) followAsks(true);
        });
    }

    /** Leave a session. Its work goes on, and a message that was not sent yet still goes out. */
    void closeChat(String sessionId) {
        asks.close(sessionId);
        if (!chat.close(sessionId)) return;
        post(() -> {
            if (chat.session() != null) return;
            adapter.closeAsks();
            adapter.closeChat();
        });
    }

    /**
     * Send a message. It is on the screen at once and stays there until the server confirms it. {@code requestId} is
     * new for each message and the same for each try.
     */
    void prompt(String sessionId, String text, String requestId) {
        if (!chat.add(sessionId, text, requestId, clock.getAsLong())) return;
        sink.chatChanged();
        post(this::deliver);
    }

    /** Send the messages that were given to the {@link ChatRoom} after the connection was made. */
    void deliverWaiting() { post(this::deliver); }

    /** Send a message again that the server refused. */
    void promptAgain(String requestId) {
        if (!chat.again(requestId)) return;
        sink.chatChanged();
        post(this::deliver);
    }

    /** Stop the running turn. */
    void stop(String sessionId) {
        if (chat.stopping(sessionId, true)) sink.chatChanged();
        post(() -> {
            if (!live) {
                stopEnded(sessionId);
                return;
            }
            try {
                adapter.cancel(sessionId);
                timer.later(STOP_MS, guarded(() -> stopEnded(sessionId)));
            } catch (HarnessFailure.HarnessException failed) {
                stopEnded(sessionId);
                int failure = classify(failed.failure);
                if (HarnessFailure.needsSignIn(failure)) connect("");
                else if (HarnessFailure.unreachable(failure)) dropped(round, failure);
            }
        });
    }

    /**
     * Answer an approval or a question with the text that {@link Ask#read} takes. It goes out once: if it is not known
     * whether it arrived, the server says so by naming the request again.
     */
    void answer(String sessionId, String askId, String text) {
        AskRoom.Answer answer = asks.answer(sessionId, askId, text);
        sink.chatChanged();
        if (answer == null) return;
        post(() -> {
            // The connection can end, and the request too, before this runs.
            if (!asks.sending(askId)) return;
            try {
                adapter.answer(answer.ask, answer.reply);
                if (asks.sent(askId)) forget(askId, ANSWERED_MS);
            } catch (HarnessFailure.HarnessException failed) {
                int failure = classify(failed.failure);
                asks.unsure(askId, failure);
                if (HarnessFailure.needsSignIn(failure)) connect("");
                else if (HarnessFailure.unreachable(failure)) dropped(round, failure);
                else followAsks(true);
            }
            sink.chatChanged();
        });
    }

    /** Take a request that needs nothing any more off the screen after the user had time to see it. */
    private void forget(String askId, long delayMs) {
        timer.later(delayMs, guarded(() -> {
            if (!asks.drop(askId)) return;
            sink.chatChanged();
            if (asks.crowded()) followAsks(true);
        }));
    }

    private void stopEnded(String sessionId) {
        if (chat.stopping(sessionId, false)) sink.chatChanged();
    }

    void foreground(boolean shown) {
        post(() -> {
            if (foreground == shown) return;
            foreground = shown;
            int mine = ++visit;
            if (!shown) {
                // The server counts on this client while it gets requests, so stop at once.
                adapter.closeAsks();
                if (asks.pause()) sink.chatChanged();
                timer.later(BACKGROUND_MS, guarded(() -> {
                    if (mine == visit) begin();
                }));
            } else if (live) {
                followAsks(true);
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
        boolean changed = chat.pause();
        if (asks.pause() || changed) sink.chatChanged();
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
        chatAttempt = 0;
        if (chat.session() != null) followChat();
        followAsks(true);
        deliver();
    }

    /** Get the requests of the open session while the user can see it. {@code fresh} allows all tries again. */
    private void followAsks(boolean fresh) {
        if (!live || !foreground) return;
        if (fresh) askAttempt = 0;
        String sessionId = chat.session();
        if (sessionId == null) return;
        int mine = asks.subscribe();
        try {
            adapter.openAsks(sessionId, new HarnessAdapter.AskEvents() {
                @Override public void onAsksReady() {
                    if (closed || !asks.ready(mine)) return;
                    sink.chatChanged();
                    // Nothing marks the end of the requests that come again, but they come at once.
                    timer.later(SETTLE_MS, guarded(() -> {
                        for (String ended : asks.settle(mine)) {
                            sink.chatChanged();
                            forget(ended, ENDED_MS);
                        }
                    }));
                }

                @Override public void onAsk(Ask ask) {
                    if (!closed && asks.add(mine, ask)) sink.chatChanged();
                }

                @Override public void onAskEnded(String id) {
                    if (closed || !asks.end(mine, id)) return;
                    sink.chatChanged();
                    forget(id, ENDED_MS);
                }

                @Override public void onAsksLost(int failure) { post(() -> asksLost(mine, failure)); }
            });
        } catch (HarnessFailure.HarnessException failed) {
            asksLost(mine, failed.failure);
        }
        sink.chatChanged();
    }

    private void asksLost(int mine, int failure) {
        if (!live || !asks.current(mine)) return;
        if (HarnessFailure.passes(failure) && askAttempt < CHAT_TRIES) {
            int waits = asks.subscribe();
            int connection = round;
            timer.later(SessionSync.reconnectDelayMs(askAttempt++), guarded(() -> {
                if (connection == round && asks.current(waits)) followAsks(false);
            }));
        } else {
            asks.fail(mine, failure);
        }
        sink.chatChanged();
    }

    /** Subscribe to the open session. The answer starts with the whole transcript, so nothing is missed. */
    private void followChat() {
        int mine = chat.subscribe();
        String sessionId = chat.session();
        if (sessionId == null) return;
        try {
            adapter.openChat(sessionId, new HarnessAdapter.ChatEvents() {
                @Override public void onChat(ChatDecode.View view) {
                    if (!closed && chat.update(mine, view)) sink.chatChanged();
                }

                @Override public void onChatLost(int failure) { post(() -> chatLost(mine, failure)); }
            });
        } catch (HarnessFailure.HarnessException failed) {
            chatLost(mine, failed.failure);
        }
    }

    private void chatLost(int mine, int failure) {
        if (!live || !chat.current(mine)) return;
        if (HarnessFailure.passes(failure) && chatAttempt < CHAT_TRIES) {
            if (chat.pause()) sink.chatChanged();
            int connection = round;
            String sessionId = chat.session();
            timer.later(SessionSync.reconnectDelayMs(chatAttempt++), guarded(() -> {
                if (connection == round && live && sessionId != null && sessionId.equals(chat.session())
                        && chat.waiting()) followChat();
            }));
        } else if (chat.fail(mine, failure)) {
            sink.chatChanged();
        }
    }

    /** Send every waiting message, the oldest first. A lost answer is no problem: the id makes a second try safe. */
    private void deliver() {
        while (live && !closed) {
            ChatRoom.Prompt next = chat.next();
            if (next == null) return;
            try {
                adapter.prompt(next.session, next.text, next.request);
                chat.held(next);
            } catch (HarnessFailure.HarnessException failed) {
                int failure = classify(failed.failure);
                boolean signIn = HarnessFailure.needsSignIn(failure);
                int tries = signIn || HarnessFailure.passes(failure) ? chat.tried(next, failure) : CHAT_TRIES;
                if (tries < CHAT_TRIES) {
                    if (signIn) {
                        connect("");
                        return;
                    }
                    if (HarnessFailure.unreachable(failure)) {
                        dropped(round, failure);
                        return;
                    }
                    int mine = round;
                    timer.later(SessionSync.reconnectDelayMs(tries), guarded(() -> { if (mine == round) deliver(); }));
                    return;
                }
                chat.refused(next, failure);
            }
            sink.chatChanged();
        }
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
