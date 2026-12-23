"""Pick the speed mods each Minecraft version starts with and write them to speedmods.json.

python scripts/versions/speedmods.py [--list speedmods.txt] [--cache DIR] [VERSION...]   without versions: all with a mod loader

Takes the choices from the list in order. For each it asks Modrinth for a Fabric file made for exactly that
Minecraft version, the newest release before betas and alphas, and reads what the mod itself says it needs and
breaks. The first file that fits the mods chosen before it is taken, with the libraries it requires in front of it.
Sodium often moves on before Iris does. Where the newest Sodium leaves Iris out, the newest one that Iris works with is
taken instead, if no other mod is lost that way.
Only names, addresses and hashes are kept: the launcher downloads the files on the first start of a version,
because their licenses are why they are not in the package. "id" is the mod's own Fabric id, by which the launcher
recognizes a copy the player added; "needs" are the mods in the list it cannot start without, "without" those it cannot
run beside. "system" is there when only one system gets the mod (package.py leaves it out for the others).
"""
import argparse
import concurrent.futures as cf
import hashlib
import io
import json
import re
import threading
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
API = "https://api.modrinth.com/v2/"
FILES = "https://cdn.modrinth.com/"
FABRIC_API = "P7dR8mSH"     # every version has it already
LOADER, EXTRAS = "0.20.1", "0.5.5"  # Fabric loader inside Lunar, December 2026, and the MixinExtras it brings
RANK = {"release": 0, "beta": 1, "alpha": 2}
TRIES = 8                   # files looked at per mod and version
LEADS = {"iris": "sodium"}  # a mod that is worth an older file of another one


# ---- Versions as Fabric compares them

def semver(text):
    match = re.fullmatch(r"v?(\d+(?:\.\d+)*)(?:-([^+]*))?(?:\+.*)?", text)
    if not match:
        return None
    numbers = [int(n) for n in match[1].split(".")]
    while numbers and numbers[-1] == 0:
        numbers.pop()
    before = None if match[2] is None else [(0, int(p), "") if p.isdigit() else (1, 0, p) for p in match[2].split(".") if p]
    return numbers, before is None, before or []


def fits(version, rule):
    """rule: one of Fabric's version rules, or a list of which one has to be true."""
    if isinstance(rule, list):
        return any(fits(version, each) for each in rule)
    have = semver(version)

    def one(term):
        sign, wanted = re.fullmatch(r"(>=|<=|>|<|=|~|\^)?(.*)", term).groups()
        if wanted in ("*", ""):
            return True
        parts = wanted.split("+")[0].split("-")[0].split(".")
        if any(p in ("x", "X", "*") for p in parts):
            fixed = [int(p) for p in parts[:next(i for i, p in enumerate(parts) if p in ("x", "X", "*"))]]
            return have is None or (have[0] + [0] * len(fixed))[:len(fixed)] == fixed
        want = semver(wanted)
        if have is None or want is None:
            return version == wanted if sign in (None, "=") else True     # not comparable, so not refused
        if sign in ("~", "^"):
            keep = 1 if sign == "^" else 2
            return have >= want and (have[0] + [0, 0])[:keep] == (want[0] + [0, 0])[:keep]
        return {">=": have >= want, "<=": have <= want, ">": have > want, "<": have < want}.get(sign, have == want)

    return all(one(term) for term in rule.split())


# ---- Modrinth

class Modrinth:
    def __init__(self, cache=None):
        self.cache, self.known, self.locks, self.guard = cache, {}, {}, threading.Lock()
        if cache:
            cache.mkdir(parents=True, exist_ok=True)

    def fetch(self, url):
        for attempt in range(3):
            try:
                return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"}), timeout=60).read()
            except urllib.error.HTTPError as error:
                if error.code == 404:
                    return None
                if attempt == 2:
                    raise
            except OSError:
                if attempt == 2:
                    raise

    def once(self, key, make):
        with self.guard:
            lock = self.locks.setdefault(key, threading.Lock())
        with lock:
            if key not in self.known:
                self.known[key] = make()
            return self.known[key]

    def ask(self, path):
        return self.once(path, lambda: json.loads(self.fetch(API + path) or b"null"))

    def project(self, name):
        return self.ask("project/" + urllib.parse.quote(name))

    def builds(self, project):
        return self.ask(f"project/{project}/version?loaders=%5B%22fabric%22%5D") or []

    def jar(self, file):
        """What a jar says about itself. Files are checked by Modrinth's hash and kept in the cache."""
        digest = file["hashes"]["sha512"]

        def read():
            kept = self.cache / digest[:40] if self.cache else None
            data = kept.read_bytes() if kept and kept.exists() else self.fetch(file["url"])
            if data is None or hashlib.sha512(data).hexdigest() != digest:
                raise SystemExit(f"{file['filename']} does not match Modrinth's hash")
            if kept and not kept.exists():
                part = kept.with_suffix(f".{threading.get_ident()}")
                part.write_bytes(data)
                part.replace(kept)
            return describe(data)
        return self.once(digest, read)


