"""Copy the libraries Lunar loads for Minecraft 1.8.9 into a package.

python scripts/lunar_libraries.py GENESIS_JAR SOURCE_LIBRARIES TARGET_LIBRARIES

Lunar names them itself, in versions.conf inside its Genesis jar. Minecraft's own list is shorter: without jna-4.4.0.jar, for example,
the first start downloads it, and stops when there is no internet. A missing or broken file ends the packaging.
"""
import re
import shutil
import sys
import zipfile
from pathlib import Path


def named(genesis):
    """Paths below libraries/, in Lunar's order. Reads the pinned shape of versions.conf, not HOCON in general."""
    with zipfile.ZipFile(genesis) as jar:
        text = re.sub(r"#[^\n]*", "", jar.read("versions.conf").decode("utf-8"))
    section = re.search(r"\bv1_8\s*:\s*\$\{legacy\}\s*\{(.*?)\bmodules\s*:", text, re.S)
    listed = section and re.search(r"\bdependencies\s*:\s*\[([^]]*)\]", section[1], re.S)
    rows = re.findall(r'"([^"\n]+)"', listed[1]) if listed else []
    if not rows:
        raise SystemExit("Lunar's library list for 1.8.9 was not found in " + str(genesis))
    paths = []
    for row in rows:
        parts = row.split(":")
        if len(parts) not in (3, 4) or not all(re.fullmatch(r"[A-Za-z0-9_-][A-Za-z0-9_.-]*", part) for part in parts):
            raise SystemExit("Not a library name: " + row)
        paths.append("/".join([parts[0].replace(".", "/"), parts[1], parts[2], "-".join(parts[1:]) + ".jar"]))
    return paths


def copy(genesis, source, target):
    paths = named(genesis)
    bad = []
    for path in paths:
        try:
            with zipfile.ZipFile(Path(source) / path) as jar:
                if jar.testzip():
                    bad.append(path)
        except (OSError, zipfile.BadZipFile):
            bad.append(path)
    if bad:
        raise SystemExit("Missing or broken, so 1.8.9 would need internet to start: " + ", ".join(bad))
    for path in paths:
        (Path(target) / path).parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(Path(source) / path, Path(target) / path)
    return len(paths)


if __name__ == "__main__":
    print(f"  {copy(*sys.argv[1:4])} libraries Lunar names for 1.8.9")
