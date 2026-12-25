"""Every mod and every setting has other words to be found by, and every word belongs to something (res/search-words.json).

scripts/tests/search/settings.txt has the ids of the settings of 1.8.9, 1.21.11, 26.3 and 26.4.1, and lunar.txt those whose own words name Lunar. To renew it, let RowTour.list write the
settings of a running test game (docs/SHARED_PAGES.md) and give its files to this one: test_search_words.py --read LIST..."""
import json
from pathlib import Path
import re
import sys
import unittest

ROOT = Path(__file__).resolve().parents[2]
WORDS = json.loads((ROOT / "res/search-words.json").read_text("utf-8"))
SHOWN = json.loads((ROOT / "res/settings-shown.json").read_text("utf-8"))
# Settings that are never shown, in any version (docs/BRANDING.md).
OUT = {setting for group in SHOWN["out"].values() for setting in group.split(", ")}
LIST = ROOT / "scripts/tests/search/settings.txt"
REBRAND = "weave-mods/atw-rebrand/src/main/java/com/atw/rebrand/skin/"


def text(path):
    return (ROOT / path).read_text("utf-8")


def parts(said):
    """Search.parts: "showBackgroundColors" as show, background, color."""
    found = []
    for part in re.split("[^a-z0-9]+", re.sub("([a-z0-9])([A-Z])", r"\1 \2", said).lower()):
        if part.endswith("ies") and len(part) > 4:
            part = part[:-3] + "y"
        elif part.endswith("xes"):
            part = part[:-2]
        elif len(part) > 3 and part.endswith("s") and part[-2] not in "sui":
            part = part[:-1]
        if part:
            found.append(part)
    return found


def others(setting):
    """Search.others, by the id alone: the names are not in the repository."""
    slash, settings = setting.find("/"), WORDS["settings"]
    prefix = setting[:(slash if slash >= 0 else setting.find(".")) + 1]
    found = [word for key in dict.fromkeys((setting, setting[slash + 1:], prefix + "*")) if key in settings for word in settings[key].split(", ")]
    terms = parts(setting[slash + 1:])
    for start in range(len(terms)):
        for end in (start + 1, start + 2):
            if end <= len(terms):
                found += WORDS["terms"].get(" ".join(terms[start:end]), "").split(", ")
    return {word for word in found if word}


def in_code():
    """The settings whose ids stand in the sources: Minecraft's, OptiFine's and ours."""
    page, options = text("modern/src/main/java/com/atw/rebrand/skin/SettingsPage.java"), text(REBRAND + "GameOptions.java")
    table = page.split("PLACES = {", 1)[1].split("\n    };", 1)[0]
    found = set()
    for keys in re.findall(r'\{SettingsSide\.\w+, (?:"[^"]*"|null), ((?:"[^"]*"|\s|\+)+)\}', table):
        for key in "".join(re.findall(r'"([^"]*)"', keys)).split():
            if not key.endswith("*"):
                found.add(key if key.startswith("key.") else "options." + key)
    # OptiFine's own; Minecraft's constants have other names than their keys.
    found |= {"of.options." + name for name in re.search(r'String FIELDS = ((?:"[^"]*"|\s|\+)+);', options)[1].replace('"', "|").split("|") for name in re.findall(r"^([A-Z_]+) of", name)}
    for file in ("GameRows.java",):
        found |= set(re.findall(r'called\("([^"]+)"\)', text(REBRAND + file)))
        found |= {"general/" + name for name in re.findall(r'(?:moved|Map\.entry)\("(\w+)", (?:SettingsSide|new String)', text(REBRAND + file))}
        found |= set(re.findall(r' button\("([^"]+)", "[^"]*", "[^"]*", \(\) -> (?!GameActions)', text(REBRAND + file))) | set(re.findall(r'add\(button\("([^"]+)", "[^"]*", "[^"]*", \(\) -> (?!GameActions)', text(REBRAND + file)))
    for file in ("HostWorld.java", "GamePages.java"):
        found |= set(re.findall(r'"((?:host|page)\.\w+|difficulty\.lock|options\.difficulty)", (?:"|I18n)', text("modern/src/main/java/com/atw/modern/game/" + file)))
    # Ours in the newer versions: a switch called like its mod is the mod's own.
    for mod, name, rows in re.findall(r'new Mod\("([\w-]+)", "([^"]+)"\)(.*?)(?=new Mod\(|MINIMAP\.flip|\n    \}\n)', text("modern/src/main/java/com/atw/modern/ModList.java"), re.S):
        found |= {f"{mod}/{row}" for row in re.findall(r'\.(?:flip|choice|press|key)\("([^"]+)"', rows) if row != name}
    found |= {"minimap/" + row for row in re.findall(r'\.(?:choice|press|key)\("([^"]+)"', text("modern/src/main/java/com/atw/modern/ModList.java").split("MINIMAP.flip", 1)[1].split("ALL.add(new Mod", 1)[0])}
    return found


