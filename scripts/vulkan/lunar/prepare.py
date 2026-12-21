"""Stage verified x64 Mesa libraries in the game runtime, never in system Java."""
import argparse
import hashlib
import os
import shutil
import stat
import subprocess
import tempfile
from pathlib import Path
from urllib.request import urlopen


VERSION = "26.3.2"
URL = f"https://github.com/pal1000/mesa-dist-win/releases/download/{VERSION}/mesa3d-{VERSION}-release-msvc.7z"
ARCHIVE = "c84f03ab5732298821e9d72c9d459f5301a1f1a98ce9a195f0e5fabfc8056d08"
DLLS = {
    "opengl32.dll": "3dee2306041540295002b30bb483ef6f48e34560426ce4d0eb56775e7c81fb87",
    "libgallium_wgl.dll": "147042aa7180b59697a026632c6e69f0a041a74d041a68332d281f787435f4cf",
}


def check(path, digest):
    with path.open("rb") as file:
        if hashlib.file_digest(file, "sha256").hexdigest() != digest:
            raise ValueError(f"Unexpected SHA-256 for {path.name}")


def extract(work):
    tool = shutil.which("7z") or r"C:\Program Files\7-Zip\7z.exe"
    archive = work / "mesa.7z"
    with urlopen(URL, timeout=90) as response, archive.open("xb") as out:
        shutil.copyfileobj(response, out)
    check(archive, ARCHIVE)
    subprocess.run([tool, "e", str(archive), f"-o{work}", *("x64/" + name for name in DLLS)],
                   check=True)
    return work


def reject_link(path):
    # Avoid following junctions or writing through a driver symlink.
    if path.is_symlink() or getattr(path.lstat(), "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT:
        raise ValueError(f"Unexpected runtime link: {path}")


def install(package, mesa=None):
    package = package.resolve(strict=True)
    java = package / "runtime/java"
    dest = java / "bin"
    for path in (java.parent, java, dest, dest / "ATW Client.exe"):
        reject_link(path)
    if not (dest / "ATW Client.exe").is_file():
        raise FileNotFoundError("Build the bundled ATW Java executable first")

    missing = []
    for name, digest in DLLS.items():
        target = dest / name
        if os.path.lexists(target):
            reject_link(target)
            check(target, digest)
        else:
            missing.append(name)
    if not missing:
        return

    with tempfile.TemporaryDirectory(dir=java) as tmp:
        work = Path(tmp)
        source = mesa or extract(work)
        # Validate every missing file before installing either. A second build
        # may safely finish a partial install, but never overwrites a foreign DLL.
        for name in missing:
            if source != work:
                shutil.copyfile(source / name, work / name)
            check(work / name, DLLS[name])
        for name in missing:
            (work / name).rename(dest / name)
    print(f"Installed Mesa Zink {VERSION} in {dest}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    parser.add_argument("--mesa", type=Path, help="Offline source of both verified x64 DLLs")
    args = parser.parse_args()
    install(args.package, args.mesa)
