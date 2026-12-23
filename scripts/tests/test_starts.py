"""Which recorded starts go into a package (scripts/versions/starts.py), with made-up files."""
import os
from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).parents[1] / "versions"))
import starts


def put(path, text="x", age=0):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text)
    os.utime(path, (1_700_000_000 - age, 1_700_000_000 - age))


class Starts(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.tried, self.package = Path(temp.name, "tried"), Path(temp.name, "package")
        for package in (self.tried, self.package):
            for root in (starts.CLASSIC, starts.NEWER):
                for name in starts.CHANGED:
                    put(package / root / name, name)
        old, new = self.tried / starts.CLASSIC / "cache", self.tried / starts.NEWER / "cache"
        put(old / "a/old/bake.cache", age=9)
        put(old / "a/now/bake.cache")
        put(old / "a/now/mappings")
        put(old / "atw-store/old.zip", age=9)
        put(old / "atw-store/now.zip")
        for key, age in (("old", 9), ("now", 5)):
            for name in starts.RECORDED:
                put(new / "v1" / key / name, age=age)
        put(new / "v1/half/atw-plugins.txt")
        put(new / "atw-jvm/1.21.11/classes.jsa")
        put(new / "atw-starts/key.folder")

    def taken(self, root):
        return {p.relative_to(self.package / root / "cache").as_posix() for p in (self.package / root / "cache").rglob("*") if p.is_file()}

    def test_only_the_last_whole_ones(self):
        starts.take(self.tried, self.package)
        self.assertEqual(self.taken(starts.CLASSIC), {"a/now/bake.cache", "a/now/mappings", "atw-store/now.zip"})
        self.assertEqual(self.taken(starts.NEWER), {"v1/now/" + n for n in starts.RECORDED})

    def test_only_classic(self):
        starts.take(self.tried, self.package, True)
        self.assertEqual(self.taken(starts.NEWER), set())

    def test_other_jars(self):
        put(self.package / starts.CLASSIC / "lunar.jar", "another")
        with self.assertRaises(SystemExit):
            starts.take(self.tried, self.package)


if __name__ == "__main__":
    unittest.main()