class SearchWords(unittest.TestCase):
    def setUp(self):
        self.listed = LIST.read_text("utf-8").splitlines()
        self.texts = json.loads(text("res/mod-texts.json"))

    def test_every_mod_has_words_and_every_word_a_mod(self):
        mods = {mod for group in self.texts.values() for mod in group}
        self.assertEqual(mods, set(WORDS["mods"]))

    def test_every_setting_has_words(self):
        self.assertGreater(len(self.listed), 2000)
        self.assertGreater(len(in_code()), 150)
        for name, settings in (("settings.txt", self.listed), ("the sources", in_code())):
            self.assertEqual([], [setting for setting in sorted(settings) if len(others(setting)) < 2], "fewer than two other words, from " + name)

    def test_every_word_has_a_setting(self):
        known = set(self.listed) | in_code()
        known |= {setting.split("/", 1)[1] for setting in known if "/" in setting}
        starts = {re.split("[/.]", setting)[0] for setting in known}
        self.assertEqual([], [key for key in WORDS["settings"] if key not in known and not (key.endswith("*") and key[:-2] in starts)])
        terms = {" ".join(names[start:end]) for names in map(parts, (setting.rsplit("/", 1)[-1] for setting in known)) for start in range(len(names)) for end in (start + 1, start + 2)}
        unused = [term for term in WORDS["terms"] if " ".join(parts(term)) != term]
        self.assertEqual([], unused, "a term is written as Search.parts gives it")
        self.assertTrue(terms)

    def test_what_is_not_shown_has_no_words(self):
        self.assertEqual([], [key for key in [*WORDS["settings"], *self.listed] if key in OUT or key.rsplit("/", 1)[-1] in OUT])

    def test_the_words_themselves(self):
        for part, least, most in (("mods", 2, 6), ("settings", 2, 6), ("terms", 1, 4)):
            for key, said in WORDS[part].items():
                words = said.split(", ")
                with self.subTest(key):
                    self.assertTrue(least <= len(words) <= most, words)
                    self.assertEqual(len(words), len(set(words)))
                    for word in words:
                        self.assertRegex(word, r"^[a-z0-9.]+(?: [a-z0-9.]+){0,4}$")
        for mod, words in WORDS["mods"].items():
            name = next(group[mod]["name"] for group in self.texts.values() if mod in group)
            self.assertNotIn(name.lower(), words.split(", "), "the name is searched anyway")

    def test_the_first_examples(self):
        self.assertIn("chams", WORDS["mods"]["atw-outlines"].split(", "))
        self.assertIn("optimal zone", WORDS["mods"]["atw-aim"].split(", "))


def read(files):
    """The ids of the lists, those of Lunar's settings without their mod where that says nothing more."""
    lunar = set()
    found, own = set(), {mod for mod in json.loads(text("res/mod-texts.json"))["atw"]}
    for file in files:
        for line in Path(file).read_text("utf-8").splitlines():
            setting = line.split("\t")[0]
            mod, slash, name = setting.partition("/")
            if setting.startswith("mod:"):
                continue
            if setting.startswith("language."):
                setting = "language.any"
            if setting in OUT or name in OUT:
                continue
            whole = not slash or mod in own or setting in WORDS["settings"]
            found.add(setting if whole else mod + "/*" if mod + "/*" in WORDS["settings"] else "any/" + name)
            if re.search(r"\b(Lunar|LC)\b", line.split("\t", 1)[1]):
                lunar.add(setting if setting in SHOWN["words"] else name or setting)
    LIST.write_text("\n".join(sorted(found)) + "\n", "utf-8", newline="\n")
    (LIST.parent / "lunar.txt").write_text("\n".join(sorted(lunar)) + "\n", "utf-8", newline="\n")
    print(len(found), "settings,", len(lunar), "name Lunar")


if __name__ == "__main__":
    read(sys.argv[2:]) if sys.argv[1:2] == ["--read"] else unittest.main()
