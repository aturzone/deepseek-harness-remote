#!/usr/bin/env python3
"""Generate core/art_data.blood from assets/art (needs Pillow).

SVG strokes become canvas calls; an icon file may use the absolute path commands M L H V C Z, circles and
rectangles with rounded corners. The whale outline becomes a polyline, and the leaping whale becomes one
character per dot: '.' is empty, otherwise chr(48 + alpha * 7 + radius) with alpha 0..7 and radius 0..6.
"""
import math
import re
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ART = ROOT / "assets/art"
KAPPA = 0.5522847498


def number(value):
    text = f"{value:.4f}".rstrip("0")
    return text + "0" if text.endswith(".") else text


def segments(path):
    """Yield ('M', p), ('L', a, b), ('C', a, c1, c2, b) and ('Z',) for absolute M L H V C Z commands."""
    tokens = re.findall(r"[A-Za-z]|-?\d*\.?\d+", path)
    at = start = (0.0, 0.0)
    index, command = 0, ""
    while index < len(tokens):
        if tokens[index].isalpha():
            command = tokens[index]
            index += 1
        if command == "Z":
            if at != start:
                yield "L", at, start
            yield ("Z",)
            at = start
            continue
        count = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6}[command]
        values = [float(token) for token in tokens[index:index + count]]
        index += count
        if command == "M":
            at = start = tuple(values)
            yield "M", at
            command = "L"
            continue
        if command == "C":
            c1, c2, end = tuple(values[:2]), tuple(values[2:4]), tuple(values[4:])
            yield "C", at, c1, c2, end
        else:
            end = {"L": lambda: tuple(values), "H": lambda: (values[0], at[1]), "V": lambda: (at[0], values[0])}[command]()
            yield "L", at, end
        at = end


def rounded(x, y, w, h, r):
    k = r * (1 - KAPPA)
    return (f"M{x + r} {y}H{x + w - r}C{x + w - k} {y} {x + w} {y + k} {x + w} {y + r}V{y + h - r}"
            f"C{x + w} {y + h - k} {x + w - k} {y + h} {x + w - r} {y + h}H{x + r}"
            f"C{x + k} {y + h} {x} {y + h - k} {x} {y + h - r}V{y + r}C{x} {y + k} {x + k} {y} {x + r} {y}Z")


def attributes(tag):
    return dict(re.findall(r'([\w-]+)="([^"]*)"', tag))


