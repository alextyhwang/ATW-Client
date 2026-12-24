"""The order of 1.8.9's jars in the launcher has to be the one the shipped class cache was made in, or the first start makes everything again.

ATW_PACKAGE=PACKAGE python scripts/tests/test_class_path.py      without a package only the list itself is looked at
"""
import hashlib
import os
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def order():
    text = (ROOT / "src/util/utils.cpp").read_text("utf-8")
    return re.findall(r'"([^"]+[.]jar)"', re.search(r"QStringList order\{(.*?)\};", text, re.S).group(1))


def key(files):
    """As Lunar names the folder of its cache: Java's hashCode of the list of all SHA-1."""
    value = 0
    for letter in "[" + ", ".join(hashlib.sha1(file.read_bytes()).hexdigest() for file in files) + "]":
        value = (value * 31 + ord(letter)) & 0xFFFFFFFF
    return format(value, "x")


class ClassPath(unittest.TestCase):
    def test_list(self):
        names = order()
        self.assertEqual(len(names), 7)
        self.assertEqual(names[-1], "lunar.jar")
        self.assertEqual(len(set(names)), 7)

    @unittest.skipUnless(os.environ.get("ATW_PACKAGE"), "needs a package with a recorded start")
    def test_shipped_cache_fits(self):
        folder = Path(os.environ["ATW_PACKAGE"]) / "data/home/.lunarclient/offline/multiver"
        made = {path.parent.name for path in (folder / "cache").glob("*/*/bake.cache")}
        self.assertIn(key([folder / name for name in [*order(), "OptiFine_v1_8.jar"]]), made)


if __name__ == "__main__":
    unittest.main()
