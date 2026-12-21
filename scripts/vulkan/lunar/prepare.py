"""Install the optional per-application Mesa runtime in a Windows ATW package."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from urllib.request import urlopen


VERSION = "26.3.2"
URL = f"https://github.com/pal1000/mesa-dist-win/releases/download/{VERSION}/mesa3d-{VERSION}-release-msvc.7z"
ARCHIVE = "c84f03ab5732298821e9d72c9d459f5301a1f1a98ce9a195f0e5fabfc8056d08"
DLLS = {
    "opengl32.dll": "3dee2306041540295002b30bb483ef6f48e34560426ce4d0eb56775e7c81fb87",
    "libgallium_wgl.dll": "147042aa7180b59697a026632c6e69f0a041a74d041a68332d281f787435f4cf",
}
DEFAULT_LAUNCHER = Path(__file__).resolve().parents[3] / "cmake-build-weave141/atw-launch.exe"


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


def link_or_copy(src, dst):
    try:
        os.link(src, dst)
    except OSError:
        shutil.copy2(src, dst)


def install(package, launcher, mesa=None):
    package = package.resolve(strict=True)
    runtime = package / "runtime"
    java = runtime / "java"
    target = runtime / "java-zink"
    exe = package / "atw-lunar-vulkan.exe"
    cmd = package / "Start ATW Lunar Vulkan.cmd"
    for path in (package / "atw-launch.exe", java / "bin/ATW Client.exe", launcher):
        if not path.is_file():
            raise FileNotFoundError(path)
    for path in (target, exe, cmd, *(java / "bin" / name for name in DLLS)):
        if os.path.lexists(path):
            raise FileExistsError(path)
    for path in (runtime, java, *java.rglob("*")):
        if path.is_symlink() or path.is_junction():
            raise ValueError(f"Unexpected link in bundled runtime: {path}")
    with tempfile.TemporaryDirectory(dir=runtime) as tmp:
        work = Path(tmp)
        mesa = mesa or extract(work)
        staged = work / target.name
        shutil.copytree(java, staged, copy_function=link_or_copy)
        for name, digest in DLLS.items():
            dll = staged / "bin" / name
            shutil.copyfile(mesa / name, dll)
            check(dll, digest)
        (staged / "ATW-Zink.txt").write_text(
            f"Mesa Zink {VERSION} for Windows x64, packaged by pal1000\n{URL}\n"
            "https://docs.mesa3d.org/license.html\nPrivate local experiment. "
            "Java files may share storage with runtime/java. Do not edit them.\n")
        shutil.copyfile(launcher, work / exe.name)
        (work / cmd.name).write_text(
            '@echo off\ncd /d "%~dp0"\n"%~dp0atw-lunar-vulkan.exe" --lunar-vulkan %*\n',
            encoding="ascii", newline="\r\n")
        staged.rename(target)
        (work / exe.name).rename(exe)
        (work / cmd.name).rename(cmd)
    print(f"Installed {cmd}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    parser.add_argument("--launcher", type=Path, default=DEFAULT_LAUNCHER)
    parser.add_argument("--mesa", type=Path, help="Directory with the two pre-extracted x64 DLLs")
    args = parser.parse_args()
    install(args.package, args.launcher, args.mesa)
