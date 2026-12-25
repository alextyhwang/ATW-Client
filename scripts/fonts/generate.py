"""Writes res/fonts/ATW-Pixel.ttf and its bold from the grids in letters.py: python scripts/fonts/generate.py [--check]

At multiples of 8 real pixels from 16 on every corner stands on a whole pixel. --check only says whether the file is what the grids give.
"""
import argparse
import io
from pathlib import Path

import numpy as np
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

import letters

FOLDER = Path(__file__).resolve().parents[2] / "res/fonts"
# The bold is half a cell stronger, and a third or two fifths where a cell has 3 or 5 real pixels: a font file has no rounding of its own.
FILES = {"ATW-Pixel.ttf": 0, "ATW-Pixel-Bold.ttf": 2, "ATW-Pixel-Bold-3.ttf": 3, "ATW-Pixel-Bold-5.ttf": 5}
UNIT = 120      # font units for one cell


def outlines(on):
    """The edges of a picture as closed paths of (column, row), ink on the right hand, two pixels that touch at a corner apart."""
    high, wide = on.shape
    ink = np.pad(on, 1)
    ways = {}
    for y in range(high):
        for x in range(wide):
            if not on[y, x]:
                continue
            for free, a, b in ((not ink[y, x + 1], (x, y), (x + 1, y)), (not ink[y + 1, x + 2], (x + 1, y), (x + 1, y + 1)),
                               (not ink[y + 2, x + 1], (x + 1, y + 1), (x, y + 1)), (not ink[y + 1, x], (x, y + 1), (x, y))):
                if free:
                    ways.setdefault(a, []).append(b)
    paths = []
    while ways:
        start = at = next(iter(ways))
        path, came = [], None
        while True:
            options = ways[at]
            # Where two paths cross, the one that turns right stays with its own pixel.
            right = came and (at[0] - came[1], at[1] + came[0])
            to = right if right in options else options[0]
            options.remove(to)
            if not options:
                del ways[at]
            step = (to[0] - at[0], to[1] - at[1])
            if step != came:
                path.append(at)
            at, came = to, step
            if at == start and (at not in ways or (at[0] - came[1], at[1] + came[0]) not in ways[at]):
                break
        paths.append(path)
    return paths


def build(target, bold):
    family = f"ATW Pixel {bold}" if bold > 2 else "ATW Pixel"
    parts, style = bold or 1, "Bold" if bold else "Regular"
    names, shapes, widths, codes = [".notdef", "space"], {}, {}, {32: "space", 160: "space"}
    shapes[".notdef"] = shapes["space"] = TTGlyphPen(None).glyph()
    widths[".notdef"] = widths["space"] = (letters.SPACE * UNIT, 0)
    for sign in letters.LETTERS:
        picture, above, wide = letters.draw(sign)
        picture = letters.bolder(picture, parts)
        name, pen = f"uni{ord(sign):04X}", TTGlyphPen(None)
        for path in outlines(picture):
            corners = [(x * UNIT // parts, (above - y) * UNIT) for x, y in path]
            pen.moveTo(corners[0])
            for corner in corners[1:]:
                pen.lineTo(corner)
            pen.closePath()
        names.append(name)
        shapes[name], widths[name], codes[ord(sign)] = pen.glyph(), (wide * UNIT, int(np.where(picture.any(0))[0][0]) * UNIT // parts), name
    font = FontBuilder(letters.LINE * UNIT, isTTF=True)
    font.setupGlyphOrder(names)
    font.setupCharacterMap(codes)
    font.setupGlyf(shapes)
    font.setupHorizontalMetrics(widths)
    up, down = letters.CAP * UNIT, letters.LOW * UNIT
    font.setupHorizontalHeader(ascent=up, descent=-down, lineGap=UNIT)
    font.setupNameTable({"familyName": family, "styleName": style, "psName": family.replace(" ", "") + "-Bold" * bool(bold), "fullName": family + " Bold" * bool(bold), "uniqueFontIdentifier": family + " Bold" * bool(bold),
                         "copyright": "Drawn for ATW Client by scripts/fonts", "licenseDescription": "GNU General Public License, version 3, as ATW Client"})
    font.setupOS2(sTypoAscender=up, sTypoDescender=-down, sTypoLineGap=UNIT, usWinAscent=up, usWinDescent=down, sCapHeight=letters.CAP * UNIT, sxHeight=letters.X * UNIT, usWeightClass=700 if bold else 500, fsSelection=0x20 if bold else 0x40)
    font.setupPost(isFixedPitch=0)
    font.font["head"].created = font.font["head"].modified = 3849984000      # the same grids give the same file
    font.font["head"].macStyle = int(bool(bold))
    font.font.recalcTimestamp = False
    font.save(target)


def main():
    ask = argparse.ArgumentParser()
    ask.add_argument("--check", action="store_true")
    check = ask.parse_args().check
    for name, bold in FILES.items():
        made = io.BytesIO()
        build(made, bold)
        if not check:
            (FOLDER / name).write_bytes(made.getvalue())
        elif made.getvalue() != (FOLDER / name).read_bytes():
            raise SystemExit(f"{name} is older than letters.py: run generate.py")


if __name__ == "__main__":
    main()
