"""The classes a start of each version needs, in their order, out of the class caches of starts that have been played.

python scripts/versions/classlists.py MODS PACKAGE...

Writes MODS/starts/<version>.txt.gz for package.py. The launcher loads these on every core right after a download (src/launch/preparation.h), so that
the first start is as fast as the later ones. A list that is a little old does no harm: a name that is gone is skipped, a new class is loaded when the
game asks for it. Make them again when Lunar's build of a version or our mods have changed much. The names are Lunar's and Minecraft's, so the files
are only on our server and never in the repository.

Play them properly, not only up to the menu: move the mouse, open our pages, enter a world with animals and players, open the inventory, and stay a
minute. What a player needs later and the list lacks makes the picture stand still for one to three seconds on a weak laptop.
"""
import gzip
import re
import sys
from pathlib import Path

NEWER = "data/lunar/offline/multiver/cache"
CLASSIC = "data/home/.lunarclient/offline/multiver/cache/atw-store"


def newest(packages):
    """version: (when, names)"""
    found = {}

    def add(version, path, names):
        when = path.stat().st_mtime
        if len(names) > 5000 and when > found.get(version, (0, None))[0]:
            found[version] = (when, names)

    for package in packages:
        for path in (package / NEWER).glob("*/*/atw-classes.txt"):
            text = path.read_text("utf-8")
            versions = set(re.findall(r"\tATW-([0-9.]+)[.]jar", text))
            if len(versions) == 1:
                late = path.with_name("atw-late.txt")
                names = [line.split("\t")[0] for line in text.split("\n") if line]
                add(versions.pop(), path, names + (late.read_text("utf-8").split() if late.exists() else []))
        for path in (package / CLASSIC).glob("*.txt"):
            add("1.8.9", path, path.read_text("utf-8").split())
    return found


def main():
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    out = Path(sys.argv[1]) / "starts"
    out.mkdir(parents=True, exist_ok=True)
    for version, (_, names) in sorted(newest([Path(name) for name in sys.argv[2:]]).items()):
        with gzip.GzipFile(out / f"{version}.txt.gz", "wb", 9, mtime=0) as file:
            file.write("\n".join(names).encode())
        print(version, len(names))


if __name__ == "__main__":
    main()
