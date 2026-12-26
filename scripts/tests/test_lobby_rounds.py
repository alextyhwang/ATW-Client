"""The lobby's comparison leaves out seconds in which the whole computer was slow."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "benchmarks"))
import lobby_rounds


def round_of(speeds):
    """A round whose seconds, from the first on, ran at these FPS: (place, milliseconds, tick, variant)."""
    return [(second + i / fps, 1000 / fps, i % 10 == 0, i * 2 >= fps) for second, fps in enumerate(speeds, 1) for i in range(fps)]


class Calm(unittest.TestCase):
    def test_a_quiet_run_stays_whole(self):
        data = [round_of([200, 220, 260, 240, 210] * 3)]
        self.assertEqual(lobby_rounds.calm(data), (data, None))

    def test_slow_seconds_go_with_both_variants(self):
        kept, said = lobby_rounds.calm([round_of([250] * 8 + [48, 50])])
        self.assertEqual({int(frame[0]) for frame in kept[0]}, set(range(1, 9)))
        self.assertIn("2 of 10 seconds", said)
        self.assertNotIn("DOES NOT COUNT", said)

    def test_more_than_a_third_does_not_count(self):
        self.assertIn("DOES NOT COUNT", lobby_rounds.calm([round_of([250] * 6 + [48] * 4)])[1])

    def test_a_middle_that_is_slow_itself_does_not_count(self):
        self.assertIn("DOES NOT COUNT", lobby_rounds.calm([round_of([250] * 10), round_of([48] * 10), round_of([48] * 10)])[1])

    def test_seconds_that_show_little_are_no_alarm(self):
        self.assertEqual(lobby_rounds.calm([round_of([200] * 8 + [480] * 2), round_of([180] * 8 + [420] * 2)])[1], None)


if __name__ == "__main__":
    unittest.main()
