"""vendor/blood and the patches that a build puts on a copy of it (I-14, D-136). Python 3.11+, standard library only.

    python3 -B tools/guard/_vendor.py stage ROOT TO    a verified and patched copy of vendor/blood as the new folder TO
    python3 -B tools/guard/_vendor.py check ROOT       only verify

The `vendor` guard, tools/build, tools/check and tools/measure/build share this file, so all of them mean the same
tree. vendor/blood is only read.

A patch is applied by the lines of its hunks and nothing else: each hunk must fit exactly where it says. No fuzz, no
offset. It may change or add files in the folders of TARGETS, and never remove, rename or link one. `patch` and `git`
are not used: both accept a hunk that lies some lines away.
"""
import hashlib
import os
import re
import shutil
import sys
from pathlib import Path

sys.dont_write_bytecode = True
from _lib import TOOLCHAIN, Failure, Violation, toolchain

TREE = "vendor/blood"
COMMIT = TREE + "/UPSTREAM-COMMIT"
PATCHES = "vendor/patches"
FOLDER = PATCHES + "/blood/"
# The C host (D-136) and the Java view (D-142). Widening it needs a decision, so it is not a key of toolchain.toml.
TARGETS = ("pkg/ui/android/host/", "pkg/ui/android/java/org/bloodlang/ui/")
# Tests of upstream, which are not vendored: the C tests beside the host, and the folder of the tests of the view.
TESTS = re.compile(r"pkg/ui/android/(host/\w+_test\.c|tests/\w+\.java)")
DECISIONS = "docs/DECISIONS.md"
ISSUE = re.compile(r"https://github\.com/anomalyco/blood/issues/[1-9]\d*")
KEYS = {"order", "path", "sha256", "issue", "decision"}
SECTION = re.compile(r"^\[blood\.patches\]\n.*?(?=^\[(?!\[?blood\.patches\b)|\Z)", re.M | re.S)


def tree_sha256(folder, instead=None):
    """`find . -type f -print0 | LC_ALL=C sort -z | xargs -0 sha256sum | sha256sum`, as tools/build counts it.
    `instead` holds the content of files that are changed or added: {path in the folder: bytes}."""
    base = os.fsencode(folder)
    instead = {b"./" + path.encode(): data for path, data in (instead or {}).items()}
    names = set(instead)
    for parent, _, files in os.walk(base):
        for name in files:
            path = os.path.join(parent, name)
            if not os.path.islink(path):  # As `find -type f`.
                names.add(b"./" + os.path.relpath(path, base))
    total = hashlib.sha256()
    for name in sorted(names):
        if b"\n" in name or b"\\" in name:
            raise Failure(f"{TREE}: sha256sum would escape the name {name!r}")
        data = instead[name] if name in instead else Path(os.fsdecode(os.path.join(base, name))).read_bytes()
        total.update(hashlib.sha256(data).hexdigest().encode() + b"  " + name + b"\n")
    return total.hexdigest()


def without_patches(text):
    """The text of toolchain.toml without its list of patches."""
    return SECTION.sub("", text)


# --- One patch --------------------------------------------------------------------------------------


class Refused(Exception):
    """This patch may not be applied."""


HUNK = re.compile(rb"@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@.*\n")


def parts(data):
    """[(path, [(first old line, [old lines], [new lines])])] of a patch made by `diff -ruN a b`."""
    lines, at, found = data.splitlines(keepends=True), 0, []
    while at < len(lines):
        head = re.fullmatch(rb"diff -ruN a/(\S+) b/(\S+)\n", lines[at])
        if not head or head[1] != head[2] or len(lines) < at + 3:
            raise Refused(f"is damaged at line {at + 1}: expected `diff -ruN a/FILE b/FILE`")
        for line, mark in ((lines[at + 1], b"--- a/"), (lines[at + 2], b"+++ b/")):
            if line.split(b"\t")[0].rstrip(b"\n") != mark + head[1]:
                raise Refused(f"is damaged at line {at + 2}: names another file than its `diff` line")
        at += 3
        hunks = []
        while at < len(lines) and (numbers := HUNK.fullmatch(lines[at])):
            start, count, new_start, new_count = (int(n) if n is not None else 1 for n in numbers.groups())
            old, new, at = [], [], at + 1
            while len(old) < count or len(new) < new_count:
                kind = lines[at][:1] if at < len(lines) else b""
                if kind not in (b" ", b"-", b"+"):
                    raise Refused(f"is damaged at line {at + 1}: a hunk ends too early")
                if kind != b"+":
                    old.append(lines[at][1:])
                if kind != b"-":
                    new.append(lines[at][1:])
                at += 1
            if (len(old), len(new)) != (count, new_count):
                raise Refused(f"is damaged at line {at}: a hunk has more lines than it says")
            hunks.append((start, old, new_start, new))
        if not hunks:
            raise Refused(f"is damaged at line {at + 1}: no hunk for {head[1].decode(errors='replace')}")
        found.append((head[1].decode("utf-8", errors="replace"), hunks))
    if not found:
        raise Refused("is damaged: it holds nothing")
    return found


