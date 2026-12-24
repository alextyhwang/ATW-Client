"""What is done to Lunar's files after a download (modern/start: Setup, Brand, PackedJar), on made-up files.

Needs Pillow, a JDK 17 or newer (javac on PATH or JAVA_HOME) and ASM: a folder with asm-*.jar and asm-tree-*.jar in ASM_JARS.
The branding has to give what scripts/patch_lunar_branding.py gives, which does the same for 1.8.9.
"""
import io
import json
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile

from PIL import Image

ROOT = Path(__file__).parents[2]
sys.path[:0] = [str(ROOT / "scripts"), str(ROOT / "modern")]
import build
import patch_lunar_branding as branding


def tool(name):
    home = os.environ.get("JAVA_HOME")
    return str(Path(home, "bin", name)) if home else shutil.which(name)


def compiled(*strings, tail=b"code"):
    """A class file with these texts, and one constant that takes two places."""
    pool = b"\x05" + b"\0" * 8 + b"".join(b"\x01" + struct.pack(">H", len(s)) + s for s in strings)
    return b"\xca\xfe\xba\xbe\0\0\0\x41" + struct.pack(">H", len(strings) + 3) + pool + tail


def picture(size):
    out = io.BytesIO()
    Image.new("RGBA", size, "red").save(out, "PNG")
    return out.getvalue()


