"""Inspection of a built APK (docs/plans/M0-EXECUTION.md §7). Called by tools/check; not one of the guards.

    python3 -B tools/guard/_apk.py FILE.apk ...
    python3 -B tools/guard/_apk.py --self-test

Checks what really ships, vendored code included:
  - no JavaScript, HTML or WebAssembly entry, and exactly one dex file;
  - no android/webkit name in the dex;
  - no class outside ir.aturzone.openhub, except org.bloodlang.ui: the Android view of the pinned Blood,
    compiled from the staged copy of vendor/blood;
  - every shader and Java class that a listed patch adds to the staged Blood is in the native library and the dex (D-136);
  - permissions, exported components and version equal to the reviewed manifest and tools/toolchain.toml;
  - the Attention widget: its receiver, not exported, its class and its resources (D-131);
  - a file named *-release.apk holds no trace of the demo adapter (D-26). B3 must show that this check
    fails on an APK that has the adapter, because a stripped library may not keep the names it looks for.
"""
import importlib.machinery
import importlib.util
import io
import struct
import sys
import tomllib
import zipfile
from pathlib import Path

sys.dont_write_bytecode = True
from _vendor import added

ROOT = Path(__file__).resolve().parents[2]
PACKAGES = ("Lir/aturzone/openhub/", "Lorg/bloodlang/ui/")
WEB_SUFFIXES = (".js", ".mjs", ".cjs", ".ts", ".html", ".htm", ".wasm")
LIBRARY = "lib/arm64-v8a/libopenhub.so"
WIDGET = "ir.aturzone.openhub.surface.WidgetHost"
WIDGET_FILES = ("res/xml/widget_attention.xml", "res/layout/widget.xml", "res/layout/widget_hit.xml", "res/layout/widget_initial.xml")
DEMO = (b"openhub.adapter.demo", b"openhub_adapter_demo", b"core/adapter/demo", b"fixtures/demo")


def reviewed_manifest():
    """Permissions and exported components of the source manifest, read by the `manifest` guard."""
    loader = importlib.machinery.SourceFileLoader("manifest_guard", str(ROOT / "tools/guard/manifest"))
    module = importlib.util.module_from_spec(importlib.util.spec_from_loader(loader.name, loader))
    loader.exec_module(module)
    permissions, components, _ = module.parse((ROOT / module.MANIFEST).read_bytes())
    return {p["name"] for p in permissions}, {c["full_name"] for c in components if c["exported"] == "true"}


# --- Dex --------------------------------------------------------------------------------------------


def read_dex(data):
    """(all strings, descriptors of the classes it defines)"""
    if data[:4] != b"dex\n":
        raise ValueError("not a dex file")
    string_count, string_at, type_count, type_at = struct.unpack_from("<4I", data, 56)
    class_count, class_at = struct.unpack_from("<2I", data, 96)
    strings = []
    for (offset,) in struct.iter_unpack("<I", data[string_at:string_at + 4 * string_count]):
        while data[offset] & 0x80:  # The length, as uleb128. The text ends with a zero byte anyway.
            offset += 1
        strings.append(data[offset + 1:data.index(b"\0", offset + 1)].decode("utf-8", errors="replace"))
    types = struct.unpack_from(f"<{type_count}I", data, type_at)
    return strings, [strings[types[struct.unpack_from("<I", data, class_at + 32 * i)[0]]] for i in range(class_count)]


# --- Binary manifest --------------------------------------------------------------------------------


def read_pool(data, at):
    header = struct.unpack_from("<H", data, at + 2)[0]
    count, _, flags, start = struct.unpack_from("<4I", data, at + 8)
    strings = []
    for (offset,) in struct.iter_unpack("<I", data[at + header:at + header + 4 * count]):
        offset += at + start
        if flags & 0x100:  # UTF-8: length in characters, then in bytes, each in one or two bytes.
            offset += 2 if data[offset] & 0x80 else 1
            size = data[offset]
            offset += 1
            if size & 0x80:
                size = (size & 0x7F) << 8 | data[offset]
                offset += 1
            strings.append(data[offset:offset + size].decode("utf-8"))
        else:
            size = struct.unpack_from("<H", data, offset)[0]
            offset += 2
            if size & 0x8000:
                size = (size & 0x7FFF) << 16 | struct.unpack_from("<H", data, offset)[0]
                offset += 2
            strings.append(data[offset:offset + 2 * size].decode("utf-16-le"))
    return strings


def read_manifest(data):
    """[(tag, {attribute: value})] in document order"""
    if struct.unpack_from("<H", data)[0] != 0x0003:
        raise ValueError("not a binary manifest")
    strings, elements, at = [], [], 8
    while at < len(data):
        kind, header, size = struct.unpack_from("<HHI", data, at)
        if size < 8:
            raise ValueError("damaged binary manifest")
        if kind == 0x0001:
            strings = read_pool(data, at)
        elif kind == 0x0102:
            body = at + header
            _, tag, start, width, count = struct.unpack_from("<IIHHH", data, body)
            attributes = {}
            for i in range(count):
                _, name, _, _, _, form, value = struct.unpack_from("<IIIHBBI", data, body + start + i * width)
                if form == 0x03:
                    value = strings[value]
                elif form == 0x12:
                    value = value != 0
                attributes[strings[name]] = value
            elements.append((strings[tag], attributes))
        at += size
    return elements


