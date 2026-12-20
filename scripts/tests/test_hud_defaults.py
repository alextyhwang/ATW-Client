import json
import tempfile
import unittest
from pathlib import Path

from scripts.set_hud_defaults import set_hud_defaults


class HudDefaultsTest(unittest.TestCase):
    def test_compact_row_and_centered_cps_are_written(self):
        with tempfile.TemporaryDirectory() as temp:
            package = Path(temp)
            profile = package / "data/home/.lunarclient/settings/game/Default/mods.json"
            profile.parent.mkdir(parents=True)
            profile.write_text(json.dumps({
                "FPS": {"options": {}},
                "PING": {"PING_HUD": {"options": {}}},
                "CPS": {"options": {}},
            }), encoding="utf-8")

            set_hud_defaults(package)
            mods = json.loads(profile.read_text(encoding="utf-8"))
            fps, ping, cps = mods["FPS"], mods["PING"]["PING_HUD"], mods["CPS"]

            self.assertEqual((fps["position"], fps["x"]), ("topRight", -40.0))
            self.assertEqual((ping["position"], ping["x"]), ("topRight", -10.0))
            self.assertEqual((cps["position"], cps["x"]), ("bottomCenterRight", -22.0))
            self.assertEqual({fps["options"]["scale"], ping["options"]["scale"], cps["options"]["scale"]}, {"0.90"})
            self.assertEqual(fps["options"]["textColor"], ping["options"]["textColor"])
            self.assertEqual(fps["options"]["textColor"], cps["options"]["textColor"])


if __name__ == "__main__":
    unittest.main()
