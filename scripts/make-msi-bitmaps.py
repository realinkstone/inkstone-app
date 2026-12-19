#!/usr/bin/env python3
"""Draws the Mint dialog bitmaps of the MSI (WiX UI): desktopApp/wix/mint-banner.bmp (493x58) and mint-dialog.bmp (493x312).

WiX writes black text on the right two thirds of the dialog bitmap and on the left of the banner, so those stay bone coloured and
the dark art sits in the left 164 px (dialog) and the right end (banner). Needs Pillow. Usage: make-msi-bitmaps.py [preview-dir]
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "desktopApp" / "src" / "main" / "resources"
OUT = ROOT / "desktopApp" / "wix"
INK = (11, 11, 12)
BONE = (236, 231, 219)
GOLD = (217, 178, 90)
DIM = (141, 138, 130)
S = 4  # supersampling


def font(px):
    return ImageFont.truetype(str(RES / "fonts" / "bricolage_grotesque_semibold.ttf"), int(px * S))


def icon(px):
    return Image.open(RES / "icon.png").convert("RGBA").resize((int(px * S), int(px * S)), Image.LANCZOS)


def spaced(draw, xy, text, fnt, fill, gap):
    x, y = xy
    for ch in text:
        draw.text((x, y), ch, font=fnt, fill=fill)
        x += draw.textlength(ch, font=fnt) + gap * S


def finish(img, w, h):
    return img.resize((w, h), Image.LANCZOS).convert("RGB")


def dialog():
    w, h = 493, 312
    img = Image.new("RGB", (w * S, h * S), BONE)
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 164 * S - 1, h * S], fill=INK)
    d.rectangle([164 * S - 2 * S, 0, 164 * S - 1, h * S], fill=GOLD)
    ic = icon(92)
    img.paste(ic, (36 * S, 52 * S), ic)
    f = font(30)
    tw = d.textlength("Reader", font=f)
    d.text(((162 * S - tw) / 2, 160 * S), "Reader", font=f, fill=BONE)
    d.rectangle([68 * S, 214 * S, 94 * S, 214 * S + 2 * S - 1], fill=GOLD)
    fs = font(11)
    label = "SETUP"
    gap = 3
    width = sum(d.textlength(c, font=fs) for c in label) + gap * S * (len(label) - 1)
    spaced(d, ((162 * S - width) / 2, 226 * S), label, fs, DIM, gap)
    return finish(img, w, h)


def banner():
    w, h = 493, 58
    img = Image.new("RGB", (w * S, h * S), BONE)
    d = ImageDraw.Draw(img)
    x0 = 361
    d.rectangle([x0 * S, 0, w * S, h * S], fill=INK)
    d.rectangle([x0 * S, 0, x0 * S + 2 * S - 1, h * S], fill=GOLD)
    ic = icon(34)
    img.paste(ic, ((x0 + 14) * S, 12 * S), ic)
    d.text(((x0 + 56) * S, 16 * S), "Reader", font=font(18), fill=BONE)
    return finish(img, w, h)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    pics = {"mint-banner": banner(), "mint-dialog": dialog()}
    for name, im in pics.items():
        im.save(OUT / (name + ".bmp"), format="BMP")
        if len(sys.argv) > 1:
            im.save(Path(sys.argv[1]) / (name + ".png"))


main()
