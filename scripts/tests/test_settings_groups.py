"""Every option Minecraft has must be in a group of the Settings tab (SettingsPage.PLACES), so that a new version cannot lose one unnoticed.

ATW_MC_CACHE names the folder of modern/tools/setup.py; its game files are read with javap, about 5 seconds for all versions. Without it only the list itself is checked."""
import concurrent.futures as cf
import os
from pathlib import Path
import re
import shutil
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[2]
PAGE = (ROOT / "modern/src/main/java/com/atw/rebrand/skin/SettingsPage.java").read_text("utf-8")
SIDE = (ROOT / "weave-mods/atw-rebrand/src/main/java/com/atw/rebrand/skin/SettingsSide.java").read_text("utf-8")
OPTIONS = (ROOT / "modern/src/main/java/com/atw/modern/game/GameOptions.java").read_text("utf-8")
CACHE = os.environ.get("ATW_MC_CACHE")
HOME = os.environ.get("JAVA_HOME")
JAVAP = str(Path(HOME) / "bin/javap") if HOME else shutil.which("javap")


def places():
    """Group, part and options of each line of the table."""
    table = PAGE.split("PLACES = {", 1)[1].split("\n    };", 1)[0]
    lines = re.findall(r'\{SettingsSide\.(\w+), (?:"([^"]*)"|null), ((?:"[^"]*"|\s|\+)+)\}', table)
    return [(group, part, "".join(re.findall(r'"([^"]*)"', keys)).split()) for group, part, keys in lines]


def captions(version):
    """The key of each option's name: the first text on the way to the field that holds the option."""
    folder = Path(CACHE) / version
    jar = folder / "named.jar" if (folder / "named.jar").exists() else folder / "client.jar"
    # Before 1.19 the options are constants of another class.
    old = tuple(map(int, version.split(".")))[:2] < (1, 19)
    code = subprocess.run([JAVAP, "-p", "-c", "-cp", str(jar), "net.minecraft.client." + ("Option" if old else "Options")], capture_output=True, text=True, check=True).stdout
    found, first = {}, None
    for line in code.splitlines():
        text, field = re.search(r"// String (\S+)", line), re.search(r"put(?:field|static).*// Field (\w+):(\S+)", line)
        if text and first is None:
            first = text[1]
        elif field:
            if first and re.search(r"client/(OptionInstance|\w*Option);", field[2]):
                found[field[1]] = first
            first = None
        elif re.search(r": a?return$", line.rstrip()):
            first = None
    return found


class SettingsGroups(unittest.TestCase):
    def test_table(self):
        lines = places()
        self.assertEqual(len(lines), PAGE.split("PLACES = {", 1)[1].split("\n    };", 1)[0].count("{SettingsSide."), "a line of the table cannot be read")
        groups = {}
        for group, _, keys in lines:
            self.assertRegex(SIDE, rf"\b{group} = \"")
            self.assertFalse(set(keys) & groups.setdefault(group, set()), "twice in " + group)
            groups[group] |= set(keys)

    @unittest.skipUnless(CACHE and JAVAP, "set ATW_MC_CACHE and JAVA_HOME")
    def test_no_option_is_lost(self):
        known = {key for _, _, keys in places() for key in keys} | set(re.findall(r'SNOOPER = "options\.(\w+)"', OPTIONS))
        versions = [p.parent.name for p in Path(CACHE).glob("*/libraries.txt") if p.parent.name != "1.8.9"]
        self.assertTrue(versions)
        with cf.ThreadPoolExecutor(6) as pool:
            for version, found in zip(versions, pool.map(captions, versions)):
                with self.subTest(version):
                    self.assertGreaterEqual(len(found), 50, "the options were not found")
                    self.assertEqual([key for key in found.values() if key.removeprefix("options.") not in known], [])


if __name__ == "__main__":
    unittest.main()
