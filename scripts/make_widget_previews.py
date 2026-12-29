#!/usr/bin/env python3
"""Regenerate the widget picker previews in android/res/drawable-nodpi (needs Pillow, no network)."""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "android" / "res" / "drawable-nodpi"

SURFACE = "#212123"
BACKGROUND = "#151517"
LABEL_1 = "#F9FAFB"
LABEL_2 = "#CFD3D6"
LABEL_3 = "#ADB2B8"
LABEL_DIM = "#43454A"
SUCCESS = "#4ED17E"
DANGER = "#F25A5A"
WARN = "#F7AD31"
IDLE = "#545557"
TILE = "#2C2C2E"

SCALE = 2


def rgb(color):
    color = color.lstrip("#")
    return tuple(int(color[i:i + 2], 16) for i in (0, 2, 4))


def blend(top, bottom, alpha):
    a = rgb(top)
    b = rgb(bottom)
    return tuple(round(a[i] * alpha + b[i] * (1.0 - alpha)) for i in range(3))


def font(size, bold=False):
    candidates = [
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold
        else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
        "/usr/share/fonts/truetype/liberation2/LiberationSans-Bold.ttf" if bold
        else "/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf",
        "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf" if bold
        else "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf",
    ]
    for path in candidates:
        if Path(path).is_file():
            return ImageFont.truetype(path, size)
    return ImageFont.load_default()


def mark_dots(address):
    mask = 0xFFFFFFFF

    def scramble(value):
        x = value & mask
        x ^= x >> 16
        x = (x * 0x85EBCA6B) & mask
        x ^= x >> 13
        x = (x * 0xC2B2AE35) & mask
        x ^= x >> 16
        return x & mask

    def level(bits, cell):
        value = (bits >> (cell * 2)) & 3
        return 2 if value == 3 else 1 if value == 2 else 0

    h = 0x811C9DC5
    for byte in address.encode("utf-8"):
        h = ((h ^ byte) * 16777619) & mask
    bits = scramble(h)
    for _ in range(16):
        lit = sum(1 for cell in range(15) if level(bits, cell) > 0)
        if 5 <= lit <= 10:
            break
        bits = scramble((bits + 0x9E3779B9) & mask)
    out = []
    for row in range(5):
        for col in range(5):
            source = col if col < 3 else 5 - 1 - col
            out.append(level(bits, row * 3 + source))
    return out


