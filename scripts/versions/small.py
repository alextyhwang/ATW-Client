"""Makes the small download of a whole ATW package: the launcher and nothing that somebody else gives out or that can come later.

python scripts/versions/small.py PACKAGE OUT --cache DIR --server FOLDER --code WORD

PACKAGE is a finished package of any system with an address in versions/files.json (package.py --server). In OUT 1.8.9 becomes a version
that is downloaded like the others: Minecraft's files from Mojang, or from another launcher on that computer, Java from Azul, and
Lunar's changed jars, Weave and our pack from our own server. FOLDER is that of server.py; what is ours goes to FOLDER/public by its hash, and
FOLDER/public/get/WORD gets the archives and the two setup scripts (scripts/setup) that people start with one line.
Files Minecraft's code went into, above all the class cache, are left out. The first start makes them on the player's computer.

The launcher updates itself from the same place (src/updater): get/WORD/latest.json names the newest build of each system, with a list of its files, which are
in public by their hash, packed. What is new for the players comes from docs/NEWS.md, and without a line for this version nothing is made.
"""
import argparse
import hashlib
import json
import re
import shutil
import sys
import tarfile
import time
import urllib.request
import zipfile
import zlib
from pathlib import Path

import package as packing
import server
import systems

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import clean_package  # noqa: E402  which files are about the person who built it
import update_copy  # noqa: E402  which files are the player's

MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
HOME, GAME = packing.HOME, update_copy.GAME
JAVA = "runtime/java"
# Below this a file is not worth a question to the server.
LITTLE = 100_000
PIECE = 24_000_000
# Tells an installed launcher where it came from and which of its files are the program's.
UPDATE = "versions/update.json"
# Made by the program or the game, and old or full of Minecraft's classes.
MADE = ("logs", "data/cache", "data/tmp", "data/replaced", f"{update_copy.LUNAR}/offline/multiver/cache", "data/lunar", "data/games", "data/looks", "update-files")
# What we put into the Java of 1.8.9, by system: OpenGL on Vulkan for Windows.
INTO_JAVA = {systems.WINDOWS: ("bin/libgallium_wgl.dll", "bin/opengl32.dll")}
SCENE_WIDTH = 960


def ask(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"}), timeout=60).read()


def official():
    """Everything Mojang gives out for 1.8.9: SHA-1 to address."""
    about = next(each for each in json.loads(ask(MANIFEST))["versions"] if each["id"] == "1.8.9")
    game = json.loads(ask(about["url"]))
    found = {about["sha1"]: about["url"]}
    for each in (game["downloads"]["client"], game["assetIndex"]):
        found[each["sha1"]] = each["url"]
    for library in game["libraries"]:
        downloads = library["downloads"]
        for each in [downloads.get("artifact"), *downloads.get("classifiers", {}).values()]:
            if each:
                found[each["sha1"]] = each["url"]
    for each in json.loads(ask(game["assetIndex"]["url"]))["objects"].values():
        found[each["hash"]] = f"https://resources.download.minecraft.net/{each['hash'][:2]}/{each['hash']}"
    return found


def give(path, public):
    """Puts a file of ours on the server. Returns the row's last field: the pieces of a large one."""
    if path.stat().st_size <= PIECE:
        server.put([path], public)
        return []
    return packed(path, public)


def packed(path, public):
    """The same, but always packed."""
    public.mkdir(parents=True, exist_ok=True)
    pieces = []
    with open(path, "rb") as file:
        while block := file.read(PIECE):
            data = len(block).to_bytes(4, "big") + zlib.compress(block, 9)    # what qUncompress reads
            name = hashlib.sha256(data).hexdigest()
            if not (public / name).exists():
                (public / name).write_bytes(data)
            pieces.append([name, len(data)])
    return pieces


def smaller(path, target):
    from PIL import Image
    picture = Image.open(path).convert("RGB")
    picture.thumbnail((SCENE_WIDTH, SCENE_WIDTH))
    picture.save(target, quality=78, optimize=True, progressive=True)


def archive(root, names, target, windows):
    """A ZIP for Windows and .tar.xz elsewhere, which keeps programs and links. Equal files give an equal archive."""
    if windows:
        with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as out:
            for name in names:
                out.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), (root / name).read_bytes(), zipfile.ZIP_DEFLATED, 9)
        return
    with tarfile.open(target, "w:xz", preset=9) as out:
        for name in names:
            out.add(root / name, name, recursive=False)


def order(version):
    return [int(part) for part in version.split(".")]


def film_of(path):
    """1.8.9 for 1.8.9-1440.film, 1.8.9.jpg and 1.8.9.json."""
    return path.stem.rsplit("-", 1)[0]


