package ir.aturzone.dshremote;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Framework SQLite schema v1 of {@code databases/dsh.db}; no Android types. */
final class StoreSchema {
    private StoreSchema() {}

    static final String DATABASE_NAME = "dsh.db";
    static final int VERSION = 2;

    static final String PRAGMA_WAL = "PRAGMA journal_mode=WAL";
    static final String PRAGMA_FOREIGN_KEYS = "PRAGMA foreign_keys=ON";

    static final String CREATE_SERVERS = "CREATE TABLE servers("
            + "id INTEGER PRIMARY KEY, base TEXT NOT NULL, name TEXT NOT NULL, position INTEGER NOT NULL,"
            + " image_rev INTEGER NOT NULL DEFAULT 0, health TEXT NOT NULL DEFAULT 'unknown',"
            + " last_ok_at INTEGER NOT NULL DEFAULT 0, last_error TEXT NOT NULL DEFAULT '',"
            + " dsh_version TEXT NOT NULL DEFAULT '', search_mode INTEGER NOT NULL DEFAULT -1,"
            + " boot_rev TEXT NOT NULL DEFAULT '', boot_bytes INTEGER NOT NULL DEFAULT 0,"
            + " last_session_id TEXT, last_workspace_id TEXT, last_opened_at INTEGER NOT NULL DEFAULT 0,"
            + " harness TEXT NOT NULL DEFAULT 'dsh', adapter_id TEXT NOT NULL DEFAULT '',"
            + " capabilities TEXT NOT NULL DEFAULT '', secure_base TEXT NOT NULL DEFAULT '',"
            + " open_mode TEXT NOT NULL DEFAULT 'auto')";

    static final String CREATE_WORKSPACES = "CREATE TABLE workspaces("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " workspace_id TEXT NOT NULL, title TEXT NOT NULL, path TEXT NOT NULL,"
            + " position INTEGER NOT NULL, updated_at TEXT NOT NULL,"
            + " PRIMARY KEY(server_id, workspace_id))";

    static final String CREATE_SESSIONS = "CREATE TABLE sessions("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " session_id TEXT NOT NULL, workspace_id TEXT, position INTEGER NOT NULL DEFAULT 0,"
            + " title TEXT NOT NULL DEFAULT '', title_as_of INTEGER NOT NULL DEFAULT 0,"
            + " cwd TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL DEFAULT 0,"
            + " running INTEGER NOT NULL DEFAULT 0, blank INTEGER NOT NULL DEFAULT 0,"
            + " pending_input TEXT NOT NULL DEFAULT '', completed_turn INTEGER NOT NULL DEFAULT 0,"
            + " read_turn INTEGER NOT NULL DEFAULT 0, manual_unread INTEGER NOT NULL DEFAULT 0,"
            + " failed INTEGER NOT NULL DEFAULT 0, pinned INTEGER NOT NULL DEFAULT 0,"
            + " archived INTEGER NOT NULL DEFAULT 0, parent_id TEXT, origin TEXT,"
            + " PRIMARY KEY(server_id, session_id))";

    static final String CREATE_SESSIONS_INDEX =
            "CREATE INDEX sessions_recent ON sessions(server_id, archived, updated_at DESC)";

    static final String CREATE_SYNC = "CREATE TABLE sync("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " stream TEXT NOT NULL, fetched_at INTEGER NOT NULL, generation INTEGER NOT NULL,"
            + " PRIMARY KEY(server_id, stream))";

    static final String CREATE_RECENTS = "CREATE TABLE recents("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " session_id TEXT NOT NULL, opened_at INTEGER NOT NULL,"
            + " PRIMARY KEY(server_id, session_id))";

    static final String CREATE_ASSETS = "CREATE TABLE assets("
            + "key TEXT PRIMARY KEY, origin TEXT NOT NULL, url TEXT NOT NULL, kind TEXT NOT NULL,"
            + " rev TEXT NOT NULL, mime TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL,"
            + " state TEXT NOT NULL, created_at INTEGER NOT NULL, last_used_at INTEGER NOT NULL)";

    static final String CREATE_VOICE_MODELS = "CREATE TABLE voice_models("
            + "name TEXT PRIMARY KEY, lang TEXT NOT NULL, state TEXT NOT NULL,"
            + " bytes INTEGER NOT NULL DEFAULT 0, sha256 TEXT NOT NULL, source TEXT NOT NULL DEFAULT '',"
            + " installed_at INTEGER NOT NULL DEFAULT 0)";

    static final String CREATE_VOICE_HISTORY = "CREATE TABLE voice_history("
            + "id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, server_id INTEGER,"
            + " session_id TEXT, lang TEXT NOT NULL, model TEXT NOT NULL, duration_ms INTEGER NOT NULL,"
            + " text TEXT NOT NULL, delivered TEXT NOT NULL)";

    static final String CREATE_KV = "CREATE TABLE kv(key TEXT PRIMARY KEY, value TEXT NOT NULL)";

    static final String[] CREATE_STATEMENTS = {
        CREATE_SERVERS,
        CREATE_WORKSPACES,
        CREATE_SESSIONS,
        CREATE_SESSIONS_INDEX,
        CREATE_SYNC,
        CREATE_RECENTS,
        CREATE_ASSETS,
        CREATE_VOICE_MODELS,
        CREATE_VOICE_HISTORY,
        CREATE_KV,
    };

    static final List<String> TABLES = Collections.unmodifiableList(Arrays.asList(
            "servers", "workspaces", "sessions", "sync", "recents", "assets", "voice_models",
            "voice_history", "kv"));

    static List<String> createStatements() {
        return Arrays.asList(CREATE_STATEMENTS);
    }

    /** Safe v1 -> v2 migration; adds the harness-hub columns without touching existing rows. */
    static List<String> migrate1To2() {
        return Collections.unmodifiableList(Arrays.asList(
                "ALTER TABLE servers ADD COLUMN harness TEXT NOT NULL DEFAULT 'dsh'",
                "ALTER TABLE servers ADD COLUMN adapter_id TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE servers ADD COLUMN capabilities TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE servers ADD COLUMN secure_base TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE servers ADD COLUMN open_mode TEXT NOT NULL DEFAULT 'auto'"));
    }
}
