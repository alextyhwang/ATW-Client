"""Put the Linux x86_64 package together: the finished Windows package with other programs, Java and natives.

python scripts/create_linux_package.py OUT --base WINDOWS_PACKAGE --programs BUILD --qt QT --libraries DIR --java JAVA.tar.gz --natives CLIENT_NATIVES.zip [--mods DIR] [--archive]

1.8.9 with its Lunar build, mods, settings and packs comes from --base, a package made by create_portable_bundle.ps1; nothing is written there.
--programs has atw-launch and atw-config from a Linux build. --qt is Qt's own Linux build, and --libraries the small libraries Qt needs that
not every distribution has (SMALL below), from Ubuntu 22.04 and each with "patchelf --set-rpath '$ORIGIN'", because they need one another. xrandr lies there as well, with '$ORIGIN/../lib'. --java is Azul's Java 17, --natives Lunar's client-natives-linux-x86-v1_8.zip. --mods has jars that take the
place of those with the same module name in the base. Runs on any system. Then scripts/versions/package.py writes the other versions into it.
--archive also makes OUT.tar.gz, with the programs marked as programs, which a Windows disk cannot remember.
"""
import argparse
import hashlib
import json
import os
import shutil
import stat
import tarfile
import zipfile
from pathlib import Path

import clean_package

# Lunar's Linux natives of 1.8.9 and Azul's Java 17, as versions.json pins them for the newer versions.
HERE = Path(__file__).resolve().parent
QT = ["Core", "Gui", "Widgets", "Svg", "Network", "DBus", "XcbQpa", "OpenGL", "WaylandClient", "WaylandEglClientHwIntegration", "WlShellIntegration"]
ICU = ["libicudata.so.73", "libicui18n.so.73", "libicuuc.so.73"]
PLUGINS = ["platforms/libqxcb.so", "platforms/libqwayland-generic.so", "platforms/libqwayland-egl.so", "platforms/libqoffscreen.so", "platformthemes/libqxdgdesktopportal.so",
           "imageformats/libqjpeg.so", "imageformats/libqico.so", "imageformats/libqsvg.so", "iconengines/libqsvgicon.so", "tls/libqopensslbackend.so",
           "platforminputcontexts/libcomposeplatforminputcontextplugin.so", "platforminputcontexts/libibusplatforminputcontextplugin.so",
           "wayland-shell-integration/libxdg-shell.so", "wayland-graphics-integration-client/libqt-plugin-wayland-egl.so"]
SMALL = ["libxcb-cursor.so.0", "libxcb-icccm.so.4", "libxcb-image.so.0", "libxcb-keysyms.so.1", "libxcb-randr.so.0", "libxcb-render.so.0", "libxcb-render-util.so.0", "libxcb-shape.so.0",
         "libxcb-shm.so.0", "libxcb-sync.so.1", "libxcb-util.so.1", "libxcb-xfixes.so.0", "libxcb-xinerama.so.0", "libxcb-xkb.so.1", "libxkbcommon.so.0", "libxkbcommon-x11.so.0",
         "libgssapi_krb5.so.2", "libkrb5.so.3", "libk5crypto.so.3", "libkrb5support.so.0", "libcom_err.so.2", "libkeyutils.so.1", "libXrandr.so.2", "libXrender.so.1"]
# What only Windows can use, what belongs to one computer, and anything that could hold a sign-in.
LEFT_OUT = ("cache", "logs", "crash-reports", "natives")
SECRET = ("account.dat", "accounts.json", "launcher_lc_msa.json", "launcher_accounts.json", "unlock.dat", "unlock.key")
# LWJGL 2 of 1.8.9 asks this program which screens there are, and ends the game without it. The system's own comes first (offlinelauncher.cpp).
TOOLS = ["xrandr"]
START = "Start ATW.sh"
PROGRAMS = (START, "atw-launch", "atw-config", "tools/", "runtime/java/bin/", "runtime/java/lib/jexec", "runtime/java/lib/jspawnhelper")


