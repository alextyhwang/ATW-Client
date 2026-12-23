"""Ask Lunar which files each Minecraft version needs and write them to versions.json. Then run lunarlibs.py.

python scripts/versions/pin.py [VERSION...]   without names: refresh the versions already pinned

Only names, hashes, sizes and flags are kept; package.py downloads the files themselves.
The installation number sent to Lunar is made up for each run.
"""
import concurrent.futures as cf
import hashlib
import json
import sys
import urllib.parse
import urllib.request
import uuid
from pathlib import Path

import lunarlibs

PINS = Path(__file__).with_name("versions.json")
API = "https://api.lunarclientprod.com/launcher"
MIRROR = "https://maven-cache.lunarclientprod.com/maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/"
MODRINTH = "https://api.modrinth.com/v2/project/fabric-api/version?"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
LAUNCHER = "3.8.10-ow"
# Lunar downloads this Fabric API when none is in the mods folder, but from Modrinth. Lunar's own mirror has the same builds,
# except up to 1.18.2, where its files are empty shells without the parts mods call; those come from Modrinth.
FABRIC_API = {"1.16.5": "0.42.0+1.16", "1.17.1": "0.46.1+1.17", "1.18.2": "0.77.0+1.18.2", "1.19.4": "0.87.2+1.19.4", "1.20.1": "0.92.5+1.20.1",
              "1.20.4": "0.97.2+1.20.4", "1.20.6": "0.100.8+1.20.6", "1.21.1": "0.115.6+1.21.1", "1.21.4": "0.119.2+1.21.4", "1.21.8": "0.134.0+1.21.8",
              "1.21.10": "0.134.1+1.21.10", "1.21.11": "0.140.0+1.21.11", "26.1.2": "0.145.2+26.1.1", "26.2": "0.152.1+26.2", "26.3": "0.160.5+26.3",
              "26.4.1": "0.169.3+26.4.1", "26.4": "0.169.2+26.4", "26.1.1": "0.145.2+26.1.1", "26.1": "0.145.2+26.1.1", "1.21.9": "0.134.0+1.21.9", "1.21.7": "0.129.0+1.21.7",
              "1.21.6": "0.128.2+1.21.6", "1.21.5": "0.128.2+1.21.5", "1.21.3": "0.114.0+1.21.3", "1.21": "0.102.0+1.21", "1.20.5": "0.97.8+1.20.5",
              "1.20.3": "0.91.1+1.20.3", "1.20.2": "0.91.6+1.20.2", "1.20": "0.83.0+1.20", "1.19.3": "0.76.1+1.19.3", "1.19.2": "0.77.0+1.19.2"}
# Flags of Lunar's that claim all memory at once or repeat what the launcher sets itself.
DROPPED = ("-XX:+AlwaysPreTouch",)
BASE = {"installation_id": str(uuid.uuid4()), "overwolf_muid": "", "os": "win32", "os_release": "10.0.22631", "arch": "x64", "launcher_version": LAUNCHER}


def fetch(url, data=None):
    headers = {"User-Agent": "Mozilla/5.0", "Content-Type": "application/json", "Accept": "*/*"}
    return urllib.request.urlopen(urllib.request.Request(url, data=data, headers=headers), timeout=90).read()


def size(file):
    """Lunar's list gives some archives the size of their neighbor, and the launcher takes sizes at their word. It makes the address itself, too."""
    url = lunarlibs.address(file["type"], file["name"], file["sha1"])
    if url != file["url"]:
        raise SystemExit("Lunar gives out a file at a new kind of address: " + file["url"])
    with urllib.request.urlopen(urllib.request.Request(url, method="HEAD", headers={"User-Agent": "Mozilla/5.0"}), timeout=30) as answer:
        return int(answer.headers["Content-Length"] or file["size"])


