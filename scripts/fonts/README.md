# ATW Pixel, our own font

Launcher and game use `res/fonts/ATW-Pixel.ttf`. Its letters are grids in `letters.py`; `generate.py` writes the file, and `scripts/tests/test_font.py` checks that both belong together.

```
python scripts/fonts/generate.py
python scripts/fonts/readability.py OUT
```

## Rules for a letter

- **A cell is one pixel of the interface**: 2 to 6 real pixels, the same for everything on the screen. Every stroke and every gap is one cell, also the gap between two letters. Nothing is ever drawn
  at a size in between, and a title is the same letters with a larger cell.
- Capitals, digits and l are 7 cells high, small letters 5, and g, p and y go 2 below the line. So a line needs 9 cells and one free, and an accent stands up to 4 above the capitals.
- e, a and s have three strokes and two gaps, so the small letters cannot have fewer than 5 cells. Minecraft's own font squeezes them there, and its e closes for the eye.
- **The bold is a softer one than Minecraft's**, which doubles a stroke: 3 instead of 2 real pixels, 4 instead of 3, 6 instead of 4. The gap between two letters pays for it, so a name is as long as without.
  The game adds the pixels itself (`Type.stronger`). For the launcher they are in files, and a cell of 3 or 5 real pixels has one of its own (`ATW-Pixel-Bold-3.ttf`), because half of it is no whole pixel.
  [Which names are bold](../../docs/UI_DESIGN.md#design-rules).
- Digits are equally wide, so a number that changes stands still.
- **Names and codes are read too.** I has feet, l is a bare stroke, 1 has a flag and a foot. The zero has a stroke in it, or it would be an O. The 5 has square shoulders and a hook, the S neither.
- The w has its feet drawn in at the bottom, or it is taken for a u.
- The font has Latin letters with the accents of Western Europe, and the signs our menus use. `Type.canDraw` says whether a text can be drawn; other scripts and emoji show in the game's or the
  system's font.

All of it is drawn by us, nothing is traced from another font, and it has the license of ATW Client. Neither a resource pack's letters nor pictures of them belong in the repository.

`MapLetters` on the map is a set of its own: five by five pixels of the map, not text.

## Is a font easy to read

`readability.py` compares ours with others (`--with FILE.ttf 8`), drawn as the client draws them: three programs read words of our menus, a small network that only knows ordinary fonts reads single
letters, and openings and widths are measured. A program is no eye. Its numbers rank fonts, they do not say how many letters a person gets wrong, and it does not notice whether a font has the right look.