def copy(source, target):
    if not Path(source).is_file():
        raise SystemExit("Missing: " + str(source))
    Path(target).parent.mkdir(parents=True, exist_ok=True)
    # With its date: 1.8.9 takes Lunar's jars in the order of their dates (Utils::getClassPath), and its class cache fits one order only.
    shutil.copy2(source, target)


def tree(source, target, wanted=lambda path: True):
    for path in Path(source).rglob("*"):
        if path.is_file() and wanted(path):
            copy(path, Path(target) / path.relative_to(source))


def ours(path):
    """Whether a file of the base's home goes along."""
    name = path.name
    return not (name in SECRET or name.startswith(("client-natives-", "hs_err_pid")) or ".log" in name or name.endswith(".bak") or any(part in LEFT_OUT for part in path.parts[path.parts.index("home"):-1])
                and "mappings" not in path.parts)


def java(archive, target):
    """Azul's archive without its first folder. Links in it are only legal texts, so a copy will do."""
    with tarfile.open(archive) as files:
        members = {}
        for member in files.getmembers():
            name = member.name.partition("/")[2]
            if not name or member.isdir():
                continue
            if ".." in name.split("/") or name.startswith("/"):
                raise SystemExit("A file name leaves its folder: " + name)
            members[name] = member
            data = files.extractfile(member)
            path = target / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data.read())
    release = (target / "release").read_text("utf-8")
    if 'JAVA_VERSION="17' not in release or 'OS_NAME="Linux"' not in release or 'OS_ARCH="x86_64"' not in release:
        raise SystemExit("Not a Java 17 for Linux on x86_64: " + str(archive))


def settings(base, target):
    values = json.loads((base / "config/settings.json").read_text("utf-8-sig"))
    values.update(customJrePath="runtime/java/bin/java", customMinecraftDir=values["customMinecraftDir"].replace("\\", "/"), joinServerOnLaunch=False)
    for name in ("initialMemory", "maxMemory", "closeOnLaunch"):       # chosen on the player's computer, and by the player
        values.pop(name, None)
    for agent in values.get("agents", []):
        agent["path"] = agent["path"].replace("\\", "/")
        copy(base / agent["path"], target / agent["path"])
    (target / "config").mkdir(parents=True, exist_ok=True)
    (target / "config/settings.json").write_text(json.dumps(values, indent=4) + "\n", "utf-8", newline="\n")


def readable(options):
    """Minecraft 1.8.9 writes its options in the system's own letters: Windows' code page there, UTF-8 here. Otherwise the pack with a section sign in its name is "missing"."""
    data = options.read_bytes()
    try:
        data.decode("utf-8")
    except UnicodeDecodeError:
        options.write_bytes(data.decode("cp1252").encode("utf-8"))


