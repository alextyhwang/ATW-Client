"""How the Linux package is put together (scripts/create_linux_package.py), from made-up files."""
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
import create_linux_package as maker


GAME = "data/home/AppData/Roaming/.minecraft/lunarclient"


def put(path, data=b"x"):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return path


def packed(files):
    data = io.BytesIO()
    with zipfile.ZipFile(data, "w") as out:
        for name, content in files.items():
            out.writestr(name, content)
    return data.getvalue()


class LinuxPackage(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.root = Path(self.folder.name)
        base = self.base = self.root / "base"
        home = base / "data/home"
        for name in ("runtime/weave/agent.jar", "branding/accents/blue.png", "agents (DON'T TOUCH)/NativesPrepare", "libs (DON'T TOUCH)/asm-9", "minecraft.ico", "data/agents-custom/0/Fix.jar",
                     "data/home/.weave/mods/RawInput-1.jar", "data/home/.weave/mods/ATWOverlay-1.jar", "data/home/.weave/.cache/mappings/mcp_1.8.9/mappings.tiny",
                     "data/home/.lunarclient/offline/multiver/lunar.jar", "data/home/.lunarclient/offline/multiver/client-natives-win-x86-v1_8.zip",
                     "data/home/.lunarclient/offline/multiver/atw-gc-diag.log.0", "data/home/.lunarclient/offline/multiver/cache/x/bake.cache",
                     "data/home/.lunarclient/settings/game/accounts.json", "atw-launch.exe", "Qt6Core.dll"):
            put(base / name)
        os.utime(home / ".lunarclient/offline/multiver/lunar.jar", (1700000000, 1700000000))
        put(home / "AppData/Roaming/.minecraft/libraries/net/java/dev/jna/jna/4.4.0/jna-4.4.0.jar", packed({"com/sun/jna/linux-x86-64/libjnidispatch.so": b"jna"}))
        put(base / "config/settings.json", b"\xef\xbb\xbf" + json.dumps({"customJrePath": "runtime\\java\\bin\\java.exe", "customMinecraftDir": "data\\home\\AppData", "maxMemory": 9, "closeOnLaunch": False, "joinServerOnLaunch": True,
                                                                          "agents": [{"path": "data\\agents-custom\\0\\Fix.jar", "enabled": True}]}).encode())
        for name in ("atw-launch", "atw-config"):
            put(self.root / "programs" / name, b"\x7fELF")
        for name in maker.QT:
            put(self.root / f"qt/lib/libQt6{name}.so.6")
        for name in maker.ICU:
            put(self.root / "qt/lib" / name)
        for name in maker.PLUGINS:
            put(self.root / "qt/plugins" / name)
        for name in maker.SMALL + maker.TOOLS:
            put(self.root / "libraries" / name, b"$ORIGIN")
        put(base / GAME / "options.txt", b'resourcePacks:["\xa7bPack.zip"]\n')
        put(self.root / "natives.zip", packed({"liblwjgl64.so": b"n"}))
        for folder in (base, self.root / "programs"):
            put(folder / "branding/shaders/off-card.jpg", folder.name.encode())
            put(folder / "branding/scenes/1.8.9.jpg", folder.name.encode())
        put(self.root / "programs/branding/mods/minimap.jpg")
        self.java()

    def java(self, system="Linux"):
        with tarfile.open(self.root / "java.tar.gz", "w:gz") as out:
            for name, data in (("zulu/release", f'JAVA_VERSION="17.0.21.1"\nOS_NAME="{system}"\nOS_ARCH="x86_64"\n'.encode()), ("zulu/bin/java", b"j"), ("zulu/lib/jspawnhelper", b"s")):
                entry = tarfile.TarInfo(name)
                entry.size = len(data)
                out.addfile(entry, io.BytesIO(data))

    def make(self, *more):
        r = self.root
        return subprocess.run([sys.executable, "-B", str(ROOT / "scripts/create_linux_package.py"), str(r / "ATW"), "--base", str(self.base), "--programs", str(r / "programs"), "--qt", str(r / "qt"),
                               "--libraries", str(r / "libraries"), "--java", str(r / "java.tar.gz"), "--natives", str(r / "natives.zip"), *more], capture_output=True, text=True)

    def test_what_goes_along_and_what_stays(self):
        done = self.make("--archive")
        self.assertEqual(0, done.returncode, done.stderr)
        out = self.root / "ATW"
        files = {path.relative_to(out).as_posix() for path in out.rglob("*") if path.is_file()}
        self.assertLessEqual({"Start ATW.sh", "atw-launch", "tools/xrandr", "lib/jna/libjnidispatch.so", "lib/libxcb-cursor.so.0", "qt.conf", "README.md", "runtime/java/bin/java", "branding/atw.png",
                              "data/home/.weave/.cache/mappings/mcp_1.8.9/mappings.tiny", "data/home/.lunarclient/offline/multiver/client-natives-linux-x86-v1_8.zip", "data/agents-custom/0/Fix.jar"}, files)
        self.assertEqual([], [name for name in files if name.endswith((".exe", ".dll", "accounts.json")) or "win-x86" in name or ".log" in name or "/cache/" in name])
        self.assertTrue({"branding/mods/minimap.jpg", "branding/accents/blue.png"} <= files)
        self.assertEqual("programs", (out / "branding/shaders/off-card.jpg").read_text())     # the build's is the newer one
        self.assertEqual("base", (out / "branding/scenes/1.8.9.jpg").read_text())     # but the menu's picture is the one the base's film ends on
        dates = [round(os.stat(root / "data/home/.lunarclient/offline/multiver/lunar.jar").st_mtime) for root in (self.base, out)]
        self.assertEqual([1700000000] * 2, dates)
        self.assertEqual('resourcePacks:["\u00a7bPack.zip"]\n', (out / GAME / "options.txt").read_text("utf-8"))
        settings = json.loads((out / "config/settings.json").read_text("utf-8"))
        self.assertEqual(("runtime/java/bin/java", "data/home/AppData", False, "data/agents-custom/0/Fix.jar"),
                         (settings["customJrePath"], settings["customMinecraftDir"], settings["joinServerOnLaunch"], settings["agents"][0]["path"]))
        self.assertFalse({"maxMemory", "closeOnLaunch"} & set(settings))
        with tarfile.open(self.root / "ATW.tar.gz") as packed_:
            modes = {member.name: member.mode for member in packed_.getmembers()}
            self.assertEqual({0}, {member.uid for member in packed_.getmembers()})
        self.assertNotIn(b"\r", (out / "Start ATW.sh").read_bytes())
        self.assertEqual([0o755] * 6 + [0o644] * 2, [modes["ATW/" + name] for name in ("Start ATW.sh", "atw-launch", "atw-config", "tools/xrandr", "runtime/java/bin/java", "runtime/java/lib/jspawnhelper", "README.md", "runtime/java/release")])

    def test_a_newer_mod_takes_the_place_of_the_same_one(self):
        put(self.root / "mods/RawInput-2.jar", b"new")
        self.assertEqual(0, self.make("--mods", str(self.root / "mods")).returncode)
        self.assertEqual(["ATWOverlay-1.jar", "RawInput-2.jar"], sorted(p.name for p in (self.root / "ATW/data/home/.weave/mods").iterdir()))

    def test_it_stops_for_the_wrong_java_and_for_libraries_that_look_elsewhere(self):
        self.java("Darwin")
        self.assertIn("Not a Java 17 for Linux", self.make().stderr)
        self.java()
        put(self.root / "libraries" / maker.SMALL[0], b"plain")
        put(self.root / "ATW2/x")
        (self.root / "ATW").rename(self.root / "first")
        self.assertIn("patchelf", self.make().stderr)


if __name__ == "__main__":
    unittest.main()
