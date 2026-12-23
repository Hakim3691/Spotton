#!/usr/bin/env python3
"""Builds Android launcher icon resources from assets_src/spotton_icon_master.png.

Pre-flight: the master must be a square PNG, 1024x1024 (or higher). A uniform edge
frame is required: if a border or watermark frame is detected, the script trims it and
saves the cleaned master back to assets_src/ BEFORE writing any resource.

Outputs (under app/src/main/res):
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher.png           (legacy rounded square)
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_round.png     (legacy round)
  mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher_foreground.png (adaptive foreground, 108dp)
"""

from __future__ import annotations

import hashlib
import sys
from pathlib import Path

try:
    from PIL import Image, ImageDraw, ImageFilter
except ImportError:  # pragma: no cover
    sys.exit("Pillow is required: pip install pillow")

ROOT = Path(__file__).resolve().parents[2]
MASTER = ROOT / "assets_src" / "spotton_icon_master.png"
RES = ROOT / "app" / "src" / "main" / "res"
DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
LEGACY_DP = 48
ADAPTIVE_DP = 108
SAFE_FRACTION = 0.62  # mark fits inside the 66dp adaptive safe zone with margin
EDGE_TOLERANCE = 18


def fail(message: str) -> None:
    print(f"ICON BUILD FAILED: {message}", file=sys.stderr)
    sys.exit(1)


