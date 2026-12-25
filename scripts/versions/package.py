"""Tell an ATW package about the other Minecraft versions. The launcher downloads the one a player asks for.

python scripts/versions/package.py PACKAGE --cache DIR --mods DIR [--packs DIR] [--server ADDRESS] [--marks ADDRESS] [--java JAVA] [--install] [VERSION...]

Writes versions/catalog.json (what a version starts with, read at every start) and versions/files.json (every file it
needs: where it goes, its hash and size, and who gives it out). Everything is pinned here, our own files too, so no server can
change what runs on a player's computer. src/core/versions/versioninstaller.cpp does the downloading and all the
changes to Lunar's files; there is no second way to install a version.

The package says which system it is for (systems.py). One for another system than this computer's can be written here as well: --java then
names a Java 17 or newer of this computer, because the package's own does not run on it, and --install has to wait for the other computer.
--server is the address of the folder that server.py writes. It is only in the package, never in the repository.
Without it our files go into the package, versions/files, and the launcher takes them from there.
--install then lets the launcher of the package install the versions too, with everything the cache has by hash.
Of 1.8.9 only one jar of Lunar's changes, so that it uses its class cache; runtime/java and runtime/weave stay.
"""
import argparse
import concurrent.futures as cf
import hashlib
import json
import os
import re
import shutil
import subprocess
import tempfile
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

import lunarlibs
import lunarnames
import server
import skins
import systems
from lunarlibs import RELEASES

HERE = Path(__file__).resolve().parent
TEXTURES = "https://textures.lunarclientcdn.com/"
MIRROR = "https://maven-cache.lunarclientprod.com/maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/"
VULKAN_SINCE = (26, 4)
# Lunar logs "Failed to render the cached hud" on every frame of these and draws no hotbar (December 2026).
BROKEN_HUD_CACHING = {"1.21.6", "1.21.7"}

JARS = "data/lunar/offline/multiver/"
HOME = "data/home/AppData/Roaming/.minecraft/"
SETUP = "data/lunar/atw-store/ATW-start.jar"
# Lunar's jars that get our name (Brand) and those that get our calls (Patch), which only go together.
BRANDED = {"lunar.jar", "lunar-lang.jar", "modern-0.1.0-SNAPSHOT-all-nomappings.jar"}
PATCHED = {"lunar.jar", "genesis-0.1.0-SNAPSHOT-all.jar", "lunar-fabric-mixins-0.1.0-SNAPSHOT-all.jar"}


def order(version):
    return tuple(int(part) for part in version.split("."))


def speed_for(mods, system, builds=None):
    """The speed mods one system gets. A build of our own takes the place of Modrinth's file and comes with the version."""
    chosen = []
    for mod in mods:
        if mod.get("system", system) != system:
            continue
        mod = {key: value for key, value in mod.items() if key != "system"}
        if build := (builds or {}).get(mod["id"]):
            mod.update(file=build.name, url="versions/mods/" + build.name, sha512=digest(build, "sha512"), size=build.stat().st_size)
        chosen.append(mod)
    return chosen


def digest(path, kind="sha1"):
    with open(path, "rb") as file:
        return hashlib.file_digest(file, kind).hexdigest()


class Cache:
    def __init__(self, root):
        self.root = root / "objects"
        self.root.mkdir(parents=True, exist_ok=True)

    def get(self, wanted, url, kind="sha1"):
        path = self.root / wanted
        if path.exists():
            return path
        for attempt in range(4):
            try:
                request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
                data = urllib.request.urlopen(request, timeout=120).read()
                if hashlib.new(kind, data).hexdigest() == wanted:
                    break
            except OSError:
                pass
        else:
            raise SystemExit("Could not download a file with the pinned hash: " + url)
        part = self.root / (uuid.uuid4().hex + ".part")
        part.write_bytes(data)
        os.replace(part, path)
        return path


