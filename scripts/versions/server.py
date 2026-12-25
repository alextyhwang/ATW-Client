"""The folder our own server gives out: ATW's mods, its menu script, the setup program and the converted packs, each named by its SHA-256.

python scripts/versions/server.py FOLDER --mods DIR [--packs DIR] [VERSION...]

FOLDER/public is what the server shows, FOLDER/wrangler.jsonc tells Cloudflare so. Lunar's and Mojang's files are never in it.
Files that are there already stay, because launchers people have ask for them by name: keep FOLDER, and use it
again for the next release. package.py --server ADDRESS then writes the address into a package.
The launcher checks each file against the hash in its package. Only an update of the launcher itself (docs/UPDATES.md) trusts what the server says is new.
"""
import argparse
import hashlib
import json
import os
import shutil
import uuid
from pathlib import Path

HERE = Path(__file__).resolve().parent
MENU = HERE.parents[1] / "modern/ui"
LOOK, SETUP = "ATW-look.jar", "ATW-start.jar"
# Speed mods we build ourselves, and for which versions (scripts/mac/iris-on-metal). Used where the file lies in MODS.
OWN_BUILDS = {"puremetal": ("pure-metal-*+atw.*.jar", ("26.4.1",))}
# Cloudflare's limits for the static files of a free Worker.
LARGEST, MOST = 25 << 20, 20000
HEADERS = """/*
  Cache-Control: public, max-age=31536000, immutable
  X-Content-Type-Options: nosniff
  X-Robots-Tag: noindex
# The small download (small.py) keeps its names and changes with each release.
/get/*
  ! Cache-Control
  Cache-Control: no-cache
/get/:code/windows
  Content-Type: text/plain; charset=utf-8
/get/:code/unix
  Content-Type: text/plain; charset=utf-8
"""
WRANGLER = """{
  // Static files only, no code. "npx wrangler deploy" in this folder puts them online. Nothing lists the names,
  // and an address without a file is a plain 404.
  "name": "atw-files",
  "compatibility_date": "2026-12-01",
  "workers_dev": true,
  "preview_urls": false,
  "assets": { "directory": "./public", "html_handling": "none", "not_found_handling": "none" }
}
"""


def sha256(path):
    with open(path, "rb") as file:
        return hashlib.file_digest(file, "sha256").hexdigest()


def pack_of(packs, version):
    found = sorted((Path(packs) / version).glob("*.zip")) if packs else []
    if len(found) > 1:
        raise SystemExit(f"More than one pack for {version}: {packs}")
    return found[0] if found else None


def start_of(mods, version):
    """The names of the classes a start of this version needs, in their order (scripts/versions/classlists.py). The launcher prepares the first start with it."""
    path = Path(mods) / "starts" / f"{version}.txt.gz"
    return path if path.is_file() else None


def builds_of(mods, version):
    """Our own builds of speed mods that lie beside our mods: the mod's id to the file. Without one the version takes Modrinth's."""
    found = {}
    for name, (pattern, versions) in OWN_BUILDS.items():
        files = sorted(Path(mods).glob(pattern))
        if len(files) > 1:
            raise SystemExit("Several builds of one mod: " + ", ".join(f.name for f in files))
        if files and version in versions:
            found[name] = files[0]
    return found


def ours(mods, packs, versions):
    """Every file of ours these versions need."""
    files = [Path(mods) / SETUP, Path(mods) / LOOK] + [Path(mods) / f"ATW-{v}.jar" for v in versions] + sorted(p for p in MENU.rglob("*") if p.is_file())
    files += [pack for v in versions if (pack := pack_of(packs, v))]
    files += [start for v in versions if (start := start_of(mods, v))]
    files += sorted({build for v in versions for build in builds_of(mods, v).values()})
    for path in files:
        if not path.is_file():
            raise SystemExit(f"Build the ATW mods first: {path} is missing")
        if path.stat().st_size > LARGEST:
            raise SystemExit(f"Too large for the server, which takes {LARGEST >> 20} MB at most: {path}")
    return files


def put(files, folder):
    """Copies them there under their hashes. Returns how many were new."""
    for path in files:
        if path.stat().st_size > LARGEST:      # one such file, and Cloudflare refuses the whole upload
            raise SystemExit(f"Too large for the server, which takes {LARGEST >> 20} MB at most: {path}")
    folder.mkdir(parents=True, exist_ok=True)
    new = 0
    for path in files:
        target = folder / sha256(path)
        if target.exists() and target.stat().st_size == path.stat().st_size:
            continue
        part = folder.parent / (uuid.uuid4().hex + ".part")
        shutil.copyfile(path, part)
        os.replace(part, target)
        new += 1
    return new


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("folder", type=Path)
    parser.add_argument("--mods", type=Path, required=True)
    parser.add_argument("--packs", type=Path)
    parser.add_argument("versions", nargs="*")
    options = parser.parse_args()
    versions = options.versions or list(json.loads((HERE / "versions.json").read_text("utf-8")))
    public = options.folder / "public"
    new = put(ours(options.mods, options.packs, versions), public)
    (public / "_headers").write_text(HEADERS, "utf-8", newline="\n")
    if not (options.folder / "wrangler.jsonc").exists():
        (options.folder / "wrangler.jsonc").write_text(WRANGLER, "utf-8", newline="\n")
    there = [p for p in public.iterdir() if p.name != "_headers"]
    if len(there) > MOST:
        raise SystemExit(f"The server takes {MOST} files at most, and these are {len(there)}")
    print(f"{len(there)} files, {new} of them new, {sum(p.stat().st_size for p in there) / 1e6:.1f} MB in {public}")


if __name__ == "__main__":
    main()
