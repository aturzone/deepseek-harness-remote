package ir.aturzone.dshremote;

import android.content.Context;
import android.util.AtomicFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Builds and atomically writes {@code filesDir/widget.json} (schema 1) for the three home-screen
 * widgets. The pure builder and parser use only java.* and Json; Android classes appear only in
 * the AtomicFile read/write helpers. The file holds at most four servers and eight recent rows per
 * server and never contains an address path, cookie, token or other secret.
 */
final class WidgetSnapshot {
    private WidgetSnapshot() {}

    static final String FILE_NAME = "widget.json";
    static final int SCHEMA = 1;
    static final int MAX_SERVERS = 4;
    static final int MAX_RECENT = 8;
    static final int MAX_BYTES = 256 * 1024;
    static final long REBUILD_DEBOUNCE_MS = 2000L;
    static final long UPDATE_MIN_INTERVAL_MS = 30_000L;

    private static final int MAX_TITLE = 512;
    private static final int MAX_NAME = 128;
    private static final int MAX_HOST = 256;
    private static final int MAX_WORKSPACE = 256;

    static final class SessionData {
        String id = "";
        String workspaceId = "";
        String workspaceTitle = "";
        String title = "";
        long updatedAt;
        boolean running;
        boolean blank;
        String pendingInput = "";
        long completedTurn;
        long readTurn;
        boolean manualUnread;
        boolean failed;
        boolean pinned;
        boolean archived;
        String origin = "";
        String stateOverride = "";

        /** The rule of the native Home page: archived rows, sub-agents and hidden blank rows are left out. */
        boolean shown() {
            if (archived || "subagent".equals(origin)) return false;
            if (running || needsInput()) return true;
            boolean unknown = updatedAt <= 0 && (title == null || title.isEmpty());
            return !blank && !unknown;
        }

        boolean needsInput() {
            return pendingInput != null && !pendingInput.isEmpty();
        }

        boolean unread() {
            return manualUnread || completedTurn > readTurn;
        }

        String stateName() {
            if ("input".equals(stateOverride) || "running".equals(stateOverride)
                    || "unread".equals(stateOverride) || "failed".equals(stateOverride)
                    || "idle".equals(stateOverride)) {
                return stateOverride;
            }
            if (needsInput()) return "input";
            if (running) return "running";
            if (failed) return "failed";
            if (unread()) return "unread";
            return "idle";
        }
    }

    /**
     * Counts the sessions of one server the way the native Home does: every session is in one group. Rows come
     * newest first.
     */
    static final class Tally {
        int input;
        int running;
        int failed;
        int done;
        int idle;
        String firstInput = "";
        final List<SessionData> recent = new ArrayList<>();

        void add(SessionData row) {
            if (!row.shown()) return;
            switch (row.stateName()) {
                case "input":
                    input++;
                    if (firstInput.isEmpty()) firstInput = row.id;
                    break;
                case "running":
                    running++;
                    break;
                case "failed":
                    failed++;
                    break;
                case "unread":
                    done++;
                    break;
                default:
                    idle++;
            }
            if (recent.size() < MAX_RECENT) recent.add(row);
        }

        ServerData server(long id, String name, String base, long imageRev, String health, long lastOkAt,
                boolean opensNative, int theme) {
            return new ServerData(id, name, base, imageRev, health, lastOkAt, running, done, input, firstInput,
                    recent, failed, idle, opensNative, theme);
        }
    }

    static final class ServerData {
        final long id;
        final String name;
        final String base;
        final long imageRev;
        final String health;
        final long lastOkAt;
        final int runningCount;
        final int unreadCount;
        final int needsInputCount;
        final int failedCount;
        final int idleCount;
        /** Whether the server opens in the native client. Only then can a session be opened or created directly. */
        final boolean opensNative;
        final int theme;
        final String firstInputSessionId;
        final List<SessionData> recent;

        ServerData(long id, String name, String base, long imageRev, String health, long lastOkAt,
                int runningCount, int unreadCount, int needsInputCount, String firstInputSessionId,
                List<SessionData> recent) {
            this(id, name, base, imageRev, health, lastOkAt, runningCount, unreadCount, needsInputCount,
                    firstInputSessionId, recent, 0, 0, false, 0);
        }

