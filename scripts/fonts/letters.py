"""Our own coarse pixel fonts: every letter is a grid, and every stroke and every gap in it is a whole cell.

Three designs at different distances from today's font. REPAIRED is written down; TALLER and HALFWAY are stretched from it by doubling a row or
a column of a letter, and drawn by hand where that would bend a slope. A grid is its rows from the top, with | before the rows below the line.
"""
import unicodedata
from dataclasses import dataclass

import numpy as np


@dataclass(frozen=True)
class Design:
    name: str
    cap: int        # height of the capitals and digits, in cells
    x: int          # of the small letters
    up: int         # of b, d, f, h, k and l
    line: int       # what a size means: at line x 2 real pixels a cell has 2
    space: int      # a space; with the gap after a letter, words are one cell further apart
    step: int       # how many times the grids below were stretched


REPAIRED, TALLER, HALFWAY = DESIGNS = (Design("Repaired", 6, 5, 7, 8, 2, 0), Design("Taller", 7, 5, 7, 8, 3, 1), Design("Halfway", 8, 6, 8, 9, 3, 2))
CELLS = (2, 3, 4, 5, 6, 8)      # real pixels for a cell; with one, nobody can read it

# The body of the small letters. Then which row HALFWAY doubles, and which column both others double (none: -).
SMALL = {
    "a": (".##. ...# .### #..# .###", 3, 1), "b": ("###. #..# #..# #..# ###.", 2, 1), "c": (".### #... #... #... .###", 2, 1), "d": (".### #..# #..# #..# .###", 2, 1),
    "e": (".##. #..# #### #... .###", 1, 1), "g": (".### #..# #..# #..# .###|...# ###.", 2, 1), "h": ("###. #..# #..# #..# #..#", 2, 1), "ı": ("# # # # #", 2, None),
    "j": (".# .# .# .# .#|.# #.", 2, None), "m": ("###.##. #..#..# #..#..# #..#..# #..#..#", 2, None), "n": ("###. #..# #..# #..# #..#", 2, 1),
    "o": (".##. #..# #..# #..# .##.", 2, 1), "p": ("###. #..# #..# #..# ###.|#... #...", 2, 1), "q": (".### #..# #..# #..# .###|...# ...#", 2, 1),
    "r": ("#.## ##.. #... #... #...", 3, None), "s": (".### #... .##. ...# ###.", 3, 1), "u": ("#..# #..# #..# #..# .###", 1, 1), "v": ("#...# #...# .#.#. .#.#. ..#..", 0, None),
    "w": ("#..#..# #..#..# #..#..# #.#.#.# .#...#.", 1, None), "x": ("#...# .#.#. ..#.. .#.#. #...#", 2, None), "y": ("#..# #..# #..# #..# .###|...# ###.", 1, 1),
    "z": ("#### ..#. .#.. #... ####", 1, None), "k": ("#..# #.#. ##.. #.#. #..#", 2, None), "l": ("# # # # #", 2, None), "f": ("### .#. .#. .#. .#.", 2, None),
    "t": ("### .#. .#. .#. .##", 2, None),
}
# What stands on the body: rows from the top of the tall letters down to it.
ABOVE = {"b": "#...", "d": "...#", "h": "#...", "k": "#...", "l": "#", "f": (".##", ".#."), "t": ".#."}

