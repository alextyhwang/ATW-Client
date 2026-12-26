"""python scripts/tests/test_watch.py: what the watch for new Minecraft versions says, without asking anybody."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "versions"))
import watch  # noqa: E402

KNOWN = ["26.4.1", "26.4", "1.21.11"]


def listed(*names):
    return [{"id": name, "type": "release" if watch.parts(name) else "snapshot"} for name in names]


class WatchTest(unittest.TestCase):
    def say(self, versions, offered=(), mods=()):
        return [key for key, _ in watch.news(versions, [*KNOWN, *offered], KNOWN, lambda version: list(mods))]

    def test_nothing_new(self):
        self.assertEqual([], self.say(listed("26.4.1", "26.4.1-rc-4", "26.4")))

    def test_only_the_newest_snapshot_counts(self):
        self.assertEqual(["snapshot 26.5-snapshot-2"], self.say(listed("26.5-snapshot-2", "26.5-snapshot-1", "26.4.1")))

    def test_a_release_comes_step_by_step(self):
        versions = listed("26.5", "26.5-rc-1", "26.5-snapshot-1", "26.4.1")
        self.assertEqual(["release 26.5"], self.say(versions))
        self.assertEqual(["release 26.5", "lunar 26.5", "Sodium 26.5"], self.say(versions, ["26.5"], ["Sodium"]))

    def test_a_snapshot_after_a_release_we_do_not_have_yet(self):
        self.assertEqual(["snapshot 27.1-snapshot-1", "release 26.5"], self.say(listed("27.1-snapshot-1", "26.5", "26.4.1")))

    def test_old_versions_we_left_out_stay_quiet(self):
        self.assertEqual([], self.say(listed("26.4.1", "1.19"), ["1.19", "1.12.2"]))


if __name__ == "__main__":
    unittest.main()