class Canvas:
    def __init__(self, width, height):
        self.width = width
        self.height = height
        self.image = Image.new("RGBA", (width * SCALE, height * SCALE), (0, 0, 0, 0))
        self.draw = ImageDraw.Draw(self.image)

    def s(self, value):
        return round(value * SCALE)

    def rounded(self, x0, y0, x1, y1, radius, fill, outline=None, width=1):
        self.draw.rounded_rectangle(
            (self.s(x0), self.s(y0), self.s(x1), self.s(y1)),
            radius=self.s(radius),
            fill=fill,
            outline=outline,
            width=max(1, self.s(width)),
        )

    def rect(self, x0, y0, x1, y1, fill):
        self.draw.rectangle((self.s(x0), self.s(y0), self.s(x1), self.s(y1)), fill=fill)

    def text(self, x, y, value, size, color, bold=False, anchor="lm"):
        self.draw.text((self.s(x), self.s(y)), value, font=font(self.s(size), bold),
                       fill=rgb(color), anchor=anchor)

    def dot(self, cx, cy, radius, color, width=None):
        box = (self.s(cx - radius), self.s(cy - radius), self.s(cx + radius), self.s(cy + radius))
        if width is None:
            self.draw.ellipse(box, fill=rgb(color))
        else:
            self.draw.ellipse(box, outline=rgb(color), width=max(1, self.s(width)))

    def line(self, x0, y0, x1, y1, color, width):
        self.draw.line((self.s(x0), self.s(y0), self.s(x1), self.s(y1)), fill=rgb(color),
                       width=max(1, self.s(width)), joint="curve")

    def mark(self, x, y, size, address):
        self.rounded(x, y, x + size, y + size, size * 0.28, rgb(TILE),
                     blend(LABEL_1, SURFACE, 0.08), 1)
        cell = size / 5.0
        dots = mark_dots(address)
        colors = (LABEL_DIM, LABEL_3, LABEL_1)
        radii = (0.12, 0.24, 0.37)
        for i, level in enumerate(dots):
            cx = x + (i % 5 + 0.5) * cell
            cy = y + (i // 5 + 0.5) * cell
            self.dot(cx, cy, radii[level] * cell, colors[level])

    def save(self, name):
        OUT.mkdir(parents=True, exist_ok=True)
        result = self.image.resize((self.width, self.height), Image.LANCZOS)
        result.save(OUT / name, "PNG", optimize=True)


def widget_frame(canvas):
    canvas.rounded(4, 4, canvas.width - 4, canvas.height - 4, 20, rgb(SURFACE),
                   blend(LABEL_1, SURFACE, 0.06), 1)


def draw_server():
    c = Canvas(512, 512)
    widget_frame(c)
    pad = 52
    c.mark(pad, pad, 150, "https://dsh.example.com")
    text_x = pad + 150 + 36
    c.text(text_x, pad + 28, "Workstation", 38, LABEL_1, bold=True)
    c.dot(text_x + 10, pad + 88, 8, SUCCESS)
    c.text(text_x + 28, pad + 88, "Online", 34, LABEL_2)
    input_y = pad + 190
    c.dot(pad + 9, input_y, 8, WARN)
    c.text(pad + 30, input_y, "1 needs input", 36, WARN, bold=True)
    counts_y = input_y + 56
    c.text(pad, counts_y, "2 running · 3 unread", 36, LABEL_2)
    c.text(pad, counts_y + 56, "Updated 14:32", 34, LABEL_3)
    c.save("widget_preview_server.png")


def draw_recent():
    c = Canvas(800, 400)
    widget_frame(c)
    pad = 34
    c.mark(pad, pad, 54, "https://dsh.example.com")
    c.text(pad + 70, pad + 18, "Workstation", 42, LABEL_1, bold=True)
    c.dot(510, pad + 27, 8, SUCCESS)
    c.text(532, pad + 27, "Updated 14:32", 30, LABEL_3)
    hairline_y = pad + 74
    c.rect(pad, hairline_y, c.width - pad, hairline_y + 1, blend(LABEL_1, SURFACE, 0.06))
    rows = [
        (WARN, "Fix login redirect", "api", "14:02", None),
        (LABEL_3, "Drawer spec", "dsh", "now", "ring"),
        (SUCCESS, "Release notes", "docs", "Mon", None),
    ]
    first = hairline_y + 24
    row_height = (c.height - pad - first) / 3.0
    for index, (color, title, workspace, time, style) in enumerate(rows):
        y = first + row_height * index + row_height / 2
        if style == "ring":
            c.dot(pad + 13, y, 10, color, width=3)
        else:
            c.dot(pad + 13, y, 8, color)
        c.text(pad + 40, y, title, 36, LABEL_1)
        c.text(520, y, workspace, 32, LABEL_3)
        c.text(c.width - pad, y, time, 32, LABEL_3, anchor="rm")
    c.save("widget_preview_recent.png")


def icon_plus(c, cx, cy):
    c.line(cx - 16, cy, cx + 16, cy, LABEL_1, 5)
    c.line(cx, cy - 16, cx, cy + 16, LABEL_1, 5)


def icon_search(c, cx, cy):
    c.dot(cx - 4, cy - 4, 13, LABEL_1, width=5)
    c.line(cx + 7, cy + 7, cx + 20, cy + 20, LABEL_1, 5)


def icon_mic(c, cx, cy):
    c.rounded(cx - 8, cy - 22, cx + 8, cy + 4, 8, rgb(LABEL_1))
    c.draw.arc((c.s(cx - 17), c.s(cy - 10), c.s(cx + 17), c.s(cy + 20)),
               start=0, end=180, fill=rgb(LABEL_1), width=c.s(4))
    c.line(cx, cy + 20, cx, cy + 30, LABEL_1, 4)
    c.line(cx - 12, cy + 30, cx + 12, cy + 30, LABEL_1, 4)


def icon_scan(c, cx, cy):
    for sx in (-1, 1):
        for sy in (-1, 1):
            x = cx + sx * 19
            y = cy + sy * 19
            c.line(x, y, x - sx * 11, y, LABEL_1, 4)
            c.line(x, y, x, y - sy * 11, LABEL_1, 4)
    for dx, dy in ((-8, -8), (2, -8), (-8, 2), (2, 2)):
        c.rect(cx + dx, cy + dy, cx + dx + 6, cy + dy + 6, LABEL_1)


def draw_actions():
    c = Canvas(800, 160)
    widget_frame(c)
    pad = 16
    gap = 12
    button_width = (c.width - 2 * pad - 3 * gap) / 4.0
    labels = ["New", "Search", "Dictate", "Scan"]
    icons = [icon_plus, icon_search, icon_mic, icon_scan]
    for index, label in enumerate(labels):
        x0 = pad + index * (button_width + gap)
        x1 = x0 + button_width
        c.rounded(x0, pad, x1, c.height - pad, 14, blend(LABEL_1, SURFACE, 0.05))
        cx = (x0 + x1) / 2
        icons[index](c, cx, 58)
        c.text(cx, 115, label, 30, LABEL_1, anchor="mm")
    c.save("widget_preview_actions.png")


def main():
    draw_server()
    draw_recent()
    draw_actions()
    for name in ("widget_preview_server.png", "widget_preview_recent.png", "widget_preview_actions.png"):
        print(OUT / name)


if __name__ == "__main__":
    main()
