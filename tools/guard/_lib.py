"""Shared parts of the guards in this folder (docs/TESTING.md §6). Python 3.11+, standard library only.

A guard is one executable file named after its row in TESTING §6. It calls `main` with

    check      function(root) that returns a list of Violation
    allowed    cases that must pass
    forbidden  cases that must fail

and then has this command line:

    tools/guard/<name> [ROOT]       check ROOT; default: $OPENHUB_GUARD_ROOT, else this repository
    tools/guard/<name> --self-test  run both kinds of case in temporary folders

Exit codes: 0 clean, 1 violations (one `path:line: message` each), 2 the guard itself could not run.
Forbidden examples exist only in temporary folders, never in the tracked tree.
Files here whose name starts with an underscore are not guards.
"""

import functools
import os
import re
import subprocess
import sys
import tempfile
import tomllib
from pathlib import Path
from typing import NamedTuple

REPOSITORY = Path(__file__).resolve().parents[2]
TOOLCHAIN = "tools/toolchain.toml"


class Violation(NamedTuple):
    path: str
    line: int
    message: str


class Failure(Exception):
    """The guard cannot give an answer. Never reported as clean."""


# --- Files ------------------------------------------------------------------------------------------

_SKIP_ANYWHERE = {".git", "__pycache__", ".blood-cache"}
_SKIP_AT_ROOT = {".blood", "build", "dist", "out", "reports", "tmp"}


@functools.lru_cache(maxsize=None)
def all_files(root):
    """Repository paths, sorted. In a Git checkout: tracked files plus new files that are not ignored,
    so an ignored build output is no finding and a forced `git add -f` is."""
    if (root / ".git").exists():
        command = ["git", "-C", str(root), "ls-files", "-z", "--cached", "--others", "--exclude-standard"]
        try:
            listed = subprocess.run(command, check=True, capture_output=True).stdout
        except (OSError, subprocess.CalledProcessError) as error:
            detail = getattr(error, "stderr", b"") or b""
            raise Failure(f"git ls-files failed: {error} {detail.decode(errors='replace')}") from error
        names = {os.fsdecode(name) for name in listed.split(b"\0") if name}
        return tuple(sorted(name for name in names if (root / name).is_file()))
    names = []
    for folder, folders, files in os.walk(root):
        at_root = Path(folder) == root
        folders[:] = [
            name for name in folders
            if name not in _SKIP_ANYWHERE and not (at_root and name in _SKIP_AT_ROOT)
        ]
        names += [(Path(folder) / name).relative_to(root).as_posix() for name in files]
    return tuple(sorted(names))


def files(root, *scopes, suffixes=None):
    """Paths below any of `scopes` (folders ending in "/", or exact files), optionally by suffix."""
    return [
        path for path in all_files(root)
        if (not scopes or any(path == s or (s.endswith("/") and path.startswith(s)) for s in scopes))
        and (suffixes is None or path.lower().endswith(tuple(suffixes)))
    ]


def read_text(root, path):
    """The text of a file, or None for a binary one."""
    data = (root / path).read_bytes()
    return None if b"\0" in data else data.decode("utf-8", errors="replace")


def toolchain(root):
    try:
        with open(root / TOOLCHAIN, "rb") as source:
            return tomllib.load(source)
    except (OSError, tomllib.TOMLDecodeError) as error:
        raise Failure(f"{TOOLCHAIN}: {error}") from error


def line_of(text, offset):
    return text.count("\n", 0, offset) + 1


# --- Source text ------------------------------------------------------------------------------------


class Source(NamedTuple):
    """Three views of one file. Offsets and line numbers are the same in all of them."""

    text: str     # as written
    bare: str     # comments blanked
    code: str     # comments and the content of strings blanked
    strings: list  # (offset, content) of every string literal


_RAW_STRING = re.compile(r'r(#*)"')
_CHARACTER = re.compile(r"'(?:\\[^\n']+|\\'|[^'\\\n])'")
_LANGUAGES = {".blood": "blood", ".java": "java", ".c": "c", ".h": "c"}


def _string_end(text, start, blood):
    """Offset of the quote that ends a one-line string whose content begins at `start`."""
    at = start
    while at < len(text) and text[at] not in '"\n':
        if text[at] == "\\":
            at += 2
        elif blood and text.startswith("${", at):
            depth, at = 1, at + 2
            while depth and at < len(text) and text[at] != "\n":
                depth += {"{": 1, "}": -1}.get(text[at], 0)
                at += 1
        else:
            at += 1
    return min(at, len(text))


def lex(path, text):
    """Split Blood, Java and C. XML-like files lose their comments only; other text is unchanged."""
    language = _LANGUAGES.get(Path(path).suffix.lower())
    if language is None:
        bare = text
        if path.lower().endswith((".xml", ".svg")):
            bare = re.sub(r"<!--.*?-->", lambda m: re.sub(r"[^\n]", " ", m[0]), text, flags=re.S)
        return Source(text, bare, bare, [])
    blood = language == "blood"
    bare, code, strings = list(text), list(text), []

    def blank(buffer, start, end):
        for index in range(start, end):
            if buffer[index] != "\n":
                buffer[index] = " "

    at, size = 0, len(text)
    while at < size:
        raw = None
        if blood and text[at] == "r" and not (at and (text[at - 1].isalnum() or text[at - 1] == "_")):
            raw = _RAW_STRING.match(text, at)
        if text.startswith("//", at) or (not blood and text.startswith("/*", at)):
            if text[at + 1] == "/":
                end = text.find("\n", at)
                end = size if end < 0 else end
            else:
                end = text.find("*/", at + 2)
                end = size if end < 0 else end + 2
            blank(bare, at, end)
            blank(code, at, end)
            at = end
        elif raw or text[at] == '"':
            if raw:
                start, close = raw.end(), '"' + raw[1]
                end = text.find(close, start)
            elif language != "c" and text.startswith('"""', at):
                start, close = at + 3, '"""'
                end = text.find(close, start)
            else:
                start, close = at + 1, '"'
                end = _string_end(text, start, blood)
            end = size if end < 0 else end
            strings.append((start, text[start:end]))
            blank(code, start, end)
            at = end + len(close)
        elif text[at] == "'" and (character := _CHARACTER.match(text, at)):
            blank(code, at + 1, character.end() - 1)
            at = character.end()
        else:
            at += 1
    return Source(text, "".join(bare), "".join(code), strings)


