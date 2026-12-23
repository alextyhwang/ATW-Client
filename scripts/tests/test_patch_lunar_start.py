"""The class cache switch of 1.8.9, on a made-up jar."""
import contextlib
import io
from pathlib import Path
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import patch_lunar_start as start

HEAD = b"\xca\xfe\xba\xbe\x00\x00\x00\x3d\x00\x03"


class PatchLunarStart(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder = Path(temp.name)

    def jar(self, type_):
        with zipfile.ZipFile(self.folder / start.JAR, "w", zipfile.ZIP_DEFLATED) as out:
            out.writestr("a/Other.class", HEAD)
            out.writestr(start.PLACE, type_)

    def run_it(self):
        with contextlib.redirect_stdout(io.StringIO()):
            return start.patch(self.folder)

    def test_only_the_name_changes_and_only_once(self):
        self.jar(HEAD + start.word(start.THEIRS) + b"\x07\x00\x01")
        self.assertTrue(self.run_it())
        with zipfile.ZipFile(self.folder / start.JAR) as jar:
            self.assertEqual(["a/Other.class", start.PLACE], jar.namelist())
            self.assertEqual(HEAD + start.word(start.OURS) + b"\x07\x00\x01", jar.read(start.PLACE))
        before = (self.folder / start.JAR).read_bytes()
        self.assertFalse(self.run_it())
        self.assertEqual(before, (self.folder / start.JAR).read_bytes())

    def test_a_changed_lunar_stops_it_and_leaves_the_jar(self):
        self.jar(HEAD + start.word(b"ichor.somethingElse"))
        before = (self.folder / start.JAR).read_bytes()
        with self.assertRaises(SystemExit) as stopped:
            self.run_it()
        self.assertIn("ichor.prebakeClasses", str(stopped.exception))
        self.assertEqual(before, (self.folder / start.JAR).read_bytes())
        self.assertEqual([start.JAR], [p.name for p in self.folder.iterdir()])


if __name__ == "__main__":
    unittest.main()