def apply(data, tree, changed, not_vendored):
    """Put one patch on `tree` as `changed` already alters it. `changed` gets the new content of each file."""
    for path, hunks in parts(data):
        clean = Path(path).as_posix() == path and ".." not in Path(path).parts
        if clean and path in not_vendored:
            continue
        if not clean or not path.startswith(TARGETS):
            raise Refused(f"may only change files in {' and '.join(TARGETS)}, and it names {path}")
        file = tree / path
        if file.is_symlink() or file.is_dir():
            raise Refused(f"may only change plain files, and {path} is none")
        before = changed[path] if path in changed else file.read_bytes() if file.is_file() else None
        added = hunks[0][0] == 0 and not hunks[0][1]
        if added and (before is not None or len(hunks) != 1):
            raise Refused(f"does not fit: it adds {path}, which exists")
        if before is None and not added:
            raise Refused(f"changes {path}, which is not in {TREE}")
        old_lines, out, done = (before or b"").splitlines(keepends=True), [], 0
        for start, old, new_start, new in hunks:
            at = 0 if added else start - 1 if old else start
            if at < done or old_lines[at:at + len(old)] != old:
                raise Refused(f"does not fit: {path} differs at line {start}")
            out += old_lines[done:at]
            if len(out) != (new_start - 1 if new else new_start):
                raise Refused(f"does not fit: {path} has another line {new_start} after the hunks before")
            out += new
            done = at + len(old)
        result = b"".join(out + old_lines[done:])
        if not result:
            raise Refused(f"may not remove {path}")
        changed[path] = result


# --- The list ---------------------------------------------------------------------------------------


def record(text, number):
    """The text of one decision record, or an empty string."""
    found = re.search(rf"^### {re.escape(number)} .*?(?=^##|\Z)", text, re.M | re.S)
    return found[0] if found else ""


def entry_problems(root, entry, number):
    """What is wrong with one entry, without its effect on the tree."""
    found = [f"unknown key {key!r}" for key in sorted(set(entry) - KEYS)]
    path, name = entry.get("path"), str(entry.get("path", "")).removeprefix(FOLDER)
    if entry.get("order") != number:
        found.append(f"the order must be {number}, and it is {entry.get('order')!r}")
    if not isinstance(path, str) or not path.startswith(FOLDER) or not re.fullmatch(r"\d{4}-[a-z0-9-]+\.patch", name):
        return [*found, f"{path!r} must be a file in {FOLDER} named like 0001-what-it-does.patch"]
    if int(name[:4]) != number:
        found.append(f"the order is {number}, and the file is number {name[:4]}")
    issue, decision = entry.get("issue"), entry.get("decision")
    if not isinstance(issue, str) or not ISSUE.fullmatch(issue):
        found.append(f"{name} needs the link of its upstream issue, and has {issue!r}")
    if not isinstance(decision, str) or not re.fullmatch(r"D-\d+", decision):
        found.append(f"{name} needs its decision, and has {decision!r}")
    else:
        decisions = root / DECISIONS
        text = record(decisions.read_text(encoding="utf-8") if decisions.is_file() else "", decision)
        if not text:
            found.append(f"{name}: the decision {decision} is not in {DECISIONS}")
        elif name not in text or str(issue) not in text:
            found.append(f"{name}: the decision {decision} must name this file and its issue; a new patch needs a new decision")
    file = root / path
    if file.is_symlink() or not file.is_file():
        found.append(f"{path} is missing")
    elif (digest := hashlib.sha256(file.read_bytes()).hexdigest()) != entry.get("sha256"):
        found.append(f"{path} differs from its pin: expected {entry.get('sha256')}, found {digest}")
    return found


