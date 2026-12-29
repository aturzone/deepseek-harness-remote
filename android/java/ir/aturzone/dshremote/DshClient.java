package ir.aturzone.dshremote;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Native DSH remote client for one server: HTTP unary RPC plus the WebSocket stream mux.
 * Pure Java (no Android classes); UI layers subscribe to the Listener and render in Blood.
 */
final class DshClient {
    static final String STREAM_WORKSPACES = "workspace/follow";
    static final String STREAM_STATUS = "sessionStatus/follow";
    static final String STREAM_CONTROL = "session/control";

    interface Listener {
        default void onSocketOpen() {}
        default void onSocketClosed(String reason) {}
        default void onSessions(List<?> items) {}
        default void onStreamItem(String endpoint, Object value) {}
        default void onStreamError(String endpoint, String code, String message) {}
        default void onStreamEnd(String endpoint) {}
        default void onError(String code) {}
    }

    /** Transport abstraction so tests can inject an in-memory socket. */
    interface Transport {
        void connect() throws IOException;
        boolean sendText(String text);
        void close();
    }

    private final DshHttp http;
    private final Listener listener;
    private final boolean customTransport;
    private Transport transport;
    private final Map<String, String> streams = new LinkedHashMap<>();
    private int nextStream = 1;
    private volatile boolean open;
    private volatile boolean closed;

    DshClient(DshHttp http, Listener listener) {
        this.http = http;
        this.listener = listener == null ? new Listener() {} : listener;
        this.customTransport = false;
    }

    DshClient(DshHttp http, Listener listener, Transport transport) {
        this.http = http;
        this.listener = listener == null ? new Listener() {} : listener;
        this.transport = transport;
        this.customTransport = true;
    }

    /** Connect the stream socket and open the three baseline streams. */
    void connect() throws IOException, DshHttp.DshException {
        closed = false;
        open = false;
        streams.clear();
        if (!customTransport) {
            DshSocket socket = new DshSocket(http.baseUri(), http.origin(), http.cookieHeader(), new DshSocket.Listener() {
                @Override public void onOpen() { DshClient.this.socketOpen(); }
                @Override public void onText(String message) { DshClient.this.socketText(message); }
                @Override public void onClosed(String reason) { DshClient.this.socketClosed(reason); }
            });
            transport = new Transport() {
                @Override public void connect() throws IOException { socket.connect(); }
                @Override public boolean sendText(String text) { return socket.sendText(text); }
                @Override public void close() { socket.close(); }
            };
        }
        if (transport == null) throw new IOException("no transport");
        transport.connect();
    }

    /** Called by the socket when the WebSocket upgrade succeeded. */
    synchronized void socketOpen() {
        if (closed) return;
        streams.clear();
        open = true;
        listener.onSocketOpen();
        openStream(STREAM_WORKSPACES, emptyArgs());
        openStream(STREAM_STATUS, emptyArgs());
        openStream(STREAM_CONTROL, emptyArgs());
    }

    synchronized void socketClosed(String reason) {
        open = false;
        streams.clear();
        if (!closed) listener.onSocketClosed(reason == null ? "closed" : reason);
    }

    /** Handle one mux frame (item/error/end). */
    synchronized void socketText(String message) {
        if (closed || message == null) return;
        Object parsed;
        try {
            parsed = Json.parse(message);
        } catch (Json.ParseException bad) {
            listener.onError("stream/bad-json");
            return;
        }
        Map<?, ?> frame = Json.map(parsed);
        if (frame == null) return;
        String type = Json.string(frame.get("type"));
        String streamId = Json.string(frame.get("streamId"));
        String endpoint = streamId == null ? null : streams.get(streamId);
        if (endpoint == null) return;
        if ("item".equals(type)) {
            listener.onStreamItem(endpoint, frame.get("value"));
        } else if ("error".equals(type)) {
            Map<?, ?> error = Json.map(frame.get("error"));
            String code = error == null ? "stream/error" : Json.string(error.get("code"));
            String text = error == null ? "" : Json.string(error.get("message"));
            listener.onStreamError(endpoint, code == null ? "stream/error" : code, text == null ? "" : text);
        } else if ("end".equals(type)) {
            streams.remove(streamId);
            listener.onStreamEnd(endpoint);
        }
    }

    /** Send an open frame for one stream endpoint and return its stream id, or null when offline. */
    synchronized String openStream(String endpoint, Map<String, Object> args) {
        if (!open || transport == null) return null;
        String id = "s" + (nextStream++);
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "open");
        frame.put("streamId", id);
        frame.put("endpoint", endpoint);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("args", args == null ? new LinkedHashMap<String, Object>() : args);
        frame.put("payload", payload);
        streams.put(id, endpoint);
        if (!transport.sendText(Json.write(frame))) {
            streams.remove(id);
            return null;
        }
        return id;
    }

    synchronized void cancelStream(String streamId) {
        if (streamId == null || !open || transport == null) return;
        streams.remove(streamId);
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("type", "cancel");
        frame.put("streamId", streamId);
        transport.sendText(Json.write(frame));
    }

    /** Fetch all session summaries; callbacks land on the caller thread. */
    void sessionList() throws DshHttp.DshException {
        if (closed) return;
        Map<String, Object> request = new LinkedHashMap<>();
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("request", request);
        try {
            Object value = http.rpc("session/list", args);
            Map<?, ?> map = Json.map(value);
            List<?> items = map == null ? null : Json.list(map.get("items"));
            listener.onSessions(items == null ? new ArrayList<>() : items);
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

    boolean isOpen() { return open; }

    synchronized void close() {
        if (closed) return;
        closed = true;
        open = false;
        streams.clear();
        if (transport != null) transport.close();
        if (!customTransport) transport = null;
    }

    private static Map<String, Object> emptyArgs() {
        return new LinkedHashMap<>();
    }
}