def sources(root, *scopes, suffixes=None):
    """(path, Source) for every text file in scope."""
    for path in files(root, *scopes, suffixes=suffixes):
        text = read_text(root, path)
        if text is not None:
            yield path, lex(path, text)


def matches(path, text, pattern, message):
    """One violation per match. `message` may use {0} for the matched text."""
    return [
        Violation(path, line_of(text, m.start()), message.format(" ".join(m[0].split())))
        for m in re.finditer(pattern, text)
    ]


# --- Names ------------------------------------------------------------------------------------------


def name_pattern(names):
    """Finds a name as a word or as a part of an identifier: `opencode`, `OpenCodeClient`, `DSH_URL`.
    It does not find `cline` inside `decline`."""
    choices = "|".join(
        r"[-_ ]?".join(re.escape(part) for part in re.split(r"[-_ ]+", name))
        for name in sorted(names, key=len, reverse=True)
    )
    if not choices:
        raise Failure(f"{TOOLCHAIN} [guard] lists no names")
    word = re.compile(f"(?i:{choices})")

    def find(text):
        for m in word.finditer(text):
            before, after = text[m.start() - 1:m.start()], text[m.end():m.end() + 1]
            starts = not before.isalnum() or before.isdigit() or (before.islower() and m[0][0].isupper())
            ends = not after.isalpha() or after.isupper()
            if starts and ends:
                yield m
    return find


def harness_mentions(root, path, source):
    """Harness names in code and strings. Ids that are also ordinary words (`cursor`, `pi`) count only
    when they are the whole of a string literal, as in `kind == "cursor"`."""
    guard = toolchain(root)["guard"]
    found = [(m.start(), m[0]) for m in name_pattern(guard["harness_ids"])(source.bare)]
    common = set(guard["common_word_ids"])
    found += [(offset, text) for offset, text in source.strings if text.lower() in common]
    return [(line_of(source.text, offset), name) for offset, name in sorted(found)]


# --- Command line -----------------------------------------------------------------------------------


class Case(NamedTuple):
    label: str
    files: dict       # path -> str or bytes
    expect: str = ""  # forbidden cases: the path that must be reported


def _self_test(allowed, forbidden):
    script = str(Path(sys.argv[0]).resolve())
    pins = (REPOSITORY / TOOLCHAIN).read_bytes()
    problems = []
    for case, must_fail in [(c, False) for c in allowed] + [(c, True) for c in forbidden]:
        with tempfile.TemporaryDirectory(prefix="openhub-guard-") as folder:
            for path, content in {TOOLCHAIN: pins, **case.files}.items():
                target = Path(folder, path)
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(content if isinstance(content, bytes) else content.encode())
            run = subprocess.run([sys.executable, "-B", script, folder], capture_output=True, text=True)
        output = run.stdout + run.stderr
        if must_fail:
            reported = re.search(rf"^{re.escape(case.expect)}:\d+: ", output, re.M)
            good = run.returncode == 1 and reported
        else:
            good = run.returncode == 0
        if not good:
            wanted = f"exit 1 naming {case.expect}" if must_fail else "exit 0"
            problems.append(f"{case.label}: wanted {wanted}, got exit {run.returncode}\n{output}")
    return problems


def main(check, allowed=(), forbidden=(), self_test=None):
    """Run the command line described at the top. `self_test` replaces the case runner if given."""
    name = Path(sys.argv[0]).name
    arguments = sys.argv[1:]
    try:
        if arguments == ["--self-test"]:
            if self_test is None and not (allowed and forbidden):
                raise Failure("needs an allowed and a forbidden case")
            problems = self_test() if self_test else _self_test(allowed, forbidden)
            for problem in problems:
                print(f"{name}: self-test: {problem}", file=sys.stderr)
            if not problems:
                print(f"{name}: self-test passed")
            sys.exit(1 if problems else 0)
        if len(arguments) > 1 or (arguments and arguments[0].startswith("-")):
            raise Failure(f"usage: tools/guard/{name} [ROOT | --self-test]")
        root = Path(arguments[0] if arguments else os.environ.get("OPENHUB_GUARD_ROOT") or REPOSITORY)
        root = root.resolve()
        toolchain(root)  # A wrong root would otherwise look clean.
        violations = sorted(set(check(root)))
    except Failure as error:
        print(f"{name}: {error}", file=sys.stderr)
        sys.exit(2)
    except Exception as error:  # A crash must not look like a finding.
        print(f"{name}: internal error: {type(error).__name__}: {error}", file=sys.stderr)
        sys.exit(2)
    for path, line, message in violations:
        print(f"{path}:{line}: {message}")
    if violations:
        print(f"{name}: {len(violations)} violation(s)", file=sys.stderr)
        sys.exit(1)
    print(f"{name}: ok")
