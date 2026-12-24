"""Writes our pixel fonts as TrueType files, one for each size: python scripts/fonts/generate.py OUT [--design soft|block] [--bold]

A file is made for one size: at that many real pixels, and at two, three and four times as many, every corner stands on a whole pixel.
Its family is called "ATW Soft 16". Nothing is scaled from another font; the letters are in letters.py.
"""
import argparse
from pathlib import Path

import numpy as np
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

import letters

UNIT = 64       # font units for one pixel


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


def build(size, soft, bold, target):
    c = letters.CUTS[bold][size]
    family = f"ATW {'Soft' if soft else 'Block'}{' Bold' if bold else ''} {size}"
    names, shapes, widths, codes = [".notdef", "space"], {}, {}, {32: "space", 160: "space"}
    empty = TTGlyphPen(None).glyph()
    shapes[".notdef"] = shapes["space"] = empty
    widths[".notdef"] = widths["space"] = ((letters.space(c) + c.gap) * UNIT, 0)
    for sign in letters.LETTERS:
        picture, left, above, wide = letters.draw(sign, c, soft)
        name = f"uni{ord(sign):04X}"
        pen = TTGlyphPen(None)
        for path in outlines(picture):
            corners = [((left + x) * UNIT, (above - y) * UNIT) for x, y in path]
            pen.moveTo(corners[0])
            for corner in corners[1:]:
                pen.lineTo(corner)
            pen.closePath()
        names.append(name)
        shapes[name], widths[name], codes[ord(sign)] = pen.glyph(), ((wide + c.gap) * UNIT, left * UNIT), name
    font = FontBuilder(size * UNIT, isTTF=True)
    font.setupGlyphOrder(names)
    font.setupCharacterMap(codes)
    font.setupGlyf(shapes)
    font.setupHorizontalMetrics(widths)
    # Room for one line. The middle of the capitals stays where today's font has it.
    up, down = (c.cap + 1) * UNIT, max(c.low, size - c.cap + 1) * UNIT
    font.setupHorizontalHeader(ascent=up, descent=-down)
    font.setupNameTable({"familyName": family, "styleName": "Regular", "psName": family.replace(" ", ""), "fullName": family, "uniqueFontIdentifier": family})
    font.setupOS2(sTypoAscender=up, sTypoDescender=-down, sTypoLineGap=0, usWinAscent=up, usWinDescent=down, sCapHeight=c.cap * UNIT, sxHeight=c.x * UNIT, usWeightClass=500)
    pairs = [(a, b, letters.closer(c, a, b)) for a in letters.LETTERS for b in letters.LETTERS]
    rules = "\n".join(f"  pos {codes[ord(a)]} {codes[ord(b)]} {-by * UNIT};" for a, b, by in pairs if by)
    font.addOpenTypeFeatures("feature kern {\n" + rules + "\n} kern;")
    font.setupPost(isFixedPitch=0)
    path = target / f"{family.replace(' ', '-')}.ttf"
    font.save(path)
    return path


def main():
    ask = argparse.ArgumentParser()
    ask.add_argument("out", type=Path)
    ask.add_argument("--design", choices=("soft", "block"), default="soft")
    ask.add_argument("--bold", action="store_true")
    given = ask.parse_args()
    given.out.mkdir(parents=True, exist_ok=True)
    made = [build(size, given.design == "soft", given.bold, given.out) for size in letters.CUTS[given.bold]]
    print(f"{len(made)} files, {sum(p.stat().st_size for p in made) // 1024} KB, in {given.out}")


if __name__ == "__main__":
    main()
