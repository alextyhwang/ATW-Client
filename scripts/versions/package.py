"""Put more Minecraft versions into an ATW package.

python scripts/versions/package.py PACKAGE --cache DIR --mods DIR [VERSION...]

Reads the pins in versions.json, downloads what is missing into the cache (Lunar, Mojang, and Azul for
Java, all checked by hash), copies it into the package and writes versions/catalog.json, which the
launcher reads. --mods is where modern/build.py put ATW-<version>.jar and ATW-look.jar, the pictures and
letters all versions share. Lunar has no mod loader for some versions; those are offered without the ATW mods.
Lunar's menu page is copied to data/lunar/ui-atw with modern/ui linked in; Lunar's own folder stays as it is.
Of 1.8.9 only one jar of Lunar's changes, so that it uses its class cache; runtime/java and runtime/weave stay.
"""
import argparse
import concurrent.futures as cf
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import uuid
import zipfile
from pathlib import Path

import lunarnames
from pack.install import install as install_pack

HERE = Path(__file__).resolve().parent
MENU = HERE.parents[1] / "modern/ui"
RELEASES = "https://multiver-releases.lunarclientprod.com/"
TEXTURES = "https://textures.lunarclientcdn.com/"
MIRROR = "https://maven-cache.lunarclientprod.com/maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/"
OBJECTS = "https://resources.download.minecraft.net/"
VULKAN_SINCE = (26, 4)
LOOK = "ATW-look.jar"
PATCHER = "ATW-start.jar"
# Lunar logs "Failed to render the cached hud" on every frame of these and draws no hotbar (December 2026).
BROKEN_HUD_CACHING = {"1.21.6", "1.21.7"}


def order(version):
    return tuple(int(part) for part in version.split("."))


class Cache:
    def __init__(self, root):
        self.root = root / "objects"
        self.root.mkdir(parents=True, exist_ok=True)

    def get(self, digest, url, kind="sha1"):
        path = self.root / digest
        if path.exists():
            return path
        for attempt in range(4):
            try:
                request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
                data = urllib.request.urlopen(request, timeout=120).read()
                if hashlib.new(kind, data).hexdigest() == digest:
                    break
            except OSError:
                pass
        else:
            raise SystemExit("Could not download a file with the pinned hash: " + url)
        part = self.root / (uuid.uuid4().hex + ".part")
        part.write_bytes(data)
        os.replace(part, path)
        return path


def below(root, name):
    path = os.path.abspath(os.path.join(root, name))
    if not path.startswith(os.path.abspath(root) + os.sep):
        raise SystemExit("A file name leaves its folder: " + name)
    return Path(path)


def place(source, target):
    """For files whose name or folder says what is in them, so the size tells whether one is whole."""
    if not target.exists() or target.stat().st_size != source.stat().st_size:
        replace(source, target)


def replace(source, target):
    """Never writes into the old file: a copy of a package can share it by hard links."""
    target.parent.mkdir(parents=True, exist_ok=True)
    part = target.with_name(target.name + "." + uuid.uuid4().hex[:8])
    shutil.copyfile(source, part)
    os.replace(part, target)


def unpack(archive, root, strip=0):
    with zipfile.ZipFile(archive) as zipped:
        for item in zipped.infolist():
            name = "/".join(item.filename.split("/")[strip:])
            if item.is_dir() or not name:
                continue
            target = below(root, name)
            if target.exists() and target.stat().st_size == item.file_size:
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(zipped.read(item))


def link_menu(source, target, ours=MENU):
    """Lunar's menu page with our script in front of its own. The game reads this copy (link/Bridge)."""
    if target.exists():
        shutil.rmtree(target)
    shutil.copytree(source, target)
    for path in ours.rglob("*"):
        if path.is_file():
            (target / path.relative_to(ours)).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(path, target / path.relative_to(ours))
    page = (source / "index.html").read_text("utf-8")
    if page.count('<script type="module"') != 1:
        raise SystemExit(f"Lunar's menu page has changed, so ours cannot be linked into it: {source / 'index.html'}")
    (target / "index.html").write_text(page.replace('<script type="module"', '<script src="/atw.js"></script>\n      <script type="module"'), "utf-8", newline="\n")