def background_color(image: Image.Image) -> tuple[int, int, int]:
    rgb = image.convert("RGB")
    w, h = rgb.size
    samples = [
        rgb.getpixel((2, 2)),
        rgb.getpixel((w - 3, 2)),
        rgb.getpixel((2, h - 3)),
        rgb.getpixel((w - 3, h - 3)),
        rgb.getpixel((w // 2, 3)),
        rgb.getpixel((w // 2, h - 4)),
        rgb.getpixel((3, h // 2)),
        rgb.getpixel((w - 4, h // 2)),
    ]
    r = sorted(s[0] for s in samples)[len(samples) // 2]
    g = sorted(s[1] for s in samples)[len(samples) // 2]
    b = sorted(s[2] for s in samples)[len(samples) // 2]
    return (r, g, b)


def max_edge_deviation(image: Image.Image, bg: tuple[int, int, int], frame: int = 6) -> int:
    rgb = image.convert("RGB")
    w, h = rgb.size
    worst = 0
    pixels = rgb.load()
    for x in range(0, w, max(1, w // 256)):
        for y in list(range(0, frame)) + list(range(h - frame, h)):
            worst = max(worst, color_distance(pixels[x, y], bg))
    for y in range(0, h, max(1, h // 256)):
        for x in list(range(0, frame)) + list(range(w - frame, w)):
            worst = max(worst, color_distance(pixels[x, y], bg))
    return worst


def color_distance(a: tuple[int, int, int], b: tuple[int, int, int]) -> int:
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]), abs(a[2] - b[2]))


def preflight_master() -> Image.Image:
    if not MASTER.is_file():
        fail(f"master artwork not found: {MASTER}")
    with Image.open(MASTER) as opened:
        image = opened.convert("RGB")
    w, h = image.size
    if w != h:
        fail(f"master is not square: {w}x{h}")
    if w < 1024:
        fail(f"master is too small: {w}x{h}, need at least 1024x1024")
    bg = background_color(image)
    deviation = max_edge_deviation(image, bg)
    print(f"Master: {w}x{h}, corner/edge color {bg}, max edge deviation {deviation}")
    if deviation > EDGE_TOLERANCE:
        # A visible frame or watermark strip touches the edges. Trim to the mark area.
        print("Edge frame detected: trimming master and saving cleaned copy")
        crop = mark_bbox(image, bg, margin=24)
        image = image.crop(crop)
        image.save(MASTER)
        bg = background_color(image)
        deviation = max_edge_deviation(image, bg)
        print(f"Cleaned master: {image.size[0]}x{image.size[1]}, max edge deviation {deviation}")
    if image.size[0] != 1024 or image.size[1] != 1024:
        image = image.resize((1024, 1024), Image.LANCZOS)
    return image


def mark_bbox(image: Image.Image, bg: tuple[int, int, int], threshold: int = 26, margin: int = 0) -> tuple[int, int, int, int]:
    rgb = image.convert("RGB")
    w, h = rgb.size
    small = rgb.resize((256, 256), Image.BILINEAR)
    sp = small.load()
    min_x, min_y, max_x, max_y = 256, 256, 0, 0
    for y in range(256):
        for x in range(256):
            if color_distance(sp[x, y], bg) > threshold:
                min_x, min_y = min(min_x, x), min(min_y, y)
                max_x, max_y = max(max_x, x), max(max_y, y)
    if max_x <= min_x:
        return (0, 0, w, h)
    left = max(0, int(min_x * w / 256) - margin)
    top = max(0, int(min_y * h / 256) - margin)
    right = min(w, int((max_x + 1) * w / 256) + margin)
    bottom = min(h, int((max_y + 1) * h / 256) + margin)
    return (left, top, right, bottom)


def rounded_mask(size: int, round_shape: bool) -> Image.Image:
    scale = 4
    big = size * scale
    mask = Image.new("L", (big, big), 0)
    draw = ImageDraw.Draw(mask)
    if round_shape:
        draw.ellipse((0, 0, big - 1, big - 1), fill=255)
    else:
        radius = int(big * 0.22)
        draw.rounded_rectangle((0, 0, big - 1, big - 1), radius=radius, fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def build_legacy(master: Image.Image, size: int, round_shape: bool) -> Image.Image:
    icon = master.resize((size, size), Image.LANCZOS).convert("RGBA")
    icon.putalpha(rounded_mask(size, round_shape))
    return icon


def build_foreground(master: Image.Image, bg: tuple[int, int, int], size: int) -> Image.Image:
    canvas = Image.new("RGB", (size, size), bg)
    bbox = mark_bbox(master, bg)
    left, top, right, bottom = bbox
    mark_w, mark_h = right - left, bottom - top
    target = max(mark_w, mark_h)
    target_px = safe_px = int(size * SAFE_FRACTION)
    if target <= 0:
        fail("could not find the emblem inside the master artwork")
    scale = target_px / target
    cropped = master.crop(bbox)
    new_w = max(1, int(cropped.width * scale))
    new_h = max(1, int(cropped.height * scale))
    mark = cropped.resize((new_w, new_h), Image.LANCZOS)
    # Soft radial fade on the pasted artwork edge so its dark margin blends into the canvas.
    fade = Image.new("L", (new_w, new_h), 255)
    edge = max(2, int(min(new_w, new_h) * 0.06))
    fade_draw = ImageDraw.Draw(fade)
    for i in range(edge):
        value = int(255 * (i + 1) / edge)
        fade_draw.rectangle((i, i, new_w - 1 - i, new_h - 1 - i), outline=value)
    faded = Image.composite(mark, Image.new("RGB", (new_w, new_h), bg), fade)
    x = (size - new_w) // 2
    y = (size - new_h) // 2
    canvas.paste(faded, (x, y))
    # Keep the emblem centered inside the adaptive safe zone.
    assert abs(new_w - safe_px * cropped.width / target) < 2
    return canvas


def save_png(image: Image.Image, path: Path, colors: int = 128) -> None:
    # Palette PNGs keep each mipmap small with no visible loss at icon size.
    quantized = image.quantize(colors=colors, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.FLOYDSTEINBERG)
    quantized.save(path, "PNG", optimize=True, compress_level=9)


def main() -> None:
    master = preflight_master()
    bg = background_color(master)
    digest = hashlib.sha256(MASTER.read_bytes()).hexdigest()
    print(f"Master SHA-256: {digest}")

    for density, factor in DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        legacy_px = int(LEGACY_DP * factor)
        legacy_colors = 32 if legacy_px >= 192 else 128
        save_png(build_legacy(master, legacy_px, round_shape=False), folder / "ic_launcher.png", colors=legacy_colors)
        save_png(build_legacy(master, legacy_px, round_shape=True), folder / "ic_launcher_round.png", colors=legacy_colors)
        foreground_px = int(ADAPTIVE_DP * factor)
        save_png(build_foreground(master, bg, foreground_px), folder / "ic_launcher_foreground.png", colors=32 if foreground_px >= 324 else 128)
        print(f"mipmap-{density}: legacy {legacy_px}px, foreground {foreground_px}px")

    print("ICON BUILD PASSED")


if __name__ == "__main__":
    main()
