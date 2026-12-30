#!/usr/bin/env python3
"""Runs the SQL of core/store/ on an empty in-memory SQLite (TESTING §2, Store). Run by tools/check.

    python3 tools/guard/_sql.py [ROOT]

Every CREATE in schema.blood is executed in the order of the file, and every other statement of
core/store/ is prepared against the result, so a wrong table, column or keyword fails here. An UPDATE
that is directly followed by an INSERT OR IGNORE must bind the same columns in the same order, because
one function in queries.blood binds both.

It uses the SQLite of the host's Python, which is newer than that of Android 10. It does not prove that
a statement also runs on the phone, nor anything about store/Db.java.
"""
import re
import sqlite3
import sys
from pathlib import Path

sys.dont_write_bytecode = True
from _lib import REPOSITORY, lex, line_of

STATEMENT = re.compile(r"^(?:CREATE|ALTER|DROP|SELECT|INSERT|UPDATE|DELETE)\s")
SCHEMA = "core/store/schema.blood"


def statements(root, path):
    """(line, SQL) of every string that holds a statement."""
    text = (root / path).read_text(encoding="utf-8")
    return [(line_of(text, offset), sql) for offset, sql in lex(path, text).strings if STATEMENT.match(sql)]


def update_columns(sql):
    return re.findall(r"(\w+) = \?", sql)


def insert_columns(sql):
    return re.search(r"\(([^)]*)\) VALUES", sql)[1].split(", ")


def main():
    root = Path(sys.argv[1] if len(sys.argv) > 1 else REPOSITORY).resolve()
    database = sqlite3.connect(":memory:", isolation_level=None)
    database.execute("PRAGMA foreign_keys = ON")
    problems, count = [], 0

    def attempt(path, line, sql, values=()):
        nonlocal count
        count += 1
        try:
            database.execute(sql, values)
        except sqlite3.Error as error:
            problems.append(f"{path}:{line}: {error}")

    for line, sql in statements(root, SCHEMA):
        attempt(SCHEMA, line, sql)
    for file in sorted((root / "core/store").glob("*.blood")):
        path = file.relative_to(root).as_posix()
        if path == SCHEMA:
            continue
        previous = ""
        for line, sql in statements(root, path):
            attempt(path, line, "EXPLAIN " + sql, (None,) * sql.count("?"))
            if previous.startswith("UPDATE") and sql.startswith("INSERT OR IGNORE"):
                if update_columns(previous) != insert_columns(sql):
                    problems.append(f"{path}:{line}: binds other columns than the UPDATE above it")
            previous = sql
    if not count:
        problems.append("core/store: no SQL found")
    for problem in problems:
        print(problem)
    if problems:
        sys.exit(1)
    print(f"_sql: {count} statements ok on SQLite {sqlite3.sqlite_version}")


main()
