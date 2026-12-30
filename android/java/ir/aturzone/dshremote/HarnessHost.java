package ir.aturzone.dshremote;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Connects the native screens in Blood with one server at a time: requests go to a {@link HarnessSession}, rows go
 * through {@link Store}, and what happens is posted to Blood with the numbers of {@link Contract}.
 *
 * <p>Call every method on the main thread. Network calls run on a thread of their own for each connection, so
 * changing the server never waits for a call that hangs. A closed connection posts nothing.
 */
final class HarnessHost {
    interface Events {
        void post(int code, String text);
    }

    /** Collects the changes of one moment into one drawing. */
    private static final long ROWS_DELAY_MS = 50;
    /** The shortest time between two pages of a transcript, so that a fast answer does not draw for every word. */
    private static final long CHAT_GAP_MS = 60;
    /** How long a change of a transcript or of the composer can wait for its place in the Store. */
    private static final long SAVE_CHAT_MS = 3_000;
    private static final long SAVE_DRAFT_MS = 400;
    /** {@code adb shell setprop log.tag.DshStart DEBUG} shows how long the start took. */
    private static final String START_LOG = "DshStart";

    private final Context app;
    private final Events events;
    private final Store store;
    private final CookieFiles cookies;
    private final ConnectivityManager network;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final HarnessNotifier notifier;
    private final HarnessWarm.Plan plan = new HarnessWarm.Plan();
    /** The approvals and questions that the user was told of. */
    private final Set<String> asked = Collections.synchronizedSet(new HashSet<>());
    private final long startedAt = SystemClock.uptimeMillis();
    private final Set<String> timed = Collections.synchronizedSet(new HashSet<>());

    /** The open server, or one that is connected ahead. */
    private Connection current;
    private boolean foreground;
    private long rowsId;
    private HomePage.View rowsView;
    private String rowsSent = "";
    private boolean rowsPlanned;

    private final Store.Listener changes = new Store.Listener() {
        @Override public void onChanged(long serverId) {
            if (serverId != rowsId || !foreground || rowsPlanned) return;
            rowsPlanned = true;
            main.postDelayed(HarnessHost.this::updateRows, ROWS_DELAY_MS);
        }
    };