# --- Inspection -------------------------------------------------------------------------------------


def inspect(apk, release, version, permissions, exported, shaders, patched_classes):
    """Every problem of one APK."""
    problems = []
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        problems += [f"I-1, I-2 web content: {name}" for name in names if name.lower().endswith(WEB_SUFFIXES)]
        dex_files = [name for name in names if name.endswith(".dex")]
        if dex_files != ["classes.dex"]:
            problems.append(f"expected only classes.dex, found {dex_files}")
        problems += [f"D-131 the widget lacks {name}" for name in WIDGET_FILES if name not in names]
        for name in dex_files:
            strings, classes = read_dex(archive.read(name))
            problems += [f"I-1 {name} names {s}" for s in strings if "android/webkit" in s or "android.webkit" in s]
            if f"L{WIDGET.replace('.', '/')};" not in classes:
                problems.append(f"D-131 {name} lacks {WIDGET}")
            problems += [f"I-13 {name} defines {c}" for c in classes if not c.startswith(PACKAGES)]
            problems += [f"D-136 {name} lacks {c}, which a listed patch adds" for c in patched_classes if c not in classes]
        library = archive.read(LIBRARY) if LIBRARY in names else b""
        problems += [f"D-136 {LIBRARY} lacks the shader {shader}, which a listed patch adds"
                     for shader, words in shaders.items() if not words or words not in library]
        if release:
            for name in names:
                if "/demo/" in f"/{name}" or any(mark in archive.read(name) for mark in DEMO):
                    problems.append(f"D-26 the demo adapter is in a release build: {name}")
        elements = read_manifest(archive.read("AndroidManifest.xml"))
    found_permissions = {a.get("name") for tag, a in elements if tag.startswith("uses-permission") or tag == "permission"}
    package = next((a.get("package") for tag, a in elements if tag == "manifest"), "")
    def full_component(name):
        if not isinstance(name, str) or not name:
            return name
        if name.startswith("."):
            return f"{package}{name}"
        if "." not in name:
            return f"{package}.{name}"
        return name
    found_exported = {
        full_component(a.get("name")) for tag, a in elements
        if tag in ("activity", "activity-alias", "service", "receiver", "provider") and a.get("exported") is True
    }
    hosts = [a for tag, a in elements if tag == "receiver" and full_component(a.get("name")) == WIDGET]
    if len(hosts) != 1 or hosts[0].get("exported") is not False:
        problems.append("D-131 the manifest needs one receiver for the widget, with exported=false")
    found_version = next((a.get("versionName") for tag, a in elements if tag == "manifest"), None)
    for what, found, wanted in (
        ("permissions", found_permissions, permissions), ("exported components", found_exported, exported),
    ):
        if found != wanted:
            problems.append(f"{what} differ from the reviewed manifest: {sorted(map(str, found))}, reviewed {sorted(wanted)}")
    if found_version != version:
        problems.append(f"versionName is {found_version}, pinned {version}")
    return problems


# --- Self-test --------------------------------------------------------------------------------------


def make_dex(classes, strings=()):
    """A dex file with only the tables that read_dex uses."""
    words = [*classes, *strings]
    string_at = 112
    type_at = string_at + 4 * len(words)
    class_at = type_at + 4 * len(classes)
    data_at = class_at + 32 * len(classes)
    data, offsets = b"", []
    for word in words:
        offsets.append(data_at + len(data))
        data += bytes([len(word)]) + word.encode() + b"\0"
    header = bytearray(112)
    header[:8] = b"dex\n035\0"
    struct.pack_into("<4I", header, 56, len(words), string_at, len(classes), type_at)
    struct.pack_into("<2I", header, 96, len(classes), class_at)
    return (bytes(header) + struct.pack(f"<{len(words)}I", *offsets) + struct.pack(f"<{len(classes)}I", *range(len(classes)))
            + b"".join(struct.pack("<I28x", i) for i in range(len(classes))) + data)


