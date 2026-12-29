#!/usr/bin/env python3
"""Run the SQL of StoreSchema.java with SQLite: migrations keep every row, and saved texts stay within their limits.

Usage: store_schema_test.py FILE, with the output of StoreSchemaSql.
"""
import json
import sqlite3
import sys

SQL = json.load(open(sys.argv[1], encoding="utf-8"))
checks = 0

# The tables of released versions, written down once. Never change them together with StoreSchema.java.
V1_SERVERS = (
    "CREATE TABLE servers(id INTEGER PRIMARY KEY, base TEXT NOT NULL, name TEXT NOT NULL, position INTEGER NOT NULL,"
    " image_rev INTEGER NOT NULL DEFAULT 0, health TEXT NOT NULL DEFAULT 'unknown', last_ok_at INTEGER NOT NULL DEFAULT 0,"
    " last_error TEXT NOT NULL DEFAULT '', dsh_version TEXT NOT NULL DEFAULT '', search_mode INTEGER NOT NULL DEFAULT -1,"
    " boot_rev TEXT NOT NULL DEFAULT '', boot_bytes INTEGER NOT NULL DEFAULT 0, last_session_id TEXT, last_workspace_id TEXT,"
    " last_opened_at INTEGER NOT NULL DEFAULT 0)")
V2_COLUMNS = [
    "ALTER TABLE servers ADD COLUMN harness TEXT NOT NULL DEFAULT 'dsh'",
    "ALTER TABLE servers ADD COLUMN adapter_id TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE servers ADD COLUMN capabilities TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE servers ADD COLUMN secure_base TEXT NOT NULL DEFAULT ''",
    "ALTER TABLE servers ADD COLUMN open_mode TEXT NOT NULL DEFAULT 'auto'"]
OLD_TABLES = [
    "CREATE TABLE workspaces(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, workspace_id TEXT NOT NULL,"
    " title TEXT NOT NULL, path TEXT NOT NULL, position INTEGER NOT NULL, updated_at TEXT NOT NULL,"
    " PRIMARY KEY(server_id, workspace_id))",
    "CREATE TABLE sessions(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, session_id TEXT NOT NULL,"
    " workspace_id TEXT, position INTEGER NOT NULL DEFAULT 0, title TEXT NOT NULL DEFAULT '',"
    " title_as_of INTEGER NOT NULL DEFAULT 0, cwd TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL DEFAULT 0,"
    " running INTEGER NOT NULL DEFAULT 0, blank INTEGER NOT NULL DEFAULT 0, pending_input TEXT NOT NULL DEFAULT '',"
    " completed_turn INTEGER NOT NULL DEFAULT 0, read_turn INTEGER NOT NULL DEFAULT 0,"
    " manual_unread INTEGER NOT NULL DEFAULT 0, failed INTEGER NOT NULL DEFAULT 0, pinned INTEGER NOT NULL DEFAULT 0,"
    " archived INTEGER NOT NULL DEFAULT 0, parent_id TEXT, origin TEXT, PRIMARY KEY(server_id, session_id))",
    "CREATE INDEX sessions_recent ON sessions(server_id, archived, updated_at DESC)",
    "CREATE TABLE sync(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, stream TEXT NOT NULL,"
    " fetched_at INTEGER NOT NULL, generation INTEGER NOT NULL, PRIMARY KEY(server_id, stream))",
    "CREATE TABLE recents(server_id INTEGER NOT NULL REFERENCES servers(id) ON DELETE CASCADE, session_id TEXT NOT NULL,"
    " opened_at INTEGER NOT NULL, PRIMARY KEY(server_id, session_id))",
    "CREATE TABLE assets(key TEXT PRIMARY KEY, origin TEXT NOT NULL, url TEXT NOT NULL, kind TEXT NOT NULL, rev TEXT NOT NULL,"
    " mime TEXT NOT NULL, bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, state TEXT NOT NULL, created_at INTEGER NOT NULL,"
    " last_used_at INTEGER NOT NULL)",
    "CREATE TABLE voice_models(name TEXT PRIMARY KEY, lang TEXT NOT NULL, state TEXT NOT NULL, bytes INTEGER NOT NULL DEFAULT 0,"
    " sha256 TEXT NOT NULL, source TEXT NOT NULL DEFAULT '', installed_at INTEGER NOT NULL DEFAULT 0)",
    "CREATE TABLE voice_history(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER NOT NULL, server_id INTEGER,"
    " session_id TEXT, lang TEXT NOT NULL, model TEXT NOT NULL, duration_ms INTEGER NOT NULL, text TEXT NOT NULL,"
    " delivered TEXT NOT NULL)",
    "CREATE TABLE kv(key TEXT PRIMARY KEY, value TEXT NOT NULL)"]
