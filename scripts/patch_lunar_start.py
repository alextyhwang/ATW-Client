"""Let the Lunar of 1.8.9 use its own class cache together with Weave.

python scripts/patch_lunar_start.py FOLDER      (.lunarclient/offline/multiver of a private package)

Lunar can keep the game's classes the way they are after its mixins and read them back at the next start. Weave
turns that off for every Lunar by setting ichor.prebakeClasses to false. Weave's own changes are made later, when
Java defines a class, and never reach the cache. So Lunar's boot code reads the setting under a name of ours:
-Datw.bakeClasses=false still turns the cache off. Running it again changes nothing.
"""
import argparse
import os
from pathlib import Path
import struct
import tempfile
import zipfile

JAR = "genesis-0.1.0-SNAPSHOT-all.jar"
PLACE = "com/moonsworth/lunar/ichor/api/IchorAPI.class"
THEIRS, OURS = b"ichor.prebakeClasses", b"atw.bakeClasses"


def word(text):
    """A string in a class file's constant pool."""
    return b"\x01" + struct.pack(">H", len(text)) + text


def change(data):
    """The class with our name in it, or None if it has it already."""
    if data.count(word(OURS)) == 1 and THEIRS not in data:
        return None
    if data.count(word(THEIRS)) != 1:
        raise SystemExit(f"Lunar has changed: {PLACE} does not ask for {THEIRS.decode()} once, so the class cache of 1.8.9 cannot be turned on")
    return data.replace(word(THEIRS), word(OURS))


def patch(folder):
    jar = Path(folder) / JAR
    with zipfile.ZipFile(jar) as source:
        if PLACE not in source.namelist():
            raise SystemExit(f"Lunar has changed: {jar.name} has no {PLACE}")
        changed = change(source.read(PLACE))
        if changed is None:
            print("Lunar's class cache for 1.8.9: already on")
            return False
        handle, temp = tempfile.mkstemp(prefix=".atw-start-", suffix=".jar", dir=jar.parent)
        os.close(handle)
        try:
            with zipfile.ZipFile(temp, "w") as target:
                for info in source.infolist():
                    target.writestr(info, changed if info.filename == PLACE else source.read(info))
        except BaseException:
            os.unlink(temp)
            raise
    os.replace(temp, jar)
    print("Lunar's class cache for 1.8.9: on")
    return True


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("folder", type=Path)
    patch(parser.parse_args().folder)
