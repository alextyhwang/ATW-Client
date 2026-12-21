"""Exercise staging without downloading Mesa or touching an installation."""
import hashlib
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
        self.zink = self.root / "runtime/java-zink"
        self.launcher = Path(temp.name) / "new.exe"
        self.mesa = Path(temp.name) / "mesa"
        self.mesa.mkdir()
        (self.root / "atw-launch.exe").write_bytes(b"old")
        self.launcher.write_bytes(b"new")
        (self.java / "ATW Client.exe").write_bytes(b"java")
        for name in prepare.DLLS:
            (self.mesa / name).write_bytes(name.encode())
        mock = patch.dict(prepare.DLLS, {name: hashlib.sha256(name.encode()).hexdigest()
                                         for name in prepare.DLLS})
        mock.start()
        self.addCleanup(mock.stop)

    def install(self):
        prepare.install(self.root, self.launcher, self.mesa)

    def test_isolated_and_refuses_overwrite(self):
        self.install()
        self.assertEqual((self.root / "atw-launch.exe").read_bytes(), b"old")
        self.assertEqual((self.root / "atw-lunar-vulkan.exe").read_bytes(), b"new")
        self.assertIn("--lunar-vulkan", (self.root / "Start ATW Lunar Vulkan.cmd").read_text())
        for name in prepare.DLLS:
            self.assertFalse((self.java / name).exists())
            self.assertEqual((self.zink / "bin" / name).read_bytes(), name.encode())
        with self.assertRaises(FileExistsError):
            self.install()

    def test_bad_driver_leaves_no_install(self):
        (self.mesa / "libgallium_wgl.dll").write_bytes(b"invalid")
        with self.assertRaises(ValueError):
            self.install()
        self.assertFalse(self.zink.exists())
        self.assertFalse((self.root / "atw-lunar-vulkan.exe").exists())
        self.assertEqual((self.java / "ATW Client.exe").read_bytes(), b"java")

    def test_existing_java_driver_is_preserved(self):
        driver = self.java / "opengl32.dll"
        driver.write_bytes(b"existing")
        with self.assertRaises(FileExistsError):
            self.install()
        self.assertEqual(driver.read_bytes(), b"existing")

    def test_copy_fallback(self):
        with patch("os.link", side_effect=OSError("No hard links")):
            self.install()
        self.assertEqual((self.zink / "bin/ATW Client.exe").read_bytes(), b"java")


if __name__ == "__main__":
    unittest.main()
