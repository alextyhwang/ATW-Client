"""Writes our pixel fonts as TrueType files, one for each design: python scripts/fonts/generate.py OUT

A file is called "ATW Repaired" and is sharp at every multiple of 8 real pixels from 16 on (Halfway: of 9), where a cell of its letters takes
two, three, four and more pixels. The letters are in letters.py.
"""
import argparse
from pathlib import Path

import numpy as np
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

import letters

UNIT = 128      # font units for one cell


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


def build(design, target):
    family = f"ATW {design.name}"
    names, shapes, widths, codes = [".notdef", "space"], {}, {}, {32: "space", 160: "space"}
    shapes[".notdef"] = shapes["space"] = TTGlyphPen(None).glyph()
    widths[".notdef"] = widths["space"] = (design.space * UNIT, 0)
    for sign in letters.LETTERS:
        picture, above, wide = letters.draw(sign, design)
        name, pen = f"uni{ord(sign):04X}", TTGlyphPen(None)
        for path in outlines(picture):
            corners = [(x * UNIT, (above - y) * UNIT) for x, y in path]
            pen.moveTo(corners[0])
            for corner in corners[1:]:
                pen.lineTo(corner)
            pen.closePath()
        names.append(name)
        shapes[name], widths[name], codes[ord(sign)] = pen.glyph(), (wide * UNIT, int(np.where(picture.any(0))[0][0]) * UNIT), name
    font = FontBuilder(design.line * UNIT, isTTF=True)
    font.setupGlyphOrder(names)
    font.setupCharacterMap(codes)
    font.setupGlyf(shapes)
    font.setupHorizontalMetrics(widths)
    up, down = design.up * UNIT, 2 * UNIT
    font.setupHorizontalHeader(ascent=up, descent=-down)
    font.setupNameTable({"familyName": family, "styleName": "Regular", "psName": family.replace(" ", ""), "fullName": family, "uniqueFontIdentifier": family})
    font.setupOS2(sTypoAscender=up, sTypoDescender=-down, sTypoLineGap=0, usWinAscent=up, usWinDescent=down, sCapHeight=design.cap * UNIT, sxHeight=design.x * UNIT, usWeightClass=500)
    font.setupPost(isFixedPitch=0)
    path = target / f"{family.replace(' ', '-')}.ttf"
    font.save(path)
    return path


def main():
    ask = argparse.ArgumentParser()
    ask.add_argument("out", type=Path)
    given = ask.parse_args()
    given.out.mkdir(parents=True, exist_ok=True)
    for design in letters.DESIGNS:
        print(build(design, given.out))


if __name__ == "__main__":
    main()
