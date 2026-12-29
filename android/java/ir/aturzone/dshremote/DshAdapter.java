package ir.aturzone.dshremote;

import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/** DeepSeek Harness behind {@link HarnessAdapter}: {@link DshLogin}, {@link DshHttp}, {@link DshClient}. Pure Java. */
final class DshAdapter implements HarnessAdapter {
    private final long serverId;
    private final DshHttp http;
    private final LongSupplier clock;
    /** Runs the calls. Each {@link #follow} has a client of its own, so a late close cannot reach a newer one. */
    private final DshClient calls;
    private List<?> listed = Collections.emptyList();
    private DshLogin login;
    private Follower follower;
    /** The sessions that the last list reported as running. */
    private volatile Set<String> running = Collections.emptySet();

    DshAdapter(long serverId, DshHttp http, LongSupplier clock) {
        this.serverId = serverId;
        this.http = http;
        this.clock = clock;
        this.calls = new DshClient(http, new DshClient.Listener() {
            @Override public void onSessions(List<?> items) { listed = items; }
        });
    }

    @Override public SignIn open(String link) throws HarnessFailure.HarnessException {
        login = new DshLogin(http);
        try {
            return step(login.begin(link));
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
    }

    @Override public SignIn signIn(String user, String password) throws HarnessFailure.HarnessException {
        if (login == null) return open("");
        try {
            DshLogin.Result result = login.loginGateway(user, password);
            return result.code.equals("login/no-form") ? open("") : step(result);
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
    }

    @Override public SessionMerge.Batch sessions() throws HarnessFailure.HarnessException {
        try {
            calls.sessionList();
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
        SessionMerge.Batch batch = DshDecode.sessions(serverId, listed, clock.getAsLong());
        listed = Collections.emptyList();
        Set<String> now = new HashSet<>();
        for (SessionMerge.SessionItem item : batch.sessions.items) if (item.running) now.add(item.id);
        running = now;
        return batch;
    }

    @Override public String create(String workspaceId) throws HarnessFailure.HarnessException {
        try {
            String id = calls.createSession(workspaceId);
            if (SessionMerge.validId(id)) return id;
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
        throw new HarnessFailure.HarnessException(HarnessFailure.VERSION, "");
    }

    @Override public void follow(Events events) throws HarnessFailure.HarnessException {
        unfollow();
        Follower next = new Follower(events);
        follower = next;
        try {
            next.client.connect();
        } catch (IOException failed) {
            unfollow();
            throw new HarnessFailure.HarnessException(network(failed.getClass().getSimpleName()), "");
        } catch (DshHttp.DshException failed) {
            unfollow();
            throw failure(failed);
        }
    }

    @Override public void unfollow() {
        Follower old = follower;
        follower = null;
        if (old == null) return;
        old.stop();
        old.client.close();
    }

    @Override public void openChat(String sessionId, ChatEvents events) throws HarnessFailure.HarnessException {
        Follower open = follower;
        if (open == null || !open.openChat(sessionId, events)) {
            throw new HarnessFailure.HarnessException(HarnessFailure.CONNECT, "");
        }
    }

    @Override public void closeChat() {
        Follower open = follower;
        if (open != null) open.closeChat();
    }

    @Override public void openAsks(String sessionId, AskEvents events) throws HarnessFailure.HarnessException {
        Follower open = follower;
        if (open == null || !open.openAsks(sessionId, events)) {
            throw new HarnessFailure.HarnessException(HarnessFailure.CONNECT, "");
        }
    }

    @Override public void closeAsks() {
        Follower open = follower;
        if (open != null) open.closeAsks();
    }

    @Override public void answer(Ask ask, Ask.Reply reply) throws HarnessFailure.HarnessException {
        Follower open = follower;
        String client = open == null ? null : open.asking(ask.session);
        if (client == null) throw new HarnessFailure.HarnessException(HarnessFailure.CONNECT, "");
        try {
            calls.answer(client, ask.id, DshAsks.outcome(ask, reply));
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
    }

    @Override public void prompt(String sessionId, String text, String requestId)
            throws HarnessFailure.HarnessException {
        try {
            if (calls.prompt(sessionId, text, requestId, "queue")) return;
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
        throw new HarnessFailure.HarnessException(HarnessFailure.VERSION, "");
    }

    @Override public void cancel(String sessionId) throws HarnessFailure.HarnessException {
        try {
            calls.cancel(sessionId);
        } catch (DshHttp.DshException failed) {
            throw failure(failed);
        }
    }

    @Override public String address() { return http.baseUri().toString(); }

    /** One open session. Used only with the lock of its {@link Follower}. */
    private static final class Chat {
        final ChatEvents events;
        final ChatDecode.State state = new ChatDecode.State();
        String stream;

        Chat(ChatEvents events) { this.events = events; }
    }

    /** The requests of one session. Used only with the lock of its {@link Follower}. */
    private static final class Asks {
        final String session;
        final AskEvents events;
        String stream;
        /** The name that DSH gave this client, which an answer has to carry. */
        String client;

        Asks(String session, AskEvents events) {
            this.session = session;
            this.events = events;
        }
    }

    private final class Follower implements DshClient.Listener {
        final DshClient client = new DshClient(http, this);
        private final Events events;
        private boolean stopped;
        private Chat chat;
        private Asks asks;

        Follower(Events events) { this.events = events; }

        synchronized void stop() {
            stopped = true;
            chat = null;
            asks = null;
        }

        /** The lock is held while the request goes out, so that a fast answer finds the id of its stream. */
        synchronized boolean openChat(String sessionId, ChatEvents listener) {
            closeChat();
            if (stopped) return false;
            Chat next = new Chat(listener);
            chat = next;
            next.stream = client.openSession(sessionId);
            if (next.stream == null) chat = null;
            return next.stream != null;
        }

        synchronized void closeChat() {
            Chat old = chat;
            chat = null;
            if (old != null) client.closeSession(old.stream);
        }

        synchronized boolean openAsks(String sessionId, AskEvents listener) {
            closeAsks();
            if (stopped) return false;
            Asks next = new Asks(sessionId, listener);
            asks = next;
            next.stream = client.openStream(DshClient.STREAM_EVENTS, null);
            if (next.stream == null) asks = null;
            return next.stream != null;
        }

        synchronized void closeAsks() {
            Asks old = asks;
            asks = null;
            if (old != null) client.cancelStream(old.stream);
        }

        /** The name of this client if it can answer for the session, or null. */
        synchronized String asking(String sessionId) {
            return stopped || asks == null || !asks.session.equals(sessionId) ? null : asks.client;
        }

        private synchronized void onEvent(String streamId, Object value) {
            Map<?, ?> frame = Json.map(value);
            if (stopped || asks == null || !streamId.equals(asks.stream) || frame == null) return;
            String type = Json.string(frame.get("type"));
            if ("ready".equals(type)) {
                String name = Json.string(frame.get("clientId"));
                if (name == null || name.isEmpty()) {
                    AskEvents ended = asks.events;
                    closeAsks();
                    ended.onAsksLost(HarnessFailure.VERSION);
                } else if (asks.client == null) {
                    asks.client = name;
                    asks.events.onAsksReady();
                }
            } else if ("cancel".equals(type)) {
                String id = Json.string(frame.get("eventId"));
                if (id != null) asks.events.onAskEnded(id);
            } else if ("waterfall".equals(type)) {
                // Requests of other sessions come too. They are left alone, so that another client can answer them.
                Ask ask = DshAsks.ask(frame);
                if (ask != null && ask.session.equals(asks.session)) asks.events.onAsk(ask);
            }
        }

        @Override public void onStreamItem(String streamId, String endpoint, Object value) {
            if (endpoint.equals(DshClient.STREAM_EVENTS)) {
                onEvent(streamId, value);
                return;
            }
            if (!endpoint.equals(DshClient.STREAM_SESSION)) {
                onStreamItem(endpoint, value);
                return;
            }
            synchronized (this) {
                if (stopped || chat == null || !streamId.equals(chat.stream)) return;
                if (ChatDecode.apply(chat.state, value)) chat.events.onChat(chat.state.view());
            }
        }

        @Override public void onStreamClosed(String streamId, String endpoint, String code, String message) {
            if (endpoint.equals(DshClient.STREAM_WORKSPACES)) {
                // Without the workspaces the list is wrong. The other two streams only refine it.
                drop(code == null ? HarnessFailure.SERVER : DshAdapter.failure(code));
            } else if (endpoint.equals(DshClient.STREAM_SESSION)) {
                synchronized (this) {
                    if (stopped || chat == null || !streamId.equals(chat.stream)) return;
                    ChatEvents ended = chat.events;
                    chat = null;
                    ended.onChatLost(code == null ? HarnessFailure.SERVER : DshAdapter.failure(code));
                }
            } else if (endpoint.equals(DshClient.STREAM_EVENTS)) {
                synchronized (this) {
                    if (stopped || asks == null || !streamId.equals(asks.stream)) return;
                    AskEvents ended = asks.events;
                    asks = null;
                    ended.onAsksLost(code == null ? HarnessFailure.SERVER : DshAdapter.failure(code));
                }
            }
        }

        private synchronized void drop(int failure) {
            if (stopped) return;
            stopped = true;
            events.onDropped(failure);
        }

        @Override public void onStreamItem(String endpoint, Object value) {
            SessionMerge.Batch batch = DshDecode.item(serverId, endpoint, value);
            boolean stale = batch == null && endpoint.equals(DshClient.STREAM_CONTROL) && startsRun(value);
            synchronized (this) {
                if (stopped) return;
                if (batch != null) events.onBatch(batch);
                if (stale) events.onStale();
            }
        }

        /** Work in a session that the last list did not report as running. DSH sends no frame that says so. */
        private boolean startsRun(Object value) {
            Map<?, ?> frame = Json.map(value);
            Object id = frame == null ? null : frame.get("sessionId");
            return id instanceof String && !running.contains(id);
        }

        @Override public void onSocketClosed(String reason) {
            boolean byContent = reason.equals("stream-lost") || reason.equals("bad-json");
            drop(byContent ? HarnessFailure.SERVER : HarnessFailure.CONNECT);
        }

        // A frame was lost, so the rows may be out of date. Following again sends all of them.
        @Override public void onError(String code) { drop(HarnessFailure.SERVER); }
    }

    private SignIn step(DshLogin.Result result) {
        switch (result.state) {
            case READY: return new SignIn(Step.READY, HarnessFailure.NONE, "");
            case GATEWAY_FORM: return new SignIn(Step.PASSWORD, HarnessFailure.NONE, http.baseUri().getScheme());
            case WRONG_PASSWORD:
                return new SignIn(Step.PASSWORD, HarnessFailure.WRONG_PASSWORD, http.baseUri().getScheme());
            case PAIRING: return new SignIn(Step.PAIRING, HarnessFailure.NONE, "");
            case DSH_LOGIN: return new SignIn(Step.LINK, failure(result.code), "");
            default: return new SignIn(Step.FAILED, failure(result.code), detail(result.code));
        }
    }

    private static HarnessFailure.HarnessException failure(DshHttp.DshException failed) {
        return new HarnessFailure.HarnessException(failure(failed.code), detail(failed.code));
    }

    /** The {@link HarnessFailure} for a stable code of {@link DshHttp} or {@link DshLogin}, or for a DSH error. */
    static int failure(String code) {
        int slash = code.indexOf('/');
        String reason = code.substring(slash + 1);
        switch (slash < 0 ? "" : code.substring(0, slash)) {
            case "network": return network(reason);
            case "auth":
                switch (reason) {
                    case "sign-in": return HarnessFailure.SIGN_IN;
                    case "wrong-password": return HarnessFailure.WRONG_PASSWORD;
                    case "forbidden": return HarnessFailure.REFUSED;
                    case "basic": return HarnessFailure.METHOD;
                    default: return HarnessFailure.REJECTED;
                }
            case "login": return HarnessFailure.LINK_USED;
            case "server": return reason.equals("not-dsh") ? HarnessFailure.NOT_SERVER : HarnessFailure.VERSION;
            case "http":
                if (reason.startsWith("5") || reason.equals("429")) return HarnessFailure.SERVER;
                return reason.equals("404") ? HarnessFailure.NOT_SERVER : HarnessFailure.OTHER;
            case "rpc":
                if (reason.equals("bad-value")) return HarnessFailure.VERSION;
                return reason.startsWith("bad-") ? HarnessFailure.NOT_SERVER : HarnessFailure.OTHER;
            case "address": return HarnessFailure.OTHER;
            default: return HarnessFailure.REJECTED;
        }
    }

    private static int network(String reason) {
        if (reason.startsWith("SSL") || reason.startsWith("Cert")) return HarnessFailure.TLS;
        switch (reason) {
            case "UnknownHostException": return HarnessFailure.HOST_LOOKUP;
            case "SocketTimeoutException": return HarnessFailure.TIMEOUT;
            case "redirect-loop": return HarnessFailure.REDIRECT_LOOP;
            case "cross-origin": return HarnessFailure.METHOD;
            case "downgrade":
            case "bad-url":
            case "bad-scheme":
            case "bad-redirect": return HarnessFailure.NOT_SERVER;
            default: return HarnessFailure.CONNECT;
        }
    }

    /** What the user can report: an HTTP status or a DSH error code. */
    private static String detail(String code) {
        if (code.startsWith("http/")) return "HTTP " + code.substring("http/".length());
        return failure(code) == HarnessFailure.REJECTED || failure(code) == HarnessFailure.OTHER
                ? SessionMerge.bound(code, 64) : "";
    }
}
