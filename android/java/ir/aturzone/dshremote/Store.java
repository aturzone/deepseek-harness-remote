package ir.aturzone.dshremote;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * Framework SQLite store for every server's workspaces, sessions, sync markers, recents, assets,
 * voice data and key-value settings/state. All database work runs on one daemon writer thread;
 * listeners and row callbacks are delivered on the main thread. No cookie, token, login link or
 * other secret is written here.
 *
 * <p>The server list itself stays in Blood's {@code servers/book} preference; {@link #mirrorBook}
 * mirrors each saved Book (v2 with image and schema, or the 0.0.2 v1 form without them) into the
 * {@code servers} table, deleting removed servers with cascades and invoking registered cleanup
 * hooks. Rows are encoded through {@link RowsCodec}; batches merge through {@link SessionMerge}.
 */
final class Store {
    /** The preferences file and the key of the saved Book. */
    static final String BOOK_PREFERENCES = "servers";
    static final String KEY_BOOK = "book";
    static final String KEY_ACTIVE_SERVER = "ui.activeServer";
    /** The look and the server themes of the mirrored Book, as {@code look,id:theme,...}. */
    static final String KEY_APPEARANCE = "ui.appearance";
    static final String STREAM_META = "meta";
    /** Values of {@code servers.open_mode}. */
    static final String OPEN_AUTO = "auto";
    static final String OPEN_NATIVE = "native";
    private static final String SYNC_KEY_PREFIX = "ui.sync.";
    private static final int MAX_KV_VALUE_CHARS = 64 * 1024;
    private static final int MAX_RECENTS_RETURN = 100;
    private static final int VOICE_HISTORY_LIMIT = 50;
    private static final int MAX_BOOK_NAME = 128;

    private static volatile Store instance;

    /** Server row snapshot for widgets, the drawer switcher and server management. */
    static final class ServerInfo {
        final long id;
        final String base;
        final String name;
        final int position;
        final long imageRev;
        final String health;
        final long lastOkAt;
        final String lastError;
        final String dshVersion;
        final int searchMode;
        final String bootRev;
        final long bootBytes;
        final String lastSessionId;
        final String lastWorkspaceId;
        final long lastOpenedAt;

        ServerInfo(long id, String base, String name, int position, long imageRev, String health,
                long lastOkAt, String lastError, String dshVersion, int searchMode, String bootRev,
                long bootBytes, String lastSessionId, String lastWorkspaceId, long lastOpenedAt) {
            this.id = id;
            this.base = base;
            this.name = name;
            this.position = position;
            this.imageRev = imageRev;
            this.health = health;
            this.lastOkAt = lastOkAt;
            this.lastError = lastError;
            this.dshVersion = dshVersion;
            this.searchMode = searchMode;
            this.bootRev = bootRev;
            this.bootBytes = bootBytes;
            this.lastSessionId = lastSessionId;
            this.lastWorkspaceId = lastWorkspaceId;
            this.lastOpenedAt = lastOpenedAt;
        }
    }

    static final class RecentEntry {
        final String sessionId;
        final long openedAt;
        final String title;

        RecentEntry(String sessionId, long openedAt, String title) {
            this.sessionId = sessionId;
            this.openedAt = openedAt;
            this.title = title;
        }
    }

    static final class VoiceHistoryEntry {
        final long id;
        final long createdAt;
        final Long serverId;
        final String sessionId;
        final String lang;
        final String model;
        final long durationMs;
        final String text;
        final String delivered;

        VoiceHistoryEntry(long id, long createdAt, Long serverId, String sessionId, String lang,
                String model, long durationMs, String text, String delivered) {
            this.id = id;
            this.createdAt = createdAt;
            this.serverId = serverId;
            this.sessionId = sessionId;
            this.lang = lang;
            this.model = model;
            this.durationMs = durationMs;
            this.text = text;
            this.delivered = delivered;
        }
    }

    static final class VoiceModelEntry {
        final String name;
        final String lang;
        final String state;
        final long bytes;
        final String sha256;
        final String source;
        final long installedAt;

        VoiceModelEntry(String name, String lang, String state, long bytes, String sha256,
                String source, long installedAt) {
            this.name = name;
            this.lang = lang;
            this.state = state;
            this.bytes = bytes;
            this.sha256 = sha256;
            this.source = source;
            this.installedAt = installedAt;
        }
    }

    interface RowsCallback {
        void onRows(long serverId, String rowsPage);
    }

    interface ServersCallback {
        void onServers(List<ServerInfo> servers);
    }

    interface RecentsCallback {
        void onRecents(long serverId, List<RecentEntry> recents);
    }

    interface KvCallback {
        void onValue(String key, String value);
    }

    interface VoiceHistoryCallback {
        void onHistory(List<VoiceHistoryEntry> entries);
    }

    interface VoiceModelsCallback {
        void onModels(List<VoiceModelEntry> models);
    }

    /** Store changes; called on the main thread. */
    interface Listener {
        /** A server's rows or metadata changed. */
        default void onChanged(long serverId) {}

        /** A new rows page was produced for a requested or warm query. */
        default void onRows(long serverId, String rowsPage) {}

        /** The mirrored server list changed (add, remove, reorder, rename, address, health). */
        default void onServers() {}

        default void onKvChanged(String key) {}
    }

    /** File cleanup hooks for server images/screenshots/assets, called on the store writer thread. */
    interface RemovalHook {
        /** The server row and its cascading rows were deleted; remove its private files. */
        default void onServerRemoved(long serverId, String base) {}

        /** The server's base changed; its cached rows were dropped; remove stale files if needed. */
        default void onServerAddressChanged(long serverId, String oldBase, String newBase) {}
    }

    private final Context context;
    /** Replaced only by {@link #initialLoad}, before any other work runs on the writer thread. */
    private volatile Helper helper;
    private final ExecutorService writer;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<RemovalHook> removalHooks = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, String> kvCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, String> cachedRows = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Long> listFetchedCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Long> syncFetchedCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> sessionCountCache = new ConcurrentHashMap<>();
    private final Map<Long, RowsCodec.Query> lastQueries = new HashMap<>();
    private final List<Runnable> readyCallbacks = new ArrayList<>();
    private volatile List<ServerInfo> serversCache = Collections.emptyList();
    private volatile WidgetSnapshot.Data widgetData = WidgetSnapshot.Data.empty();
    private volatile boolean voiceReady;
    private volatile boolean ready;

