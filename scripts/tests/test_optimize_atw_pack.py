"""Regression checks for legacy 1.8.9 folder packs, without private assets."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

from scripts.optimize_atw_pack import build_pack


class AtwPackTests(unittest.TestCase):
    def setUp(self):
        scratch = TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.source = Path(scratch.name) / "§bATW's Pack [16x]"
        self.output = Path(scratch.name) / "out.zip"
        self.nested = self.source / (self.source.name + ".zip")
        self.files = {
            "pack.mcmeta": b'{"pack":{"pack_format":1}}',
            "assets/minecraft/textures/blocks/one.png": b"same pixels",
            "assets/minecraft/textures/blocks/two.png": b"same pixels",
            "assets/minecraft/textures/blocks/two.png.mcmeta": b'{"animation":{}}',
        }
        for name, data in self.files.items():
            path = self.source / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)

    def test_exact_backup_removed_and_both_java_paths_preserved(self):
        with ZipFile(self.nested, "w") as backup:
            for name, data in self.files.items():
                backup.writestr(name, data)
        build_pack(self.source, self.output, optimize=False)
        with ZipFile(self.output) as archive:
            self.assertEqual({name: archive.read(name) for name in archive.namelist()}, self.files)
        self.assertTrue(self.nested.exists())

    def test_same_names_with_different_contents_are_kept(self):
        with ZipFile(self.nested, "w") as backup:
            for name, data in self.files.items():
                backup.writestr(name, b"old" if name.endswith(".png.mcmeta") else data)
        build_pack(self.source, self.output, optimize=False)
        with ZipFile(self.output) as archive:
            self.assertEqual(archive.read(self.nested.name), self.nested.read_bytes())