# Capitals, digits and signs as high as them. Then the rows TALLER and HALFWAY double, and the column (TALLER widens only digits).
TALL = {
    "A": (".###. #...# #...# ##### #...# #...#", 5, 1, 2), "B": ("####. #...# ####. #...# #...# ####.", 1, 4, 2), "C": (".#### #.... #.... #.... #.... .####", 2, 2, 2),
    "D": ("####. #...# #...# #...# #...# ####.", 2, 2, 2), "E": ("#### #... ###. #... #... ####", 1, 4, 1), "F": ("#### #... ###. #... #... #...", 1, 4, 1),
    "G": (".#### #.... #..## #...# #...# .###.", 1, 4, 2), "H": ("#...# #...# ##### #...# #...# #...#", 0, 5, 2), "I": ("### .#. .#. .#. .#. ###", 2, 2, None),
    "J": ("...# ...# ...# ...# #..# .##.", 1, 1, 1), "K": ("#...# #..#. ###.. #..#. #...# #...#", 4, 0, None), "L": ("#... #... #... #... #... ####", 2, 2, 1),
    "M": ("#...# ##.## #.#.# #.#.# #...# #...#", 4, 4, None), "N": ("#...# ##..# #.#.# #..## #...# #...#", 4, 0, None), "O": (".###. #...# #...# #...# #...# .###.", 2, 2, 2),
    "P": ("####. #...# #...# ####. #.... #....", 4, 1, 2), "Q": (".###. #...# #...# #.#.# #..#. .##.#", 1, 1, 1), "R": ("####. #...# ####. #.#.. #..#. #...#", 1, 6, None),
    "S": (".#### #.... .###. ....# ....# ####.", 1, 4, 2), "T": ("##### ..#.. ..#.. ..#.. ..#.. ..#..", 2, 2, None), "U": ("#...# #...# #...# #...# #...# .###.", 2, 2, 2),
    "V": ("#...# #...# #...# .#.#. .#.#. ..#..", 0, 0, None), "W": ("#..#..# #..#..# #..#..# #..#..# #.#.#.# .#...#.", 0, 0, None),
    "X": ("#...# .#.#. ..#.. ..#.. .#.#. #...#", 0, 6, None), "Y": ("#...# #...# .#.#. ..#.. ..#.. ..#..", 4, 0, None), "Z": ("##### ...#. ..#.. .#... #.... #####", 1, 5, None),
    "0": (".##. #..# #..# #..# #..# .##.", 2, 2, 1), "1": ("..#. .##. ..#. ..#. ..#. .###", 2, 2, 0), "2": (".##. #..# ...# .##. #... ####", 1, 5, 1),
    "3": ("###. ...# .##. ...# ...# ###.", 1, 4, 1), "4": ("..## .#.# #..# #### ...# ...#", 2, 0, 1), "5": ("#### #... ###. ...# ...# ###.", 3, 1, 1),
    "6": (".##. #... ###. #..# #..# .##.", 1, 4, 1), "7": ("#### ...# ..#. ..#. .#.. .#..", 5, 1, 1), "8": (".##. #..# .##. #..# #..# .##.", 1, 4, 1),
    "9": (".##. #..# #..# .### ...# .##.", 4, 1, 1),
    "!": ("# # # # . #", 0, 0, None), "?": (".##. #..# ..#. .#.. .... .#..", 1, 1, 1), "(": (".# #. #. #. #. .#", 2, 2, None), ")": ("#. .# .# .# .# #.", 2, 2, None),
    "[": ("## #. #. #. #. ##", 2, 2, None), "]": ("## .# .# .# .# ##", 2, 2, None), "{": (".## .#. #.. .#. .#. .##", 1, 4, None), "}": ("##. .#. ..# .#. .#. ##.", 1, 4, None),
    "/": ("..# ..# .#. .#. #.. #..", 0, 5, None), "\\": ("#.. #.. .#. .#. ..# ..#", 0, 5, None), "|": ("# # # # # #|#", 0, 0, None),
    "%": ("##..# ##..# ...#. ..#.. .#.## #..##", 2, 3, None), "#": (".#.#. ##### .#.#. .#.#. ##### .#.#.", 2, 0, None), "$": ("..#.. .#### #.... .###. ....# ####.|..#..", 2, 5, None),
    "&": (".##.. #..#. .##.. #.#.# #..#. .##.#", 1, 4, None), "@": (".####. #....# #.##.# #.#### #..... .####.", 1, 1, None), "£": ("..##. .#..# .#... ###.. .#... #####", 2, 4, None), "§": (".### #... .##. #..# .##. ...# ###.", 4, 4, None),
    "ß": (".##. #..# #.#. #..# #..# #.#.", 1, 4, None),
}
# Signs of one size: rows, and how many cells the lowest is above the line. "top" hangs from the height of the capitals.
SIGNS = {
    ".": ("#", 0), ",": ("#|#", 0), ":": ("# . . #", 0), ";": ("# . . #|#", 0), "…": ("#.#.#", 0), "·": ("#", 2), "•": ("## ##", 1), "'": ("# #", "top"), "’": ("# #", "top"), "‘": ("# #", "top"),
    '"': ("#.# #.#", "top"), "“": ("#.# #.#", "top"), "”": ("#.# #.#", "top"), "-": ("###", 2), "–": ("####", 2), "−": ("####", 2), "—": ("######", 2), "_": ("|####", 0),
    "+": ("..#.. ..#.. ##### ..#.. ..#..", 0), "=": ("#### .... ####", 1), "<": ("..# .#. #.. .#. ..#", 0), ">": ("#.. .#. ..# .#. #..", 0), "×": ("#.# .#. #.#", 1), "*": ("#.# .#. #.#", "top"),
    "^": (".#. #.#", "top"), "~": (".##.# #.##.", 2), "`": ("#. .#", "top"), "°": (".#. #.# .#.", "top"), "«": (".#.# #.#. .#.#", 1), "»": ("#.#. .#.# #.#.", 1), "‹": (".# #. .#", 1), "›": ("#. .# #.", 1),
    "←": ("..#.. .#... ##### .#... ..#..", 0), "→": ("..#.. ...#. ##### ...#. ..#..", 0), "↑": ("..#.. .###. #.#.# ..#.. ..#..", 0), "↓": ("..#.. ..#.. #.#.# .###. ..#..", 0),
    "€": ("..### .#... ####. .#... ####. .#... ..###", 0), "©": (".####. #....# #.##.# #.#..# #.##.# #....# .####.", 0), "¡": ("# . # # #|#", 0), "¿": (".#.. .... .#.. #... #..#|.##.", 0),
}
# Slopes that doubling would bend.
OWN = {
    "Taller": {
        "k": "#...# #..#. ###.. #..#. #...#", "z": "##### ...#. ..#.. .#... #####", "K": "#...# #..#. #.#.. ##... #.#.. #..#. #...#", "X": "#...# #...# .#.#. ..#.. .#.#. #...# #...#",
        "Z": "##### ....# ...#. ..#.. .#... #.... #####", "2": ".###. #...# ....# ...#. ..#.. .#... #####", "4": "...#. ..##. .#.#. #..#. ##### ...#. ...#.", "7": "##### ....# ...#. ...#. ..#.. ..#.. ..#..",
        "1": "..#.. .##.. ..#.. ..#.. ..#.. ..#.. .###.",
    },
    "Halfway": {
        "k": "#...# #..#. ###.. #..#. #...# #...#", "z": "##### ...#. ..#.. .#... #.... #####", "K": "#....# #...#. #..#.. ###... #..#.. #...#. #....# #....#", "X": "#...# #...# .#.#. ..#.. ..#.. .#.#. #...# #...#",
        "Z": "###### ....#. ....#. ...#.. ..#... .#.... .#.... ######", "2": ".###. #...# ....# ....# ...#. ..#.. .#... #####", "4": "...#. ..##. .#.#. .#.#. #..#. ##### ...#. ...#.",
        "7": "##### ....# ....# ...#. ...#. ..#.. ..#.. ..#..", "1": "..#.. .##.. ..#.. ..#.. ..#.. ..#.. ..#.. .###.",
        "M": "#....# ##..## #.##.# #.##.# #....# #....# #....# #....#", "N": "#....# ##...# #.#..# #.#..# #..#.# #..#.# #...## #....#", "R": "#####. #....# #....# #####. #..#.. #...#. #....# #....#",
        "Q": ".####. #....# #....# #....# #....# #..#.# #...#. .###.#", "x": "#...# .#.#. ..#.. ..#.. .#.#. #...#",
    },
}


