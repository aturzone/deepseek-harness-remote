package ir.aturzone.dshremote;

import java.net.URI;
import java.net.URISyntaxException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure page-bridge protocol rules: nonce handshake, envelope and field validation, allow-lists,
 * size caps and Java-to-page message builders. It uses only java.* so it runs on a host JVM.
 *
 * <p>Envelopes are {@code {"v":1,"sid":<server>,"gen":<load>,"id":<n>,"t":"<type>",...}}.
 * Incoming messages are untrusted: values over the message cap, wrong server or page generation,
 * unknown types, forbidden endpoints (including {@code $events}), invalid ids, oversized titles
 * and counts above 5,000 are rejected with a {@link ProtocolException} whose reason is a code.
 * Exceptions never include page text.
 */
final class BridgeProtocol {
    private BridgeProtocol() {}

    static final int VERSION = 1;
    static final int MAX_MESSAGE_BYTES = 1024 * 1024;
    static final int MAX_ID_LENGTH = 128;
    static final int MAX_TITLE = 512;
    static final int MAX_SNIPPET = 2048;
    static final int MAX_SESSIONS = 5000;
    static final int MAX_WORKSPACES = 1000;
    static final int MAX_URL = 2048;
    static final int MAX_BOOT_BATCHES = 256;
    static final int MAX_HARVEST_BYTES = 512 * 1024;
    static final int MAX_SEARCH_ITEMS = 200;
    static final int MAX_HOT_IDS = 8;
    static final int MAX_PENDING_INPUT = 3;
    static final int MAX_ASSET_URLS = 256;
    static final int MAX_COMPOSER_CHARS = 256 * 1024;
    static final int MAX_SEARCH_QUERY = 512;
    static final int NONCE_HEX = 32;

    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_.:-]{1,128}$");
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9_./:-]{1,128}$");
    private static final Pattern SHORT_CODE = Pattern.compile("^[A-Za-z0-9_.:-]{1,64}$");

    static final Set<String> UNARY_ENDPOINTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "session/list", "session/state", "session/create", "session/search", "session/rename",
            "session/cancel", "workspace/pinSession", "workspace/unpinSession", "workspace/archiveSession",
            "workspace/unarchiveSession", "sessionStatus/mark")));
    static final Set<String> STREAM_ENDPOINTS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "workspace/follow", "sessionStatus/follow", "session/control", "session/searchStream")));

    static final Set<String> PAGE_TYPES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "ready", "content", "sync.state", "workspaces", "workspaces.delta", "sessions", "sessions.delta",
            "status", "state", "rpc.ok", "rpc.err", "nav.result", "current", "search.results",
            "insert.result", "asset.chunk", "pong", "ui.opener", "progress", "log")));

    static final Set<String> JAVA_TYPES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "hello", "sync.start", "sync.stop", "state.poll", "rpc", "nav.open", "nav.new", "search",
            "composer.insert", "asset.harvest", "ping")));

    static final Set<String> SYNC_STATES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "connecting", "live", "offline", "unauthorized", "error")));

    static final Set<String> NAV_METHODS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "click", "expand-click", "reload")));

    static final Set<String> INSERT_METHODS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "execCommand", "beforeinput", "paste")));

    static final Set<String> PENDING_TOKENS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "approval", "question", "other")));

    /** A validation failure carrying a short reason code, never page content. */
    static final class ProtocolException extends Exception {
        final String reason;

        ProtocolException(String reason) {
            super(reason);
            this.reason = reason;
        }
    }

    /** A validated page envelope with its non-envelope fields. */
    static final class Message {
        final int v;
        final long sid;
        final long gen;
        final long id;
        final String type;
        final Map<String, Object> fields;

        Message(int v, long sid, long gen, long id, String type, Map<String, Object> fields) {
            this.v = v;
            this.sid = sid;
            this.gen = gen;
            this.id = id;
            this.type = type;
            this.fields = Collections.unmodifiableMap(fields);
        }

        Object get(String key) {
            return fields.get(key);
        }
    }

    static final class Ready {
        final boolean signedIn;
        final String dshVersion;
        final String bootRev;
        final List<String> bootBatches;

        Ready(boolean signedIn, String dshVersion, String bootRev, List<String> bootBatches) {
            this.signedIn = signedIn;
            this.dshVersion = dshVersion;
            this.bootRev = bootRev;
            this.bootBatches = Collections.unmodifiableList(new ArrayList<>(bootBatches));
        }
    }

    static final class SyncState {
        final String state;
        final long code;

        SyncState(String state, long code) {
            this.state = state;
            this.code = code;
        }
    }

    static final class AssetChunk {
        final String url;
        final int seq;
        final boolean last;
        final int length;
        final String text;

        AssetChunk(String url, int seq, boolean last, int length, String text) {
            this.url = url;
            this.seq = seq;
            this.last = last;
            this.length = length;
            this.text = text;
        }
    }

    static final class NavResult {
        final boolean ok;
        final String method;
        final String sessionId;

        NavResult(boolean ok, String method, String sessionId) {
            this.ok = ok;
            this.method = method;
            this.sessionId = sessionId;
        }
    }

    static final class InsertResult {
        final boolean ok;
        final String method;

        InsertResult(boolean ok, String method) {
            this.ok = ok;
            this.method = method;
        }
    }

    static final class SearchItem {
        final String sessionId;
        final String title;
        final String snippet;

        SearchItem(String sessionId, String title, String snippet) {
            this.sessionId = sessionId;
            this.title = title;
            this.snippet = snippet;
        }
    }

    static final class SearchResults {
        final List<SearchItem> items;
        final boolean done;

        SearchResults(List<SearchItem> items, boolean done) {
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
            this.done = done;
        }
    }

    static final class Progress {
        final long loadedBytes;
        final long resources;

        Progress(long loadedBytes, long resources) {
            this.loadedBytes = loadedBytes;
            this.resources = resources;
        }
    }

    static final class Log {
        final String code;

        Log(String code) {
            this.code = code;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Handshake and origins

    static String newNonce() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        StringBuilder out = new StringBuilder(32);
        for (byte value : bytes) {
            out.append(Character.forDigit((value >>> 4) & 0xF, 16));
            out.append(Character.forDigit(value & 0xF, 16));
        }
        return out.toString();
    }

    static boolean isNonce(String nonce) {
        return nonce != null && nonce.length() == NONCE_HEX && nonce.matches("^[0-9a-f]{32}$");
    }

    /** The message posted with the channel port: {@code dshr:<32 hex>}. */
    static String handshake(String nonce) {
        if (!isNonce(nonce)) throw new IllegalArgumentException("invalid nonce");
        return "dshr:" + nonce;
    }

    /** Extract the nonce from a handshake string, or null when it is not one. */
    static String parseHandshake(String data) {
        if (data == null || !data.startsWith("dshr:")) return null;
        String nonce = data.substring(5);
        return isNonce(nonce) ? nonce : null;
    }

    static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    static boolean allowedUnary(String endpoint) {
        return endpoint != null && UNARY_ENDPOINTS.contains(endpoint);
    }

    static boolean allowedStream(String endpoint) {
        return endpoint != null && STREAM_ENDPOINTS.contains(endpoint);
    }

    /** Whether a URL belongs to the server origin; query and path are ignored, login hosts fail. */
    static boolean isServerUrl(ServerAddress server, String url) {
        if (server == null || url == null) return false;
        try {
            URI uri = new URI(url);
            if (uri.getRawUserInfo() != null) return false;
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) return false;
            String lower = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(lower) && !"https".equals(lower)) return false;
            return server.isServerOrigin(lower, host, uri.getPort());
        } catch (URISyntaxException invalid) {
            return false;
        }
    }

    /** Origin string for postWebMessage targetOrigin, or null when the URL is not http(s). */
    static String originOf(String url) {
        if (url == null) return null;
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) return null;
            String lower = scheme.toLowerCase(Locale.ROOT);
            if (!"http".equals(lower) && !"https".equals(lower)) return null;
            if (uri.getRawUserInfo() != null) return null;
            if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
            int port = uri.getPort();
            boolean defaultPort = ("http".equals(lower) && port == 80) || ("https".equals(lower) && port == 443);
            return lower + "://" + host + (port == -1 || defaultPort ? "" : ":" + port);
        } catch (URISyntaxException invalid) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Incoming validation

    static Message parsePageMessage(String text, long expectedSid, long expectedGen) throws ProtocolException {
        return parsePageMessage(text, expectedSid, expectedGen, MAX_MESSAGE_BYTES);
    }

    static Message parsePageMessage(String text, long expectedSid, long expectedGen, int maxBytes)
            throws ProtocolException {
        if (text == null) throw new ProtocolException("EMPTY");
        if (maxBytes <= 0 || Json.utf8Length(text) > maxBytes) throw new ProtocolException("TOO_LARGE");
        Object parsed;
        try {
            parsed = Json.parse(text, 32, maxBytes);
        } catch (Json.ParseException invalid) {
            throw new ProtocolException("BAD_JSON");
        }
        if (!(parsed instanceof Map)) throw new ProtocolException("NOT_OBJECT");
        Map<?, ?> root = (Map<?, ?>) parsed;
        Object v = root.get("v");
        if (!(v instanceof Number) || Json.longValue(v, -1) != VERSION) throw new ProtocolException("BAD_VERSION");
        Object sid = root.get("sid");
        if (!(sid instanceof Number)) throw new ProtocolException("BAD_SERVER");
        long sidValue = Json.longValue(sid, -1);
        if (sidValue <= 0 || sidValue != expectedSid) throw new ProtocolException("SID_MISMATCH");
        Object gen = root.get("gen");
        if (!(gen instanceof Number)) throw new ProtocolException("BAD_GEN");
        long genValue = Json.longValue(gen, -1);
        if (genValue < 0 || genValue != expectedGen) throw new ProtocolException("GEN_MISMATCH");
        Object id = root.get("id");
        if (!(id instanceof Number)) throw new ProtocolException("BAD_ID");
        long idValue = Json.longValue(id, -1);
        if (idValue < 0) throw new ProtocolException("BAD_ID");
        String type = Json.string(root.get("t"));
        if (type == null) throw new ProtocolException("BAD_TYPE");
        if (!PAGE_TYPES.contains(type)) throw new ProtocolException("UNKNOWN_TYPE");
        Map<String, Object> fields = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : root.entrySet()) {
            if (!(entry.getKey() instanceof String)) throw new ProtocolException("BAD_KEY");
            String key = (String) entry.getKey();
            if ("v".equals(key) || "sid".equals(key) || "gen".equals(key) || "id".equals(key)
                    || "t".equals(key)) {
                continue;
            }
            fields.put(key, entry.getValue());
        }
        Message message = new Message(VERSION, sidValue, genValue, idValue, type, fields);
        validatePageFields(message);
        return message;
    }

    private static void validatePageFields(Message message) throws ProtocolException {
        Map<String, Object> f = message.fields;
        switch (message.type) {
            case "ready":
                requireBoolean(f.get("signedIn"), "signedIn");
                optionalString(f.get("dshVersion"), 64, "dshVersion");
                optionalString(f.get("bootRev"), 128, "bootRev");
                if (f.containsKey("bootBatches")) {
                    List<?> batches = requireList(f.get("bootBatches"), MAX_BOOT_BATCHES, "bootBatches");
                    for (Object item : batches) {
                        String url = requireString(item, MAX_URL, "bootBatch");
                        if (url.isEmpty()) throw new ProtocolException("BAD_FIELD");
                    }
                }
                return;
            case "content":
                requireBoolean(f.get("ready"), "ready");
                return;
            case "sync.state":
                String state = requireString(f.get("state"), 16, "state");
                if (!SYNC_STATES.contains(state)) throw new ProtocolException("BAD_FIELD");
                requireNonNegativeLong(f.get("code"), "code");
                return;
            case "workspaces":
                validateWorkspaces(f);
                return;
            case "workspaces.delta":
                validateWorkspacesDelta(f);
                return;
            case "sessions":
                String mode = requireString(f.get("mode"), 8, "mode");
                if (!"full".equals(mode) && !"part".equals(mode) && !"last".equals(mode)) {
                    throw new ProtocolException("BAD_FIELD");
                }
                validateSessionItems(f.get("items"));
                return;
            case "sessions.delta":
                validateSessionItems(f.get("items"));
                validateIdList(f.get("removed"), MAX_SESSIONS, true, "removed");
                return;
            case "status":
                String statusMode = requireString(f.get("mode"), 16, "mode");
                if (!"baseline".equals(statusMode) && !"changed".equals(statusMode)) {
                    throw new ProtocolException("BAD_FIELD");
                }
                if (f.containsKey("items")) validateStatusItems(f.get("items"));
                else if (f.containsKey("state")) validateStatusItem(f.get("state"));
                else throw new ProtocolException("MISSING_FIELD");
                return;
            case "state":
                validateSessionIdField(f.containsKey("sessionId") ? f.get("sessionId") : f.get("id"));
                requireBoolean(f.get("running"), "running");
                List<?> pending = requireList(f.get("pendingInput"), MAX_PENDING_INPUT, "pendingInput");
                for (Object item : pending) {
                    String token = requireString(item, 16, "pendingInput");
                    if (!PENDING_TOKENS.contains(token)) throw new ProtocolException("BAD_FIELD");
                }
                return;
            case "rpc.ok":
                return;
            case "rpc.err":
                String code = requireString(f.get("code"), 128, "code");
                if (!CODE.matcher(code).matches()) throw new ProtocolException("BAD_FIELD");
                requireNonNegativeLong(f.get("status"), "status");
                return;
            case "nav.result":
                requireBoolean(f.get("ok"), "ok");
                String method = requireString(f.get("method"), 16, "method");
                if (!NAV_METHODS.contains(method)) throw new ProtocolException("BAD_FIELD");
                if (f.containsKey("sessionId") && f.get("sessionId") != null) {
                    validateSessionIdField(f.get("sessionId"));
                }
                return;
            case "current":
                validateSessionIdField(f.get("sessionId"));
                return;
            case "search.results":
                requireBoolean(f.get("done"), "done");
                List<?> items = requireList(f.get("items"), MAX_SEARCH_ITEMS, "items");
                for (Object item : items) {
                    if (!(item instanceof Map)) throw new ProtocolException("BAD_FIELD");
                    Map<?, ?> map = (Map<?, ?>) item;
                    validateSessionIdField(map.get("sessionId"));
                    optionalString(map.get("title"), MAX_TITLE, "title");
                    optionalString(map.get("snippet"), MAX_SNIPPET, "snippet");
                }
                return;
            case "insert.result":
                requireBoolean(f.get("ok"), "ok");
                String insertMethod = requireString(f.get("method"), 16, "method");
                if (!INSERT_METHODS.contains(insertMethod)) throw new ProtocolException("BAD_FIELD");
                return;
            case "asset.chunk":
                validateAssetChunk(f);
                return;
            case "pong":
            case "ui.opener":
                return;
            case "progress":
                requireNonNegativeLong(f.get("loadedBytes"), "loadedBytes");
                requireNonNegativeLong(f.get("resources"), "resources");
                return;
            case "log":
                String logCode = requireString(f.get("code"), 64, "code");
                if (!SHORT_CODE.matcher(logCode).matches()) throw new ProtocolException("BAD_FIELD");
                return;
            default:
                throw new ProtocolException("UNKNOWN_TYPE");
        }
    }

    private static void validateWorkspaces(Map<String, Object> fields) throws ProtocolException {
        String mode = requireString(fields.get("mode"), 16, "mode");
        if (!"baseline".equals(mode) && !"replace".equals(mode)) throw new ProtocolException("BAD_FIELD");
        List<?> items = requireList(fields.get("items"), MAX_WORKSPACES, "items");
        for (Object item : items) validateWorkspaceItem(item);
        if (fields.containsKey("pinned")) validateIdList(fields.get("pinned"), MAX_SESSIONS, true, "pinned");
        if (fields.containsKey("pinnedSessionIds")) {
            validateIdList(fields.get("pinnedSessionIds"), MAX_SESSIONS, true, "pinnedSessionIds");
        }
        if (fields.containsKey("archived")) validateIdList(fields.get("archived"), MAX_SESSIONS, true, "archived");
        if (fields.containsKey("archivedSessionIds")) {
            validateIdList(fields.get("archivedSessionIds"), MAX_SESSIONS, true, "archivedSessionIds");
        }
    }

    private static void validateWorkspacesDelta(Map<String, Object> fields) throws ProtocolException {
        String op = requireString(fields.get("op"), 16, "op");
        switch (op) {
            case "upsert":
                if (fields.get("item") instanceof Map) validateWorkspaceItem(fields.get("item"));
                else if (fields.get("workspace") instanceof Map) validateWorkspaceItem(fields.get("workspace"));
                else validateWorkspaceItem(fields);
                return;
            case "remove":
                Object id = fields.containsKey("id") ? fields.get("id") : fields.get("workspaceId");
                validateId(id);
                return;
            case "order":
                Object ids = fields.containsKey("ids") ? fields.get("ids") : fields.get("workspaceIds");
                validateIdList(ids, MAX_WORKSPACES, true, "workspaceIds");
                return;
            case "archived":
                Object archived = fields.containsKey("ids") ? fields.get("ids")
                        : fields.containsKey("archived") ? fields.get("archived") : fields.get("archivedSessionIds");
                validateIdList(archived, MAX_SESSIONS, true, "archivedSessionIds");
                return;
            case "pinned":
                Object pinned = fields.containsKey("ids") ? fields.get("ids")
                        : fields.containsKey("pinned") ? fields.get("pinned") : fields.get("pinnedSessionIds");
                validateIdList(pinned, MAX_SESSIONS, true, "pinnedSessionIds");
                return;
            default:
                throw new ProtocolException("BAD_FIELD");
        }
    }

    private static void validateWorkspaceItem(Object value) throws ProtocolException {
        if (!(value instanceof Map)) throw new ProtocolException("BAD_FIELD");
        Map<?, ?> map = (Map<?, ?>) value;
        String id = Json.string(map.get("id"));
        if (id == null) id = Json.string(map.get("workspaceId"));
        validateId(id);
        if (map.containsKey("title")) optionalString(map.get("title"), MAX_TITLE, "title");
        if (map.containsKey("path")) optionalString(map.get("path"), 2048, "path");
        if (map.containsKey("updatedAt")) optionalString(map.get("updatedAt"), 64, "updatedAt");
        if (map.containsKey("sessionIds")) validateIdList(map.get("sessionIds"), MAX_SESSIONS, true, "sessionIds");
    }

    private static void validateSessionItems(Object value) throws ProtocolException {
        List<?> items = requireList(value, MAX_SESSIONS, "items");
        for (Object item : items) {
            if (!(item instanceof Map)) throw new ProtocolException("BAD_FIELD");
            Map<?, ?> map = (Map<?, ?>) item;
            String id = Json.string(map.get("id"));
            if (id == null) id = Json.string(map.get("sessionId"));
            validateId(id);
            if (map.containsKey("title")) optionalString(map.get("title"), MAX_TITLE, "title");
            if (map.containsKey("titleAsOf")) requireNonNegativeLong(map.get("titleAsOf"), "titleAsOf");
            if (map.containsKey("cwd")) optionalString(map.get("cwd"), 2048, "cwd");
            if (map.containsKey("updatedAt")) requireNonNegativeLong(map.get("updatedAt"), "updatedAt");
            if (map.containsKey("running")) requireBoolean(map.get("running"), "running");
            if (map.containsKey("blank")) requireBoolean(map.get("blank"), "blank");
            if (map.containsKey("parentId") && map.get("parentId") != null) {
                validateId(map.get("parentId"));
            }
            if (map.containsKey("origin") && map.get("origin") != null) {
                optionalString(map.get("origin"), 64, "origin");
            }
        }
    }

    private static void validateStatusItems(Object value) throws ProtocolException {
        List<?> items = requireList(value, MAX_SESSIONS, "items");
        for (Object item : items) validateStatusItem(item);
    }

    private static void validateStatusItem(Object value) throws ProtocolException {
        if (!(value instanceof Map)) throw new ProtocolException("BAD_FIELD");
        Map<?, ?> map = (Map<?, ?>) value;
        String id = Json.string(map.get("id"));
        if (id == null) id = Json.string(map.get("sessionId"));
        validateId(id);
        requireNonNegativeLong(map.get("completedTurn"), "completedTurn");
        requireNonNegativeLong(map.get("readTurn"), "readTurn");
        requireBoolean(map.get("failed"), "failed");
        requireBoolean(map.get("manualUnread"), "manualUnread");
    }

    private static void validateAssetChunk(Map<String, Object> fields) throws ProtocolException {
        String url = requireString(fields.get("url"), MAX_URL, "url");
        if (url.isEmpty() || url.indexOf('\n') >= 0 || url.indexOf('\r') >= 0) {
            throw new ProtocolException("BAD_FIELD");
        }
        long seq = requireNonNegativeLong(fields.get("seq"), "seq");
        if (seq > 1_000_000) throw new ProtocolException("BAD_FIELD");
        requireBoolean(fields.get("last"), "last");
        long length = requireNonNegativeLong(fields.get("length"), "length");
        if (length > MAX_HARVEST_BYTES) throw new ProtocolException("BAD_FIELD");
        Object raw = fields.get("text");
        if (!(raw instanceof String)) throw new ProtocolException("BAD_FIELD");
        String text = (String) raw;
        int bytes = Json.utf8Length(text);
        if (bytes > MAX_HARVEST_BYTES || bytes != length) throw new ProtocolException("BAD_FIELD");
    }

    private static void validateIdList(Object value, int max, boolean allowEmpty, String field)
            throws ProtocolException {
        if (value == null) {
            if (allowEmpty) return;
            throw new ProtocolException("BAD_FIELD");
        }
        if (!(value instanceof List)) throw new ProtocolException("BAD_FIELD");
        List<?> list = (List<?>) value;
        if (list.size() > max) throw new ProtocolException("TOO_MANY");
        if (!allowEmpty && list.isEmpty()) throw new ProtocolException("BAD_FIELD");
        for (Object item : list) validateId(item);
    }

    private static void validateId(Object value) throws ProtocolException {
        String id = Json.string(value);
        if (!validId(id)) throw new ProtocolException("BAD_ID");
    }

    private static void validateSessionIdField(Object value) throws ProtocolException {
        validateId(value);
    }

    private static List<?> requireList(Object value, int max, String field) throws ProtocolException {
        if (!(value instanceof List)) throw new ProtocolException("BAD_FIELD");
        List<?> list = (List<?>) value;
        if (list.size() > max) throw new ProtocolException("TOO_MANY");
        return list;
    }

    private static String requireString(Object value, int max, String field) throws ProtocolException {
        if (!(value instanceof String)) throw new ProtocolException("BAD_FIELD");
        String text = (String) value;
        if (text.length() > max) throw new ProtocolException("BAD_FIELD");
        return text;
    }

    private static void optionalString(Object value, int max, String field) throws ProtocolException {
        if (value == null) return;
        if (!(value instanceof String)) throw new ProtocolException("BAD_FIELD");
        if (((String) value).length() > max) throw new ProtocolException("BAD_FIELD");
    }

    private static void requireBoolean(Object value, String field) throws ProtocolException {
        if (!(value instanceof Boolean)) throw new ProtocolException("BAD_FIELD");
    }

    private static long requireNonNegativeLong(Object value, String field) throws ProtocolException {
        if (!(value instanceof Number)) throw new ProtocolException("BAD_FIELD");
        Object number = value;
        if (number instanceof Double) {
            double d = (Double) number;
            if (!Double.isFinite(d) || d != Math.rint(d)) throw new ProtocolException("BAD_FIELD");
        }
        long parsed = Json.longValue(number, Long.MIN_VALUE);
        if (parsed == Long.MIN_VALUE) throw new ProtocolException("BAD_FIELD");
        if (parsed < 0) throw new ProtocolException("BAD_FIELD");
        return parsed;
    }

    // ---------------------------------------------------------------------------------------------
    // Typed readers

    static Ready ready(Message message) throws ProtocolException {
        if (!"ready".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        boolean signedIn = Json.booleanValue(message.get("signedIn"), false);
        String version = Json.string(message.get("dshVersion"));
        String rev = Json.string(message.get("bootRev"));
        List<String> batches = new ArrayList<>();
        List<?> raw = Json.list(message.get("bootBatches"));
        if (raw != null) {
            for (Object item : raw) batches.add((String) item);
        }
        return new Ready(signedIn, version == null ? "" : version, rev == null ? "" : rev, batches);
    }

    static SyncState syncState(Message message) throws ProtocolException {
        if (!"sync.state".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        return new SyncState(Json.string(message.get("state")), Json.longValue(message.get("code"), 0));
    }

    static AssetChunk assetChunk(Message message) throws ProtocolException {
        if (!"asset.chunk".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        return new AssetChunk(Json.string(message.get("url")), Json.intValue(message.get("seq"), 0),
                Json.booleanValue(message.get("last"), false), Json.intValue(message.get("length"), 0),
                Json.string(message.get("text")));
    }

    static NavResult navResult(Message message) throws ProtocolException {
        if (!"nav.result".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        return new NavResult(Json.booleanValue(message.get("ok"), false), Json.string(message.get("method")),
                Json.string(message.get("sessionId")));
    }

    static InsertResult insertResult(Message message) throws ProtocolException {
        if (!"insert.result".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        return new InsertResult(Json.booleanValue(message.get("ok"), false),
                Json.string(message.get("method")));
    }

    static SearchResults searchResults(Message message) throws ProtocolException {
        if (!"search.results".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        List<SearchItem> items = new ArrayList<>();
        List<?> raw = Json.list(message.get("items"));
        if (raw != null) {
            for (Object value : raw) {
                if (!(value instanceof Map)) continue;
                Map<?, ?> map = (Map<?, ?>) value;
                String id = Json.string(map.get("sessionId"));
                String title = Json.string(map.get("title"));
                String snippet = Json.string(map.get("snippet"));
                items.add(new SearchItem(id == null ? "" : id, title == null ? "" : title,
                        snippet == null ? "" : snippet));
            }
        }
        return new SearchResults(items, Json.booleanValue(message.get("done"), false));
    }

    static Progress progress(Message message) throws ProtocolException {
        if (!"progress".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        return new Progress(Json.longValue(message.get("loadedBytes"), 0),
                Json.longValue(message.get("resources"), 0));
    }

    static Log log(Message message) throws ProtocolException {
        if (!"log".equals(message.type)) throw new ProtocolException("BAD_TYPE");
        return new Log(Json.string(message.get("code")));
    }

    // ---------------------------------------------------------------------------------------------
    // Java-to-page builders

    static String build(long sid, long gen, long id, String type, Map<String, Object> fields) {
        if (!JAVA_TYPES.contains(type)) throw new IllegalArgumentException("unknown bridge type");
        if (sid <= 0 || gen < 0 || id < 0) throw new IllegalArgumentException("bad envelope");
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("v", VERSION);
        envelope.put("sid", sid);
        envelope.put("gen", gen);
        envelope.put("id", id);
        envelope.put("t", type);
        if (fields != null) {
            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                String key = entry.getKey();
                if ("v".equals(key) || "sid".equals(key) || "gen".equals(key) || "id".equals(key)
                        || "t".equals(key)) {
                    throw new IllegalArgumentException("reserved envelope field");
                }
                envelope.put(key, entry.getValue());
            }
        }
        return Json.write(envelope);
    }

    static String hello(long sid, long gen, long id, boolean streams, boolean tapFetch) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("streams", streams);
        fields.put("tapFetch", tapFetch);
        return build(sid, gen, id, "hello", fields);
    }

    static String syncStart(long sid, long gen, long id, boolean full) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("full", full);
        return build(sid, gen, id, "sync.start", fields);
    }

    static String syncStop(long sid, long gen, long id) {
        return build(sid, gen, id, "sync.stop", Collections.<String, Object>emptyMap());
    }

    static String statePoll(long sid, long gen, long id, List<String> sessionIds) {
        List<String> ids = new ArrayList<>();
        if (sessionIds != null) {
            for (String sessionId : sessionIds) {
                if (!validId(sessionId) || ids.contains(sessionId)) continue;
                ids.add(sessionId);
                if (ids.size() >= MAX_HOT_IDS) break;
            }
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("ids", ids);
        return build(sid, gen, id, "state.poll", fields);
    }

    static String rpc(long sid, long gen, long id, String endpoint, Map<String, Object> args) {
        if (!allowedUnary(endpoint)) throw new IllegalArgumentException("forbidden endpoint");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("endpoint", endpoint);
        fields.put("args", args == null ? Collections.<String, Object>emptyMap() : args);
        return build(sid, gen, id, "rpc", fields);
    }

    static String navOpen(long sid, long gen, long id, String sessionId) {
        if (!validId(sessionId)) throw new IllegalArgumentException("bad session id");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("sessionId", sessionId);
        return build(sid, gen, id, "nav.open", fields);
    }

    static String navNew(long sid, long gen, long id, String workspaceId) {
        if (workspaceId != null && !workspaceId.isEmpty() && !validId(workspaceId)) {
            throw new IllegalArgumentException("bad workspace id");
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("workspaceId", workspaceId == null ? "" : workspaceId);
        return build(sid, gen, id, "nav.new", fields);
    }

    static String search(long sid, long gen, long id, String query) {
        if (query == null || query.length() > MAX_SEARCH_QUERY) {
            throw new IllegalArgumentException("bad search query");
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("query", query);
        return build(sid, gen, id, "search", fields);
    }

    static String composerInsert(long sid, long gen, long id, String text) {
        if (text == null || text.length() > MAX_COMPOSER_CHARS) {
            throw new IllegalArgumentException("bad insertion text");
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", text);
        return build(sid, gen, id, "composer.insert", fields);
    }

    static String assetHarvest(long sid, long gen, long id, List<String> urls) {
        List<String> clean = new ArrayList<>();
        if (urls != null) {
            for (String url : urls) {
                if (url == null || url.isEmpty() || url.length() > MAX_URL) continue;
                boolean control = false;
                for (int i = 0; i < url.length(); i++) {
                    char c = url.charAt(i);
                    if (c < 0x20 || c == 0x7f) {
                        control = true;
                        break;
                    }
                }
                if (control) continue;
                if (!clean.contains(url)) clean.add(url);
                if (clean.size() >= MAX_ASSET_URLS) break;
            }
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("urls", clean);
        return build(sid, gen, id, "asset.harvest", fields);
    }

    static String ping(long sid, long gen, long id) {
        return build(sid, gen, id, "ping", Collections.<String, Object>emptyMap());
    }
}