def change_lunar(files, patcher, java, classic=None):
    """Our calls in the package's copy of Lunar (modern/start). They need the ASM that is inside one of the changed jars.
    For the Lunar of 1.8.9 that is only its class cache, which Weave turns off for no need."""
    with tempfile.TemporaryDirectory() as temp:
        library = Path(temp, "asm.jar")
        shutil.copyfile(files / "genesis-0.1.0-SNAPSHOT-all.jar", library)
        subprocess.run([str(java), "-cp", os.pathsep.join([str(patcher), str(library)]), "com.atw.start.Patch", str(files)], check=True)
        if classic and classic.exists():
            subprocess.run([str(java), "-cp", os.pathsep.join([str(patcher), str(library)]), "com.atw.start.Patch", "--classic", str(classic)], check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("package", type=Path)
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--mods", type=Path, required=True)
    parser.add_argument("--packs", type=Path, help="where pack/convert.py put its ZIPs (private)")
    parser.add_argument("versions", nargs="*")
    options = parser.parse_args()
    package, cache = options.package.resolve(), Cache(options.cache)
    if not (package / "atw-launch.exe").exists():
        raise SystemExit("Not an ATW package: " + str(package))
    pins = json.loads((HERE / "versions.json").read_text("utf-8"))
    speed = json.loads((HERE / "speedmods.json").read_text("utf-8"))
    wanted = {v: pins[v] for v in options.versions or pins}
    lunar = package / "data/lunar"
    files = lunar / "offline/multiver"
    pool = cf.ThreadPoolExecutor(24)
    jobs = {}

    def queue(target, digest, url, kind="sha1"):
        if target not in jobs:
            jobs[target] = pool.submit(lambda: place(cache.get(digest, url, kind), target))

    def index(digest, url):
        """Rows of Lunar's lists: name, sha1, size, time."""
        return [line.rsplit(" ", 3) for line in cache.get(digest, url).read_text("utf-8").splitlines() if line.strip()]

    catalog, javas, objects, menus, registries = [], {}, set(), set(), {}
    for version, pin in wanted.items():
        natives = [f for f in pin["files"] if f[0] == "NATIVES"]
        native_key = hashlib.sha1("\n".join(sorted(f"{n}:{h}" for _, n, h, _ in natives)).encode()).hexdigest()[:16]
        for kind, name, digest, _ in pin["files"]:
            if kind == "NATIVES":
                unpack(cache.get(digest, RELEASES + name + "/" + digest), files / "natives" / native_key)
            else:
                queue(below(files, name), digest, RELEASES + name + "/" + digest)
        ui = pin["ui"]
        if ui["source"] not in jobs:
            jobs[ui["source"]] = pool.submit(lambda u=ui: unpack(cache.get(u["source"], RELEASES + "gameui-source.zip/" + u["source"]), lunar / "ui" / u["source"]))
            for name, digest, *_ in index(ui["index"], RELEASES + "gameui-index/" + ui["index"]):
                queue(below(lunar / "ui" / ui["source"] / "assets", name), digest, RELEASES + "gameui-asset/" + digest)
        for name, digest, *_ in index(pin["textures"], TEXTURES + "index/" + pin["textures"]):
            queue(below(lunar / "textures", name), digest, TEXTURES + "file/" + digest)
        assets = pin["assets"]
        listing = cache.get(assets["sha1"], assets["url"])
        place(listing, lunar / "shared/assets/indexes" / (assets["id"] + ".json"))
        for item in json.loads(listing.read_text("utf-8"))["objects"].values():
            digest = item["hash"]
            if digest not in objects:
                objects.add(digest)
                queue(lunar / "shared/assets/objects" / digest[:2] / digest, digest, OBJECTS + digest[:2] + "/" + digest)
        java = pin["java"]
        javas[java["major"]] = java
        mods, registry = [], ""
        ours = options.mods / f"ATW-{version}.jar"
        if pin["module"] == "fabric" and ours.exists():
            name, digest, *elsewhere = pin["fabricApi"]
            escaped = name.replace("+", "%2B")
            queue(package / "versions/mods" / f"fabric-api-{name}.jar", digest, elsewhere[0] if elsewhere else f"{MIRROR}{escaped}/fabric-api-{escaped}.jar")
            replace(ours, package / "versions/mods" / ours.name)
            mods = [f"fabric-api-{name}.jar", LOOK, ours.name]
            menus.add(ui["source"])
            modern = next((n, h) for k, n, h, _ in pin["files"] if k == "CLASS_PATH" and n.startswith("modern-"))
            if modern[1] not in registries:
                registries[modern[1]] = lunarnames.registry(cache.get(modern[1], RELEASES + "/".join(modern)))
            registry = registries[modern[1]]
        elif pin["module"] == "fabric":
            raise SystemExit(f"Build the ATW mod for {version} first: {ours} is missing")
        install_pack(options.packs, version, package)
        catalog.append({"id": version, "java": f"runtime/java-{java['major']}", "assetIndex": assets["id"], "natives": native_key, "ui": ui["source"],
                        "mainClass": pin["mainClass"], "packFormat": pin["packFormat"], "vulkan": order(version) >= VULKAN_SINCE, "hudCaching": version not in BROKEN_HUD_CACHING,
                        "jvm": pin["jvm"],
                        "classPath": [n for k, n, *_ in pin["files"] if k == "CLASS_PATH"],
                        "externalFiles": [n for k, n, *_ in pin["files"] if k == "EXTERNAL_FILE"], "mods": mods,
                        "registry": registry, "speed": speed.get(version, []) if mods else []})
    if menus:
        if not (options.mods / LOOK).exists():
            raise SystemExit(f"Build the ATW mods first: {options.mods / LOOK} is missing")
        replace(options.mods / LOOK, package / "versions/mods" / LOOK)
    for major, java in javas.items():
        root = package / "runtime" / f"java-{major}"
        if not (root / "bin/javaw.exe").exists():
            unpack(cache.get(java["sha256"], java["url"], "sha256"), root, strip=1)
        if not (root / "bin/ATW Client.exe").exists():
            subprocess.run([sys.executable, str(HERE.parent / "brand_windows_java.py"), str(root / "bin"), "--icon", str(package / "minecraft.ico")],
                           check=True, stdout=subprocess.DEVNULL)
    for job in jobs.values():
        job.result()
    pool.shutdown()
    # ATW's logo and name in Lunar's own menus, as on 1.8.9.
    subprocess.run([sys.executable, str(HERE.parent / "patch_lunar_branding.py"), str(files)], check=True)
    if menus:
        if not (options.mods / PATCHER).exists():
            raise SystemExit(f"Build the ATW mods first: {options.mods / PATCHER} is missing")
        change_lunar(files, options.mods / PATCHER, package / "runtime" / f"java-{max(javas)}" / "bin/java.exe",
                     package / "data/home/.lunarclient/offline/multiver")
    linked = lunar / "ui-atw"
    if linked.exists():
        shutil.rmtree(linked)
    for source in menus:
        link_menu(lunar / "ui" / source, linked / source)
    (package / "versions").mkdir(exist_ok=True)
    part = package / "versions/catalog.json.part"
    part.write_text(json.dumps({"format": 1, "versions": catalog}, indent=1) + "\n", "utf-8", newline="\n")
    os.replace(part, package / "versions/catalog.json")
    size = sum(p.stat().st_size for root in ("data/lunar", "versions", *(f"runtime/java-{m}" for m in javas)) for p in (package / root).rglob("*") if p.is_file())
    print(f"{len(catalog)} versions, {len(jobs)} files, {size >> 20} MB: " + ", ".join(v["id"] for v in catalog))


if __name__ == "__main__":
    main()
