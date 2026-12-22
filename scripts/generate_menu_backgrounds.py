"""Makes the three menu backgrounds in res/menu from one 16:9 picture.

Usage: python scripts/generate_menu_backgrounds.py PICTURE
home.jpg is softened and darkened a little, as the game menu does with the world, so the
title and buttons stand out. dim.jpg, softer still, sits behind windows and
loading.jpg behind the loading bar. Update res/menu/CREDITS.txt with the picture.
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

OUT = Path(__file__).resolve().parents[1] / "res/menu"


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


def save(pixels, name):
    Image.fromarray(pixels.clip(0, 255).round().astype(np.uint8)).save(OUT / name, quality=92, subsampling=0)


def main():
    source = Image.open(sys.argv[1]).convert("RGB")
    width, height = 2560, 1440
    large = cover(source, width, height).filter(ImageFilter.GaussianBlur(5.3))
    save(toward(np.asarray(large, float), (11, 13, 31), 0.36), "home.jpg")

    width, height = 1280, 720
    small = cover(source, width, height)
    save(toward(np.asarray(small.filter(ImageFilter.GaussianBlur(5.3)), float), (11, 13, 31), 0.5), "dim.jpg")

    blurred = np.asarray(small.filter(ImageFilter.GaussianBlur(9)), float)
    grey = (blurred @ [0.2126, 0.7152, 0.0722])[..., None]
    y, x = np.mgrid[0:height, 0:width]
    away = np.clip(np.hypot(x / width - 0.5, y / height - 0.5) / 0.7071, 0, 1)[..., None]
    save(toward(blurred * 0.35 + grey * 0.65, (24, 23, 31), 0.79 + 0.18 * away), "loading.jpg")


if __name__ == "__main__":
    main()
