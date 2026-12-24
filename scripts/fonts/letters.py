"""The letters of our own pixel fonts, drawn for each size by rules instead of being scaled.

A size ("cut") says how many real pixels a stroke, a counter and the heights take. Every letter below is put together from bars of that
stroke, so no size has a thin or an uneven one; only the room between the strokes changes. y goes up from the baseline.
"""
import unicodedata
from dataclasses import dataclass
from math import ceil, floor

import numpy as np

UP, DOWN, SIDE = 40, 20, 80     # room of the canvas around a letter


@dataclass(frozen=True)
class Cut:
    """One size, in real pixels. size is what the code asks for; the capitals are a little more than three quarters of it."""
    size: int
    line: int       # thickness of a lying stroke
    stem: int       # thickness of a standing stroke
    cap: int
    x: int          # height of the small letters without a stroke up or down
    low: int        # how far g, p and y go below the line
    room: int       # width inside n, o, H
    gap: int        # between two letters
    corner: int = 1     # how round the soft design is

    @property
    def wide(self): return 2 * self.stem + self.room


def cut(size, line, cap, x, low, room, gap, corner, bold=False):
    return Cut(size, line, line + bold * max(1, line // 2), cap, x, low, room, gap, corner)


# Heights are chosen so that the two openings of e, a and s are at least one stroke high wherever a stroke has two pixels or more.
SIZES = ((12, 1, 9, 7, 2, 4, 1, 1), (14, 2, 11, 8, 3, 3, 2, 1), (16, 2, 13, 10, 4, 4, 2, 2), (20, 2, 15, 12, 4, 6, 2, 2), (24, 3, 19, 15, 5, 5, 3, 3),
         (28, 3, 22, 17, 6, 7, 3, 3))
CUTS = {bold: {row[0]: cut(*row, bold=bold) for row in SIZES} for bold in (False, True)}


class Pen:
    """A canvas for one letter. soft takes the outer corners off; without it only letters that would be taken for another one lose theirs."""

    def __init__(self, c, soft):
        self.c, self.soft = c, soft
        self.on = np.zeros((UP + DOWN, 2 * SIDE), bool)
        self.width = 0

    def box(self, x0, y0, x1, y1, ink=True):
        if x1 > x0 and y1 > y0:
            self.on[UP - y1:UP - y0, SIDE + x0:SIDE + x1] = ink
        return self

    def off(self, *corners, always=False, by=None):
        """Takes corners off: ("tl", x, y) is the top left one of a shape whose outer edges meet at x, y."""
        if not (self.soft or always):
            return self
        size = by or (self.c.corner if self.soft else max(1, self.c.line // 2))
        for at, x, y in corners:
            for step in range(size):
                reach = size - step
                x0, y0 = (x if "l" in at else x - reach), (y - step - 1 if "t" in at else y + step)
                self.box(x0, y0, x0 + reach, y0 + 1, False)
        return self

    def ring(self, x0, y0, x1, y1, corners="tl tr bl br", always=False):
        c = self.c
        self.box(x0, y0, x1, y0 + c.line).box(x0, y1 - c.line, x1, y1).box(x0, y0, x0 + c.stem, y1).box(x1 - c.stem, y0, x1, y1)
        for at in corners.split():
            self.off((at, x0 if "l" in at else x1, y1 if "t" in at else y0), always=always)
        return self

    def slope(self, x0, y0, x1, y1, thick=None):
        """A leaning stroke from the row y0 up to the row y1 (not included); x is its left edge at both ends."""
        thick, rows = thick or self.c.stem, y1 - y0
        step = 1 if self.soft else max(1, self.c.line)
        for row in range(rows):
            part = min(rows - 1, row // step * step + (step - 1) / 2) / max(1, rows - 1)
            x = floor(x0 + (x1 - x0) * part + .5)
            self.box(x, y0 + row, x + thick, y0 + row + 1)
        return self

    def done(self, width):
        self.width = width
        return self


def middle(c, high, upper=False):
    """The lower edge of the bar in the middle of a letter with three lying strokes. upper: the larger of two uneven openings is above it."""
    free = high - 3 * c.line
    return c.line + (free // 2 if upper else ceil(free / 2))


LETTERS = {}


def letter(*names):
    def keep(draw):
        for name in names:
            LETTERS[name] = draw
        return draw
    return keep


# ---- Small letters -------------------------------------------------------------------------------------------------------------------------

@letter("a")
def _(p, c):
    w, bar = c.wide, middle(c, c.x)
    p.box(min(1, c.stem - 1), c.x - c.line, w, c.x).box(w - c.stem, 0, w, c.x).ring(0, 0, w, bar + c.line, "tl bl").off(("tr", w, c.x))
    p.done(w)


@letter("b")
def _(p, c): p.ring(0, 0, c.wide, c.x, "tr br").box(0, 0, c.stem, c.cap).done(c.wide)


@letter("d")
def _(p, c): p.ring(0, 0, c.wide, c.x, "tl bl").box(c.wide - c.stem, 0, c.wide, c.cap).done(c.wide)


def open_ring(p, c, w, high):
    """c, C and G: a ring without its right side, whose ends turn in a little."""
    p.ring(0, 0, w, high, "")
    end = (high - 2 * c.line) // 4
    p.box(w - c.stem, c.line + end, w, high - c.line - end, False)
    p.off(("tl", 0, high), ("bl", 0, 0), ("tr", w, high), ("br", w, 0))


@letter("c")
def _(p, c):
    w = c.wide - (c.room > 3)
    open_ring(p, c, w, c.x)
    p.done(w)


@letter("e")
def _(p, c):
    w, bar = c.wide, middle(c, c.x, True)
    p.ring(0, 0, w, c.x).box(0, bar, w, bar + c.line).box(w - c.stem, c.line, w, bar, False).done(w)


@letter("f")
def _(p, c):
    left, w = max(1, c.line - 1), max(1, c.line - 1) + c.stem + max(2, c.line + 1)
    p.box(left, 0, left + c.stem, c.cap).box(left, c.cap - c.line, w, c.cap).box(0, c.x - c.line, w - (c.line > 1), c.x).off(("tl", left, c.cap)).done(w)


@letter("g")
def _(p, c):
    w = c.wide
    p.ring(0, 0, w, c.x, "tl bl").box(w - c.stem, -c.low, w, c.x).box(min(1, c.stem - 1), -c.low, w, c.line - c.low).off(("br", w, -c.low)).done(w)


@letter("h")
def _(p, c): p.box(0, 0, c.stem, c.cap).box(0, c.x - c.line, c.wide, c.x).box(c.wide - c.stem, 0, c.wide, c.x).off(("tr", c.wide, c.x)).done(c.wide)


def dot(p, c, x):
    p.box(x, c.cap - max(c.line, c.cap - c.x - max(1, c.line // 2) - (c.line > 2)), x + c.stem, c.cap)


@letter("i")
def _(p, c):
    p.box(0, 0, c.stem, c.x)
    dot(p, c, 0)
    p.done(c.stem)


@letter("ı")
def _(p, c): p.box(0, 0, c.stem, c.x).done(c.stem)


@letter("j")
def _(p, c):
    left = max(2, c.line)
    p.box(left, -c.low, left + c.stem, c.x).box(0, -c.low, left, c.line - c.low).off(("br", left + c.stem, -c.low))
    dot(p, c, left)
    p.done(left + c.stem)


def arms(p, c, w, high):
    """The two arms of k and K, which meet at the stem."""
    meet, out = (high - c.line) // 2, c.stem + max(1, c.room // 4)
    p.box(c.stem, meet, out, meet + c.line).slope(out, meet, w - c.stem, high).slope(w - c.stem, 0, out, meet + c.line)


@letter("k")
def _(p, c):
    p.box(0, 0, c.stem, c.cap)
    arms(p, c, c.wide, c.x)
    p.done(c.wide)


@letter("l")
def _(p, c):
    foot = max(2, c.line)
    p.box(0, 0, c.stem, c.cap).box(0, 0, c.stem + foot, c.line).off(("bl", 0, 0), always=True).done(c.stem + foot)


def three(c): return 3 * c.stem + 2 * max(2, c.room - 1 - (c.stem > c.line))


@letter("m")
def _(p, c):
    w = three(c)
    p.box(0, c.x - c.line, w, c.x).box(0, 0, c.stem, c.x).box((w - c.stem) // 2, 0, (w + c.stem) // 2, c.x).box(w - c.stem, 0, w, c.x).off(("tr", w, c.x)).done(w)


@letter("n")
def _(p, c): p.box(0, 0, c.stem, c.x).box(0, c.x - c.line, c.wide, c.x).box(c.wide - c.stem, 0, c.wide, c.x).off(("tr", c.wide, c.x)).done(c.wide)


@letter("o")
def _(p, c): p.ring(0, 0, c.wide, c.x).done(c.wide)


@letter("p")
def _(p, c): p.ring(0, 0, c.wide, c.x, "tr br").box(0, -c.low, c.stem, c.x).done(c.wide)


@letter("q")
def _(p, c): p.ring(0, 0, c.wide, c.x, "tl bl").box(c.wide - c.stem, -c.low, c.wide, c.x).done(c.wide)


@letter("r")
def _(p, c):
    w = c.stem + max(3, c.room - (c.line > 1))
    end = c.line + (c.line > 1)
    p.box(0, 0, c.stem, c.x).box(c.stem, c.x - c.line, w, c.x).box(w - c.stem, c.x - end, w, c.x).off(("tr", w, c.x), by=1 if c.line < 3 else 2).done(w)


def snake(p, c, w, high, bar, ends):
    """s and S: three bars, the upper left and the lower right side."""
    p.box(0, 0, w, c.line).box(0, bar, w, bar + c.line).box(0, high - c.line, w, high)
    p.box(0, bar, c.stem, high).box(w - c.stem, 0, w, bar + c.line)
    p.box(w - c.stem, high - c.line - ends, w, high).box(0, 0, c.stem, c.line + ends)


@letter("s")
def _(p, c):
    w, bar = c.wide - (c.room > 3), middle(c, c.x)
    snake(p, c, w, c.x, bar, 0)
    p.off(("tl", 0, c.x), ("bl", 0, bar), ("tr", w, bar + c.line), ("br", w, 0)).done(w)


@letter("t")
def _(p, c):
    left, w = max(1, c.line - 1), max(1, c.line - 1) + c.stem + max(2, c.line + 1)
    p.box(left, 0, left + c.stem, c.cap - 1).box(left, 0, w, c.line).box(0, c.x - c.line, w, c.x).off(("bl", left, 0)).done(w)


@letter("u")
def _(p, c): p.box(0, 0, c.stem, c.x).box(0, 0, c.wide, c.line).box(c.wide - c.stem, 0, c.wide, c.x).off(("bl", 0, 0)).done(c.wide)


def even(c, w): return w - (w - c.stem) % 2


def wedge(p, c, w, low, high):
    """Two strokes that meet at the bottom: v, V and the upper part of Y."""
    p.slope((w - c.stem) // 2, low, 0, high).slope((w - c.stem) // 2, low, w - c.stem, high)


@letter("v")
def _(p, c):
    w = even(c, c.wide)
    wedge(p, c, w, 0, c.x)
    p.done(w)


def double(p, c, w, high, inner):
    """w and W: two cups side by side with the feet drawn in."""
    p.box(0, 0, w, c.line + c.line // 2).box(0, 0, c.stem, high).box(w - c.stem, 0, w, high).box((w - c.stem) // 2, 0, (w + c.stem) // 2, inner)
    nick = max(1, c.stem // 2)
    p.box(0, 0, nick, c.line, False).box(w - nick, 0, w, c.line, False).box((w - c.stem) // 2, 0, (w + c.stem) // 2, c.line, False)


@letter("w")
def _(p, c):
    w = three(c)
    double(p, c, w, c.x, c.x - c.line)
    p.done(w)


@letter("x")
def _(p, c): p.slope(0, 0, c.wide - c.stem, c.x).slope(c.wide - c.stem, 0, 0, c.x).done(c.wide)


@letter("y")
def _(p, c):
    w = c.wide
    p.box(0, 0, c.stem, c.x).box(0, 0, w, c.line).box(w - c.stem, -c.low, w, c.x).box(min(1, c.stem - 1), -c.low, w, c.line - c.low)
    p.off(("bl", 0, 0), ("br", w, -c.low)).done(w)


@letter("z")
def _(p, c): p.box(0, 0, c.wide, c.line).box(0, c.x - c.line, c.wide, c.x).slope(0, c.line, c.wide - c.stem, c.x - c.line).done(c.wide)


# ---- Capitals ------------------------------------------------------------------------------------------------------------------------------

@letter("A")
def _(p, c):
    w, bar = c.wide, max(c.line, round(c.cap * .3))
    p.box(0, 0, c.stem, c.cap).box(w - c.stem, 0, w, c.cap).box(0, c.cap - c.line, w, c.cap).box(0, bar, w, bar + c.line)
    p.off(("tl", 0, c.cap), ("tr", w, c.cap), always=c.line > 1).done(w)


@letter("B")
def _(p, c):
    w, bar, nick = c.wide, middle(c, c.cap), max(1, c.line // 2)
    p.ring(0, 0, w, c.cap, "tr br", always=True).box(0, bar, w, bar + c.line).box(w - nick, bar, w, bar + c.line, False).done(w)


@letter("C")
def _(p, c):
    open_ring(p, c, c.wide, c.cap)
    p.done(c.wide)


@letter("D")
def _(p, c): p.ring(0, 0, c.wide, c.cap, "").off(("tr", c.wide, c.cap), ("br", c.wide, 0), always=True, by=(c.corner if p.soft else max(1, c.line // 2)) + (c.line > 1)).box(
    c.wide - c.stem - 1, c.cap - c.line - 1, c.wide - c.stem, c.cap - c.line, c.line > 1).box(c.wide - c.stem - 1, c.line, c.wide - c.stem, c.line + 1, c.line > 1).done(c.wide)


def comb(p, c, w, foot):
    bar = middle(c, c.cap)
    p.box(0, 0, c.stem, c.cap).box(0, c.cap - c.line, w, c.cap).box(0, bar, w - 1, bar + c.line)
    if foot:
        p.box(0, 0, w, c.line)
    p.done(w)


@letter("E")
def _(p, c): comb(p, c, c.wide - 1, True)


@letter("F")
def _(p, c): comb(p, c, c.wide - 1, False)


@letter("G")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap, True)
    open_ring(p, c, w, c.cap)
    p.box(w - c.stem, c.line, w, bar + c.line).box(c.stem + max(1, c.room // 2 - (c.line == 1)), bar, w, bar + c.line).done(w)


@letter("H")
def _(p, c): p.box(0, 0, c.stem, c.cap).box(c.wide - c.stem, 0, c.wide, c.cap).box(0, middle(c, c.cap), c.wide, middle(c, c.cap) + c.line).done(c.wide)


@letter("I")
def _(p, c):
    side = max(1, c.line)
    p.box(side, 0, side + c.stem, c.cap).box(0, 0, 2 * side + c.stem, c.line).box(0, c.cap - c.line, 2 * side + c.stem, c.cap).done(2 * side + c.stem)


@letter("J")
def _(p, c):
    w = c.wide - 1
    p.box(w - c.stem, 0, w, c.cap).box(0, 0, w, c.line).box(0, 0, c.stem, c.line + c.cap // 5).off(("bl", 0, 0), ("br", w, 0)).done(w)


@letter("K")
def _(p, c):
    p.box(0, 0, c.stem, c.cap)
    arms(p, c, c.wide, c.cap)
    p.done(c.wide)


@letter("L")
def _(p, c): p.box(0, 0, c.stem, c.cap).box(0, 0, c.wide - 1, c.line).done(c.wide - 1)


@letter("M")
def _(p, c):
    w = 3 * c.stem + 2 * max(2, c.line)
    low = c.cap - max(4, round(c.cap * .55))
    p.box(0, 0, c.stem, c.cap).box(w - c.stem, 0, w, c.cap)
    p.slope((w - c.stem) // 2, low, c.stem - 1, c.cap - (c.line > 1)).slope((w - c.stem) // 2, low, w - 2 * c.stem + 1, c.cap - (c.line > 1)).done(w)


@letter("N")
def _(p, c):
    w = c.wide
    p.box(0, 0, c.stem, c.cap).box(w - c.stem, 0, w, c.cap).slope(w - 2 * c.stem + (c.stem > 1), c.line, c.stem - (c.stem > 1), c.cap - c.line + (c.line == 1)).done(w)


def broad(c): return c.wide + max(1, c.line)     # O is wider than the zero, which has no dot


@letter("O")
def _(p, c): p.ring(0, 0, broad(c), c.cap).done(broad(c))


@letter("P")
def _(p, c): p.ring(0, middle(c, c.cap, True), c.wide, c.cap, "tr br").box(0, 0, c.stem, c.cap).done(c.wide)


@letter("Q")
def _(p, c):
    w = broad(c)
    p.ring(0, 0, w, c.cap).slope(w, -max(1, c.line), w - c.stem - max(1, c.room // 3), c.line + max(1, c.line)).done(w + c.stem - 1)


@letter("R")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap, True)
    p.ring(0, bar, w, c.cap, "tr").box(0, 0, c.stem, c.cap).box(w - c.stem, 0, w, bar).box(w - max(1, c.line // 2), bar, w, bar + c.line, False).done(w)


@letter("S")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap)
    snake(p, c, w, c.cap, bar, c.cap // 9)
    p.off(("tl", 0, c.cap), ("bl", 0, bar), ("tr", w, bar + c.line), ("br", w, 0), always=True).off(("tr", w, c.cap), ("bl", 0, 0)).done(w)


@letter("T")
def _(p, c):
    w = even(c, c.wide)
    p.box(0, c.cap - c.line, w, c.cap).box((w - c.stem) // 2, 0, (w + c.stem) // 2, c.cap).done(w)


@letter("U")
def _(p, c): p.box(0, 0, c.stem, c.cap).box(0, 0, c.wide, c.line).box(c.wide - c.stem, 0, c.wide, c.cap).off(("bl", 0, 0), ("br", c.wide, 0)).done(c.wide)


@letter("V")
def _(p, c):
    w, knee = even(c, c.wide), round(c.cap * .55)
    wedge(p, c, w, 0, knee)
    p.box(0, knee, c.stem, c.cap).box(w - c.stem, knee, w, c.cap).done(w)


@letter("W")
def _(p, c):
    w = three(c)
    double(p, c, w, c.cap, round(c.cap * .7))
    p.done(w)


@letter("X")
def _(p, c): p.slope(0, 0, c.wide - c.stem, c.cap).slope(c.wide - c.stem, 0, 0, c.cap).done(c.wide)


@letter("Y")
def _(p, c):
    w, knee = even(c, c.wide), round(c.cap * .4)
    wedge(p, c, w, knee, c.cap)
    p.box((w - c.stem) // 2, 0, (w + c.stem) // 2, knee + 1).done(w)


@letter("Z")
def _(p, c): p.box(0, 0, c.wide, c.line).box(0, c.cap - c.line, c.wide, c.cap).slope(0, c.line, c.wide - c.stem, c.cap - c.line).done(c.wide)


# ---- Digits: all equally wide, so that a number that changes does not move ------------------------------------------------------------------

@letter("0")
def _(p, c): p.ring(0, 0, c.wide, c.cap, always=True).done(c.wide)      # with a dot or a stroke in it, programs that read text took it for an 8


@letter("1")
def _(p, c):
    w, x = c.wide, (c.wide - c.stem) // 2
    flag = max(2, c.line)
    p.box(x, 0, x + c.stem, c.cap).box(x - flag, c.cap - c.line - max(1, c.line // 2), x, c.cap - max(1, c.line // 2)).box(x - flag, 0, x + c.stem + flag, c.line).done(w)


@letter("2")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap)
    p.box(0, 0, w, c.line).box(0, c.cap - c.line, w, c.cap).box(0, c.cap - c.line - c.cap // 7, c.stem, c.cap).box(w - c.stem, bar + (c.line if p.soft else 0), w, c.cap)
    if p.soft:
        p.slope(0, c.line, w - c.stem, bar + c.line + 1)
    else:
        p.box(0, bar, w, bar + c.line).box(0, 0, c.stem, bar + c.line)
    p.off(("tl", 0, c.cap), ("tr", w, c.cap)).done(w)


@letter("3")
def _(p, c):
    w, bar, nick, end = c.wide, middle(c, c.cap), max(1, c.line // 2), c.cap // 7
    p.box(0, 0, w, c.line).box(c.stem, bar, w, bar + c.line).box(0, c.cap - c.line, w, c.cap).box(w - c.stem, 0, w, c.cap)
    p.box(0, 0, c.stem, c.line + end).box(0, c.cap - c.line - end, c.stem, c.cap).box(w - nick, bar, w, bar + c.line, False)
    p.off(("tl", 0, c.cap), ("tr", w, c.cap), ("bl", 0, 0), ("br", w, 0)).done(w)


@letter("4")
def _(p, c):
    w, bar = c.wide, max(2, round(c.cap * .27))
    if p.soft:
        # Closed and leaning: open and upright it was taken for an H.
        x = w - c.stem - max(1, c.line // 2)
        p.box(0, bar, w, bar + c.line).box(x, 0, x + c.stem, c.cap).slope(0, bar + c.line, x - (c.line > 1), c.cap)
        return p.done(w)
    p.box(0, bar, c.stem, c.cap).box(0, bar, w, bar + c.line).box(w - c.stem, 0, w, c.cap).done(w)


@letter("5")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap)
    p.box(0, 0, w, c.line).box(0, bar, w, bar + c.line).box(0, c.cap - c.line, w, c.cap).box(0, bar, c.stem, c.cap).box(w - c.stem, 0, w, bar + c.line)
    p.box(0, 0, c.stem, c.line + c.cap // 7).box(0, c.line, c.stem, bar, False)
    p.off(("tr", w, bar + c.line), ("br", w, 0), always=c.line > 1).off(("bl", 0, 0)).done(w)


@letter("6")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap)
    p.ring(0, 0, w, bar + c.line, "tr br").box(0, 0, c.stem, c.cap).box(0, c.cap - c.line, w - (c.line > 1), c.cap).off(("tl", 0, c.cap), ("bl", 0, 0)).done(w)


@letter("7")
def _(p, c):
    w, knee, x = c.wide, round(c.cap * .5), max(1, (c.wide - c.stem) // 2 - (c.line > 1))
    p.box(0, c.cap - c.line, w, c.cap).box(w - c.stem, c.cap - c.line - 1, w, c.cap).slope(x, knee - c.line, w - c.stem, c.cap - c.line).box(x, 0, x + c.stem, knee - c.line).done(w)


@letter("8")
def _(p, c):
    w, bar, nick = c.wide, middle(c, c.cap), max(1, c.line // 2)
    p.ring(0, 0, w, c.cap, always=True).box(0, bar, w, bar + c.line).box(0, bar, nick, bar + c.line, False).box(w - nick, bar, w, bar + c.line, False).done(w)


@letter("9")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap, True)
    p.ring(0, bar, w, c.cap, "tl bl").box(w - c.stem, 0, w, c.cap).box(min(1, c.line - 1), 0, w, c.line).off(("tr", w, c.cap), ("br", w, 0)).done(w)


# ---- Signs ---------------------------------------------------------------------------------------------------------------------------------

def point(p, c, x, y): p.box(x, y, x + c.stem, y + c.line)


@letter(".")
def _(p, c): point(p, c, 0, 0); p.done(c.stem)


@letter(",")
def _(p, c): p.box(0, 0, c.stem, c.line).box(0, -max(1, c.line), max(1, c.stem - 1), 0).done(c.stem)


@letter(":")
def _(p, c): point(p, c, 0, 0); point(p, c, 0, c.x - c.line - (c.line > 1)); p.done(c.stem)


@letter(";")
def _(p, c): LETTERS[","](p, c); point(p, c, 0, c.x - c.line - (c.line > 1)); p.done(c.stem)


@letter("…")
def _(p, c):
    step = c.stem + max(2, c.line)
    for i in range(3):
        point(p, c, i * step, 0)
    p.done(2 * step + c.stem)


@letter("·", "•")
def _(p, c): p.box(0, c.x // 2 - c.line // 2 - (c.line > 1), c.stem + (c.line > 1), c.x // 2 + c.line - c.line // 2).done(c.stem + (c.line > 1))


@letter("!")
def _(p, c): point(p, c, 0, 0); p.box(0, c.line + max(1, c.line), c.stem, c.cap).done(c.stem)


@letter("¡")
def _(p, c): p.box(0, c.x - c.line, c.stem, c.x).box(0, c.x - c.cap, c.stem, c.x - c.line - max(1, c.line)).done(c.stem)


def query(p, c):
    w, bar = c.wide - 1, middle(c, c.cap)
    x = (w - c.stem) // 2
    p.box(0, c.cap - c.line, w, c.cap).box(0, c.cap - c.line - c.cap // 7, c.stem, c.cap).box(w - c.stem, bar, w, c.cap).box(x, bar, w, bar + c.line).box(x, c.line + max(1, c.line), x + c.stem, bar + c.line)
    p.off(("tl", 0, c.cap), ("tr", w, c.cap), ("br", w, bar)).box(x, 0, x + c.stem, c.line).done(w)


LETTERS["?"] = query


@letter("¿")
def _(p, c):
    query(p, c)
    w, turned = p.width, np.zeros_like(p.on)
    for y in range(c.cap):
        turned[UP - 1 - (y + c.x - c.cap), SIDE:SIDE + w] = p.on[UP - 1 - (c.cap - 1 - y), SIDE:SIDE + w][::-1]
    p.on[:] = turned


@letter("'", "’", "‘")
def _(p, c): p.box(0, c.cap - max(3, c.cap // 3), c.stem, c.cap).done(c.stem)


@letter('"', "“", "”")
def _(p, c):
    step = c.stem + max(1, c.line)
    p.box(0, c.cap - max(3, c.cap // 3), c.stem, c.cap).box(step, c.cap - max(3, c.cap // 3), step + c.stem, c.cap).done(step + c.stem)


@letter("-", "‐")
def _(p, c): p.box(0, c.x // 2 - c.line // 2, c.wide - c.stem, c.x // 2 - c.line // 2 + c.line).done(c.wide - c.stem)


@letter("–", "−")
def _(p, c): p.box(0, c.x // 2 - c.line // 2, c.wide, c.x // 2 - c.line // 2 + c.line).done(c.wide)


@letter("—")
def _(p, c): p.box(0, c.x // 2 - c.line // 2, c.wide * 3 // 2, c.x // 2 - c.line // 2 + c.line).done(c.wide * 3 // 2)


@letter("_")
def _(p, c): p.box(0, -c.line, c.wide, 0).done(c.wide)


def plus(p, c, w, y): p.box(0, y, w, y + c.line).box((w - c.stem) // 2, y - (w - c.line) // 2, (w + c.stem) // 2, y + c.line + (w - c.line) // 2)


@letter("+")
def _(p, c):
    w = even(c, c.wide)
    plus(p, c, w, c.cap // 2 - c.line // 2 - (c.line > 1))
    p.done(w)


@letter("=")
def _(p, c):
    y, apart = c.cap // 2 - c.line - max(1, c.line // 2), 2 * max(1, c.line // 2) + c.line
    p.box(0, y, c.wide, y + c.line).box(0, y + apart, c.wide, y + apart + c.line).done(c.wide)


def tip(p, c, left, w, low, high):
    half = (high - low + 1) // 2
    a, b = (w - c.stem, 0) if left else (0, w - c.stem)
    p.slope(b, high - half, a, high).slope(a, low, b, low + half)


@letter("<", "‹")
def _(p, c): tip(p, c, True, c.wide - 1, 1, c.cap - 1 - (c.cap + 1) % 2); p.done(c.wide - 1)


@letter(">", "›")
def _(p, c): tip(p, c, False, c.wide - 1, 1, c.cap - 1 - (c.cap + 1) % 2); p.done(c.wide - 1)


@letter("×")
def _(p, c):
    w, y = even(c, c.wide), (c.x - c.wide) // 2 + 1
    p.slope(0, y, w - c.stem, y + w - (c.stem - c.line)).slope(w - c.stem, y, 0, y + w - (c.stem - c.line)).done(w)


@letter("*")
def _(p, c):
    w = 3 * c.stem
    top = c.cap
    p.box(c.stem, top - w, 2 * c.stem, top).box(0, top - w + c.stem, w, top - w + 2 * c.stem)
    p.box(0, top - 1, 1, top).box(w - 1, top - 1, w, top).box(0, top - w, 1, top - w + 1).box(w - 1, top - w, w, top - w + 1).done(w)


@letter("/")
def _(p, c): p.slope(0, -(c.line > 1), c.wide - c.stem - 1, c.cap).done(c.wide - 1)


@letter("\\")
def _(p, c): p.slope(c.wide - c.stem - 1, -(c.line > 1), 0, c.cap).done(c.wide - 1)


@letter("|")
def _(p, c): p.box(0, -c.low, c.stem, c.cap).done(c.stem)


@letter("(")
def _(p, c):
    w = c.stem + max(1, c.line)
    p.box(0, 0, c.stem, c.cap - max(1, c.line)).box(w - c.stem, c.cap - c.line, w, c.cap).box(w - c.stem, -max(1, c.line), w, 0).box(0, 0, c.stem, 1)
    p.box(c.stem // 2, c.cap - c.line - 1, w - 1, c.cap - c.line + 1).box(c.stem // 2, -1, w - 1, 1).done(w)


@letter(")")
def _(p, c):
    LETTERS["("](p, c)
    p.on[:, SIDE:SIDE + p.width] = p.on[:, SIDE:SIDE + p.width][:, ::-1].copy()


@letter("[")
def _(p, c): p.box(0, -c.line, c.stem, c.cap).box(0, c.cap - c.line, c.stem + c.line, c.cap).box(0, -c.line, c.stem + c.line, 0).done(c.stem + c.line)


@letter("]")
def _(p, c): p.box(c.line, -c.line, c.line + c.stem, c.cap).box(0, c.cap - c.line, c.line + c.stem, c.cap).box(0, -c.line, c.line + c.stem, 0).done(c.stem + c.line)


@letter("{")
def _(p, c):
    x, w, bar = c.line, 2 * c.line + c.stem, (c.cap - 2 * c.line) // 2
    p.box(x, -c.line, x + c.stem, c.cap).box(x, c.cap - c.line, w, c.cap).box(x, -c.line, w, 0).box(0, bar, x + 1, bar + c.line).off(("tl", x, c.cap), ("bl", x, -c.line)).done(w)


@letter("}")
def _(p, c):
    LETTERS["{"](p, c)
    p.on[:, SIDE:SIDE + p.width] = p.on[:, SIDE:SIDE + p.width][:, ::-1].copy()


@letter("%")
def _(p, c):
    ring, w = 2 * c.stem + max(1, c.line), 2 * (2 * c.stem + max(1, c.line)) + (c.line == 1)
    high = 2 * c.line + max(1, c.line)
    p.ring(0, c.cap - high, ring, c.cap).ring(w - ring, 0, w, high)
    p.slope(c.stem // 2, 0, w - c.stem - c.stem // 2, c.cap)
    p.box(ring, c.cap - high, ring + 1, c.cap - c.line, False).box(w - ring - 1, c.line, w - ring, high, False).done(w)


@letter("#")
def _(p, c):
    w, a, b = 4 * c.stem + 2 * max(1, c.line) - (c.line > 1) * 2, round(c.cap * .27), round(c.cap * .27) + c.line + max(2, c.line)
    first, second = c.stem - (c.line > 1), w - 2 * c.stem + (c.line > 1)
    p.box(first, 0, first + c.stem, c.cap - 1).box(second, 0, second + c.stem, c.cap - 1).box(0, a, w, a + c.line).box(0, b, w, b + c.line).done(w)


@letter("$")
def _(p, c):
    LETTERS["S"](p, c)
    x = (p.width - c.stem) // 2
    p.box(x, c.cap, x + c.stem, c.cap + max(1, c.line)).box(x, -max(1, c.line), x + c.stem, 0)


@letter("&")
def _(p, c):
    w, bar, inner = c.wide + 1, middle(c, c.cap), c.wide - 1
    p.ring(0, 0, w - 1, bar + c.line, "tl bl").ring(0 + (c.line > 1), bar, inner - (c.line > 1), c.cap).box(w - 1 - c.stem, bar, w - 1, bar + c.line, False)
    p.box(w - 1, 0, w, c.line).box(w - 1, bar - 1, w, bar - 1 + c.line, c.line > 1).done(w)


@letter("@")
def _(p, c):
    w = c.wide + c.stem + max(1, c.line)
    p.ring(0, -c.line, w, c.cap - c.line).box(w - c.stem, 0, w, c.line + max(1, c.line) - 1, False)
    p.box(w - 2 * c.stem - max(1, c.line), c.line + max(1, c.line) - 1, w - c.stem, 2 * c.line + max(1, c.line) - 1)
    a = c.stem + max(1, c.line)
    p.ring(a, c.line + max(1, c.line) - 1, w - c.stem, c.cap - 2 * c.line - max(1, c.line) + 1, "").done(w)


@letter("^")
def _(p, c):
    w = even(c, c.wide)
    p.slope(0, c.cap - w // 2, (w - c.stem) // 2, c.cap).slope(w - c.stem, c.cap - w // 2, (w - c.stem) // 2, c.cap).done(w)


@letter("~")
def _(p, c):
    w, y, half = c.wide + 1, c.x // 2 - c.line // 2, (c.wide + 1) // 2
    p.box(0, y, half + c.stem // 2, y + c.line).box(half - c.stem // 2, y - 1, w, y + c.line - 1).box(0, y - 1, c.stem, y + c.line).box(w - c.stem, y - 1, w, y + c.line).done(w)


@letter("`")
def _(p, c): p.slope(max(1, c.line), c.cap - max(2, c.line + 1), 0, c.cap).done(c.stem + max(1, c.line))


@letter("°")
def _(p, c):
    w = 2 * c.stem + max(2, c.line)
    p.ring(0, c.cap - 2 * c.line - max(2, c.line), w, c.cap).done(w)


@letter("§")
def _(p, c):
    LETTERS["s"](p, c)
    w, lower = p.width, p.on.copy()
    shift = c.cap - c.x + c.line
    p.on[:] = False
    p.on[:-shift] |= lower[shift:]
    p.on[c.line:] |= lower[:-c.line]
    p.done(w)


@letter("€")
def _(p, c):
    open_ring(p, c, c.wide + 1, c.cap)
    bar = middle(c, c.cap)
    p.box(-1, bar + c.line - 1, c.wide - c.stem, bar + 2 * c.line - 1).box(-1, bar - c.line - 1 + (c.line == 1), c.wide - c.stem, bar - 1 + (c.line == 1)).done(c.wide + 1)


@letter("£")
def _(p, c):
    x, bar = 1, middle(c, c.cap)
    w = c.wide
    p.box(x, 0, x + c.stem, c.cap).box(0, 0, w, c.line).box(x, c.cap - c.line, w - 1, c.cap).box(0, bar, w - 2, bar + c.line).box(w - 1 - c.stem, c.cap - c.line - c.cap // 7, w - 1, c.cap)
    p.off(("tl", x, c.cap), ("tr", w - 1, c.cap)).done(w)


# Arrows as the menus use them: a line with a head of the same stroke.
def arrow(p, c, turn):
    n = c.wide + 1 + (c.wide + 1 - c.line) % 2
    shape = np.zeros((n, n), bool)
    first, reach = (n - c.line) // 2, (n - c.line) // 2
    shape[first:first + c.line, :] = True
    for step in range(reach + 1):
        for row in (first - step, first + c.line - 1 + step):
            shape[row, max(0, step):step + c.stem + (c.line > 1)] = True
    shape = np.rot90(shape, turn)
    top = max(0, (c.cap - n) // 2) + n
    p.on[UP - top:UP - top + n, SIDE:SIDE + n] = shape
    p.done(n)


for name, quarter in (("←", 0), ("↓", 1), ("→", 2), ("↑", 3)):
    LETTERS[name] = (lambda quarter: lambda p, c: arrow(p, c, quarter))(quarter)


# ---- Accents of Western Europe --------------------------------------------------------------------------------------------------------------

def mark(p, c, kind, mid2, base):
    """Draws one accent whose middle is mid2 / 2 and whose lowest row is base."""
    t, s = c.line, c.stem
    if kind == "two dots":
        apart = max(1, c.room // 2 - (c.room % 2 == 0 and c.line > 1) + (c.line == 1))
        left = (mid2 - apart) // 2 - s
        p.box(left, base, left + s, base + t).box(left + s + apart, base, left + 2 * s + apart, base + t)
    elif kind == "ring":
        w = 2 * max(1, s - 1) + max(1, t) + (t == 1)
        left, thin = (mid2 - w) // 2, max(1, t - 1)
        p.box(left, base, left + w, base + 2 * thin + max(1, t)).box(left + max(1, s - 1), base + thin, left + w - max(1, s - 1), base + thin + max(1, t), False)
    elif kind in ("acute", "grave"):
        run, high = max(1, t), t + 1
        left = (mid2 - run - s) // 2
        p.slope(*((left, base, left + run, base + high) if kind == "acute" else (left + run, base, left, base + high)))
    elif kind in ("roof", "caron"):
        run, high = max(1, t), t + (t > 1)
        left = (mid2 - 2 * run - s) // 2
        a, b = (base, base + high)
        for step in range(high):
            out = floor(run * (high - 1 - step) / max(1, high - 1) + .5) if high > 1 else 0
            y = a + step if kind == "roof" else b - 1 - step
            p.box(left + run - out, y, left + run - out + s, y + 1).box(left + run + out, y, left + run + out + s, y + 1)
        if high == 1:
            p.box(left, base, left + 2 * run + s, base + 1)
    elif kind == "wave":
        w, lift = 2 * s + max(2, 2 * t), max(1, t // 2)
        left, half = (mid2 - w) // 2, w // 2
        p.box(left, base + lift, left + half, base + lift + t).box(left + half, base, left + w, base + t).box(left, base, left + max(1, s - 1), base + t).box(left + w - max(1, s - 1), base + lift, left + w, base + lift + t)


KINDS = {"\u0300": "grave", "\u0301": "acute", "\u0302": "roof", "\u0303": "wave", "\u0308": "two dots", "\u030a": "ring", "\u030c": "caron"}
ACCENTED = "ÀÁÂÃÄÅÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝŸŠŽàáâãäåèéêëìíîïñòóôõöùúûüýÿšž"


def accented(name):
    base, accent = unicodedata.normalize("NFD", name)

    def draw(p, c):
        LETTERS["ı" if base == "i" else base](p, c)
        w = p.width
        if base in "iI":
            # The accent is wider than the letter; the letter moves in instead of the accent sticking out.
            side = max(0, max(2, c.line + 1) - (w - c.stem) // 2)
            p.on[:] = np.roll(p.on, side, 1)
            p.done(w + 2 * side)
        mark(p, c, KINDS[accent], p.width, (c.x if base.islower() else c.cap) + max(1, c.line // 2))
    return draw


for name in ACCENTED:
    LETTERS[name] = accented(name)


def cedilla(base):
    def draw(p, c):
        LETTERS[base](p, c)
        x = (p.width - c.stem) // 2
        p.box(x, -max(1, c.line), x + c.stem, 0).box(x - max(1, c.line // 2), -c.line - max(1, c.line), x + c.stem - (c.line > 1), -max(1, c.line))
    return draw


LETTERS["ç"], LETTERS["Ç"] = cedilla("c"), cedilla("C")


@letter("ß")
def _(p, c):
    w, bar = c.wide, middle(c, c.cap)
    p.box(0, 0, c.stem, c.cap).box(0, c.cap - c.line, w - 1, c.cap).box(w - 1 - c.stem, bar, w - 1, c.cap).box(c.stem + 1, bar, w, bar + c.line).box(w - c.stem, 0, w, bar + c.line)
    p.box(c.stem + 1, 0, w, c.line).off(("tl", 0, c.cap), ("tr", w - 1, c.cap), ("tr", w, bar + c.line), ("br", w, 0)).done(w)


def joined(p, c, first, second):
    """æ, œ and their capitals: two letters that share a stem."""
    LETTERS[first](p, c)
    w, left = p.width, p.on.copy()
    p.on[:] = False
    LETTERS[second](p, c)
    p.on[:] = np.roll(p.on, w - c.stem, 1) | left
    p.done(w - c.stem + p.width)


for name, pair in {"æ": "ae", "œ": "oe", "Æ": "AE", "Œ": "OE"}.items():
    LETTERS[name] = (lambda pair: lambda p, c: joined(p, c, *pair))(pair)


def struck(base):
    def draw(p, c):
        LETTERS[base](p, c)
        high = c.x if base == "o" else c.cap
        p.slope(c.stem - 1, 0, p.width - 2 * c.stem + 1, high, max(1, c.stem - 1))
        p.box(p.width - c.stem, high, p.width + (c.line == 1), high + max(1, c.line // 2)).box(-(c.line == 1), -max(1, c.line // 2), c.stem, 0)
    return draw


LETTERS["ø"], LETTERS["Ø"] = struck("o"), struck("O")


@letter("«")
def _(p, c):
    w, high = c.stem + max(2, c.line), 2 * max(2, c.line) + 1
    y = max(0, (c.x - high) // 2)
    tip(p, c, True, w, y, y + high)
    one = p.on.copy()
    step = w + max(1, c.line // 2)
    p.on[:] = np.roll(one, step, 1) | one
    p.done(step + w)


@letter("»")
def _(p, c):
    LETTERS["«"](p, c)
    p.on[:, SIDE:SIDE + p.width] = p.on[:, SIDE:SIDE + p.width][:, ::-1].copy()


@letter("©")
def _(p, c):
    w = c.wide + 2 * (c.stem + 1)
    p.ring(0, 0, w, c.cap)
    a, b = c.stem + 1 + (c.line == 1), c.line + 1 + (c.line == 1)
    p.box(a, b, w - a, c.cap - b).box(a + c.stem, b + c.line, w - a, c.cap - b - c.line, False).done(w)


# ---- Whole pixels closer together where two shapes leave a hole ------------------------------------------------------------------------------

LOW = set(".,…_")


def closer(c, a, b):
    """Kerning in real pixels. Digits never move, so numbers keep their width."""
    if a.isdigit() or b.isdigit():
        return 0
    step = max(1, c.line // 2)
    if a in "TYVFPrf7" and b in LOW or a in LOW and b in "TYV":
        return 2 * step if a in "TYVFP" else step
    if a in "TY" and b in "acdegmnopqrsuvwxyz" or a == "L" and b in "TYV'’\"" or a in "TY" and b == "A" or a == "A" and b in "TYV":
        return step
    return 0


def draw(name, c, soft):
    """The letter as rows of pixels: (picture, how far its left edge lies right of the start, rows of it above the baseline, its width)."""
    pen = Pen(c, soft)
    LETTERS[name](pen, c)
    rows, columns = np.where(pen.on.any(1))[0], np.where(pen.on.any(0))[0]
    if not len(rows):
        return np.zeros((0, 0), bool), 0, 0, pen.width
    return pen.on[rows[0]:rows[-1] + 1, columns[0]:columns[-1] + 1], int(columns[0]) - SIDE, UP - int(rows[0]), pen.width


def space(c): return c.stem + max(2, c.room - 1)