    private final ConnectivityManager.NetworkCallback networks = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network available) {
            main.post(() -> {
                if (current != null) current.call(HarnessSession::networkAvailable);
            });
        }
    };

    HarnessHost(Context context, Events events) {
        this.app = context.getApplicationContext();
        this.events = events;
        this.store = Store.get(app);
        this.cookies = CookieFiles.of(app);
        this.notifier = new HarnessNotifier(app);
        this.network = app.getSystemService(ConnectivityManager.class);
        store.addListener(changes);
        network.registerDefaultNetworkCallback(networks);
    }

    /** Replace the connection. {@code link} is a login link to {@code base}, or empty. */
    void connect(long id, String base, String link) {
        plan.drop();
        if (foreground) notifier.clear(id);
        if (current != null) {
            if (link.isEmpty() && current.adopt(id, base)) return;
            current.close(false);
        }
        Connection next = new Connection(id, base, false);
        current = next;
        store.warmTranscript(id, base);
        // The answer comes after the Book that was saved before this request.
        store.requestAddress(id, base, address -> store.requestPrompts(id, base, prompts -> {
            next.chat.restore(prompts, System.currentTimeMillis());
            next.start(address, link);
        }));
    }

    /**
     * Read what is saved of a server and connect to it, before the user opens it. Nothing about the connection is
     * posted until {@link #connect} takes it over. It ends when the app is left and is made again when the app is
     * back; a server that wants a sign-in is not asked twice. Id 0 ends it for good.
     */
    void prewarm(long id, String base) {
        if (current != null && current.quiet() && !(current.id == id && current.base.equals(base))) endQuiet();
        if (id == 0) {
            plan.drop();
            return;
        }
        plan.want(id, base);
        if (rowsId != id) rows(id, "");
        startQuiet();
    }

    private void startQuiet() {
        if (!plan.starts(foreground, current != null)) return;
        Connection next = new Connection(plan.id(), plan.base(), true);
        current = next;
        store.warmTranscript(next.id, next.base);
        store.requestAddress(next.id, next.base, address -> next.start(address, ""));
    }

    private void endQuiet() {
        if (current == null || !current.quiet()) return;
        current.close(false);
        current = null;
    }

    void signIn(long id, String user, String password) { call(id, session -> session.signIn(user, password)); }

    void refresh(long id) { call(id, HarnessSession::refresh); }

    void create(long id, String workspaceId) { call(id, session -> session.create(workspaceId)); }

    void openChat(long id, String session) {
        if (current != null && current.id == id && SessionMerge.validId(session)) current.openChat(session);
    }

    void closeChat(long id, String session) {
        if (current != null && current.id == id) current.closeChat(session);
    }

    /** Send a message. Its id is made here, before the first try. */
    void prompt(long id, String session, String text) {
        if (current == null || current.id != id || !SessionMerge.validId(session)) return;
        String request = UUID.randomUUID().toString();
        // The message is in the Store before its draft is gone, so the text is always in one of them.
        current.act(chat -> chat.add(session, text, request, System.currentTimeMillis()),
                active -> active.prompt(session, text, request));
        current.draft(session, "");
        current.saveDrafts();
    }

    void promptAgain(long id, String request) {
        if (current != null && current.id == id) {
            current.act(chat -> chat.again(request), active -> active.promptAgain(request));
        }
    }

    void removePrompt(long id, String request) {
        if (current != null && current.id == id && current.chat.remove(request)) current.chatChanged();
    }

    /** Give a message back to the composer. */
    void editPrompt(long id, String request) {
        if (current == null || current.id != id) return;
        ChatRoom.Prompt prompt = current.chat.edit(request);
        if (prompt != null) {
            current.draft(prompt.session, prompt.text);
            current.post(Contract.ON_DRAFT, id + "\n" + prompt.session + "\ne\n" + prompt.text);
        }
        current.chatChanged();
    }

    /** Keep the text of the composer. */
    void draft(long id, String session, String text) {
        if (current != null && current.id == id && SessionMerge.validId(session)) current.draft(session, text);
    }

    /** Put a shared text into the composer, behind the saved draft. It is not sent. */
    void addText(long id, String session, String text) {
        if (current != null && current.id == id && SessionMerge.validId(session)) current.addText(session, text);
    }

    /** {@code place} is the session id and the id of the request, one on each line. */
    void answer(long id, String place, String text) {
        int line = place.indexOf('\n');
        if (line > 0) call(id, active -> active.answer(place.substring(0, line), place.substring(line + 1), text));
    }

    void stop(long id, String session) { call(id, active -> active.stop(session)); }

    /** End the connection of a server. {@code forget} also deletes the native sign-in. */
    void disconnect(long id, boolean forget) {
        if (plan.id() == id) plan.drop();
        if (forget) notifier.clear(id);
        if (current == null || current.id != id) return;
        current.close(forget);
        current = null;
    }

    /** Send the Home page of a server now and after every change. */
    void rows(long id, String view) {
        rowsId = id;
        rowsView = HomePage.View.parse(view);
        rowsSent = "";
        updateRows();
    }

    /** Call this before a page of the server opens, so that the user does not sign in twice. */
    void shareSignIn(long id) {
        if (current != null && current.id == id) current.shareSignIn();
    }

    /** Whether a native screen can be seen. A connection ends some time after it cannot. */
    void foreground(boolean shown) {
        if (foreground == shown) return;
        foreground = shown;
        WidgetSync.appShown(shown);
        if (!shown) endQuiet();
        if (current != null) {
            current.show(shown);
            if (shown) notifier.clear(current.id);
        }
        if (shown) startQuiet();
        if (shown && rowsId != 0) updateRows();
    }

    /** Whether the app can be seen at all, with a native screen or a web page. */
    void appShown(boolean shown) {
        if (current != null && !current.quiet()) current.appShown(shown);
    }

    /** Write one line for each first time. It has no name and no address. */
    private void time(String what) {
        if (Log.isLoggable(START_LOG, Log.DEBUG) && timed.add(what)) {
            Log.d(START_LOG, what + " after " + (SystemClock.uptimeMillis() - startedAt) + " ms");
        }
    }

    void destroy() {
        store.removeListener(changes);
        network.unregisterNetworkCallback(networks);
        main.removeCallbacksAndMessages(null);
        if (current != null) current.close(false);
        current = null;
        rowsId = 0;
    }

    private void call(long id, Consumer<HarnessSession> action) {
        if (current != null && current.id == id) current.call(action);
    }

    private void updateRows() {
        rowsPlanned = false;
        HomePage.View view = rowsView;
        store.requestHome(rowsId, view, (id, page) -> {
            if (id != rowsId || view != rowsView || page.equals(rowsSent)) return;
            rowsSent = page;
            events.post(Contract.ON_ROWS, page);
            time("saved rows");
        });
    }

    /** One server, one worker thread and one {@link HarnessSession}. */
    private final class Connection implements HarnessSession.Timer, HarnessSession.Sink {
        final long id;
        private final String base;
        private final ScheduledThreadPoolExecutor worker;
        private volatile boolean closed;
        private volatile HarnessAccess access;
        private final HarnessWarm warm;
        private final HarnessNotices notices = new HarnessNotices(asked);
        private volatile HarnessSession session;
        /** The last state in the Store, the last state of the connection, and the last https address there. Only on the worker. */
        private String stored = "";
        private String last = "";
        private String secured = "";
        private volatile HarnessAdapter.Step step = HarnessAdapter.Step.CHECKING;
        final ChatRoom chat;
        private final AskRoom asks;
        private final AtomicBoolean chatPlanned = new AtomicBoolean();
        // Only on the main thread.
        private long chatAt;
        private boolean savePlanned;
        /** The text of the composer by session, until it is in the Store. */
        private final Map<String, String> drafts = new LinkedHashMap<>();
        private boolean draftsPlanned;
        private volatile boolean shown = foreground;

        Connection(long id, String base, boolean quiet) {
            this.id = id;
            this.base = base;
            warm = new HarnessWarm(quiet);
            chat = new ChatRoom(id, new ChatRoom.Outbox() {
                @Override public void save(ChatRoom.Saved prompt) {
                    // The next connection has read the messages already, and tries again with the same id.
                    if (!closed) store.savePrompt(id, base, prompt);
                }

                @Override public void remove(String request) {
                    if (!closed) store.removePrompt(id, request);
                }
            });
            asks = new AskRoom(id);
            worker = new ScheduledThreadPoolExecutor(1, task -> {
                Thread thread = new Thread(task, "DshHarness");
                thread.setDaemon(true);
                return thread;
            });
        }

        void start(String address, String link) {
            run(() -> {
                if (closed) return;
                try {
                    access = Store.parseBook(Store.savedBook(app)).harness(id).open(id, address, cookies.file(id, base), System::currentTimeMillis);
                } catch (HarnessFailure.HarnessException invalid) {
                    step(HarnessAdapter.Step.FAILED, invalid.failure, invalid.detail);
                    sync(SessionSync.ERROR, invalid.failure, 0);
                    return;
                }
                if (access.cookieHeader().isEmpty()) borrow();
                // Nobody signed in here yet, so there is nothing to connect with ahead.
                if (warm.over()) return;
                HarnessSession next = new HarnessSession(access.adapter(), chat, asks, this, this, System::currentTimeMillis);
                session = next;
                if (closed) return;
                next.foreground(shown);
                next.start(link);
            });
        }

        boolean quiet() { return warm.quiet(); }

        /** Show the user what this connection has done so far. Returns false when a new one has to be made. */
        boolean adopt(long serverId, String address) {
            if (serverId != id || !address.equals(base)) return false;
            String[] last = warm.adopt();
            if (last == null) return false;
            if (last[0] != null) events.post(Contract.ON_AUTH, last[0]);
            if (last[1] != null) events.post(Contract.ON_SYNC, last[1]);
            // A quiet connection sends no messages, so they are read only now.
            store.requestPrompts(id, base, prompts -> {
                chat.restore(prompts, System.currentTimeMillis());
                call(HarnessSession::deliverWaiting);
            });
            return true;
        }

        /** The user left the app or is back. */
        void appShown(boolean visible) {
            if (visible || !notifier.wanted()) {
                notices.show();
            } else if (notices.hide(asks.waiting())) {
                planNotices();
            }
        }

        private void planNotices() {
            main.postDelayed(() -> {
                if (closed) return;
                List<HarnessNotices.Notice> found = notices.take();
                if (!found.isEmpty()) notifier.post(id, found);
            }, HarnessNotices.SETTLE_MS);
        }

        /** The quiet connection has nothing to do any more. {@code again}: try when the user is back in the app. */
        private void giveUp(boolean again) {
            main.post(() -> {
                if (current != this || !warm.over()) return;
                if (!again) plan.drop();
                endQuiet();
            });
        }

        void call(Consumer<HarnessSession> action) {
            run(() -> {
                if (session != null && !closed) action.accept(session);
            });
        }

        /**
         * Do something at once, also while the worker waits for the network or the first connection is not made yet. The
         * new {@link HarnessSession} reads both rooms after it is known here, so nothing is lost between the two calls.
         */
        void act(Consumer<ChatRoom> before, Consumer<HarnessSession> then) {
            if (session == null) {
                before.accept(chat);
                chatChanged();
            }
            HarnessSession active = session;
            if (active != null) then.accept(active);
        }

        void openChat(String sessionId) {
            saveChats();
            saveDrafts();
            act(room -> {
                room.open(sessionId);
                asks.open(sessionId);
            }, active -> active.openChat(sessionId));
            chat.look(sessionId);
            store.requestTranscript(id, base, sessionId, view -> {
                if (chat.saved(sessionId, view)) chatChanged();
            });
            store.requestDraft(id, base, sessionId, text -> {
                if (!text.isEmpty()) post(Contract.ON_DRAFT, id + "\n" + sessionId + "\nr\n" + text);
            });
        }

        void closeChat(String sessionId) {
            act(room -> {
                asks.close(sessionId);
                room.close(sessionId);
            }, active -> active.closeChat(sessionId));
            saveChats();
            saveDrafts();
        }

        void show(boolean visible) {
            shown = visible;
            HarnessSession active = session;
            if (active != null) active.foreground(visible);
            run(() -> {
                // While the app is not shown, a widget can save another state.
                stored = "";
                if (closed || visible || !last.equals(SessionSync.LIVE)) return;
                // The Store has the time of the first answer. The widgets show when the server last answered.
                store.setSyncState(id, SessionSync.LIVE, HarnessFailure.NONE);
            });
            if (visible) return;
            saveChats();
            saveDrafts();
        }

        void draft(String sessionId, String text) {
            drafts.put(sessionId, text);
            if (draftsPlanned) return;
            draftsPlanned = true;
            main.postDelayed(this::saveDrafts, SAVE_DRAFT_MS);
        }

        void addText(String sessionId, String text) {
            saveDrafts();
            store.requestDraft(id, base, sessionId, saved -> {
                // Blood takes a saved draft once, so the one of openChat does no harm.
                if (!saved.isEmpty()) post(Contract.ON_DRAFT, id + "\n" + sessionId + "\nr\n" + saved);
                post(Contract.ON_DRAFT, id + "\n" + sessionId + "\ns\n" + text);
            });
        }

        void saveDrafts() {
            draftsPlanned = false;
            for (Map.Entry<String, String> draft : drafts.entrySet()) store.saveDraft(id, base, draft.getKey(), draft.getValue());
            drafts.clear();
        }

        private void saveChats() {
            savePlanned = false;
            for (Map.Entry<String, ChatDecode.View> view : chat.unsaved().entrySet()) {
                store.saveTranscript(id, base, view.getKey(), view.getValue());
            }
        }

        void close(boolean forget) {
            saveChats();
            saveDrafts();
            closed = true;
            HarnessSession old = session;
            if (old != null) old.close();
            // A request already on the wire may finish before this worker exits; close() never blocks the caller.
            run(() -> {
                if (forget && access != null) access.clearCookies();
                worker.shutdownNow();
            });
        }

        void shareSignIn() {
            // Cookies that the server did not accept must not replace working ones in the web view.
            boolean accepted = step == HarnessAdapter.Step.READY || step == HarnessAdapter.Step.PAIRING
                    || step == HarnessAdapter.Step.LINK;
            if (accepted) CookieBridge.exportToWebView(app, access);
        }

        void post(int code, String text) {
            main.post(() -> {
                if (!closed) events.post(code, text);
            });
        }

        // Runs on the main thread, so that a call on the worker that hangs does not hold back an answer.
        private void sendChat() {
            chatPlanned.set(false);
            if (closed) return;
            String page = chat.take();
            // The inputs of the approvals come from the transcript, so its page goes first.
            String requests = asks.take(chat::input);
            if (page == null && requests == null) return;
            chatAt = SystemClock.uptimeMillis();
            if (page != null) events.post(Contract.ON_CHAT, page);
            if (requests != null) events.post(Contract.ON_ASKS, requests);
            if (page == null || savePlanned) return;
            savePlanned = true;
            main.postDelayed(this::saveChats, SAVE_CHAT_MS);
        }

        // Timer

        @Override public void run(Runnable task) { later(0, task); }

        @Override public void later(long delayMs, Runnable task) {
            try {
                worker.schedule(task, delayMs, TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException ended) {
                // The connection is closed.
            }
        }

        // Sink

        @Override public void step(HarnessAdapter.Step next, int failure, String detail) {
            step = next;
            String line = id + "\n" + next.wire() + "\n" + failure + "\n" + detail;
            if (warm.auth(next, line)) post(Contract.ON_AUTH, line);
            else if (warm.over()) giveUp(false);
        }

        @Override public void sync(String state, int failure, long okAt) {
            String time = okAt == 0 ? "" : HomePage.clock(okAt, System.currentTimeMillis(), TimeZone.getDefault());
            String line = id + "\n" + state + "\n" + failure + "\n" + time;
            if (warm.sync(state, line)) post(Contract.ON_SYNC, line);
            else if (warm.over()) giveUp(true);
            // The widgets learn of a problem when the user opens the server, or from their own read.
            if (warm.quiet() && !state.equals(SessionSync.LIVE)) return;
            if (state.equals(SessionSync.LIVE)) time("connection");
            String next = state + failure;
            last = state;
            if (closed || state.equals(SessionSync.CONNECTING) || next.equals(stored)) return;
            stored = next;
            store.setSyncState(id, state, failure);
        }

        @Override public void batches(List<SessionMerge.Batch> batches) {
            if (closed) return;
            store.apply(id, base, batches);
            if (notices.batches(batches)) planNotices();
        }

        @Override public void created(String sessionId, int failure) {
            post(Contract.ON_NAV_RESULT, id + "\n" + failure + "\n" + sessionId);
        }

        @Override public void chatChanged() {
            if (closed || !chatPlanned.compareAndSet(false, true)) return;
            main.post(() -> main.postAtTime(this::sendChat, chatAt + CHAT_GAP_MS));
        }

        @Override public boolean borrow() {
            if (warm.borrow()) return CookieBridge.importFromWebView(app, access);
            giveUp(false);
            return false;
        }

        @Override public boolean online() { return network.getActiveNetwork() != null; }

        @Override public void address(String answered) {
            String secure = access.secureBase();
            if (closed || secure.equals(secured)) return;
            secured = secure;
            store.setSecureBase(id, base, secure);
        }
    }
}