def make(source, out, cache, public, scenes=None):
    system = systems.of_package(source)
    listed = json.loads((source / "versions/files.json").read_text("utf-8"))
    if not listed["server"]:
        raise SystemExit("This package has no address of our server")
    web = official()
    for row in listed["files"]:
        if row[3]:
            web.setdefault(row[1], row[3])
    if out.exists():
        raise SystemExit(f"{out} is there already")
    rows, pictures, films, theirs, ours = [], [], {}, 0, 0
    personal = {path.relative_to(source).as_posix() for path in clean_package.personal(source)}

    def add(row, to):
        to.append(len(listed["files"]))
        listed["files"].append(row)

    for path in sorted(source.rglob("*")):
        name = path.relative_to(source).as_posix()
        if update_copy.under(name, MADE) or update_copy.under(name, (JAVA,)) or update_copy.under(name, personal) or ("/" not in name and path.suffix == ".ps1") or ".log" in path.suffixes or (path.is_dir() and not path.is_symlink()):
            continue
        target = out / name
        target.parent.mkdir(parents=True, exist_ok=True)
        if path.is_symlink():
            shutil.copy2(path, target, follow_symlinks=False)
            continue
        size, players = path.stat().st_size, update_copy.under(name, update_copy.THEIRS) and not update_copy.under(name, update_copy.OURS)
        in_game = name.startswith(("data/", "runtime/")) and path.suffix != ".json" or "/textures/assets/" in name or "/assets/indexes/" in name
        if in_game:
            digest = packing.digest(path)
            if digest in web and not (players and "/assets/" not in name):
                add([packing.plain(name), digest, size, web[digest]], rows)
                theirs += size
                continue
            if size >= LITTLE and (not players or "/resourcepacks/" in name):
                pieces = give(path, public)
                add([packing.plain(name), server.sha256(path), size, "", *(["", pieces] if pieces else [])], rows)
                ours += size
                continue
        if name.startswith("branding/scenes/") and path.suffix == ".loop":
            # The main menu's picture in motion: only with that version, on every system.
            pieces = give(path, public)
            add([packing.plain(name), server.sha256(path), size, "", *(["", pieces] if pieces else [])], films.setdefault(path.stem, []))
            continue
        if name.startswith("branding/film/"):
            # The flight while a version starts: only with that version, and not on Linux, which has no player for it.
            if system != systems.LINUX:
                pieces = give(path, public)
                add([packing.plain(name), server.sha256(path), size, "", *(["", pieces] if pieces else [])], films.setdefault(film_of(path), []))
            continue
        if name.startswith(("branding/scenes/", "branding/shaders/")) and path.suffix == ".jpg":
            server.put([path], public)
            add([packing.plain(name), server.sha256(path), size, ""], pictures)
            if "/scenes/" in name:
                shutil.copyfile(scenes / path.name, target) if scenes else smaller(path, target)
            continue
        shutil.copy2(path, target)

    java = systems.pinned(json.loads((HERE / "versions.json").read_text("utf-8"))["1.20.4"], system)["java"]
    known = {row[1]: number for number, row in enumerate(listed["files"]) if not row[0]}
    if java["sha256"] not in known:
        known[java["sha256"]] = len(listed["files"])
        listed["files"].append(["", java["sha256"], cache.get(java["sha256"], java["url"], "sha256").stat().st_size, java["url"]])
    inside = []
    for name in INTO_JAVA.get(system, ()):
        path = source / JAVA / name
        pieces = give(path, public)
        inside.append([name, len(listed["files"])])
        listed["files"].append(["", server.sha256(path), path.stat().st_size, "", *(["", pieces] if pieces else [])])
    entry = {"to": JAVA, "unpack": [known[java["sha256"]]], "strip": systems.SYSTEMS[system]["strip"], "with": inside, "java": True}
    entry["key"] = hashlib.sha256(json.dumps([java["sha256"], [[name, listed["files"][number][1]] for name, number in inside]]).encode()).hexdigest()[:40]
    folder = len(listed["folders"])
    listed["folders"].append(entry)
    # A version has the pictures, and so the film and the moving menu, of the last update that has some (Scenes::base).
    updates = sorted((path.stem for path in (source / "branding/scenes").glob("*.jpg") if "-" not in path.stem), key=order)
    film = lambda version: films.get(max((each for each in updates if order(each) <= order(version)), key=order, default=""), [])
    catalog = json.loads((source / "versions/catalog.json").read_text("utf-8"))
    about = {each["id"]: each for each in catalog["versions"]}
    for version in listed["versions"]:
        version["files"] = sorted({*version["files"], *pictures, *film(version["id"])})
        version["folders"].append(folder)
        if film(version["id"]):     # asked for again when only these are other ones
            about[version["id"]]["pin"] = hashlib.sha256("\n".join([about[version["id"]]["pin"], *(listed["files"][number][1] for number in film(version["id"]))]).encode()).hexdigest()
    listed["versions"].append({"id": "1.8.9", "files": rows + pictures + film("1.8.9"), "folders": [folder], "jars": [], "objects": 31})
    parts = [sorted(listed["files"][number][:2] for number in rows + pictures + film("1.8.9")), entry["key"]]
    catalog = {"format": catalog["format"], "classic": {"pin": hashlib.sha256(json.dumps(parts).encode()).hexdigest()}, "versions": catalog["versions"]}
    shutil.rmtree(out / "versions/files", ignore_errors=True)
    packing.write(out / "versions/files.json", packing.rows(listed))
    packing.write(out / "versions/catalog.json", packing.rows(catalog))
    clean_package.clean(out)
    if left := clean_package.check(out):
        raise SystemExit("Personal files in the package:\n" + "\n".join(left))
    print(f"1.8.9: {len(rows)} files, {theirs / 1e6:.1f} MB from others and {ours / 1e6:.1f} MB from us, and Java")
    return system, listed["server"]