    private Store(Context context) {
        this.context = context.getApplicationContext();
        this.helper = new Helper(this.context);
        this.writer = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "DshStore");
            thread.setDaemon(true);
            return thread;
        });
        writer.execute(this::initialLoad);
    }

    static Store get(Context context) {
        Store result = instance;
        if (result == null) {
            synchronized (Store.class) {
                result = instance;
                if (result == null) {
                    result = new Store(context);
                    instance = result;
                }
            }
        }
        return result;
    }

    static Store open(Context context) {
        return get(context);
    }

    Context context() {
        return context;
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context context) {
            super(context, StoreSchema.DATABASE_NAME, null, StoreSchema.VERSION);
            setWriteAheadLoggingEnabled(true);
        }

        @Override
        public void onConfigure(SQLiteDatabase db) {
            db.execSQL(StoreSchema.PRAGMA_FOREIGN_KEYS);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            for (String statement : StoreSchema.CREATE_STATEMENTS) db.execSQL(statement);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // SQLiteOpenHelper already runs this in one transaction, so a failed step leaves the old version.
            for (int version = oldVersion; version < newVersion; version++) {
                List<String> step = StoreSchema.migrate(version);
                if (step == null) throw new SQLiteException("unsupported store schema version");
                for (String statement : step) db.execSQL(statement);
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Listener and hook registration

    void addListener(Listener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    void removeListener(Listener listener) {
        if (listener != null) listeners.remove(listener);
    }

    void addRemovalHook(RemovalHook hook) {
        if (hook != null) removalHooks.addIfAbsent(hook);
    }

    void removeRemovalHook(RemovalHook hook) {
        if (hook != null) removalHooks.remove(hook);
    }

    /** Run {@code callback} on the main thread after the first database load completes. */
    void whenReady(Runnable callback) {
        if (callback == null) return;
        if (ready) {
            main.post(callback);
            return;
        }
        synchronized (readyCallbacks) {
            if (ready) {
                main.post(callback);
                return;
            }
            readyCallbacks.add(callback);
        }
    }

    private void markReady() {
        List<Runnable> callbacks;
        synchronized (readyCallbacks) {
            ready = true;
            callbacks = new ArrayList<>(readyCallbacks);
            readyCallbacks.clear();
        }
        for (Runnable callback : callbacks) main.post(callback);
    }

    // ---------------------------------------------------------------------------------------------
    // Book mirroring

    static final class BookServer {
        final long id;
        final String name;
        final String base;
        final long image;
        final int position;
        /** The user opens this server in the native client. */
        final boolean opensNative;
        final int theme;
        /** The id of its {@link HarnessProfile}. */
        final String harness;

        BookServer(long id, String name, String base, long image, int position, boolean opensNative, int theme,
                String harness) {
            this.id = id;
            this.name = name;
            this.base = base;
            this.image = image;
            this.position = position;
            this.opensNative = opensNative;
            this.theme = theme;
            this.harness = harness;
        }

        String openMode() { return opensNative ? OPEN_NATIVE : OPEN_AUTO; }
    }

    /** The list of servers as Blood saved it, or an empty text. A widget can ask while the app is closed. */
    static String savedBook(Context context) {
        return context.getSharedPreferences(BOOK_PREFERENCES, Context.MODE_PRIVATE).getString(KEY_BOOK, "");
    }

    static final class ParsedBook {
        final boolean valid;
        final List<BookServer> servers;
        final long active;
        final long nextId;
        final int appearance;
        /** The user wants notifications. */
        final boolean notify;
        /** Whether session titles are hidden outside the app, or null when the user never chose. */
        final Boolean hideTitles;
        /** The app asks for the screen lock of the phone. */
        final boolean lock;

        ParsedBook(boolean valid, List<BookServer> servers, long active, long nextId, int appearance, boolean notify,
                Boolean hideTitles, boolean lock) {
            this.lock = lock;
            this.valid = valid;
            this.appearance = appearance;
            this.notify = notify;
            this.hideTitles = hideTitles;
            this.servers = Collections.unmodifiableList(servers);
            this.active = active;
            this.nextId = nextId;
        }

        /** As {@link #hideTitles}. A locked app shows no titles outside of it either. */
        Boolean titlesHidden() { return lock ? Boolean.TRUE : hideTitles; }

        /** The kind of a server. One that is not in the list has none that the app can connect to. */
        HarnessProfile harness(long serverId) {
            for (BookServer server : servers) if (server.id == serverId) return HarnessProfile.of(server.harness);
            return HarnessProfile.of(HarnessProfile.UNKNOWN);
        }

        /** The value of {@link #KEY_APPEARANCE}. */
        String looks() {
            StringBuilder out = new StringBuilder().append(appearance);
            for (BookServer server : servers) {
                if (server.theme != 0) out.append(',').append(server.id).append(':').append(server.theme);
            }
            return out.toString();
        }
    }

    /**
     * Parse Book v1 (0.0.2: id/name/url/active/next_id) or Book v2 (adds image per server and
     * schema=2) while preserving server order. Invalid addresses and duplicate ids are skipped;
     * login query/fragment are dropped by normalizing through {@link ServerAddress#base()}.
     */
    static ParsedBook parseBook(String bookJson) {
        List<BookServer> servers = new ArrayList<>();
        if (bookJson == null || bookJson.trim().isEmpty()) {
            return new ParsedBook(true, servers, 0, 1, 0, false, null, false);
        }
        Object root;
        try {
            root = Json.parse(bookJson);
        } catch (Json.ParseException invalid) {
            return new ParsedBook(false, servers, 0, 1, 0, false, null, false);
        }
        if (!(root instanceof Map)) return new ParsedBook(false, servers, 0, 1, 0, false, null, false);
        Map<?, ?> map = (Map<?, ?>) root;
        Set<Long> ids = new HashSet<>();
        Set<String> bases = new HashSet<>();
        Object rawServers = map.get("servers");
        long maxId = 0;
        if (rawServers instanceof List) {
            int position = 0;
            for (Object raw : (List<?>) rawServers) {
                if (!(raw instanceof Map)) continue;
                Map<?, ?> entry = (Map<?, ?>) raw;
                long id = Json.longValue(entry.get("id"), 0);
                String url = Json.string(entry.get("url"));
                if (id <= 0 || ids.contains(id) || url == null) continue;
                ServerAddress address;
                try {
                    address = ServerAddress.parse(url);
                } catch (ServerAddress.InvalidAddressException invalid) {
                    continue;
                }
                String base = address.base();
                if (!bases.add(base)) continue;
                ids.add(id);
                String rawName = Json.string(entry.get("name"));
                String name = rawName == null ? "" : rawName.trim();
                if (name.length() > MAX_BOOK_NAME) name = SessionMerge.bound(name, MAX_BOOK_NAME);
                if (name.isEmpty()) name = address.host;
                long image = Math.max(0, Json.longValue(entry.get("image"), 0));
                String harness = HarnessProfile.cleanId(Json.string(entry.get("harness")));
                boolean opensNative = Json.booleanValue(entry.get("native"), false) && HarnessProfile.of(harness).connects();
                int theme = WidgetSnapshot.choice(Json.longValue(entry.get("theme"), 0));
                servers.add(new BookServer(id, name, base, image, position++, opensNative, theme, harness));
                if (id > maxId) maxId = id;
            }
        }
        long active = Json.longValue(map.get("active"), 0);
        if (!ids.contains(active)) active = 0;
        long nextId = Json.longValue(map.get("next_id"), maxId + 1);
        if (nextId <= maxId) nextId = maxId + 1;
        return new ParsedBook(true, servers, active, nextId,
                WidgetSnapshot.choice(Json.longValue(map.get("appearance"), 0)),
                Json.booleanValue(map.get("notify"), false),
                map.get("hide_titles") instanceof Boolean ? (Boolean) map.get("hide_titles") : null,
                Json.booleanValue(map.get("lock"), false));
    }

    /** Mirror an encoded Book into the servers table on the writer thread. */
    void mirrorBook(String bookJson) {
        submit(() -> mirrorBookOnWriter(bookJson));
    }

    private void mirrorBookOnWriter(String bookJson) {
        ParsedBook book = parseBook(bookJson);
        if (!book.valid) return;
        warm = null;
        SQLiteDatabase db = helper.getWritableDatabase();
        List<Long> removed = new ArrayList<>();
        Map<Long, String> removedBases = new HashMap<>();
        List<Object[]> addressChanges = new ArrayList<>();
        Set<Long> affected = new HashSet<>();
        boolean serversChanged = false;
        boolean activeChanged = false;
        boolean looksChanged = false;
        try {
            db.beginTransaction();
            Map<Long, Object[]> existing = new HashMap<>();
            try (Cursor cursor = db.rawQuery(
                    "SELECT id, base, name, position, image_rev, open_mode FROM servers", null)) {
                while (cursor.moveToNext()) {
                    existing.put(cursor.getLong(0), new Object[] {cursor.getString(1), cursor.getString(2),
                            cursor.getInt(3), cursor.getLong(4), cursor.getString(5)});
                }
            }
            Set<Long> keep = new HashSet<>();
            for (BookServer server : book.servers) {
                keep.add(server.id);
                Object[] old = existing.get(server.id);
                if (old == null) {
                    ContentValues values = new ContentValues();
                    values.put("id", server.id);
                    values.put("base", server.base);
                    values.put("name", server.name);
                    values.put("position", server.position);
                    values.put("image_rev", server.image);
                    values.put("open_mode", server.openMode());
                    db.insertOrThrow("servers", null, values);
                    affected.add(server.id);
                    serversChanged = true;
                } else {
                    String oldBase = (String) old[0];
                    ContentValues values = new ContentValues();
                    values.put("base", server.base);
                    values.put("name", server.name);
                    values.put("position", server.position);
                    values.put("image_rev", server.image);
                    values.put("open_mode", server.openMode());
                    boolean changed = !oldBase.equals(server.base) || !server.name.equals(old[1])
                            || server.position != (Integer) old[2] || server.image != (Long) old[3]
                            || !server.openMode().equals(old[4]);
                    if (!oldBase.equals(server.base)) {
                        clearServerChildren(db, server.id);
                        values.put("health", "unknown");
                        values.put("last_ok_at", 0);
                        values.put("last_error", "");
                        values.put("dsh_version", "");
                        values.put("search_mode", -1);
                        values.put("boot_rev", "");
                        values.put("boot_bytes", 0);
                        values.putNull("last_session_id");
                        values.putNull("last_workspace_id");
                        values.put("last_opened_at", 0);
                        values.put("secure_base", "");
                        values.put("capabilities", "");
                        forgetSyncState(db, server.id);
                        addressChanges.add(new Object[] {server.id, oldBase, server.base});
                    }
                    db.update("servers", values, "id=?", new String[] {Long.toString(server.id)});
                    if (changed) {
                        affected.add(server.id);
                        serversChanged = true;
                    }
                }
            }
            for (Map.Entry<Long, Object[]> entry : existing.entrySet()) {
                if (!keep.contains(entry.getKey())) {
                    removed.add(entry.getKey());
                    removedBases.put(entry.getKey(), (String) entry.getValue()[0]);
                    db.delete("servers", "id=?", new String[] {Long.toString(entry.getKey())});
                    forgetSyncState(db, entry.getKey());
                    affected.add(entry.getKey());
                    serversChanged = true;
                }
            }
            String activeText = Long.toString(book.active);
            if (!activeText.equals(kvCache.get(KEY_ACTIVE_SERVER))) {
                putKvRaw(db, KEY_ACTIVE_SERVER, activeText);
                kvCache.put(KEY_ACTIVE_SERVER, activeText);
                activeChanged = true;
            }
            String looks = book.looks();
            if (!looks.equals(kvCache.get(KEY_APPEARANCE))) {
                putKvRaw(db, KEY_APPEARANCE, looks);
                kvCache.put(KEY_APPEARANCE, looks);
                looksChanged = true;
            }
            db.setTransactionSuccessful();
        } catch (RuntimeException failed) {
            // Keep the previous mirrored state on a failed transaction; no content is logged.
            return;
        } finally {
            try {
                db.endTransaction();
            } catch (RuntimeException ignored) {
                // Transaction end is best effort after a failed statement.
            }
        }
        for (Map.Entry<Long, String> entry : removedBases.entrySet()) {
            invokeRemoved(entry.getKey(), entry.getValue());
        }
        for (Object[] change : addressChanges) {
            long id = (Long) change[0];
            invokeAddressChanged(id, (String) change[1], (String) change[2]);
        }
        refreshCaches(db);
        if (activeChanged) publishKvChanged(KEY_ACTIVE_SERVER);
        if (looksChanged) publishKvChanged(KEY_APPEARANCE);
        if (serversChanged) {
            postServers();
            for (Long id : affected) postChanged(id);
        }
        if (activeChanged) postServers();
        for (Long id : removed) {
            cachedRows.remove(id);
            lastQueries.remove(id);
            postRows(id, "");
        }
        for (Long id : affected) {
            if (!removed.contains(id)) refreshRowsAfterChange(db, id);
        }
        if (activeChanged) warmCachedRows(db, activeServerIdCached());
    }

    private static void clearServerChildren(SQLiteDatabase db, long serverId) {
        String[] arg = {Long.toString(serverId)};
        for (String table : StoreSchema.SESSION_TABLES) db.delete(table, "server_id=?", arg);
    }

    /** The state of an earlier address says nothing about the next one. */
    private void forgetSyncState(SQLiteDatabase db, long serverId) {
        String key = SYNC_KEY_PREFIX + serverId;
        kvCache.remove(key);
        db.delete("kv", "key=?", new String[] {key});
    }

    private void invokeRemoved(long serverId, String base) {
        for (RemovalHook hook : removalHooks) {
            try {
                hook.onServerRemoved(serverId, base);
            } catch (RuntimeException ignored) {
                // One cleanup hook must not prevent the remaining hooks from running.
            }
        }
    }

    private void invokeAddressChanged(long serverId, String oldBase, String newBase) {
        for (RemovalHook hook : removalHooks) {
            try {
                hook.onServerAddressChanged(serverId, oldBase, newBase);
            } catch (RuntimeException ignored) {
                // One cleanup hook must not prevent the remaining hooks from running.
            }
        }
    }

    /** Delete one server row (cascading rows), clear active selection and invoke file hooks. */
    void deleteServer(long id) {
        submit(() -> deleteServerOnWriter(id));
    }

    private void deleteServerOnWriter(long id) {
        if (id <= 0) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        String base = null;
        boolean deleted = false;
        boolean activeChanged = false;
        try {
            db.beginTransaction();
            try (Cursor cursor = db.rawQuery("SELECT base FROM servers WHERE id=?", new String[] {Long.toString(id)})) {
                if (cursor.moveToFirst()) base = cursor.getString(0);
            }
            if (base != null) {
                deleted = db.delete("servers", "id=?", new String[] {Long.toString(id)}) > 0;
            }
            if (deleted) {
                String active = kvCache.get(KEY_ACTIVE_SERVER);
                if (Long.toString(id).equals(active) || active == null && kvGetRaw(db, KEY_ACTIVE_SERVER) != null
                        && Long.toString(id).equals(kvGetRaw(db, KEY_ACTIVE_SERVER))) {
                    putKvRaw(db, KEY_ACTIVE_SERVER, "0");
                    kvCache.put(KEY_ACTIVE_SERVER, "0");
                    activeChanged = true;
                }
                db.delete("sync", "server_id=?", new String[] {Long.toString(id)});
                forgetSyncState(db, id);
            }
            db.setTransactionSuccessful();
        } catch (RuntimeException failed) {
            return;
        } finally {
            try {
                db.endTransaction();
            } catch (RuntimeException ignored) {
                // Transaction end is best effort after a failed statement.
            }
        }
        if (!deleted) return;
        invokeRemoved(id, base);
        cachedRows.remove(id);
        lastQueries.remove(id);
        refreshCaches(db);
        if (activeChanged) {
            publishKvChanged(KEY_ACTIVE_SERVER);
            warmCachedRows(db, activeServerIdCached());
        }
        postServers();
        postChanged(id);
        postRows(id, "");
    }

    // ---------------------------------------------------------------------------------------------
    // Session merge apply

    /** Apply a typed batch for one server in a transaction. */
    void apply(long serverId, SessionMerge.Batch batch) {
        if (batch == null) return;
        submit(() -> {
            List<SessionMerge.Batch> list = new ArrayList<>();
            list.add(batch);
            applyOnWriter(serverId, list);
        });
    }

    /**
     * Apply batches of one connection in one transaction. They are dropped when the server was removed or no
     * longer has the address {@code base} that the connection used.
     */
    void apply(long serverId, String base, List<SessionMerge.Batch> batches) {
        List<SessionMerge.Batch> list = new ArrayList<>(batches);
        submit(() -> {
            if (base.equals(serverText(helper.getWritableDatabase(), serverId, "base"))) applyOnWriter(serverId, list);
        });
    }

    /** Apply one JSON batch, wrapper or array of batches for one server in a transaction. */
    void apply(long serverId, String batchJson) {
        submit(() -> {
            List<SessionMerge.Batch> batches;
            try {
                batches = SessionMerge.parseBatches(serverId, batchJson);
            } catch (IllegalArgumentException mismatch) {
                return;
            }
            applyOnWriter(serverId, batches);
        });
    }

    private void applyOnWriter(long serverId, List<SessionMerge.Batch> batches) {
        if (serverId <= 0 || batches == null || batches.isEmpty()) return;
        SQLiteDatabase db = helper.getWritableDatabase();
        boolean anyChange = false;
        boolean anyAccepted = false;
        Set<String> changedWorkspaces = new HashSet<>();
        Set<String> removedWorkspaces = new HashSet<>();
        Set<String> changedSessions = new HashSet<>();
        Set<String> removedSessions = new HashSet<>();
        Set<Long> syncedServers = new HashSet<>();
        try {
            db.beginTransaction();
            if (!serverExists(db, serverId)) {
                db.setTransactionSuccessful();
                return;
            }
            SessionMerge.State state = loadMergeState(db, serverId);
            long now = System.currentTimeMillis();
            for (SessionMerge.Batch batch : batches) {
                SessionMerge.Result result = SessionMerge.merge(state, batch);
                if (!result.accepted) continue;
                anyAccepted = true;
                anyChange = true;
                for (SessionMerge.Workspace workspace : result.upsertedWorkspaces) {
                    changedWorkspaces.add(workspace.id);
                    removedWorkspaces.remove(workspace.id);
                }
                for (String id : result.removedWorkspaces) {
                    removedWorkspaces.add(id);
                    changedWorkspaces.remove(id);
                }
                for (SessionMerge.Session session : result.upsertedSessions) {
                    changedSessions.add(session.id);
                    removedSessions.remove(session.id);
                }
                for (String id : result.removedSessions) {
                    removedSessions.add(id);
                    changedSessions.remove(id);
                }
                if (batch.stream != null && !batch.stream.isEmpty()) {
                    putSync(db, serverId, batch.stream, batch.fetchedAt > 0 ? batch.fetchedAt : now,
                            result.generation);
                }
            }
            if (anyAccepted) {
                for (String id : removedWorkspaces) {
                    db.delete("workspaces", "server_id=? AND workspace_id=?",
                            new String[] {Long.toString(serverId), id});
                }
                for (String id : changedWorkspaces) {
                    SessionMerge.Workspace workspace = state.workspaces.get(id);
                    if (workspace != null) writeWorkspace(db, serverId, workspace);
                }
                for (String id : removedSessions) {
                    db.delete("sessions", "server_id=? AND session_id=?",
                            new String[] {Long.toString(serverId), id});
                }
                for (String id : changedSessions) {
                    SessionMerge.Session session = state.sessions.get(id);
                    if (session != null) writeSession(db, serverId, session);
                }
                putSync(db, serverId, STREAM_META, now, state.generation);
                syncedServers.add(serverId);
                db.setTransactionSuccessful();
            }
        } catch (RuntimeException failed) {
            return;
        } finally {
            try {
                db.endTransaction();
            } catch (RuntimeException ignored) {
                // Transaction end is best effort after a failed statement.
            }
        }
        if (!anyChange || !anyAccepted) return;
        refreshCaches(db);
        if (serverId == activeServerIdCached()) warmCachedRows(db, serverId);
        postChanged(serverId);
        refreshRowsAfterChange(db, serverId);
    }

    private void writeWorkspace(SQLiteDatabase db, long serverId, SessionMerge.Workspace workspace) {
        ContentValues values = new ContentValues();
        values.put("server_id", serverId);
        values.put("workspace_id", workspace.id);
        values.put("title", SessionMerge.bound(workspace.title, SessionMerge.MAX_TITLE));
        values.put("path", SessionMerge.bound(workspace.path, SessionMerge.MAX_PATH));
        values.put("position", workspace.position);
        values.put("updated_at", SessionMerge.bound(workspace.updatedAt, SessionMerge.MAX_UPDATED_TEXT));
        db.insertWithOnConflict("workspaces", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private void writeSession(SQLiteDatabase db, long serverId, SessionMerge.Session session) {
        ContentValues values = new ContentValues();
        values.put("server_id", serverId);
        values.put("session_id", session.id);
        if (session.workspaceId == null) values.putNull("workspace_id");
        else values.put("workspace_id", session.workspaceId);
        values.put("position", session.position);
        values.put("title", SessionMerge.bound(session.title, SessionMerge.MAX_TITLE));
        values.put("title_as_of", session.titleAsOf);
        values.put("cwd", SessionMerge.bound(session.cwd, SessionMerge.MAX_CWD));
        values.put("updated_at", session.updatedAt);
        values.put("running", session.running ? 1 : 0);
        values.put("blank", session.blank ? 1 : 0);
        values.put("pending_input", session.pendingInput == null ? "" : session.pendingInput);
        values.put("completed_turn", session.completedTurn);
        values.put("read_turn", session.readTurn);
        values.put("manual_unread", session.manualUnread ? 1 : 0);
        values.put("failed", session.failed ? 1 : 0);
        values.put("pinned", session.pinned ? 1 : 0);
        values.put("archived", session.archived ? 1 : 0);
        if (session.parentId == null) values.putNull("parent_id");
        else values.put("parent_id", session.parentId);
        if (session.origin == null) values.putNull("origin");
        else values.put("origin", SessionMerge.bound(session.origin, SessionMerge.MAX_ORIGIN));
        db.insertWithOnConflict("sessions", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static void putSync(SQLiteDatabase db, long serverId, String stream, long fetchedAt, long generation) {
        ContentValues values = new ContentValues();
        values.put("server_id", serverId);
        values.put("stream", stream);
        values.put("fetched_at", fetchedAt);
        values.put("generation", generation);
        db.insertWithOnConflict("sync", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static boolean serverExists(SQLiteDatabase db, long serverId) {
        try (Cursor cursor = db.rawQuery("SELECT 1 FROM servers WHERE id=?", new String[] {Long.toString(serverId)})) {
            return cursor.moveToFirst();
        }
    }

    private static long generationOf(SQLiteDatabase db, long serverId) {
        long generation = 0;
        try (Cursor cursor = db.rawQuery("SELECT generation FROM sync WHERE server_id=? AND stream=?",
                new String[] {Long.toString(serverId), STREAM_META})) {
            if (cursor.moveToFirst()) generation = cursor.getLong(0);
        }
        if (generation <= 0) {
            try (Cursor cursor = db.rawQuery("SELECT MAX(generation) FROM sync WHERE server_id=?",
                    new String[] {Long.toString(serverId)})) {
                if (cursor.moveToFirst()) generation = cursor.getLong(0);
            }
        }
        return Math.max(0, generation);
    }

    private static SessionMerge.State loadMergeState(SQLiteDatabase db, long serverId) {
        SessionMerge.State state = new SessionMerge.State(serverId, generationOf(db, serverId));
        try (Cursor cursor = db.rawQuery(
                "SELECT workspace_id,title,path,position,updated_at FROM workspaces WHERE server_id=?",
                new String[] {Long.toString(serverId)})) {
            while (cursor.moveToNext()) {
                SessionMerge.Workspace workspace = new SessionMerge.Workspace();
                workspace.id = cursor.getString(0);
                workspace.title = cursor.getString(1);
                workspace.path = cursor.getString(2);
                workspace.position = cursor.getInt(3);
                workspace.updatedAt = cursor.getString(4);
                if (SessionMerge.validId(workspace.id)) state.workspaces.put(workspace.id, workspace);
            }
        }
        try (Cursor cursor = db.rawQuery(
                "SELECT session_id,workspace_id,position,title,title_as_of,cwd,updated_at,running,blank,"
                        + "pending_input,completed_turn,read_turn,manual_unread,failed,pinned,archived,parent_id,origin "
                        + "FROM sessions WHERE server_id=?",
                new String[] {Long.toString(serverId)})) {
            while (cursor.moveToNext()) {
                SessionMerge.Session session = readSession(cursor);
                if (SessionMerge.validId(session.id)) state.sessions.put(session.id, session);
            }
        }
        return state;
    }

    private static SessionMerge.Session readSession(Cursor cursor) {
        SessionMerge.Session session = new SessionMerge.Session();
        session.id = cursor.getString(0);
        session.workspaceId = cursor.isNull(1) ? null : cursor.getString(1);
        session.position = cursor.getInt(2);
        session.title = cursor.getString(3);
        session.titleAsOf = cursor.getLong(4);
        session.cwd = cursor.getString(5);
        session.updatedAt = cursor.getLong(6);
        session.running = cursor.getInt(7) != 0;
        session.blank = cursor.getInt(8) != 0;
        session.pendingInput = cursor.getString(9);
        session.completedTurn = cursor.getLong(10);
        session.readTurn = cursor.getLong(11);
        session.manualUnread = cursor.getInt(12) != 0;
        session.failed = cursor.getInt(13) != 0;
        session.pinned = cursor.getInt(14) != 0;
        session.archived = cursor.getInt(15) != 0;
        session.parentId = cursor.isNull(16) ? null : cursor.getString(16);
        session.origin = cursor.isNull(17) ? null : cursor.getString(17);
        return session;
    }

    // ---------------------------------------------------------------------------------------------
    // Rows

    /** Encode one rows page for {@code query}, then call {@code callback} on the main thread. */
    void requestRows(long serverId, RowsCodec.Query query, RowsCallback callback) {
        RowsCodec.Query actual = query == null ? RowsCodec.Query.defaults() : query;
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            lastQueries.put(serverId, actual);
            String page = buildRowsPage(db, serverId, actual);
            if (actual.isDefault()) cachedRows.put(serverId, page);
            if (callback != null) main.post(() -> callback.onRows(serverId, page));
        });
    }

    /** The pre-encoded default rows page for a server, or null before {@link #warmRows}. */
    String cachedRows(long serverId) {
        return cachedRows.get(serverId);
    }

    /** Pre-encode and cache the default rows page for a server at launch. */
    void warmRows(long serverId) {
        submit(() -> {
            if (serverId <= 0) return;
            SQLiteDatabase db = helper.getWritableDatabase();
            String page = buildRowsPage(db, serverId, RowsCodec.Query.defaults());
            String previous = cachedRows.put(serverId, page);
            if (!page.equals(previous)) postRows(serverId, page);
        });
    }

    private void warmCachedRows(SQLiteDatabase db, long serverId) {
        if (serverId <= 0) return;
        if (!serverExists(db, serverId)) return;
        cachedRows.put(serverId, buildRowsPage(db, serverId, RowsCodec.Query.defaults()));
    }

    private long activeServerIdCached() {
        String active = kvCache.get(KEY_ACTIVE_SERVER);
        if (active == null) return 0;
        try {
            long id = Long.parseLong(active);
            return id > 0 ? id : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private void refreshRowsAfterChange(SQLiteDatabase db, long serverId) {
        RowsCodec.Query last = lastQueries.get(serverId);
        boolean warm = cachedRows.containsKey(serverId);
        if (warm) {
            String page = buildRowsPage(db, serverId, RowsCodec.Query.defaults());
            cachedRows.put(serverId, page);
            if (last == null || last.isDefault()) postRows(serverId, page);
        }
        if (last != null && !last.isDefault()) {
            postRows(serverId, buildRowsPage(db, serverId, last));
        }
    }

    /** Encode the native Home page of a server, then call {@code callback} on the main thread. */
    void requestHome(long serverId, HomePage.View view, RowsCallback callback) {
        submit(() -> {
            RowsCodec.Input input = loadInput(helper.getWritableDatabase(), serverId);
            String page = HomePage.build(input, view, System.currentTimeMillis(), TimeZone.getDefault());
            main.post(() -> callback.onRows(serverId, page));
        });
    }

    private String buildRowsPage(SQLiteDatabase db, long serverId, RowsCodec.Query query) {
        return RowsCodec.build(loadInput(db, serverId), query, System.currentTimeMillis());
    }

    private RowsCodec.Input loadInput(SQLiteDatabase db, long serverId) {
        RowsCodec.Input input = new RowsCodec.Input();
        input.serverId = serverId;
        input.generation = generationOf(db, serverId);
        long fetched = 0;
        try (Cursor cursor = db.rawQuery("SELECT MAX(fetched_at) FROM sync WHERE server_id=?",
                new String[] {Long.toString(serverId)})) {
            if (cursor.moveToFirst()) fetched = cursor.getLong(0);
        }
        input.fetchedAt = fetched;
        String storedState = kvCache.get(SYNC_KEY_PREFIX + serverId);
        String state = storedState == null ? (fetched > 0 ? "offline" : "connecting") : syncStateOf(storedState);
        input.syncState = state;
        List<SessionMerge.Workspace> workspaces = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(
                "SELECT workspace_id,title,path,position,updated_at FROM workspaces WHERE server_id=?",
                new String[] {Long.toString(serverId)})) {
            while (cursor.moveToNext()) {
                SessionMerge.Workspace workspace = new SessionMerge.Workspace();
                workspace.id = cursor.getString(0);
                workspace.title = cursor.getString(1);
                workspace.path = cursor.getString(2);
                workspace.position = cursor.getInt(3);
                workspace.updatedAt = cursor.getString(4);
                workspaces.add(workspace);
            }
        }
        List<SessionMerge.Session> sessions = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(
                "SELECT session_id,workspace_id,position,title,title_as_of,cwd,updated_at,running,blank,"
                        + "pending_input,completed_turn,read_turn,manual_unread,failed,pinned,archived,parent_id,origin "
                        + "FROM sessions WHERE server_id=?",
                new String[] {Long.toString(serverId)})) {
            while (cursor.moveToNext()) sessions.add(readSession(cursor));
        }
        input.workspaces = workspaces;
        input.sessions = sessions;
        return input;
    }

    private static String syncStateOf(String stored) {
        int at = stored.indexOf(':');
        String value = at >= 0 ? stored.substring(0, at) : stored;
        return SessionSync.validState(value) ? value : "offline";
    }

    private static long syncCodeOf(String stored) {
        int at = stored.indexOf(':');
        if (at < 0) return 0;
        try {
            return Long.parseLong(stored.substring(at + 1));
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Server metadata, sync state, recents and queries

    /**
     * Deliver on the main thread the address to connect to: the https address that {@code base} last moved to, or
     * {@code base} itself. The callback runs after every Book that was mirrored before this call.
     */
    void requestAddress(long serverId, String base, Consumer<String> callback) {
        submit(() -> {
            String address = base;
            try {
                SQLiteDatabase db = helper.getWritableDatabase();
                String secure = serverText(db, serverId, "secure_base");
                if (!secure.isEmpty() && base.equals(serverText(db, serverId, "base"))) address = secure;
            } catch (RuntimeException unavailable) {
                // The cache is not needed to connect.
            }
            String result = address;
            main.post(() -> callback.accept(result));
        });
    }

    /** Run {@code callback} on the main thread after every change that was requested before this call. */
    void settled(Runnable callback) { submit(() -> main.post(callback)); }

    /** Remember the https address that {@code base} moved to; an empty text forgets it. The Book keeps {@code base}. */
    void setSecureBase(long serverId, String base, String secureBase) {
        submit(() -> {
            ContentValues values = new ContentValues();
            values.put("secure_base", secureBase);
            helper.getWritableDatabase().update("servers", values, "id=? AND base=?",
                    new String[] {Long.toString(serverId), base});
        });
    }

    /** One text column of a server, or an empty text when there is no such server. */
    private static String serverText(SQLiteDatabase db, long serverId, String column) {
        try (Cursor cursor = db.rawQuery("SELECT " + column + " FROM servers WHERE id=?",
                new String[] {Long.toString(serverId)})) {
            return cursor.moveToFirst() ? cursor.getString(0) : "";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Transcripts, unsent messages and drafts. Nothing here is logged, and callbacks run on the main thread.

    void saveTranscript(long serverId, String base, String sessionId, ChatDecode.View view) {
        submit(() -> {
            if (warm != null && warm.is(serverId, base, sessionId)) warm = null;
            save(serverId, StoreSchema.SAVE_TRANSCRIPT, StoreSchema.TRIM_TRANSCRIPTS, StoreSchema.MAX_TRANSCRIPTS,
                    sessionId, System.currentTimeMillis(), ChatCache.encode(view), serverId, base);
        });
    }

    /** Deliver the saved transcript of a session, or null when there is none. */
    void requestTranscript(long serverId, String base, String sessionId, Consumer<ChatDecode.View> callback) {
        submit(() -> {
            ChatDecode.View found = null;
            try {
                found = warm != null && warm.is(serverId, base, sessionId) ? warm.view
                        : ChatCache.decode(savedText(StoreSchema.LOAD_TRANSCRIPT, serverId, base, sessionId));
            } finally {
                // The screen shows nothing before it knows whether there are saved rows.
                ChatDecode.View view = found;
                main.post(() -> callback.accept(view));
            }
        });
    }

    /** One transcript that was read ahead. */
    private static final class Warm {
        private final long serverId;
        private final String base;
        private final String sessionId;
        private final ChatDecode.View view;

        Warm(long serverId, String base, String sessionId, ChatDecode.View view) {
            this.serverId = serverId;
            this.base = base;
            this.sessionId = sessionId;
            this.view = view;
        }

        boolean is(long id, String address, String session) {
            return id == serverId && address.equals(base) && session.equals(sessionId);
        }
    }

    /** Only on the writer thread. */
    private Warm warm;

    /** Read the transcript that was saved last, which is the one that the user most likely opens. */
    void warmTranscript(long serverId, String base) {
        submit(() -> {
            String session = "";
            try (Cursor row = helper.getWritableDatabase().rawQuery(StoreSchema.LAST_TRANSCRIPT,
                    new String[] {Long.toString(serverId), base})) {
                if (row.moveToFirst()) session = row.getString(0);
            }
            if (session.isEmpty() || (warm != null && warm.is(serverId, base, session))) return;
            ChatDecode.View view = ChatCache.decode(savedText(StoreSchema.LOAD_TRANSCRIPT, serverId, base, session));
            warm = view == null ? null : new Warm(serverId, base, session, view);
        });
    }

    void savePrompt(long serverId, String base, ChatRoom.Saved prompt) {
        if (prompt.text.length() > StoreSchema.MAX_TEXT) return;
        submit(() -> save(serverId, StoreSchema.SAVE_PROMPT, StoreSchema.TRIM_OUTBOX, StoreSchema.MAX_OUTBOX,
                prompt.request, prompt.session, prompt.text, prompt.state, prompt.failure, prompt.tries, prompt.at,
                System.currentTimeMillis(), serverId, base));
    }

    void removePrompt(long serverId, String request) {
        submit(() -> helper.getWritableDatabase().delete("outbox", "server_id=? AND request=?",
                new String[] {Long.toString(serverId), request}));
    }

    /** Deliver every message that was not in a transcript when the app ended, the oldest first. */
    void requestPrompts(long serverId, String base, Consumer<List<ChatRoom.Saved>> callback) {
        submit(() -> {
            List<ChatRoom.Saved> prompts = new ArrayList<>();
            try (Cursor row = helper.getWritableDatabase().rawQuery(StoreSchema.LOAD_OUTBOX,
                    new String[] {Long.toString(serverId), base})) {
                while (row.moveToNext()) {
                    prompts.add(new ChatRoom.Saved(row.getString(0), row.getString(1), row.getString(2), row.getInt(3),
                            row.getInt(4), row.getInt(5), row.getLong(6)));
                }
            } catch (RuntimeException unavailable) {
                // The connection must work without the messages of an earlier start.
            }
            main.post(() -> callback.accept(prompts));
        });
    }

    /** Keep the text of the composer. An empty text deletes it. */
    void saveDraft(long serverId, String base, String sessionId, String text) {
        submit(() -> {
            if (!text.trim().isEmpty() && text.length() <= StoreSchema.MAX_TEXT) {
                save(serverId, StoreSchema.SAVE_DRAFT, StoreSchema.TRIM_DRAFTS, StoreSchema.MAX_DRAFTS,
                        sessionId, text, System.currentTimeMillis(), serverId, base);
                return;
            }
            helper.getWritableDatabase().delete("drafts", "server_id=? AND session_id=?",
                    new String[] {Long.toString(serverId), sessionId});
        });
    }

    /** Deliver the sessions of all native servers of a Book that can take a shared text, the current server first. */
    void requestShareTargets(ParsedBook book, Consumer<String> callback) {
        submit(() -> {
            List<RowsCodec.Input> inputs = new ArrayList<>();
            for (BookServer server : book.servers) {
                if (!server.opensNative) continue;
                RowsCodec.Input input = loadInput(helper.getWritableDatabase(), server.id);
                inputs.add(server.id == book.active ? 0 : inputs.size(), input);
            }
            String rows = ShareTargets.build(inputs, System.currentTimeMillis(), TimeZone.getDefault());
            main.post(() -> callback.accept(rows));
        });
    }

    /** Deliver the saved text of the composer, or an empty text. */
    void requestDraft(long serverId, String base, String sessionId, Consumer<String> callback) {
        submit(() -> {
            String text = savedText(StoreSchema.LOAD_DRAFT, serverId, base, sessionId);
            main.post(() -> callback.accept(text));
        });
    }

    private void save(long serverId, String statement, String trim, int most, Object... values) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL(statement, values);
            db.execSQL(trim, new Object[] {serverId, serverId, most});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private String savedText(String query, long serverId, String base, String sessionId) {
        try (Cursor row = helper.getWritableDatabase().rawQuery(query,
                new String[] {Long.toString(serverId), base, sessionId})) {
            return row.moveToFirst() ? row.getString(0) : "";
        } catch (RuntimeException unavailable) {
            return "";
        }
    }

    /** Update per-server sync state and health; pushes a refreshed rows page. */
    void setSyncState(long serverId, String state, long code) {
        String normalized = SessionSync.validState(state) ? state : "error";
        String packed = normalized + ":" + Math.max(0, code);
        kvCache.put(SYNC_KEY_PREFIX + serverId, packed);
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            saveSyncState(db, serverId, normalized, packed);
        });
    }

    /** The same, unless the server was removed or no longer has the address {@code base} that was asked. */
    void setSyncState(long serverId, String base, String state, long code) {
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            if (base.isEmpty() || !base.equals(serverText(db, serverId, "base"))) return;
            String packed = state + ":" + Math.max(0, code);
            kvCache.put(SYNC_KEY_PREFIX + serverId, packed);
            saveSyncState(db, serverId, state, packed);
        });
    }

    private void saveSyncState(SQLiteDatabase db, long serverId, String normalized, String packed) {
        ContentValues kv = new ContentValues();
        kv.put("key", SYNC_KEY_PREFIX + serverId);
        kv.put("value", packed);
        db.insertWithOnConflict("kv", null, kv, SQLiteDatabase.CONFLICT_REPLACE);
        ContentValues server = new ContentValues();
        long now = System.currentTimeMillis();
        if ("live".equals(normalized)) {
            server.put("health", "ok");
            server.put("last_ok_at", now);
            server.put("last_error", "");
        } else if ("unauthorized".equals(normalized)) {
            server.put("health", "signin");
            server.put("last_error", "unauthorized");
        } else if ("offline".equals(normalized)) {
            server.put("health", "offline");
            server.put("last_error", "offline");
        } else if ("error".equals(normalized)) {
            server.put("health", "error");
            server.put("last_error", "sync");
        }
        if (server.size() > 0) {
            db.update("servers", server, "id=?", new String[] {Long.toString(serverId)});
        }
        refreshCaches(db);
        postServers();
        postChanged(serverId);
        refreshRowsAfterChange(db, serverId);
        publishKvChanged(SYNC_KEY_PREFIX + serverId);
    }

    /** Update page-version metadata reported by the server page; resets search mode when it changes. */
    void updateServerPageInfo(long serverId, String dshVersion, String bootRev, long bootBytes) {
        String version = SessionMerge.bound(dshVersion == null ? "" : dshVersion, 64);
        String rev = SessionMerge.bound(bootRev == null ? "" : bootRev, 128);
        long bytes = Math.max(0, bootBytes);
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            ServerInfo current = findServer(db, serverId);
            if (current == null) return;
            boolean changed = !current.dshVersion.equals(version) || !current.bootRev.equals(rev)
                    || current.bootBytes != bytes;
            ContentValues values = new ContentValues();
            values.put("dsh_version", version);
            values.put("boot_rev", rev);
            values.put("boot_bytes", bytes);
            if (!current.dshVersion.equals(version) || !current.bootRev.equals(rev)) {
                values.put("search_mode", -1);
            }
            db.update("servers", values, "id=?", new String[] {Long.toString(serverId)});
            if (changed) {
                refreshCaches(db);
                postServers();
                postChanged(serverId);
            }
        });
    }

    /** Persist the per-server search mode (-1 unknown, 0 unary, 1 stream). */
    void setSearchMode(long serverId, int mode) {
        final int value = mode < 0 ? -1 : mode > 1 ? 1 : mode;
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            ContentValues values = new ContentValues();
            values.put("search_mode", value);
            db.update("servers", values, "id=?", new String[] {Long.toString(serverId)});
            refreshCaches(db);
        });
    }

    /** Record an opened session: recents row plus the server's last session/time. */
    void recordRecent(long serverId, String sessionId, long openedAt) {
        recordRecent(serverId, sessionId, null, openedAt);
    }

    /** Record an opened session and optional workspace: recents row plus last session/time. */
    void recordRecent(long serverId, String sessionId, String workspaceId, long openedAt) {
        if (!SessionMerge.validId(sessionId)) return;
        final String workspace = SessionMerge.validId(workspaceId) ? workspaceId : null;
        long at = openedAt > 0 ? openedAt : System.currentTimeMillis();
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            if (!serverExists(db, serverId)) return;
            ContentValues recent = new ContentValues();
            recent.put("server_id", serverId);
            recent.put("session_id", sessionId);
            recent.put("opened_at", at);
            db.insertWithOnConflict("recents", null, recent, SQLiteDatabase.CONFLICT_REPLACE);
            ContentValues server = new ContentValues();
            server.put("last_session_id", sessionId);
            if (workspace != null) server.put("last_workspace_id", workspace);
            server.put("last_opened_at", at);
            db.update("servers", server, "id=?", new String[] {Long.toString(serverId)});
            refreshCaches(db);
            postChanged(serverId);
        });
    }

    /** Query the newest opened sessions of a server. */
    void requestRecents(long serverId, int limit, RecentsCallback callback) {
        final int count = Math.max(1, Math.min(MAX_RECENTS_RETURN, limit <= 0 ? 20 : limit));
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            List<RecentEntry> entries = new ArrayList<>();
            try (Cursor cursor = db.rawQuery(
                    "SELECT r.session_id,r.opened_at,COALESCE(s.title,'') FROM recents r "
                            + "LEFT JOIN sessions s ON s.server_id=r.server_id AND s.session_id=r.session_id "
                            + "WHERE r.server_id=? ORDER BY r.opened_at DESC LIMIT ?",
                    new String[] {Long.toString(serverId), Integer.toString(count)})) {
                while (cursor.moveToNext()) {
                    entries.add(new RecentEntry(cursor.getString(0), cursor.getLong(1), cursor.getString(2)));
                }
            }
            if (callback != null) main.post(() -> callback.onRecents(serverId, entries));
        });
    }

    /** Ask the page bridge for the hot state ids of one server (current plus running, capped at 8). */
    void requestHotIds(long serverId, HotIdsCallback callback) {
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            List<String> running = new ArrayList<>();
            String current = "";
            ServerInfo info = findServer(db, serverId);
            if (info != null && info.lastSessionId != null && SessionMerge.validId(info.lastSessionId)) {
                current = info.lastSessionId;
            }
            try (Cursor cursor = db.rawQuery(
                    "SELECT session_id FROM sessions WHERE server_id=? AND archived=0 AND running=1 "
                            + "ORDER BY updated_at DESC LIMIT 8",
                    new String[] {Long.toString(serverId)})) {
                while (cursor.moveToNext()) running.add(cursor.getString(0));
            }
            List<String> ids = SessionSync.hotSet(current, running, null, SessionSync.MAX_HOT);
            if (callback != null) main.post(() -> callback.onHotIds(serverId, ids));
        });
    }

    interface HotIdsCallback {
        void onHotIds(long serverId, List<String> ids);
    }

    /** Cached server list, ordered by Book position. */
    List<ServerInfo> cachedServers() {
        return serversCache;
    }

    /** Query the server list on the writer thread and deliver it on main. */
    void requestServers(ServersCallback callback) {
        submit(() -> {
            List<ServerInfo> list = serversCache;
            if (callback != null) main.post(() -> callback.onServers(list));
        });
    }

    private ServerInfo findServer(SQLiteDatabase db, long id) {
        try (Cursor cursor = db.rawQuery(
                "SELECT id,base,name,position,image_rev,health,last_ok_at,last_error,dsh_version,search_mode,"
                        + "boot_rev,boot_bytes,last_session_id,last_workspace_id,last_opened_at "
                        + "FROM servers WHERE id=?", new String[] {Long.toString(id)})) {
            if (cursor.moveToFirst()) return readServer(cursor);
        }
        return null;
    }

    private static ServerInfo readServer(Cursor cursor) {
        return new ServerInfo(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getInt(3),
                cursor.getLong(4), cursor.getString(5), cursor.getLong(6), cursor.getString(7),
                cursor.getString(8), cursor.getInt(9), cursor.getString(10), cursor.getLong(11),
                cursor.isNull(12) ? null : cursor.getString(12),
                cursor.isNull(13) ? null : cursor.getString(13), cursor.getLong(14));
    }

    private List<ServerInfo> queryServers(SQLiteDatabase db) {
        List<ServerInfo> out = new ArrayList<>();
        try (Cursor cursor = db.rawQuery(
                "SELECT id,base,name,position,image_rev,health,last_ok_at,last_error,dsh_version,search_mode,"
                        + "boot_rev,boot_bytes,last_session_id,last_workspace_id,last_opened_at "
                        + "FROM servers ORDER BY position ASC, id ASC", null)) {
            while (cursor.moveToNext()) out.add(readServer(cursor));
        }
        return Collections.unmodifiableList(out);
    }

    /** Data for the widget snapshot builder from the store's in-memory cache. */
    WidgetSnapshot.Data widgetData() {
        return widgetData;
    }

    /** Whether any installed voice pack has state ready. */
    boolean voiceReady() {
        return voiceReady;
    }

    /** Last fetched timestamp of the large session list for a server, or 0 when none arrived. */
    long sessionListFetchedAt(long serverId) {
        Long value = listFetchedCache.get(serverId);
        return value == null ? 0 : value;
    }

    /** Most recent successful or attempted sync time for a server, or 0 when never synced. */
    long lastSyncAt(long serverId) {
        Long value = syncFetchedCache.get(serverId);
        return value == null ? 0 : value;
    }

    /** Whether the bridge should request session/list now (empty store, or older than 24 hours). */
    boolean shouldRequestSessionList(long serverId, long nowMs) {
        long fetched = sessionListFetchedAt(serverId);
        Integer count = sessionCountCache.get(serverId);
        boolean empty = count == null || count == 0;
        return SessionSync.shouldFetchSessionList(empty, false, fetched, nowMs);
    }

    // ---------------------------------------------------------------------------------------------
    // Key-value helpers

    String kvGetCached(String key) {
        return key == null ? null : kvCache.get(key);
    }

    void kvGet(String key, KvCallback callback) {
        if (key == null) {
            if (callback != null) main.post(() -> callback.onValue(null, null));
            return;
        }
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            String value = kvGetRaw(db, key);
            if (value != null) kvCache.put(key, value);
            if (callback != null) main.post(() -> callback.onValue(key, value));
        });
    }

    void kvPut(String key, String value) {
        if (key == null || key.isEmpty() || key.length() > 256) return;
        String actual = value == null ? "" : value;
        if (actual.length() > MAX_KV_VALUE_CHARS) return;
        kvCache.put(key, actual);
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            putKvRaw(db, key, actual);
            publishKvChanged(key);
            if (KEY_ACTIVE_SERVER.equals(key)) {
                refreshCaches(db);
                warmCachedRows(db, activeServerIdCached());
                postServers();
            }
        });
    }

    void kvDelete(String key) {
        if (key == null) return;
        kvCache.remove(key);
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.delete("kv", "key=?", new String[] {key});
            publishKvChanged(key);
        });
    }

    private static String kvGetRaw(SQLiteDatabase db, String key) {
        try (Cursor cursor = db.rawQuery("SELECT value FROM kv WHERE key=?", new String[] {key})) {
            if (cursor.moveToFirst()) return cursor.getString(0);
        }
        return null;
    }

    private static void putKvRaw(SQLiteDatabase db, String key, String value) {
        ContentValues values = new ContentValues();
        values.put("key", key);
        values.put("value", value == null ? "" : value);
        db.insertWithOnConflict("kv", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    // ---------------------------------------------------------------------------------------------
    // Voice history and models

    void addVoiceHistory(long createdAt, Long serverId, String sessionId, String lang, String model,
            long durationMs, String text, String delivered) {
        if (!Settings.get(context).keepVoiceHistory()) return;
        String delivery = "inserted".equals(delivered) || "clipboard".equals(delivered)
                || "none".equals(delivered) ? delivered : "none";
        String language = SessionMerge.bound(lang == null ? "" : lang, 16);
        String modelName = SessionMerge.bound(model == null ? "" : model, 128);
        String body = text == null ? "" : text;
        if (body.length() > 64 * 1024) body = body.substring(0, 64 * 1024);
        if (sessionId != null && !SessionMerge.validId(sessionId)) sessionId = null;
        final String finalSession = sessionId;
        final String finalBody = body;
        final String finalLang = language;
        final String finalModel = modelName;
        final String finalDelivery = delivery;
        long at = createdAt > 0 ? createdAt : System.currentTimeMillis();
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.beginTransaction();
            try {
                ContentValues values = new ContentValues();
                values.put("created_at", at);
                if (serverId == null) values.putNull("server_id");
                else values.put("server_id", serverId);
                if (finalSession == null) values.putNull("session_id");
                else values.put("session_id", finalSession);
                values.put("lang", finalLang);
                values.put("model", finalModel);
                values.put("duration_ms", Math.max(0, durationMs));
                values.put("text", finalBody);
                values.put("delivered", finalDelivery);
                db.insertOrThrow("voice_history", null, values);
                db.execSQL("DELETE FROM voice_history WHERE id NOT IN "
                        + "(SELECT id FROM voice_history ORDER BY created_at DESC, id DESC LIMIT "
                        + VOICE_HISTORY_LIMIT + ")");
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        });
    }

    void requestVoiceHistory(int limit, VoiceHistoryCallback callback) {
        final int count = Math.max(1, Math.min(VOICE_HISTORY_LIMIT, limit <= 0 ? VOICE_HISTORY_LIMIT : limit));
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            List<VoiceHistoryEntry> entries = new ArrayList<>();
            try (Cursor cursor = db.rawQuery(
                    "SELECT id,created_at,server_id,session_id,lang,model,duration_ms,text,delivered "
                            + "FROM voice_history ORDER BY created_at DESC, id DESC LIMIT ?",
                    new String[] {Integer.toString(count)})) {
                while (cursor.moveToNext()) {
                    Long serverId = cursor.isNull(2) ? null : cursor.getLong(2);
                    String sessionId = cursor.isNull(3) ? null : cursor.getString(3);
                    entries.add(new VoiceHistoryEntry(cursor.getLong(0), cursor.getLong(1), serverId, sessionId,
                            cursor.getString(4), cursor.getString(5), cursor.getLong(6), cursor.getString(7),
                            cursor.getString(8)));
                }
            }
            if (callback != null) main.post(() -> callback.onHistory(entries));
        });
    }

    void deleteVoiceHistory(long id) {
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.delete("voice_history", "id=?", new String[] {Long.toString(id)});
        });
    }

    void clearVoiceHistory() {
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.delete("voice_history", null, null);
        });
    }

    void upsertVoiceModel(String name, String lang, String state, long bytes, String sha256, String source,
            long installedAt) {
        if (name == null || name.isEmpty()) return;
        final String normalizedState = "ready".equals(state) || "partial".equals(state) ? state : "absent";
        final String finalName = SessionMerge.bound(name, 128);
        final String finalLang = SessionMerge.bound(lang == null ? "" : lang, 16);
        final String finalSha = SessionMerge.bound(sha256 == null ? "" : sha256, 128);
        final String finalSource = SessionMerge.bound(source == null ? "" : source, 256);
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            ContentValues values = new ContentValues();
            values.put("name", finalName);
            values.put("lang", finalLang);
            values.put("state", normalizedState);
            values.put("bytes", Math.max(0, bytes));
            values.put("sha256", finalSha);
            values.put("source", finalSource);
            values.put("installed_at", Math.max(0, installedAt));
            db.insertWithOnConflict("voice_models", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            refreshCaches(db);
        });
    }

    void requestVoiceModels(VoiceModelsCallback callback) {
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            List<VoiceModelEntry> models = new ArrayList<>();
            try (Cursor cursor = db.rawQuery(
                    "SELECT name,lang,state,bytes,sha256,source,installed_at FROM voice_models ORDER BY name",
                    null)) {
                while (cursor.moveToNext()) {
                    models.add(new VoiceModelEntry(cursor.getString(0), cursor.getString(1), cursor.getString(2),
                            cursor.getLong(3), cursor.getString(4), cursor.getString(5), cursor.getLong(6)));
                }
            }
            if (callback != null) main.post(() -> callback.onModels(models));
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Asset index helpers (bodies are managed by the asset store)

    void upsertAsset(String key, String origin, String url, String kind, String rev, String mime, long bytes,
            String sha256, String state, long createdAt, long lastUsedAt) {
        if (key == null || key.isEmpty()) return;
        final String finalState = "ready".equals(state) ? "ready" : "bad";
        final String finalKind = "dist".equals(kind) ? "dist" : "plugin";
        final String finalKey = SessionMerge.bound(key, 128);
        final String finalOrigin = SessionMerge.bound(origin == null ? "" : origin, 512);
        final String finalUrl = SessionMerge.bound(url == null ? "" : url, 2048);
        final String finalRev = SessionMerge.bound(rev == null ? "" : rev, 128);
        final String finalMime = SessionMerge.bound(mime == null ? "" : mime, 128);
        final String finalSha = SessionMerge.bound(sha256 == null ? "" : sha256, 128);
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            ContentValues values = new ContentValues();
            values.put("key", finalKey);
            values.put("origin", finalOrigin);
            values.put("url", finalUrl);
            values.put("kind", finalKind);
            values.put("rev", finalRev);
            values.put("mime", finalMime);
            values.put("bytes", Math.max(0, bytes));
            values.put("sha256", finalSha);
            values.put("state", finalState);
            values.put("created_at", Math.max(0, createdAt));
            values.put("last_used_at", Math.max(0, lastUsedAt));
            db.insertWithOnConflict("assets", null, values, SQLiteDatabase.CONFLICT_REPLACE);
        });
    }

    void deleteAsset(String key) {
        if (key == null) return;
        submit(() -> {
            SQLiteDatabase db = helper.getWritableDatabase();
            db.delete("assets", "key=?", new String[] {key});
        });
    }

    // ---------------------------------------------------------------------------------------------
    // Cache loading and notifications

    private void initialLoad() {
        try {
            load();
        } catch (android.database.sqlite.SQLiteDatabaseCorruptException corrupt) {
            // A corrupt database is the only failure that may be set aside; all other errors keep data.
            setAside();
            try {
                load();
            } catch (RuntimeException failed) {
                // For example a full disk. The app works without a cache.
            }
        } catch (RuntimeException failed) {
            // A full disk or an unexpected bug must not discard settings or voice history.
        }
        try {
            markReady();
        } catch (RuntimeException ignored) { }
    }

    /** Keep a database that cannot be opened, for a report, and make room for a new one. */
    private void setAside() {
        helper.close();
        File file = context.getDatabasePath(StoreSchema.DATABASE_NAME);
        File broken = new File(file.getPath() + ".broken");
        for (String suffix : new String[] {"-wal", "-shm", "-journal"}) new File(file.getPath() + suffix).delete();
        if (!file.renameTo(broken)) file.delete();
        helper = new Helper(context);
    }

    private void load() {
        SQLiteDatabase db = helper.getWritableDatabase();
        try {
            if (!db.isWriteAheadLoggingEnabled()) db.enableWriteAheadLogging();
        } catch (RuntimeException ignored) {
            // WAL is requested in the helper; a provider that refuses leaves the database usable.
        }
        try (Cursor cursor = db.rawQuery("SELECT key,value FROM kv", null)) {
            while (cursor.moveToNext()) {
                String key = cursor.getString(0);
                String value = cursor.getString(1);
                if (key != null && value != null) kvCache.put(key, value);
            }
        }
        refreshCaches(db);
        warmCachedRows(db, activeServerIdCached());
    }

    private void refreshCaches(SQLiteDatabase db) {
        List<ServerInfo> infos = queryServers(db);
        serversCache = infos;
        listFetchedCache.clear();
        syncFetchedCache.clear();
        sessionCountCache.clear();
        try (Cursor cursor = db.rawQuery(
                "SELECT server_id, MAX(fetched_at) FROM sync WHERE stream='session/list' GROUP BY server_id",
                null)) {
            while (cursor.moveToNext()) listFetchedCache.put(cursor.getLong(0), cursor.getLong(1));
        }
        try (Cursor cursor = db.rawQuery(
                "SELECT server_id, MAX(fetched_at) FROM sync GROUP BY server_id", null)) {
            while (cursor.moveToNext()) syncFetchedCache.put(cursor.getLong(0), cursor.getLong(1));
        }
        try (Cursor cursor = db.rawQuery("SELECT server_id, COUNT(*) FROM sessions GROUP BY server_id", null)) {
            while (cursor.moveToNext()) sessionCountCache.put(cursor.getLong(0), cursor.getInt(1));
        }
        int readyModels = 0;
        try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM voice_models WHERE state='ready'", null)) {
            if (cursor.moveToFirst()) readyModels = cursor.getInt(0);
        }
        voiceReady = readyModels > 0;
        List<WidgetSnapshot.ServerData> widgetServers = new ArrayList<>();
        for (ServerInfo info : infos) {
            widgetServers.add(loadWidgetServer(db, info, themeOf(kvCache.get(KEY_APPEARANCE), info.id)));
        }
        long current = 0;
        String active = kvCache.get(KEY_ACTIVE_SERVER);
        if (active != null) {
            try {
                current = Long.parseLong(active);
            } catch (NumberFormatException invalid) {
                current = 0;
            }
        }
        widgetData = new WidgetSnapshot.Data(current, widgetServers, lookOf(kvCache.get(KEY_APPEARANCE)));
    }

    /** The look in a value of {@link #KEY_APPEARANCE}. */
    static int lookOf(String value) {
        String first = value == null ? "" : value.split(",", 2)[0];
        return first.length() == 1 ? WidgetSnapshot.choice(first.charAt(0) - '0') : 0;
    }

    /** The theme of a server in a value of {@link #KEY_APPEARANCE}. */
    static int themeOf(String value, long serverId) {
        if (value == null) return 0;
        String start = serverId + ":";
        for (String part : value.split(",")) {
            if (part.startsWith(start) && part.length() == start.length() + 1) {
                return WidgetSnapshot.choice(part.charAt(start.length()) - '0');
            }
        }
        return 0;
    }

    private WidgetSnapshot.ServerData loadWidgetServer(SQLiteDatabase db, ServerInfo info, int theme) {
        String sid = Long.toString(info.id);
        WidgetSnapshot.Tally tally = new WidgetSnapshot.Tally();
        try (Cursor cursor = db.rawQuery(
                "SELECT session_id,workspace_id,title,updated_at,running,blank,pending_input,completed_turn,"
                        + "read_turn,manual_unread,failed,pinned,archived,origin FROM sessions WHERE server_id=? "
                        + "AND archived=0 ORDER BY updated_at DESC, session_id ASC", new String[] {sid})) {
            while (cursor.moveToNext()) {
                WidgetSnapshot.SessionData row = new WidgetSnapshot.SessionData();
                row.id = cursor.getString(0);
                row.workspaceId = cursor.isNull(1) ? "" : cursor.getString(1);
                row.title = cursor.getString(2);
                row.updatedAt = cursor.getLong(3);
                row.running = cursor.getInt(4) != 0;
                row.blank = cursor.getInt(5) != 0;
                row.pendingInput = cursor.getString(6);
                row.completedTurn = cursor.getLong(7);
                row.readTurn = cursor.getLong(8);
                row.manualUnread = cursor.getInt(9) != 0;
                row.failed = cursor.getInt(10) != 0;
                row.pinned = cursor.getInt(11) != 0;
                row.archived = cursor.getInt(12) != 0;
                row.origin = cursor.isNull(13) ? "" : cursor.getString(13);
                tally.add(row);
            }
        }
        Map<String, String> workspaceTitles = new HashMap<>();
        try (Cursor cursor = db.rawQuery("SELECT workspace_id,title FROM workspaces WHERE server_id=?",
                new String[] {sid})) {
            while (cursor.moveToNext()) workspaceTitles.put(cursor.getString(0), cursor.getString(1));
        }
        for (WidgetSnapshot.SessionData row : tally.recent) {
            String title = workspaceTitles.get(row.workspaceId);
            row.workspaceTitle = title == null ? "" : title;
        }
        return tally.server(info.id, info.name, info.base, info.imageRev, info.health,
                Math.max(info.lastOkAt, sessionListFetchedAt(info.id)),
                OPEN_NATIVE.equals(serverText(db, info.id, "open_mode")), theme);
    }

    private void postChanged(long serverId) {
        main.post(() -> {
            for (Listener listener : listeners) {
                try {
                    listener.onChanged(serverId);
                } catch (RuntimeException ignored) {
                    // Listener failures do not stop other listeners or the writer.
                }
            }
        });
    }

    private void postServers() {
        main.post(() -> {
            for (Listener listener : listeners) {
                try {
                    listener.onServers();
                } catch (RuntimeException ignored) {
                    // Listener failures do not stop other listeners or the writer.
                }
            }
        });
    }

    private void postRows(long serverId, String page) {
        main.post(() -> {
            for (Listener listener : listeners) {
                try {
                    listener.onRows(serverId, page);
                } catch (RuntimeException ignored) {
                    // Listener failures do not stop other listeners or the writer.
                }
            }
        });
    }

    private void publishKvChanged(String key) {
        main.post(() -> {
            for (Listener listener : listeners) {
                try {
                    listener.onKvChanged(key);
                } catch (RuntimeException ignored) {
                    // Listener failures do not stop other listeners or the writer.
                }
            }
        });
    }

    private void submit(Runnable task) {
        try {
            writer.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException failed) {
                    // Database or parsing failures are contained on the writer thread; no data is logged.
                }
            });
        } catch (RejectedExecutionException closed) {
            // The store is shutting down; no work is accepted.
        }
    }

    /** Stop the writer thread and close the database. Intended for tests and process teardown. */
    void close() {
        writer.shutdownNow();
        helper.close();
        if (instance == this) instance = null;
    }
}