def fabric_api(version):
    """Name and SHA-1, and the address when Lunar's mirror only has the shell."""
    import io
    import zipfile
    name = FABRIC_API[version]
    escaped = name.replace("+", "%2B")
    jar = fetch(f"{MIRROR}{escaped}/fabric-api-{escaped}.jar")
    if any(n.startswith("META-INF/jars/") for n in zipfile.ZipFile(io.BytesIO(jar)).namelist()):
        return [name, hashlib.sha1(jar).hexdigest()]
    offers = json.loads(fetch(MODRINTH + urllib.parse.urlencode({"loaders": '["fabric"]', "game_versions": json.dumps([version])})))
    file = next(v for v in offers if v["version_number"] == name)["files"][0]
    return [name, file["hashes"]["sha1"], file["url"]]


def pack_format(client):
    """resource_major since 1.21.9, pack_version.resource before, one number in 1.16."""
    import io
    import zipfile
    with zipfile.ZipFile(io.BytesIO(client)) as jar:
        if "version.json" not in jar.namelist():
            return None
        pack = json.loads(jar.read("version.json"))["pack_version"]
    return pack if isinstance(pack, int) else pack.get("resource_major", pack.get("resource"))


def pin(version, module, assets, manifest):
    answer = json.loads(fetch(API + "/launch", json.dumps({**BASE, "version": version, "branch": "master", "args": [], "module": module, "canary_preference": "OPT_OUT",
                                                          "profile": {"id": str(uuid.uuid4()), "name": version}}).encode()))
    launch, jre = answer["launchTypeData"], answer["jre"]
    java = fetch(jre["download"]["url"])
    meta = json.loads(fetch(manifest[version]["url"]))
    format_ = pack_format(fetch(meta["downloads"]["client"]["url"]))
    pinned = {
        "module": module, "mainClass": launch["mainClass"], "packFormat": format_, "assets": {k: assets[k] for k in ("id", "url", "sha1")},
        "java": {"url": jre["download"]["url"], "sha256": hashlib.sha256(java).hexdigest(), "major": int(jre["download"]["url"].split("/zulu")[-1].split(".")[0])},
        "jvm": [a for a in jre["extraArguments"] if a not in DROPPED],
        "ui": {"source": answer["ui"]["sourceSha1"], "index": answer["ui"]["assets"]["indexSha1"]}, "textures": answer["textures"]["indexSha1"],
        "files": [[a["type"], a["name"], a["sha1"], size(a)] for a in launch["artifacts"]],
    }
    if module == "fabric":
        pinned["fabricApi"] = fabric_api(version)
    return pinned


def main():
    known = json.loads(PINS.read_text("utf-8")) if PINS.exists() else {}
    listed = json.loads(fetch(API + "/metadata/versions/lunar?" + urllib.parse.urlencode({**BASE, "branch": "master"})))
    offered = {s["id"]: s for v in listed["versions"] for s in v["subversions"]}
    manifest = {v["id"]: v for v in json.loads(fetch(MANIFEST))["versions"]}
    wanted = sys.argv[1:] or list(known)

    def one(version):
        if "fabric" not in [m["id"] for m in offered[version]["modules"]]:
            raise SystemExit(f"Lunar has no mod loader for {version}, so ATW leaves it out")
        return version, pin(version, "fabric", offered[version]["assets"], manifest)

    with cf.ThreadPoolExecutor(6) as pool:
        for version, pinned in pool.map(one, wanted):
            known[version] = pinned
            print(version, pinned["module"], "pack format", pinned["packFormat"], "Java", pinned["java"]["major"])
    known = dict(sorted(known.items(), key=lambda item: [int(p) for p in item[0].split(".")], reverse=True))
    text = json.dumps(known, indent=1)
    # One file per line keeps changes readable.
    import re
    PINS.write_text(re.sub(r"\[\s+(\"[A-Z_]+\"),\s+(\"[^\"]+\"),\s+(\"[0-9a-f]+\"),\s+(\d+)\s+\]", r"[\1, \2, \3, \4]", text) + "\n", "utf-8", newline="\n")
    print("not pinned:", ", ".join(sorted(set(offered) - set(known))))


if __name__ == "__main__":
    main()
