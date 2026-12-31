#!/usr/bin/env python3
"""Blood tests made from the recorded traffic of an adapter. Called by tools/check for a staged copy.

    python3 -B tools/replay_data.py opencode    one replay test per folder of fixtures/opencode/

The result goes to standard output and is appended to core/test/<id>_tests.blood, which has the `Rig` that
plays a line of in.jsonl and compares the events of the adapter with expect.jsonl. docs/ADAPTERS.md §12
describes the files. A new adapter needs only its fixtures and its Rig.
"""
import json
import sys
import tomllib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
META = ("harness", "version", "date", "shows", "redaction")
KINDS = ({"do"}, {"answer", "status"}, {"answer", "status", "body"}, {"event"}, {"lost"}, {"wait"})


def quote(text):
    """A Blood string literal. Recordings write control and direction characters as JSON escapes."""
    if not text.isprintable():
        raise ValueError(f"unprintable character in {text!r}")
    return '"' + text.replace("\\", "\\\\").replace('"', '\\"').replace("$", "$$") + '"'


def read_lines(path):
    lines = path.read_text(encoding="utf-8").split("\n")
    if lines.pop() != "" or "" in lines:
        raise ValueError(f"{path}: needs one line break at the end and no empty line")
    return lines


def main():
    if len(sys.argv) != 2:
        sys.exit("usage: replay_data.py ADAPTER")
    out = []
    try:
        for folder in sorted(path for path in (ROOT / "fixtures" / sys.argv[1]).iterdir() if path.is_dir()):
            with open(folder / "meta.toml", "rb") as source:
                meta = tomllib.load(source)
            missing = [key for key in META if not meta.get(key)]
            if missing or meta["harness"] != sys.argv[1]:
                raise ValueError(f"{folder}/meta.toml: missing or wrong {', '.join(missing) or 'harness'}")
            out += ["", f"test {quote('recorded ' + folder.name)} {{", "    let r = recorded()"]
            for line in read_lines(folder / "in.jsonl"):
                if set(json.loads(line)) not in KINDS:
                    raise ValueError(f"{folder}/in.jsonl: unknown line {line[:80]}")
                out.append(f"    r.step({quote(line)})")
            out.append("    let want: Vec<str> = []")
            for line in read_lines(folder / "expect.jsonl"):
                json.loads(line)
                out.append(f"    want.push({quote(line)})")
            out += ["    r.check(want)", "}"]
        if not out:
            raise ValueError("no cases")
    except (OSError, KeyError, ValueError) as error:
        sys.exit(f"replay_data.py: {type(error).__name__}: {error}")
    sys.stdout.reconfigure(encoding="utf-8")
    print("\n".join(out))


main()