        ServerData(long id, String name, String base, long imageRev, String health, long lastOkAt,
                int runningCount, int unreadCount, int needsInputCount, String firstInputSessionId,
                List<SessionData> recent, int failedCount, int idleCount, boolean opensNative, int theme) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.base = base == null ? "" : base;
            this.imageRev = imageRev;
            this.health = health == null ? "unknown" : health;
            this.lastOkAt = lastOkAt;
            this.runningCount = runningCount;
            this.unreadCount = unreadCount;
            this.needsInputCount = needsInputCount;
            this.failedCount = failedCount;
            this.idleCount = idleCount;
            this.opensNative = opensNative;
            this.theme = theme;
            this.firstInputSessionId = firstInputSessionId == null ? "" : firstInputSessionId;
            this.recent = recent == null ? Collections.<SessionData>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(recent));
        }
    }

    /** Store data passed to the pure builder; server order is Book order. */
    static final class Data {
        final long currentId;
        /** The look of the app: 0 Obsidian, 1 DamDast, 2 Night mint. */
        final int look;
        final List<ServerData> servers;

        Data(long currentId, List<ServerData> servers) {
            this(currentId, servers, 0);
        }

        Data(long currentId, List<ServerData> servers, int look) {
            this.currentId = currentId;
            this.look = look;
            this.servers = servers == null ? Collections.<ServerData>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(servers));
        }

        static Data empty() {
            return new Data(0, Collections.<ServerData>emptyList());
        }
    }

    /** Parsed snapshot file content with bounded values. */
    static final class Parsed {
        final int schema;
        final long generatedAt;
        final boolean hideTitles;
        final boolean voiceReady;
        final long current;
        final int look;
        final List<ServerData> servers;

        Parsed(int schema, long generatedAt, boolean hideTitles, boolean voiceReady, long current, int look,
                List<ServerData> servers) {
            this.schema = schema;
            this.generatedAt = generatedAt;
            this.hideTitles = hideTitles;
            this.voiceReady = voiceReady;
            this.current = current;
            this.look = look;
            this.servers = Collections.unmodifiableList(new ArrayList<>(servers));
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Pure builder

    static String build(Data data, boolean hideTitles, boolean voiceReady, long nowMs) {
        Data source = data == null ? Data.empty() : data;
        long generatedAt = Math.max(0, nowMs);
        List<ServerData> selected = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        if (source.currentId > 0) {
            for (ServerData server : source.servers) {
                if (server != null && server.id == source.currentId && server.id > 0 && seen.add(server.id)) {
                    selected.add(server);
                    break;
                }
            }
        }
        for (ServerData server : source.servers) {
            if (selected.size() >= MAX_SERVERS) break;
            if (server == null || server.id <= 0 || !seen.add(server.id)) continue;
            selected.add(server);
        }
        long current = 0;
        for (ServerData server : selected) {
            if (server.id == source.currentId) {
                current = server.id;
                break;
            }
        }
        List<Object> servers = new ArrayList<>();
        for (ServerData server : selected) servers.add(serverJson(server));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", SCHEMA);
        root.put("generatedAt", generatedAt);
        root.put("hideTitles", hideTitles);
        root.put("voiceReady", voiceReady);
        root.put("current", current);
        root.put("look", choice(source.look));
        root.put("servers", servers);
        return Json.write(root);
    }

    static String build(Store store, boolean hideTitles, boolean voiceReady, long nowMs) {
        if (store == null) return build(Data.empty(), hideTitles, voiceReady, nowMs);
        return build(store.widgetData(), hideTitles, voiceReady, nowMs);
    }

    /** Build from the store's cached data and current Settings. */
    static String build(Store store) {
        long now = System.currentTimeMillis();
        if (store == null) return build(Data.empty(), false, false, now);
        Settings settings = Settings.get(store.context());
        boolean hide = settings.widgetHideTitles();
        boolean voice = settings.voiceEnabled() && store.voiceReady();
        return build(store.widgetData(), hide, voice, now);
    }

    private static Map<String, Object> serverJson(ServerData server) {
        Map<String, Object> object = new LinkedHashMap<>();
        object.put("id", server.id);
        object.put("name", SessionMerge.bound(server.name == null ? "" : server.name, MAX_NAME));
        object.put("host", hostOf(server.base));
        // The app draws the mark from the full address, which this file must not contain.
        object.put("mark", MarkBitmap.code(server.base));
        object.put("imageRev", Math.max(0, server.imageRev));
        object.put("health", normalizeHealth(server.health));
        object.put("lastOkAt", Math.max(0, server.lastOkAt));
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("running", Math.max(0, server.runningCount));
        counts.put("unread", Math.max(0, server.unreadCount));
        counts.put("needsInput", Math.max(0, server.needsInputCount));
        counts.put("failed", Math.max(0, server.failedCount));
        counts.put("idle", Math.max(0, server.idleCount));
        object.put("counts", counts);
        object.put("native", server.opensNative);
        object.put("theme", choice(server.theme));
        object.put("firstInputSessionId",
                SessionMerge.validId(server.firstInputSessionId) ? server.firstInputSessionId : "");
        List<Object> recent = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (server.recent != null) {
            for (SessionData row : server.recent) {
                if (recent.size() >= MAX_RECENT) break;
                if (row == null || row.archived || !SessionMerge.validId(row.id) || !seen.add(row.id)) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("sessionId", row.id);
                item.put("title", SessionMerge.bound(row.title == null ? "" : row.title, MAX_TITLE));
                String workspace = row.workspaceTitle == null || row.workspaceTitle.isEmpty()
                        ? (row.workspaceId == null ? "" : row.workspaceId) : row.workspaceTitle;
                item.put("workspace", SessionMerge.bound(workspace, MAX_WORKSPACE));
                item.put("updatedAt", Math.max(0, row.updatedAt));
                item.put("state", row.stateName());
                recent.add(item);
            }
        }
        object.put("recent", recent);
        return object;
    }

    private static String hostOf(String base) {
        if (base == null || base.isEmpty()) return "";
        try {
            ServerAddress address = ServerAddress.parse(base);
            return SessionMerge.bound(address.host, MAX_HOST);
        } catch (ServerAddress.InvalidAddressException invalid) {
            return "";
        }
    }

    /** One of the three looks or themes of the Book. Anything else is the first. */
    static int choice(long value) {
        return value >= 0 && value <= 2 ? (int) value : 0;
    }

    private static String normalizeHealth(String value) {
        if ("ok".equals(value) || "offline".equals(value) || "signin".equals(value)
                || "error".equals(value)) {
            return value;
        }
        return "unknown";
    }

    // ---------------------------------------------------------------------------------------------
    // Parsing

    static Parsed parse(String json) {
        Parsed empty = new Parsed(SCHEMA, 0, false, false, 0, 0, Collections.<ServerData>emptyList());
        if (json == null || json.isEmpty() || json.length() > MAX_BYTES) return empty;
        Object root;
        try {
            root = Json.parse(json, 16, MAX_BYTES);
        } catch (Json.ParseException invalid) {
            return empty;
        }
        if (!(root instanceof Map)) return empty;
        Map<?, ?> top = (Map<?, ?>) root;
        if (Json.longValue(top.get("schema"), 0) != SCHEMA) return empty;
        long generatedAt = Math.max(0, Json.longValue(top.get("generatedAt"), 0));
        boolean hideTitles = Json.booleanValue(top.get("hideTitles"), false);
        boolean voiceReady = Json.booleanValue(top.get("voiceReady"), false);
        long current = Math.max(0, Json.longValue(top.get("current"), 0));
        List<ServerData> servers = new ArrayList<>();
        List<?> rawServers = Json.list(top.get("servers"));
        if (rawServers != null) {
            for (Object raw : rawServers) {
                if (servers.size() >= MAX_SERVERS) break;
                if (!(raw instanceof Map)) continue;
                ServerData server = parseServer((Map<?, ?>) raw);
                if (server != null) servers.add(server);
            }
        }
        return new Parsed(SCHEMA, generatedAt, hideTitles, voiceReady, current,
                choice(Json.longValue(top.get("look"), 0)), servers);
    }

    private static ServerData parseServer(Map<?, ?> map) {
        long id = Json.longValue(map.get("id"), 0);
        if (id <= 0) return null;
        String name = SessionMerge.bound(Json.string(map.get("name")) == null ? "" : Json.string(map.get("name")),
                MAX_NAME);
        String host = SessionMerge.bound(Json.string(map.get("host")) == null ? "" : Json.string(map.get("host")),
                MAX_HOST);
        long imageRev = Math.max(0, Json.longValue(map.get("imageRev"), 0));
        long lastOkAt = Math.max(0, Json.longValue(map.get("lastOkAt"), 0));
        int running = 0;
        int unread = 0;
        int needsInput = 0;
        int failed = 0;
        int idle = 0;
        Map<?, ?> counts = Json.map(map.get("counts"));
        if (counts != null) {
            running = clampCount(Json.longValue(counts.get("running"), 0));
            unread = clampCount(Json.longValue(counts.get("unread"), 0));
            needsInput = clampCount(Json.longValue(counts.get("needsInput"), 0));
            failed = clampCount(Json.longValue(counts.get("failed"), 0));
            idle = clampCount(Json.longValue(counts.get("idle"), 0));
        }
        String firstInput = Json.string(map.get("firstInputSessionId"));
        if (!SessionMerge.validId(firstInput)) firstInput = "";
        List<SessionData> recent = new ArrayList<>();
        List<?> rawRecent = Json.list(map.get("recent"));
        if (rawRecent != null) {
            for (Object raw : rawRecent) {
                if (recent.size() >= MAX_RECENT) break;
                if (!(raw instanceof Map)) continue;
                Map<?, ?> row = (Map<?, ?>) raw;
                String sessionId = Json.string(row.get("sessionId"));
                if (!SessionMerge.validId(sessionId)) continue;
                SessionData data = new SessionData();
                data.id = sessionId;
                MatcherResult title = cleanText(row.get("title"), MAX_TITLE);
                data.title = title.value;
                MatcherResult workspace = cleanText(row.get("workspace"), MAX_WORKSPACE);
                data.workspaceTitle = workspace.value;
                data.updatedAt = Math.max(0, Json.longValue(row.get("updatedAt"), 0));
                String state = Json.string(row.get("state"));
                data.stateOverride = "input".equals(state) || "running".equals(state)
                        || "unread".equals(state) || "failed".equals(state) || "idle".equals(state)
                        ? state : "idle";
                recent.add(data);
            }
        }
        String health = normalizeHealth(Json.string(map.get("health")));
        return new ServerData(id, name, host, imageRev, health, lastOkAt, running, unread, needsInput,
                firstInput, recent, failed, idle, Json.booleanValue(map.get("native"), false),
                choice(Json.longValue(map.get("theme"), 0)));
    }

    private static final class MatcherResult {
        final String value;

        MatcherResult(String value) {
            this.value = value;
        }
    }

    private static MatcherResult cleanText(Object raw, int max) {
        String value = Json.string(raw);
        return new MatcherResult(value == null ? "" : SessionMerge.bound(value, max));
    }

    private static int clampCount(long value) {
        if (value <= 0) return 0;
        if (value > Integer.MAX_VALUE) return Integer.MAX_VALUE;
        return (int) value;
    }

    // ---------------------------------------------------------------------------------------------
    // Atomic file I/O

    /** Build from the store and write filesDir/widget.json atomically. */
    static boolean write(Context context) {
        if (context == null) return false;
        Store store = Store.get(context);
        return write(context, build(store));
    }

    /** Write only when the content hash changed; returns true when a file write happened. */
    static boolean writeIfChanged(Context context) {
        if (context == null) return false;
        String next = build(Store.get(context));
        String previous = read(context);
        if (previous != null && hash(previous).equals(hash(next))) return false;
        return write(context, next);
    }

    static boolean write(Context context, String json) {
        if (context == null || json == null) return false;
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) return false;
        File directory = context.getFilesDir();
        if (directory == null) return false;
        AtomicFile atomic = new AtomicFile(new File(directory, FILE_NAME));
        FileOutputStream out = null;
        try {
            out = atomic.startWrite();
            out.write(bytes);
            atomic.finishWrite(out);
            return true;
        } catch (IOException failed) {
            if (out != null) atomic.failWrite(out);
            return false;
        } catch (RuntimeException failed) {
            if (out != null) atomic.failWrite(out);
            return false;
        }
    }

    static void delete(Context context) {
        new AtomicFile(new File(context.getFilesDir(), FILE_NAME)).delete();
    }

    /** Read widget.json as UTF-8 text, or null when missing, oversized or unreadable. */
    static String read(Context context) {
        if (context == null) return null;
        File directory = context.getFilesDir();
        if (directory == null) return null;
        AtomicFile atomic = new AtomicFile(new File(directory, FILE_NAME));
        try (FileInputStream input = atomic.openRead()) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BYTES) return null;
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException missing) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Hash and debounce helpers

    /** Content hash of a snapshot, ignoring the generatedAt timestamp so unchanged data compares equal. */
    static String hash(String json) {
        if (json == null) return "";
        String canonical = json;
        try {
            Object parsed = Json.parse(json, 16, MAX_BYTES);
            if (parsed instanceof Map) {
                Map<?, ?> map = (Map<?, ?>) parsed;
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (!(entry.getKey() instanceof String)) continue;
                    String key = (String) entry.getKey();
                    if ("generatedAt".equals(key)) copy.put(key, 0L);
                    else copy.put(key, entry.getValue());
                }
                canonical = Json.write(copy);
            }
        } catch (Json.ParseException invalid) {
            canonical = json;
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte value : bytes) {
                out.append(Character.forDigit((value >>> 4) & 0xF, 16));
                out.append(Character.forDigit(value & 0xF, 16));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Debounce after a store transaction before rebuilding the snapshot. */
    static final class Debounce {
        private long lastChangeAt = -1;

        void onChange(long nowMs) {
            lastChangeAt = nowMs;
        }

        boolean isPending() {
            return lastChangeAt >= 0;
        }

        boolean due(long nowMs) {
            return lastChangeAt >= 0 && nowMs - lastChangeAt >= REBUILD_DEBOUNCE_MS;
        }

        long dueAt() {
            return lastChangeAt < 0 ? -1 : lastChangeAt + REBUILD_DEBOUNCE_MS;
        }

        long remainingMs(long nowMs) {
            if (lastChangeAt < 0) return 0;
            long remaining = lastChangeAt + REBUILD_DEBOUNCE_MS - nowMs;
            return Math.max(0, remaining);
        }

        void reset() {
            lastChangeAt = -1;
        }
    }

    /**
     * When to rebuild the snapshot after a change. A change that the user made or waits for is shown at once. Other
     * changes come in bursts: they wait for a pause, for {@link #MAX_WAIT_MS} at most, and for the {@link UpdateGate}.
     */
    static final class Plan {
        static final long SOON_MS = 150L;
        static final long MAX_WAIT_MS = 10_000L;

        private final Debounce pause = new Debounce();
        private long firstChangeAt = -1;
        private boolean soon;

        void change(long nowMs, boolean atOnce) {
            if (firstChangeAt < 0) firstChangeAt = nowMs;
            pause.onChange(nowMs);
            soon |= atOnce;
        }

        boolean immediate() { return soon; }

        /** Milliseconds until the update, or -1 when there is nothing to update. */
        long delayMs(long nowMs, UpdateGate gate) {
            if (!pause.isPending()) return -1;
            if (soon) return SOON_MS;
            long quiet = Math.min(pause.remainingMs(nowMs), Math.max(0, firstChangeAt + MAX_WAIT_MS - nowMs));
            return Math.max(quiet, gate.remainingMs(nowMs));
        }

        void done() {
            pause.reset();
            firstChangeAt = -1;
            soon = false;
        }
    }

    /** Update gate: hash changes only, at most once per 30 s unless immediate. */
    static final class UpdateGate {
        private String lastHash = "";
        private long lastUpdateAt;

        boolean shouldUpdate(String contentHash, long nowMs, boolean immediate) {
            if (contentHash == null || contentHash.isEmpty()) return false;
            if (contentHash.equals(lastHash)) return false;
            if (immediate || lastUpdateAt == 0 || nowMs - lastUpdateAt >= UPDATE_MIN_INTERVAL_MS) return true;
            return false;
        }

        /** Milliseconds until the next update that is not immediate is allowed. */
        long remainingMs(long nowMs) {
            return lastUpdateAt == 0 ? 0 : Math.max(0, lastUpdateAt + UPDATE_MIN_INTERVAL_MS - nowMs);
        }

        void markUpdated(String contentHash, long nowMs) {
            if (contentHash == null) return;
            lastHash = contentHash;
            lastUpdateAt = nowMs;
        }

        String lastHash() {
            return lastHash;
        }

        boolean hasUpdated() {
            return lastUpdateAt > 0;
        }
    }
}
