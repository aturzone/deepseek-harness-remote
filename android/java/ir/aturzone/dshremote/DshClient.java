package ir.aturzone.dshremote;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Native DSH remote client for one server: HTTP unary RPC plus the WebSocket stream mux.
 * Pure Java (no Android classes); UI layers subscribe to the Listener and render in Blood.
 *
 * <p>Every {@link #connect()} starts a new generation: it closes the previous socket and ignores everything that
 * arrives from it later. The client does not reconnect by itself. After {@link Listener#onSocketClosed} the owner
 * calls connect() again, which delivers new baselines, and then {@link #sessionList()}. No lock is held during a
 * callback.
 */
final class DshClient {
    static final String STREAM_WORKSPACES = "workspace/follow";
    static final String STREAM_STATUS = "sessionStatus/follow";
    static final String STREAM_CONTROL = "session/control";
    static final String STREAM_SESSION = "session/follow";
    /** Requests to the user. DSH takes a client with this stream for one that can answer them. */
    static final String STREAM_EVENTS = "$events";
    private static final String[] BASELINES = {STREAM_WORKSPACES, STREAM_STATUS, STREAM_CONTROL};

    /**
     * onSocketOpen runs on the thread that called connect(), onSessions on the thread that called sessionList(), and
     * the stream callbacks in order on the socket's event thread. Post to the main thread before touching a view.
     */
    interface Listener {
        default void onSocketOpen() {}
        /** The connection is lost. Comes at most once for each connect(), and not after close(). */
        default void onSocketClosed(String reason) {}
        default void onSessions(List<?> items) {}
        default void onStreamItem(String endpoint, Object value) {}
        /** The same item with the id that openStream returned, for an endpoint that can be open more than once. */
        default void onStreamItem(String streamId, String endpoint, Object value) { onStreamItem(endpoint, value); }
        /**
         * The server ended one stream with an error. If a baseline stream had delivered items, onSocketClosed
         * follows, because its state can no longer be trusted. A baseline stream that fails before its first item
         * leaves the connection open: this DSH version may not have it, and reconnecting would not help.
         */
        default void onStreamError(String endpoint, String code, String message) {}
        default void onStreamEnd(String endpoint) {}
        /** One stream ended. {@code code} is null when the server ended it without an error. */
        default void onStreamClosed(String streamId, String endpoint, String code, String message) {
            if (code == null) onStreamEnd(endpoint);
            else onStreamError(endpoint, code, message);
        }
        default void onError(String code) {}
    }

    /** Transport abstraction so tests can inject an in-memory socket. */
    interface Transport {
        void connect() throws IOException;
        boolean sendText(String text);
        void close();
    }

    private static final class Stream {
        final String endpoint;
        final boolean baseline;
        boolean delivered;

        Stream(String endpoint, boolean baseline) {
            this.endpoint = endpoint;
            this.baseline = baseline;
        }
    }

    private final DshHttp http;
    private final Listener listener;
    /** The transport given by a test, or null to use a new {@link DshSocket} for each connection. */
    private final Transport injected;

    /** Guards the fields below. */
    private final Object state = new Object();
    private int generation;
    private Transport transport;
    private final Map<String, Stream> streams = new LinkedHashMap<>();
    private int nextStream = 1;
    private volatile boolean open;
    private volatile boolean closed;

    DshClient(DshHttp http, Listener listener) {
        this(http, listener, null);
    }

    DshClient(DshHttp http, Listener listener, Transport transport) {
        this.http = http;
        this.listener = listener == null ? new Listener() {} : listener;
        this.injected = transport;
    }

    /**
     * Connect the stream socket and open the three baseline streams, replacing any earlier connection. A refused
     * upgrade throws a DshException with the codes of {@link DshHttp#rpc}. After close() this always throws. When it
     * throws, onSocketClosed does not follow.
     */
    void connect() throws IOException, DshHttp.DshException {
        Transport previous;
        Transport next;
        int current;
        synchronized (state) {
            // close() on another thread can come before connect(); connecting then would leave a socket nobody closes.
            if (closed) throw new IOException("client closed");
            current = ++generation;
            open = false;
            streams.clear();
            previous = transport;
            next = injected != null ? injected : socket(current);
            transport = next;
        }
        if (previous != null && previous != next) previous.close();
        try {
            next.connect();
        } catch (IOException failed) {
            synchronized (state) {
                if (current == generation) {
                    open = false;
                    streams.clear();
                    transport = null;
                }
            }
            if (failed instanceof DshSocket.RefusedException) {
                DshSocket.RefusedException refused = (DshSocket.RefusedException) failed;
                throw DshHttp.refused(refused.status, refused.authScheme);
            }
            throw failed;
        }
    }

    private Transport socket(int current) {
        DshSocket socket = new DshSocket(http.baseUri(), http.origin(), http.cookieHeader(), http.tls(), new DshSocket.Listener() {
            @Override public void onOpen() { opened(current); }
            @Override public void onText(String message) { received(current, message); }
            @Override public void onClosed(String reason) { lost(current, reason); }
        });
        return new Transport() {
            @Override public void connect() throws IOException { socket.connect(); }
            @Override public boolean sendText(String text) { return socket.sendText(text); }
            @Override public void close() { socket.close(); }
        };
    }

    /** For an injected transport: the WebSocket upgrade succeeded. */
    void socketOpen() { opened(generation()); }

    /** For an injected transport: one text message arrived. */
    void socketText(String message) { received(generation(), message); }

    /** For an injected transport: the connection ended. */
    void socketClosed(String reason) { lost(generation(), reason); }

    private int generation() { synchronized (state) { return generation; } }

    private boolean isCurrent(int number) { synchronized (state) { return !closed && number == generation; } }

    private void opened(int number) {
        synchronized (state) {
            if (closed || number != generation) return;
            streams.clear();
            open = true;
        }
        listener.onSocketOpen();
        for (String endpoint : BASELINES) {
            if (!isCurrent(number)) return;
            if (send(number, endpoint, null, true) == null) {
                lost(number, "send-failed");
                return;
            }
        }
    }

    /** End this generation and report it once. */
    private void lost(int number, String reason) {
        Transport ended;
        synchronized (state) {
            if (closed || number != generation) return;
            generation++;
            open = false;
            streams.clear();
            ended = transport;
            transport = null;
        }
        if (ended != null) ended.close();
        listener.onSocketClosed(reason == null ? "closed" : reason);
    }

    /** Handle one mux frame (item/error/end). */
    private void received(int number, String message) {
        if (message == null || !isCurrent(number)) return;
        Map<?, ?> frame;
        try {
            frame = Json.map(Json.parse(message, Json.DEFAULT_MAX_DEPTH, DshSocket.MAX_MESSAGE_BYTES));
        } catch (Json.ParseException bad) {
            frame = null;
        }
        if (frame == null) {
            // An unknown update is missing now, so only new baselines can make the state right again.
            listener.onError("stream/bad-json");
            lost(number, "bad-json");
            return;
        }
        String type = Json.string(frame.get("type"));
        String streamId = Json.string(frame.get("streamId"));
        boolean item = "item".equals(type);
        boolean error = "error".equals(type);
        if (!item && !error && !"end".equals(type)) return;
        Stream stream;
        boolean hadItems;
        synchronized (state) {
            if (closed || number != generation) return;
            stream = item ? streams.get(streamId) : streams.remove(streamId);
            // A frame for a cancelled stream can still be on its way.
            if (stream == null) return;
            hadItems = stream.delivered;
            if (item) stream.delivered = true;
        }
        if (item) {
            listener.onStreamItem(streamId, stream.endpoint, frame.get("value"));
            return;
        }
        if (error) {
            Map<?, ?> details = Json.map(frame.get("error"));
            String code = details == null ? null : Json.string(details.get("code"));
            String text = details == null ? null : Json.string(details.get("message"));
            listener.onStreamClosed(streamId, stream.endpoint, code == null ? "stream/error" : code, text == null ? "" : text);
        } else {
            listener.onStreamClosed(streamId, stream.endpoint, null, "");
        }
        if (stream.baseline && hadItems) lost(number, "stream-lost");
    }

    /**
     * Send an open frame for one stream endpoint and return its stream id, or null when offline. Blocks on the
     * network, as do cancelStream and the RPC methods.
     */
    String openStream(String endpoint, Map<String, Object> args) {
        return send(generation(), endpoint, args, false);
    }

    /** Open the live transcript stream for one session; frames arrive as {@link #STREAM_SESSION}. */
    String openSession(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) return null;
        Map<String, Object> address = new LinkedHashMap<>();
        address.put("kind", "session");
        address.put("sessionId", sessionId);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("address", address);
        args.put("maxMessages", 60);
        Map<String, Object> window = new LinkedHashMap<>();
        window.put("minMessages", 20);
        window.put("minTurns", 2);
        args.put("turnWindow", window);
        args.put("activate", true);
        args.put("assistantStream", true);
        return openStream(STREAM_SESSION, args);
    }

    /** Close the live transcript stream for a session, if one is open. */
    void closeSession(String streamId) {
        if (streamId != null) cancelStream(streamId);
    }

    private String send(int number, String endpoint, Map<String, Object> args, boolean baseline) {
        Transport target;
        String id;
        synchronized (state) {
            if (!open || number != generation || transport == null) return null;
            target = transport;
            id = "s" + (nextStream++);
            streams.put(id, new Stream(endpoint, baseline));
        }
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "open");
        frame.put("streamId", id);
        frame.put("endpoint", endpoint);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("args", args == null ? new LinkedHashMap<String, Object>() : args);
        frame.put("payload", payload);
        if (target.sendText(Json.write(frame))) return id;
        synchronized (state) { streams.remove(id); }
        return null;
    }

    void cancelStream(String streamId) {
        Transport target;
        synchronized (state) {
            if (streamId == null || !open || transport == null || streams.remove(streamId) == null) return;
            target = transport;
        }
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "cancel");
        frame.put("streamId", streamId);
        target.sendText(Json.write(frame));
    }

    /** Fetch all session summaries. The callback lands on the caller thread, and is skipped after close(). */
    void sessionList() throws DshHttp.DshException {
        if (closed) return;
        Map<String, Object> request = new LinkedHashMap<>();
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("request", request);
        try {
            Object value = http.rpc("session/list", args);
            Map<?, ?> map = Json.map(value);
            List<?> items = map == null ? null : Json.list(map.get("items"));
            // An empty list would remove every cached session, so a reply without one is a failure.
            if (items == null) throw new DshHttp.DshException("rpc/bad-value", 200, true, "Missing session list");
            if (!closed) listener.onSessions(items);
        } catch (DshHttp.DshException failed) {
            if (!failed.transport) listener.onError(failed.code);
            throw failed;
        }
    }

    /** Create or reuse a blank session in a workspace; returns the session id. */
    String createSession(String workspaceId) throws DshHttp.DshException {
        Map<String, Object> request = new LinkedHashMap<>();
        if (workspaceId != null && !workspaceId.isEmpty()) request.put("workspaceId", workspaceId);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("request", request);
        Object value = http.rpc("session/create", args);
        Map<?, ?> map = Json.map(value);
        return map == null ? null : Json.string(map.get("sessionId"));
    }

    /** Send a text prompt to a session; requestId makes a retry idempotent on the Host. */
    boolean prompt(String sessionId, String text, String requestId, String mode) throws DshHttp.DshException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("requestId", requestId);
        request.put("sessionId", sessionId);
        request.put("mode", mode == null ? "queue" : mode);
        List<Object> content = new ArrayList<>();
        Map<String, Object> part = new LinkedHashMap<>();
        part.put("type", "text");
        part.put("text", text == null ? "" : text);
        content.add(part);
        request.put("content", content);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("request", request);
        Object value = http.rpc("session/prompt", args);
        Map<?, ?> map = Json.map(value);
        return map != null && Json.booleanValue(map.get("accepted"), false);
    }

    boolean cancel(String sessionId) throws DshHttp.DshException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("sessionId", sessionId);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("request", request);
        Object value = http.rpc("session/cancel", args);
        Map<?, ?> map = Json.map(value);
        return map != null && Json.booleanValue(map.get("accepted"), false);
    }

    /** Answer a request that {@link #STREAM_EVENTS} delivered to this client. DSH ignores a late or second answer. */
    void answer(String clientId, String eventId, Map<String, Object> outcome) throws DshHttp.DshException {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("clientId", clientId);
        args.put("eventId", eventId);
        args.put("outcome", outcome);
        http.rpc(STREAM_EVENTS + "/result", args);
    }

    boolean isOpen() { return open; }

    /** Close for good without waiting for the network; no socket callback follows, except one that is already running. */
    void close() {
        Transport ended;
        synchronized (state) {
            if (closed) return;
            closed = true;
            generation++;
            open = false;
            streams.clear();
            ended = transport;
            transport = null;
        }
        if (ended != null) ended.close();
    }
}
