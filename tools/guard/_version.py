"""Version lock (I-15, D-29). Called by tools/build and tools/check; not one of the guards of TESTING §6.

    python3 -B tools/guard/_version.py [ROOT]
    python3 -B tools/guard/_version.py --self-test

[app] version_name in tools/toolchain.toml must be 0.0.x. A higher series is refused unless
docs/DECISIONS.md has, inside a decision record, one line of exactly this form (D-29):

    **Version approval.** 2030-01-31, from the owner directly: series `0.1.x`.

The line approves that series only. It is written after the owner's words, never to make a check pass.
"""
import re
import sys
import tomllib
from pathlib import Path

VERSION = re.compile(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)")
APPROVAL = re.compile(
    r"\*\*Version approval\.\*\* \d{4}-\d{2}-\d{2}, from the owner directly: series `(\d+)\.(\d+)\.x`\."
)
MANIFEST = "android/app/src/main/AndroidManifest.xml"


def approved_series(decisions):
    series, in_record = set(), False
    for line in decisions.splitlines():
        if line.startswith("#"):
            in_record = re.match(r"### D-\d+ ", line) is not None
        elif in_record and (m := APPROVAL.fullmatch(line)):
            series.add((int(m[1]), int(m[2])))
    return series


def problem(version, decisions):
    """Why this version may not be built, or None."""
    m = VERSION.fullmatch(version) if isinstance(version, str) else None
    if not m:
        return f"version_name {version!r} is not of the form 0.0.x"
    series = (int(m[1]), int(m[2]))
    if series == (0, 0) or series in approved_series(decisions):
        return None
    return (f"version_name {version} leaves 0.0.x, and docs/DECISIONS.md has no owner approval "
            f"for series {m[1]}.{m[2]}.x (I-15, D-29)")


def check(root):
    with open(root / "tools/toolchain.toml", "rb") as source:
        version = tomllib.load(source)["app"]["version_name"]
    decisions = root / "docs/DECISIONS.md"
    found = problem(version, decisions.read_text(encoding="utf-8") if decisions.is_file() else "")
    manifest = root / MANIFEST
    if not found and manifest.is_file() and re.search(r"android:version(?:Name|Code)\s*=", manifest.read_text(encoding="utf-8")):
        # aapt2 would keep the manifest's value and ignore the pinned one.
        found = f"{MANIFEST} must not state a version; it comes from tools/toolchain.toml"
    return version, found


def self_test():
    line = "**Version approval.** 2030-01-31, from the owner directly: series `0.1.x`."
    record = f"### D-99 Leave 0.0.x\n\n{line}\n"
    cases = [
        ("0.0.14", "", True), ("0.0.15", "", True),
        ("0.1.0", "", False), ("1.0.0", "", False), ("0.0.14-rc1", "", False), ("0.0.014", "", False),
        ("0.1.0", record, True), ("0.1.7", record, True), ("0.2.0", record, False), ("1.0.0", record, False),
        ("0.1.0", line, False),                                        # outside a record
        ("0.1.0", record.replace("2030-01-31", "YYYY-MM-DD"), False),  # the documented form, not an approval
        ("0.1.0", record.replace("**Version", "- **Version"), False),
    ]
    return [
        f"{version} should be {'accepted' if good else 'refused'}"
        for version, decisions, good in cases if (problem(version, decisions) is None) != good
    ]


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        problems = self_test()
        print("\n".join(f"version: self-test: {p}" for p in problems) or "version: self-test passed")
        sys.exit(1 if problems else 0)
    pinned, refused = check(Path(sys.argv[1]) if sys.argv[1:] else Path(__file__).resolve().parents[2])
    print(f"tools/toolchain.toml:1: {refused}" if refused else f"version: {pinned} ok")
    sys.exit(1 if refused else 0)
