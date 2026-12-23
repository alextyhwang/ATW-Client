"""Keep res/shader-looks.json: which shader packs ATW offers, by hash, and where each was seen working.

python scripts/versions/shaderlooks.py files                          # the newest file of each look, as Modrinth has it now
python scripts/versions/shaderlooks.py seen VERSION RENDERER LOOK...  # these, and only these, were seen working there

A look is offered only on a version and renderer (opengl, vulkan) it was seen on, in a world, with outlines, minimap and world
marks. A newer file of a look counts from the next "seen" on; until then a version keeps the file it was seen with.
"""
import json
import re
import sys
import urllib.request
from pathlib import Path

LIST = Path(__file__).resolve().parents[2] / "res/shader-looks.json"
API = "https://api.modrinth.com/v2/project/{}/version"


def newest(project):
    request = urllib.request.Request(API.format(project), headers={"User-Agent": "Mozilla/5.0"})
    builds = [b for b in json.loads(urllib.request.urlopen(request, timeout=60).read()) if b["version_type"] == "release"]
    build = max(builds, key=lambda b: b["date_published"])
    file = next((f for f in build["files"] if f["primary"]), build["files"][0])
    if not file["url"].startswith("https://cdn.modrinth.com/") or not re.fullmatch(r"[^\\/:*?\"<>|]+\.zip", file["filename"]):
        raise SystemExit(f"Unexpected file for {project}: {file['filename']}")
    return {"name": file["filename"], "url": file["url"], "sha512": file["hashes"]["sha512"], "size": file["size"]}


def main(words):
    data = json.loads(LIST.read_text("utf-8"))
    if words[:1] == ["files"]:
        for look in data["looks"]:
            file = newest(look["project"])
            look["file"] = file["name"][:-4]
            data["files"][look["file"]] = file
            print(look["name"], file["name"], file["size"] >> 10, "KB")
    elif words[:1] == ["seen"] and len(words) >= 3:
        version, renderer, looks = words[1], words[2], words[3:]
        unknown = set(looks) - {look["id"] for look in data["looks"]}
        if unknown:
            raise SystemExit(f"No such look: {', '.join(unknown)}")
        for look in data["looks"]:
            here = look["seen"].setdefault(version, {})
            here.pop(renderer, None)
            if look["id"] in looks:
                here[renderer] = look["file"]
            if not here:
                del look["seen"][version]
            look["seen"] = dict(sorted(look["seen"].items(), key=lambda item: [int(p) for p in item[0].split(".")]))
    else:
        raise SystemExit(__doc__)
    used = {name for look in data["looks"] for here in look["seen"].values() for name in here.values()} | {look.get("file") for look in data["looks"]}
    data["files"] = {name: file for name, file in data["files"].items() if name in used}
    LIST.write_text(json.dumps(data, indent=1, ensure_ascii=False) + "\n", "utf-8", newline="\n")


if __name__ == "__main__":
    main(sys.argv[1:])