def parts(grid):
    above, _, below = grid.partition("|")
    return above.split(), below.split()


def widened(rows, column):
    return rows if column is None else [row[:column] + row[column] + row[column:] for row in rows]


def doubled(rows, row):
    return rows[:row] + [rows[row]] + rows[row:]


def grid(name, d):
    """The rows of a letter, and how many of them are below the line."""
    own = OWN.get(d.name, {}).get(name)
    if name == "i":
        body = ["#"] * (d.x if d.up > d.x + 1 else d.x - 1)
        return ["#", "."] + body, 0
    if name in SMALL:
        body, row, column = SMALL[name]
        above, below = parts(own or body)
        if not own:
            above = doubled(above, row) if d.step == 2 else above
            if d.step:
                above, below = widened(above, column), widened(below, column)
        if name in ABOVE:
            over, more = ABOVE[name], 1 if name == "t" else d.up - d.x
            over = [over[0]] + [over[1]] * (more - 1) if isinstance(over, tuple) else [over] * more
            if d.step and not isinstance(ABOVE[name], tuple) and len(over[0]) > 1:
                over = [row + "." * (len(above[0]) - len(row)) if row[0] == "#" or name == "t" else "." * (len(above[0]) - len(row)) + row for row in over]
            above = over + above
        elif name == "j":
            above = [".#", ".."] + above[0 if d.up > d.x + 1 else 1:]
        return above + below, len(below)
    if name in TALL:
        rows, first, second, column = TALL[name]
        above, below = parts(own or rows)
        if not own:
            wider = column is not None and (d.step == 2 or d.step == 1 and name.isdigit())
            for row in (first, second)[:d.step]:
                above = doubled(above, row)
            above = widened(above, column) if wider else above
        return above + below, len(below)
    rows, rise = SIGNS[name]
    above, below = parts(rows)
    if name in ":;":
        above = above[:1] + ["."] * (d.x - 2) + above[-1:]
    if rise == "top":
        rise = d.cap - len(above)
    elif d.step and len(above) in (1, 2, 3, 5) and name not in ".,…_¡¿":
        rise += d.step // 2 if len(above) < 5 else (d.cap - 5) // 2
    return above + ["." * len(above[0])] * rise + below if above else below, len(below)


