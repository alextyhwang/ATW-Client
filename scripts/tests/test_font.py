"""ATW Pixel: the file is what the grids give, and its letters keep the rules of scripts/fonts/README.md."""
import subprocess
import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/fonts"))
try:
    import fontTools
    import letters
except ImportError:
    letters = None


@unittest.skipIf(letters is None, "needs numpy and fonttools")
class FontTest(unittest.TestCase):
    def test_the_file_is_what_the_grids_give(self):
        made = subprocess.run([sys.executable, str(ROOT / "scripts/fonts/generate.py"), "--check"], capture_output=True, text=True)
        self.assertEqual(0, made.returncode, made.stderr)

    def test_every_sign_of_the_keyboard_is_there(self):
        self.assertEqual([], [chr(c) for c in range(33, 127) if chr(c) not in letters.LETTERS])

    def test_no_two_letters_look_the_same(self):
        seen = {}
        for name in map(chr, range(33, 127)):
            picture, above, wide = letters.draw(name)
            look = picture.tobytes(), picture.shape, above, wide
            self.assertNotIn(look, seen, name)
            seen[look] = name
        # What is most easily taken for another differs in three cells or more.
        for one, two in ("O0", "S5", "8B", "I1", "gy", "D0", "uv"):
            (a, _, _), (b, _, _) = letters.draw(one), letters.draw(two)
            self.assertTrue(a.shape != b.shape or (a != b).sum() > 2, one + two)

    def test_heights_and_widths(self):
        self.assertEqual(1, len({letters.draw(d)[2] for d in "0123456789"}))
        for name in map(chr, range(33, 127)):
            picture, above, _ = letters.draw(name)
            self.assertLessEqual(above, letters.CAP + (name in "$\u00a7"), name)
            self.assertLessEqual(len(picture) - above, letters.LOW, name)
        for name in "ABCDEFGHIKLMNOPRSTUVWXYZ0123456789bdfhkl":
            self.assertEqual(letters.CAP, letters.draw(name)[1], name)


if __name__ == "__main__":
    unittest.main()
