"""The pack converter on small pictures drawn here: no Minecraft and no pack files needed (only Pillow)."""
import importlib.util
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
import zipfile

try:
    from PIL import Image
except ImportError:
    Image = None

HERE = Path(__file__).parents[1] / "versions/pack"
if Image:
    sys.path.insert(0, str(HERE))
    spec = importlib.util.spec_from_file_location("pack_convert", HERE / "convert.py")
    convert = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(convert)
    paint = convert.paint

GRAY = {"panel": (198, 198, 198, 255), "slot": (139, 139, 139, 255), "shade": (55, 55, 55, 255), "white": (255, 255, 255, 255), "low": (85, 85, 85, 255), "black": (0, 0, 0, 255)}


def png(picture):
    data = io.BytesIO()
    picture.save(data, "PNG")
    return data.getvalue()


def screen(slots, size=(256, 256)):
    """A panel of 176 x 166 as Minecraft draws it, with slots at the given corners."""
    picture = Image.new("RGBA", size)
    picture.paste(GRAY["black"], (0, 0, 176, 166))
    picture.paste(GRAY["white"], (1, 1, 175, 165))
    picture.paste(GRAY["low"], (3, 3, 175, 165))
    picture.paste(GRAY["panel"], (3, 3, 173, 163))
    for x, y in slots:
        picture.paste(GRAY["slot"], (x, y, x + 18, y + 18))
        picture.paste(GRAY["shade"], (x, y, x + 17, y + 1))
        picture.paste(GRAY["shade"], (x, y, x + 1, y + 17))
        picture.paste(GRAY["white"], (x + 1, y + 17, x + 18, y + 18))
        picture.paste(GRAY["white"], (x + 17, y + 1, x + 18, y + 18))
    return picture


@unittest.skipUnless(Image, "Pillow is not installed")
class Painting(unittest.TestCase):
    def test_slots_are_found_and_share_a_line(self):
        source = screen([(7, 83), (25, 83)])
        self.assertEqual(paint.wells(source), [(7, 83, 18, 18), (25, 83, 18, 18)])
        made = paint.screen(source, True)
        row = [x for x in range(176) if made.getpixel((x, 90)) == paint.LINE]
        self.assertEqual(row, [0, 7, 24, 42, 175])              # the frame, and one line between the two slots
        self.assertEqual(made.getpixel((60, 60)), paint.CLEAR)

    def test_solid_screen_uses_the_dark_colors(self):
        made = paint.screen(screen([(7, 83)]), False)
        self.assertEqual(made.getpixel((60, 60)), paint.PANEL)
        self.assertEqual(made.getpixel((12, 90)), paint.WELL)
        self.assertEqual(made.getpixel((0, 80)), paint.BLACK)

    def test_an_arrow_is_not_a_slot(self):
        source = screen([])
        source.paste(GRAY["slot"], (60, 40, 82, 46))
        self.assertEqual(paint.wells(source), [])
        made = paint.screen(source, True)
        self.assertEqual(made.getpixel((60, 42)), paint.ARROW)
        self.assertEqual(made.getpixel((70, 43)), paint.CLEAR)

    def test_a_moved_slot_is_new_and_the_rest_is_the_packs(self):
        old, new = screen([(7, 83), (60, 20)]), screen([(7, 83), (70, 20)])
        own = Image.new("RGBA", (256, 256), (1, 2, 3, 255))
        made = convert.merged(new, old, own, True)
        self.assertEqual(made.getpixel((12, 90)), (1, 2, 3, 255))
        self.assertEqual(made.getpixel((87, 28)), paint.LINE)
        self.assertEqual(made.getpixel((75, 28)), paint.BACK)

    def test_a_cow_gets_todays_lower_half(self):
        old, own, new = Image.new("RGBA", (64, 32), (1, 1, 1, 255)), Image.new("RGBA", (64, 32), (2, 2, 2, 255)), Image.new("RGBA", (64, 64), (3, 3, 3, 255))
        made = convert.fitted(own, old, new)
        self.assertEqual((made.size, made.getpixel((5, 5))[0], made.getpixel((5, 40))[0]), ((64, 64), 2, 3))
        self.assertIs(convert.fitted(own, old, old), own)
        self.assertIsNone(convert.fitted(own, old, Image.new("RGBA", (64, 64))))

    def test_squeeze_keeps_both_rims(self):
        tab = Image.new("RGBA", (28, 4), (9, 9, 9, 255))
        tab.paste((1, 1, 1, 255), (0, 0, 1, 4))
        tab.paste((2, 2, 2, 255), (27, 0, 28, 4))
        small = convert.squeeze(tab, 26)
        self.assertEqual((small.width, small.getpixel((0, 0))[0], small.getpixel((25, 0))[0]), (26, 1, 2))


