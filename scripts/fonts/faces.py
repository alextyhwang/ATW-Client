"""Fonts as the readability test and the pictures see them: words as pixels at a real size, each font drawn the way the client draws it.

Ours come from letters.py. A TrueType file is drawn as Type.java does it, every corner on a whole pixel, where its strokes allow that, and
smoothed as in the launcher's windows where they do not. A resource pack's ascii.png is a private file: name it on the command line only.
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
    kerned = False
    whole = ()      # real sizes with every stroke on whole pixels

    def between(self, a, b, size): return 0

    def advance(self, name, size): return self.glyph(name, size)[3]

    def width(self, text, size):
        return sum(self.advance(a, size) for a in text) - sum(self.between(a, b, size) for a, b in zip(text, text[1:]))

    def line(self, text, size, pad=0):
        """The words as one picture of coverage, and the row of the baseline in it."""
        up, down = size + size // 4 + 2, size // 2 + 1
        out, x = np.zeros((up + down + 2 * pad, math.ceil(self.width(text, size)) + 4 + 2 * pad)), pad + 2.
        for at, name in enumerate(text):
            if at:
                x -= self.between(text[at - 1], name, size)
            picture, left, above, wide = self.glyph(name, size)
            if picture.size:
                x0, y0 = round(x + left), pad + up - above
                part = out[y0:y0 + picture.shape[0], x0:x0 + picture.shape[1]]
                np.maximum(part, picture[:part.shape[0], :part.shape[1]], out=part)
            x += wide
        return out, pad + up


class Ours(Face):
    kerned = True

    def __init__(self, soft, bold=False):
        self.soft, self.cuts = soft, letters.CUTS[bold]
        self.whole = tuple(sorted({s * n for s in self.cuts for n in range(1, 5) if n == 1 or s >= 14}))

    def cut(self, size):
        """The size to draw and how many real pixels one of its pixels takes: the largest cut that goes into this size, so 32 is 16 twice."""
        for times in range(1, 9):
            if size % times == 0 and size // times in self.cuts:
                return self.cuts[size // times], times
        raise ValueError(f"no cut for {size}")

    @lru_cache(None)
    def glyph(self, name, size):
        c, times = self.cut(size)
        if name == " ":
            return np.zeros((0, 0)), 0, 0, (letters.space(c) + c.gap) * times
        if name not in letters.LETTERS:
            return None
        picture, left, above, wide = letters.draw(name, c, self.soft)
        return np.kron(picture, np.ones((times, times))), left * times, above * times, (wide + c.gap) * times

    def between(self, a, b, size):
        c, times = self.cut(size)
        return letters.closer(c, a, b) * times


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


class Sheet(Face):
    """ascii.png of a resource pack: 16 x 16 letters; a letter is as wide as its pixels and one eighth of a cell."""

    def __init__(self, path):
        self.sheet = np.asarray(Image.open(path).convert("RGBA").getchannel("A"), float) / 255
        self.cell = self.sheet.shape[0] // 16
        self.whole = tuple(self.cell * n for n in (1, 2, 3))

    @lru_cache(None)
    def glyph(self, name, size):
        code, n = ord(name), self.cell
        if name == " ":
            return np.zeros((0, 0)), 0, 0, size / 2
        if not 32 < code < 127:
            return None
        cell = self.sheet[code // 16 * n:code // 16 * n + n, code % 16 * n:code % 16 * n + n]
        used = np.where(cell.any(0))[0]
        # The baseline is a cell's eighth above its lower edge.
        wide, above = used[-1] + 1, n * 7 // 8
        cell = cell[:, :wide]
        if size % n == 0:
            times = size // n
            return np.kron(cell, np.ones((times, times))), 0, above * times, (wide + n // 8) * times
        k, big = size / n, np.kron(cell, np.ones((8, 8)))
        h, w = math.ceil(n * k) + 1, math.ceil(wide * k)
        rows = ((np.arange(h * 8) + .5 - (math.ceil(above * k) - above * k) * 8) / k).astype(int)
        columns = ((np.arange(w * 8) + .5) / k).astype(int)
        fine = np.where((rows[:, None] >= 0) & (rows[:, None] < n * 8) & (columns[None] < wide * 8), big[np.clip(rows, 0, n * 8 - 1)][:, np.clip(columns, 0, wide * 8 - 1)], 0)
        return fine.reshape(h, 8, w, 8).mean((1, 3)), 0, math.ceil(above * k), (wide + n / 8) * k


def candidates(pack=None, now=Path(__file__).resolve().parents[2] / "res/fonts/Minecraft.ttf"):
    """The fonts to compare, under the names the pictures use."""
    faces = {"Today": File(now, 8)}
    if pack:
        faces["ATW pack"] = Sheet(pack)
    return {**faces, "Soft": Ours(True), "Block": Ours(False), "Block bold": Ours(False, True)}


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
