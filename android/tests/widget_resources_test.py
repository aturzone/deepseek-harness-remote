#!/usr/bin/env python3
"""Check the manifest entries and the resources of the home-screen widgets.

aapt2 finds missing resources. This finds what Android would only report on a phone: a view that RemoteViews
refuses, a widget without its update filter, or sample text on the home screen. Needs only Python.
"""
import re
import struct
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

ANDROID = "{http://schemas.android.com/apk/res/android}"
UPDATE = "android.appwidget.action.APPWIDGET_UPDATE"
WIDGETS = ("server", "recent", "actions")
# The part of the list in the RemoteViews documentation that Android 9 also has.
REMOTE_VIEWS = {"FrameLayout", "GridLayout", "LinearLayout", "RelativeLayout", "AnalogClock", "Button", "Chronometer",
                "ImageButton", "ImageView", "ProgressBar", "TextView", "ViewFlipper", "ListView", "GridView", "StackView"}
# Smallest time between updates that Android keeps.
UPDATE_PERIOD_MS = 1_800_000


def dp(value):
    match = re.fullmatch(r"(\d+)dp", value or "")
    return int(match.group(1)) if match else -1


def manifest_problems(manifest):
    """Problems of the four widget receivers in the text of AndroidManifest.xml."""
    root = ElementTree.fromstring(manifest)
    receivers = {r.get(ANDROID + "name"): r for r in root.iter("receiver")}
    expected = {".Widget" + w.capitalize(): w for w in WIDGETS}
    problems = []
    if set(receivers) != set(expected) | {".WidgetRefresh"}:
        problems.append(f"receivers are {sorted(receivers)}")
    for name, receiver in receivers.items():
        if receiver.get(ANDROID + "exported") != "false":
            problems.append(f"{name} must say exported=false")
        widget = expected.get(name)
        actions = [a.get(ANDROID + "name") for a in receiver.iter("action")]
        if widget is None:
            if actions:
                problems.append(f"{name} must have no intent filter")
            continue
        if actions != [UPDATE]:
            problems.append(f"{name} has the actions {actions}")
        if receiver.get(ANDROID + "label") != f"@string/widget_{widget}_label":
            problems.append(f"{name} has the wrong label")
        meta = {m.get(ANDROID + "name"): m.get(ANDROID + "resource") for m in receiver.iter("meta-data")}
        if meta != {"android.appwidget.provider": f"@xml/widget_{widget}_info"}:
            problems.append(f"{name} has the meta-data {meta}")
    return problems


def info_problems(widget, text):
    """Problems of one res/xml/widget_*_info.xml."""
    info = ElementTree.fromstring(text)
    problems = []
    layout = "widget_server_default" if widget == "server" else "widget_" + widget
    for key, value in {
        "description": f"@string/widget_{widget}_description",
        "initialLayout": "@layout/widget_loading",
        "previewImage": f"@drawable/widget_preview_{widget}",
        "previewLayout": "@layout/" + layout,
        "resizeMode": "horizontal|vertical",
        "widgetCategory": "home_screen",
    }.items():
        if info.get(ANDROID + key) != value:
            problems.append(f"{widget}: {key} is {info.get(ANDROID + key)}")
    if int(info.get(ANDROID + "updatePeriodMillis", "0")) < UPDATE_PERIOD_MS:
        problems.append(f"{widget}: Android does not update more often than every 30 minutes")
    if info.get(ANDROID + "configure") is not None:
        problems.append(f"{widget}: there is no screen to configure a widget")
    for side in ("Width", "Height"):
        smallest, normal, largest = (dp(info.get(ANDROID + k + side)) for k in ("minResize", "min", "maxResize"))
        if not 0 < smallest <= normal <= largest:
            problems.append(f"{widget}: sizes {smallest}, {normal}, {largest} of {side} are out of order")
    return problems


def layout_problems(name, text):
    """Problems of one res/layout/widget_*.xml."""
    root = ElementTree.fromstring(text)
    problems = [f"{name}: RemoteViews refuses {node.tag}" for node in root.iter() if node.tag not in REMOTE_VIEWS]
    ids = [node.get(ANDROID + "id") for node in root.iter() if node.get(ANDROID + "id")]
    if len(ids) != len(set(ids)):
        problems.append(f"{name}: an id is used twice")
    if name == "widget_loading" and "sample" in text.split("-->")[-1]:
        problems.append(f"{name}: it is shown on the home screen and must have no sample data")
    for node in root.iter():
        if node.tag == "ImageView" and node.get(ANDROID + "contentDescription") is None \
                and node.get(ANDROID + "importantForAccessibility") != "no":
            problems.append(f"{name}: {node.get(ANDROID + 'id')} has no content description")
        for key in ("text", "contentDescription"):
            value = node.get(ANDROID + key)
            if value and not value.startswith("@string/"):
                problems.append(f"{name}: the text {value!r} is not a resource")
    return problems