def plain(name):
    """A path below the package, written with slashes. The launcher checks this again."""
    if not name or name.startswith("/") or re.search(r'[\\:*?"<>|\x00-\x1f]', name) or any(part in ("", ".", "..") for part in name.split("/")):
        raise SystemExit("A file name leaves its folder: " + name)
    return name


class Files:
    """versions/files.json while it is made. Files and folders many versions share are in it once."""

    def __init__(self, package):
        self.package = package
        self.files, self.folders, self.jars, self.objects, self.assets = [], [], [], {}, []
        self.known, self.names = {}, {}
        # What 1.8.9 brings, by size: some of it is what a newer version needs as well.
        self.classic = {}
        for path in (package / "data/home").rglob("*"):
            if path.is_file() and "resourcepacks" not in path.parts and path.suffix != ".json" and "settings" not in path.parts:
                self.classic.setdefault(path.stat().st_size, []).append(path)
        # Lunar's libraries that came with 1.8.9 stay when another version is removed. Once something has been installed, the
        # folder no longer shows which those are, so the list made before is used again.
        before = package / "versions/files.json"
        if (package / "data/lunar/atw-store").exists():
            self.keep = set(json.loads(before.read_text("utf-8")).get("keep", [])) if before.exists() else set()
        else:
            self.keep = {path.relative_to(package).as_posix() for folder in ("libraries", "versions") for path in (package / HOME / folder).rglob("*") if path.is_file()}

    def file(self, to, wanted, size, url):
        """url is "" for our own files. to is "" for one that is only read."""
        row = [plain(to) if to else "", wanted, size, url]
        key = to or wanted
        if key in self.known:
            if self.files[self.known[key]][:3] != row[:3]:
                raise SystemExit("Two versions want different files at the same place: " + key)
            return self.known[key]
        if to and url:
            target = self.package / to
            for path in self.classic.get(size, ()):
                if path != target and self.hash(path) == wanted:
                    row.append(path.relative_to(self.package).as_posix())
                    break
        self.known[key] = len(self.files)
        self.files.append(row)
        return self.known[key]

    def hash(self, path):
        if path not in self.names:
            self.names[path] = digest(path)
        return self.names[path]

    def folder(self, to, unpack, strip=0, inside=(), page=False, java=False):
        entry = {"to": plain(to), "unpack": unpack, "strip": strip, "with": [[plain(name), number] for name, number in inside]}
        entry.update({"page": True} if page else {}, **({"java": True} if java else {}))
        entry["key"] = hashlib.sha256(json.dumps([entry["strip"], page, java, [self.files[n][1] for n in unpack], [[name, self.files[n][1]] for name, n in inside]]).encode()).hexdigest()[:40]
        if entry not in self.folders:
            self.folders.append(entry)
        return self.folders.index(entry)

    def listing(self, listing):
        """One of Mojang's asset lists. Each version of the game has one, and most sounds are in all of them."""
        if listing not in self.assets:
            self.assets.append(listing)
            for item in json.loads(listing.read_text("utf-8"))["objects"].values():
                size, lists = self.objects.get(item["hash"], (item["size"], 0))
                self.objects[item["hash"]] = (size, lists | 1 << len(self.assets) - 1)
        return self.assets.index(listing)

    def make(self, cache, setup, java):
        """Changes Lunar's jars here once: it proves that ours still fit, and what comes out is pinned as well."""
        with tempfile.TemporaryDirectory(dir=cache.root.parent) as work:
            work = Path(work)
            jobs, names = [], {}
            for jar in self.jars:
                name, original = Path(jar["to"]).name, self.files[jar["file"]]
                names[name] = jar
                source = cache.get(original[1], original[3])
                jobs.append(["brand" if name in BRANDED else "copy", str(source), str(work / name)])
            (work / "jobs.txt").write_text("\n".join("\t".join(job) for job in jobs + [["patch", str(work)]]) + "\n", "utf-8")
            if subprocess.run([str(java), "-Xmx1500m", "-cp", str(setup), "com.atw.start.Setup", str(work / "jobs.txt")], stdout=subprocess.DEVNULL).returncode:
                raise SystemExit("Lunar's files could not be changed, see above")
            for name, jar in names.items():
                jar["made"], jar["size"] = digest(work / name), (work / name).stat().st_size


