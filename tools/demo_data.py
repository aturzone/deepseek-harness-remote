"""Blood sources made from fixtures/demo/ (D-39). Called by tools/build and tools/check for a staged copy.

    python3 -B tools/demo_data.py data    openhub.adapter.demo.data: the frames that the sample adapter plays
    python3 -B tools/demo_data.py tests   one replay test per case, appended to core/test/demo_tests.blood

The result goes to standard output. The fixtures are the only source, so the app and the tests cannot show
different samples. docs/TESTING.md §3 describes the files.
"""
import json
import sys
import tomllib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CASES = ROOT / "fixtures/demo"
COMMAND = "openhub.adapter.contract.Command"
ANSWER = "openhub.adapter.contract.SignInAnswer"
DECISION = "openhub.model.request.Decision"
META = ("harness", "version", "date", "shows", "redaction", "run", "source")


def quote(text):
    """A Blood string literal. Fixtures write control and direction characters as JSON escapes."""
    if not text.isprintable():
        raise ValueError(f"unprintable character in {text!r}")
    return '"' + text.replace("\\", "\\\\").replace('"', '\\"').replace("$", "$$") + '"'


def read_lines(path):
    lines = path.read_text(encoding="utf-8").split("\n")
    if lines.pop() != "" or "" in lines:
        raise ValueError(f"{path}: needs one line break at the end and no empty line")
    return lines


def read_cases():
    cases = {}
    for folder in sorted(path for path in CASES.iterdir() if path.is_dir()):
        with open(folder / "meta.toml", "rb") as source:
            meta = tomllib.load(source)
        missing = [key for key in META if not meta.get(key)]
        if missing:
            raise ValueError(f"{folder}/meta.toml: missing {', '.join(missing)}")
        cases[folder.name] = (meta, read_lines(folder / "in.jsonl"))
    if not cases:
        raise ValueError(f"{CASES}: no cases")
    return cases


# --- data -------------------------------------------------------------------------------------------


def data(cases):
    out = [
        "/// Made by tools/demo_data.py from fixtures/demo/. Not in the repository.",
        "namespace openhub.adapter.demo.data",
        "",
        "pub fn names() -> Vec<str> {",
        "    let out: Vec<str> = []",
        *(f"    out.push({quote(name)})" for name in cases),
        "    out",
        "}",
        "",
        "pub fn sources(name: str) -> Vec<openhub.model.source.Source> {",
        "    let out: Vec<openhub.model.source.Source> = []",
    ]
    for name, (meta, _) in cases.items():
        out.append(f"    if name == {quote(name)} {{")
        for source in meta["source"]:
            fields = ", ".join(f"{key}: {quote(source[key])}" for key in ("id", "name", "adapter"))
            out.append(f"        out.push(openhub.model.source.Source {{ {fields}, sample: true }})")
        out.append("    }")
    out += ["    out", "}", "", "pub fn lines(name: str) -> Vec<str> {", "    let out: Vec<str> = []"]
    for name, (_, lines) in cases.items():
        out.append(f"    if name == {quote(name)} {{")
        out += [f"        out.push({quote(line)})" for line in lines]
        out.append("    }")
    return out + ["    out", "}"]


# --- tests ------------------------------------------------------------------------------------------


def command(verb, rest):
    """The Blood value of one `run` step."""
    if verb in ("watch_index", "watch_requests") and not rest:
        return COMMAND + (".WatchIndex" if verb == "watch_index" else ".WatchRequests")
    if verb in ("open", "close", "output", "cancel", "probe"):
        name = {"open": "OpenSession", "close": "CloseSession", "output": "ReadOutput", "cancel": "Cancel", "probe": "Probe"}[verb]
        return f"{COMMAND}.{name}({quote(rest)})"
    if verb == "history":
        session, cursor = rest.split(" ")
        return f"{COMMAND}.ReadHistory {{ session: {quote(session)}, cursor: {quote(cursor)} }}"
    if verb == "prompt":
        session, client, mode, text = rest.split(" ", 3)
        kind = {"send": "Send", "queue": "Queue"}[mode]
        return (f"{COMMAND}.Prompt {{ client_id: {quote(client)}, session: {quote(session)}, "
                f"text: {quote(text)}, mode: openhub.adapter.contract.Mode.{kind}, files: [] }}")
    if verb == "answer":
        request, what = rest.split(" ", 1)
        if what == "deny":
            decision = f"{DECISION}.Deny"
        elif what.startswith("allow "):
            scope = {"once": "Once", "session": "Session", "always": "Always"}[what.removeprefix("allow ")]
            decision = f"{DECISION}.Allow(openhub.model.request.Scope.{scope})"
        else:
            decision = f"answers({quote(what)})"
        return f"{COMMAND}.Answer {{ request: {quote(request)}, decision: {decision} }}"
    if verb == "sign_in":
        what, _, text = rest.partition(" ")
        answer = {"start": f"{ANSWER}.Start", "check": f"{ANSWER}.Check", "stop": f"{ANSWER}.Stop",
                  "address": f"{ANSWER}.Address({quote(text)})", "fields": f"{ANSWER}.Fields([])"}[what]
        return f"{COMMAND}.SignIn({answer})"
    raise ValueError(f"unknown step {verb!r}")


def tests(cases):
    out = []
    for name, (meta, _) in cases.items():
        expected = CASES / name / "expect.jsonl"
        if not expected.is_file():
            # Too large to write down. The named test must exist instead.
            by = meta.get("checked_by", "")
            if not by or f'test "{by}"' not in (ROOT / "core/test/demo_tests.blood").read_text(encoding="utf-8"):
                raise ValueError(f"{name}: no expect.jsonl, and checked_by names no test")
            continue
        out += ["", f"test {quote('fixture ' + name)} {{", f"    let r = replay({quote(name)})"]
        for step in meta["run"]:
            first, _, rest = step.partition(" ")
            if first == "wait":
                out.append(f"    r.wait({int(rest)})")
                continue
            verb, _, rest = rest.partition(" ")
            out.append(f"    r.send({quote(first)}, {command(verb, rest)})")
        out.append("    let want: Vec<str> = []")
        for line in read_lines(expected):
            json.loads(line)
            out.append(f"    want.push({quote(line)})")
        out += ["    r.check(want)", "}"]
    return out


def main():
    modes = {"data": data, "tests": tests}
    if len(sys.argv) != 2 or sys.argv[1] not in modes:
        sys.exit("usage: demo_data.py data|tests")
    try:
        lines = modes[sys.argv[1]](read_cases())
    except (OSError, KeyError, ValueError) as error:
        sys.exit(f"demo_data.py: {type(error).__name__}: {error}")
    sys.stdout.reconfigure(encoding="utf-8")
    print("\n".join(lines))


main()
