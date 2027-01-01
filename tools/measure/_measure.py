"""The measurements of PERFORMANCE §7 for M0. Python 3.11+, standard library only (D-27).

    tools/measure/frames scroll|idle|tap   P-5, P-7, P-3
    tools/measure/frames split LOG         P-5 once more and where its time went, from the log that `scroll` keeps
    tools/measure/frames motion            an animation that runs by itself (spike S-1)
    tools/measure/start                    P-1, for information until M1
    tools/measure/size                     P-9, needs no phone
    tools/measure/widget                   P-13, from a killed app and with the app open

A number is printed only when the data for it is complete. Everything else is "not measured", with the reason.
Exit codes: 0 within target, 1 over target, 2 not measured or wrong use.

The phone is reached only through Agent Phone. Its frames are counted by the probe of tools/measure/build, because
Android's own counters are out of reach: Agent Phone opens neither `dumpsys gfxinfo` nor SurfaceFlinger, and gfxinfo
does not see a surface that Blood presents itself.
"""
import argparse
import contextlib
import datetime
import hashlib
import io
import json
import os
import re
import statistics
import subprocess
import sys
import time
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "ir.aturzone.openhub"
ACTIVITY = PACKAGE + "/.HubActivity"
TAG = "OpenHubMeasure"
WIDGET_TAG = "OpenHubWidget"
WIDGET_TRIGGER = PACKAGE + "/.surface.MeasureActivity"
PHONE = os.environ.get("AGENT_PHONE", "/home/atur/Workspace/agent-phone/bin/agent-phone.mjs")

SCROLLED, TOUCHED, WANTS_MORE = 1, 2, 4
VALUES = {"F": 5, "S": 5, "T": 7}  # A frame, and where its time went (S), and its waits (T). Anything else has 2.

TARGET_TAP_MS = 50.0        # P-3
TARGET_OVER_PCT = 1.0       # P-5
TARGET_IDLE_FRAMES = 0      # P-7
TARGET_IDLE_S = 10.0
TARGET_START_MS = 700.0     # P-1
TARGET_WIDGET_MS = 100.0    # P-13
TARGET_SIZE = 6_000_000     # P-9. Decimal megabytes: the stricter way to read "6 MB".


class NotMeasured(Exception):
    """There is no honest number to print."""


# --- The log of the probe ---------------------------------------------------------------------------

LINE = re.compile(
    r"\bv1 pid=(\d+) seq=(\d+) last=([01]) at=(\d+) presents=(\d+) ticks=(\d+) rate=(\d+) lost=(\d+) first=(\d+) \|(.*)$")
FIELDS = ("pid", "seq", "last", "at", "presents", "ticks", "rate", "lost", "first")


def parse(text):
    """Lines of the probe, by sequence number."""
    lines = {}
    for raw in text.splitlines():
        found = LINE.search(raw)
        if not found:
            continue
        line = dict(zip(FIELDS, map(int, found.groups()[:-1])))
        line["records"] = []
        for word in found.group(10).split():
            values = [int(part, 36) for part in word[1:].split(".")]
            if len(values) != VALUES.get(word[0], 2):
                raise NotMeasured(f"line {line['seq']} of the probe is cut off")
            line["records"].append((word[0], *values))
        lines[line["seq"]] = line
    return lines


def complete(lines):
    """The lines in order. One that is missing could have held the slow frames."""
    if not lines:
        raise NotMeasured(f"no line with the tag {TAG}: is the build of tools/measure/build installed and in front?")
    ordered = [lines[seq] for seq in sorted(lines)]
    if len({line["pid"] for line in ordered}) != 1:
        raise NotMeasured("the app was started again during the measurement")
    if ordered[-1]["seq"] - ordered[0]["seq"] + 1 != len(ordered):
        raise NotMeasured("lines of the probe are missing in the log")
    if ordered[-1]["lost"] != ordered[0]["lost"]:
        raise NotMeasured("the probe had more records than room")
    return ordered


