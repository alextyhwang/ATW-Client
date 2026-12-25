"""Compare the exact RGB samples of two private frames. Pillow also accepts game PNGs."""
import argparse
from pathlib import Path
from PIL import Image, ImageChops


def compare(reference, candidate, diff=None):
    with Image.open(reference) as a, Image.open(candidate) as b:
        if a.size != b.size:
            raise ValueError(f"different dimensions: {a.size} and {b.size}")
        error = ImageChops.difference(a.convert("RGB"), b.convert("RGB"))
    r, g, b = error.split()
    hist = ImageChops.lighter(ImageChops.lighter(r, g), b).histogram()
    total = sum(hist)
    mean = sum((i % 256) * n for i, n in enumerate(error.histogram())) / (3 * total)
    print(f"{total} pixels, mean absolute channel error {mean:.6f}/255")
    for threshold in (0, 8, 32):
        n = sum(hist[threshold + 1:])
        print(f"max channel error > {threshold}: {n} pixels ({100*n/total:.5f}%)")
    if diff:
        error.point(lambda v: min(255, v * 6)).save(diff)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reference", type=Path)
    parser.add_argument("candidate", type=Path)
    parser.add_argument("--diff", type=Path, help="write the absolute RGB difference at 6x gain")
    args = parser.parse_args()
    compare(args.reference, args.candidate, args.diff)