ROWS = [
    "INSERT INTO servers(id, base, name, position, last_session_id) VALUES(1, 'http://a/', 'A', 0, 's1'), (2, 'https://b/', 'B', 1, NULL)",
    "INSERT INTO workspaces VALUES(1, 'w1', 'Work', '/w', 0, 'x')",
    "INSERT INTO sessions(server_id, session_id, title, pinned, manual_unread) VALUES(1, 's1', 'One', 1, 1), (2, 's1', 'Other', 0, 0)",
    "INSERT INTO sync VALUES(1, 'list', 5, 6)",
    "INSERT INTO recents VALUES(1, 's1', 7)",
    "INSERT INTO assets VALUES('k', 'o', 'u', 'k', 'r', 'm', 1, 's', 'ok', 1, 2)",
    "INSERT INTO voice_models(name, lang, state, sha256) VALUES('m', 'en', 'ok', 's')",
    "INSERT INTO voice_history(created_at, lang, model, duration_ms, text, delivered) VALUES(1, 'en', 'm', 2, 'said', 'yes')",
    "INSERT INTO kv VALUES('sync:1', 'live:0')"]


def equal(actual, expected, what):
    global checks
    checks += 1
    if actual != expected:
        raise SystemExit(f"FAILED {what}: expected {expected!r}, got {actual!r}")


def database(*statements):
    db = sqlite3.connect(":memory:", isolation_level=None)
    db.execute("PRAGMA foreign_keys=ON")
    for statement in statements:
        db.execute(statement)
    return db


def schema(db):
    out = {}
    for name, kind in db.execute("SELECT name, type FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'").fetchall():
        if kind == "table":
            columns = sorted(tuple(row[1:]) for row in db.execute(f"PRAGMA table_info({name})"))
            out[name] = columns, db.execute(f"PRAGMA foreign_key_list({name})").fetchall()
        else:
            out[name] = db.execute(f"PRAGMA index_info({name})").fetchall()
    return out


def dump(db, table):
    cursor = db.execute(f"SELECT * FROM {table} ORDER BY 1, 2")
    names = [column[0] for column in cursor.description]
    return [dict(zip(names, row)) for row in cursor]


def upgrade(db, version):
    db.execute("BEGIN")
    while version < SQL["version"]:
        for statement in SQL["migrate"][f"from{version}"]:
            db.execute(statement)
        version += 1
    db.execute("COMMIT")


def count(db, table, server=1):
    return db.execute(f"SELECT count(*) FROM {table} WHERE server_id=?", (server,)).fetchone()[0]