def version():
    return re.search(r"set\(LCQT_VERSION ([\d.]+)\)", (HERE.parents[1] / "CMakeLists.txt").read_text("utf-8"))[1]


def inner():
    """Our own count, which players never see: "v5"."""
    return re.search(r"set\(LCQT_VERSION_TAG (v\d+)\)", (HERE.parents[1] / "CMakeLists.txt").read_text("utf-8"))[1]


def written(text):
    return (HERE.parents[1] / "docs/NEWS.md").read_text("utf-8") if text is None else text


def big(wanted, text=None):
    """Whether the launcher plays the whole scene for this update: "big" behind the name in docs/NEWS.md."""
    return bool(re.search(rf"^## {re.escape(wanted)} big$", written(text), re.M))


def news(wanted, short, text=None):
    """The lines of a build in docs/NEWS.md, as the launcher shows them after an update. "[windows mac] ..." is only for these systems."""
    text = written(text)
    part = re.search(rf"^## {re.escape(wanted)}(?: big)?\n(.*?)(?=^## |\Z)", text, re.M | re.S)
    lines = [line[2:].strip() for line in part[1].splitlines() if line.startswith("- ")] if part else []
    marked = [re.fullmatch(r"(?:\[([a-z ]+)\] )?(.*)", line).groups() for line in lines]
    lines = [line for systems_, line in marked if not systems_ or short in systems_.split()]
    if not 1 <= len(lines) <= 3 or any(len(line) > 40 for line in lines):
        raise SystemExit(f"docs/NEWS.md needs one to three lines of at most 40 letters for {wanted} on {short}")
    return lines


def allowed(name):
    """The same rule as in src/updater/updatefiles.cpp: one name it does not take, and no launcher takes the whole update."""
    parts = name.split("/")
    return not re.search(r"[\x00-\x1f\\:]", name) and all(part and part[-1] not in " ." for part in parts) and (not update_copy.under(name, update_copy.THEIRS) or update_copy.under(name, update_copy.OURS))


def row(out, name, windows, public, brought):
    """What the launcher has to know about a file: name, SHA-256, size, rights, date and where its pieces are. Of a link: where it leads.
    A version that is installed puts a larger picture over some, which is then as right as ours and has to stay: the last field is its SHA-256."""
    if not allowed(name):
        raise SystemExit(f"No launcher would take this name in an update: {name}")
    path = out / name
    if path.is_symlink():
        return [name, path.readlink().as_posix()]
    about = path.stat()
    # The archive for Windows gives every file the same date.
    return [name, server.sha256(path), about.st_size, 0 if windows else about.st_mode & 0o777, 0 if windows else int(about.st_mtime), packed(path, public), *([brought[name]] if name in brought else [])]


def updates(out, names, public, windows, base, short, before, nightly=False):
    """Writes the package's own note and gives the server what an installed launcher needs. Returns this build's part of latest.json."""
    names = sorted({*names, UPDATE})
    brought = {each[0]: each[1] for each in json.loads((out / "versions/files.json").read_text("utf-8"))["files"] if each[0]}
    rows = [row(out, name, windows, public, brought) for name in names if name != UPDATE]
    about = {"version": version(), "inner": inner(), "news": news(inner(), short)}
    content = hashlib.sha256(json.dumps([about["version"], [each[:4] for each in rows]]).encode()).hexdigest()
    # The computers that pack know nothing of each other, but all know the time. The same files once more are no update.
    build = before["build"] if before.get("content") == content else int(time.strftime("%Y%m%d%H%M", time.gmtime()))
    if build <= before.get("build", 0) and before.get("content") != content:
        build = before["build"] + 1
    # Whoever is older than the last big update sees the scene, also when a small one came after it.
    about["big"] = build if big(inner()) and before.get("inner") != inner() else before.get("big", 0)
    packing.write(out / UPDATE, json.dumps({"format": 1, "address": base + "/", "system": short, "version": about["version"], "build": build, **({"nightly": True} if nightly else {}), "files": names}, indent=0))
    rows.append(row(out, UPDATE, windows, public, {}))
    text = json.dumps(sorted(rows), separators=(",", ":")).encode()
    data = len(text).to_bytes(4, "big") + zlib.compress(text, 9)
    name = hashlib.sha256(data).hexdigest()
    (public / name).write_bytes(data)
    return {**about, "build": build, "list": [name, len(data)], "content": content}


