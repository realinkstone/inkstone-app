#!/usr/bin/env python3
"""Paints the glyph of a glass Boundless icon with an accent's brand gradient, keeping its glass relief.

usage: accent-icon-gradient.py SOURCE.png OUTPUT.png [--stops RRGGBB,RRGGBB,RRGGBB] [--dark-glyph]

Needs ImageMagick (`magick`). The stops run top left to bottom right over the glyph's own bounds. They are the three light stops of the
accent's `brand` gradient in AccentPalettes.kt, the one the accent picker paints; without --stops it is the Default accent's indigo,
blue and teal. The glyph is found by its brightness against the plate (--dark-glyph: a dark glyph on a light plate), and the old
glyph's light map is laid over the gradient with Overlay, moved so its median is neutral, so the bevel and sheen survive whatever the
old tint was. Run it on a glass or flat tinted source, never on its own output: the old glyph's colour would be painted twice.
"""
import re
import struct
import subprocess
import sys
import tempfile
import zlib
from pathlib import Path

DEFAULT_STOPS = "5A3CFF,3580F4,10DADA"
# The old glass glyph's median brightness, which the Overlay relief of the first icon was tuned for.
NEUTRAL = 0.46


def run(*args: str) -> str:
    return subprocess.run(args, check=True, capture_output=True, text=True).stdout


def gray(source: str) -> list:
    out = subprocess.run(
        ["magick", source, "-background", "black", "-alpha", "remove", "-colorspace", "Gray", "-depth", "8", "gray:-"],
        check=True, capture_output=True,
    ).stdout
    return list(out[::7])


def median(values: list) -> float:
    ordered = sorted(values)
    return ordered[len(ordered) // 2] / 255


def lerp(a, b, u):
    return tuple(round(a[i] + (b[i] - a[i]) * u) for i in range(3))


def color_at(stops, t: float):
    scaled = min(max(t, 0.0), 1.0) * (len(stops) - 1)
    index = min(int(scaled), len(stops) - 2)
    return lerp(stops[index], stops[index + 1], scaled - index)


def write_gradient(path: Path, size: int, box, stops) -> None:
    w, h, x0, y0 = box
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            row += bytes(color_at(stops, ((x - x0) / w + (y - y0) / h) / 2))
        rows.append(bytes(row))

    def chunk(tag, data):
        body = struct.pack(">I", len(data)) + tag + data
        return body + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(b"".join(rows), 6)) + chunk(b"IEND", b"")
    path.write_bytes(png)


def pct(value: float) -> str:
    return f"{value * 100:.2f}%"


def main(source: str, output: str, stops_arg: str, dark_glyph: bool) -> None:
    stops = [tuple(int(part[i : i + 2], 16) for i in (0, 2, 4)) for part in stops_arg.split(",")]
    size = int(run("magick", "identify", "-format", "%w", source))
    pixels = gray(source)
    if dark_glyph:
        glyph, plate = median([v for v in pixels if v <= 0.45 * 255]), median([v for v in pixels if v >= 0.6 * 255])
    else:
        glyph, plate = median([v for v in pixels if v >= 0.30 * 255]), median([v for v in pixels if v <= 0.20 * 255])
    # Half coverage sits midway between the glyph and the plate, with a ramp 0.2 wide.
    low, high = (glyph + plate) / 2 - 0.10, (glyph + plate) / 2 + 0.10
    shift = glyph - NEUTRAL
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        mask, relief, gradient = tmp / "mask.png", tmp / "relief.png", tmp / "gradient.png"
        base = ["magick", source, "-background", "black", "-alpha", "remove", "-colorspace", "Gray"]
        if dark_glyph:
            run(*base, "-negate", "-level", f"{pct(1 - high)},{pct(1 - low)}", "-blur", "0x1", str(mask))
        else:
            run(*base, "-level", f"{pct(low)},{pct(high)}", "-blur", "0x1", str(mask))
        box = re.match(r"(\d+)x(\d+)\+(\d+)\+(\d+)", run("magick", str(mask), "-threshold", "50%", "-format", "%@", "info:")).groups()
        write_gradient(gradient, size, tuple(int(v) for v in box), stops)
        run(*base, "-level", f"{pct(0.30 + shift)},{pct(0.64 + shift)}", str(relief))
        painted = tmp / "painted.png"
        run("magick", str(gradient), str(relief), "-compose", "Overlay", "-composite", str(painted))
        run("magick", source, str(painted), str(mask), "-composite", "-alpha", "off", "-depth", "8", output)


if __name__ == "__main__":
    args = sys.argv[1:]
    stops = DEFAULT_STOPS
    if "--stops" in args:
        at = args.index("--stops")
        stops = args[at + 1]
        del args[at : at + 2]
    dark = "--dark-glyph" in args
    if dark:
        args.remove("--dark-glyph")
    main(args[0], args[1], stops, dark)
