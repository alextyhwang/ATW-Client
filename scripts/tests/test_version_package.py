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
import lunarlibs
import lunarnames
import package
import server
import skins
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

    def test_a_mod_for_one_system_that_cannot_run_beside_another(self):
        self.shop.put("iris", ("release", jar(id="iris"), []))
        self.shop.put("metal", ("release", jar(id="metal"), []))
        mods, _ = self.pick("iris\nmetal @darwin/arm64 ~iris\n")
        self.assertEqual(("darwin/arm64", ["iris"]), (mods[1]["system"], mods[1]["without"]))
        self.assertFalse({"system", "without"} & set(mods[0]))
        self.assertEqual(["iris"], [m["id"] for m in package.speed_for(mods, "win32/x64")])
        mine = package.speed_for(mods, "darwin/arm64")
        self.assertEqual((["iris", "metal"], ["iris"]), ([m["id"] for m in mine], mine[1]["without"]))
        self.assertNotIn("system", mine[1])

    def test_a_build_of_our_own_comes_with_the_version(self):
        mods = [{"id": "iris", "file": "iris.jar", "url": "https://cdn.modrinth.com/iris.jar"},
                {"id": "puremetal", "file": "theirs.jar", "url": "https://cdn.modrinth.com/theirs.jar", "without": ["iris"], "system": "darwin/arm64"}]
        with tempfile.TemporaryDirectory() as folder:
            self.assertEqual({}, server.builds_of(folder, "26.4.1"))
            jar = Path(folder) / "pure-metal-1.4.0+atw.1.jar"
            jar.write_bytes(b"ours")
            self.assertEqual({}, server.builds_of(folder, "26.3"))
            theirs, ours = package.speed_for(mods, "darwin/arm64", server.builds_of(folder, "26.4.1"))
            self.assertEqual("https://cdn.modrinth.com/iris.jar", theirs["url"])
            self.assertEqual(("versions/mods/" + jar.name, jar.name, 4, ["iris"]), (ours["url"], ours["file"], ours["size"], ours["without"]))
            self.assertEqual(hashlib.sha512(b"ours").hexdigest(), ours["sha512"])

    def test_an_older_sodium_is_taken_for_iris(self):
        self.shop.put("sodium", ("release", jar(id="sodium", version="0.9.1"), []), ("beta", jar(id="sodium", version="0.9.2-beta.1"), []),
                      ("release", jar(id="sodium", version="0.9.3", breaks={"iris": "<2"}), []), ("release", jar(id="sodium", version="0.9.4", breaks={"iris": "<2"}), []))
        self.shop.put("iris", ("release", jar(id="iris", version="1.0.0", depends={"sodium": "0.9.x"}), []))
        mods, left = self.pick("sodium\niris")
        self.assertEqual([("sodium", "sodium-0.jar"), ("iris", "iris-0.jar")], [(m["id"], m["file"]) for m in mods])
        self.assertEqual(["the newest sodium: iris does not work with it"], left)
        self.assertEqual(["sodium-3.jar"], [m["file"] for m in self.pick("sodium\niris !1.21.11")[0]])

    def test_iris_stays_out_when_it_would_cost_another_mod(self):
        self.shop.put("sodium", ("release", jar(id="sodium", version="0.9.1"), []), ("release", jar(id="sodium", version="0.9.4", breaks={"iris": "*"}), []))
        self.shop.put("glass", ("release", jar(id="glass", depends={"sodium": ">=0.9.4"}), []))
        self.shop.put("iris", ("release", jar(id="iris"), []))
        self.assertEqual(["sodium-1.jar", "glass-0.jar"], [m["file"] for m in self.pick("sodium\nglass\niris")[0]])

    def test_one_version_number_everywhere(self):
        root = Path(__file__).resolve().parents[2]
        number = re.search(r"set\(LCQT_VERSION ([\d.]+)\)", (root / "CMakeLists.txt").read_text("utf-8"))[1]
        for name in ("weave-mods/atw-rebrand/src/main/java/com/atw/rebrand/skin/Version.java", "modern/start/com/atw/start/Patch.java"):
            self.assertIn(f'"atw.version", "{number}"', (root / name).read_text("utf-8"), name)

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
        words, packed = json.loads((ROOT / "res/mod-texts.json").read_text("utf-8"))["fabric"], (ROOT / "res.qrc").read_text("utf-8")
        for mods in json.loads((ROOT / "scripts/versions/speedmods.json").read_text("utf-8")).values():
            for mod in mods:
                self.assertTrue(words[mod["id"]]["name"], mod["id"])
                self.assertIn(f"<file>res/mod-icons/{mod['id']}.png</file>", packed)
                self.assertTrue((ROOT / f"res/mod-icons/{mod['id']}.png").is_file())

    def test_every_mod_has_a_short_line_and_a_longer_text(self):
        groups = json.loads((ROOT / "res/mod-texts.json").read_text("utf-8"))
        known = {"name", "line", "group", "tab", "icon", "only", "see", "keys", "cost", "not", "more", "pictures", "options", "short", "1.8.9", "newer"}
        for group, mods in groups.items():
            for mod, text in mods.items():
                for client in ({}, text.get("1.8.9", {}), text.get("newer", {})):
                    whole = {**text, **client}
                    self.assertLessEqual(set(whole), known, mod)
                    self.assertTrue(whole["name"] and whole["line"] and len(whole["line"]) <= 43, mod)   # longer does not fit the launcher's list
                    self.assertFalse(whole["line"].endswith("."), mod)
                    self.assertGreater(sum(len(whole.get(key, "")) for key in ("see", "keys", "cost", "not", "more")), 25, mod)
    def test_every_mod_we_ship_has_its_group_in_the_launcher(self):
        words = json.loads((ROOT / "res/mod-texts.json").read_text("utf-8"))
        shipped = {mod["id"] for mods in json.loads((ROOT / "scripts/versions/speedmods.json").read_text("utf-8")).values() for mod in mods}
        self.assertEqual({}, {mod: words["fabric"].get(mod, {}).get("group") for mod in shipped if words["fabric"].get(mod, {}).get("group") not in ("extra", "speed")})
        launcher = (ROOT / "src/core/mods/weavemods.cpp").read_text("utf-8")
        classic = set(re.findall(r'\{"([a-z-]+)", "[^"]+", Need::', launcher))
        # One file with several mods in it.
        parts = set(re.findall(r'\{"([a-z-]+)", "[A-Za-z]+"\}', launcher))
        self.assertEqual(5, len(parts), parts)
        classic = classic - {"atw-overlay"} | parts
        newer = set(re.findall(r'new Mod\("([a-z-]+)"|mod\("([a-z-]+)"', (ROOT / "modern/src/main/java/com/atw/modern/ModList.java").read_text("utf-8")))
        newer = {a or b for a, b in newer}
        self.assertTrue(len(classic) > 5 and len(newer) > 2, (classic, newer))
        for mod in classic | newer:
            self.assertIn(words["atw"].get(mod, {}).get("group"), ("atw", "extra", "speed"), mod)
        only = {mod: text.get("only") for mod, text in words["atw"].items()}
        self.assertEqual(classic, {mod for mod in only if only[mod] != "newer"})
        self.assertEqual(newer, {mod for mod in only if only[mod] != "1.8.9"})

    def test_every_icon_belongs_to_a_mod(self):
        groups = json.loads((ROOT / "res/mod-texts.json").read_text("utf-8"))
        icons = {path.stem for path in (ROOT / "res/mod-icons").glob("*.png")} - {"sheet", "missing", "avatar", "profile_default"}
        self.assertEqual(set(), icons - {mod for mods in groups.values() for mod in mods})