def shapes(name):
    """Return the parts of an icon in the 16 by 16 grid, in drawing order.

    Strokes are ('line', x0, y0, x1, y1), ('curve', x0, y0, ..., x3, y3) and ('ring', x, y, r). Fills are
    ('dot', x, y, r) and ('block', x, y, w, h, r), a rectangle with rounded corners. scripts/make_icons.py
    draws the Android vectors from the same parts.
    """
    svg = (ART / f"{name}.svg").read_text("utf-8")
    ox, oy, side, _ = (float(v) for v in re.search(r'viewBox="([^"]+)"', svg).group(1).split())
    unit = 16 / side
    parts = []

    def points(*values):
        return tuple(v for x, y in values for v in ((x - ox) * unit, (y - oy) * unit))

    for tag in re.findall(r"<(?:path|circle|rect)[^>]*>", svg):
        a = attributes(tag)
        filled = "stroke" not in a
        if tag.startswith("<circle"):
            parts.append(("dot" if filled else "ring", *points((float(a["cx"]), float(a["cy"]))), float(a["r"]) * unit))
            continue
        if tag.startswith("<rect") and filled:
            x, y, w, h, r = (float(a[k]) for k in ("x", "y", "width", "height", "rx"))
            parts.append(("block", *points((x, y)), w * unit, h * unit, r * unit))
            continue
        path = a["d"] if tag.startswith("<path") else rounded(*(float(a[k]) for k in ("x", "y", "width", "height", "rx")))
        if filled:
            # The only filled paths are the dots of the overflow icon.
            xs, ys = zip(*(s[1] for s in segments(path) if s[0] in "LC"))
            parts.append(("dot", *points(((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2)), (max(xs) - min(xs)) / 2 * unit))
            continue
        drawn = [s for s in segments(path) if s[0] in "LC"]
        if len(drawn) == 1 and drawn[0][0] == "L" and "stroke-linecap" not in a:
            # The original has flat ends. The app draws round ones, which reach half a line width further.
            (x0, y0), (x1, y1) = drawn[0][1:]
            length = math.hypot(x1 - x0, y1 - y0)
            half = float(re.search(r'stroke-width="([^"]+)"', svg).group(1)) / 2
            if length <= 2 * half:
                parts.append(("dot", *points(((x0 + x1) / 2, (y0 + y1) / 2)), half * unit))
            else:
                dx, dy = (x1 - x0) * half / length, (y1 - y0) * half / length
                parts.append(("line", *points((x0 + dx, y0 + dy), (x1 - dx, y1 - dy))))
            continue
        for s in drawn:
            # A rectangle whose corners meet has sides without length.
            if s[0] == "L" and math.dist(s[1], s[2]) < 1e-6:
                continue
            parts.append(("line" if s[0] == "L" else "curve", *points(*s[1:])))
    return parts


def icon(name):
    """Return the Blood calls that draw an icon with a `Pen`."""
    return [f"p.{kind}({', '.join(number(v) for v in values)})" for kind, *values in shapes(name)]


def icon_names():
    return sorted(p.stem for p in ART.glob("*.svg") if p.stem != "whale")


def variant(name):
    """Name of the `Icon` variant for assets/art/<name>.svg: new-chat becomes NewChat."""
    return "".join(word.capitalize() for word in name.split("-"))


def flatten(path, tolerance=0.004):
    """Return the path as edges (x0, y0, x1, y1) that stay within the tolerance of the curves."""
    edges = []
    for s in segments(path):
        if s[0] == "L":
            edges.append((*s[1], *s[2]))
        elif s[0] == "C":
            p = s[1:]
            bend = max(abs(p[0][i] - 2 * p[1][i] + p[2][i]) + abs(p[1][i] - 2 * p[2][i] + p[3][i]) for i in (0, 1))
            steps = max(1, min(24, round((bend / tolerance) ** 0.5 * 0.6)))
            last = p[0]
            for n in range(1, steps + 1):
                t, u = n / steps, 1 - n / steps
                point = tuple(u ** 3 * p[0][i] + 3 * u * u * t * p[1][i] + 3 * u * t * t * p[2][i] + t ** 3 * p[3][i]
                              for i in (0, 1))
                edges.append((*last, *point))
                last = point
    return edges


def leap():
    image = Image.open(ART / "leap.png").convert("RGB")
    rows = []
    for y in range(image.height):
        row = ""
        for x in range(image.width):
            radius, alpha, _ = image.getpixel((x, y))
            if radius < 24 or alpha < 16:
                row += "."
                continue
            row += chr(48 + min(7, alpha * 8 // 224) * 7 + max(0, min(6, round((radius - 40) / 10))))
        rows.append(row)
    return image.width, image.height, rows


def main():
    out = ["/// Generated by scripts/gen_art.py from assets/art. Do not edit.", "namespace remote", ""]
    names = icon_names()
    variants = {name: variant(name) for name in names}
    out += ["/// Icons on a 16 by 16 grid.", "@derive(Copy, Eq)", "pub enum Icon { " + ", ".join(variants.values()) + " }", ""]
    out += ["/// Draw an icon with strokes.", "pub fn Icon.paint(icon: Icon, mut p: Pen) {", "    match icon {"]
    for name in names:
        out.append(f"        .{variants[name]} => {{")
        out += [f"            {call}" for call in icon(name)]
        out.append("        }")
    out += ["    }", "}", ""]
    out += ["/// Every icon once.", f"pub const ICONS: [Icon; {len(names)}] = ["]
    out += ["    " + ", ".join(f"Icon.{variants[name]}" for name in names[i:i + 8]) + "," for i in range(0, len(names), 8)]
    out += ["]", ""]

    svg = (ART / "whale.svg").read_text("utf-8")
    edges = flatten(re.search(r' d="([^"]+)"', svg).group(1))
    out += ["/// Size of the whale outline in its own units.", "pub const WHALE_W: f32 = 23.16", "pub const WHALE_H: f32 = 17.04", "",
            "/// Edges of the whale outline: x0, y0, x1, y1.", f"pub const WHALE: [f32; {len(edges) * 4}] = ["]
    out += ["    " + ", ".join(number(v) for v in edge) + "," for edge in edges]
    width, height, rows = leap()
    out += ["]", "", "/// Grid of the leaping whale.", f"pub const LEAP_W: u64 = {width}", f"pub const LEAP_H: u64 = {height}", "",
            f"pub const LEAP: [str; {height}] = ["]
    out += [f'    r"{row}",' for row in rows]
    out += ["]", ""]
    (ROOT / "core/art_data.blood").write_text("\n".join(out), "utf-8")
    print(f"{len(names)} icons, {len(edges)} whale edges, {sum(len(r) - r.count('.') for r in rows)} dots")


if __name__ == "__main__":
    main()
