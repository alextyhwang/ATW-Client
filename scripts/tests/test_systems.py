"""One list of pins for Windows, Linux and the Mac (scripts/versions/systems.py). No network, no game files."""
import json
from pathlib import Path
import re
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/versions"))
import systems

WINDOWS = {"module": "fabric", "java": {"url": "win", "sha256": "a", "major": 21}, "jvm": ["-Da=b"], "textures": "t",
           "files": [["CLASS_PATH", "lunar.jar", "1", 1], ["NATIVES", "win.zip", "2", 2], ["EXTERNAL_FILE", "x.json", "3", 3]]}


class Systems(unittest.TestCase):
    def other(self, **changes):
        return {**WINDOWS, "java": {"url": "other", "sha256": "b", "major": 21}, "files": [WINDOWS["files"][0], WINDOWS["files"][2], ["NATIVES", "other.zip", "4", 4]], **changes}

    def test_only_java_natives_and_flags_differ_and_come_back_as_they_were(self):
        other = self.other(jvm=["-XstartOnFirstThread", "-Da=b"])
        own = systems.differences(WINDOWS, other)
        self.assertEqual({"java": other["java"], "jvm": ["-XstartOnFirstThread"], "natives": [["NATIVES", "other.zip", "4", 4]]}, own)
        both = {"systems": {systems.MAC: own}, **WINDOWS}
        self.assertEqual(other, systems.pinned(both, systems.MAC))
        self.assertEqual(WINDOWS, systems.pinned(both, systems.WINDOWS))
        self.assertNotIn("jvm", systems.differences(WINDOWS, self.other()))

    def test_other_jars_another_java_or_fewer_flags_end_it(self):
        for changes in ({"files": [["CLASS_PATH", "lunar.jar", "9", 1]]}, {"java": {"major": 25}}, {"jvm": []}, {"textures": "u"}):
            with self.assertRaises(SystemExit):
                systems.differences(WINDOWS, self.other(**changes))

    def test_a_system_without_a_pin_ends_it(self):
        with self.assertRaises(SystemExit):
            systems.pinned(WINDOWS, systems.LINUX)

    def test_the_package_says_what_it_is_for(self):
        for name, about in systems.SYSTEMS.items():
            with tempfile.TemporaryDirectory() as folder:
                with self.assertRaises(SystemExit):
                    systems.of_package(folder)
                launcher = Path(folder) / about["launcher"]
                launcher.parent.mkdir(parents=True, exist_ok=True)
                launcher.write_bytes(b"")
                self.assertEqual(name, systems.of_package(folder))

    def test_every_version_in_the_repository_has_every_system(self):
        names = {systems.WINDOWS: r"-win", systems.LINUX: r"-linux", systems.MAC: r"-macos"}
        for version, pin in json.loads((ROOT / "scripts/versions/versions.json").read_text("utf-8")).items():
            for system in systems.SYSTEMS:
                own = systems.pinned(pin, system)
                natives = [row[1] for row in own["files"] if row[0] == "NATIVES" and row[1] != "ul-resources.zip"]
                self.assertEqual(3, len(natives), (version, system))
                self.assertTrue(all(re.search(names[system], name) for name in natives), natives)
                self.assertRegex(own["java"]["sha256"], "^[0-9a-f]{64}$")
                self.assertEqual(pin["java"]["major"], own["java"]["major"])


if __name__ == "__main__":
    unittest.main()
