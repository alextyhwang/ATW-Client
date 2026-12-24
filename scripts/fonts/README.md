# Our own pixel fonts

A proposal: the launcher and the game still use `res/fonts/Minecraft.ttf`. `letters.py` draws two designs, each in a regular and a bold weight.

- **Soft** has round corners and real slopes.
- **Block** is square like the wordmark.

```
python scripts/fonts/generate.py OUT --design soft
python scripts/fonts/readability.py OUT
```

## How a letter is made

A letter is put together from bars, and a size says how many real pixels a bar, the room between two bars and the heights take (`SIZES`). So every size has its own drawing with whole, even strokes, and
nothing is scaled but by 2, 3 or 4. That gives 14, 16, 20, 24, 28, 32, 40, 48 and larger, where a font on one grid of eight only has 16, 24, 32. The 12 has strokes of one pixel and is hard to read.

- The two openings of e, a and s decide the height of the small letters: below one stroke they close up for the eye. Only 14 has less, one pixel.
- Digits are equally wide and are never moved closer together, so a number that changes stands still.
- The zero is empty. With a dot or a stroke in it, programs that read text took it for an 8. O is wider instead.
- `closer` moves pairs such as "To" together by whole pixels. Whoever draws letter by letter has to ask for it as well.
- `generate.py` writes one file for each size, called "ATW Soft 16". At another size than its own or a multiple, its edges are blurred.

None of it is traced from another font. Neither a resource pack's letters nor pictures of them belong in the repository: `--pack` takes a pack's `ascii.png` from outside for a comparison.

## The test

`readability.py` compares the candidates of `faces.py`, drawn as the client draws them: three programs read words of our menus, a small network that only knows ordinary fonts reads single letters, and
openings and widths are measured. A program is no eye. Its numbers rank fonts, they do not say how many letters a person gets wrong, and it does not notice whether a font is beautiful.