# ---- Accents of Western Europe, one free row above the letter --------------------------------------------------------------------------------

MARKS = {"\u0300": "#. .#", "\u0301": ".# #.", "\u0302": ".#. #.#", "\u0303": ".#.# #.#.", "\u0308": "#.#", "\u030a": ".#. #.# .#.", "\u030c": "#.# .#."}
ACCENTED = "ÀÁÂÃÄÅÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝŸŠŽàáâãäåèéêëìíîïñòóôõöùúûüýÿšž"
JOINED = {"æ": "ae", "œ": "oe", "Æ": "AE", "Œ": "OE"}
LETTERS = [*SMALL, "i", *TALL, *SIGNS, *ACCENTED, *JOINED, *"çÇøØ"]


def shape(name, d):
    """Any letter there is, with what grid() lacks put together from it."""
    if name in ACCENTED:
        base, accent = unicodedata.normalize("NFD", name)
        rows, below = grid("ı" if base == "i" else base, d)
        over = MARKS[accent].split()
        wide = max(len(rows[0]), len(over[0]))
        if (wide - len(over[0])) % 2 and accent == "\u0308" and wide > 3:
            over = ["#" + "." * (len(over[0]) - 1) + "#"]       # two dots go apart by one where they would stand aside
        middle = lambda row: "." * ((wide - len(row)) // 2) + row + "." * (wide - len(row) - (wide - len(row)) // 2)
        return [middle(row) for row in over] + ["." * wide] + [middle(row) for row in rows], below
    if name in JOINED:
        (left, _), (right, _) = (grid(n, d) for n in JOINED[name])
        # Both share the stroke between them.
        return [a[:-1] + ("#" if "#" in a[-1] + b[0] else ".") + b[1:] for a, b in zip(left, right)], 0
    if name in ("ç", "Ç"):
        rows, _ = grid("c" if name == "ç" else "C", d)
        wide = len(rows[0])
        return rows + ["..#" + "." * (wide - 3), ".#" + "." * (wide - 2)], 2
    if name in ("ø", "Ø"):
        rows, _ = grid("o" if name == "ø" else "O", d)
        high, wide = len(rows), len(rows[0])
        out = []
        for y, row in enumerate(rows):
            x = round((wide - 1) * (1 - y / (high - 1)))
            out.append(row[:x] + "#" + row[x + 1:])
        return out, 0
    return grid(name, d)


def draw(name, d):
    """A letter as (picture in cells, how many of its rows are above the line, cells to the next letter)."""
    rows, below = shape(name, d)
    picture = np.array([[c == "#" for c in row] for row in rows], bool)
    return picture, len(rows) - below, len(rows[0]) + 1

