"""Makes the backgrounds of the launcher, the loading screen and the menus from one 16:9 picture for each Minecraft update.

Usage: python scripts/generate_menu_backgrounds.py FOLDER [KEY...]
FOLDER holds KEY.jpg (or .png), where KEY is the first version of the update, such as 1.21.4, and maybe KEY-tall.jpg, a
portrait picture for the launcher where the middle of the wide one is weak. Out come, in res/menu/scenes:
  KEY.jpg          behind the main menu and, cut to its middle, the launcher
  KEY-tall.jpg     behind the launcher
  KEY-dim.jpg      soft and darker, behind the pages of the menu
  KEY-loading.jpg  soft and dark, behind the loading bar, until the first one has arrived square by square
1.8.9's also become the three files in res/menu that both programs carry inside. Name the picture in res/menu/CREDITS.txt.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

OUT = Path(__file__).resolve().parents[1] / "res/menu"
NIGHT = (11, 13, 24)


def cover(image, width, height):
    scale = max(width / image.width, height / image.height)
    size = round(image.width * scale), round(image.height * scale)
    image = image.resize(size, Image.Resampling.LANCZOS)
    left, top = (size[0] - width) // 2, (size[1] - height) // 2
    image = image.crop((left, top, left + width, top + height))
    # Enlarging softens the block edges a little; bring them back.
    return image.filter(ImageFilter.UnsharpMask(1.6, 60, 2)) if scale > 1.1 else image


def toward(pixels, color, amount):
    return pixels * (1 - amount) + np.array(color, float) * amount


def save(pixels, path, quality=88):
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(pixels.clip(0, 255).round().astype(np.uint8)).save(path, quality=quality, subsampling=0, optimize=True, progressive=False)


def middle(width, height, across, down):
    """1 in the middle, falling softly to 0: where the title and the buttons are."""
    y, x = np.mgrid[0:height, 0:width]
    return np.exp(-(((x / width - 0.5) / across) ** 2 + ((y / height - 0.5) / down) ** 2))[..., None]


def make(source, tall, out):
    width, height = 2560, 1440
    # The picture stays sharp. Only the middle steps back a little, for the title and the buttons.
    home = np.asarray(cover(source, width, height), float)
    save(toward(home, NIGHT, 0.10 + 0.26 * middle(width, height, 0.26, 0.5)), out("", "home"))

    width, height = 1280, 720
    small = cover(source, width, height)
    save(toward(np.asarray(small.filter(ImageFilter.GaussianBlur(6)), float), NIGHT, 0.5), out("-dim", "dim"))
    save(toward(np.asarray(small.filter(ImageFilter.GaussianBlur(9)), float), NIGHT, 0.62 + 0.16 * middle(width, height, 0.3, 0.4)), out("-loading", "loading"))
    if tall:
        save(np.asarray(cover(tall, 1200, 1572), float), out("-tall", None))


def main():
    folder, wanted = Path(sys.argv[1]), sys.argv[2:]
    pictures = {path.stem: path for path in sorted(folder.iterdir()) if path.suffix in (".jpg", ".png")}
    for key, path in pictures.items():
        if key.endswith("-tall") or wanted and key not in wanted:
            continue
        tall = pictures.get(key + "-tall")
        with Image.open(path) as wide:
            wide = wide.convert("RGB")
        portrait = Image.open(tall).convert("RGB") if tall else None
        make(wide, portrait, lambda kind, _, key=key: OUT / "scenes" / f"{key}{kind}.jpg")
        if key == "1.8.9":
            make(wide, None, lambda _, name: OUT / f"{name}.jpg")
        print(key, sum(p.stat().st_size for p in (OUT / "scenes").glob(key + "*.jpg") if p.stem in (key, key + "-dim", key + "-loading", key + "-tall")) // 1024, "KB")


if __name__ == "__main__":
    main()
