import os, sys, tempfile, unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import update_copy

GAME, MODS = update_copy.GAME, "data/home/.weave/mods"


def put(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    os.utime(path, (1700000000, 1700000000 + len(text)))


class UpdateCopy(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.new, self.copy = Path(self.temp.name, "new"), Path(self.temp.name, "copy")
        for name, new, old in (("atw-launch.exe", "new!", "old"), ("config/settings.json", "standard", "mine"), ("config/theme.json", "blue", None), (f"{MODS}/ATWOverlay-0.1.0.jar", "newer", "old"),
                               (f"{MODS}/ATWOld-0.0.9.jar", None, "old"), (f"{GAME}/options.txt", "standard", "my keys"), (f"{GAME}/saves/World/level.dat", None, "world"),
                               ("data/home/.lunarclient/settings/game/accounts.json", None, "secret"), ("config/account.dat", None, "secret"), ("versions/files.json", "list", None),
                               ("data/home/.lunarclient/offline/multiver/cache/now/a", "fast", None), ("data/home/.lunarclient/offline/multiver/cache/then/a", None, "stale"),
                               ("ATW Client.app/Contents/Resources/new.icns", "icon", None), ("ATW Client.app/Contents/Resources/old.icns", None, "icon"),
                               ("data/games/26.4.1/mods/Own.jar", None, "mine"), ("data/home/.weave/atw-overlay.json", None, "mine")):
            for root, text in ((self.new, new), (self.copy, old)):
                if text is not None:
                    put(root / name, text)

    def tearDown(self):
        for _, path in update_copy.files(self.temp.name):
            update_copy.free(path)
        self.temp.cleanup()

    def read(self, name):
        path = self.copy / name
        return path.read_text() if path.exists() else None

    def test_the_program_is_new_and_everything_of_the_player_stays(self):
        for name in ("ATWOverlay-0.1.0.jar", "ATWOld-0.0.9.jar"):
            os.chmod(self.copy / MODS / name, 0o444)
        update_copy.update(self.new, self.copy, Path(self.temp.name, "backup"))
        self.assertEqual(["new!", "newer", "list", "blue", "fast"], [self.read(name) for name in ("atw-launch.exe", f"{MODS}/ATWOverlay-0.1.0.jar", "versions/files.json", "config/theme.json", "data/home/.lunarclient/offline/multiver/cache/now/a")])
        self.assertEqual(["mine", "my keys", "world", "secret", "secret", "mine", "mine"], [self.read(name) for name in ("config/settings.json", f"{GAME}/options.txt", f"{GAME}/saves/World/level.dat",
                         "data/home/.lunarclient/settings/game/accounts.json", "config/account.dat", "data/games/26.4.1/mods/Own.jar", "data/home/.weave/atw-overlay.json")])
        self.assertEqual([None, None], [self.read(f"{MODS}/ATWOld-0.0.9.jar"), self.read("data/home/.lunarclient/offline/multiver/cache/then/a")])
        self.assertEqual(["icon", None], [self.read(f"ATW Client.app/Contents/Resources/{name}.icns") for name in ("new", "old")])
        self.assertEqual("old", Path(self.temp.name, "backup/atw-launch.exe").read_text())
        self.assertEqual(1700000004, int((self.copy / "atw-launch.exe").stat().st_mtime))
        self.assertEqual([], update_copy.plan(self.new, self.copy)[0])

    def test_it_refuses_other_folders(self):
        with self.assertRaises(SystemExit):
            update_copy.update(self.new, Path(self.temp.name))


if __name__ == "__main__":
    unittest.main()
