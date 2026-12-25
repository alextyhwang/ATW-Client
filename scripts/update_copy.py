#!/usr/bin/env python3
"""Brings a copy of ATW Client somebody plays with to the version of a new package, in place.

update_copy.py NEW COPY [--backup FOLDER] [--dry]

The program comes from NEW: launcher, Java, Lunar, mods, pictures, lists of versions. Everything of the player stays as it is in COPY: sign-ins,
settings, profiles, options, servers, worlds, packs, screenshots, skins, versions and mods they downloaded. Works for Windows, Mac and Linux packages.
"""
import argparse, os, shutil, stat
from pathlib import Path

GAME = "data/home/AppData/Roaming/.minecraft/lunarclient"
LUNAR = "data/home/.lunarclient"
# The player's: a file or folder of these is only copied when COPY has none.
THEIRS = ("config", "logs", "data/agents-custom", "data/games", "data/looks", "data/lunar", "data/packs", f"{LUNAR}/settings", f"{LUNAR}/profiles", f"{LUNAR}/licenses", "data/home/.weave", GAME)
# Below those, but the program's.
OURS = ("data/home/.weave/mods", "data/home/.weave/.cache", f"{GAME}/assets")
# Made from the program's files, so the old ones must go.
STALE = (f"{LUNAR}/offline/multiver/cache", "data/cache")


def under(name, folders):
    return any(name == folder or name.startswith(folder + "/") for folder in folders)


def files(root):
    for folder, _, names in os.walk(root):
        for name in names:
            path = Path(folder, name)
            yield path.relative_to(root).as_posix(), path


def same(a, b):
    x, y = a.stat(), b.stat()
    return x.st_size == y.st_size and int(x.st_mtime) == int(y.st_mtime)


def free(path):
    """Some mods came write-protected, and Windows neither replaces nor deletes such a file."""
    if path.exists() and not path.is_symlink():
        os.chmod(path, path.stat().st_mode | stat.S_IWRITE)


def plan(new, copy):
    """What to write, what to remove, and what of the player's stays although NEW has something there."""
    write, kept = [], []
    for name, path in files(new):
        target = copy / name
        if under(name, THEIRS) and not under(name, OURS) and target.exists():
            kept.append(name)
        elif not target.exists() or not same(path, target):
            write.append(name)
    there = {name for name, _ in files(new)}
    # An old jar beside a new one of the same mod would load twice, and a file too many breaks the signature of a Mac app.
    remove = [name for name, _ in files(copy) if name not in there and (name.split("/")[0].endswith(".app") or under(name, ("data/home/.weave/mods",)) and name.endswith(".jar"))]
    return write, remove, kept


def update(new, copy, backup=None):
    for root, what in ((new, "the new package"), (copy, "the copy")):
        if not (root / "config").is_dir() or not (root / "data/home").is_dir():
            raise SystemExit(f"This is not {what} of ATW Client: {root}")
    if backup:
        if backup.exists():
            raise SystemExit(f"There is a backup already: {backup}")
        shutil.copytree(copy, backup, symlinks=True)
    write, remove, kept = plan(new, copy)
    for name in STALE:
        for _, path in files(copy / name):
            free(path)
        shutil.rmtree(copy / name, ignore_errors=True)
    write = sorted(set(write) | {name for name, _ in files(new) if under(name, STALE)})
    for name in remove:
        free(copy / name)
        (copy / name).unlink()
    for name in write:
        target = copy / name
        target.parent.mkdir(parents=True, exist_ok=True)
        part = target.with_name(target.name + ".new")
        # The dates count: 1.8.9 orders its class path by them.
        free(part)
        shutil.copy2(new / name, part, follow_symlinks=False)
        free(target)
        os.replace(part, target)
    return write, remove, kept


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("new", type=Path)
    parser.add_argument("copy", type=Path)
    parser.add_argument("--backup", type=Path)
    parser.add_argument("--dry", action="store_true", help="only say what would happen")
    options = parser.parse_args()
    if options.dry:
        write, remove, kept = plan(options.new, options.copy)
    else:
        write, remove, kept = update(options.new, options.copy, options.backup)
    print(f"{len(write)} files from the new version, {len(remove)} old files removed, {len(kept)} files of the player kept")
    if options.dry:
        print("\n".join(f"  removes {name}" for name in remove))


if __name__ == "__main__":
    main()
