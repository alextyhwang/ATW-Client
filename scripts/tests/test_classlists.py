"""The list of 1.8.9's classes only grows, and says when something is missing."""
import contextlib
import gzip
import io
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "versions"))
import classlists  # noqa: E402


class ClassLists(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.mods, self.package = Path(folder.name, "mods"), Path(folder.name, "package")
        for made in (self.mods / "starts", self.package / classlists.CLASSIC, self.package / classlists.WEAVE):
            made.mkdir(parents=True)
        self.list = self.mods / "starts" / "1.8.9.txt.gz"
        self.menu = [f"game.Menu{i}" for i in range(6000)]
        self.list.write_bytes(gzip.compress("\n".join(self.menu).encode()))
        with zipfile.ZipFile(self.package / classlists.WEAVE / "Ours.jar", "w") as jar:
            jar.writestr("com/atw/New.class", b"")

    def session(self, names, stored):
        (self.package / classlists.CLASSIC / "a.txt").write_text("\n".join(names), "utf-8")
        with zipfile.ZipFile(self.package / classlists.CLASSIC / "a.zip", "w") as store:
            for name in stored:
                store.writestr(name, b"")

    def run_it(self, *arguments):
        with mock.patch.object(sys, "argv", ["classlists.py", *map(str, arguments)]), contextlib.redirect_stdout(io.StringIO()) as out:
            try:
                classlists.main()
                code = 0
            except SystemExit as end:
                code = end.code
        return code, out.getvalue()

    def test_a_server_adds_and_takes_nothing_away(self):
        self.session([f"game.Menu{i}" for i in range(5500)] + ["net.Channel"], ["net.Channel", "net.Later", "models/5-a", "com.atw.measure.Start"])
        self.run_it(self.mods, self.package)
        self.assertEqual(classlists.saved(self.list), self.menu + ["net.Channel", "net.Later"])

    def test_check_names_only_what_would_come_late(self):
        # game.Cached is in Lunar's own cache, com.atw.New is a mod's: both cost nothing.
        self.session([*self.menu, "game.Cached", "com.atw.New", "net.Channel"], ["net.Channel", "com.atw.New", "com.atw.measure.Start"])
        code, words = self.run_it("--check", self.mods, self.package)
        self.assertEqual((code, words.strip()), (1, "1 classes would come late: net.Channel"))
        self.run_it(self.mods, self.package)
        self.assertEqual(self.run_it("--check", self.mods, self.package)[0], 0)


if __name__ == "__main__":
    unittest.main()