def examine(root):
    """(violations, {path in the tree: content with all patches})"""
    pins = toolchain(root)["blood"]
    tree = root / TREE
    if not tree.is_dir():
        return [Violation(TREE, 1, "I-14 the vendored tree is missing")], {}
    found = []
    commit = root / COMMIT
    recorded = commit.read_text().strip() if commit.is_file() else "nothing"
    if recorded != pins["commit"]:
        found.append(Violation(COMMIT, 1, f"I-14 expected commit {pins['commit']}, found {recorded}"))
    digest = tree_sha256(tree)
    if digest != pins["tree_sha256"]:
        found.append(Violation(TREE, 1, f"I-14 the tree differs from its pin: expected {pins['tree_sha256']}, found {digest}"))

    table = pins.get("patches", {})
    series = table.get("series", [])
    listed = {entry.get("path") for entry in series}
    folder = root / PATCHES
    for file in sorted(folder.rglob("*")) if folder.is_dir() else []:
        name = file.relative_to(root).as_posix()
        if (file.is_symlink() or not file.is_dir()) and name not in listed:
            found.append(Violation(name, 1, f"D-136 not listed in {TOOLCHAIN} [[blood.patches.series]]"))
    if "patches" not in pins:
        return found, {}

    def wrong(message):
        found.append(Violation(TOOLCHAIN, 1, f"D-136 {message}"))

    before = len(found)
    for key in sorted(set(table) - {"patched_tree_sha256", "not_vendored", "series"}):
        wrong(f"[blood.patches] has an unknown key {key!r}")
    if not series:
        wrong("[blood.patches] has no series; remove the table when the last patch goes")
    wanted = table.get("patched_tree_sha256")
    if not isinstance(wanted, str):
        wrong("[blood.patches] needs patched_tree_sha256")
    not_vendored = table.get("not_vendored", [])
    for path in not_vendored:
        if not TESTS.fullmatch(path) or (tree / path).exists():
            wrong(f"not_vendored may name only upstream tests that {TREE} does not hold, and it names {path}")
    for number, entry in enumerate(series, 1):
        for message in entry_problems(root, entry, number):
            wrong(message)
    if found and (len(found) > before or digest != pins["tree_sha256"]):
        return found, {}  # Patching something else than what is listed proves nothing.

    changed = {}
    for entry in series:
        try:
            apply((root / entry["path"]).read_bytes(), tree, changed, not_vendored)
        except Refused as reason:
            return [*found, Violation(entry["path"], 1, f"D-136 the patch {reason}")], {}
    digest = tree_sha256(tree, changed)
    if digest != wanted:
        wrong(f"the patched tree differs from its pin: expected {wanted}, found {digest}")
    return found, changed


def check(root):
    return examine(root)[0]


def stage(root, to):
    """The tree that is built, as the new folder `to`. Nothing is left there if anything is wrong."""
    pins = toolchain(root)["blood"]
    found, changed = examine(root)
    if found:
        raise Failure("\n".join(f"{v.path}: {v.message}" for v in found))
    if to.exists():
        raise Failure(f"{to} exists already")
    shutil.copytree(root / TREE, to, symlinks=True)
    for path, data in changed.items():
        file = to / path
        file.parent.mkdir(parents=True, exist_ok=True)
        if file.exists():
            file.chmod(0o644)
        file.write_bytes(data)
    wanted = pins["patches"]["patched_tree_sha256"] if "patches" in pins else pins["tree_sha256"]
    digest = tree_sha256(to)
    if digest != wanted:
        shutil.rmtree(to)
        raise Failure(f"the staged copy differs from its pin: expected {wanted}, found {digest}")
    return digest, len(pins.get("patches", {}).get("series", []))


def added(root):
    """What the patches add and the APK must therefore hold: ({name of a shader: its words as the library holds them},
    [descriptor of a Java class])."""
    _, changed = examine(root)
    shaders, classes = {}, []
    for path, data in changed.items():
        if (root / TREE / path).exists():
            continue
        if path.endswith("_spv.h"):
            for name, body in re.findall(rb"(\w+)\[\] = \{(.*?)\}", data, re.S):
                words = re.findall(rb"\b(0x[0-9a-fA-F]+)[uU]?\b", body)
                shaders[name.decode()] = b"".join(int(word, 16).to_bytes(4, "little") for word in words)
        elif path.endswith(".java"):
            classes.append(f"L{path.removeprefix('pkg/ui/android/java/').removesuffix('.java')};")
    return shaders, classes


if __name__ == "__main__":
    command, *arguments = sys.argv[1:] or [""]
    try:
        if command == "check" and len(arguments) == 1:
            if violations := check(Path(arguments[0]).resolve()):
                raise Failure("\n".join(f"{v.path}: {v.message}" for v in violations))
            print("vendor/blood and its patches match tools/toolchain.toml")
        elif command == "stage" and len(arguments) == 2:
            total, count = stage(Path(arguments[0]).resolve(), Path(arguments[1]).absolute())
            print(f"staged vendor/blood with {count} patch(es), tree {total}")
        else:
            raise Failure("usage: _vendor.py check ROOT | stage ROOT TO")
    except Failure as error:
        sys.exit(f"error: {error}")
