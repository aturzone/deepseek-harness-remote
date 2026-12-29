package ir.aturzone.dshremote;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Page bridge for DSH Remote 0.0.3. Implements {@link PageHooks} for the WebView host and speaks
 * the {@link BridgeProtocol} protocol with the injected {@code res/raw/dsh_bridge.js} over a
 * WebMessage channel (never addJavascriptInterface). It injects only when the main document URL
 * passes {@link ServerAddress#isServerOrigin}, validates every message, routes session state
 * batches to {@link Store}, correlates navigation, search, RPC, insertion and harvest replies, and
 * exposes host callbacks for Blood.
 *
 * <p>Wiring: construct one instance with the application/activity context, {@link Store},
 * {@link Settings} and a {@link Callback}; give it to WebShell/WebPages as a {@link PageHooks}
 * implementation; call {@link #onActivityStarted(long)} / {@link #onActivityStopped()} with the
 * active server; call {@link #noteProgress(long, int)} from WebView load progress; call
 * {@link #openSession(long, String)}, {@link #newSession(long, String)},
 * {@link #search(long, String)}, {@link #rpc(long, String, Map, RpcCallback)},
 * {@link #insertText(long, String, InsertCallback)}, {@link #requestHarvest(long, List)} and
 * {@link #pollState(long, List)} from the host. Never logs titles, URLs, tokens or page content.
 */
final class PageBridge implements PageHooks {
    private static final long PING_INTERVAL_MS = 5000L;
    private static final long RPC_TIMEOUT_MS = 30_000L;
    private static final long INSERT_TIMEOUT_MS = 3000L;

    /** Host integration callbacks; all are invoked on the main thread. */
    interface Callback {
        default void onRows(long serverId, String rowsPage) {}

        default void onSync(long serverId, String state, String freshness) {}

        default void onServers() {}

        default void onSessionShown(long serverId, String sessionId) {}

        default void onNavResult(long serverId, String sessionId, boolean ok, String method) {}

        default void onSearch(long serverId, String query, List<BridgeProtocol.SearchItem> items, boolean done) {}

        default void onLink(long serverId, String action, String sessionId, String workspaceId) {}

        default void onOpener(long serverId) {}

        default void onPageReady(long serverId, BridgeProtocol.Ready ready) {}

        default void onContentReady(long serverId) {}

        default void onPageProgress(long serverId, int percent, long loadedBytes, long totalBytes) {}

        default void onHarvestChunk(long serverId, BridgeProtocol.AssetChunk chunk) {}

        default void onSettings(String key) {}

        default void onLog(long serverId, String code) {}
    }

    interface RpcCallback {
        void onResult(boolean ok, Object value, String code, int status);
    }

    interface InsertCallback {
        void onResult(boolean ok, String method);
    }

    private static final class PendingRpc {
        final RpcCallback callback;
        PendingRpc(RpcCallback callback) {
            this.callback = callback;
        }
    }

    private static final class PendingInsert {
        final InsertCallback callback;
        PendingInsert(InsertCallback callback) {
            this.callback = callback;
        }
    }

    private static final class PageState {
        final long serverId;
        ServerAddress server;
        final WebView web;
        long gen;
        String url;
        String origin;
        WebMessagePort port;
        String nonce;
        boolean handshakePosted;
        int handshakeAttempts;
        boolean connected;
        boolean ready;
        boolean contentReady;
        boolean syncRunning;
        boolean pingOutstanding;
        int missedPings;
        long lastPingAt;
        long lastPongAt;
        long outId = 1;
        int progressPercent;
        BridgeProtocol.Ready readyInfo;
        final SessionSync.State sync;
        final Map<Long, PendingRpc> pendingRpc = new HashMap<>();
        final Map<Long, PendingInsert> pendingInsert = new HashMap<>();
        String lastSearchQuery = "";
        boolean searching;

        PageState(long serverId, ServerAddress server, WebView web, long gen, SessionSync.State sync) {
            this.serverId = serverId;
            this.server = server;
            this.web = web;
            this.gen = gen;
            this.sync = sync;
        }
    }

    private final Context context;
    private final Store store;
    private final Settings settings;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final String script;
    private final Map<Long, PageState> states = new HashMap<>();
    private final Map<Long, SessionSync.State> syncStates = new HashMap<>();
    private final Map<Long, SessionNav.Tracker> navs = new HashMap<>();
    private final Map<Long, Long> generationCounters = new HashMap<>();
    private final Store.Listener storeListener;
    private final Settings.Listener settingsListener;
    private final Runnable pingTask;
    private boolean foreground;
    private long activeServerId;
    private boolean closed;

    PageBridge(Context context, Store store, Settings settings, Callback callback) {
        this.context = context.getApplicationContext() == null ? context : context.getApplicationContext();
        this.store = store;
        this.settings = settings;
        this.callback = callback == null ? new Callback() {} : callback;
        this.script = readScript(this.context);
        this.storeListener = new Store.Listener() {
            @Override
            public void onRows(long serverId, String rowsPage) {
                PageBridge.this.callback.onRows(serverId, rowsPage);
            }

            @Override
            public void onServers() {
                PageBridge.this.callback.onServers();
            }
        };
        this.settingsListener = key -> PageBridge.this.callback.onSettings(key);
        if (this.store != null) this.store.addListener(storeListener);
        if (this.settings != null) this.settings.addListener(settingsListener);
        this.pingTask = new Runnable() {
            @Override
            public void run() {
                if (closed) return;
                if (!foreground) return;
                for (PageState state : new ArrayList<>(states.values())) pingState(state);
                main.postDelayed(this, PING_INTERVAL_MS);
            }
        };
    }

    private static String readScript(Context context) {
        try (InputStream input = context.getResources().openRawResource(R.raw.dsh_bridge)) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > 1024 * 1024) throw new IllegalStateException("bridge script too large");
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException failed) {
            throw new IllegalStateException("bridge script unavailable", failed);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Host integration API

    /** Start streams and pings for the active server; other servers stop their streams. */
    void onActivityStarted(long activeServerId) {
        if (closed) return;
        this.foreground = true;
        this.activeServerId = activeServerId;
        for (PageState state : new ArrayList<>(states.values())) {
            if (state.serverId == activeServerId) {
                startSync(state);
                if (state.connected) pingState(state);
            } else {
                stopSync(state);
            }
        }
        main.removeCallbacks(pingTask);
        main.postDelayed(pingTask, PING_INTERVAL_MS);
    }

    /** Stop all streams, search streams and pings when the activity is no longer started. */
    void onActivityStopped() {
        foreground = false;
        activeServerId = 0;
        main.removeCallbacks(pingTask);
        for (PageState state : new ArrayList<>(states.values())) stopSync(state);
    }

    /** Change the active server without toggling the activity foreground state. */
    void setActiveServer(long serverId) {
        activeServerId = serverId;
        if (!foreground) return;
        for (PageState state : new ArrayList<>(states.values())) {
            if (state.serverId == serverId) startSync(state);
            else stopSync(state);
        }
    }

    long activeServerId() {
        return activeServerId;
    }

    boolean isForeground() {
        return foreground;
    }

    /** Called by the host's WebView progress callback; the page progress message uses it. */
    void noteProgress(long serverId, int percent) {
        PageState state = states.get(serverId);
        if (state != null) state.progressPercent = Math.max(0, Math.min(100, percent));
    }

    /** Open a session through the page's row click, expand-click or reload fallback. */
    boolean openSession(long serverId, String sessionId) {
        PageState state = states.get(serverId);
        SessionNav.Tracker tracker = navTracker(serverId);
        long now = System.currentTimeMillis();
        if (state == null || !state.connected || !tracker.open(sessionId, now)) {
            callback.onNavResult(serverId, sessionId == null ? "" : sessionId, false, SessionNav.METHOD_CLICK);
            return false;
        }
        long id = state.outId++;
        String message = BridgeProtocol.navOpen(serverId, state.gen, id, sessionId);
        if (!sendRaw(state, message)) {
            tracker.clear();
            callback.onNavResult(serverId, sessionId, false, SessionNav.METHOD_CLICK);
            return false;
        }
        scheduleNavTimeout(serverId, sessionId);
        return true;
    }

    /** Create a new session and open it through the same navigation path. */
    boolean newSession(long serverId, String workspaceId) {
        PageState state = states.get(serverId);
        SessionNav.Tracker tracker = navTracker(serverId);
        long now = System.currentTimeMillis();
        String workspace = workspaceId == null ? "" : workspaceId;
        if (state == null || !state.connected || !tracker.create(workspace, now)) {
            callback.onNavResult(serverId, "", false, SessionNav.METHOD_CLICK);
            return false;
        }
        long id = state.outId++;
        String message = BridgeProtocol.navNew(serverId, state.gen, id, workspace);
        if (!sendRaw(state, message)) {
            tracker.clear();
            callback.onNavResult(serverId, "", false, SessionNav.METHOD_CLICK);
            return false;
        }
        scheduleNavTimeout(serverId, "");
        return true;
    }

    private void scheduleNavTimeout(long serverId, String targetSessionId) {
        final long expectedServer = serverId;
        final String expectedTarget = targetSessionId;
        main.postDelayed(() -> {
            if (closed) return;
            SessionNav.Tracker tracker = navs.get(expectedServer);
            if (tracker == null || !tracker.hasPending()) return;
            String pending = tracker.pendingTargetSessionId();
            if (expectedTarget != null && !expectedTarget.isEmpty() && !expectedTarget.equals(pending)) return;
            boolean alreadyReported = tracker.resultSeen() && tracker.resultOk();
            if (alreadyReported) {
                tracker.clear();
                return;
            }
            String target = pending;
            tracker.clear();
            callback.onNavResult(expectedServer, target, false, SessionNav.METHOD_CLICK);
        }, SessionNav.RESULT_TIMEOUT_MS);
    }

    /** Server-side search: unary first, streamed fallback after HTTP 404. */
    boolean search(long serverId, String query) {
        PageState state = states.get(serverId);
        String text = query == null ? "" : query;
        if (text.length() > BridgeProtocol.MAX_SEARCH_QUERY) text = text.substring(0, BridgeProtocol.MAX_SEARCH_QUERY);
        if (state == null || !state.connected) {
            callback.onSearch(serverId, text, Collections.<BridgeProtocol.SearchItem>emptyList(), true);
            return false;
        }
        state.lastSearchQuery = text;
        state.searching = true;
        long id = state.outId++;
        String message = BridgeProtocol.search(serverId, state.gen, id, text);
        if (!sendRaw(state, message)) {
            state.searching = false;
            callback.onSearch(serverId, text, Collections.<BridgeProtocol.SearchItem>emptyList(), true);
            return false;
        }
        return true;
    }

    /** Send an allow-listed unary RPC to the page. */
    boolean rpc(long serverId, String endpoint, Map<String, Object> args, RpcCallback callback) {
        PageState state = states.get(serverId);
        if (state == null || !state.connected || !BridgeProtocol.allowedUnary(endpoint)) {
            if (callback != null) callback.onResult(false, null, "forbidden", 0);
            return false;
        }
        long id = state.outId++;
        String message;
        try {
            message = BridgeProtocol.rpc(serverId, state.gen, id, endpoint, args);
        } catch (IllegalArgumentException invalid) {
            if (callback != null) callback.onResult(false, null, "forbidden", 0);
            return false;
        }
        state.pendingRpc.put(id, new PendingRpc(callback));
        if (!sendRaw(state, message)) {
            state.pendingRpc.remove(id);
            if (callback != null) callback.onResult(false, null, "send-failed", 0);
            return false;
        }
        final long server = serverId;
        final long requestId = id;
        main.postDelayed(() -> {
            PendingRpc pending = removePendingRpc(server, requestId);
            if (pending != null && pending.callback != null) {
                pending.callback.onResult(false, null, "timeout", 0);
            }
        }, RPC_TIMEOUT_MS);
        return true;
    }

    private PendingRpc removePendingRpc(long serverId, long id) {
        PageState state = states.get(serverId);
        if (state == null) return null;
        return state.pendingRpc.remove(id);
    }

    /** Ask the page to insert dictation text into the DSH composer and confirm it grew. */
    boolean insertText(long serverId, String text, InsertCallback callback) {
        PageState state = states.get(serverId);
        if (state == null || !state.connected || text == null
                || text.length() > BridgeProtocol.MAX_COMPOSER_CHARS) {
            if (callback != null) callback.onResult(false, "execCommand");
            return false;
        }
        long id = state.outId++;
        String message;
        try {
            message = BridgeProtocol.composerInsert(serverId, state.gen, id, text);
        } catch (IllegalArgumentException invalid) {
            if (callback != null) callback.onResult(false, "execCommand");
            return false;
        }
        state.pendingInsert.put(id, new PendingInsert(callback));
        if (!sendRaw(state, message)) {
            state.pendingInsert.remove(id);
            if (callback != null) callback.onResult(false, "execCommand");
            return false;
        }
        main.postDelayed(() -> {
            PageState current = states.get(serverId);
            if (current == null) return;
            PendingInsert pending = current.pendingInsert.remove(id);
            if (pending != null && pending.callback != null) pending.callback.onResult(false, "paste");
        }, INSERT_TIMEOUT_MS);
        return true;
    }

    /** Ask the page to harvest the named boot batch URLs in <=512 KiB chunks. */
    boolean requestHarvest(long serverId, List<String> urls) {
        PageState state = states.get(serverId);
        if (state == null || !state.connected) return false;
        long id = state.outId++;
        String message = BridgeProtocol.assetHarvest(serverId, state.gen, id, urls);
        return sendRaw(state, message);
    }

    /** Ask the page to poll session/state for the hot ids. */
    boolean pollState(long serverId, List<String> ids) {
        PageState state = states.get(serverId);
        if (state == null || !state.connected) return false;
        long id = state.outId++;
        String message = BridgeProtocol.statePoll(serverId, state.gen, id, ids);
        return sendRaw(state, message);
    }

    /** Handle Blood's SYNC command: refresh forces a fresh stream start and session list. */
    void onSyncCommand(long serverId, String command) {
        PageState state = states.get(serverId);
        if (state == null) return;
        if ("stop".equals(command)) {
            stopSync(state);
            return;
        }
        if ("refresh".equals(command)) {
            if (state.syncRunning) stopSync(state);
            if (state.connected && state.ready) startSync(state, true);
            return;
        }
        if ("start".equals(command)) {
            if (state.connected && state.ready) startSync(state, false);
        }
    }

    /** Remove listeners and close every channel. */
    void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacks(pingTask);
        if (store != null) store.removeListener(storeListener);
        if (settings != null) settings.removeListener(settingsListener);
        for (PageState state : new ArrayList<>(states.values())) {
            closeState(state.serverId, true);
        }
        states.clear();
        syncStates.clear();
        navs.clear();
    }

    // ---------------------------------------------------------------------------------------------
    // PageHooks

    @Override
    public void onDocumentStart(WebView web, long serverId, ServerAddress server, String url) {
        if (closed || web == null || server == null || serverId <= 0) return;
        if (!BridgeProtocol.isServerUrl(server, url)) {
            closeState(serverId, false);
            return;
        }
        PageState previous = states.remove(serverId);
        if (previous != null) closePort(previous);
        long gen = nextGeneration(serverId);
        SessionSync.State sync = syncStates.get(serverId);
        if (sync == null) {
            sync = new SessionSync.State(serverId);
            syncStates.put(serverId, sync);
        }
        PageState state = new PageState(serverId, server, web, gen, sync);
        state.url = url;
        state.origin = BridgeProtocol.originOf(url);
        states.put(serverId, state);
        inject(web);
    }

    @Override
    public void onCommitted(WebView web, long serverId, ServerAddress server, String url) {
        if (closed || web == null || server == null || serverId <= 0) return;
        if (!BridgeProtocol.isServerUrl(server, url)) {
            closeState(serverId, false);
            return;
        }
        String origin = BridgeProtocol.originOf(url);
        if (origin == null) return;
        PageState state = states.get(serverId);
        if (state == null || state.web != web || state.origin == null || !state.origin.equals(origin)) {
            if (state != null) closePort(state);
            long gen = nextGeneration(serverId);
            SessionSync.State sync = syncStates.get(serverId);
            if (sync == null) {
                sync = new SessionSync.State(serverId);
                syncStates.put(serverId, sync);
            }
            state = new PageState(serverId, server, web, gen, sync);
            state.origin = origin;
            state.url = url;
            states.put(serverId, state);
        }
        state.server = server;
        state.url = url;
        inject(web);
        if (!state.handshakePosted || state.port == null) postHandshake(state);
    }

    @Override
    public void onFinished(WebView web, long serverId, ServerAddress server, String url) {
        if (closed || web == null || server == null || serverId <= 0) return;
        if (!BridgeProtocol.isServerUrl(server, url)) {
            closeState(serverId, false);
            return;
        }
        PageState state = states.get(serverId);
        if (state == null || state.web != web) {
            onCommitted(web, serverId, server, url);
            return;
        }
        state.url = url;
        inject(web);
        if (!state.handshakePosted || state.port == null) {
            postHandshake(state);
        } else if (!state.connected && state.handshakeAttempts < 2) {
            postHandshake(state);
        }
    }

    @Override
    public WebResourceResponse intercept(long serverId, ServerAddress server, WebResourceRequest request) {
        return null;
    }

    @Override
    public void onClosed(long serverId) {
        closeState(serverId, true);
        navs.remove(serverId);
        syncStates.remove(serverId);
    }

    // ---------------------------------------------------------------------------------------------
    // Channel, injection and dispatch

    private long nextGeneration(long serverId) {
        Long current = generationCounters.get(serverId);
        long next = current == null ? 1L : current + 1L;
        generationCounters.put(serverId, next);
        return next;
    }

    private SessionNav.Tracker navTracker(long serverId) {
        SessionNav.Tracker tracker = navs.get(serverId);
        if (tracker == null) {
            tracker = new SessionNav.Tracker(serverId);
            navs.put(serverId, tracker);
        }
        return tracker;
    }

    private void inject(WebView web) {
        try {
            web.evaluateJavascript(script, null);
        } catch (RuntimeException ignored) {
            // A destroyed WebView rejects script evaluation; the next callback retries.
        }
    }

    private void postHandshake(PageState state) {
        if (state.web == null || state.origin == null) return;
        closePort(state);
        try {
            WebMessagePort[] ports = state.web.createWebMessageChannel();
            if (ports == null || ports.length < 2) {
                state.handshakePosted = false;
                return;
            }
            final WebMessagePort local = ports[0];
            final WebMessagePort remote = ports[1];
            state.port = local;
            state.nonce = BridgeProtocol.newNonce();
            state.handshakePosted = true;
            state.handshakeAttempts++;
            state.connected = false;
            state.ready = false;
            state.syncRunning = false;
            state.pingOutstanding = false;
            state.missedPings = 0;
            local.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                @Override
                public void onMessage(WebMessagePort port, WebMessage message) {
                    main.post(() -> onPortMessage(state, local, message));
                }
            });
            state.web.postWebMessage(
                    new WebMessage(BridgeProtocol.handshake(state.nonce), new WebMessagePort[] {remote}),
                    Uri.parse(state.origin));
            sendHello(state);
        } catch (RuntimeException failed) {
            state.handshakePosted = false;
            closePort(state);
        }
    }

    private void sendHello(PageState state) {
        if (state.port == null) return;
        long id = state.outId++;
        sendRaw(state, BridgeProtocol.hello(state.serverId, state.gen, id, true, true));
    }

    private boolean sendRaw(PageState state, String json) {
        if (state == null || state.port == null) return false;
        try {
            state.port.postMessage(new WebMessage(json));
            return true;
        } catch (RuntimeException failed) {
            closePort(state);
            state.handshakePosted = false;
            state.connected = false;
            state.ready = false;
            state.syncRunning = false;
            return false;
        }
    }

    private void closePort(PageState state) {
        if (state.port == null) return;
        try {
            state.port.close();
        } catch (RuntimeException ignored) {
            // Port may already be closed by the renderer.
        }
        state.port = null;
        state.connected = false;
        state.ready = false;
    }

    private void onPortMessage(PageState state, WebMessagePort sourcePort, WebMessage message) {
        if (closed || state == null || message == null) return;
        PageState live = states.get(state.serverId);
        if (live != state || state.port != sourcePort) return;
        String text = message.getData();
        BridgeProtocol.Message parsed;
        try {
            parsed = BridgeProtocol.parsePageMessage(text, state.serverId, state.gen);
        } catch (BridgeProtocol.ProtocolException invalid) {
            return;
        }
        state.connected = true;
        try {
            switch (parsed.type) {
                case "ready":
                    onReady(state, BridgeProtocol.ready(parsed));
                    break;
                case "content":
                    if (Json.booleanValue(parsed.get("ready"), false)) {
                        state.contentReady = true;
                        callback.onContentReady(state.serverId);
                    }
                    break;
                case "sync.state":
                    onSyncState(state, BridgeProtocol.syncState(parsed));
                    break;
                case "workspaces":
                case "workspaces.delta":
                case "sessions":
                case "sessions.delta":
                case "status":
                case "state":
                    applyBatchMessage(state, parsed);
                    break;
                case "rpc.ok":
                    resolveRpc(state, parsed.id, true, parsed.get("value"), "", 0);
                    break;
                case "rpc.err":
                    resolveRpc(state, parsed.id, false, null, Json.string(parsed.get("code")) == null
                            ? "error" : Json.string(parsed.get("code")),
                            Json.intValue(parsed.get("status"), 0));
                    break;
                case "nav.result":
                    onNavResult(state, BridgeProtocol.navResult(parsed));
                    break;
                case "current":
                    onCurrent(state, Json.string(parsed.get("sessionId")));
                    break;
                case "search.results":
                    BridgeProtocol.SearchResults results = BridgeProtocol.searchResults(parsed);
                    callback.onSearch(state.serverId, state.lastSearchQuery, results.items, results.done);
                    if (results.done) state.searching = false;
                    break;
                case "insert.result":
                    BridgeProtocol.InsertResult inserted = BridgeProtocol.insertResult(parsed);
                    resolveInsert(state, parsed.id, inserted.ok, inserted.method);
                    break;
                case "asset.chunk":
                    callback.onHarvestChunk(state.serverId, BridgeProtocol.assetChunk(parsed));
                    break;
                case "pong":
                    state.pingOutstanding = false;
                    state.missedPings = 0;
                    state.lastPongAt = System.currentTimeMillis();
                    break;
                case "ui.opener":
                    callback.onLink(state.serverId, "opener", "", "");
                    callback.onOpener(state.serverId);
                    break;
                case "progress":
                    BridgeProtocol.Progress progress = BridgeProtocol.progress(parsed);
                    callback.onPageProgress(state.serverId, state.progressPercent,
                            progress.loadedBytes, 0);
                    break;
                case "log":
                    BridgeProtocol.Log log = BridgeProtocol.log(parsed);
                    onLog(state, log.code);
                    break;
                default:
                    break;
            }
        } catch (BridgeProtocol.ProtocolException invalid) {
            // Typed readers only fail when a validator did not run; drop the malformed message.
        }
    }

    private void onReady(PageState state, BridgeProtocol.Ready ready) {
        state.ready = true;
        state.connected = true;
        state.readyInfo = ready;
        state.sync.updateBoot(ready.dshVersion, ready.bootRev, System.currentTimeMillis());
        if (store != null) {
            store.updateServerPageInfo(state.serverId, ready.dshVersion, ready.bootRev, 0);
            final long serverId = state.serverId;
            store.requestHotIds(serverId, (id, ids) -> pollState(id, ids));
        }
        callback.onPageReady(state.serverId, ready);
        if (foreground && activeServerId == state.serverId) startSync(state);
        pingState(state);
    }

    private void onSyncState(PageState state, BridgeProtocol.SyncState syncState) {
        long now = System.currentTimeMillis();
        state.sync.setState(syncState.state, syncState.code, now);
        if (store != null) {
            state.sync.lastFetchAt = Math.max(state.sync.lastFetchAt, store.lastSyncAt(state.serverId));
            store.setSyncState(state.serverId, syncState.state, syncState.code);
        }
        String freshness = state.sync.freshness(now, TimeZone.getDefault());
        callback.onSync(state.serverId, syncState.state, freshness);
    }

    private void applyBatchMessage(PageState state, BridgeProtocol.Message message) {
        if (store == null) return;
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("t", message.type);
        raw.putAll(message.fields);
        SessionMerge.Batch batch = SessionMerge.parseMessage(state.serverId, raw);
        if (batch != null) store.apply(state.serverId, batch);
    }

    private void resolveRpc(PageState state, long id, boolean ok, Object value, String code, int status) {
        PendingRpc pending = state.pendingRpc.remove(id);
        if (pending != null && pending.callback != null) {
            pending.callback.onResult(ok, value, code, status);
        }
    }

    private void resolveInsert(PageState state, long id, boolean ok, String method) {
        PendingInsert pending = state.pendingInsert.remove(id);
        if (pending != null && pending.callback != null) pending.callback.onResult(ok, method);
    }

    private void onNavResult(PageState state, BridgeProtocol.NavResult result) {
        SessionNav.Tracker tracker = navTracker(state.serverId);
        boolean correlate = tracker.onResult(result.ok, result.method, System.currentTimeMillis());
        String sessionId = result.sessionId != null && SessionMerge.validId(result.sessionId)
                ? result.sessionId : tracker.pendingTargetSessionId();
        if (!correlate && !SessionMerge.validId(sessionId)) sessionId = "";
        callback.onNavResult(state.serverId, sessionId == null ? "" : sessionId, result.ok, result.method);
    }

    private void onCurrent(PageState state, String sessionId) {
        if (!SessionMerge.validId(sessionId)) return;
        SessionNav.Tracker tracker = navTracker(state.serverId);
        tracker.onCurrent(sessionId, System.currentTimeMillis());
        if (store != null) store.recordRecent(state.serverId, sessionId, System.currentTimeMillis());
        callback.onSessionShown(state.serverId, sessionId);
    }

    private void onLog(PageState state, String code) {
        if ("search.unary".equals(code) && store != null) store.setSearchMode(state.serverId, 0);
        else if ("search.stream".equals(code) && store != null) store.setSearchMode(state.serverId, 1);
        callback.onLog(state.serverId, code);
    }

    // ---------------------------------------------------------------------------------------------
    // Sync, ping and cleanup

    private void startSync(PageState state) {
        startSync(state, false);
    }

    private void startSync(PageState state, boolean forceFull) {
        if (closed || !foreground || state.serverId != activeServerId) return;
        if (!state.connected) {
            if (state.web != null && state.origin != null) {
                inject(state.web);
                postHandshake(state);
            }
            return;
        }
        if (state.port == null) return;
        if (state.syncRunning) return;
        long now = System.currentTimeMillis();
        boolean full = forceFull || store == null || store.shouldRequestSessionList(state.serverId, now);
        state.syncRunning = true;
        state.sync.setState(SessionSync.CONNECTING, 0, now);
        if (store != null) {
            state.sync.lastFetchAt = Math.max(state.sync.lastFetchAt, store.lastSyncAt(state.serverId));
            store.setSyncState(state.serverId, SessionSync.CONNECTING, 0);
        }
        long id = state.outId++;
        if (!sendRaw(state, BridgeProtocol.syncStart(state.serverId, state.gen, id, full))) {
            state.syncRunning = false;
            return;
        }
        callback.onSync(state.serverId, SessionSync.CONNECTING, "");
    }

    private void stopSync(PageState state) {
        if (!state.syncRunning) return;
        state.syncRunning = false;
        if (state.port != null) {
            long id = state.outId++;
            sendRaw(state, BridgeProtocol.syncStop(state.serverId, state.gen, id));
        }
    }

    private void pingState(PageState state) {
        if (!foreground || state == null || state.port == null || !state.connected) return;
        long now = System.currentTimeMillis();
        if (state.pingOutstanding) {
            state.missedPings++;
            if (state.missedPings >= 2) {
                closePort(state);
                state.handshakePosted = false;
                state.pingOutstanding = false;
                state.syncRunning = false;
                return;
            }
        }
        long id = state.outId++;
        if (sendRaw(state, BridgeProtocol.ping(state.serverId, state.gen, id))) {
            state.pingOutstanding = true;
            state.lastPingAt = now;
        }
    }

    private void closeState(long serverId, boolean failPending) {
        PageState state = states.remove(serverId);
        if (state == null) return;
        closePort(state);
        if (failPending) {
            for (PendingRpc pending : state.pendingRpc.values()) {
                if (pending.callback != null) pending.callback.onResult(false, null, "closed", 0);
            }
            state.pendingRpc.clear();
            for (PendingInsert pending : state.pendingInsert.values()) {
                if (pending.callback != null) pending.callback.onResult(false, "paste");
            }
            state.pendingInsert.clear();
        }
    }
}
