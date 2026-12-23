"""lookset.py SHOTS OUT: the pictures of the Shaders page out of 4K shots named LOOK-PLACE.png ("off" without shaders).

LOOK-PLACE.jpg at 1920 x 1080 for the preview and LOOK-card.jpg, the day, for the page. OUT is res/menu/shaders, which git ignores."""
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image

CARD, LARGE = "day", 250_000


def save(picture, path, most):
    """The best quality that stays below a size."""
    for quality in (90, 86, 82, 78, 74, 70, 66):
        picture.save(path, quality=quality, optimize=True, progressive=False)
        if path.stat().st_size <= most:
            break
    return path.stat().st_size


def one(shot, out):
    picture = Image.open(shot).convert("RGB").resize((1920, 1080), Image.LANCZOS)
    size = save(picture, out / (shot.stem + ".jpg"), LARGE)
    look, place = shot.stem.rsplit("-", 1)
    if place == CARD:
        size += save(picture.resize((1080, 608), Image.LANCZOS).crop((0, 80, 1080, 528)), out / f"{look}-card.jpg", 120_000)
    return size


def main(shots, out):
    out.mkdir(parents=True, exist_ok=True)
    wanted = sorted(p for p in shots.glob("*-*.png") if p.stem.rsplit("-", 1)[1] in ("day", "sunset", "night", "rain", "water", "cave", "nether"))
    with ThreadPoolExecutor(6) as pool:
        sizes = list(pool.map(lambda shot: one(shot, out), wanted))
    print(f"{len(wanted)} shots, {sum(sizes) / 1e6:.1f} MB in {out}")


if __name__ == "__main__":
    main(Path(sys.argv[1]), Path(sys.argv[2]))