def publish(out, public, system, address, code, nightly=False):
    """The archives and the scripts with their hashes. Returns the lines people paste."""
    if not re.fullmatch(r"[a-z0-9-]{8,64}", code):
        raise SystemExit("The code needs 8 to 64 small letters, digits or dashes")
    place = public / "get" / code
    place.mkdir(parents=True, exist_ok=True)
    windows = system == systems.WINDOWS
    short = {systems.WINDOWS: "windows", systems.LINUX: "linux", systems.MAC: "mac"}[system]
    names = [path.relative_to(out).as_posix() for path in sorted(out.rglob("*")) if path.is_symlink() or path.is_file()]
    player = [name for name in names if update_copy.under(name, update_copy.THEIRS) and not update_copy.under(name, update_copy.OURS)]
    notes = place.parent.parent.parent / f"get-{code}.json"      # beside public, never on the server
    known = json.loads(notes.read_text("utf-8")) if notes.exists() else {}
    base = f"{address}get/{code}"
    latest = updates(out, [name for name in names if name not in set(player)], public, windows, base, short, known.get(short, {}).get("latest", {}), nightly)
    names, latest["archives"] = sorted({*names, UPDATE}), {}
    sums = {"latest": latest}
    for old in place.glob(f"{short}-*"):
        old.unlink()
    for part, wanted in (("app", [name for name in names if name not in set(player)]), ("first", player)):
        target = place / f"{short}-{part}.{'zip' if windows else 'tar.xz'}"
        archive(out, wanted, target, windows)
        sums[part] = server.sha256(target)
        latest["archives"][part] = [target.name, target.stat().st_size, sums[part]]
        print(f"{target.name}: {len(wanted)} files, {target.stat().st_size / 1e6:.1f} MB")
        if target.stat().st_size > server.LARGEST:
            if windows:
                raise SystemExit(f"Too large for the server: {target}")
            # unix.sh asks for .2, .3 and so on until there is none.
            data = target.read_bytes()
            for number in range(1, len(data) // PIECE + 1):
                target.with_name(f"{target.name}.{number + 1}").write_bytes(data[number * PIECE:(number + 1) * PIECE])
            target.write_bytes(data[:PIECE])
    known[short] = sums
    notes.write_text(json.dumps(known, indent=1), "utf-8")
    return scripts(place, known, base, windows)


def scripts(place, known, base, windows):
    """The two scripts and latest.json with everything known so far. The three systems are packed on three computers, so the last one writes them again."""
    for script, needs in (("windows.ps1", ("windows",)), ("unix.sh", ("mac", "linux"))):
        text = (HERE.parent / "setup" / script).read_text("utf-8").replace("@BASE@", base)
        for each in needs:
            for part in ("app", "first"):
                text = text.replace(f"@{each}-{part}@".upper(), known.get(each, {}).get(part, ""))
        if any(each in known for each in needs):
            (place / script.split(".")[0]).write_text(text, "utf-8", newline="\n")
    latest = {short: {key: value for key, value in about["latest"].items() if key != "content"} for short, about in sorted(known.items()) if "latest" in about}
    (place / "latest.json").write_text(json.dumps({"format": 1, "systems": latest}, indent=1), "utf-8", newline="\n")
    return [f'irm {base}/windows | iex' if windows else f'curl -fsSL {base}/unix | bash']


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("package", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--server", type=Path, required=True, help="the folder of server.py")
    parser.add_argument("--code", required=True, help="a word nobody guesses; part of the address")
    parser.add_argument("--nightly", action="store_true", help="for the trial word: the launcher and the game then show our own number")
    parser.add_argument("--scenes", type=Path, help="the small pictures of an earlier run (OUT/branding/scenes), for a computer without Pillow")
    options = parser.parse_args()
    public, out = options.server.resolve() / "public", options.out.resolve()
    system, address = make(options.package.resolve(), out, packing.Cache(options.cache.resolve()), public, options.scenes)
    for line in publish(out, public, system, address, options.code, options.nightly):
        print(line)


if __name__ == "__main__":
    main()
