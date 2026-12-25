"""Pictures of the launcher's pages without a window on the screen, for menu_pictures.py.

python scripts/tests/launcher_pictures/run.py BUILD PACKAGE OUT

BUILD is a finished MinGW build of atw-config (its objects are linked with main.cpp and a made-up version store), PACKAGE an ATW
package to take versions/catalog.json and branding from; nothing is written there. The compiler has to be in PATH.
"""
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SOURCE = HERE.parents[2] / "src"


def main():
    build, package, out = (Path(a).resolve() for a in sys.argv[1:4])
    rules = build / "CMakeFiles/atw-config.dir"
    work = build / "launcher-pictures"
    stage = work / "package"
    (stage / "config").mkdir(parents=True, exist_ok=True)
    (stage / "versions").mkdir(exist_ok=True)
    defines = re.search(r"CXX_DEFINES = (.*)", (rules / "flags.make").read_text())[1].split()
    objects = [o for o in re.findall(r'"([^"]+)"', (rules / "objects1.rsp").read_text()) if not re.search(r"versionstore\.cpp|config_main", o)]
    (work / "objects.rsp").write_text("\n".join(f'"{o}"' for o in objects))
    made = []
    for name in ("main", "store"):
        made.append(str(work / (name + ".o")))
        subprocess.run(["g++", "-O1", "-std=gnu++17", *defines, f"@{rules / 'includes_CXX.rsp'}", f"-I{SOURCE}", "-c", str(HERE / (name + ".cpp")), "-o", made[-1]], cwd=build, check=True)
    program = stage / "launcher_pictures.exe"
    subprocess.run(["g++", f"@{(work / 'objects.rsp').as_posix()}", *made, "-o", str(program), "@CMakeFiles/atw-config.dir/linkLibs.rsp"], cwd=build, check=True)
    for library in build.glob("*.dll"):
        shutil.copy2(library, stage)
    qt = Path(re.search(r"Qt6_DIR:PATH=(.*)/lib/cmake/Qt6", (build / "CMakeCache.txt").read_text())[1])
    for plugin in ("platforms/qoffscreen.dll", "imageformats/qjpeg.dll"):
        (stage / plugin).parent.mkdir(exist_ok=True)
        shutil.copy2(qt / "plugins" / plugin, stage / plugin)
    shutil.copy2(package / "versions/catalog.json", stage / "versions")
    if (package / "branding").exists():
        shutil.copytree(package / "branding", stage / "branding", dirs_exist_ok=True)
    (stage / "config/theme.json").write_text(json.dumps({"version": 1, "accent": "blue", "sounds": False}))
    (stage / "config/settings.json").write_text("{}")
    out.mkdir(parents=True, exist_ok=True)
    # An empty home, so that the pages don't show this computer's own packs and accounts.
    home = work / "home"
    home.mkdir(exist_ok=True)
    empty = {name: str(home) for name in ("USERPROFILE", "HOME", "APPDATA", "LOCALAPPDATA")}
    done = subprocess.run([str(program), str(out)], env={**os.environ, **empty, "QT_QPA_PLATFORM": "offscreen", "QT_SCALE_FACTOR": os.environ.get("QT_SCALE_FACTOR", "1")}, timeout=90)
    print(f"{len(list(out.glob('*.png')))} pictures in {out}")
    if done.returncode:
        raise SystemExit(f"The launcher ended with {done.returncode}: that many buttons were not there, or it crashed. Is PACKAGE as new as BUILD?")


if __name__ == "__main__":
    main()
