"""The parts of scripts/versions that decide what a version starts with. No network, no game files."""
import hashlib
import io
import json
from pathlib import Path
import re
import struct
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/versions"))
import lunarnames
import package
import speedmods

PIN = {"java": {"major": 21}, "fabricApi": ["0.140.0+1.21.11"]}


def jar(**about):
    data = io.BytesIO()
    with zipfile.ZipFile(data, "w") as files:
        nested = about.pop("nested", {})
        about = {"schemaVersion": 1, "version": "1.0.0", "jars": [{"file": name} for name in nested], **about}
        files.writestr("fabric.mod.json", json.dumps(about).replace("\\n", "\n"))
        for name, inner in nested.items():
            files.writestr(name, inner)
    return data.getvalue()


class Shop(speedmods.Modrinth):
    """Modrinth with made-up mods."""

    def __init__(self):
        super().__init__()
        self.answers, self.files = {}, {}

    def put(self, slug, *builds):
        self.answers["project/" + slug] = {"id": "id-" + slug, "slug": slug, "title": slug.title()}
        listed = []
        for number, (kind, data, needs) in enumerate(builds):
            url = f"https://cdn.modrinth.com/data/{slug}/{number}/{slug}-{number}.jar"
            self.files[url] = data
            file = {"primary": True, "filename": f"{slug}-{number}.jar", "url": url, "size": len(data), "hashes": {"sha512": hashlib.sha512(data).hexdigest()}}
            listed.append({"version_type": kind, "date_published": f"2026-01-{number + 1:02}", "game_versions": ["1.21.11"], "files": [file],
                           "dependencies": [{"project_id": "id-" + n, "version_id": None, "dependency_type": "required"} for n in needs]})
        self.answers[f"project/id-{slug}/version?loaders=%5B%22fabric%22%5D"] = listed
        self.answers["project/id-" + slug] = self.answers["project/" + slug]

    def ask(self, path):
        return self.answers.get(path)

    def fetch(self, url):
        return self.files[url]


class VersionRules(unittest.TestCase):
    def test_rules_as_fabric_reads_them(self):
        for version, rule, right in (
                ("0.9.4+mc26.4", ">=0.9.3-", True), ("0.9.3-beta.1", ">=0.9.3-", True), ("0.9.3-beta.1", ">=0.9.3", False), ("0.9.2", ">=0.9.3-", False),
                ("26.4.1", "~26.4", True), ("26.5", "~26.4", False), ("1.21.11", "1.21.x", True), ("1.22", "1.21.x", False), ("1.21", "1.21.0", True),
                ("1.21.11", ">=1.21.9 <1.21.12", True), ("1.21.12", ">=1.21.9 <1.21.12", False), ("2.1", "^2.0", True), ("3.0", "^2.0", False),
                ("1.0", ["<1.0", "*"], True), ("1.0", ["<1.0", ">1.0"], False), ("0.13.2", "0.13.2", True), ("mc1.2-odd", ">=1.0", True)):
            self.assertEqual(right, speedmods.fits(version, rule), (version, rule))


class SpeedMods(unittest.TestCase):
    def setUp(self):
        self.shop = Shop()

    def pick(self, text):
        return speedmods.pick("1.21.11", PIN, list(speedmods.choices(text)), self.shop)

    def test_a_library_comes_first_and_is_named_as_needed(self):
        self.shop.put("lib", ("release", jar(id="lib-mod"), []))
        self.shop.put("cull", ("release", jar(id="cull", depends={"lib-mod": ">=1.0", "minecraft": "1.21.x", "fabric-events-v1": "*"}), ["lib"]))
        mods, left = self.pick("cull")
        self.assertEqual(([], ["lib-mod", "cull"]), (left, [m["id"] for m in mods]))
        self.assertEqual(["lib-mod"], mods[1]["needs"])
        self.assertNotIn("needs", mods[0])
        self.assertTrue(re.fullmatch(r"[0-9a-f]{128}", mods[0]["sha512"]))

    def test_a_library_inside_the_mod_is_enough(self):
        self.shop.put("cull", ("release", jar(id="cull", depends={"lib-mod": "*"}, nested={"lib.jar": jar(id="lib-mod")}), []))
        self.assertEqual(["cull"], [m["id"] for m in self.pick("cull")[0]])

    def test_releases_before_newer_betas_and_the_first_that_fits_the_others(self):
        self.shop.put("base", ("release", jar(id="base", version="1.5.0"), []), ("beta", jar(id="base", version="2.0.0"), []))
        self.shop.put("top", ("release", jar(id="top", depends={"base": "1.x"}), []), ("release", jar(id="top", depends={"base": ">=2"}), []))
        mods, _ = self.pick("base\ntop")
        self.assertEqual(["base-0.jar", "top-0.jar"], [m["file"] for m in mods])

    def test_a_mod_another_one_breaks_stays_out_and_leaves_no_library_behind(self):
        self.shop.put("base", ("release", jar(id="base", breaks={"top": "<2"}), []))
        self.shop.put("lib", ("release", jar(id="lib"), []))
        self.shop.put("top", ("release", jar(id="top"), ["lib"]))
        mods, left = self.pick("base\ntop")
        self.assertEqual((["base"], ["top: base breaks it"]), ([m["id"] for m in mods], left))

    def test_alternatives_comments_and_versions_left_out(self):
        self.shop.put("new", ("release", jar(id="new"), []))
        mods, left = self.pick("# why\nold new   # the first that exists\nnew !1.21.11\n")
        self.assertEqual((["new"], ["new: left out by the list"]), ([m["id"] for m in mods], left))

    def test_a_file_that_does_not_match_its_hash_ends_the_run(self):
        self.shop.put("bad", ("release", jar(id="bad"), []))
        self.shop.files = {url: b"other" for url in self.shop.files}
        with self.assertRaises(SystemExit):
            self.pick("bad")

    def test_the_list_in_the_repository_is_one_the_launcher_accepts(self):
        pins = json.loads((ROOT / "scripts/versions/versions.json").read_text("utf-8"))
        for version, mods in json.loads((ROOT / "scripts/versions/speedmods.json").read_text("utf-8")).items():
            self.assertEqual("fabric", pins[version]["module"])
            self.assertEqual(len(mods), len({m["id"] for m in mods}))
            seen = set()
            for mod in mods:
                self.assertTrue(mod["url"].startswith("https://cdn.modrinth.com/") and re.fullmatch(r"[^\\/:*?\"<>|]+\.jar", mod["file"]) and mod["size"] > 0)
                self.assertRegex(mod["sha512"], r"^[0-9a-f]{128}$")
                self.assertLessEqual(set(mod.get("needs", [])), seen)
                seen.add(mod["id"])

    def test_every_speed_mod_has_a_name_a_line_and_a_picture(self):
        words, packed = json.loads((ROOT / "res/fabric-mods.json").read_text("utf-8")), (ROOT / "res.qrc").read_text("utf-8")
        for mods in json.loads((ROOT / "scripts/versions/speedmods.json").read_text("utf-8")).values():
            for mod in mods:
                name, line = words[mod["id"]]
                self.assertTrue(name and line and len(line) <= 42, mod["id"])   # longer does not fit the launcher's list
                self.assertIn(f"<file>res/mod-icons/{mod['id']}.png</file>", packed)
                self.assertTrue((ROOT / f"res/mod-icons/{mod['id']}.png").is_file())


