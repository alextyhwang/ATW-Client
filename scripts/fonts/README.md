# Our own pixel fonts

Proposals: the launcher and the game still use `res/fonts/Minecraft.ttf`. `letters.py` has three designs at different distances from it, all with its large square pixels.

| Design | Capitals | Small letters | What differs from today |
| --- | --- | --- | --- |
| Repaired | 6 cells | 5 | capitals as large as today; small letters half a cell taller, so that e, a, s and g have room |
| Taller | 7 | 5 | higher capitals, small letters and digits one cell wider |
| Halfway | 8 | 6 | one cell higher again, wider capitals |

```
python scripts/fonts/generate.py OUT
python scripts/fonts/readability.py OUT
```

## Rules for a letter

- **A cell is one pixel of the interface**: 2, 3, 4 or more real pixels, the same for everything on the screen. Every stroke and every gap is one cell, also the gap between two letters. Nothing is ever drawn at
  a size in between, and a title is the same letters at twice the cell.
- Today's font breaks this in its small letters, which are 4½ cells high: the gap above the bar of its e is one real pixel at 16 and at 24, and closes for the eye.
- e, a and s have three strokes and two gaps, so the small letters cannot have fewer than 5 cells.
- Digits are equally wide, so a number that changes stands still. The zero is empty: with a dot in it, programs that read text took it for an 8.
- The w has its feet drawn in at the bottom, or it is taken for a u.
- The letters are drawn on grids of our own, not traced. At this size there are few ways to draw an o or an H, so some look the same in every such font.

Neither a resource pack's letters nor pictures of them belong in the repository.

## The test

`readability.py` compares the fonts in `faces.py`, drawn as the client draws them: three programs read words of our menus, a small network that only knows ordinary fonts reads single letters, and
openings and widths are measured. A program is no eye. Its numbers rank fonts, they do not say how many letters a person gets wrong, and it does not notice whether a font has the right look.
