"""The skins everybody finds on the Skin page, besides Steve and Alex, which come from Minecraft's own file.

python scripts/versions/skins.py PACKAGE --cache DIR

skins.json has their names, their addresses on Minecraft's picture server and their arms. The pictures belong to the people who made them, so
they are not in the repository: this puts them into PACKAGE/branding/skins. package.py calls it, for every system, and small.py takes the folder along.
The address of a skin is the SHA-256 of its file without the zeros in front, so a wrong picture cannot get in.
"""
import argparse
import json
import re
import shutil
from pathlib import Path

LIST = Path(__file__).resolve().with_name("skins.json")
SHOP = "https://textures.minecraft.net/texture/"


def put(package, cache):
    folder = package / "branding/skins"
    skins = json.loads(LIST.read_text("utf-8"))
    files = {}
    for skin in skins:
        name = skin["texture"]
        if not re.fullmatch("[0-9a-f]{1,64}", name):
            raise SystemExit("Not a texture: " + name)
        files[name + ".png"] = cache.get(name.zfill(64), SHOP + name, "sha256")
    shutil.rmtree(folder, ignore_errors=True)
    folder.mkdir(parents=True)
    for name, path in files.items():
        shutil.copyfile(path, folder / name)
    shutil.copyfile(LIST, folder / LIST.name)
    return len(skins)


if __name__ == "__main__":
    from package import Cache
    parser = argparse.ArgumentParser()
    parser.add_argument("package", type=Path)
    parser.add_argument("--cache", type=Path, required=True)
    options = parser.parse_args()
    print(f"{put(options.package.resolve(), Cache(options.cache.resolve()))} skins")
