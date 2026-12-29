package ir.aturzone.dshremote;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.List;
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

    private final Context app;
    private final Events events;
    private final Store store;
    private final CookieFiles cookies;
    private final ConnectivityManager network;
    private final Handler main = new Handler(Looper.getMainLooper());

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
        this.network = app.getSystemService(ConnectivityManager.class);
        store.addListener(changes);
        network.registerDefaultNetworkCallback(networks);
    }

    /** Replace the connection. {@code link} is a login link to {@code base}, or empty. */
    void connect(long id, String base, String link) {
        if (current != null) current.close(false);
        Connection next = new Connection(id, base);
        current = next;
        // The answer comes after the Book that was saved before this request.
        store.requestAddress(id, base, address -> next.start(address, link));
    }

    void signIn(long id, String user, String password) { call(id, session -> session.signIn(user, password)); }

    void refresh(long id) { call(id, HarnessSession::refresh); }

    void create(long id, String workspaceId) { call(id, session -> session.create(workspaceId)); }

    void openChat(long id, String session) {
        if (SessionMerge.validId(session)) call(id, active -> active.openChat(session));
    }

    void closeChat(long id, String session) { call(id, active -> active.closeChat(session)); }

    /** Send a message. Its id is made here, before the first try. */
    void prompt(long id, String session, String text) {
        String request = UUID.randomUUID().toString();
        if (SessionMerge.validId(session)) call(id, active -> active.prompt(session, text, request));
    }

    void promptAgain(long id, String request) { call(id, active -> active.promptAgain(request)); }

    void stop(long id, String session) { call(id, active -> active.stop(session)); }

    /** End the connection of a server. {@code forget} also deletes the native sign-in. */
    void disconnect(long id, boolean forget) {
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
        if (current != null) current.call(session -> session.foreground(shown));
        if (shown && rowsId != 0) updateRows();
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
        });
    }

    /** One server, one worker thread and one {@link HarnessSession}. */
    private final class Connection implements HarnessSession.Timer, HarnessSession.Sink {
        final long id;
        private final String base;
        private final ScheduledThreadPoolExecutor worker;
        private volatile boolean closed;
        private volatile DshHttp http;
        private volatile HarnessSession session;
        /** The last state in the Store and the last https address there. Only on the worker. */
        private String stored = "";
        private String secured = "";
        private volatile HarnessAdapter.Step step = HarnessAdapter.Step.CHECKING;
        private final ChatRoom chat;
        private final AtomicBoolean chatPlanned = new AtomicBoolean();
        /** Only on the main thread. */
        private long chatAt;

        Connection(long id, String base) {
            this.id = id;
            this.base = base;
            chat = new ChatRoom(id);
            worker = new ScheduledThreadPoolExecutor(1, task -> {
                Thread thread = new Thread(task, "DshHarness");
                thread.setDaemon(true);
                return thread;
            });
        }

        void start(String address, String link) {
            boolean shown = foreground;
            run(() -> {
                if (closed) return;
                try {
                    http = new DshHttp(address, cookies.file(id, base));
                } catch (DshHttp.DshException invalid) {
                    int failure = DshAdapter.failure(invalid.code);
                    step(HarnessAdapter.Step.FAILED, failure, "");
                    sync(SessionSync.ERROR, failure, 0);
                    return;
                }
                if (http.cookieHeader().isEmpty()) borrow();
                HarnessSession next = new HarnessSession(new DshAdapter(id, http, System::currentTimeMillis), chat, this,
                        this, System::currentTimeMillis);
                session = next;
                if (closed) return;
                next.foreground(shown);
                next.start(link);
            });
        }

        void call(Consumer<HarnessSession> action) {
            run(() -> {
                if (session != null && !closed) action.accept(session);
            });
        }

        void close(boolean forget) {
            closed = true;
            HarnessSession old = session;
            if (old != null) old.close();
            // TODO(DshHttp): abort a running request. Until then the thread ends when the request does.
            run(() -> {
                if (forget && http != null) http.clearCookies();
                worker.shutdownNow();
            });
        }

        void shareSignIn() {
            // Cookies that the server did not accept must not replace working ones in the web view.
            boolean accepted = step == HarnessAdapter.Step.READY || step == HarnessAdapter.Step.PAIRING
                    || step == HarnessAdapter.Step.LINK;
            if (accepted) CookieBridge.exportToWebView(app, http.baseUri().toString(), http);
        }

        private void post(int code, String text) {
            main.post(() -> {
                if (!closed) events.post(code, text);
            });
        }

        // Runs on the main thread, so that a call on the worker that hangs does not hold back an answer.
        private void sendChat() {
            chatPlanned.set(false);
            if (closed) return;
            String page = chat.take();
            if (page == null) return;
            chatAt = SystemClock.uptimeMillis();
            events.post(Contract.ON_CHAT, page);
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
            post(Contract.ON_AUTH, id + "\n" + next.wire() + "\n" + failure + "\n" + detail);
        }

        @Override public void sync(String state, int failure, long okAt) {
            String time = okAt == 0 ? "" : HomePage.clock(okAt, System.currentTimeMillis(), TimeZone.getDefault());
            post(Contract.ON_SYNC, id + "\n" + state + "\n" + failure + "\n" + time);
            String next = state + failure;
            if (closed || state.equals(SessionSync.CONNECTING) || next.equals(stored)) return;
            stored = next;
            store.setSyncState(id, state, failure);
        }

        @Override public void batches(List<SessionMerge.Batch> batches) {
            if (!closed) store.apply(id, base, batches);
        }

        @Override public void created(String sessionId, int failure) {
            post(Contract.ON_NAV_RESULT, id + "\n" + failure + "\n" + sessionId);
        }

        @Override public void chatChanged() {
            if (closed || !chatPlanned.compareAndSet(false, true)) return;
            main.post(() -> main.postAtTime(this::sendChat, chatAt + CHAT_GAP_MS));
        }

        @Override public boolean borrow() {
            return CookieBridge.importFromWebView(app, http.baseUri().toString(), http);
        }

        @Override public boolean online() { return network.getActiveNetwork() != null; }

        @Override public void address(String answered) {
            String secure = http.secureBase();
            if (closed || secure.equals(secured)) return;
            secured = secure;
            store.setSecureBase(id, base, secure);
        }
    }
}
