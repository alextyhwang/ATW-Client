"""What scripts/clean_package.py takes out of a package, from made-up files."""
import json
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import clean_package

LUNAR, GAME = "data/home/.lunarclient/settings/game/", clean_package.GAME + "/"
STAYS = [LUNAR + "Default/mods.json", LUNAR + "Default/general.json", LUNAR + "version", GAME + "optionsof.txt", GAME + "assets/indexes/1.8.json", GAME + "resourcepacks/ATW.zip", "atw-launch.exe",
         "data/home/.weave/mods/ATW.jar", "config/settings.json", "versions/catalog.json", "data/home/.lunarclient/profiles/lunar/1.8/profile.json"]
GOES = ["config/account.dat", "config/accounts/1/account.dat", "config/unlock.dat", "config/theme.json", "logs/launcher/main.log", "data/cache/import.json", "data/replaced/a/options.txt",
        "data/games/1.21.11/options.txt", "data/lunar/settings/game/Default/mods.json", LUNAR + "accounts.json", LUNAR + "statistics.json", LUNAR + "waypoints.json", LUNAR + "saved_skins.json",
        LUNAR + "Practice/mods.json", LUNAR + "Default/my profile.zip", "data/home/.lunarclient/settings/launcher.json", GAME + "servers.dat", GAME + "mods/autotip/player/config.at",
        GAME + "keystrokes/config", GAME + "saves/Home/level.dat", GAME + "screenshots/1.png", "data/home/AppData/Roaming/.minecraft/launcher_accounts.json"]


class CleanPackage(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.package = Path(folder.name)

    def put(self, name, data=b"{}"):
        path = self.package / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        return path

    def test_everything_personal_goes_and_the_rest_stays(self):
        for name in STAYS + GOES:
            self.put(name)
        manager = self.put(LUNAR + "profile_manager.json", json.dumps([{"name": "Practice", "active": True}]).encode())
        options = self.put(GAME + "options.txt", b"fov:0.5\r\nparticles:1\r\nkey_key.sprint:23\r\nkey_Freelook:34\r\nmouseSensitivity:0.12\r\nlastServer:play.example.org\r\nresourcePacks:[\"\xa7b.zip\"]\r\n")
        lunar = self.put(GAME + "optionsLC.txt", '{"fov":"0.5","particles":"1","key_key.hotbar.9":"33","key_key.sneak":"key.keyboard.x","lastServer":"play.example.org","x":"\u00a7"}'.encode("cp1252"))
        wheel = self.put(LUNAR + "Default/general.json", b'{"version":7,"disableHotbarScrolling":true,"fireHeight":"0.16"}')
        self.assertGreater(len(clean_package.check(self.package)), 15)
        clean_package.clean(self.package)
        self.assertEqual(clean_package.check(self.package), [])
        for name in STAYS:
            self.assertTrue((self.package / name).exists(), name)
        for name in GOES:
            self.assertFalse((self.package / name).exists(), name)
        self.assertEqual(json.loads(manager.read_text())[0]["name"], "Default")
        self.assertEqual(json.loads(wheel.read_text()), {"version": 7, "fireHeight": "0.16"})
        self.assertEqual(options.read_bytes(), b"fov:0.5\r\nparticles:0\r\nkey_key.sprint:29\r\nkey_Freelook:34\r\nmouseSensitivity:0.5\r\nlastServer:\r\nresourcePacks:[\"\xa7b.zip\"]\r\n")
        self.assertEqual(json.loads(lunar.read_text("utf-8")), {"fov": "0.5", "particles": "0", "key_key.hotbar.9": "10", "key_key.sneak": "key.keyboard.x", "lastServer": "", "x": "\u00a7"})

    def test_a_clean_package_does_not_change(self):
        for name in STAYS:
            self.put(name)
        self.put(LUNAR + "profile_manager.json", json.dumps(clean_package.PROFILES).encode())
        self.put(GAME + "options.txt", b"lastServer:\n")
        self.assertEqual(clean_package.check(self.package), [])
        before = {path: path.stat().st_mtime_ns for path in self.package.rglob("*") if path.is_file()}
        clean_package.clean(self.package)
        self.assertEqual(before, {path: path.stat().st_mtime_ns for path in self.package.rglob("*") if path.is_file()})


if __name__ == "__main__":
    unittest.main()