def describe(data):
    """The fabric.mod.json of a jar, with everything inside it under "inside": id to version."""
    with zipfile.ZipFile(io.BytesIO(data)) as files:
        if "fabric.mod.json" not in files.namelist():
            return None
        # Mods write line breaks into their descriptions, which strict JSON refuses.
        about = json.loads(files.read("fabric.mod.json").decode("utf-8-sig"), strict=False)
        inside = {name: about["version"] for name in [about["id"], *about.get("provides", [])]}
        for nested in about.get("jars", []):
            below = describe(files.read(nested["file"]))
            for name, version in (below["inside"] if below else {}).items():
                inside.setdefault(name, version)
    return {**{key: about.get(key) or {} for key in ("depends", "breaks")}, "id": about["id"], "version": about["version"], "inside": inside}


# ---- Choosing

def ordered(modrinth, project, version):
    """The files of a mod for a version: releases before betas before alphas, the newest first."""
    builds = sorted((b for b in modrinth.builds(project) if version in b["game_versions"]), key=lambda b: b["date_published"], reverse=True)
    return sorted(builds, key=lambda b: RANK[b["version_type"]])


class Choice:
    """The mods of one Minecraft version so far."""

    def __init__(self, version, pin, modrinth, fixed=None):
        self.version, self.modrinth, self.fixed = version, modrinth, fixed or {}    # fixed: project to the one file to take
        self.there = {"minecraft": version, "java": str(pin["java"]["major"]), "fabricloader": LOADER, "fabric-loader": LOADER, "mixinextras": EXTRAS,
                      "fabric": pin["fabricApi"][0], "fabric-api": pin["fabricApi"][0]}
        self.mods, self.abouts, self.projects = [], [], {}

    def trouble(self, about):
        """Why this mod cannot join the others, or nothing."""
        for name, rule in about["depends"].items():
            have = about["inside"].get(name) or self.there.get(name)
            if have is None and not name.startswith("fabric-"):
                return f"needs {name}"
            if have is not None and not fits(have, rule):
                return f"needs {name} {rule}, not {have}"
        for name, rule in about["breaks"].items():
            if name in self.there and fits(self.there[name], rule):
                return f"breaks {name} {self.there[name]}"
        for other in self.abouts:
            for name, rule in other["breaks"].items():
                if name in about["inside"] and fits(about["inside"][name], rule):
                    return f"{other['id']} breaks it"

    def add(self, name):
        """Nothing when the mod is in, otherwise why not."""
        project = self.modrinth.project(name)
        if project is None:
            return "unknown to Modrinth"
        if project["id"] in self.projects:
            return None
        fixed = self.fixed.get(project["id"])
        builds = [fixed] if fixed else ordered(self.modrinth, project["id"], self.version)
        why = "no file"
        for build in builds[:TRIES]:
            before = (dict(self.there), list(self.mods), list(self.abouts), dict(self.projects))
            problem = self.take(project, build)
            if not problem:
                return None
            self.there, self.mods, self.abouts, self.projects = before
            why = problem if why == "no file" else why
        return why

    def take(self, project, build):
        file = next((f for f in build["files"] if f["primary"]), build["files"][0])
        if not file["url"].startswith(FILES) or not re.fullmatch(r"[^\\/:*?\"<>|]+\.jar", file["filename"]):
            return "unexpected file " + file["filename"]
        about = self.modrinth.jar(file)
        if about is None:
            return "not a Fabric mod"
        if about["id"] in self.there:
            return about["id"] + " is already inside another mod"
        for need in build["dependencies"]:
            other = need["project_id"] or (self.modrinth.ask("version/" + need["version_id"]) or {}).get("project_id") if need["version_id"] or need["project_id"] else None
            if need["dependency_type"] == "incompatible" and other in self.projects:
                return "does not work with " + self.projects[other]
            if need["dependency_type"] == "required" and other and other != FABRIC_API:
                problem = self.add(other)
                if problem and "already inside" not in problem:
                    return f"its library {self.modrinth.project(other)['slug']}: {problem}"
        problem = self.trouble(about)
        if problem:
            return problem
        ids = {mod["id"] for mod in self.mods}
        needs = [name for name in about["depends"] if name in ids and name not in list(about["inside"])]
        self.mods.append({"id": about["id"], "name": project["title"], "file": file["filename"], "url": file["url"], "sha512": file["hashes"]["sha512"],
                          "size": file["size"], **({"needs": needs} if needs else {})})
        self.abouts.append(about)
        self.projects[project["id"]] = project["slug"]
        for name, version in about["inside"].items():
            self.there.setdefault(name, version)
        return None