class Libraries(unittest.TestCase):
    CONF = """
        # "not:a:library:1"
        commonDependencies: [
          "org.lwjgl:lwjgl-opus:3.3.3",
          "org.lwjgl:lwjgl-opus:3.3.3:natives-windows",  # sound
        ]
        v1_20: ${modern-17} {
          dependencies: ${commonDependencies} [
            "a.b:c:1.0",
            # "d:e:2"
          ]
        }
        v1_21_0: { dependencies: [ "x:y:3" ] }
    """.replace("\n        ", "\n")

    def test_the_lists_of_lunars_bootstrap(self):
        opus = "org/lwjgl/lwjgl-opus/3.3.3/lwjgl-opus-3.3.3"
        self.assertEqual({"1.20": [opus + ".jar", opus + "-natives-windows.jar", "a/b/c/1.0/c-1.0.jar"], "1.21.0": ["x/y/3/y-3.jar"]}, lunarlibs.lists(self.CONF))
        with self.assertRaises(SystemExit):
            lunarlibs.lists(self.CONF.replace("commonDependencies: [", "others: ["))

    def test_fabrics_loader_comes_from_the_code(self):
        with tempfile.TemporaryDirectory() as folder:
            genesis = Path(folder, "genesis.jar")
            texts = b"".join(b"\x01" + struct.pack(">H", len(t)) + t for t in (b"FABRIC_LOADER", b"0.1.6", b"0.20.1", b"net.fabricmc:fabric-loader", b"4.13.1"))
            with zipfile.ZipFile(genesis, "w") as jar:
                jar.writestr("versions.conf", self.CONF)
                jar.writestr("com/moonsworth/lunar/x.class", texts)
            self.assertEqual(["x/y/3/y-3.jar", "net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar"], lunarlibs.read(genesis, "1.21"))

    def test_every_version_has_its_game_pinned(self):
        pins, game = (json.loads((ROOT / "scripts/versions" / name).read_text("utf-8")) for name in ("versions.json", "game.json"))
        self.assertEqual(list(pins), list(game["versions"]))
        for name, (digest, size, shop) in game["libraries"].items():
            self.assertTrue(package.plain(name) and re.fullmatch("[0-9a-f]{40}", digest) and size > 0 and shop in lunarlibs.SHOPS)

    def test_addresses_of_lunars_files(self):
        self.assertEqual(lunarlibs.DATA + "ab", lunarlibs.address("EXTERNAL_FILE", "hypixel/x.json", "ab"))
        self.assertEqual(lunarlibs.WEBOSR + "ul.zip/ab", lunarlibs.address("NATIVES", "ul.zip", "ab"))
        self.assertEqual(lunarlibs.RELEASES + "client-natives.zip/ab", lunarlibs.address("NATIVES", "client-natives.zip", "ab"))
        self.assertEqual(lunarlibs.RELEASES + "lunar.jar/ab", lunarlibs.address("CLASS_PATH", "lunar.jar", "ab"))