def unused(res, sources):
    """Widget resources that nothing refers to."""
    texts = {path: path.read_text(encoding="utf-8") for path in [*res.rglob("*.xml"), *sources]}
    names = {(path.parent.name.split("-")[0], path.stem): path for path in res.rglob("widget_*.*")
             if not path.parent.name.startswith("values")}
    for path in (res / "values").glob("*.xml"):
        for node in ElementTree.parse(path).getroot():
            if node.get("name", "").startswith("widget_"):
                names[(node.tag, node.get("name"))] = None
    problems = []
    for (kind, name), own in names.items():
        used = re.compile(rf"(@{kind}/|R\.{kind}\.){name}\b")
        if not any(used.search(text) for path, text in texts.items() if path != own):
            problems.append(f"{kind}/{name} is not used")
    return problems


def activity_problems(manifest):
    """MainActivity is the one activity for other apps: the launcher, and plain text that is shared."""
    name = "{http://schemas.android.com/apk/res/android}"
    problems = []
    for activity in ElementTree.fromstring(manifest).iter("activity"):
        filters = sorted((sorted(item.get(name + "name").split(".")[-1] for item in found if item.tag != "data"),
                          [dict(data.attrib) for data in found.iter("data")]) for found in activity.iter("intent-filter"))
        main = activity.get(name + "name") == ".MainActivity"
        wanted = [(["DEFAULT", "SEND"], [{name + "mimeType": "text/plain"}]), (["LAUNCHER", "MAIN"], [])] if main else []
        if filters != wanted:
            problems.append(f"{activity.get(name + 'name')} has other intent filters: {filters}")
        if activity.get(name + "exported") != ("true" if main else "false"):
            problems.append(f"{activity.get(name + 'name')} has the wrong value for exported")
        if main and activity.get(name + "launchMode") != "singleTask":
            problems.append("a shared text must reach the open MainActivity")
    return problems


def png_size(path):
    head = path.read_bytes()[:24]
    return struct.unpack(">II", head[16:24]) if head[:8] == b"\x89PNG\r\n\x1a\n" else None


def main():
    android = Path(__file__).resolve().parent.parent
    res = android / "res"
    manifest = (android / "AndroidManifest.xml").read_text(encoding="utf-8")
    problems = manifest_problems(manifest) + activity_problems(manifest)
    for widget in WIDGETS:
        problems += info_problems(widget, (res / f"xml/widget_{widget}_info.xml").read_text(encoding="utf-8"))
        if png_size(res / f"drawable-nodpi/widget_preview_{widget}.png") is None:
            problems.append(f"{widget}: the preview is not a PNG file")
    layouts = sorted((res / "layout").glob("widget_*.xml"))
    for path in layouts:
        problems += layout_problems(path.stem, path.read_text(encoding="utf-8"))
    problems += unused(res, [android / "AndroidManifest.xml", *(android / "java").rglob("*.java")])

    # Each check must also refuse a wrong input.
    loading = (res / "layout/widget_loading.xml").read_text(encoding="utf-8")
    info = (res / "xml/widget_server_info.xml").read_text(encoding="utf-8")
    for label, found in {
        "an exported receiver": manifest_problems(manifest.replace('exported="false"', 'exported="true"')),
        "a missing update filter": manifest_problems(manifest.replace(UPDATE, "other")),
        "a share filter for every type": activity_problems(manifest.replace("text/plain", "*/*")),
        "a link from the browser": activity_problems(manifest.replace(
            'category.DEFAULT" />', 'category.DEFAULT" /><category android:name="android.intent.category.BROWSABLE" />')),
        "a second exported activity": activity_problems(manifest.replace('exported="false"', 'exported="true"')),
        "a second MainActivity": activity_problems(manifest.replace("singleTask", "standard")),
        "a short update period": info_problems("server", info.replace('"1800000"', '"60000"')),
        "a view outside the list": layout_problems("widget_loading", loading.replace("TextView", "View")),
        "sample text while loading": layout_problems("widget_loading", loading.replace(
            "@string/widget_loading", "@string/widget_sample_server")),
    }.items():
        if not found:
            problems.append(f"the check does not find {label}")

    for problem in problems:
        print("error:", problem, file=sys.stderr)
    if problems:
        return 1
    print(f"ok: 4 receivers, {len(WIDGETS)} widgets, {len(layouts)} layouts")
    return 0


if __name__ == "__main__":
    sys.exit(main())
