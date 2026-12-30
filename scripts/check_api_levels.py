#!/usr/bin/env python3
"""Fail when compiled classes use a framework API that is missing, or newer than minSdk and not listed.

Usage: check_api_levels.py api-versions.xml classes-dir min-sdk

Only the app's own classes are checked. The vendored BloodView has its own version checks, and ZXing uses no
Android API.

GUARDED lists the newer APIs that the code calls only after a Build.VERSION.SDK_INT check.
"""
import struct
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

GUARDED = {
    # AppLock.protectRecents uses this on Android 13 (API 33) and FLAG_SECURE before.
    "android/app/Activity.setRecentsScreenshotEnabled(Z)V",
    # DownloadSink.SharedDownloads runs only on Android 10 (API 29) and later.
    "android/provider/MediaStore$Downloads",
    "android/provider/MediaStore$Downloads.EXTERNAL_CONTENT_URI",
    # MainActivity.drawBehindBars, padForBars and setLightBars use these on Android 11 (API 30) and later.
    "android/graphics/Insets",
    "android/graphics/Insets.bottom",
    "android/graphics/Insets.left",
    "android/graphics/Insets.right",
    "android/graphics/Insets.top",
    "android/view/Window.setDecorFitsSystemWindows(Z)V",
    "android/view/Window.getInsetsController()Landroid/view/WindowInsetsController;",
    "android/view/WindowInsets$Type",
    "android/view/WindowInsets$Type.displayCutout()I",
    "android/view/WindowInsets$Type.ime()I",
    "android/view/WindowInsets$Type.systemBars()I",
    "android/view/WindowInsetsController",
    "android/view/WindowInsetsController.setSystemBarsAppearance(II)V",
    "android/view/WindowInsets.getInsets(I)Landroid/graphics/Insets;",
    # ShellDock.exclude sets the drawer's gesture exclusion band only on Android 10 (API 29) and later.
    "android/view/View.setSystemGestureExclusionRects(Ljava/util/List;)V",
}
CHECKED = "ir/aturzone/dshremote/"
LIBRARIES = ("com/google/zxing/",)
# javac calls these for lambdas and string concatenation; D8 replaces the calls. build-apk.sh checks the dex file.
REPLACED_BY_D8 = ("java/lang/invoke/LambdaMetafactory", "java/lang/invoke/StringConcatFactory")


def constant_pool(data):
    """Return the constant pool entries that name something, the tag of each, and the offset after the pool."""
    count, = struct.unpack_from(">H", data, 8)
    pool, tags, offset, index = {}, {}, 10, 1
    sizes = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4}
    while index < count:
        tag = data[offset]
        if tag == 1:
            length, = struct.unpack_from(">H", data, offset + 1)
            pool[index] = data[offset + 3:offset + 3 + length].decode("utf-8", "replace")
            offset += 3 + length
        else:
            if tag in (7, 8, 16):
                pool[index] = struct.unpack_from(">H", data, offset + 1)[0]
            elif tag in (9, 10, 11, 12):
                pool[index] = (tag, *struct.unpack_from(">HH", data, offset + 1))
            tags[index] = tag
            offset += 1 + sizes[tag]
        index += 2 if tag in (5, 6) else 1
    return pool, tags, offset


def read_class(path):
    """Return (name, super class and interfaces, referenced classes, referenced members) of a class file."""
    data = path.read_bytes()
    pool, tags, offset = constant_pool(data)
    _, this, parent, interface_count = struct.unpack_from(">HHHH", data, offset)
    interfaces = struct.unpack_from(f">{interface_count}H", data, offset + 8)
    name_of = lambda index: pool[pool[index]]
    classes = {name_of(i) for i, tag in tags.items() if tag == 7}
    members = set()
    for i, tag in tags.items():
        if tag in (9, 10, 11):
            _, owner, name_type = pool[i]
            _, name, descriptor = pool[name_type]
            text = pool[name] if tag == 9 else pool[name] + pool[descriptor]
            members.add((name_of(owner), text, tag == 9))
    return name_of(this), [name_of(parent)] + [name_of(i) for i in interfaces], classes, members


def main():
    versions, classes_dir, min_sdk = sys.argv[1], Path(sys.argv[2]), int(sys.argv[3])
    api = {}
    for node in ElementTree.parse(versions).getroot().iter("class"):
        since = int(node.get("since", "1").split(".")[0])
        members = {(m.get("name"), m.tag == "field"): int(m.get("since", str(since)).split(".")[0])
                   for m in node if m.tag in ("method", "field")}
        parents = [p.get("name") for p in node if p.tag in ("extends", "implements")]
        api[node.get("name")] = (since, members, parents)

    own, uses = {}, {}
    for path in sorted(classes_dir.rglob("*.class")):
        name, parents, classes, members = read_class(path)
        own[name] = parents
        if name.startswith(CHECKED):
            uses[name] = (classes, members)

    def member_level(owner, member):
        """Lowest level that declares the member on the owner or an ancestor; None when it does not exist."""
        if owner in own:
            levels = [member_level(parent, member) for parent in own[owner]]
        elif owner in api:
            since, members, parents = api[owner]
            levels = [max(since, members[member])] if member in members else []
            levels += [member_level(parent, member) for parent in parents]
        else:
            return None
        return min((level for level in levels if level is not None), default=None)

    problems, checked = set(), 0
    for user, (classes, members) in uses.items():
        for name in classes:
            name = name.lstrip("[")
            if name.startswith("L") and name.endswith(";"):
                name = name[1:-1]
            if len(name) == 1 or name in own or name in REPLACED_BY_D8 or name.startswith(LIBRARIES):
                continue
            checked += 1
            level = api[name][0] if name in api else None
            if level is None or level > min_sdk:
                problems.add((name, level, user))
        for owner, text, is_field in members:
            if owner in REPLACED_BY_D8 or owner.startswith(LIBRARIES):
                continue
            if owner in own or owner.startswith("["):
                level = member_level(owner, (text, is_field)) if owner in own else 1
                if level is None:
                    continue  # Declared by the app itself; javac has checked it.
            else:
                level = member_level(owner, (text, is_field))
            checked += 1
            if level is None or level > min_sdk:
                problems.add((f"{owner}.{text}", level, user))

    unlisted = sorted(p for p in problems if p[0] not in GUARDED)
    unused = GUARDED - {name for name, _, _ in problems}
    for name, level, user in unlisted:
        print(f"{user}: {name} " + ("is not an Android API" if level is None else f"needs API {level}"))
    for name in sorted(unused):
        print(f"GUARDED entry is unused: {name}")
    print(f"{checked} framework references checked against API {min_sdk}, "
          f"{len(problems) - len(unlisted)} guarded, {len(unlisted)} problems")
    return 1 if unlisted or unused else 0


if __name__ == "__main__":
    sys.exit(main())