def write(path, value):
    path.parent.mkdir(exist_ok=True)
    part = path.with_name(path.name + ".part")
    part.write_text(value + "\n", "utf-8", newline="\n")
    os.replace(part, path)


def rows(value):
    """JSON with one line for each entry of the long lists."""
    parts = []
    for key, inner in value.items():
        if isinstance(inner, list):
            text = "[\n" + ",\n".join(json.dumps(each, ensure_ascii=False, separators=(",", ":")) for each in inner) + "\n]"
        else:
            text = json.dumps(inner, ensure_ascii=False, separators=(",", ":"))
        parts.append(json.dumps(key) + ": " + text)
    return "{\n" + ",\n".join(parts) + "\n}"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("package", type=Path)
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--mods", type=Path, required=True)
    parser.add_argument("--packs", type=Path, help="where pack/convert.py put its ZIPs (private)")
    parser.add_argument("--server", default="", help="https address of our files")
    parser.add_argument("--marks", help="wss address of services/marks, for the marks beside players' names")
    parser.add_argument("--java", type=Path, help="a Java of this computer, if the package is for another system")
    parser.add_argument("--install", action="store_true")
    parser.add_argument("versions", nargs="*")
    options = parser.parse_args()
    package, cache = options.package.resolve(), Cache(options.cache.resolve())
    system = systems.of_package(package)
    address = options.server.rstrip("/") + "/" if options.server else ""
    if address and not re.match(r"https://|http://127\.0\.0\.1[:/]", address):
        raise SystemExit("The server needs an https address")
    pins, speed = (json.loads((HERE / name).read_text("utf-8")) for name in ("versions.json", "speedmods.json"))
    game = json.loads(lunarlibs.GAME.read_text("utf-8"))
    wanted = {v: systems.pinned(pins[v], system) for v in options.versions or pins}
    setup = options.mods.resolve() / server.SETUP
    ours = server.ours(options.mods, options.packs, wanted)
    java = options.java or package / "runtime/java" / systems.SYSTEMS[system]["java"]
    listed, catalog, registries = Files(package), [], {}

    def index(wanted_hash, url):
        """Rows of Lunar's lists: name, sha1, size, time."""
        return [line.rsplit(" ", 3) for line in cache.get(wanted_hash, url).read_text("utf-8").splitlines() if line.strip()]

    def own(path, to=""):
        return listed.file(to, server.sha256(path), path.stat().st_size, "")

    # Everything the lists below look into, side by side.
    needed = set()
    for pin in wanted.values():
        named = {name: (name, value) for kind, name, value, _ in pin["files"]}
        needed |= {(pin["java"]["sha256"], pin["java"]["url"], "sha256"), (pin["assets"]["sha1"], pin["assets"]["url"], "sha1"), (pin["textures"], TEXTURES + "index/" + pin["textures"], "sha1"),
                   (pin["ui"]["index"], RELEASES + "gameui-index/" + pin["ui"]["index"], "sha1"), (pin["ui"]["source"], RELEASES + "gameui-source.zip/" + pin["ui"]["source"], "sha1")}
        needed |= {(value, RELEASES + name + "/" + value, "sha1") for name, value in named.values() if name in BRANDED | PATCHED}
    with cf.ThreadPoolExecutor(12) as pool:
        list(pool.map(lambda each: cache.get(*each), needed))

    for version, pin in wanted.items():
        files, folders, jars, natives = [], [], [], []
        classpath = {name: (value, size) for kind, name, value, size in pin["files"] if kind == "CLASS_PATH"}
        for kind, name, value, size in pin["files"]:
            url = lunarlibs.address(kind, name, value)
            if kind == "NATIVES":
                natives.append((name, value, size, url))
            elif name in BRANDED | PATCHED:
                jar = {"to": JARS + name, "file": listed.file("", value, size, url), "brand": name in BRANDED, "patch": name in PATCHED}
                if jar not in listed.jars:
                    listed.jars.append(jar)
                jars.append(listed.jars.index(jar))
            else:
                files.append(listed.file(JARS + plain(name), value, size, url))
        native_key = hashlib.sha1("\n".join(sorted(f"{n}:{h}" for n, h, *_ in natives)).encode()).hexdigest()[:16]
        folders.append(listed.folder(JARS + "natives/" + native_key, [listed.file("", *each[1:]) for each in natives]))

        ui = pin["ui"]
        source = cache.get(ui["source"], RELEASES + "gameui-source.zip/" + ui["source"])
        inside = [("assets/" + name, listed.file("", value, int(size), RELEASES + "gameui-asset/" + value))
                  for name, value, size, _ in index(ui["index"], RELEASES + "gameui-index/" + ui["index"])]
        inside += [(path.relative_to(server.MENU).as_posix(), own(path)) for path in ours if server.MENU in path.parents]
        page = listed.file("", ui["source"], source.stat().st_size, RELEASES + "gameui-source.zip/" + ui["source"])
        folders.append(listed.folder("data/lunar/ui-atw/" + ui["source"], [page], 0, inside, page=True))

        major = pin["java"]["major"]
        archive = listed.file("", pin["java"]["sha256"], cache.get(pin["java"]["sha256"], pin["java"]["url"], "sha256").stat().st_size, pin["java"]["url"])
        folders.append(listed.folder(f"runtime/java-{major}", [archive], systems.SYSTEMS[system]["strip"], java=True))

        files += [listed.file("data/lunar/textures/" + name, value, int(size), TEXTURES + "file/" + value) for name, value, size, _ in index(pin["textures"], TEXTURES + "index/" + pin["textures"])]
        assets = pin["assets"]
        listing = cache.get(assets["sha1"], assets["url"])
        files.append(listed.file(f"data/lunar/shared/assets/indexes/{assets['id']}.json", assets["sha1"], listing.stat().st_size, assets["url"]))

        # What Lunar would fetch by itself on the first start.
        about = game["versions"][version]
        for kind, name in (("json", f"{version}/{version}.json"), ("client", f"{version}/{version}.jar")):
            files.append(listed.file(HOME + "versions/" + name, *about[kind]))
        genesis = "genesis-0.1.0-SNAPSHOT-all.jar"
        for name in lunarlibs.read(cache.get(classpath[genesis][0], RELEASES + genesis + "/" + classpath[genesis][0]), version):
            value, size, shop = game["libraries"][name]
            files.append(listed.file(HOME + "libraries/" + name, value, size, urllib.parse.quote(lunarlibs.SHOPS[shop] + name, ":/")))

        name, value, *elsewhere = pin["fabricApi"]
        escaped = name.replace("+", "%2B")
        api = elsewhere[0] if elsewhere else f"{MIRROR}{escaped}/fabric-api-{escaped}.jar"
        files.append(listed.file(f"versions/mods/fabric-api-{name}.jar", value, cache.get(value, api).stat().st_size, api))
        files += [own(options.mods / each, "versions/mods/" + each) for each in (server.LOOK, f"ATW-{version}.jar")]
        files.append(own(setup, SETUP))
        fast = speed_for(speed.get(version, []), system, server.builds_of(options.mods, version))
        files += [own(options.mods / mod["file"], mod["url"]) for mod in fast if mod["url"].startswith("versions/")]
        if start := server.start_of(options.mods, version):
            files.append(own(start, f"versions/starts/{version}.txt.gz"))
        entry = {"files": sorted(files), "folders": folders, "jars": jars, "objects": listed.listing(listing)}
        if pack := server.pack_of(options.packs, version):
            entry["pack"] = own(pack, f"data/games/{version}/resourcepacks/{pack.name}")

        modern = next(name for name in classpath if name.startswith("modern-"))
        if classpath[modern] not in registries:
            registries[classpath[modern]] = lunarnames.registry(cache.get(classpath[modern][0], RELEASES + modern + "/" + classpath[modern][0]))
        catalog.append(({"id": version, "java": f"runtime/java-{major}", "assetIndex": assets["id"], "natives": native_key, "ui": ui["source"],
                         "mainClass": pin["mainClass"], "packFormat": pin["packFormat"], "vulkan": order(version) >= VULKAN_SINCE, "hudCaching": version not in BROKEN_HUD_CACHING,
                         "jvm": pin["jvm"], "classPath": list(classpath), "externalFiles": [n for k, n, *_ in pin["files"] if k == "EXTERNAL_FILE"],
                         "mods": [f"fabric-api-{name}.jar", server.LOOK, f"ATW-{version}.jar"], "registry": registries[classpath[modern]], "speed": fast}, entry))

    # 1.8.9 has no entry of its own here; its list lies in the package.
    if start := server.start_of(options.mods, "1.8.9"):
        (package / "versions/starts").mkdir(parents=True, exist_ok=True)
        shutil.copyfile(start, package / "versions/starts" / start.name)
    listed.make(cache, setup, java)
    for about, entry in catalog:
        # The launcher marks an installed version with this. Another file anywhere in it, and the version is asked for again.
        parts = [sorted(listed.files[n][:2] for n in entry["files"]), sorted(listed.folders[n]["key"] for n in entry["folders"]),
                 sorted([listed.jars[n]["to"], listed.jars[n]["made"]] for n in entry["jars"])]
        about["pin"] = hashlib.sha256(json.dumps(parts).encode()).hexdigest()
    skins.put(package, cache)
    bundled = package / "versions/files"
    shutil.rmtree(bundled, ignore_errors=True)
    if not address:
        server.put(ours, bundled)
    write(package / "versions/files.json", rows({"format": 1, "server": address, "files": listed.files, "folders": listed.folders, "jars": listed.jars,
                                                 "objects": [f"{name} {size} {lists:x}" for name, (size, lists) in sorted(listed.objects.items())], "keep": sorted(listed.keep & {row[0] for row in listed.files}),
                                                 "versions": [{"id": about["id"], **entry} for about, entry in catalog]}))
    write(package / "versions/catalog.json", rows({"format": 2, "versions": [about for about, _ in catalog]}))
    # In a file of its own, so that no log shows it as part of Java's command line. The game reads it (docs/CLIENT_MARKS.md).
    (package / "versions/marks.txt").unlink(missing_ok=True)
    if options.marks:
        (package / "versions/marks.txt").write_text(options.marks + "\n", "utf-8")
    classic = package / "data/home/.lunarclient/offline/multiver"
    if classic.exists() and subprocess.run([str(java), "-cp", str(setup), "com.atw.start.Patch", "--classic", str(classic)]).returncode:
        raise SystemExit("Lunar's files of 1.8.9 were not changed, see above")
    size = sum(path.stat().st_size for path in (package / "versions").rglob("*") if path.is_file())
    print(f"{len(catalog)} versions, {len(listed.files)} files and {len(listed.objects)} assets listed, {size / 1e6:.1f} MB in the package")
    if options.install:
        for about, _ in catalog:
            if subprocess.run([str(package / systems.SYSTEMS[system]["launcher"]), "--install", about["id"]], env={**os.environ, "ATW_FILES": str(cache.root)}).returncode:
                raise SystemExit("Not installed: " + about["id"])


if __name__ == "__main__":
    main()