def choices(text):
    """Lines of names, the versions each line is left out on, and what else is written about it: system and without."""
    for line in text.splitlines():
        words = line.split("#")[0].split()
        if words:
            system, without = [w[1:] for w in words if w[0] == "@"], [w[1:] for w in words if w[0] == "~"]
            yield [w for w in words if w[0] not in "!@~"], {w[1:] for w in words if w[0] == "!"}, {**({"system": system[0]} if system else {}), **({"without": without} if without else {})}


def pick(version, pin, wanted, modrinth):
    """The mods of one version, and a line for each one left out."""
    choice, left = choose(version, pin, wanted, modrinth)
    have = {mod["id"] for mod in choice.mods}
    for name, other in LEADS.items():
        if name in choice.projects.values() or other not in choice.projects.values() or not any(name in names and version not in without for names, without, _ in wanted):
            continue
        project = modrinth.project(other)["id"]
        for build in ordered(modrinth, project, version)[:2 * TRIES]:
            again, out = choose(version, pin, wanted, modrinth, {project: build})
            if name in again.projects.values() and have <= {mod["id"] for mod in again.mods}:
                return again.mods, out + [f"the newest {other}: {name} does not work with it"]
    return choice.mods, left


def choose(version, pin, wanted, modrinth, fixed=None):
    choice, left = Choice(version, pin, modrinth, fixed), []
    for names, without, more in wanted:
        if version in without:
            left.append(f"{names[0]}: left out by the list")
            continue
        reasons = []
        for name in names:
            before = len(choice.mods)
            why = choice.add(name)
            if not why:
                for mod in choice.mods[before:]:
                    mod.update(more)
                break
            reasons.append(f"{name}: {why}")
        else:
            left += reasons
    return choice, left


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--list", type=Path, default=HERE / "speedmods.txt")
    parser.add_argument("--cache", type=Path)
    parser.add_argument("versions", nargs="*")
    options = parser.parse_args()
    pins = {v: p for v, p in json.loads((HERE / "versions.json").read_text("utf-8")).items() if p["module"] == "fabric"}
    wanted, modrinth, out = list(choices(options.list.read_text("utf-8"))), Modrinth(options.cache), HERE / "speedmods.json"
    known = json.loads(out.read_text("utf-8")) if out.exists() and options.versions else {}
    versions = options.versions or list(pins)
    with cf.ThreadPoolExecutor(16) as pool:
        for version, (mods, left) in zip(versions, pool.map(lambda v: pick(v, pins[v], wanted, modrinth), versions)):
            known[version] = mods
            print(f"{version}: {len(mods)} mods, {sum(m['size'] for m in mods) / 1048576:.1f} MB: " + ", ".join(m["id"] for m in mods))
            for line in left:
                print("    without " + line)
    known = {v: known[v] for v in sorted(known, key=lambda v: [int(p) for p in v.split(".")], reverse=True)}
    out.write_text(json.dumps(known, indent=1, ensure_ascii=False) + "\n", "utf-8", newline="\n")


if __name__ == "__main__":
    main()
