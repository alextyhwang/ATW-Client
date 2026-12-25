"""How the Mac package is put together (scripts/create_mac_package.py), from made-up files. Runs anywhere: signing is left out."""
import io
import json
import os
from pathlib import Path
import sys
import tarfile
import tempfile
import unittest
from unittest import mock

from scripts.tests.test_linux_package import GAME, packed, put

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
import create_mac_package as maker


class MacPackage(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.root = Path(self.folder.name).resolve()
        base = self.base = self.root / "base"
        for name in ("runtime/weave/agent.jar", "runtime/java/bin/java", "branding/accents/blue.png", "agents (DON'T TOUCH)/NativesPrepare", "libs (DON'T TOUCH)/asm-9", "data/agents-custom/0/Fix.jar",
                     "data/home/.weave/mods/RawInput-1.jar", "data/home/.weave/mods/ATWOverlay-1.jar", "data/home/.lunarclient/offline/multiver/lunar.jar",
                     "data/home/.lunarclient/offline/multiver/client-natives-linux-x86-v1_8.zip", "data/home/.lunarclient/settings/game/accounts.json", "atw-launch", "lib/libQt6Core.so.6"):
            put(base / name)
        os.utime(base / "data/home/.lunarclient/offline/multiver/lunar.jar", (1700000000, 1700000000))
        put(base / "config/settings.json", json.dumps({"customJrePath": "runtime/java/bin/java", "customMinecraftDir": "data/home/AppData", "maxMemory": 9, "joinServerOnLaunch": True,
                                                       "agents": [{"path": "data/agents-custom/0/Fix.jar", "enabled": True}]}).encode())
        put(base / GAME / "options.txt", b'resourcePacks:["\xa7bPack.zip"]\n')
        for name in ("atw-launch", "atw-config"):
            put(self.root / f"programs/{name}.app/Contents/MacOS/{name}")
        put(self.root / "natives.zip", packed({"liblwjgl.dylib": b"n"}))
        for folder in (base, self.root / "programs"):
            put(folder / "branding/shaders/off-card.jpg", folder.name.encode())
            put(folder / "branding/scenes/1.8.9.jpg", folder.name.encode())
        put(self.root / "programs/branding/scenes/99.jpg")
        put(self.root / "programs/branding/mods/minimap.jpg")
        put(self.root / "programs/libatw-scroll.dylib")
        self.java()

    def java(self, system="Darwin"):
        with tarfile.open(self.root / "java.tar.gz", "w:gz") as out:
            for name, data, mode in (("Home/release", f'JAVA_VERSION="17.0.21.1"\nOS_NAME="{system}"\nOS_ARCH="aarch64"\n'.encode(), 0o644), ("Home/bin/java", b"j", 0o755), ("MacOS/libjli.dylib", b"s", 0o755)):
                entry = tarfile.TarInfo("zulu/Contents/" + name)
                entry.size, entry.mode = len(data), mode
                out.addfile(entry, io.BytesIO(data))

    def make(self, *more):
        r = self.root
        words = ["", str(r / "ATW"), "--base", str(self.base), "--programs", str(r / "programs"), "--java", str(r / "java.tar.gz"), "--natives", str(r / "natives.zip"), *more]
        with mock.patch.object(sys, "argv", words), mock.patch.object(sys, "platform", "darwin"), mock.patch.object(maker, "thin"), mock.patch.object(maker.relocate_mac_qt, "main"), \
                mock.patch.object(maker, "host") as host, mock.patch("builtins.print"):
            maker.main()
        host.assert_called_once_with(r / "ATW", r / "ATW/runtime/java")

    def test_metal_only_when_asked(self):
        """Our OpenGL on Metal for 1.8.9 (src/mac/atwgl) with its list of pipelines, without what its build leaves beside them and without the texts made from the game's shaders."""
        made = self.root / "metal"
        for name in ("atwgl.jar", "libatwgl.dylib", "looks", "shaders/1.metal", "gl.o", "stubs.cpp"):
            put(made / name)
        self.make("--metal", str(made))
        there = {path.relative_to(self.root / "ATW/runtime/metal189").as_posix() for path in (self.root / "ATW/runtime/metal189").rglob("*") if path.is_file()}
        self.assertEqual({"atwgl.jar", "libatwgl.dylib", "looks"}, there)

    def test_what_goes_along_and_what_stays(self):
        self.make()
        out = self.root / "ATW"
        files = {path.relative_to(out).as_posix() for path in out.rglob("*") if path.is_file()}
        for name in ("ATW Client.app/Contents/MacOS/atw-config", "atw-launch.app/Contents/MacOS/atw-launch", "runtime/java/bin/java", "runtime/java/release", "runtime/weave/agent.jar",
                     "data/home/.lunarclient/offline/multiver/client-natives-macos-aarch64-v1_8.zip", "branding/atw.icns", "branding/accents/blue.png", "branding/mods/minimap.jpg", "data/agents-custom/0/Fix.jar", "README.md", "runtime/libatw-scroll.dylib"):
            self.assertIn(name, files)
        self.assertFalse([name for name in files if "metal189" in name])
        self.assertFalse([name for name in files if "accounts.json" in name or "linux" in name or "libjli" in name or name.startswith(("lib/", "atw-launch/"))])
        self.assertEqual("programs", (out / "branding/shaders/off-card.jpg").read_text())     # the build's is the newer one
        self.assertEqual("base", (out / "branding/scenes/1.8.9.jpg").read_text())     # but the menu's picture is the one the base's film ends on
        self.assertTrue((out / "branding/scenes/99.jpg").exists())
        self.assertTrue(os.access(out / "runtime/java/bin/java", os.X_OK) or os.name == "nt")
        self.assertEqual(1700000000, int((out / "data/home/.lunarclient/offline/multiver/lunar.jar").stat().st_mtime))
        settings = json.loads((out / "config/settings.json").read_text("utf-8"))
        self.assertNotIn("maxMemory", settings)
        self.assertFalse(settings["joinServerOnLaunch"])
        self.assertIn("§bPack", (out / GAME / "options.txt").read_text("utf-8"))

    def test_mods_take_the_place_of_their_namesakes(self):
        put(self.root / "mods/RawInput-2.jar", b"new")
        self.make("--mods", str(self.root / "mods"))
        self.assertEqual({"RawInput-2.jar", "ATWOverlay-1.jar"}, {path.name for path in (self.root / "ATW/data/home/.weave/mods").iterdir()})

    def test_refuses_the_wrong_java(self):
        self.java("Linux")
        with self.assertRaises(SystemExit):
            self.make()


if __name__ == "__main__":
    unittest.main()