def spread(values):
    """Median, 95th percentile and worst."""
    ordered = sorted(values)
    at = max(0, -(-95 * len(ordered) // 100) - 1)
    return [round(statistics.median(ordered), 1), round(ordered[at], 1), round(ordered[-1], 1)]


# --- P-5 --------------------------------------------------------------------------------------------


def scroll(ordered, flings):
    """The same formula as spike S-6, so that the results can be compared:

        over = (late frames + missed vsyncs) / (frames + missed vsyncs)

    late     the time from the vsync to the present, without the waits for the GPU and the display, is over a period
    missed   vsyncs between two frames of one scroll that got no frame

    A slow frame can count twice, so `over` errs towards failing. `missed` alone cannot.
    """
    rates = {line["rate"] for line in ordered}
    if len(rates) != 1 or 0 in rates:
        raise NotMeasured(f"the refresh rate was not steady or not reported: {sorted(rates)} mHz")
    period = 1e9 / rates.pop()
    frames, late, missed, intervals, works, totals, waits = 0, 0, 0, [], [], [], []
    touches, before = 0, None
    for kind, at, *rest in (record for line in ordered for record in line["records"]):
        if kind == "D":
            touches += 1
        if kind != "F":
            continue
        _, done, wait, flags = rest
        if not flags & SCROLLED:
            before = None
            continue
        frames += 1
        work = max(0, done - wait)
        works.append(work)
        totals.append(done)
        waits.append(wait)
        late += work > period
        if before is not None and not flags & TOUCHED:
            gap = at - before
            intervals.append(gap)
            missed += max(0, round(gap / period) - 1)
        before = at
    if flings is not None and touches != flings:
        raise NotMeasured(f"{flings} flings were sent and {touches} arrived")
    if len(intervals) < 100:
        raise NotMeasured(f"only {len(intervals)} intervals between scrolled frames; a result needs 100")
    over = 100 * (late + missed) / (frames + missed)
    return {
        "measure": "P-5", "refresh_hz": round(1e6 / period, 2), "touches": touches, "scrolled_frames": frames,
        "late": late, "missed_vsyncs": missed, "over_pct": round(over, 2),
        "missed_pct": round(100 * missed / (frames + missed), 2),
        "interval_us": spread(intervals), "work_us": spread(works), "total_us": spread(totals), "wait_us": spread(waits),
        "target": f"over_pct <= {TARGET_OVER_PCT}", "within_target": over <= TARGET_OVER_PCT,
    }


def breakdown(ordered):
    """Where the time of the frames of `scroll` went. It explains that number and never replaces it.

    start     from the vsync until the app was called. The thread was busy with something else, mostly with the frame before
    blood     making the frame: app, layout and drawing list. `blood_cpu` is the processor time in it; less than `blood`
              means that the thread was ready and did not run
    host      giving it to Vulkan, without the waits
    scrolled  handling the scrolling since the frame before

    A late frame is counted once: `late_own` when blood and host alone are over a period, else `late_start`. `late_behind`
    are those of `late_start` whose vsync came while the frame before was still being handed over.

    Since wave 10, and left out for an older log:

    main      `main_us`: the part of `start` until the frame began on its thread; the main thread before wave 11, the
              render thread since D-145; the rest is the way to the render thread and its start
    host_cpu  the processor time in `host`
    gpu       waiting until the GPU was done with an older frame
    display   waiting in acquire until the display let go of an image
    present   waiting in present. The reference phone stays there until the GPU is done with the frame before
    ready     being ready without getting a processor, in `blood` and `host`. Left out when the kernel does not tell
    `held` counts the frames that waited for longer than a fifth of a period, for whatever it was.
    """
    period = 1e9 / ordered[0]["rate"] if ordered[0]["rate"] else 0
    records = [record for line in ordered for record in line["records"]]
    parts = {record[1]: record[2:] for record in records if record[0] == "S"}
    columns = {name: [] for name in ("start_us", "blood_us", "blood_cpu_us", "host_us", "scrolled_us")}
    waits = {record[1]: record[2:] for record in records if record[0] == "T"}
    more = {name: [] for name in ("main_us", "host_cpu_us", "gpu_us", "display_us", "present_us", "ready_us")}
    images, held = set(), 0
    own, start, behind, before = 0, 0, 0, None
    for kind, at, *rest in records:
        if kind != "F":
            continue
        late, done, wait, flags = rest
        if not flags & SCROLLED:
            before = None
            continue
        if at not in parts:
            return {}  # A build with the probe of before wave 8.
        blood, cpu, present, scrolled = parts[at]
        host = max(0, present - wait)
        for name, value in zip(columns, (late, blood, cpu, host, scrolled)):
            columns[name].append(value)
        if at in waits:
            host_cpu, gpu, display, ready, main, count = waits[at]
            for name, value in zip(more, (main, host_cpu, gpu, display, max(0, wait - gpu - display))):
                more[name].append(value)
            if ready:
                more["ready_us"].append(ready - 1)
            images.add(count)
            held += wait > period / 5
        if done - wait > period:
            own += blood + host > period
            start += blood + host <= period
            behind += blood + host <= period and before is not None and before > at
        before = at + done
    if not columns["start_us"]:
        return {}
    return {**{name: spread(values) for name, values in columns.items()},
            "late_own": own, "late_start": start, "late_behind": behind,
            **{name: spread(values) for name, values in more.items() if values},
            **({"held": held, "images": sorted(images)} if images else {})}


def motion(ordered):
    """The formula of P-5 for the frames of an animation. A frame belongs to it when the frame before asked for more."""
    rates = {line["rate"] for line in ordered}
    if len(rates) != 1 or 0 in rates:
        raise NotMeasured(f"the refresh rate was not steady or not reported: {sorted(rates)} mHz")
    period = 1e9 / rates.pop()
    late, missed, intervals, works, before = 0, 0, [], [], None
    for kind, at, *rest in (record for line in ordered for record in line["records"]):
        if kind in "ST":
            continue
        if kind != "F":
            raise NotMeasured("the screen was touched")
        _, done, wait, flags = rest
        if before is not None:
            work = max(0, done - wait)
            works.append(work)
            late += work > period
            intervals.append(at - before)
            missed += max(0, round((at - before) / period) - 1)
        before = at if flags & WANTS_MORE else None
    if len(intervals) < 100:
        raise NotMeasured(f"only {len(intervals)} intervals between frames of an animation; a result needs 100")
    over = 100 * (late + missed) / (len(intervals) + missed)
    return {
        "measure": "motion", "refresh_hz": round(1e6 / period, 2), "frames": len(intervals), "late": late,
        "missed_vsyncs": missed, "over_pct": round(over, 2), "interval_us": spread(intervals), "work_us": spread(works),
        "target": f"over_pct <= {TARGET_OVER_PCT}", "within_target": over <= TARGET_OVER_PCT,
    }


# --- P-7 --------------------------------------------------------------------------------------------


def idle(ordered, seconds):
    totals = [line for line in ordered if line["last"]]
    if len(totals) < 2:
        raise NotMeasured("fewer than two reports of the probe")
    window = (totals[-1]["at"] - totals[0]["at"]) / 1e6
    if window < seconds:
        raise NotMeasured(f"the reports cover {window:.1f} s, not {seconds:.0f} s")
    touched = any(record[0] not in VALUES for line in ordered[ordered.index(totals[0]) + 1:] for record in line["records"])
    if touched:
        raise NotMeasured("the screen was touched")
    frames = totals[-1]["presents"] - totals[0]["presents"]
    return {
        "measure": "P-7", "window_s": round(window, 1), "frames": frames,
        "ticks": totals[-1]["ticks"] - totals[0]["ticks"],
        "target": f"{TARGET_IDLE_FRAMES} frames in {TARGET_IDLE_S:.0f} s",
        "within_target": frames <= TARGET_IDLE_FRAMES and window >= TARGET_IDLE_S,
    }


# --- P-3 --------------------------------------------------------------------------------------------


def tap(ordered, count, kind="U"):
    """Input time of Android to the return of vkQueuePresentKHR for the first frame drawn after the input.

    The panel shows it later, by up to two refresh periods. That part is not in the number.
    """
    waiting, taken, unanswered = None, [], 0
    for name, at, *rest in (record for line in ordered for record in line["records"]):
        if name == kind:
            unanswered += waiting is not None
            waiting = at
        elif name == "F" and waiting is not None:
            taken.append((at + rest[1] - waiting) / 1000)
            waiting = None
    unanswered += waiting is not None
    if unanswered:
        raise NotMeasured(f"{unanswered} inputs were followed by no frame: did they hit something that changes?")
    if len(taken) != count:
        raise NotMeasured(f"{count} inputs were sent and {len(taken)} arrived")
    middle = statistics.median(taken)
    return {
        "measure": "P-3", "input": {"U": "finger up", "D": "finger down", "K": "back"}[kind], "taps": len(taken),
        "to_present_ms": spread(taken), "target": f"median <= {TARGET_TAP_MS:.0f} ms",
        "within_target": middle <= TARGET_TAP_MS,
    }


# --- P-1 --------------------------------------------------------------------------------------------


def started(ordered):
    first = ordered[-1]["first"]
    if not first:
        raise NotMeasured("the app showed no frame")
    return first


def starts(values, runs):
    if len(values) != runs or runs < 1:
        raise NotMeasured(f"{len(values)} of {runs} starts gave a time")
    middle = statistics.median(values)
    return {
        "measure": "P-1", "runs": runs, "first_frame_ms": spread(values), "resolution_ms": 10,
        "target": f"median <= {TARGET_START_MS:.0f} ms, gate from M1", "within_target": middle <= TARGET_START_MS,
        "note": "process start to the first frame of any kind, with sample data and not with a cached Hub",
    }


# --- P-9 --------------------------------------------------------------------------------------------


def part(name):
    if name.startswith("lib/"):
        return "native code"
    if name.endswith((".ttf", ".otf")):
        return "fonts"
    if name.endswith(".dex"):
        return "dex"
    if name.startswith("res/") or name in ("resources.arsc", "AndroidManifest.xml"):
        return "resources"
    return "other files"


def size(path):
    data = path.read_bytes() if path.is_file() else None
    if data is None:
        raise NotMeasured(f"{path} does not exist; run tools/build")
    parts = dict.fromkeys(("native code", "fonts", "dex", "resources", "other files"), 0)
    try:
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            entries = archive.infolist()
    except zipfile.BadZipFile as error:
        raise NotMeasured(f"{path} is not an APK: {error}") from error
    for entry in entries:
        parts[part(entry.filename)] += entry.compress_size
    if not parts["native code"] or not parts["dex"]:
        raise NotMeasured(f"{path} holds no app")
    parts["signature, index and padding"] = len(data) - sum(parts.values())
    return {
        "measure": "P-9", "apk": str(path), "sha256": hashlib.sha256(data).hexdigest(), "bytes": len(data),
        "parts": parts, "target": f"<= {TARGET_SIZE} bytes", "within_target": len(data) <= TARGET_SIZE,
    }


# --- P-13 -------------------------------------------------------------------------------------------

SEND = ("batch", "run", "runs", "killed", "pid", "old", "widgets", "gpu", "sent")
DONE = ("batch", "run", "pid", "nth", "clash", "widgets", "updated", "pictures", "gpu", "sent", "forked", "entered", "end")
END = ("batch", "run", "pid", "why")
# From the receiver to the last update, one after the other (tools/measure/_widget_probe.py).
LAPS = ("thread", "sizes", "load", "blood", "data", "text", "paint", "update")
STOPPED = {1: "no Attention widget is on the home screen", 2: "the screen of the trigger left the front",
           3: "the app could not be ended, or was not open"}
TICK_US = 11_000  # Linux counts the start of a process in steps of 10 ms, and two clocks are compared for it.


def words(names):
    return " ".join(rf"{name}=(-?\d+)" for name in names)


WIDGET_LINE = re.compile(r"^\S+ \S+ +(\d+) +\d+ I " + WIDGET_TAG + r" *: w1 (?:"
                         rf"(send) {words(SEND)}|(done) {words(DONE)} laps=(\d+(?:\.\d+){{{len(LAPS) - 1}}})|(end) {words(END)})$")


def widget_lines(text):
    """Every line with the tag, in the order of the log. One that cannot be read ends the measurement."""
    lines = []
    for raw in text.splitlines():
        if WIDGET_TAG not in raw:
            continue
        found = WIDGET_LINE.match(raw.rstrip())
        if not found:
            raise NotMeasured("a line of the widget probe is damaged")
        values = [value for value in found.groups()[1:] if value is not None]
        kind = values.pop(0)
        laps = [int(lap) for lap in values.pop().split(".")] if kind == "done" else []
        line = dict(zip({"send": SEND, "done": DONE, "end": END}[kind], map(int, values)), kind=kind, laps=laps)
        if line["pid"] != int(found[1]):
            raise NotMeasured("a line of the widget probe names another process than the one that wrote it")
        lines.append(line)
    return lines


def widget(lines, batch, runs, killed):
    """From just before the broadcast is sent to the return of the last `updateAppWidget` of that broadcast.

    Everything between is in the number: the queue of Android, and from a killed app the start of its process. What the
    launcher does with the picture is not in it.
    """
    def need(right, reason):
        if not right:
            raise NotMeasured(reason)

    begin = next((i for i, line in enumerate(lines) if line["batch"] == batch), None)
    need(begin is not None, f"no line with the tag {WIDGET_TAG}: is the build of tools/measure/build installed?")
    lines = lines[begin:]
    if lines[-1]["kind"] == "end" and lines[-1]["why"]:
        raise NotMeasured(STOPPED.get(lines[-1]["why"], "the trigger stopped"))
    need([line["kind"] for line in lines] == ["send", "done"] * runs + ["end"]
         and [line["run"] for line in lines] == [run for run in range(1, runs + 1) for _ in "sd"] + [runs]
         and all(line["batch"] == batch for line in lines),
         "lines of the widget probe are missing, doubled or mixed, or something else painted the widget meanwhile")
    sends, dones = lines[:-1:2], lines[1::2]
    trigger, before = lines[-1]["pid"], None
    for send, done in zip(sends, dones):
        run = f"run {send['run']}: "
        need(send["pid"] == trigger != done["pid"] and send["runs"] == runs and send["killed"] == killed, run + "not the run that was asked for")
        need(done["sent"] == send["sent"] and not done["clash"], run + "two broadcasts at the same time")
        need(before is None or (send["old"] == before["pid"] and send["sent"] > before["end"]), run + "the app was started in between")
        need(done["widgets"] == done["updated"] == send["widgets"] > 0 < done["pictures"], run + "not every widget was painted")
        need(send["sent"] <= done["entered"] and done["entered"] + sum(done["laps"]) == done["end"], run + "the times do not add up")
        need(send["gpu"] > 0, run + "the trigger has a window and no GPU file was found, so a zero elsewhere proves nothing")
        need(done["gpu"] >= 0, run + "the open files could not be read")
        if killed:
            need(done["pid"] != send["old"] and done["nth"] == 1 and send["sent"] - TICK_US <= done["forked"] <= done["entered"] + TICK_US,
                 run + "the process was not new")
        else:
            need(done["pid"] == send["old"] and done["forked"] < send["sent"], run + "the app was not open all the time")
            need(done["gpu"] > 0, run + "the app holds no GPU file, so its screen was not open")
        before = done
    need(len({(done["widgets"], done["pictures"]) for done in dones}) == 1, "the widgets changed during the measurement")

    def part(get):
        return spread([get(done) / 1000 for done in dones])

    total = part(lambda done: done["end"] - done["sent"])
    result = {
        "measure": "P-13", "mode": "app killed" if killed else "app open", "runs": runs, "widgets": dones[0]["widgets"],
        "pictures": dones[0]["pictures"], "to_update_ms": total,
    }
    if killed:
        result["from_process_ms"] = part(lambda done: done["end"] - done["forked"])
        result["to_process_ms"] = part(lambda done: max(0, done["forked"] - done["sent"]))
        result["to_receiver_ms"] = part(lambda done: done["entered"] - max(done["forked"], done["sent"]))
    else:
        result["to_receiver_ms"] = part(lambda done: done["entered"] - done["sent"])
    for i, name in enumerate(LAPS):
        result[name + "_ms"] = part(lambda done: done["laps"][i])
    files = [done["gpu"] for done in dones]
    result["gpu_files"] = max(files)
    clean = max(files) == 0 if killed else max(files) == files[0]
    return {
        **result, "target": f"median <= {TARGET_WIDGET_MS:.0f} ms, no GPU context",
        "within_target": statistics.median(done["end"] - done["sent"] for done in dones) <= TARGET_WIDGET_MS * 1000 and clean,
    }


# --- The phone --------------------------------------------------------------------------------------


def phone(*words):
    try:
        done = subprocess.run(["node", PHONE, *map(str, words), "--json"], capture_output=True, text=True, timeout=60)
        answer = json.loads(done.stdout)
    except (OSError, subprocess.TimeoutExpired, json.JSONDecodeError) as error:
        raise NotMeasured(f"Agent Phone gave no answer to `{' '.join(map(str, words[:2]))}`: {error}") from error
    if done.returncode or answer.get("ok") is False:
        raise NotMeasured(f"Agent Phone: {json.dumps(answer)[:400]}")
    return answer


def in_front(package):
    now = phone("intent", "current")
    if now.get("packageName") != package or not now.get("screenOn") or now.get("locked"):
        raise NotMeasured(f"the app is not in front of an unlocked screen: {now.get('activity')}")


def read(lines):
    answer = phone("logs", "logcat", "--tag", TAG, "--lines", "400")
    lines.update(parse(answer.get("output", "")))
    return lines


def newest():
    lines = read({})
    if not lines:
        complete(lines)
    # The log can still hold the lines of an earlier process with higher numbers.
    pid = parse(phone("logs", "logcat", "--tag", TAG, "--lines", "1").get("output", ""))
    line = next(iter(pid.values()), None)
    if line is None:
        complete({})
    return line


class Window:
    """What the probe wrote from now on."""

    def __init__(self, package):
        self.package = package
        in_front(package)
        start = newest()
        self.pid, self.seq, self.lines, self.raw = start["pid"], start["seq"], {}, {}

    def read(self):
        answer = phone("logs", "logcat", "--tag", TAG, "--pid", self.pid, "--lines", "400")
        text = answer.get("output", "")
        self.lines.update({seq: line for seq, line in parse(text).items() if seq > self.seq})
        for raw in text.splitlines():
            found = LINE.search(raw)
            if found and int(found.group(2)) > self.seq:
                self.raw[int(found.group(2))] = raw

    def finish(self):
        time.sleep(2.2)  # The last records are written within a second.
        self.read()
        in_front(self.package)
        return complete(self.lines)


def conditions(name):
    """What PERFORMANCE §7 wants written down, and what of it was not met."""
    info = phone("device", "info")
    package = phone("packages", "info", name)
    battery = info.get("battery") or {}
    warnings = []
    if (battery.get("level") or 0) <= 50:
        warnings.append("battery not above 50%")
    if battery.get("charging") or battery.get("plugged"):
        warnings.append("on a cable; the rule asks for a phone that does not charge")
    if battery.get("temperatureC") is None or battery["temperatureC"] > 38:
        warnings.append("warm, or temperature unknown")
    saver = phone("settings", "get", "global", "low_power").get("value")
    if saver not in ("0", None):
        warnings.append("battery saver is on")
    build = info.get("build") or {}
    return {
        "device": build.get("model"), "codename": build.get("device"), "build": build.get("buildId"),
        "android": (info.get("android") or {}).get("release"), "battery": battery,
        "app": {"package": name, **{key: package.get(key) for key in ("versionName", "versionCode")}}, "provisional": warnings,
    }


# --- Commands ---------------------------------------------------------------------------------------


def run_scroll(options):
    display = phone("device", "info").get("display") or {}
    width, height = display.get("width"), display.get("height")
    if not width or not height:
        raise NotMeasured("the size of the display is unknown")
    x, high, low = width // 2, round(height * 0.32), round(height * 0.74)
    window = Window(options.package)
    for number in range(options.flings):
        # A transcript opens at its end, so the first fling goes back in it.
        ways = (high, low) if number % 2 == 0 else (low, high)
        phone("gesture", "scroll", x, ways[0], x, ways[1], "--ms", options.ms)
        time.sleep(options.rest)
        window.read()
    ordered = window.finish()
    # Kept beside the report, also when it gives no number: another question to the same run needs no second run.
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    Path(options.out).mkdir(parents=True, exist_ok=True)
    (Path(options.out) / f"{stamp}-scroll.log").write_text("\n".join(window.raw[seq] for seq in sorted(window.raw)) + "\n", encoding="utf-8")
    result = scroll(ordered, options.flings)
    result.update(breakdown(ordered))
    return [result]


def run_split(options):
    """The same numbers from a saved log."""
    text = options.log.read_text(encoding="utf-8")
    try:
        text = json.loads(text)["output"]  # As Agent Phone writes it with --json.
    except (ValueError, KeyError, TypeError):
        pass
    ordered = complete(parse(text))
    result = scroll(ordered, None)
    result.update(breakdown(ordered))
    return [result]


def run_idle(options):
    time.sleep(options.settle)
    window = Window(options.package)
    time.sleep(options.seconds + 2)
    return [idle(window.finish(), options.seconds)]


def run_motion(options):
    window = Window(options.package)
    until = time.monotonic() + options.seconds
    while time.monotonic() < until:
        time.sleep(4)
        window.read()
    return [motion(window.finish())]


def run_tap(options):
    window = Window(options.package)
    for _ in range(options.count):
        x, y = options.at
        # A swipe over no distance is a tap that needs no dump of the screen.
        phone("gesture", "scroll", x, y, x, y, "--ms", "40")
        time.sleep(options.rest)
        if options.back:
            phone("key", "KEYCODE_BACK")
            time.sleep(options.rest)
        window.read()
    ordered = window.finish()
    results = [tap(ordered, options.count)]
    if options.back:
        results.append(tap(ordered, options.count, "K"))
    return results


def run_start(options):
    values = []
    for _ in range(options.runs):
        phone("intent", "force-stop", PACKAGE)
        phone("logs", "logcat", "--clear")
        time.sleep(1.5)
        phone("intent", "start", "--component", ACTIVITY)
        time.sleep(5)
        in_front(PACKAGE)
        values.append(started(complete(read({}))))
    return [starts(values, options.runs)]


def run_widget(options):
    results = []
    for killed in {"both": (False, True), "open": (False,), "killed": (True,)}[options.mode]:
        # With the app open its screen stays behind the trigger, which is see-through. Otherwise the launcher does.
        if killed:
            phone("key", "KEYCODE_HOME")
        else:
            phone("intent", "start", "--component", ACTIVITY)
        time.sleep(5)
        now = phone("intent", "current")
        if not now.get("screenOn") or now.get("locked") or (now.get("packageName") == PACKAGE) == killed:
            raise NotMeasured(f"not the right screen in front: {now.get('activity')}")
        phone("logs", "logcat", "--clear")
        batch = time.time_ns() // 1_000_000 % 1_000_000_000 + 1
        phone("intent", "start", "--component", WIDGET_TRIGGER, "--extra-int", f"batch={batch}",
              "--extra-int", f"runs={options.runs}", "--extra-int", f"killed={int(killed)}")
        until = time.monotonic() + 60 + 8 * options.runs
        time.sleep(8 + 4 * options.runs)  # Reading the log is work for the phone, so not before it is over.
        while True:
            time.sleep(3)
            answer = phone("logs", "logcat", "--tag", WIDGET_TAG, "--lines", "400")
            lines = widget_lines(answer.get("output", ""))
            if any(line["kind"] == "end" and line["batch"] == batch for line in lines):
                break
            if time.monotonic() > until:
                raise NotMeasured("the trigger did not come to its end")
        if answer.get("truncated"):
            raise NotMeasured("the log is longer than Agent Phone hands over")
        results.append(widget(lines, batch, options.runs, killed))
    return results


def show(results, facts, name, out):
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%SZ")
    report = {"at": stamp, "conditions": facts, "results": results}
    for result in results:
        print(f"\n{result['measure']}: {'within target' if result['within_target'] else 'OVER TARGET'} ({result['target']})")
        for key, value in result.items():
            if key in ("measure", "target", "within_target"):
                continue
            if isinstance(value, dict):
                for word, number in value.items():
                    print(f"  {word:32}{number:>12,}")
            else:
                note = "   median / p95 / worst" if isinstance(value, list) else ""
                print(f"  {key:18}{' / '.join(map(str, value)) if isinstance(value, list) else value}{note}")
    if facts and facts["provisional"]:
        print("\nProvisional, by the rules of PERFORMANCE §7: " + "; ".join(facts["provisional"]))
    folder = Path(out)
    try:
        folder.mkdir(parents=True, exist_ok=True)
    except OSError as error:
        raise SystemExit(f"error: the report cannot be written to {folder}: {error}") from error
    path = folder / f"{stamp}-{name}.json"
    path.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"\nReport: {path}")
    return 0 if all(result["within_target"] for result in results) else 1


def arguments(tool, words):
    main = argparse.ArgumentParser(prog=f"tools/measure/{tool}")
    main.add_argument("--self-test", action="store_true", help="check the arithmetic on made-up input")
    main.add_argument("--out", default=str(ROOT / "reports/measure"), help="folder of the report")
    if tool == "size":
        main.add_argument("apk", nargs="*", type=Path, help="default: dist/openhub-*-{release,sample}.apk")
    elif tool == "start":
        main.add_argument("--runs", type=int, default=10)
    elif tool == "widget":
        main.add_argument("mode", nargs="?", choices=("both", "open", "killed"), default="both")
        main.add_argument("--runs", type=int, default=20, choices=range(10, 41), metavar="10..40")
    else:
        main.add_argument("--package", default=PACKAGE, help="another app with the probe, such as a spike")
        kinds = main.add_subparsers(dest="kind")
        one = kinds.add_parser("scroll", help="P-5: open the long session first")
        one.add_argument("--flings", type=int, default=10)
        one.add_argument("--ms", type=int, default=120, help="how long the finger moves")
        one.add_argument("--rest", type=float, default=4.0, help="seconds after each fling")
        one = kinds.add_parser("split", help="P-5 and where its time went, from a saved log; no phone")
        one.add_argument("log", type=Path)
        one = kinds.add_parser("idle", help="P-7: open the screen first and do not touch it")
        one.add_argument("--seconds", type=float, default=TARGET_IDLE_S)
        one.add_argument("--settle", type=float, default=3.0)
        one = kinds.add_parser("motion", help="spike S-1: an animation that starts by itself")
        one.add_argument("--seconds", type=float, default=20.0)
        one = kinds.add_parser("tap", help="P-3: a place that changes something each time")
        one.add_argument("--at", type=int, nargs=2, required=True, metavar=("X", "Y"), help="pixels of the screen")
        one.add_argument("--count", type=int, default=20)
        one.add_argument("--rest", type=float, default=1.2)
        one.add_argument("--back", action="store_true", help="go back after each tap and measure that too")
    options = main.parse_args(words)
    if tool == "frames" and not options.kind and not options.self_test:
        main.error("say what to measure: scroll, split, idle, motion or tap")
    return options


def main(tool, words):
    options = arguments(tool, words)
    if options.self_test:
        return self_test()
    try:
        if tool == "size":
            paths = options.apk or [path for kind in ("release", "sample")
                                    for path in sorted((ROOT / "dist").glob(f"openhub-*-{kind}.apk"))]
            if not paths:
                raise NotMeasured("no release or sample APK in dist/; run tools/build")
            return show([size(path) for path in paths], None, "size", options.out)
        if tool == "frames" and options.kind == "split":
            return show(run_split(options), None, "split", options.out)
        facts = conditions(getattr(options, "package", PACKAGE))
        name = options.kind if tool == "frames" else tool
        run = {"start": run_start, "widget": run_widget, "scroll": run_scroll, "idle": run_idle, "motion": run_motion, "tap": run_tap}[name]
        return show(run(options), facts, name, options.out)
    except NotMeasured as reason:
        print(f"not measured: {reason}", file=sys.stderr)
        return 2


# --- Self-test --------------------------------------------------------------------------------------


def digits(value):
    out = ""
    while True:
        value, rest = divmod(value, 36)
        out = "0123456789abcdefghijklmnopqrstuvwxyz"[rest] + out
        if not value:
            return out


def made(records, seq=1, at=1_000_000, presents=0, rate=60000, lost=0, pid=7, first=400, last=1):
    words = "".join(f" {kind}{'.'.join(map(digits, values))}" for kind, *values in records)
    return (f"12-31 10:00:00.000  7  9 I {TAG}: v1 pid={pid} seq={seq} last={last} at={at} presents={presents} "
            f"ticks={presents} rate={rate} lost={lost} first={first} |{words}")


def fling(start, count, step=16_667, work=5_000, wait=2_000):
    out = [("D", start - 40_000, start - 39_000)]
    for number in range(count):
        flags = SCROLLED | (TOUCHED if number == 0 else 0)
        out.append(("F", start + number * step, 900, work + wait, wait, flags))
    return out


def refused(call, *values):
    try:
        call(*values)
    except NotMeasured:
        return True
    return False


def self_test():
    def lines(*texts):
        return complete(parse("\n".join(texts)))

    cases = []

    def case(name, right):
        cases.append(name)
        if not right:
            raise SystemExit(f"self-test failed: {name}")

    smooth = fling(5_000_000, 120)
    even = scroll(lines(made(smooth)), 1)
    case("a steady scroll is within target", even["within_target"] and even["over_pct"] == 0)
    case("the interval is read back", even["interval_us"][0] == 16_667 and even["work_us"][0] == 5_000)
    split = lines(made(smooth[:60], seq=1), made(smooth[60:], seq=2))
    piece = scroll(split, 1)
    case("one second split over several lines reads the same",
         piece["scrolled_frames"] == even["scrolled_frames"] and piece["missed_vsyncs"] == even["missed_vsyncs"] and piece["over_pct"] == even["over_pct"])
    half = scroll(lines(made(fling(5_000_000, 120, step=33_333))), 1)
    case("every second vsync missed is 49.79%", half["missed_vsyncs"] == 119 and half["missed_pct"] == 49.79)
    slow = scroll(lines(made(fling(5_000_000, 120, work=20_000))), 1)
    case("work over a period is late", slow["late"] == 120 and not slow["within_target"])
    gpu = scroll(lines(made(fling(5_000_000, 120, wait=30_000))), 1)
    case("waiting alone is not late", gpu["late"] == 0)
    two = scroll(lines(made(smooth), made(fling(20_000_000, 120), seq=2)), 2)
    case("the rest between two flings is no missed vsync", two["missed_vsyncs"] == 0 and two["touches"] == 2)
    fast = scroll(lines(made(fling(5_000_000, 120, step=8_333), rate=120_000)), 1)
    case("120 Hz has its own period", fast["missed_vsyncs"] == 0 and fast["refresh_hz"] == 120)
    case("a lost fling is refused", refused(scroll, lines(made(smooth)), 2))
    case("too few frames are refused", refused(scroll, lines(made(fling(5_000_000, 50))), 1))
    case("an unknown rate is refused", refused(scroll, lines(made(smooth, rate=0)), 1))
    case("a rate that changed is refused",
         refused(scroll, lines(made(smooth), made(smooth, seq=2, rate=120_000)), 2))
    case("no data is refused", refused(lines, "nothing here"))
    case("a hole in the log is refused", refused(lines, made([]), made([], seq=3)))
    case("lost records are refused", refused(lines, made([]), made([], seq=2, lost=4)))
    case("a second process is refused", refused(lines, made([]), made([], seq=2, pid=8)))
    case("a line that is cut off is refused", refused(parse, made([("F", 1, 2, 3, 4, 5)])[:-4]))

    def parted(count, start, blood, host, wait, step=16_667):
        out = [("D", 4_960_000, 4_961_000)]
        for number in range(count):
            at = 5_000_000 + number * step
            out += [("F", at, start, start + blood + host + wait, wait, SCROLLED),
                    ("S", at, blood, blood // 2, host + wait, 40)]
        return lines(made(out))

    calm = breakdown(parted(120, 900, 3_000, 2_000, 4_000))
    case("the parts of a frame are read back", calm["start_us"][0] == 900 and calm["blood_us"][0] == 3_000
         and calm["blood_cpu_us"][0] == 1_500 and calm["host_us"][0] == 2_000 and calm["scrolled_us"][0] == 40)
    case("a frame in time is not late in any part", (calm["late_own"], calm["late_start"]) == (0, 0))
    case("the parts change nothing in P-5", scroll(parted(120, 900, 3_000, 2_000, 4_000), 1)["over_pct"] == 0)
    heavy = breakdown(parted(120, 900, 15_000, 3_000, 0))
    case("own work over a period is own", (heavy["late_own"], heavy["late_start"]) == (120, 0))
    held = breakdown(parted(120, 9_000, 6_000, 4_000, 3_000))
    case("a late start behind the frame before is told from own work",
         (held["late_own"], held["late_start"], held["late_behind"]) == (0, 120, 119))
    case("a log without the parts says nothing about them", breakdown(lines(made(smooth))) == {})
    waiting = parted(120, 900, 3_000, 2_000, 4_000)
    for line in waiting:
        line["records"] += [("T", record[1], 1_500, 300, 3_500, 201, 600, 4) for record in line["records"] if record[0] == "F"]
    told = breakdown(lines(made([record for line in waiting for record in line["records"]])))
    case("the waits of a frame are read back", [told[name][0] for name in ("main_us", "host_cpu_us", "gpu_us", "display_us",
         "present_us", "ready_us")] == [600, 1_500, 300, 3_500, 200, 200] and told["held"] == 120 and told["images"] == [4])
    case("the waits change nothing in P-5", scroll(waiting, 1) == scroll(parted(120, 900, 3_000, 2_000, 4_000), 1))
    case("a log without the waits says nothing about them", "held" not in calm and "display_us" not in calm)
    untold = breakdown([{**line, "records": [(*r[:5], 0, *r[6:]) if r[0] == "T" else r for r in line["records"]]}
                        for line in waiting])
    case("an unknown wait for a processor is left out", "ready_us" not in untold and untold["held"] == 120)
    case("a wait that is cut off is refused", refused(parse, made([("T", 1, 2, 3, 4, 5, 6, 7)])[:-2]))
    case("a part that is cut off is refused", refused(parse, made([("S", 1, 2, 3, 4, 5)])[:-4]))

    def moved(step=16_667, count=30, runs=5):
        return [("F", 5_000_000 + run * 2_000_000 + number * step, 900, 5_000, 2_000, WANTS_MORE if number < count - 1 else 0)
                for run in range(runs) for number in range(count)]

    turn = motion(lines(made(moved())))
    case("an animation is within target, and the rest between two is not counted",
         turn["within_target"] and turn["frames"] == 145 and turn["missed_vsyncs"] == 0)
    case("an animation at half the rate is over target", motion(lines(made(moved(step=33_333))))["missed_vsyncs"] == 145)
    case("a short animation is refused", refused(motion, lines(made(moved(runs=2)))))
    case("a touched animation is refused", refused(motion, lines(made(moved() + [("D", 9, 9)]))))

    calm = [made([], seq=n, at=n * 1_000_000, presents=9) for n in range(1, 13)]
    quiet = idle(lines(*calm), 10)
    case("no frame in 11 s", quiet["frames"] == 0 and quiet["within_target"] and quiet["window_s"] == 11)
    busy = idle(lines(*calm[:-1], made([("F", 1, 1, 1, 1, 0)], seq=12, at=12_000_000, presents=10)), 10)
    case("one frame is over target", busy["frames"] == 1 and not busy["within_target"])
    case("a short window is refused", refused(idle, lines(*calm[:5]), 10))
    case("a touch during the rest is refused",
         refused(idle, lines(*calm[:-1], made([("D", 1, 1)], seq=12, at=12_000_000, presents=9)), 10))
    short = idle(lines(*calm[:7]), 5)
    case("a window below 10 s is no pass", not short["within_target"])

    def taps(count, delay):
        out = []
        for number in range(count):
            begun = 5_000_000 + number * 1_000_000
            out += [("D", begun, begun + 500), ("F", begun + 9_000, 500, 5_000, 0, TOUCHED),
                    ("U", begun + 40_000, begun + 40_500), ("F", begun + 40_000 + delay, 500, 5_000, 0, 0)]
        return out

    quick = tap(lines(made(taps(20, 15_000))), 20)
    case("finger up to present", quick["to_present_ms"] == [20.0, 20.0, 20.0] and quick["within_target"])
    case("finger down to present", tap(lines(made(taps(20, 15_000))), 20, "D")["to_present_ms"][0] == 14.0)
    case("a slow tap is over target", not tap(lines(made(taps(20, 60_000))), 20)["within_target"])
    case("a missing tap is refused", refused(tap, lines(made(taps(19, 15_000))), 20))
    case("a tap that changes nothing is refused", refused(tap, lines(made([("U", 1, 2)])), 1))

    case("first frame", started(lines(made([], first=412))) == 412)
    case("a start without a frame is refused", refused(started, lines(made([], first=0))))
    case("ten starts", starts([400] * 9 + [900], 10)["first_frame_ms"] == [400.0, 900, 900])
    case("a missing start is refused", refused(starts, [400] * 9, 10))

    # P-13: what the trigger and the painting process write, in the order of the log.
    def painted(killed=True, runs=3, over=0, **other):
        """A good batch. `other` changes fields of the second paint."""
        out, old = [], 0 if killed else 500
        for run in range(1, runs + 1):
            sent, pid = 10_000_000 + run * 4_000_000, 500 + run if killed else 500
            laps = [200, 1_500, 15_000 if killed else 2, 4_000, 6_000, 9_000, 12_000, 2_000 + over]
            entered = sent + (60_000 if killed else 1_500)
            done = {"batch": 9, "run": run, "pid": pid, "nth": 1 if killed else run + 1, "clash": 0, "widgets": 1,
                    "updated": 1, "pictures": 1, "gpu": 0 if killed else 1, "sent": sent,
                    "forked": sent + 15_000 if killed else 1_000_000, "entered": entered, "end": entered + sum(laps)}
            done.update(other if run == 2 else {})
            out.append(f"01-01 10:00:00.000   90   91 I {WIDGET_TAG}: w1 send batch=9 run={run} runs={runs} "
                       f"killed={int(killed)} pid=90 old={old} widgets=1 gpu=1 sent={sent}")
            out.append(f"01-01 10:00:00.100  {done['pid']}  600 I {WIDGET_TAG}: w1 done "
                       + " ".join(f"{key}={value}" for key, value in done.items()) + " laps=" + ".".join(map(str, laps)))
            old = pid
        return out + [f"01-01 10:00:09.000   90   91 I {WIDGET_TAG}: w1 end batch=9 run={runs} pid=90 why=0"]

    def repaint(log, killed=True, runs=3, batch=9):
        return widget(widget_lines("\n".join(log)), batch, runs, killed)

    def unpainted(log, **options):
        return refused(lambda: repaint(log, **options))

    cold, warm = repaint(painted()), repaint(painted(False), killed=False)
    case("a repaint from a killed app, from the broadcast to the last update",
         cold["to_update_ms"] == [109.7] * 3 and cold["from_process_ms"] == [94.7] * 3)
    case("a repaint of 109.7 ms is over target", not cold["within_target"])
    case("a repaint with the app open is within target", warm["within_target"] and warm["to_update_ms"] == [36.2] * 3)
    case("the parts are read back", cold["load_ms"] == [15] * 3 and cold["text_ms"] == [9] * 3 and cold["update_ms"] == [2] * 3)
    case("a slow update is over target", not repaint(painted(False, over=70_000), killed=False)["within_target"])
    good = painted()
    case("lines of an earlier batch do not count",
         repaint([line.replace("batch=9", "batch=8") for line in good] + good)["runs"] == 3)
    case("no widget line is refused", unpainted([]))
    for number, name in enumerate(("send", "done", "send", "done", "send", "done", "end")):
        case(f"without line {number + 1}, a {name}, it is refused", unpainted(good[:number] + good[number + 1:]))
    case("a line twice is refused", unpainted(good[:2] + good[1:]))
    case("two lines in the wrong order are refused", unpainted([*good[:2], good[3], good[2], *good[4:]]))
    case("two updates at the same time are refused", unpainted([good[0], good[2], good[1], *good[3:]]))
    case("a line that is cut off is refused", unpainted([*good[:3], good[3][:-3], *good[4:]])
         and unpainted([*good[:3], good[3][:60], *good[4:]]))
    case("another number of runs is refused", unpainted(good, runs=4))
    case("the other kind of run is refused", unpainted(good, killed=False))
    case("a batch that stopped early is refused", unpainted([*good[:-1], good[-1].replace("why=0", "why=2")]))
    case("a line of another process is refused", unpainted([*good[:3], good[3].replace("  502  ", "  777  "), *good[4:]]))
    for name, other in (
            ("a process that is not new", {"pid": 501}), ("the process of the trigger", {"pid": 90}),
            ("a second paint of the process", {"nth": 2}), ("a process from before the broadcast", {"forked": 17_900_000}),
            ("a paint that nobody asked for", {"batch": 0, "run": 0}), ("two broadcasts at once", {"clash": 1}),
            ("a widget that was not painted", {"updated": 0}), ("another number of widgets", {"widgets": 2, "updated": 2}),
            ("another number of pictures", {"pictures": 2}), ("another time of sending", {"sent": 17_999_999}),
            ("an end before the last part", {"end": 18_000_000}), ("unknown GPU files", {"gpu": -1})):
        case(f"{name} is refused", unpainted(painted(**other)))
    case("a new process with the app open is refused", unpainted(painted(False, pid=501), killed=False))
    case("an app without a view is refused", unpainted(painted(False, gpu=0), killed=False))
    case("a blind search for GPU files is refused", unpainted([line.replace("gpu=1 sent", "gpu=0 sent") for line in good]))
    case("a GPU file in a killed app is over target", repaint(painted(gpu=1))["gpu_files"] == 1
         and not repaint(painted(gpu=1))["within_target"])
    case("a GPU file more with the app open is over target", not repaint(painted(False, gpu=2), killed=False)["within_target"])

    import tempfile
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "a.apk"
        with zipfile.ZipFile(path, "w") as archive:
            for name, length in (("lib/arm64-v8a/x.so", 500), ("classes.dex", 300), ("assets/fonts/a.ttf", 200),
                                 ("res/a.xml", 100), ("assets/licenses/a.txt", 50)):
                archive.writestr(name, b"x" * length)
        found = size(path)
        case("the parts of an APK add up", sum(found["parts"].values()) == found["bytes"] == path.stat().st_size)
        case("each part is found", [found["parts"][key] for key in
                                    ("native code", "dex", "fonts", "resources", "other files")] == [500, 300, 200, 100, 50])
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("lib/arm64-v8a/x.so", b"x" * TARGET_SIZE)
            archive.writestr("classes.dex", b"x")
        case("6 MB and a little is over target", not size(path)["within_target"])
        path.write_bytes(b"no zip")
        case("a file that is no APK is refused", refused(size, path))
        case("a missing APK is refused", refused(size, Path(folder) / "b.apk"))
        with contextlib.redirect_stdout(io.StringIO()):
            case("the exit code says over target", show([busy], None, "idle", folder) == 1)
            case("the exit code says within target", show([quiet], None, "idle", folder) == 0)
    print(f"tools/measure: {len(cases)} self-tests passed")
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("frames", "start", "size", "widget"):
        raise SystemExit("run tools/measure/frames, start, size or widget")
    sys.exit(main(sys.argv[1], sys.argv[2:]))