@unittest.skipUnless(Image, "Pillow is not installed")
class Converting(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        textures = "assets/minecraft/textures/"
        widgets = Image.new("RGBA", (256, 256))
        widgets.paste((10, 20, 30, 255), (0, 66, 200, 86))
        self.pack = self.zip("My Pack.zip", {
            "pack.mcmeta": json.dumps({"pack": {"pack_format": 1, "description": "\u00a7bHi"}}).encode(),
            textures + "gui/widgets.png": png(widgets), textures + "items/apple_golden.png": png(Image.new("RGBA", (16, 16), (7, 7, 7, 255))),
            textures + "items/clock.png": png(Image.new("RGBA", (16, 1024), (8, 8, 8, 255))), textures + "items/unheard_of.png": png(Image.new("RGBA", (16, 16))),
            "assets/minecraft/mcpatcher/cit/gui/MLG Icon.properties": b"items=diamond\r\ntexture=./MLG Icon.png\r\nnbt.display.Name=ipattern:*MLG*",
            "assets/minecraft/mcpatcher/cit/gui/MLG Icon.png": png(Image.new("RGBA", (16, 16))), "assets/minecraft/mcpatcher/cit/gui/desktop.ini": b"x"})
        self.classic = self.zip("classic.jar", {textures + "gui/widgets.png": png(widgets)})
        button = json.dumps({"gui": {"scaling": {"type": "nine_slice"}}}).encode()
        self.new = self.zip("client.jar", {
            "version.json": json.dumps({"pack_version": {"resource_major": 75, "resource_minor": 2, "data_major": 1}}).encode(),
            textures + "gui/sprites/widget/button.png": png(Image.new("RGBA", (200, 20), (111, 111, 111, 255))), textures + "gui/sprites/widget/button.png.mcmeta": button,
            textures + "gui/container/anything_new.png": png(screen([(7, 83)])),
            textures + "item/golden_apple.png": b"", textures + "item/clock_00.png": b"", textures + "item/clock_63.png": b""})
        convert.convert(self.pack, "1.21.11", self.new, self.classic, self.root / "out")
        self.made = zipfile.ZipFile(self.root / "out/My Pack.zip")
        self.addCleanup(self.made.close)

    def zip(self, name, files):
        with zipfile.ZipFile(self.root / name, "w") as z:
            for path, data in files.items():
                z.writestr(path, data)
        return self.root / name

    def test_names_are_only_ones_the_version_knows(self):
        known = set(zipfile.ZipFile(self.new).namelist())
        for name in self.made.namelist():
            if "/textures/" in name:
                self.assertIn(name, known)
        self.assertIn("assets/minecraft/textures/item/golden_apple.png", self.made.namelist())
        self.assertIn("assets/minecraft/textures/item/clock_63.png", self.made.namelist())
        self.assertIn("assets/minecraft/textures/gui/container/anything_new.png", self.made.namelist())

    def test_a_split_button_comes_from_the_old_sheet_with_its_scaling(self):
        path = "assets/minecraft/textures/gui/sprites/widget/button.png"
        picture = Image.open(io.BytesIO(self.made.read(path))).convert("RGBA")
        self.assertEqual((picture.size, picture.getpixel((5, 5))), ((200, 20), (10, 20, 30, 255)))
        self.assertIn(b"nine_slice", self.made.read(path + ".mcmeta"))

    def test_format_and_description(self):
        about = json.loads(self.made.read("pack.mcmeta"))["pack"]
        self.assertEqual((about["pack_format"], about["min_format"], about["max_format"], about["description"]), (75, [75, 0], [75, 2], "\u00a7bHi"))

    def test_item_rules_move_with_names_the_game_accepts(self):
        names = [n for n in self.made.namelist() if "/optifine/" in n]
        self.assertEqual(names, ["assets/minecraft/optifine/cit/gui/mlg_icon.png", "assets/minecraft/optifine/cit/gui/mlg_icon.properties"])
        text = self.made.read(names[1]).decode()
        self.assertIn("texture=./mlg_icon.png", text)
        self.assertIn("ipattern:*MLG*", text)


class Installing(unittest.TestCase):
    def test_a_removed_pack_stays_removed(self):
        spec = importlib.util.spec_from_file_location("pack_install", HERE / "install.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        with tempfile.TemporaryDirectory() as temp:
            packs, package = Path(temp, "packs"), Path(temp, "package")
            (packs / "1.21.4").mkdir(parents=True)
            (packs / "1.21.4/My Pack.zip").write_bytes(b"one")
            module.install(None, "1.21.4", package)
            module.install(packs, "1.20.1", package)
            self.assertFalse(package.exists())
            target = package / "data/games/1.21.4/resourcepacks/My Pack.zip"
            module.install(packs, "1.21.4", package)
            self.assertEqual(target.read_bytes(), b"one")
            (package / "data/games/1.21.4/options.txt").write_text("resourcePacks:[]")      # played since
            (packs / "1.21.4/My Pack.zip").write_bytes(b"two")
            module.install(packs, "1.21.4", package)
            self.assertEqual(target.read_bytes(), b"two")
            target.unlink()
            module.install(packs, "1.21.4", package)
            self.assertFalse(target.exists())


@unittest.skipUnless(Image, "Pillow is not installed")
class Tables(unittest.TestCase):
    def test_every_place_is_inside_its_sheet(self):
        for table in (convert.CLASSIC, convert.SHEETS):
            for name, places in table.items():
                for sheet, x, y, w, h in places:
                    self.assertTrue(0 <= x and x + w <= (512 if "villager2" in sheet else 256) and 0 <= y and y + h <= 256, (name, sheet))


if __name__ == "__main__":
    unittest.main()
