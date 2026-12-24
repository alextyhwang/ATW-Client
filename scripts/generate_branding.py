"""Regenerate the in-game ATW artwork (developer tools: Pillow and ImageMagick).

App icons come from generate_app_icons.py.
"""
from pathlib import Path
import io
import re
import subprocess
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "res"
OUT = RES / "branding"


def pixel_mark(text, cell):
    """White pixel lettering over one hard dark shadow cell, with this many pixels for a cell.

    The letters live in the Rebrand mod's Wordmark.java, which draws the same mark in the
    menus. Its spacing is the only one there is: 4/3 of a cell between letters and 14/3
    between words, in whole pixels.
    """
    source = (ROOT / "weave-mods/atw-rebrand/src/main/java/com/atw/rebrand/skin/Wordmark.java").read_text(encoding="utf-8")
    shapes = {name: re.findall(r'"([#.]+)"', rows) for name, rows in re.findall(r"LETTERS\.put\('(\w)', new String\[\]\{(.*?)\}\)", source)}
    gap, word = int(cell * 4 / 3 + .5), int(cell * 14 / 3 + .5)
    places, x = [], 0
    for at, letter in enumerate(text):
        if letter == " ":
            x += word; continue
        if at and text[at - 1] != " ": x += gap
        places.append((x, shapes[letter])); x += cell * len(shapes[letter][0])
    shape = Image.new("L", (x, 10 * cell))
    for left, rows in places:
        for y, row in enumerate(rows):
            for column, square in enumerate(row):
                if square == "#": shape.paste(255, (left + cell * column, cell * y, left + cell * column + cell, cell * y + cell))
    mark = Image.new("RGBA", (x, 11 * cell))
    mark.paste("#191a20", (0, cell), shape)
    mark.paste("white", (0, 0), shape)
    return mark


def fit(text, size):
    """Center the mark at the largest whole number of pixels per cell, or shrink it for tiny icons."""
    canvas, cell = Image.new("RGBA", size), 0
    while (larger := pixel_mark(text, cell + 1)).width <= size[0] and larger.height <= size[1]: mark, cell = larger, cell + 1
    if cell < 2: (mark := pixel_mark(text, 3)).thumbnail(size, Image.Resampling.LANCZOS)
    canvas.alpha_composite(mark, ((size[0] - mark.width) // 2, (size[1] - mark.height) // 2))
    return canvas


def main():
    OUT.mkdir(exist_ok=True)
    label = Image.open(io.BytesIO(subprocess.check_output([
        "magick", "-background", "none", "-density", "600",
        str(RES / "ui/window/label-atw.svg"), "png:-"]))).convert("RGBA")
    icon = Image.new("RGBA", (1024, 1024))
    draw = ImageDraw.Draw(icon)
    draw.rounded_rectangle((64, 64, 960, 960), 190, fill="#202021")
    draw.rounded_rectangle((64, 48, 960, 916), 190, fill="#2c2c2c")
    draw.rounded_rectangle((68, 48, 956, 892), 185, fill="#343435", outline="#565658", width=5)
    draw.rounded_rectangle((118, 99, 906, 831), 138, fill="#252526")
    word = label.copy(); word.thumbnail((682, 380), Image.Resampling.LANCZOS)
    icon.alpha_composite(word, ((1024-word.width)//2, 435-word.height//2))
    draw.rounded_rectangle((338, 704, 686, 735), 12, fill="#4779d8")
    icon.save(OUT / "atw.png")
    # The Figma paths remain the authoritative display lettering.
    path = (RES / "ui/window/label-atw.svg").read_text().split('<path', 1)[1].split('/>', 1)[0]
    (OUT / "atw.svg").write_text('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024">'
        '<rect x="64" y="64" width="896" height="896" rx="190" fill="#202021"/>'
        '<rect x="64" y="48" width="896" height="850" rx="190" fill="#343435"/>'
        '<rect x="118" y="99" width="788" height="732" rx="138" fill="#252526"/>'
        '<g transform="translate(169 307) scale(3.33) translate(-30.4584 -81.5825)"><path'+path+'/></g>'
        '<rect x="338" y="704" width="348" height="31" rx="12" fill="#4779d8"/></svg>\n')
    # Wordmarks fit the upstream texture geometry, avoiding layout changes.
    for filename, size in {
        "logo-branding-215x33.png": (215,33), "logo-branding-light-215x33.png": (215,33),
        "logo-branding-thick-300x60.png": (300,60), "logo-branding-thick-440x88.png": (440,88),
        "logo-branding-thick-logo-390x60.png": (390,60),
    }.items():
        fit("ATW CLIENT", size).save(RES / "lunar-overrides/assets/lunar/logo" / filename)
    root = RES / "lunar-overrides/assets/lunar"
    # Inside the game the mark is the bare lettering; the boxed tile is the launcher's.
    pixel_mark("ATW", 33).save(OUT / "lettermark.png")
    logos = {f"logo/logo-{s}x{s}.png": (s,s) for s in (16,24,32,64,100)}
    logos["logo/logo-128x117.png"] = (128,117)
    logos["icons/assets/logo-22x22.png"] = (22,22)
    logos["icons/auth/icon.png"] = (32,32)
    for size,height in ((128,117),(64,59)):
        logos[f"animatedlogo/{size}/logo_{size}_no_stars.png"] = (size,height)
        for star in range(1,9): logos[f"animatedlogo/{size}/logo_{size}_star_{star}.png"] = (size,height)
    for relative, size in logos.items():
        destination=root/relative; destination.parent.mkdir(parents=True,exist_ok=True)
        canvas = Image.new("RGBA", size) if "_star_" in relative else fit("ATW", size)
        canvas.save(destination)
    (root/"logo/logo-200x182.svg").write_bytes((OUT/"atw.svg").read_bytes())
    print("Generated the in-game ATW badge textures and five wordmarks")


if __name__ == "__main__": main()
