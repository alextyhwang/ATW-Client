"""Fonts as the readability test and the pictures see them: words as pixels at a real size, each font drawn the way the client draws it.

Ours come from letters.py. A TrueType file is drawn as Type.java does it, every corner on a whole pixel, where its strokes allow that, and
smoothed as in the launcher's windows where they do not.
"""
import math
from functools import lru_cache
from pathlib import Path

import numpy as np
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.ttLib import TTFont
from PIL import Image, ImageChops, ImageDraw

import letters


class Face:
    """glyph(name, size) is (coverage 0..1, left edge, rows above the baseline, how far to the next letter); None for what the font lacks."""
    whole = ()      # real sizes with every stroke on whole pixels

    def advance(self, name, size): return self.glyph(name, size)[3]

    def width(self, text, size):
        return sum(self.advance(a, size) for a in text)

    def line(self, text, size, pad=0):
        """The words as one picture of coverage, and the row of the baseline in it."""
        up, down = size + size // 4 + 2, size // 2 + 1     # programs that read text scale a line by its height: keep it
        out, x = np.zeros((up + down + 2 * pad, math.ceil(self.width(text, size)) + 4 + 2 * pad)), pad + 2.
        for name in text:
            picture, left, above, wide = self.glyph(name, size)
            if picture.size:
                x0, y0 = round(x + left), pad + up - above
                picture, y0 = picture[max(0, -y0):], max(0, y0)
                part = out[y0:y0 + picture.shape[0], x0:x0 + picture.shape[1]]
                np.maximum(part, picture[:part.shape[0], :part.shape[1]], out=part)
            x += wide
        return out, pad + up


class Ours(Face):
    """One of our designs. At size 16 a cell has two real pixels, at 24 three (HALFWAY: 18 and 27)."""

    def __init__(self, design):
        self.design = design
        self.whole = tuple(design.line * n for n in letters.CELLS)

    def cell(self, size):
        """Real pixels for a cell: the most that fit into this size, but never one."""
        return max(2, size // self.design.line)

    @lru_cache(None)
    def glyph(self, name, size):
        n = self.cell(size)
        if name == " ":
            return np.zeros((0, 0)), 0, 0, self.design.space * n
        if name not in letters.LETTERS:
            return None
        picture, above, wide = letters.draw(name, self.design)
        return np.kron(picture, np.ones((n, n))), 0, above * n, wide * n


class File(Face):
    """A TrueType font whose strokes are whole pixels at every multiple of step."""

    def __init__(self, path, step):
        self.font = TTFont(path)
        self.glyphs, self.names, self.em, self.step = self.font.getGlyphSet(), self.font.getBestCmap(), self.font["head"].unitsPerEm, step
        self.whole = tuple(range(2 * step, 65, step))

    @lru_cache(None)
    def glyph(self, name, size):
        if ord(name) not in self.names:
            return None
        glyph, pen, fine = self.glyphs[self.names[ord(name)]], DecomposingRecordingPen(self.glyphs), size % self.step == 0
        glyph.draw(pen)
        k, paths = size / self.em, []
        for kind, points in pen.value:
            if kind == "moveTo":
                paths.append([points[0]])
            elif kind in ("lineTo", "qCurveTo", "curveTo"):
                paths[-1] += points
        wide = glyph.width * k
        wide = math.floor(wide + .5) if fine else wide
        if not any(paths):
            return np.zeros((0, 0)), 0, 0, wide
        paths = [[(math.floor(x * k + .501), math.floor(-y * k + .501)) if fine else (x * k, -y * k) for x, y in path] for path in paths]
        left, top = (math.floor(min(p[i] for path in paths for p in path)) for i in (0, 1))
        right, low = (math.ceil(max(p[i] for path in paths for p in path)) for i in (0, 1))
        many = 1 if fine else 8
        shape = Image.new("1", ((right - left) * many, (low - top) * many))
        for path in paths:      # contours inside others are holes; Pillow counts the last corner in, hence the masks by hand
            one = Image.fromarray(inside([((x - left) * many, (y - top) * many) for x, y in path], shape.size))
            shape = ImageChops.logical_xor(shape, one.convert("1"))
        cover = np.asarray(shape, float).reshape(low - top, many, right - left, many).mean((1, 3))
        return cover, left, -top, wide


def inside(corners, size):
    """Pixels whose middle lies inside the polygon."""
    out = np.zeros((size[1], size[0]), bool)
    middles = np.arange(size[0]) + .5
    for y in range(size[1]):
        for (x0, y0), (x1, y1) in zip(corners, corners[1:] + corners[:1]):
            if min(y0, y1) <= y + .5 < max(y0, y1):
                out[y] ^= middles > x0 + (y + .5 - y0) * (x1 - x0) / (y1 - y0)
    return out


def candidates(now=Path(__file__).resolve().parents[2] / "res/fonts/Minecraft.ttf"):
    """The fonts to compare, under the names the pictures use."""
    return {"Today": File(now, 8), **{design.name: Ours(design) for design in letters.DESIGNS}}


def paint(face, words, size, ink=(255, 255, 255), ground=None, shadow=0, at=(4, 4)):
    """Words over a ground (a picture or a color), with the menus' shadow where asked: the same letters lower by so many pixels."""
    cover, base = face.line(words, size)
    if not isinstance(ground, Image.Image):
        ground = Image.new("RGB", (cover.shape[1] + 2 * at[0], cover.shape[0] + 2 * at[1]), ground or (24, 25, 31))
    picture = ground.copy()
    mask = Image.fromarray((cover * 255 + .5).astype(np.uint8))
    if shadow:
        picture.paste((0x17, 0x17, 0x21), (at[0], at[1] + shadow), mask.point(lambda v: v * 0xCC // 255))
    picture.paste(ink, at, mask)
    return picture