def make_manifest(elements, utf8):
    words = sorted({w for tag, a in elements for w in (tag, *a, *(v for v in a.values() if isinstance(v, str)))})
    offsets, data = [], b""
    for word in words:
        offsets.append(len(data))
        if utf8:
            data += bytes([len(word), len(word)]) + word.encode() + b"\0"
        else:
            data += struct.pack("<H", len(word)) + word.encode("utf-16-le") + b"\0\0"
    data += b"\0" * (-len(data) % 4)
    start = 28 + 4 * len(words)
    chunks = struct.pack("<HHI5I", 1, 28, start + len(data), len(words), 0, 0x100 if utf8 else 0, start, 0)
    chunks += struct.pack(f"<{len(words)}I", *offsets) + data
    for tag, attributes in elements:
        body = struct.pack("<IIHHHHHH", 0xFFFFFFFF, words.index(tag), 20, 20, len(attributes), 0, 0, 0)
        for name, value in attributes.items():
            form, number = (0x12, 0xFFFFFFFF * value) if isinstance(value, bool) else (0x03, words.index(value))
            body += struct.pack("<IIIHBBI", 0xFFFFFFFF, words.index(name), 0xFFFFFFFF, 8, 0, form, number)
        chunks += struct.pack("<HHIII", 0x0102, 16, 16 + len(body), 1, 0xFFFFFFFF) + body
    return struct.pack("<HHI", 3, 8, 8 + len(chunks)) + chunks


def self_test():
    hub = "ir.aturzone.openhub.HubActivity"
    base = [("manifest", {"versionName": "0.0.15"}), ("activity", {"name": hub, "exported": True}),
            ("service", {"name": "ir.aturzone.openhub.A", "exported": False}), ("receiver", {"name": WIDGET, "exported": False})]
    own = ["Lir/aturzone/openhub/HubActivity;", "Lorg/bloodlang/ui/BloodView;", f"L{WIDGET.replace('.', '/')};"]

    def run(label, wanted, classes=own, strings=(), elements=base, extra=None, release=False, utf8=False, widget=WIDGET_FILES, shaders=None, patched=()):
        archive = io.BytesIO()
        with zipfile.ZipFile(archive, "w") as out:
            out.writestr("AndroidManifest.xml", make_manifest(elements, utf8))
            out.writestr("classes.dex", make_dex(classes, strings))
            for name, data in {**dict.fromkeys(widget, b"0"), **(extra or {})}.items():
                out.writestr(name, data)
        problems = inspect(archive, release, "0.0.15", set(), {hub}, shaders or {}, patched)
        good = any(wanted in p for p in problems) if wanted else not problems
        return [] if good else [f"{label}: wanted {wanted or 'no problem'}, got {problems}"]

    demo = {LIBRARY: b"..openhub.adapter.demo.."}
    return [
        *run("clean", None), *run("clean, UTF-8 pool", None, utf8=True), *run("demo in debug", None, extra=demo),
        *run("script", "web content", extra={"assets/a.js": b"0"}),
        *run("page", "web content", extra={"assets/a.html": b"0"}),
        *run("WebAssembly", "web content", extra={"assets/a.wasm": b"0"}),
        *run("webkit", "I-1", strings=["Landroid/webkit/WebView;"]),
        *run("foreign class", "I-13", classes=[*own, "Landroidx/core/A;"]),
        *run("second dex", "only classes.dex", extra={"classes2.dex": make_dex(own)}),
        *run("permission", "permissions differ", elements=[*base, ("uses-permission", {"name": "android.permission.INTERNET"})]),
        *run("exported service", "exported components differ", elements=[*base, ("service", {"name": "x.B", "exported": True})]),
        *run("no widget class", "D-131", classes=own[:2]),
        *run("no widget resource", "D-131", widget=WIDGET_FILES[1:]),
        *run("no widget receiver", "D-131", elements=base[:-1]),
        *run("exported widget", "D-131", elements=[*base[:-1], ("receiver", {"name": WIDGET, "exported": True})]),
        *run("version", "versionName", elements=[("manifest", {"versionName": "0.1.0"}), *base[1:]]),
        *run("demo in release", "D-26", extra=demo, release=True),
        *run("patched shader in the library", None, extra={LIBRARY: b"..\3\2\x23\7.."}, shaders={"a_spv.h": b"\3\2\x23\7"}),
        *run("library without the patched shader", "D-136", extra={LIBRARY: b"...."}, shaders={"a_spv.h": b"\3\2\x23\7"}),
        *run("patched shader and no library", "D-136", shaders={"a_spv.h": b"\3\2\x23\7"}),
        *run("patched class", None, patched=own[1:2]),
        *run("no patched class", "D-136", patched=["Lorg/bloodlang/ui/FrameBacklog;"]),
    ]


if __name__ == "__main__":
    arguments = sys.argv[1:]
    if not arguments:
        sys.exit("usage: _apk.py FILE.apk ... | --self-test")
    if arguments == ["--self-test"]:
        failures = self_test()
        print("\n".join(f"apk: self-test: {f}" for f in failures) or "apk: self-test passed")
        sys.exit(1 if failures else 0)
    with open(ROOT / "tools/toolchain.toml", "rb") as pins:
        pinned = tomllib.load(pins)["app"]["version_name"]
    reviewed = reviewed_manifest()
    shaders, classes = added(ROOT)
    failed = False
    for file in arguments:
        issues = inspect(file, file.endswith("-release.apk"), pinned, *reviewed, shaders, classes)
        print("\n".join(f"{file}: {issue}" for issue in issues) or f"{file}: ok")
        failed = failed or bool(issues)
    sys.exit(1 if failed else 0)
