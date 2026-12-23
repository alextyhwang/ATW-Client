"""Find the class that holds Lunar's services in its scrambled jar.

python scripts/versions/lunarnames.py JAR

Lunar renames its classes in every build. This one is known by its shape: static isLoaded() and
forEach(Consumer), which keep their names, next to methods that return an Optional for a Class.
The mod (link/LunarMods) goes on from there by shape too, so nothing scrambled is written down.
"""
import struct
import sys
import zipfile

STATIC = 8


def methods(data):
    """Name, descriptor and flags of every method in a class file."""
    count, at, pool = struct.unpack_from(">H", data, 8)[0], 10, {}
    index = 1
    while index < count:
        tag = data[at]
        if tag == 1:
            length = struct.unpack_from(">H", data, at + 1)[0]
            pool[index] = data[at + 3:at + 3 + length].decode("utf-8", "replace")
            at += 3 + length
        elif tag in (5, 6):
            at += 9
            index += 1
        elif tag in (7, 8, 16, 19, 20):
            at += 3
        elif tag == 15:
            at += 4
        else:
            at += 5
        index += 1
    at += 6
    at += 2 + 2 * struct.unpack_from(">H", data, at)[0]
    found = []
    for kind in ("fields", "methods"):
        number = struct.unpack_from(">H", data, at)[0]
        at += 2
        for _ in range(number):
            flags, name, desc, attributes = struct.unpack_from(">HHHH", data, at)
            at += 8
            for _ in range(attributes):
                at += 6 + struct.unpack_from(">I", data, at + 2)[0]
            if kind == "methods":
                found.append((pool[name], pool[desc], flags))
    return found


def registry(jar):
    hits = []
    with zipfile.ZipFile(jar) as files:
        for name in files.namelist():
            if not name.startswith("com/moonsworth/lunar/client/") or not name.endswith(".class"):
                continue
            data = files.read(name)
            if b"forEach" not in data or b"isLoaded" not in data:
                continue
            static = {(n, d) for n, d, flags in methods(data) if flags & STATIC}
            if {("isLoaded", "()Z"), ("forEach", "(Ljava/util/function/Consumer;)V")} <= static and any(d == "(Ljava/lang/Class;)Ljava/util/Optional;" for _, d in static):
                hits.append(name[:-6].replace("/", "."))
    if len(hits) != 1:
        raise SystemExit(f"Lunar's registry was not found in {jar}: {len(hits)} classes look like it. Its mods could not be switched from the ATW menu.")
    return hits[0]


if __name__ == "__main__":
    print(registry(sys.argv[1]))
