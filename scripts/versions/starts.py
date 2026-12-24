"""Makes the first start of a package fast too: takes the class caches along that a tried copy of it has recorded.

python scripts/versions/starts.py TRIED PACKAGE [--only-classic]

TRIED is a copy of PACKAGE in which each version was started twice: once up to the main menu and half a minute longer, and once
into a world with animals and players for a minute. What only a world needs would otherwise be missing, and the picture stands still when it comes.
A cache belongs to the jars and mods it was recorded with, wherever they are, and any other start leaves it alone.
Sizes: 1.8.9 about 40 MB, every other version 45 to 75 MB. The caches hold Lunar's and Minecraft's classes, so they
belong into the private package only. Java's own class archive stays behind: it fits one computer.
"""
import argparse
import filecmp
import shutil
from pathlib import Path

CLASSIC, NEWER = Path("data/home/.lunarclient/offline/multiver"), Path("data/lunar/offline/multiver")
CHANGED = ("genesis-0.1.0-SNAPSHOT-all.jar", "lunar.jar")       # by modern/start
RECORDED = ("bake.zip", "atw-classes.txt", "atw-lambdas.txt", "atw-plugins.txt")


def newest(paths):
    return max(paths, key=lambda p: p.stat().st_mtime, default=None)


def recorded(root, classic):
    """What to take: files, relative to the root of Lunar's folder. Only the caches of the last start of each version."""
    cache = root / "cache"
    if classic:
        baked = newest(cache.glob("*/*/bake.cache"))
        store = newest((cache / "atw-store").glob("*.zip"))
        return [*(p for p in baked.parent.iterdir() if p.is_file()), store] if baked and store else []
    found = []
    for version in sorted(p for p in cache.glob("*") if p.is_dir() and not p.name.startswith("atw-")):
        last = newest(p for p in version.glob("*/atw-plugins.txt") if all((p.parent / n).exists() for n in RECORDED))
        if last:
            found += [last.parent / n for n in RECORDED]
    return found


def take(tried, package, only_classic=False):
    size = 0
    for root, classic in ((CLASSIC, True), *(() if only_classic else ((NEWER, False),))):
        if not (package / root).exists():
            continue
        for name in CHANGED:
            if not filecmp.cmp(tried / root / name, package / root / name, shallow=False):
                raise SystemExit(f"{root / name} is another one in the tried copy, so its caches would never be used")
        files = recorded(tried / root, classic)
        if not files:
            raise SystemExit(f"No recorded start in {tried / root / 'cache'}")
        for file in files:
            target = package / file.relative_to(tried)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(file, target)
            size += target.stat().st_size
    return size


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("tried", type=Path)
    parser.add_argument("package", type=Path)
    parser.add_argument("--only-classic", action="store_true", help="only 1.8.9")
    options = parser.parse_args()
    print(f"{take(options.tried.resolve(), options.package.resolve(), options.only_classic) >> 20} MB of recorded starts")