class Menu(unittest.TestCase):
    PAGE = '<head>\n      <script type="module" crossorigin src="/static/index.js"></script>\n</head>'

    def test_the_copy_has_our_script_first_and_the_original_stays(self):
        with tempfile.TemporaryDirectory() as folder:
            source, target, ours = Path(folder, "ui/abc"), Path(folder, "ui-atw/abc"), Path(folder, "ours")
            (source / "assets").mkdir(parents=True)
            ours.mkdir()
            (source / "index.html").write_text(self.PAGE, "utf-8")
            (source / "assets/a.png").write_bytes(b"picture")
            (ours / "atw.js").write_text("ours", "utf-8")
            target.mkdir(parents=True)
            (target / "atw-state.json").write_text("left by a game", "utf-8")
            package.link_menu(source, target, ours)
            page = (target / "index.html").read_text("utf-8")
            self.assertLess(page.index('<script src="/atw.js"></script>'), page.index('<script type="module"'))
            self.assertEqual({"index.html", "atw.js", "assets"}, {p.name for p in target.iterdir()})
            self.assertEqual({"index.html", "assets"}, {p.name for p in source.iterdir()})
            self.assertEqual(self.PAGE, (source / "index.html").read_text("utf-8"))

    def test_a_changed_page_is_refused(self):
        with tempfile.TemporaryDirectory() as folder:
            Path(folder, "ui").mkdir()
            Path(folder, "ui/index.html").write_text("<head></head>", "utf-8")
            with self.assertRaises(SystemExit):
                package.link_menu(Path(folder, "ui"), Path(folder, "copy"))


class Registry(unittest.TestCase):
    @staticmethod
    def compiled(*methods):
        pool = [text.encode() for pair in methods for text in pair]
        data = b"\xca\xfe\xba\xbe" + struct.pack(">HHH", 0, 61, len(pool) + 1) + b"".join(b"\x01" + struct.pack(">H", len(p)) + p for p in pool)
        data += struct.pack(">HHHHH", 1, 0, 0, 0, 0) + struct.pack(">H", len(methods))
        return data + b"".join(struct.pack(">HHHH", 9, i * 2 + 1, i * 2 + 2, 0) for i in range(len(methods)))

    def test_found_by_shape_and_only_when_there_is_one(self):
        right = self.compiled(("isLoaded", "()Z"), ("forEach", "(Ljava/util/function/Consumer;)V"), ("x", "(Ljava/lang/Class;)Ljava/util/Optional;"))
        other = self.compiled(("isLoaded", "()Z"), ("forEach", "(Ljava/util/function/Consumer;)V"))
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder, "modern.jar")
            for names, good in ((["a"], True), (["a", "b"], False)):
                with zipfile.ZipFile(path, "w") as files:
                    files.writestr("com/moonsworth/lunar/client/other.class", other)
                    for name in names:
                        files.writestr(f"com/moonsworth/lunar/client/{name}.class", right)
                if good:
                    self.assertEqual("com.moonsworth.lunar.client.a", lunarnames.registry(path))
                else:
                    with self.assertRaises(SystemExit):
                        lunarnames.registry(path)


if __name__ == "__main__":
    unittest.main()
