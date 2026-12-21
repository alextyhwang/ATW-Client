"""Exercise staging without downloading Mesa or touching an installation."""
import hashlib
import os
import subprocess
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import prepare


class PrepareTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "ATW test"
        self.java = self.root / "runtime/java/bin"
        self.java.mkdir(parents=True)
        self.mesa = Path(temp.name) / "mesa"
        self.mesa.mkdir()
        (self.root / "atw-launch.exe").write_bytes(b"old")
        (self.java / "ATW Client.exe").write_bytes(b"java")
        for name in prepare.DLLS:
            (self.mesa / name).write_bytes(name.encode())
        mock = patch.dict(prepare.DLLS, {name: hashlib.sha256(name.encode()).hexdigest()
                                         for name in prepare.DLLS})
        mock.start()
        self.addCleanup(mock.stop)

    def test_single_runtime_and_rebuild_without_network(self):
        prepare.install(self.root, self.mesa)
        with patch.object(prepare, "extract", side_effect=AssertionError("unexpected download")):
            prepare.install(self.root)
        self.assertEqual((self.root / "atw-launch.exe").read_bytes(), b"old")
        self.assertEqual((self.java / "ATW Client.exe").read_bytes(), b"java")
        self.assertFalse((self.root / "runtime/java-zink").exists())
        self.assertFalse((self.root / "atw-lunar-vulkan.exe").exists())
        for name in prepare.DLLS:
            self.assertEqual((self.java / name).read_bytes(), name.encode())

    def test_bad_second_driver_leaves_no_install(self):
        (self.mesa / "libgallium_wgl.dll").write_bytes(b"invalid")
        with self.assertRaises(ValueError):
            prepare.install(self.root, self.mesa)
        for name in prepare.DLLS:
            self.assertFalse((self.java / name).exists())

    def test_foreign_driver_is_never_overwritten(self):
        driver = self.java / "libgallium_wgl.dll"
        driver.write_bytes(b"existing")
        with self.assertRaises(ValueError):
            prepare.install(self.root, self.mesa)
        self.assertEqual(driver.read_bytes(), b"existing")
        self.assertFalse((self.java / "opengl32.dll").exists())

    def test_repair_incomplete_install(self):
        (self.java / "opengl32.dll").write_bytes(b"opengl32.dll")
        prepare.install(self.root, self.mesa)
        self.assertEqual((self.java / "libgallium_wgl.dll").read_bytes(), b"libgallium_wgl.dll")

    def test_refuse_unbranded_runtime(self):
        (self.java / "ATW Client.exe").unlink()
        with self.assertRaises(FileNotFoundError):
            prepare.install(self.root, self.mesa)

    def test_refuse_redirected_runtime(self):
        target = self.root / "elsewhere"
        self.java.rename(target)
        try:
            self.java.symlink_to(target, target_is_directory=True)
        except OSError:
            if os.name != "nt":
                raise
            # Directory junctions work without Windows developer mode.
            subprocess.run(["powershell", "-NoProfile", "-Command",
                            "New-Item -ItemType Junction -Path $env:LINK -Target $env:TARGET | Out-Null;"
                            "if (!$?) { exit 1 }"], check=True,
                           env=dict(os.environ, LINK=str(self.java), TARGET=str(target)))
        with self.assertRaises(ValueError):
            prepare.install(self.root, self.mesa)
        self.assertFalse((target / "opengl32.dll").exists())


class PinTest(unittest.TestCase):
    def test_portable_verifier_matches_installer(self):
        verifier = Path(__file__).resolve().parents[2] / "verify_portable_bundle.ps1"
        for name, digest in prepare.DLLS.items():
            self.assertIn(f"'runtime/java/bin/{name}' = '{digest}'", verifier.read_text())


if __name__ == "__main__":
    unittest.main()
