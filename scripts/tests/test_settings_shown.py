"""No setting a player sees names Lunar: it is left out, or has words of ours (res/settings-shown.json, docs/BRANDING.md).

scripts/tests/search/lunar.txt lists those whose own words do; test_search_words.py --read writes it."""
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]
SHOWN = json.loads((ROOT / "res/settings-shown.json").read_text("utf-8"))
OUT = {setting for part in ("out", "out-newer") for group in SHOWN[part].values() for setting in group.split(", ")}
LUNAR = re.compile(r"\b(lunar|lc)\b", re.I)


class SettingsShown(unittest.TestCase):
    def test_every_setting_that_names_lunar_has_words_of_ours(self):
        named = (ROOT / "scripts/tests/search/lunar.txt").read_text("utf-8").split("\n")[:-1]
        self.assertGreater(len(named), 10)
        self.assertEqual([], [setting for setting in named if setting not in SHOWN["words"] and setting not in OUT])

    def test_our_words_do_not(self):
        for setting, words in SHOWN["words"].items():
            self.assertTrue(len(words) == 2 and any(words), setting)
            self.assertFalse([word for word in words if LUNAR.search(word)], setting)
            self.assertNotIn(setting, OUT)
        texts = json.loads((ROOT / "res/mod-texts.json").read_text("utf-8"))
        for mods in texts.values():
            for mod, about in mods.items():
                for part in (about, about.get("1.8.9", {}), about.get("newer", {})):
                    said = [part.get(key, "") for key in ("name", "line", "see", "more", "keys", "cost", "not")] + [word for option in part.get("options", {}).items() for word in option]
                    self.assertFalse([word for word in said if LUNAR.search(word)], mod)

    def test_nothing_is_named_twice(self):
        every = [setting for part in ("out", "out-newer") for group in SHOWN[part].values() for setting in group.split(", ")]
        self.assertEqual(len(every), len(set(every)))


if __name__ == "__main__":
    unittest.main()