class Server(unittest.TestCase):
    def test_named_by_their_hash_and_old_ones_stay(self):
        with tempfile.TemporaryDirectory() as folder:
            mods, out = Path(folder, "mods"), Path(folder, "out")
            (mods / "packs/1.0").mkdir(parents=True)
            for name in ("ATW-look.jar", "ATW-start.jar", "ATW-1.0.jar", "packs/1.0/A pack.zip"):
                (mods / name).write_bytes(name.encode())
            files = server.ours(mods, mods / "packs", ["1.0"])
            self.assertIn("atw.js", [p.name for p in files])
            self.assertEqual(len(files), server.put(files, out / "public"))
            self.assertEqual({hashlib.sha256(p.read_bytes()).hexdigest() for p in files}, {p.name for p in (out / "public").iterdir()})
            (mods / "ATW-1.0.jar").write_bytes(b"newer")
            self.assertEqual(1, server.put(files, out / "public"))
            self.assertEqual(len(files) + 1, len(list((out / "public").iterdir())))
            with self.assertRaises(SystemExit):
                server.ours(mods, None, ["2.0"])

    def test_the_settings_for_cloudflare_have_no_script_and_no_index(self):
        settings = json.loads(re.sub(r"(?m)^\s*//.*$", "", server.WRANGLER))
        self.assertEqual({"directory": "./public", "html_handling": "none", "not_found_handling": "none"}, settings["assets"])
        self.assertNotIn("main", settings)
        self.assertIn("immutable", server.HEADERS)


