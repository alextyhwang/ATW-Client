"""Put the Apple Silicon package together: a finished Windows or Linux package with other programs, Java and natives.

python3 scripts/create_mac_package.py OUT --base PACKAGE --programs BUILD --java JAVA.tar.gz --natives CLIENT_NATIVES.zip [--mods DIR] [--archive]

1.8.9 with its Lunar build, mods, settings and packs comes from --base; nothing is written there. --programs has atw-launch.app and
atw-config.app from a build with Qt inside them. --java is Azul's Java 17 as versions.json pins it for the Mac, --natives Lunar's
client-natives-macos-aarch64-v1_8.zip. --mods has jars that take the place of those with the same module name in the base.
Then scripts/versions/package.py writes the other versions into it. Runs on a Mac only, for codesign and ditto.
--archive also makes OUT.zip, which keeps the programs' signatures and links.
"""
import argparse
import hashlib
import shutil
import subprocess
import sys
import tarfile
import zipfile
from pathlib import Path

import clean_package
import relocate_mac_qt
from create_linux_package import HERE, SECRET, copy, ours, readable, settings, tree

# What Finder shows. atw-launch.app works behind it and is no program to open by hand.
WINDOW, LAUNCH = "ATW Client.app", "atw-launch.app"
NATIVES = "client-natives-macos-aarch64-v1_8.zip"
SCROLL = "libatw-scroll.dylib"     # src/mac/scroll.mm, for 1.8.9
HOME = "Contents/Home/"


def java(archive, target):
    """Java's home out of Azul's archive, which has a whole bundle around it."""
    with tarfile.open(archive) as files:
        for member in files.getmembers():
            name = member.name.partition("/")[2]
            if not name.startswith(HOME) or member.isdir():
                continue
            name = name[len(HOME):]
            if ".." in name.split("/") or name.startswith("/"):
                raise SystemExit("A file name leaves its folder: " + name)
            path = target / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(files.extractfile(member).read())      # its links are only legal texts, so a copy will do
            path.chmod(0o755 if member.mode & 0o111 else 0o644)
    release = (target / "release").read_text("utf-8") if (target / "release").exists() else ""
    if 'JAVA_VERSION="17' not in release or 'OS_NAME="Darwin"' not in release or 'OS_ARCH="aarch64"' not in release:
        raise SystemExit("Not a Java 17 for Macs with Apple Silicon: " + str(archive))


def thin(package):
    """Qt comes for both kinds of processor, which is half its size. relocate_mac_qt.py signs the programs again afterwards."""
    for path in relocate_mac_qt.discover(package):
        if "arm64" not in (kinds := relocate_mac_qt.run("/usr/bin/lipo", "-archs", path).split()):
            raise SystemExit("Not for Apple Silicon: " + str(path))
        if len(kinds) > 1:
            relocate_mac_qt.run("/usr/bin/lipo", "-thin", "arm64", path, "-output", path)


def host(package, home):
    """Java as a program with our name and picture, made by the launcher itself as for the versions it installs."""
    subprocess.run([package / LAUNCH / "Contents/MacOS/atw-launch", "--java-host", home], check=True)


def archive(package):
    path = package.with_name(package.name + ".zip")
    path.unlink(missing_ok=True)
    subprocess.run(["/usr/bin/ditto", "-c", "-k", "--keepParent", package, path], check=True)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    path.with_name(path.name + ".sha256").write_text(f"{digest}  {path.name}\n", "ascii")
    return path


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("out", type=Path)
    for name in ("base", "programs", "java", "natives", "mods", "metal"):
        parser.add_argument("--" + name, type=Path)
    parser.add_argument("--archive", action="store_true", help="without the others: only pack OUT again")
    options = parser.parse_args()
    if sys.platform != "darwin":
        raise SystemExit("This needs a Mac")
    out = options.out.resolve()
    if options.base:
        if out.exists():
            raise SystemExit("Use a new folder: " + str(out))
        base = options.base.resolve()
        out.mkdir(parents=True)
        for program, name in (("atw-config.app", WINDOW), (LAUNCH, LAUNCH)):
            shutil.copytree(options.programs / program, out / name, symlinks=True)
        thin(out)
        relocate_mac_qt.main(out)
        java(options.java, out / "runtime/java")
        tree(base / "runtime/weave", out / "runtime/weave")
        tree(base / "data/home", out / "data/home", ours)
        if not zipfile.is_zipfile(options.natives):
            raise SystemExit("Not a ZIP: " + str(options.natives))
        copy(options.natives, out / "data/home/.lunarclient/offline/multiver" / NATIVES)
        for folder in ("branding", "agents (DON'T TOUCH)", "libs (DON'T TOUCH)"):
            tree(base / folder, out / folder)
        # The base may be older than the pictures of the menus: what the build collected (CMakeLists.txt, res/menu) goes on top.
        # Not its scenes: a film of the base ends on the base's picture of the menu, and with another one the picture would change there.
        tree(options.programs / "branding", out / "branding", lambda path: path.parent.name != "scenes" or not (base / "branding/scenes" / path.name).exists())
        copy(HERE.parent / "res/branding/accents/blue.png", out / "branding/atw.png")
        copy(HERE.parent / "res/branding/atw.icns", out / "branding/atw.icns")
        settings(base, out)
        for file in (out / "data/home/AppData/Roaming/.minecraft/lunarclient").glob("options*.txt"):
            readable(file)
        if options.mods:
            mods = out / "data/home/.weave/mods"
            for jar in options.mods.glob("*.jar"):
                before = [old for old in mods.glob("*.jar") if old.name.split("-")[0] == jar.name.split("-")[0]]
                if len(before) != 1:
                    raise SystemExit("The base has no mod like " + jar.name)
                before[0].unlink()
                copy(jar, mods / jar.name)
        copy(options.programs / SCROLL, out / "runtime" / SCROLL)
        if options.metal:       # src/mac/atwgl: what its build.py made, and the list of a game that ran with it
            for name in ("atwgl.jar", "libatwgl.dylib", "looks"):
                copy(options.metal / name, out / "runtime/metal189" / name)
            # FOLDER/shaders stays out: texts made from the game's own shaders. The library makes them again on the player's Mac.
        host(out, out / "runtime/java")
        copy(HERE.parent / "docs/MAC.md", out / "README.md")
        clean_package.clean(out)       # the base may be older than the script that made it
        for path in out.rglob("*"):
            if path.name in SECRET:
                raise SystemExit("A file that can hold a sign-in: " + str(path))
    files = [path for path in out.rglob("*") if path.is_file() and not path.is_symlink()]
    print(f"{out.name}: {len(files)} files, {sum(path.stat().st_size for path in files) / 1e6:.0f} MB")
    if options.archive:
        made = archive(out)
        print(f"{made.name}: {made.stat().st_size / 1e6:.0f} MB")


if __name__ == "__main__":
    main()
