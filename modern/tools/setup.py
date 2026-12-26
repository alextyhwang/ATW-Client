"""Fetch what the modern ATW mod compiles against, from Mojang and Lunar's Maven mirror only.

setup.py CACHE_DIR VERSION...   Every download is checked against its published hash.
"""
import concurrent.futures as cf
import hashlib
import json
import sys
import urllib.request
import uuid
from pathlib import Path

MIRROR = "https://maven-cache.lunarclientprod.com/"
FABRIC, CENTRAL = MIRROR + "maven.fabricmc.net/", MIRROR + "repo1.maven.org/maven2/"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
TOOLS = [
    (FABRIC, "net/fabricmc/tiny-remapper/0.15.0/tiny-remapper-0.15.0.jar"),
    (FABRIC, "net/fabricmc/mapping-io/0.9.2/mapping-io-0.9.2.jar"),
    (FABRIC, "net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar"),
    (FABRIC, "net/fabricmc/sponge-mixin/0.17.5+mixin.0.8.7/sponge-mixin-0.17.5+mixin.0.8.7.jar"),
] + [(CENTRAL, f"org/ow2/asm/{n}/9.11.1/{n}-9.11.1.jar") for n in ("asm", "asm-tree", "asm-commons", "asm-util", "asm-analysis")] + [(CENTRAL, "org/eclipse/jdt/ecj/3.47.0/ecj-3.47.0.jar")]

# Versions whose shaders we change: they need Iris and Sodium to compile.
BESIDE = ("26.4.1", "26.4", "26.3", "26.2", "1.21.11")


def get(url):
    for attempt in range(4):
        try:
            request = urllib.request.Request(url.replace("+", "%2B"), headers={"User-Agent": "Mozilla/5.0"})
            return urllib.request.urlopen(request, timeout=90).read()
        except OSError:
            if attempt == 3:
                raise


def put(path, url, sha1):
    if path.exists():
        return path
    data = get(url)
    if hashlib.sha1(data).hexdigest() != sha1:
        raise SystemExit("Hash mismatch: " + url)
    path.parent.mkdir(parents=True, exist_ok=True)
    part = path.with_name(uuid.uuid4().hex)
    part.write_bytes(data)
    part.replace(path)
    return path


def maven(cache, repo, name):
    path = cache / "tools" / name.rsplit("/", 1)[1]
    return path if path.exists() else put(path, repo + name, get(repo + name + ".sha1").decode().strip()[:40])


def beside(cache, version):
    """Mods our own reach into: the files the launcher would download, to compile against and never shipped."""
    pins = json.loads((Path(__file__).resolve().parents[2] / "scripts/versions/speedmods.json").read_text("utf-8")).get(version, [])
    for mod in pins:
        path = cache / version / "beside" / mod["file"]
        if mod["id"] not in ("sodium", "iris") or path.exists():
            continue
        data = get(mod["url"].replace("%2B", "+"))
        if hashlib.sha512(data).hexdigest() != mod["sha512"]:
            raise SystemExit("Hash mismatch: " + mod["url"])
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


def main():
    cache = Path(sys.argv[1])
    entries = {v["id"]: v for v in json.loads(get(MANIFEST))["versions"]}
    with cf.ThreadPoolExecutor(16) as pool:
        jobs = [pool.submit(maven, cache, r, n) for r, n in TOOLS]
        for version in sys.argv[2:]:
            if version in BESIDE:
                jobs.append(pool.submit(beside, cache, version))
            root = cache / version
            meta = json.loads(put(root / "version.json", entries[version]["url"], entries[version]["sha1"]).read_text("utf-8"))
            downloads = meta["downloads"]
            jobs.append(pool.submit(put, root / "client.jar", downloads["client"]["url"], downloads["client"]["sha1"]))
            if "client_mappings" in downloads:
                jobs.append(pool.submit(put, root / "client.txt", downloads["client_mappings"]["url"], downloads["client_mappings"]["sha1"]))
                name = f"net/fabricmc/intermediary/{version}/intermediary-{version}-v2.jar"
                jobs.append(pool.submit(maven, cache, FABRIC, name))
            paths = []
            for library in meta["libraries"]:
                artifact = library.get("downloads", {}).get("artifact")
                if artifact and "natives" not in artifact["path"]:
                    path = cache / "libraries" / artifact["path"]
                    paths.append(str(path))
                    if not any(j for j in jobs if getattr(j, "path", None) == path):
                        job = pool.submit(put, path, artifact["url"], artifact["sha1"])
                        job.path = path
                        jobs.append(job)
            (root / "libraries.txt").write_text("\n".join(dict.fromkeys(paths)))
        for job in jobs:
            job.result()
    print("ready:", *sys.argv[2:])


if __name__ == "__main__":
    main()
