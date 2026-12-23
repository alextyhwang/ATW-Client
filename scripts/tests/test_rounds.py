import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "benchmarks"))
import rounds


class Rounds(unittest.TestCase):
    def test_reads_what_a_run_prints(self):
        text = "noise\n[ATWTEST] BENCH spin fps=812.4 low1=233.0 p99=2.1 gc=5ms\n[ATWTEST] BENCH crowd fps=300.0 low1=90.5"
        self.assertEqual(rounds.read_bench(text)["spin"]["fps"], 812.4)
        self.assertEqual(rounds.read_bench(text)["crowd"]["low1"], 90.5)

    def test_setups_take_turns(self):
        self.assertEqual(rounds.order(["a", "b"], 3), ["a", "b"] * 3)

    def test_a_clear_gain_counts(self):
        self.assertEqual(rounds.verdict([100, 102, 98], [150, 151, 149])[0], "faster")
        self.assertEqual(rounds.verdict([150, 151, 149], [100, 102, 98])[0], "slower")

    def test_noise_is_no_difference(self):
        # The same setup measured twice, and a small gain inside its own spread.
        self.assertEqual(rounds.verdict([100, 110, 95], [104, 98, 109])[0], "no difference")
        self.assertEqual(rounds.verdict([100, 112, 96], [113, 114, 115])[0], "no difference")

    def test_one_run_proves_nothing(self):
        self.assertEqual(rounds.verdict([100], [200])[0], "no difference")

    def test_report_names_the_spread(self):
        rows = [{"setup": s, "scenes": {"spin": {"fps": f, "low1": f / 3}}} for s, f in (("off", 100), ("on", 150), ("off", 101), ("on", 152), ("off", 99), ("on", 151))]
        text = "\n".join(rounds.report(rows))
        self.assertIn("off: 100 (99 to 101, 3 runs)", text)
        self.assertIn("faster by 51%", text)


if __name__ == "__main__":
    unittest.main()
