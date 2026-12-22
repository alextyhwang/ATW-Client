"""Build the ATW mod for modern Minecraft.

build.py --cache DIR --out DIR --java JAVA.EXE [--test] VERSION...

One set of sources serves every version. Lines between //#if MC >= 12100 ... //#endif are kept or
dropped per version (1.21 is 12100, 26.4.1 is 260401). Tools and game files come from
tools/setup.py and tools/names.py. --java is any Java 21 or newer; it only runs the tools.
"""
import argparse, concurrent.futures as cf, io, json, re, shutil, subprocess, sys, tempfile, zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
MODS = HERE.parent / "weave-mods"
LEVELHEAD = MODS / "atw-levelhead/src/main/java"
REBRAND = MODS / "atw-rebrand/src/main/java/com/atw/rebrand/skin"
# Files of the 1.8.9 mods compiled as they are, apart from the names they import.
SHARED = [LEVELHEAD / "com/atw/levelhead" / n for n in (
    "config/LevelHeadConfig.java", "data/LevelheadProvider.java", "data/LevelTag.java", "data/HttpJsonClient.java", "data/BedwarsPlayerStats.java",
    "data/BedwarsFetchResult.java", "data/BedwarsStatFormatter.java", "data/HypixelBedwarsProvider.java")] + [REBRAND / "Theme.java", REBRAND / "PackLink.java"]
RENAMES = {
    "package com.atw.rebrand.skin;": "package com.atw.modern.menu;",
    "import com.atw.rebrand.ATWRebrand;": "",
    "ATWRebrand.log(": "com.atw.modern.Atw.log(",
    "net.minecraft.util.EnumChatFormatting": "com.atw.modern.game.EnumChatFormatting",
    'order("open");\n': 'order("open");\n        order.addProperty("version", MainMenu.version());\n',
}


def number(version):
    parts = [int(p) for p in version.split(".")] + [0]
    return parts[0] * 10000 + parts[1] * 100 + parts[2]


def preprocess(text, mc, name):
    out, stack = [], []
    for line in text.splitlines():
        command = re.match(r"\s*//#(if|elif|else|endif)\b(.*)", line)
        if not command:
            out.append(line if all(s[0] for s in stack) else "")
            continue
        kind, rule = command[1], command[2].strip()
        true = bool(rule) and bool(eval(rule.replace("&&", " and ").replace("||", " or "), {"__builtins__": {}}, {"MC": mc}))
        if kind == "if":
            stack.append([true, true])
        elif kind == "elif":
            stack[-1][0] = true and not stack[-1][1]
            stack[-1][1] |= true
        elif kind == "else":
            stack[-1][0] = not stack[-1][1]
        else:
            stack.pop()
        out.append("")
    if stack:
        raise SystemExit("Unclosed //#if in " + name)
    return "\n".join(out) + "\n"


def home_picture():
    picture = HERE.parent / "res/menu/home.jpg"
    if not picture.exists():
        return None
    from PIL import Image
    image = Image.open(picture).convert("RGB")
    image.thumbnail((1920, 1080))
    data = io.BytesIO()
    image.save(data, "PNG", optimize=True)
    return data.getvalue()


def build(version, options, picture):
    cache, mc, java = options.cache, number(version), str(options.java)
    root, plain = cache / version, number(version) >= 260100
    tools = {p.name.rsplit("-", 1)[0]: p for p in (cache / "tools").glob("*.jar") if not p.name.startswith(("intermediary", "ecj"))}
    libraries = [p for p in (root / "libraries.txt").read_text().splitlines()]
    game = root / ("client.jar" if plain else "named.jar")
    api = [str(p) for p in (cache / "tools").glob("*.jar") if p.name.startswith(("sponge-mixin", "fabric-loader"))]
    work = Path(tempfile.mkdtemp(prefix="atw-" + version + "-"))
    try:
        sources = [(p, p.relative_to(HERE / "src/main/java")) for p in (HERE / "src/main/java").rglob("*.java")]
        if options.test:
            sources += [(p, p.relative_to(HERE / "src/test/java")) for p in (HERE / "src/test/java").rglob("*.java")]
        for path, relative in sources + [(p, Path("shared") / p.name) for p in SHARED]:
            text = path.read_text("utf-8")
            if path in SHARED:
                for old, new in RENAMES.items():
                    text = text.replace(old, new)
            target = work / "src" / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(preprocess(text, mc, path.name), "utf-8")
        compiled = subprocess.run([java, "-jar", str(next((cache / "tools").glob("ecj-*.jar"))), "-17", "-proc:none", "-nowarn", "-g", "-encoding", "UTF-8", "-d", str(work / "classes"),
                                   "-cp", ";".join([str(game), *api, *libraries]), str(work / "src")], capture_output=True, text=True)
        if compiled.returncode:
            return version, False, compiled.stderr.replace(str(work), "")
        mixins = sorted(p.stem for p in (work / "src/com/atw/modern/mixin").glob("*.java") if not (plain and p.stem == "FovAccess"))
        named = work / "named.jar"
        with zipfile.ZipFile(named, "w", zipfile.ZIP_DEFLATED) as jar:
            for path in sorted((work / "classes").rglob("*.class")):
                if plain and path.stem == "FovAccess":
                    continue
                jar.write(path, path.relative_to(work / "classes").as_posix())
            jar.writestr("fabric.mod.json", json.dumps({
                "schemaVersion": 1, "id": "atw", "version": "0.1.0", "name": "ATW Client", "environment": "client",
                "mixins": ["atw.mixins.json"], "depends": {"minecraft": version}}, indent=1))
            jar.writestr("atw.mixins.json", json.dumps({
                "required": True, "package": "com.atw.modern.mixin", "compatibilityLevel": "JAVA_17", "client": mixins, "injectors": {"defaultRequire": 1}}, indent=1))
            if picture:
                jar.writestr("atw/home.png", picture, zipfile.ZIP_STORED)
        out = options.out / f"ATW-{version}.jar"
        if plain:
            shutil.copyfile(named, out)
        else:
            run = subprocess.run([java, "-cp", ";".join([str(cache / "classes"), *map(str, tools.values())]), "Remap", "mod", str(named), str(out), str(root), *libraries, *api],
                                 capture_output=True, text=True)
            if run.returncode:
                return version, False, run.stderr[-3000:]
        return version, True, f"{out.stat().st_size >> 10} KB"
    finally:
        shutil.rmtree(work, ignore_errors=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--java", type=Path, required=True)
    parser.add_argument("--test", action="store_true")
    parser.add_argument("versions", nargs="+")
    options = parser.parse_args()
    options.out.mkdir(parents=True, exist_ok=True)
    picture, bad = home_picture(), 0
    with cf.ThreadPoolExecutor(5) as pool:
        for version, good, words in pool.map(lambda v: build(v, options, picture), options.versions):
            print(("built " if good else "FAILED ") + version, words if good else "\n" + words[:6000], flush=True)
            bad += not good
    sys.exit(bool(bad))


if __name__ == "__main__":
    main()
