"""Put the converted packs into a package. The launcher turns a pack named "ATW's Pack" on at a version's first start."""
import shutil
from pathlib import Path


def install(packs, version, package):
    """packs is convert.py's --out folder or None. A pack the player already has, or removed after playing, is left as it is."""
    game = Path(package) / "data/games" / version
    for source in sorted((Path(packs) / version).glob("*.zip")) if packs else ():
        target = game / "resourcepacks" / source.name
        if target.exists() or not (game / "options.txt").exists():
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, target)