def migrations():
    fresh = database(*SQL["create"])
    tables = sorted(name for name, in fresh.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"))
    equal(tables, sorted(SQL["tables"]), "list of tables")
    equal(SQL["version"], 3, "version; add a frozen copy of the version before when this changes")
    equal((SQL["migrate"]["from0"], SQL["migrate"]["from3"]), (None, None), "no step from an unknown version")
    for version, start in ((1, [V1_SERVERS]), (2, [V1_SERVERS, *V2_COLUMNS])):
        db = database(*start, *OLD_TABLES, *ROWS)
        names = [name for name, in db.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'")]
        before = {name: dump(db, name) for name in names}
        upgrade(db, version)
        equal(schema(db), schema(fresh), f"v{version} becomes the same as a new database")
        for name, rows in before.items():
            after = dump(db, name)
            equal([{key: row[key] for key in old} for row, old in zip(after, rows)], rows, f"v{version} rows of {name}")
            equal(len(after), len(rows), f"v{version} number of rows of {name}")
        equal(db.execute("PRAGMA foreign_key_check").fetchall(), [], "references")
        equal([count(db, name) for name in ("transcripts", "outbox", "drafts")], [0, 0, 0], "new tables are empty")
    # A step that fails must leave the old version as it was.
    db = database(V1_SERVERS, *V2_COLUMNS, *OLD_TABLES, *ROWS, "CREATE TABLE drafts(x)")
    before = schema(db)
    try:
        upgrade(db, 2)
        raise SystemExit("FAILED a broken migration must fail")
    except sqlite3.OperationalError:
        db.execute("ROLLBACK")
    equal(schema(db), before, "nothing is half done")


def save_prompt(db, request, state=0, at=1, server=1, base="http://a/", text="Go"):
    db.execute(SQL["SAVE_PROMPT"], (request, "s1", text, state, 99, 0, at, at, server, base))


def texts():
    db = database(*SQL["create"], *ROWS)
    a = (1, "http://a/")
    db.execute(SQL["SAVE_TRANSCRIPT"], ("s1", 1, "old", *a))
    db.execute(SQL["SAVE_TRANSCRIPT"], ("s1", 2, "new", *a))
    db.execute(SQL["SAVE_TRANSCRIPT"], ("s1", 2, "other server", 2, "https://b/"))
    db.execute(SQL["SAVE_DRAFT"], ("s1", "half a \"sentence'; --", 3, *a))
    save_prompt(db, "r1", text="سلام\n\t")
    equal(db.execute(SQL["LOAD_TRANSCRIPT"], (*a, "s1")).fetchall(), [("new",)], "the last transcript")
    equal(db.execute(SQL["LOAD_TRANSCRIPT"], (*a, "s2")).fetchall(), [], "of this session only")
    db.execute(SQL["SAVE_TRANSCRIPT"], ("s0", 1, "earlier", *a))
    equal(db.execute(SQL["LAST_TRANSCRIPT"], a).fetchall(), [("s1",)], "the session that was saved last")
    equal(db.execute(SQL["LAST_TRANSCRIPT"], (1, "http://moved/")).fetchall(), [], "none for another address")
    db.execute("DELETE FROM transcripts WHERE session_id='s0'")
    equal(db.execute(SQL["LOAD_DRAFT"], (*a, "s1")).fetchall(), [("half a \"sentence'; --",)], "draft")
    equal(db.execute(SQL["LOAD_OUTBOX"], a).fetchall(), [("r1", "s1", "سلام\n\t", 0, 99, 0, 1)], "message")

    # Texts belong to one server at one address.
    for statement in ("LOAD_TRANSCRIPT", "LOAD_DRAFT"):
        equal(db.execute(SQL[statement], (1, "http://moved/", "s1")).fetchall(), [], "nothing for another address")
    equal(db.execute(SQL["LOAD_OUTBOX"], (1, "http://moved/")).fetchall(), [], "no message for another address")
    db.execute(SQL["SAVE_TRANSCRIPT"], ("s9", 1, "late", 1, "http://moved/"))
    db.execute(SQL["SAVE_DRAFT"], ("s9", "late", 1, 7, "http://a/"))
    save_prompt(db, "r9", base="http://moved/")
    equal([count(db, name) for name in ("transcripts", "outbox", "drafts")], [1, 1, 1], "late writes go nowhere")

    for i in range(5):
        db.execute(SQL["SAVE_TRANSCRIPT"], (f"t{i}", 10 + i, "x", *a))
        db.execute(SQL["SAVE_DRAFT"], (f"t{i}", "x", 10 + i, *a))
        save_prompt(db, f"p{i}", state=1 if i >= 3 else 0, at=10 + i)
    db.execute(SQL["TRIM_TRANSCRIPTS"], (1, 1, 2))
    db.execute(SQL["TRIM_DRAFTS"], (1, 1, 2))
    db.execute(SQL["TRIM_OUTBOX"], (1, 1, 3))
    equal([row["session_id"] for row in dump(db, "transcripts") if row["server_id"] == 1], ["t3", "t4"], "the newest transcripts")
    equal([row["session_id"] for row in dump(db, "drafts")], ["t3", "t4"], "the newest drafts")
    equal([row["request"] for row in dump(db, "outbox")], ["p0", "p1", "p2"], "messages that the server holds go first")
    equal(count(db, "transcripts", 2), 1, "other servers keep theirs")
    save_prompt(db, "p0", state=2, at=10)
    equal([row[0] for row in db.execute(SQL["LOAD_OUTBOX"], a)], ["p0", "p1", "p2"], "a saved change keeps the order")
    equal(sorted(set(SQL["tables"]) - set(SQL["session_tables"])),
          ["assets", "kv", "servers", "voice_history", "voice_models"], "an address change deletes every table of sessions")
    db.execute("DELETE FROM servers WHERE id=1")
    equal([count(db, name) for name in ("transcripts", "outbox", "drafts")], [0, 0, 0], "nothing stays of a removed server")
    equal(count(db, "transcripts", 2), 1, "the other one stays")


migrations()
texts()
print(f"{checks} checks passed")
