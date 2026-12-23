import random
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
try:
    from PIL import Image, ImageDraw
    import menu_pictures
except ImportError:
    Image = None


def page(button=(200, 120), color=(71, 121, 216), noise=0):
    picture = Image.new("RGB", (800, 450), (30, 31, 36))
    draw = ImageDraw.Draw(picture)
    draw.rectangle((button[0], button[1], button[0] + 160, button[1] + 30), fill=color)
    draw.text((button[0] + 20, button[1] + 8), "Singleplayer", fill="white")
    if noise:
        dice = random.Random(3)
        for _ in range(4000):
            x, y = dice.randrange(800), dice.randrange(450)
            picture.putpixel((x, y), tuple(min(255, v + dice.randrange(noise)) for v in picture.getpixel((x, y))))
    return picture


@unittest.skipUnless(Image, "needs Pillow")
class MenuPictures(unittest.TestCase):
    def test_equal_runs_pass(self):
        self.assertIsNone(menu_pictures.compare(page(), page())[0])
        self.assertIsNone(menu_pictures.compare(page(), page(noise=18))[0])

    def test_finds_a_moved_a_missing_and_a_recolored_button(self):
        for other in (page(button=(212, 120)), Image.new("RGB", (800, 450), (30, 31, 36)), page(color=(200, 70, 70))):
            words, cells = menu_pictures.compare(page(), other)
            self.assertTrue(words)
            self.assertTrue(all(190 // 16 <= x <= 380 // 16 and 110 // 16 <= y <= 160 // 16 for x, y in cells), cells)

    def test_moving_parts_are_left_out(self):
        self.assertIsNone(menu_pictures.compare(page(), page(color=(200, 70, 70)), [[0.2, 0.2, 0.5, 0.4]])[0])

    def test_folders_missing_pictures_and_approval(self):
        with tempfile.TemporaryDirectory() as temp:
            new, approved, sheet = Path(temp, "new"), Path(temp, "approved"), Path(temp, "sheet.png")
            for folder, picture in ((new / "1.21.11", page(color=(200, 70, 70))), (approved / "1.21.11", page()), (approved / "1.16.5", page())):
                folder.mkdir(parents=True)
                picture.save(folder / "main.png")
            page().save(approved / "1.21.11/mods.png")
            self.assertEqual(menu_pictures.main([str(new), str(approved), "--sheet", str(sheet)]), 1)
            self.assertTrue(sheet.exists())
            (approved / "1.21.11/mods.png").unlink()
            self.assertEqual(menu_pictures.main([str(new), str(approved), "--approve"]), 0)
            self.assertEqual(menu_pictures.main([str(new), str(approved)]), 0)


if __name__ == "__main__":
    unittest.main()