def archive(package):
    """As owned by nobody in particular, and with the right to run for programs only."""
    def about(member):
        name = member.name.partition("/")[2]
        run = member.isdir() or name in PROGRAMS or any(name.startswith(p) for p in PROGRAMS if p.endswith("/"))
        member.mode, member.uid, member.gid, member.uname, member.gname = 0o755 if run else 0o644, 0, 0, "", ""
        return member

    path = package.with_name(package.name + ".tar.gz")
    with tarfile.open(path, "w:gz", compresslevel=6) as out:
        out.add(package, package.name, filter=about)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    path.with_name(path.name + ".sha256").write_text(f"{digest}  {path.name}\n", "ascii", newline="\n")
    return path


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("out", type=Path)
    for name in ("base", "programs", "qt", "libraries", "java", "natives"):
        parser.add_argument("--" + name, type=Path)
    parser.add_argument("--mods", type=Path)
    parser.add_argument("--archive", action="store_true", help="without the others: only pack OUT again")
    options = parser.parse_args()
    out = options.out.resolve()
    if options.base:
        if out.exists():
            raise SystemExit("Use a new folder: " + str(out))
        base = options.base.resolve()
        out.mkdir(parents=True)
        for name in ("atw-launch", "atw-config"):
            copy(options.programs / name, out / name)
        for name in QT:
            copy((options.qt / f"lib/libQt6{name}.so.6").resolve(), out / f"lib/libQt6{name}.so.6")
        for name in ICU:
            copy((options.qt / "lib" / name).resolve(), out / "lib" / name)
        for name in PLUGINS:
            copy(options.qt / "plugins" / name, out / "plugins" / name)
        for name in SMALL:
            library = (options.libraries / name).resolve()
            if b"$ORIGIN" not in library.read_bytes():
                raise SystemExit(f"{name} would look for its neighbors in the system only. Run patchelf --set-rpath '$ORIGIN' on it")
            copy(library, out / "lib" / name)
        for name in TOOLS:
            copy(options.libraries / name, out / "tools" / name)
        (out / "qt.conf").write_text("[Paths]\nPrefix=.\nLibraries=lib\nPlugins=plugins\n", "ascii", newline="\n")

        java(options.java, out / "runtime/java")
        tree(base / "runtime/weave", out / "runtime/weave")
        tree(base / "data/home", out / "data/home", ours)
        multiver = out / "data/home/.lunarclient/offline/multiver"
        if not zipfile.is_zipfile(options.natives):
            raise SystemExit("Not a ZIP: " + str(options.natives))
        copy(options.natives, multiver / "client-natives-linux-x86-v1_8.zip")
        jna = next((out / "data/home/AppData/Roaming/.minecraft/libraries/net/java/dev/jna/jna").glob("4.*/jna-4.*.jar"))
        (out / "lib/jna").mkdir()
        (out / "lib/jna/libjnidispatch.so").write_bytes(zipfile.ZipFile(jna).read("com/sun/jna/linux-x86-64/libjnidispatch.so"))
        for folder in ("branding", "agents (DON'T TOUCH)", "libs (DON'T TOUCH)"):
            tree(base / folder, out / folder)
        # The base may be older than the pictures of the menus: what the build collected (CMakeLists.txt, res/menu) goes on top.
        # Not its scenes: a film of the base ends on the base's picture of the menu, and with another one the picture would change there.
        tree(options.programs / "branding", out / "branding", lambda path: path.parent.name != "scenes" or not (base / "branding/scenes" / path.name).exists())
        copy(HERE.parent / "res/branding/accents/blue.png", out / "branding/atw.png")
        copy(base / "minecraft.ico", out / "minecraft.ico")
        settings(base, out)
        for options_ in (out / "data/home/AppData/Roaming/.minecraft/lunarclient").glob("options*.txt"):
            readable(options_)
        if options.mods:
            mods = out / "data/home/.weave/mods"
            for jar in options.mods.glob("*.jar"):
                before = [old for old in mods.glob("*.jar") if old.name.split("-")[0] == jar.name.split("-")[0]]
                if len(before) != 1:
                    raise SystemExit("The base has no mod like " + jar.name)
                before[0].unlink()
                copy(jar, mods / jar.name)
        copy(HERE.parent / "docs/LINUX.md", out / "README.md")
        # A Windows checkout may have given it line ends no shell reads.
        (out / START).write_bytes((HERE / "portable" / START).read_bytes().replace(b"\r\n", b"\n"))
        clean_package.clean(out)       # the base may be older than the script that made it
        for path in out.rglob("*"):
            if path.name in SECRET:
                raise SystemExit("A file that can hold a sign-in: " + str(path))
        for name in PROGRAMS:
            for path in (out / name).glob("*") if name.endswith("/") else (p for p in [out / name] if p.exists()):
                os.chmod(path, path.stat().st_mode | stat.S_IXUSR | stat.S_IXGRP | stat.S_IXOTH)
    files = [path for path in out.rglob("*") if path.is_file()]
    print(f"{out.name}: {len(files)} files, {sum(path.stat().st_size for path in files) / 1e6:.0f} MB")
    if options.archive:
        made = archive(out)
        print(f"{made.name}: {made.stat().st_size / 1e6:.0f} MB")


if __name__ == "__main__":
    main()
