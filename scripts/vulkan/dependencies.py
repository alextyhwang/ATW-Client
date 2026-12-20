"""Build-only downloads for the private ATW Vulkan profile."""
import hashlib
import json
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.request import urlopen

REV = "6873050bd0b3012780a268b908d04bc42abbcc04"
MAVEN = "https://repo.maven.apache.org/maven2"
FABRIC = "https://maven.fabricmc.net"
LEGACY = "https://maven.legacyfabric.net"
LOCK = Path(__file__).with_name("dependencies.json")


def dependencies():
    urls = {"source.zip": f"https://codeload.github.com/hopccne/VulkanMod-LWJGL3-1.8.9/zip/{REV}"}

    def artifact(group, name, version, variant="", repo=MAVEN):
        file = f"{name}-{version}{variant}.jar"
        urls[file] = f"{repo}/{group.replace('.', '/')}/{name}/{version}/{file}"

    artifact("net.fabricmc", "tiny-remapper", "0.10.4", "-fat", FABRIC)
    artifact("net.legacyfabric", "intermediary", "1.8.9", "-v2", LEGACY)
    artifact("net.legacyfabric", "yarn", "1.8.9+build.388", "-v2", LEGACY)
    artifact("net.fabricmc", "fabric-loader", "0.16.14", repo=FABRIC)
    artifact("net.fabricmc", "sponge-mixin", "0.15.5+mixin.0.8.7", repo=FABRIC)
    for ext in ("", "-analysis", "-commons", "-tree", "-util"):
        artifact("org.ow2.asm", "asm" + ext, "9.8")
    for ext in ("", "-glfw", "-openal", "-opengl", "-vulkan", "-vma", "-shaderc"):
        artifact("org.lwjgl", "lwjgl" + ext, "3.3.3")
        for plat in ["windows", "macos-arm64"]:
            if ext != "-vulkan" or plat != "windows":
                artifact("org.lwjgl", "lwjgl" + ext, "3.3.3", "-natives-" + plat)
    artifact("org.joml", "joml", "1.10.5")
    artifact("org.javassist", "javassist", "3.29.2-GA")
    artifact("org.jetbrains", "annotations", "24.1.0")
    for name in ["kotlin-stdlib", "kotlin-compiler-embeddable", "kotlin-script-runtime", "kotlin-daemon-embeddable"]:
        artifact("org.jetbrains.kotlin", name, "1.9.24")
    artifact("org.jetbrains.kotlin", "kotlin-reflect", "1.6.10")
    artifact("org.jetbrains.intellij.deps", "trove4j", "1.0.20200330")
    for ext in ("api", "core"):
        artifact("org.apache.logging.log4j", "log4j-" + ext, "2.25.3")
    return urls


def fetch(cache):
    cache.mkdir(parents=True, exist_ok=True)
    pins = json.loads(LOCK.read_text(encoding="utf8"))
    urls = dependencies()
    if pins.keys() != urls.keys():
        raise ValueError("Vulkan dependency lock is out of date")

    def download(name):
        path = cache / name
        if path.is_file():
            data = path.read_bytes()
        else:
            with urlopen(urls[name], timeout=90) as response:
                data = response.read()
        if hashlib.sha256(data).hexdigest() != pins[name]:
            raise ValueError(f"Dependency check failed for {name}")
        if not path.is_file():
            path.write_bytes(data)

    with ThreadPoolExecutor(6) as pool:
        list(pool.map(download, urls))