class Skins(unittest.TestCase):
    def test_the_list_has_everything_the_page_needs(self):
        listed = json.loads(skins.LIST.read_text("utf-8"))
        self.assertEqual(["Dream", "Technoblade", "TommyInnit", "Wilbur Soot", "JudeLow", "DrDonut"], [skin["name"] for skin in listed][:6])
        self.assertEqual(11, len({skin["name"] for skin in listed}))
        for skin in listed:
            self.assertRegex(skin["texture"], "^[0-9a-f]{1,64}$")
            self.assertIs(type(skin["slim"]), bool)
        kept = [path.name for path in ROOT.rglob("*.png") if path.stem in {skin["texture"] for skin in listed}]
        self.assertEqual([], kept, "their pictures are not ours to give out")

    def test_the_package_gets_the_pictures_by_their_hash(self):
        with tempfile.TemporaryDirectory() as folder:
            root, asked = Path(folder), []

            class Shop:
                def get(self, wanted, url, kind):
                    asked.append((wanted, url, kind))
                    (root / "picture").write_bytes(wanted.encode())
                    return root / "picture"
            (root / "branding/skins").mkdir(parents=True)
            (root / "branding/skins/old.png").write_bytes(b"")
            self.assertEqual(11, skins.put(root, Shop()))
            names = {path.name for path in (root / "branding/skins").iterdir()}
            self.assertEqual({skin["texture"] + ".png" for skin in json.loads(skins.LIST.read_text("utf-8"))} | {"skins.json"}, names)
            for wanted, url, kind in asked:
                self.assertEqual((64, "sha256"), (len(wanted), kind))
                self.assertTrue(url.startswith("https://textures.minecraft.net/texture/") and url.endswith(wanted.lstrip("0")))


class Lists(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.addCleanup(self.folder.cleanup)
        self.root = Path(self.folder.name)
        self.put(package.HOME + "libraries/old.jar", b"old")
        self.put("data/home/.lunarclient/textures/a.png", b"picture")

    def put(self, name, data):
        (self.root / name).parent.mkdir(parents=True, exist_ok=True)
        (self.root / name).write_bytes(data)
        return hashlib.sha1(data).hexdigest()

    def test_a_file_of_1_8_9_is_found_by_its_content(self):
        listed = package.Files(self.root)
        same = listed.files[listed.file("data/lunar/textures/b.png", hashlib.sha1(b"picture").hexdigest(), 7, "https://a")]
        other = listed.files[listed.file("data/lunar/textures/c.png", hashlib.sha1(b"another").hexdigest(), 7, "https://a")]
        self.assertEqual(("data/home/.lunarclient/textures/a.png", 4), (same[4], len(other)))

    def test_one_place_has_one_content(self):
        listed = package.Files(self.root)
        self.assertEqual(listed.file("a/b", "ab", 1, "https://a"), listed.file("a/b", "ab", 1, "https://a"))
        with self.assertRaises(SystemExit):
            listed.file("a/b", "cd", 1, "https://a")
        for name in ("../a", "/a", "a//b", "C:/a", "a\\b", "a/./b"):
            with self.assertRaises(SystemExit):
                listed.file(name, "ef", 1, "https://a")

    def test_what_came_with_1_8_9_is_kept_also_when_the_lists_are_made_again(self):
        old, new = package.HOME + "libraries/old.jar", package.HOME + "libraries/new.jar"
        self.assertEqual({old}, package.Files(self.root).keep)
        self.put("versions/files.json", json.dumps({"keep": [old]}).encode())
        self.put("data/lunar/atw-store/have.txt", b"")
        self.put(new, b"put there by an install")
        self.assertEqual({old}, package.Files(self.root).keep)

    def test_a_folder_changes_its_key_with_anything_in_it(self):
        listed = package.Files(self.root)
        first, second, script = (listed.file("", name * 40, 1, "https://a") for name in "abc")
        keys = [listed.folders[listed.folder("x/y", *what)]["key"] for what in (([first],), ([second],), ([first, second],), ([first], 1), ([first], 0, [("s", script)]), ([first], 0, [("t", script)]))]
        self.assertEqual(6, len(set(keys)))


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
