#!/usr/bin/env python3
"""Writes the Updates glyph (a scalloped badge with an exclamation mark, the Material New Releases shape) as two custom SF
Symbols, outline and fill, into both asset catalogs. Run from the repo root: python3 scripts/make-updates-glyph.py"""
import json
import math
import os

LOBES = 10
RADIUS = 41.0
AMPLITUDE = 0.065
STROKE = 7.0
CENTER = (50.0, -35.0)
STEPS = 360


SIZES = {"S": 1.0, "M": 1.28, "L": 1.55}
WEIGHTS = {"Ultralight": 1275, "Regular": 1560, "Black": 1845}
BASELINES = {"S": 696, "M": 1126, "L": 1556}


def scallop(offset):
    points = []
    for i in range(STEPS):
        t = 2 * math.pi * i / STEPS
        r = RADIUS * (1 + AMPLITUDE * math.cos(LOBES * t)) - offset
        points.append((CENTER[0] + r * math.sin(t), CENTER[1] - r * math.cos(t)))
    return points


def scaled(path, factor):
    """The same path with every coordinate scaled about the left of the baseline, so a larger size grows from it."""
    tokens = path.split()
    out = []
    i = 0
    while i < len(tokens):
        token = tokens[i]
        if token in ("M", "L"):
            out.append(token)
            out.append(f"{float(tokens[i + 1]) * factor:.2f}")
            out.append(f"{float(tokens[i + 2]) * factor:.2f}")
            i += 3
        else:
            out.append(token)
            i += 1
    return " ".join(out)


def poly(points, clockwise):
    pts = points if clockwise else list(reversed(points))
    body = " ".join(f"L {x:.2f} {y:.2f}" for x, y in pts[1:])
    return f"M {pts[0][0]:.2f} {pts[0][1]:.2f} {body} Z"


def capsule(cx, top, bottom, width, clockwise):
    r = width / 2
    cy1, cy2 = top + r, bottom - r
    pts = []
    for i in range(0, 19):
        a = math.pi + math.pi * i / 18
        pts.append((cx + r * math.cos(a), cy1 + r * math.sin(a)))
    for i in range(0, 19):
        a = math.pi * i / 18
        pts.append((cx + r * math.cos(a), cy2 + r * math.sin(a)))
    return poly(pts, clockwise)


def circle(cx, cy, r, clockwise):
    return poly([(cx + r * math.cos(2 * math.pi * i / 36), cy + r * math.sin(2 * math.pi * i / 36)) for i in range(36)], clockwise)


def exclamation(clockwise):
    cx, cy = CENTER
    bar = capsule(cx, cy - 21, cy + 6, 8.0, clockwise)
    dot = circle(cx, cy + 16.5, 4.6, clockwise)
    return bar + " " + dot


def outline():
    return poly(scallop(0), True) + " " + poly(scallop(STROKE), False) + " " + exclamation(True)


def filled():
    return poly(scallop(0), True) + " " + exclamation(False)


def svg(name, path):
    groups = ""
    margins = ""
    for size, factor in SIZES.items():
        base = BASELINES[size]
        for weight, x in WEIGHTS.items():
            groups += f'  <g id="{weight}-{size}" transform="matrix(1 0 0 1 {x} {base})">\n   <path d="{scaled(path, factor)}"/>\n  </g>\n'
            left = x + 10 * factor
            right = x + 90 * factor
            margins += (
                f'  <line id="left-margin-{weight}-{size}" style="fill:none;stroke:#00AEEF;stroke-width:0.5;opacity:1;" x1="{left:.1f}" x2="{left:.1f}" y1="{base - 100}" y2="{base + 14}"/>\n'
                f'  <line id="right-margin-{weight}-{size}" style="fill:none;stroke:#00AEEF;stroke-width:0.5;opacity:1;" x1="{right:.1f}" x2="{right:.1f}" y1="{base - 100}" y2="{base + 14}"/>\n'
            )
    lines = ""
    for size, base in BASELINES.items():
        lines += (
            f'  <path id="Baseline-{size}" style="fill:none;stroke:#27AAE1;opacity:1;stroke-width:0.5;" d="M 263 {base} L 3036 {base}"/>\n'
            f'  <path id="Capline-{size}" style="fill:none;stroke:#27AAE1;opacity:1;stroke-width:0.5;" d="M 263 {base - 70.459} L 3036 {base - 70.459}"/>\n'
        )
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<!DOCTYPE svg PUBLIC "-//W3C//DTD SVG 1.1//EN" "http://www.w3.org/Graphics/SVG/1.1/DTD/svg11.dtd">\n'
        '<svg version="1.1" xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="3300" height="2200">\n'
        f' <!--glyph: "{name}", point size: 100.0, font version: "Version 1.0"-->\n'
        ' <g id="Notes">\n'
        '  <rect height="2200" id="artboard" style="fill:white;opacity:1" width="3300" x="0" y="0"/>\n'
        '  <line style="fill:none;stroke:black;opacity:1;stroke-width:0.5;" x1="263" x2="3036" y1="292" y2="292"/>\n'
        '  <text style="stroke:none;fill:black;font-family:sans-serif;font-size:13;font-weight:bold;" transform="matrix(1 0 0 1 263 322)">Weight/Size Variations</text>\n'
        ' </g>\n'
        ' <g id="Guides">\n'
        + lines
        + margins
        + ' </g>\n'
        ' <g id="Symbols">\n'
        + groups
        + ' </g>\n</svg>\n'
    )


def write(catalog, name, path):
    folder = os.path.join(catalog, f"{name}.symbolset")
    os.makedirs(folder, exist_ok=True)
    with open(os.path.join(folder, f"{name}.svg"), "w") as handle:
        handle.write(svg(name, path))
    with open(os.path.join(folder, "Contents.json"), "w") as handle:
        json.dump({"info": {"author": "xcode", "version": 1}, "symbols": [{"filename": f"{name}.svg", "idiom": "universal"}]}, handle, indent=2)
        handle.write("\n")


for catalog in ("apple/iOS/Assets.xcassets",):
    write(catalog, "boundless.updates", outline())
    write(catalog, "boundless.updates.fill", filled())
