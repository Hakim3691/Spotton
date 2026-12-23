#!/usr/bin/env python3
"""CI gate for launcher icon resources and manifest wiring.

Checks:
  - every mipmap density has ic_launcher.png, ic_launcher_round.png and ic_launcher_foreground.png
  - each PNG is a valid square PNG of the expected pixel size and is not empty
  - adaptive icon XML exists in mipmap-anydpi-v26 with background, foreground and monochrome
  - the background color is the dark slate #151B22
  - manifest uses @mipmap/ic_launcher and @mipmap/ic_launcher_round
  - applicationId is still com.daemonlogic.spotton
  - in-app brand vector exists
"""

from __future__ import annotations

import re
import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / "app" / "src" / "main" / "res"
MANIFEST = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"
APP_GRADLE = ROOT / "app" / "build.gradle.kts"

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"

errors: list[str] = []


def check(condition: bool, message: str) -> None:
    if not condition:
        errors.append(message)


def png_size(path: Path) -> tuple[int, int] | None:
    data = path.read_bytes()
    if len(data) < 33 or data[:8] != PNG_SIGNATURE or data[12:16] != b"IHDR":
        return None
    width, height = struct.unpack(">II", data[16:24])
    return width, height


def check_png(path: Path, expected_px: int) -> None:
    if not path.is_file():
        errors.append(f"missing {path.relative_to(ROOT)}")
        return
    size = png_size(path)
    if size is None:
        errors.append(f"{path.relative_to(ROOT)} is not a valid PNG")
        return
    width, height = size
    if width != height:
        errors.append(f"{path.relative_to(ROOT)} is not square: {width}x{height}")
    if width != expected_px or height != expected_px:
        errors.append(f"{path.relative_to(ROOT)} is {width}x{height}, expected {expected_px}x{expected_px}")
    data = path.read_bytes()
    if len(data) < 300:
        errors.append(f"{path.relative_to(ROOT)} looks empty ({len(data)} bytes)")
    if len(set(data[64:])) < 16:
        errors.append(f"{path.relative_to(ROOT)} has no visible variation (blank image?)")


def check_mipmaps() -> None:
    for density, factor in DENSITIES.items():
        folder = RES / f"mipmap-{density}"
        legacy_px = int(48 * factor)
        foreground_px = int(108 * factor)
        check_png(folder / "ic_launcher.png", legacy_px)
        check_png(folder / "ic_launcher_round.png", legacy_px)
        check_png(folder / "ic_launcher_foreground.png", foreground_px)


def check_adaptive_icons() -> None:
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        path = RES / "mipmap-anydpi-v26" / name
        if not path.is_file():
            errors.append(f"missing adaptive icon {path.relative_to(ROOT)}")
            continue
        text = path.read_text(encoding="utf-8")
        for layer in ("<background", "<foreground", "<monochrome"):
            check(layer in text, f"{path.relative_to(ROOT)} has no {layer}> layer")
        check(
            "@color/ic_launcher_background" in text,
            f"{path.relative_to(ROOT)} background must use @color/ic_launcher_background",
        )

    colors = RES / "values" / "colors.xml"
    if colors.is_file():
        text = colors.read_text(encoding="utf-8").upper()
        check("#151B22" in text, "ic_launcher_background must be the dark slate #151B22")
    else:
        errors.append("missing res/values/colors.xml with ic_launcher_background")

    monochrome = RES / "drawable" / "ic_launcher_monochrome.xml"
    check(monochrome.is_file(), "missing monochrome layer drawable/ic_launcher_monochrome.xml")
    brand = RES / "drawable" / "ic_spotton_mark.xml"
    check(brand.is_file(), "missing in-app brand mark drawable/ic_spotton_mark.xml")


def check_wiring() -> None:
    manifest = MANIFEST.read_text(encoding="utf-8")
    check('android:icon="@mipmap/ic_launcher"' in manifest, "manifest android:icon is not @mipmap/ic_launcher")
    check(
        'android:roundIcon="@mipmap/ic_launcher_round"' in manifest,
        "manifest android:roundIcon is not @mipmap/ic_launcher_round",
    )
    gradle = APP_GRADLE.read_text(encoding="utf-8")
    ids = re.findall(r'applicationId\s*=\s*"([^"]+)"', gradle)
    check(ids == ["com.daemonlogic.spotton"], f"applicationId changed: {ids}")


def main() -> None:
    check_mipmaps()
    check_adaptive_icons()
    check_wiring()
    if errors:
        for error in errors:
            print(f"LAUNCHER ICON CHECK: {error}", file=sys.stderr)
        print("Launcher icon check FAILED", file=sys.stderr)
        sys.exit(1)
    print("Launcher icon check PASSED")


if __name__ == "__main__":
    main()
