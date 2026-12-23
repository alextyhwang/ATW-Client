"""What Lunar downloads by itself on the first start of a version: libraries, Mojang's version file and the game.

python scripts/versions/lunarlibs.py GENESIS.JAR [VERSION...]

Lunar's bootstrap lists the libraries in its versions.conf, for every system at once, and fetches each one that is
not in .minecraft/libraries yet. It never checks a hash. So the install puts exactly these files there, checked, and the
first start needs no internet. game.json holds their hashes, sizes and places; the lists themselves are read from
the pinned bootstrap when a package is made.
"""
import concurrent.futures as cf
import hashlib
import json
import re
import sys
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

GAME = Path(__file__).with_name("game.json")
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
RELEASES = "https://multiver-releases.lunarclientprod.com/"
WEBOSR = "https://webosr-releases.lunarclientprod.com/"
DATA = "https://gamedatafiles.lunarclientcdn.com/"
MIRROR = "https://maven-cache.lunarclientprod.com/"
# Tried in this order. Only Mojang's and Lunar's own servers.
SHOPS = {"mojang": "https://libraries.minecraft.net/", "central": MIRROR + "repo1.maven.org/maven2/", "fabric": MIRROR + "maven.fabricmc.net/",
         "mirror": MIRROR + "libraries.minecraft.net/"}


def address(kind, name, digest):
    """Where Lunar gives out one of its files. Data files lie under their hash alone, the parts of its browser on a server of their own."""
    if kind == "EXTERNAL_FILE":
        return DATA + digest
    return (WEBOSR if kind == "NATIVES" and not name.startswith("client-natives") else RELEASES) + name + "/" + digest


def path(name):
    """group:artifact:version[:classifier] as Maven lays it out."""
    group, artifact, version, *classifier = name.split(":")
    return f"{group.replace('.', '/')}/{artifact}/{version}/{'-'.join([artifact, version, *classifier])}.jar"


def lists(text):
    """versions.conf as {"26.4.1": [paths]}. It is HOCON; only the dependency lists are read."""
    text = re.sub(r"(?m)(^|\s)#.*$", "", text)
    common = re.search(r"commonDependencies:\s*\[(.*?)\]", text, re.S)
    names = lambda part: [path(name) for name in re.findall(r'"([^"]+)"', part)]
    found, starts = {}, list(re.finditer(r"(?m)^v(\d+(?:_\d+)+):", text))
    for start, end in zip(starts, [m.start() for m in starts[1:]] + [len(text)]):
        own = re.search(r"dependencies:\s*(\$\{commonDependencies\})?\s*\[(.*?)\]", text[start.end():end], re.S)
        if own and own[1] and not common:
            raise SystemExit("Lunar's versions.conf has changed: no commonDependencies")
        if own:
            found[start[1].replace("_", ".")] = list(dict.fromkeys((names(common[1]) if own[1] else []) + names(own[2])))
    return found


def loader(jar):
    """Fabric's loader is not in versions.conf. A class of the bootstrap names it, right after its version."""
    name = b"net.fabricmc:fabric-loader"
    for entry in jar.namelist():
        if entry.startswith("com/moonsworth/") and entry.endswith(".class") and name in (data := jar.read(entry)):
            before = [text.decode() for size, text in re.findall(rb"\x01\x00(.)(\d+\.\d+\.\d+)", data[:data.index(name)], re.S) if size[0] == len(text)]
            if before:
                return [path(name.decode() + ":" + before[-1])]
    raise SystemExit("Lunar's bootstrap no longer names Fabric's loader")


def read(genesis, version):
    with zipfile.ZipFile(genesis) as jar:
        found = lists(jar.read("versions.conf").decode("utf-8"))
        more = loader(jar)
    # Lunar writes the first release of a line as v1_21_0.
    for name in (version, version + ".0"):
        if name in found:
            return found[name] + more
    raise SystemExit(f"Lunar's versions.conf has no libraries for {version}")


def ask(url, method="GET"):
    request = urllib.request.Request(url.replace("+", "%2B"), method=method, headers={"User-Agent": "Mozilla/5.0"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=30) as answer:
                return answer.read() if method == "GET" else int(answer.headers["Content-Length"] or 0) or len(ask(url))
        except urllib.error.HTTPError as error:
            if error.code in (403, 404):
                return None
        except OSError:
            pass
    raise SystemExit("No answer: " + url)


def pin_library(name):
    for shop, address in SHOPS.items():
        published = ask(address + name + ".sha1")
        digest = published.decode("ascii", "replace").strip()[:40] if published else ""
        if re.fullmatch(r"[0-9a-f]{40}", digest) and (size := ask(address + name, "HEAD")):
            return name, [digest, size, shop]
    raise SystemExit("Nobody has " + name)


def pin(genesis, versions):
    """Adds what is new to game.json."""
    known = json.loads(GAME.read_text("utf-8")) if GAME.exists() else {"versions": {}, "libraries": {}}
    manifest = {v["id"]: v for v in json.loads(ask(MANIFEST))["versions"]}
    for version in versions:
        text = ask(manifest[version]["url"])
        if hashlib.sha1(text).hexdigest() != manifest[version]["sha1"]:
            raise SystemExit("Hash mismatch: " + manifest[version]["url"])
        client = json.loads(text)["downloads"]["client"]
        known["versions"][version] = {"json": [manifest[version]["sha1"], len(text), manifest[version]["url"]], "client": [client["sha1"], client["size"], client["url"]]}
    wanted = {name for version in known["versions"] for name in read(genesis, version)}
    with cf.ThreadPoolExecutor(32) as pool:
        known["libraries"].update(pool.map(pin_library, sorted(wanted - set(known["libraries"]))))
    known["libraries"] = {name: known["libraries"][name] for name in sorted(wanted)}
    known["versions"] = dict(sorted(known["versions"].items(), key=lambda item: [int(p) for p in item[0].split(".")], reverse=True))
    # One file per line keeps changes readable.
    text = re.sub(r"\[\s+(\"[^\"]+\"),\s+(\d+),\s+(\"[^\"]+\")\s+\]", r"[\1, \2, \3]", json.dumps(known, indent=1))
    GAME.write_text(text + "\n", "utf-8", newline="\n")
    print(f"{len(known['versions'])} versions, {len(wanted)} libraries")


if __name__ == "__main__":
    pin(Path(sys.argv[1]), sys.argv[2:] or list(json.loads(Path(__file__).with_name("versions.json").read_text("utf-8"))))
