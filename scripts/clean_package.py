"""Takes everything personal out of a package folder, or only looks for it.

clean_package.py PACKAGE          removes it
clean_package.py PACKAGE --check  fails when something is there

A package is made from a folder somebody plays in. What stays is ATW's own setup: the layout of Lunar's Default profile, the
options and ATW's pack. What goes: sign-ins, other profiles, statistics, waypoints, saved skins, lists of servers, settings
of old Forge mods (one of them keeps its files under the player's id), worlds, pictures and logs.
create_portable_bundle.ps1, create_linux_package.py and create_mac_package.py call it.
"""

import json
import shutil
import sys
from pathlib import Path

HOMES = ("data/home/.lunarclient", "data/lunar")
GAME = "data/home/AppData/Roaming/.minecraft/lunarclient"
SECRET = {"account.dat", "accounts.json", "launcher_lc_msa.json", "launcher_accounts.json", "launcher_msa_credentials.bin", "unlock.dat", "unlock.key"}
# Of Lunar's settings only these. Everything else in that folder is about the person who played.
PROFILE = {"mods.json", "general.json", "controls.json", "performance.json", "staff_mods.json"}
SETTINGS = {"version", "profile_manager.json"}
GAME_FILES = {"options.txt", "optionsLC.txt", "optionsof.txt", "optionsshaders.txt"}
GAME_FOLDERS = {"assets", "resourcepacks", "mods"}
# Files the launcher makes on the computer it runs on.
LAUNCHER = ("config/account.dat", "config/accounts", "config/unlock.dat", "config/unlock.key", "config/theme.json", "config/skins", "config/background.png", "logs", "data/cache",
            "data/tmp", "data/replaced", "data/games", "data/looks", "data/lunar/settings", "data/lunar/atw-installation")
PROFILES = [{"name": "Default", "displayName": "Default", "default": True, "active": True, "iconName": "crossed-swords", "server": ""}]


def personal(package):
    """The files and folders that have to go, as paths."""
    found = [package / name for name in LAUNCHER if (package / name).exists()]
    for home in HOMES:
        settings = package / home / "settings"
        for path in settings.iterdir() if settings.is_dir() else ():
            if path.name != "game":
                found.append(path)
        game = settings / "game"
        for path in game.iterdir() if game.is_dir() else ():
            if path.is_dir() and path.name == "Default":
                found += [inner for inner in path.iterdir() if inner.name not in PROFILE]
            elif path.is_dir() or path.name not in SETTINGS:
                found.append(path)
    game = package / GAME
    for path in game.iterdir() if game.is_dir() else ():
        if path.is_dir() and path.name not in GAME_FOLDERS or path.is_file() and path.name not in GAME_FILES:
            found.append(path)
        elif path.name == "mods":
            found += [inner for inner in path.iterdir() if inner.is_dir()]
    found += [path for path in package.rglob("*") if path.is_file() and (path.name in SECRET or path.name.endswith(".log") and "hs_err_pid" in path.name)]
    return sorted({path for path in found if not any(parent in found for parent in path.parents)})


# Minecraft 1.8.9's own keys and mouse, by LWJGL 2's numbers, and all particles. A new player gets these; who imports a game keeps their own.
KEYS = {"attack": -100, "use": -99, "forward": 17, "left": 30, "back": 31, "right": 32, "jump": 57, "sneak": 42, "sprint": 29, "drop": 16, "inventory": 18, "chat": 20,
        "playerlist": 15, "pickItem": -98, "command": 53, "screenshot": 60, "togglePerspective": 63, "fullscreen": 87, **{f"hotbar.{i}": i + 1 for i in range(1, 10)}}
FRESH = {**{f"key_key.{name}": str(code) for name, code in KEYS.items()}, "mouseSensitivity": "0.5", "particles": "0"}


def fresh(line):
    """One line of options.txt with Minecraft's own value."""
    name, _, value = line.rstrip(b"\r").partition(b":")
    own = FRESH.get(name.decode("latin-1"))
    return line if own is None else name + b":" + own.encode() + (b"\r" if line.endswith(b"\r") else b"")


def options(package):
    """Options that name the last server or have a player's keys, as (file, text without them)."""
    for name in ("options.txt", "optionsLC.txt"):
        path = package / GAME / name
        if not path.is_file():
            continue
        data = path.read_bytes()
        if name == "options.txt":
            lines = data.split(b"\n")
            clean = b"\n".join(b"lastServer:" + (b"\r" if line.endswith(b"\r") else b"") if line.startswith(b"lastServer:") else fresh(line) for line in lines)
        else:
            text = data.decode("utf-8", "surrogateescape") if utf8(data) else data.decode("cp1252")
            values = json.loads(text)
            clean = data
            # A newer version's keys are words there.
            own = {name: value for name, value in {"lastServer": "", **FRESH}.items() if name in values and values[name] != value and not str(values[name]).startswith("key.")}
            if own:
                values.update(own)
                clean = json.dumps(values, separators=(",", ":")).encode("ascii")
        if clean != data:
            yield path, clean


def utf8(data):
    try:
        data.decode("utf-8")
        return True
    except UnicodeDecodeError:
        return False


def managers(package):
    """Lists of profiles that name more than the one that is shipped."""
    for home in HOMES:
        path = package / home / "settings/game/profile_manager.json"
        if path.is_file():
            try:
                same = json.loads(path.read_text("utf-8-sig")) == PROFILES
            except ValueError:
                same = False
            if not same:
                yield path


def wheels(package):
    """Lunar's settings of the Default profile that keep the wheel from the hotbar, as (file, text without that)."""
    for home in HOMES:
        path = package / home / "settings/game/Default/general.json"
        if path.is_file():
            values = json.loads(path.read_text("utf-8-sig"))
            if values.pop("disableHotbarScrolling", False):
                yield path, json.dumps(values, separators=(",", ":"))


def check(package):
    """In words, what is personal in the package. It names no contents."""
    return [str(path.relative_to(package)) for path in personal(package)] + [f"{path.relative_to(package)}: last server or keys" for path, _ in options(package)] \
        + [f"{path.relative_to(package)}: profiles of a player" for path in managers(package)] \
        + [f"{path.relative_to(package)}: the wheel does not reach the hotbar" for path, _ in wheels(package)]


def clean(package):
    for path in personal(package):
        shutil.rmtree(path) if path.is_dir() and not path.is_symlink() else path.unlink()
    for path, data in list(options(package)):
        path.write_bytes(data)
    for path, text in list(wheels(package)):
        path.write_text(text, "utf-8")
    for path in managers(package):
        path.write_text(json.dumps(PROFILES, separators=(",", ":")), "utf-8")


def main():
    names = [name for name in sys.argv[1:] if name != "--check"]
    if len(names) != 1 or not (Path(names[0]) / "data").is_dir():
        raise SystemExit("clean_package.py PACKAGE [--check]")
    package = Path(names[0]).resolve()
    if "--check" not in sys.argv:
        clean(package)
    left = check(package)
    if left:
        raise SystemExit("Personal files in the package:\n" + "\n".join(left[:40]))
    print("Nothing personal in the package.")


if __name__ == "__main__":
    main()
