"""Check an unlaunched ATW Vulkan build before making a private archive."""
import argparse
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile

from dependencies import LOCK, dependencies


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify(root):
    game = root / "vulkan"
    target = (game / "target").read_text()
    require(target in ("windows", "macos-arm64"), "Bad platform")
    windows = target == "windows"
    allowed = {"assets", "lib", "mods", "resourcepacks", "launch.args", "minecraft-1.8.9.jar",
               "LICENSE-HOP.txt", "options.txt", "target"}
    require({p.name for p in game.iterdir()} == allowed, "Expected a fresh Vulkan profile")
    require(not any((root / p).exists() for p in ("config", "logs", "data")), "Runtime state present")
    require(all(p.name.lower() not in {"account.dat", "accounts.json", "launcher_accounts.json",
                                        "launcher_lc_msa.json", "usercache.json", "servers.dat"}
                for p in root.rglob("*")), "Private profile detected")
    require("Original author: Héctor Octavio Piccone Pacheco" in
            (root / "NOTICE.txt").read_text(encoding="utf8"), "Missing attribution")
    pins = json.loads(LOCK.read_text())
    require(pins.keys() == dependencies().keys(), "Dependency lock changed")
    libs = game / "lib"
    native = {n for n in pins if n.endswith(f"-natives-{target}.jar")}
    require({p.name for p in libs.glob("*-natives-*.jar")} == native, "Wrong native libraries")
    for jar in libs.glob("*.jar"):
        if jar.name in pins:
            require(hashlib.sha256(jar.read_bytes()).hexdigest() == pins[jar.name], "Damaged runtime jar")
    args = (game / "launch.args").read_text()
    require("autoworld" not in args and "profiler" not in args and "atw.session" not in args,
            "Developer flags in normal launcher")
    require("--accessToken\n0\n" in args, "Unsafe launch arguments")
    if windows:
        require("minecraft-1.8.9.jar;lib/*" in args and 'device=NVIDIA GeForce RTX 4070"' in args,
                "Missing Windows GPU selection")
        for file in ("atw-launch.exe", "runtime/java/bin/java.exe", "Start ATW Vulkan.cmd"):
            require((root / file).is_file(), f"Missing {file}")
    else:
        require("minecraft-1.8.9.jar:lib/*" in args and "-XstartOnFirstThread" in args
                and "atw.vulkan.device" not in args, "Wrong Mac launch arguments")
        require((root / "Start ATW Vulkan.command").is_file(), "Missing Mac launcher")
        with ZipFile(next(libs.glob("lwjgl-vulkan-*-natives-macos-arm64.jar"))) as jar:
            require(any(n.endswith("/libMoltenVK.dylib") for n in jar.namelist()), "Missing MoltenVK")
    with ZipFile(game / "mods/atw-vulkan.jar") as jar:
        require(jar.read("LICENSE-HOP") == (game / "LICENSE-HOP.txt").read_bytes(), "License mismatch")
        client = json.loads(jar.read("vulkanmod.mixins.json"))["client"]
        for name in ("EdgeMixin", "MissDelayMixin", "SessionMixin"):
            require("feature." + name in client, f"Missing {name}")
        require("net/vulkanmod/TerrainMap.class" in jar.namelist(), "Missing minimap")
    require([p.name for p in (game / "resourcepacks").iterdir()] == ["ATW.zip"], "Unexpected packs")
    with ZipFile(game / "resourcepacks/ATW.zip") as pack:
        require(pack.testzip() is None and "pack.mcmeta" in pack.namelist(), "Broken resource pack")
    print(f"PASS {target}: clean staging, native libraries, launch settings, ATW pack and hooks")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("roots", type=Path, nargs="+")
    for package in parser.parse_args().roots:
        verify(package)
