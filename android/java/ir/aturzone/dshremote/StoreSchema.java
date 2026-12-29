package ir.aturzone.dshremote;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * SQLite schema v3 of {@code databases/dsh.db}, and the statements for transcripts, messages and drafts; no Android
 * types, so that android/tests/store_schema_test.py can run the same text.
 */
final class StoreSchema {
    private StoreSchema() {}

    static final String DATABASE_NAME = "dsh.db";
    static final int VERSION = 3;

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

    /** The last known transcript of a session, as {@link ChatCache} text. */
    static final String CREATE_TRANSCRIPTS = "CREATE TABLE transcripts("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " session_id TEXT NOT NULL, saved_at INTEGER NOT NULL, body TEXT NOT NULL,"
            + " PRIMARY KEY(server_id, session_id))";

    /** Messages that are not in a transcript yet. The columns are those of {@link ChatRoom.Saved}. */
    static final String CREATE_OUTBOX = "CREATE TABLE outbox("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " request TEXT NOT NULL, session_id TEXT NOT NULL, text TEXT NOT NULL,"
            + " state INTEGER NOT NULL DEFAULT 0, failure INTEGER NOT NULL DEFAULT 99,"
            + " tries INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL,"
            + " PRIMARY KEY(server_id, request))";

    /** The text in the composer of a session. */
    static final String CREATE_DRAFTS = "CREATE TABLE drafts("
            + "server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE,"
            + " session_id TEXT NOT NULL, text TEXT NOT NULL, updated_at INTEGER NOT NULL,"
            + " PRIMARY KEY(server_id, session_id))";

    /** Rows of a server that are about its sessions. An address change deletes them, like a removal does. */
    static final List<String> SESSION_TABLES = Collections.unmodifiableList(Arrays.asList(
            "workspaces", "sessions", "sync", "recents", "transcripts", "outbox", "drafts"));

    static final int MAX_TRANSCRIPTS = 30;
    static final int MAX_OUTBOX = 200;
    static final int MAX_DRAFTS = 50;
    /** A longer text stays in memory only: Android reads no row over 2 MB. */
    static final int MAX_TEXT = 200_000;

    // Each write names the address too, so that a late one cannot reach a server that was removed or moved.

    /** session, time, body, server, address. */
    static final String SAVE_TRANSCRIPT = "INSERT OR REPLACE INTO transcripts(server_id, session_id, saved_at, body)"
            + " SELECT id, ?, ?, ? FROM servers WHERE id=? AND base=?";
    /** server, server, count. */
    static final String TRIM_TRANSCRIPTS = "DELETE FROM transcripts WHERE server_id=? AND session_id NOT IN"
            + " (SELECT session_id FROM transcripts WHERE server_id=? ORDER BY saved_at DESC, session_id LIMIT ?)";
    /** request, session, text, state, failure, tries, created, updated, server, address. */
    static final String SAVE_PROMPT = "INSERT OR REPLACE INTO outbox(server_id, request, session_id, text, state,"
            + " failure, tries, created_at, updated_at) SELECT id, ?, ?, ?, ?, ?, ?, ?, ? FROM servers"
            + " WHERE id=? AND base=?";
    /** server, server, count. Messages that the server holds (state 1) go first, because they are not lost. */
    static final String TRIM_OUTBOX = "DELETE FROM outbox WHERE server_id=? AND request NOT IN"
            + " (SELECT request FROM outbox WHERE server_id=? ORDER BY state=1, created_at DESC, request LIMIT ?)";
    /** session, text, time, server, address. */
    static final String SAVE_DRAFT = "INSERT OR REPLACE INTO drafts(server_id, session_id, text, updated_at)"
            + " SELECT id, ?, ?, ? FROM servers WHERE id=? AND base=?";
    /** server, server, count. */
    static final String TRIM_DRAFTS = "DELETE FROM drafts WHERE server_id=? AND session_id NOT IN"
            + " (SELECT session_id FROM drafts WHERE server_id=? ORDER BY updated_at DESC, session_id LIMIT ?)";
    /** server, address. */
    static final String LOAD_OUTBOX = "SELECT request, session_id, text, state, failure, tries, created_at FROM outbox"
            + " WHERE server_id=(SELECT id FROM servers WHERE id=? AND base=?) ORDER BY created_at, rowid";
    /** server, address, session. */
    static final String LOAD_TRANSCRIPT = "SELECT body FROM transcripts"
            + " WHERE server_id=(SELECT id FROM servers WHERE id=? AND base=?) AND session_id=?";
    /** server, address. */
    static final String LAST_TRANSCRIPT = "SELECT session_id FROM transcripts"
            + " WHERE server_id=(SELECT id FROM servers WHERE id=? AND base=?) ORDER BY saved_at DESC, session_id LIMIT 1";
    /** server, address, session. */
    static final String LOAD_DRAFT = "SELECT text FROM drafts"
            + " WHERE server_id=(SELECT id FROM servers WHERE id=? AND base=?) AND session_id=?";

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
        CREATE_TRANSCRIPTS,
        CREATE_OUTBOX,
        CREATE_DRAFTS,
    };

    static final List<String> TABLES = Collections.unmodifiableList(Arrays.asList(
            "servers", "workspaces", "sessions", "sync", "recents", "assets", "voice_models",
            "voice_history", "kv", "transcripts", "outbox", "drafts"));

    static List<String> createStatements() {
        return Arrays.asList(CREATE_STATEMENTS);
    }

    /** The statements that lead from {@code version} to the next one, or null when there is no such step. */
    static List<String> migrate(int version) {
        return version == 1 ? migrate1To2() : version == 2 ? migrate2To3() : null;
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

    /** Safe v2 -> v3 migration; adds transcripts, unsent messages and drafts without touching existing rows. */
    static List<String> migrate2To3() {
        return Collections.unmodifiableList(Arrays.asList(CREATE_TRANSCRIPTS, CREATE_OUTBOX, CREATE_DRAFTS));
    }
}
