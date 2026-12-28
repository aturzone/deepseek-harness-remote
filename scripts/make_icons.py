#!/usr/bin/env python3
"""Regenerate the launcher and splash PNG resources from assets/ (needs Pillow)."""
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"
RES = ROOT / "android/res"
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
ADAPTIVE = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
"""


def save(image, folder, name):
    target = RES / folder
    target.mkdir(parents=True, exist_ok=True)
    image.save(target / name, optimize=True)


def centered_whale(whale, canvas, width):
    """Place the cropped whale, `width` px wide, in the middle of a transparent square."""
    height = round(whale.height * width / whale.width)
    scaled = whale.resize((width, height), Image.LANCZOS)
    out = Image.new("RGBA", (canvas, canvas), (255, 255, 255, 0))
    out.paste(scaled, ((canvas - width) // 2, (canvas - height) // 2), scaled)
    return out


def main():
    launcher = Image.open(ASSETS / "ic_launcher_512.png").convert("RGBA")
    logo = Image.open(ASSETS / "whale_white_512.png").convert("RGBA")
    whale = logo.crop(logo.getchannel("A").getbbox())

    for density, scale in DENSITIES.items():
        side = round(48 * scale)
        save(launcher.resize((side, side), Image.LANCZOS), f"mipmap-{density}", "ic_launcher.png")
        # Adaptive foreground: 108dp canvas; launchers may crop to the central 66dp circle.
        save(centered_whale(whale, round(108 * scale), round(50 * scale)),
             f"mipmap-{density}", "ic_launcher_foreground.png")
    adaptive = RES / "mipmap-anydpi-v26"
    adaptive.mkdir(parents=True, exist_ok=True)
    (adaptive / "ic_launcher.xml").write_text(ADAPTIVE)
    save(logo, "drawable-nodpi", "whale_white.png")


if __name__ == "__main__":
    main()
