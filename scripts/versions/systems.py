"""The systems ATW runs on, and what of a version's pin differs between them.

versions.json has each version as Windows gets it. The versions' "systems" name what is different elsewhere: Java, Lunar's natives and flags that
come in front of the others. Everything else, above all Lunar's jars, is the same file on every system.
"""
from pathlib import Path

WINDOWS, LINUX, MAC = "win32/x64", "linux/x64", "darwin/arm64"
# What Lunar is told, the launcher and the Java program in a package, and how many folders of Azul's archive lead to Java's home.
SYSTEMS = {
    WINDOWS: {"ask": {"os": "win32", "os_release": "10.0.22631", "arch": "x64"}, "launcher": "atw-launch.exe", "java": "bin/java.exe", "strip": 1},
    LINUX: {"ask": {"os": "linux", "os_release": "6.12.0", "arch": "x64"}, "launcher": "atw-launch", "java": "bin/java", "strip": 1},
    MAC: {"ask": {"os": "darwin", "os_release": "24.6.0", "arch": "arm64"}, "launcher": "atw-launch.app/Contents/MacOS/atw-launch", "java": "bin/java", "strip": 3},
}


def of_package(package):
    """Which system a package is for, by the launcher in it."""
    found = [name for name, about in SYSTEMS.items() if (Path(package) / about["launcher"]).is_file()]
    if len(found) != 1:
        raise SystemExit("Not an ATW package: " + str(package))
    return found[0]


def differences(windows, other):
    """What has to be written down of another system's pin, next to the one for Windows."""
    plain = lambda pin: {**pin, "files": [row for row in pin["files"] if row[0] != "NATIVES"], "java": pin["java"]["major"], "jvm": None}
    if plain(windows) != plain(other):
        raise SystemExit("Lunar gives this system other files than Windows, not only another Java and other natives")
    first = other["jvm"][:len(other["jvm"]) - len(windows["jvm"])]
    if first + windows["jvm"] != other["jvm"]:
        raise SystemExit("Lunar starts Java with other flags on this system, not only with more in front")
    return {"java": other["java"], **({"jvm": first} if first else {}), "natives": [row for row in other["files"] if row[0] == "NATIVES"]}


def pinned(pin, system):
    """A version's pin as one system needs it."""
    windows = {key: value for key, value in pin.items() if key != "systems"}
    if system == WINDOWS:
        return windows
    own = pin.get("systems", {}).get(system)
    if not own:
        raise SystemExit(f"Nothing is pinned for {system}. Run pin.py --system {system}")
    files = [row for row in windows["files"] if row[0] != "NATIVES"]
    return {**windows, "java": own["java"], "jvm": own.get("jvm", []) + windows["jvm"], "files": files + own["natives"]}
