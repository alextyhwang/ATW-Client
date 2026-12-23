"""Builds the crash test mods for one Minecraft version. See README.md."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).parent
# Fabric's own names up to 1.21.11, Mojang's from 26.1.
OLD = {"GAME": "net.minecraft.class_310", "TICK": "method_1574", "PLAYER": "net.minecraft.class_746", "PLAYER_TICK": "method_5773"}
NEW = {"GAME": "net.minecraft.client.Minecraft", "TICK": "tick", "PLAYER": "net.minecraft.client.player.LocalPlayer", "PLAYER_TICK": "tick"}
# name: (package with the code, entry class, mixin class, what it depends on)
MODS = {
    "entry": ("entry", "Entry", None, {}),
    "start": ("start", None, "StartMixin", {}),
    "mixin": ("mixins", None, "TickMixin", {}),
    "misfit": ("misfit", None, "GoneMixin", {}),
    "library": (None, None, None, {"atw-crash-missing": "*"}),
    "version": (None, None, None, {"minecraft": "1.20.1"}),
    "java": ("newer", None, "StartMixin", {}),
    "world": ("world", None, "PlayerMixin", {}),
    "memory": ("memory", None, "FullMixin", {}),
    "stop": ("stop", "Stop", None, {}),
    "loop": ("loop", "Loop", None, {}),
}


def compile_java(sources, names, class_path, out):
    javac = Path(os.environ["JAVA_HOME"], "bin", "javac") if os.environ.get("JAVA_HOME") else shutil.which("javac")
    with tempfile.TemporaryDirectory() as made:
        files = []
        for source in sources.rglob("*.java"):
            text = source.read_text("utf-8")
            for key, value in names.items():
                text = text.replace(f"@{key}@", value)
            to = Path(made, source.relative_to(sources))
            to.parent.mkdir(parents=True, exist_ok=True)
            to.write_text(text, "utf-8")
            files.append(str(to))
        subprocess.run([str(javac), "--release", "16", "-proc:none", "-nowarn", "-cp", os.pathsep.join(map(str, class_path)), "-d", str(out), *files], check=True)


def jar(path, entries):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as made:
        for name, data in sorted(entries.items()):
            made.writestr(zipfile.ZipInfo(name, (2020, 1, 1, 0, 0, 0)), data)


def fabric(version, out, class_path):
    names = OLD if version.startswith("1.") else NEW
    with tempfile.TemporaryDirectory() as classes:
        compile_java(HERE / "src", names, class_path, classes)
        for name, (package, entry, mixin, depends) in MODS.items():
            entries = {}
            if package:
                for file in Path(classes, "atwcrash", "start" if name == "java" else package).glob("*.class"):
                    data = file.read_bytes()
                    if name == "java":      # the same mod in a package of its own; one class is for Java 26
                        data = data.replace(b"atwcrash/start", b"atwcrash/newer")
                        data = data if "Mixin" in file.name else data[:6] + (70).to_bytes(2, "big") + data[8:]
                    entries[f"atwcrash/{package}/{file.name}"] = data
            about = {"schemaVersion": 1, "id": f"atw-crash-{name}", "version": "1.0.0", "name": f"Crash Test {name.capitalize()}", "environment": "client", "depends": depends}
            if entry:
                about["entrypoints"] = {"client": [f"atwcrash.{package}.{entry}"]}
            if mixin:
                config = f"atw-crash-{name}.mixins.json"
                about["mixins"] = [config]
                entries[config] = json.dumps({"required": True, "package": f"atwcrash.{package}", "compatibilityLevel": "JAVA_16", "client": [mixin], "injectors": {"defaultRequire": 1}})
            entries["fabric.mod.json"] = json.dumps(about, indent=1)
            jar(out / f"crash-{name}.jar", entries)
    whole = (out / "crash-start.jar").read_bytes()
    (out / "crash-damaged.jar").write_bytes(whole[:len(whole) // 2])


def classic(out, class_path):
    with tempfile.TemporaryDirectory() as classes:
        compile_java(HERE / "classic", {}, class_path, classes)
        entries = {file.relative_to(classes).as_posix(): file.read_bytes() for file in Path(classes).rglob("*.class")}
    entries["weave.mod.json"] = json.dumps({"name": "Crash Test Classic", "modId": "atw-crash-classic", "namespace": "mcp-named", "compiledFor": "1.8.9",
                                             "entryPoints": ["atwcrash.classic.Classic"], "hooks": []})
    jar(out / "crash-classic.jar", entries)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", required=True)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--loader", type=Path, help="fabric-loader-*.jar")
    parser.add_argument("--mixin", type=Path, help="sponge-mixin-*.jar")
    parser.add_argument("--weave", type=Path, nargs=2, help="for 1.8.9: Weave-Loader-Agent-*.jar and api-v1_8-*.jar")
    given = parser.parse_args()
    needed = given.weave or [None] if given.version == "1.8.9" else [given.loader, given.mixin]
    if not all(path and path.is_file() for path in needed):
        parser.error("--weave is needed for 1.8.9, --loader and --mixin for every other version")
    given.out.mkdir(parents=True, exist_ok=True)
    classic(given.out, needed) if given.version == "1.8.9" else fabric(given.version, given.out, needed)
    print(*sorted(path.name for path in given.out.glob("crash-*.jar")))


if __name__ == "__main__":
    main()
