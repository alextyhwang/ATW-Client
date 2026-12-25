"""The classes a start of each version needs, in their order, out of the class caches of starts that have been played.

python scripts/versions/classlists.py MODS PACKAGE...
python scripts/versions/classlists.py --check MODS PACKAGE    1.8.9: what a session needed and neither the list nor a mod has. Ends with 1 if there is something

Writes MODS/starts/<version>.txt.gz for package.py. The launcher loads these on every core right after a download (src/launch/preparation.h), so that
the first start is as fast as the later ones. A list that is a little old does no harm: a name that is gone is skipped, a new class is loaded when the
game asks for it. Make them again when Lunar's build of a version or our mods have changed much. The names are Lunar's and Minecraft's, so the files
are only on our server and never in the repository.

The list of 1.8.9 only grows: its Lunar stays the same, and each session shows another part of the game, one the menus, one a server. Newer versions take the newest session.

Play them properly, not only up to the menu: move the mouse, open our pages, enter a world with animals and players, open the inventory, and stay a
minute. What a player needs later and the list lacks makes the picture stand still for one to three seconds on a weak laptop.
"""
import gzip
import re
import sys
import zipfile
from pathlib import Path

NEWER = "data/lunar/offline/multiver/cache"
CLASSIC = "data/home/.lunarclient/offline/multiver/cache/atw-store"
WEAVE = "data/home/.weave/mods"
# The measuring mod and others for tests. They are in no package people get.
TESTS = ("com.atw.measure", "com.atw.drive", "lab.")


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


def asked(package):
    """Every class the sessions of 1.8.9 in this package asked for, in their order."""
    names = {}
    for path in sorted((package / CLASSIC).glob("*.txt"), key=lambda path: path.stat().st_mtime):
        names.update(dict.fromkeys(path.read_text("utf-8").split()))
    for path in (package / CLASSIC).glob("*.zip"):
        with zipfile.ZipFile(path) as store:
            names.update(dict.fromkeys(sorted(store.namelist())))
    return [name for name in names if not name.startswith(("models/", *TESTS))]


def saved(path):
    return gzip.decompress(path.read_bytes()).decode().split() if path.exists() else []


def missing(listed, package):
    """Only what the store had to take in counts: the rest is in Lunar's own cache and costs nothing. The preparation loads every class of a mod by itself."""
    known = set(listed)
    for jar in (package / WEAVE).glob("*.jar"):
        with zipfile.ZipFile(jar) as mod:
            known.update(name[:-6].replace("/", ".") for name in mod.namelist() if name.endswith(".class"))
    stored = set()
    for path in (package / CLASSIC).glob("*.zip"):
        with zipfile.ZipFile(path) as store:
            stored.update(store.namelist())
    return [name for name in asked(package) if name in stored and name not in known]


def check(mods, package):
    late = missing(saved(mods / "starts" / "1.8.9.txt.gz"), package)
    print(f"{len(late)} classes would come late" + (": " + ", ".join(late[:12]) if late else ""))
    return 1 if late else 0


def main():
    if len(sys.argv) == 4 and sys.argv[1] == "--check":
        raise SystemExit(check(Path(sys.argv[2]), Path(sys.argv[3])))
    if len(sys.argv) < 3:
        raise SystemExit(__doc__)
    out = Path(sys.argv[1]) / "starts"
    out.mkdir(parents=True, exist_ok=True)
    packages = [Path(name) for name in sys.argv[2:]]
    for version, (_, names) in sorted(newest(packages).items()):
        if version == "1.8.9":
            names = list(dict.fromkeys([*saved(out / f"{version}.txt.gz"), *(name for package in packages for name in asked(package))]))
        with gzip.GzipFile(out / f"{version}.txt.gz", "wb", 9, mtime=0) as file:
            file.write("\n".join(names).encode())
        print(version, len(names))


if __name__ == "__main__":
    main()
