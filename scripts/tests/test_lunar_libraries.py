import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import lunar_libraries

CONF = """legacy: { dependencies: ["old:one:1"], modules: [] }
v1_8: ${legacy} {
  dependencies: [ # what 1.8.9 loads
    "net.java.dev.jna:jna:4.4.0",
    "org.lwjgl:lwjgl:2.9.4:sources"
  ]
  modules: []
}
"""


class LunarLibraries(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.jar(self.root / "genesis.jar", "versions.conf", CONF)

    def jar(self, path, name="a", text="b"):
        path.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(path, "w") as jar:
            jar.writestr(name, text)

    def copy(self):
        return lunar_libraries.copy(self.root / "genesis.jar", self.root / "from", self.root / "to")

    def test_copies_exactly_what_lunar_names(self):
        for path in lunar_libraries.named(self.root / "genesis.jar") + ["old/one/1/one-1.jar"]:
            self.jar(self.root / "from" / path)
        self.assertEqual(self.copy(), 2)
        self.assertEqual(sorted(p.name for p in (self.root / "to").rglob("*.jar")), ["jna-4.4.0.jar", "lwjgl-2.9.4-sources.jar"])

    def test_stops_and_copies_nothing_when_one_is_missing_or_broken(self):
        jna, lwjgl = lunar_libraries.named(self.root / "genesis.jar")
        self.jar(self.root / "from" / jna)
        with self.assertRaisesRegex(SystemExit, "lwjgl"):
            self.copy()
        self.jar(self.root / "from" / lwjgl)
        (self.root / "from" / jna).write_bytes(b"half a file")
        with self.assertRaisesRegex(SystemExit, "jna-4.4.0"):
            self.copy()
        self.assertFalse((self.root / "to").exists())

    def test_stops_without_a_list(self):
        self.jar(self.root / "genesis.jar", "versions.conf", "v1_7: {}")
        with self.assertRaisesRegex(SystemExit, "not found"):
            self.copy()


if __name__ == "__main__":
    unittest.main()