@unittest.skipUnless(tool("javac") and os.environ.get("ASM_JARS"), "needs a JDK and ASM_JARS")
class Setup(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.temp.cleanup)
        cls.classes = Path(cls.temp.name, "classes")
        asm = [str(p) for p in Path(os.environ["ASM_JARS"]).glob("asm-*.jar")]
        subprocess.run([tool("javac"), "-nowarn", "-encoding", "UTF-8", "-d", str(cls.classes), "-cp", os.pathsep.join(asm), *map(str, (ROOT / "modern/start").rglob("*.java"))],
                       check=True, capture_output=True)
        for name, data in build.brand():
            path = cls.classes / "brand" / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
        cls.path = os.pathsep.join([str(cls.classes), *asm])

    def setUp(self):
        self.work = Path(tempfile.mkdtemp(dir=self.temp.name))

    def run_jobs(self, *jobs):
        (self.work / "jobs.txt").write_text("\n".join("\t".join(map(str, job)) for job in jobs) + "\n", "utf-8")
        return subprocess.run([tool("java"), "-cp", self.path, "com.atw.start.Setup", "jobs.txt"], cwd=self.work, capture_output=True, text=True)

    def jar(self, name, files):
        with zipfile.ZipFile(self.work / name, "w", zipfile.ZIP_DEFLATED) as jar:
            for inner, data in files.items():
                jar.writestr(inner, data, zipfile.ZIP_STORED if inner.startswith("stored") else None)

    def test_branding_gives_what_the_script_for_1_8_9_gives(self):
        texts = {"a": "Lunar Client and LUNAR, Lunars, lunar.Lunar", "b": ["Lunar", {"c": "\u00e9 \u2603 \"\\\n\t\u0001 Lunar"}, [], {}, 1.50, -3, True, None], "Lunar": "key stays"}
        menu = "com/moonsworth/lunar/client/HIRRCHIIOIHCIOHCHHOHHHHHOCRIRI/Head.class"
        files = {"lang/lunar/en.json": json.dumps(texts), "lang/lunar/de.json": '{"a":"nichts"}', "lang/other/en.json": json.dumps(texts),
                 "com/moonsworth/lunar/A.class": compiled(b"Lunar Client", b"See Lunar now", b"com/moonsworth/lunar/Lunar", b"https://Lunar/x y", b"Lunar", b"\xc0\x80 LUNAR", b"[LC Turbo Entities] Render Types: \x01", b"[LC Error] {}", b"LUNAR-SHADER-DEFINITION-MARKER\n\nvoid main() { }"),
                 "com/moonsworth/lunar/B.class": compiled(b"nothing", b"LunarThing here"), "org/other/C.class": compiled(b"Lunar Client"),
                 menu: compiled(b"LUNAR", b"CLIENT"), menu.replace("Head", "Tail"): compiled(b"LUNAR", b"OTHER"),
                 "assets/lunar/logo/logo-128x117.png": picture((128, 117)), "assets/lunar/animatedlogo/64/hat.png": picture((64, 59)), "assets/lunar/logo/logo.svg": "<svg/>",
                 "assets/lunar/icons/assets/logo-22x22.png": picture((22, 22)), "assets/lunar/animatedlogo/128/logo_128_no_stars.png": picture((128, 117)),
                 "assets/lunar/icons/other.png": picture((22, 22)), "assets/lunar/icons/moon-64.png": picture((64, 64)), "assets/lunar/icons/mainmenu/logo.svg": "<svg/>",
                 "assets/lunar/icons/mainmenu/anniversary/big-red-moon-burst1.png": picture((60, 82)), "assets/lunar/icons/stars/lunar_32x32_pink.png": picture((26, 26)), "stored.txt": "Lunar Client", "empty/": "", "long.txt": "x" * 200000}
        self.jar("in.jar", files)
        shutil.copyfile(self.work / "in.jar", self.work / "python.jar")
        changed = branding.patch(self.work / "python.jar", ROOT / "res")
        self.assertGreater(len(changed), 7)
        done = self.run_jobs(("brand", "in.jar", "java.jar"))
        self.assertEqual("", done.stderr)
        with zipfile.ZipFile(self.work / "java.jar") as ours, zipfile.ZipFile(self.work / "python.jar") as theirs:
            self.assertIsNone(ours.testzip())
            self.assertEqual(theirs.namelist(), ours.namelist())
            for name in files:
                self.assertEqual(theirs.read(name), ours.read(name), name)
                self.assertEqual((theirs.getinfo(name).date_time, theirs.getinfo(name).compress_type), (ours.getinfo(name).date_time, ours.getinfo(name).compress_type))
        # The launcher knows the hash of the result, so it always has to be the same.
        first = (self.work / "java.jar").read_bytes()
        self.run_jobs(("brand", "in.jar", "java.jar"))
        self.assertEqual(first, (self.work / "java.jar").read_bytes())

    def test_a_logo_of_a_new_size_a_signed_and_a_damaged_jar_stop_it(self):
        self.jar("size.jar", {"assets/lunar/logo/new.png": picture((7, 9))})
        self.jar("moon.jar", {"assets/lunar/icons/new-moon.png": picture((64, 64))})
        self.jar("signed.jar", {"META-INF/VENDOR.RSA": "signature"})
        self.jar("whole.jar", {"com/moonsworth/lunar/A.class": compiled(b"Lunar Client" * 50)})
        damaged = bytearray((self.work / "whole.jar").read_bytes())
        damaged[80] ^= 0xFF
        (self.work / "damaged.jar").write_bytes(damaged)
        for name, words in (("size.jar", "7x9"), ("moon.jar", "another logo"), ("signed.jar", "signed"), ("damaged.jar", "amaged")):
            done = self.run_jobs(("brand", name, "out.jar"))
            self.assertEqual(1, done.returncode)
            self.assertIn(words, done.stderr)
            self.assertFalse((self.work / "out.jar").exists())

    def test_unpacking(self):
        self.jar("one.zip", {"top/": "", "top/a.txt": "first", "top/in/b.txt": "b", "top/c.txt": "short"})
        self.jar("two.zip", {"top/a.txt": "FIRST", "top/c.txt": "longer"})
        self.assertEqual(0, self.run_jobs(("unpack", "out", 1, "one.zip", "two.zip")).returncode)
        self.assertEqual({"a.txt": "first", "in/b.txt": "b", "c.txt": "longer"}, {p.relative_to(self.work / "out").as_posix(): p.read_text() for p in (self.work / "out").rglob("*") if p.is_file()})
        self.jar("bad.zip", {"../../escaped.txt": "x"})
        self.assertIn("leaves its folder", self.run_jobs(("unpack", "deep/out", 0, "bad.zip")).stderr)
        self.assertFalse((self.work / "escaped.txt").exists())

    def test_the_menu_page_gets_our_script_first(self):
        page = self.work / "ui/index.html"
        page.parent.mkdir()
        page.write_bytes(b'<head>\r\n      <script type="module" crossorigin src="/static/index.js"></script>\r\n</head>')
        (page.parent / "static").mkdir()
        (page.parent / "static/index.js").write_bytes('const a="Lunar Client \u2603",isLunarPlus=1'.encode())
        self.assertEqual(0, self.run_jobs(("page", "ui")).returncode)
        self.assertEqual('const a="ATW Client \u2603",isLunarPlus=1', (page.parent / "static/index.js").read_text("utf-8"))
        self.assertEqual(b'<head>\n      <script src="/atw.js"></script>\n      <script type="module" crossorigin src="/static/index.js"></script>\n</head>', page.read_bytes())
        page.write_text("<head></head>")
        self.assertIn("menu page has changed", self.run_jobs(("page", "ui")).stderr)


if __name__ == "__main__":
    unittest.main()
