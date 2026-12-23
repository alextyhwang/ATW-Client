"""modpictures.py SHOTS OUT: cuts the pictures of the Mods page out of the game's own screenshots (1920 x 1080, interface at size 3).
SHOTS holds the files named below; OUT is res/menu/mods, which git ignores, because they show Minecraft. 800 x 450 is what the page
needs at 2560 x 1440. res/mod-texts.json says which mod shows which picture; without "pictures" it is the one with the mod's id."""
import sys
from pathlib import Path

from PIL import Image

CORNER, RIGHT = (0, 0, 480), (1440, 0, 480)
# Name: the screenshot, then left, top and width of the part; the height follows from 16:9.
CUTS = {
    "overlay-map": ("ow-map", 960, 0, 960), "overlay-big": ("ow-big", 320, 180, 1280), "overlay-outlines": ("ow-outlines", 480, 240, 1000), "overlay-aim": ("ow-zone", 700, 330, 1200),
    "overlay-bow": ("ow-bow2", 500, 440, 1000), "overlay-alert": ("ow-alert", 480, 300, 960), "atw-levelhead": ("ow-level", 500, 330, 900), "atw-safe-walk": ("ow-walk", 400, 380, 1240),
    "fps": ("hud-fps", *CORNER), "cps": ("hud-cps", 0, 0, 640), "coordinates": ("hud-coordinates", *CORNER), "direction_hud": ("hud-direction_hud", 600, 0, 640), "keystrokes": ("hud-keystrokes", *CORNER),
    "memory": ("hud-memory", *RIGHT), "armorstatus": ("hud-armorstatus", 1440, 810, 480), "potion_effects": ("hudb-potion_effects", 0, 450, 480), "day_counter": ("hudb-day_counter", 700, 0, 480),
    "pack_display": ("hudb-pack_display", *RIGHT), "view_angles": ("hudb-view_angles", *CORNER), "waila": ("hudb-waila", *CORNER), "momentum": ("hudb-momentum", *CORNER), "minimap": ("hudb-minimap", 1280, 0, 640),
    "potion_counter": ("hudb-potion_counter", 705, 20, 480), "hitbox": ("w-hitbox", 720, 290, 800), "chunk_borders": ("w-chunk_borders", 0, 0, 1920), "item_physics": ("w-item_physics", 760, 190, 800),
    "2d_items": ("w-2d_items", 760, 190, 800), "tnt_countdown": ("w-tnt_countdown", 640, 400, 640), "3d_skins": ("w-3d_skins", 200, 180, 1160), "bossbar": ("w-bossbar", 560, 0, 800),
    "scoreboard": ("w-scoreboard", 1440, 420, 480), "titles": ("w-titles", 480, 270, 960), "time_changer": ("w-time_changer", 0, 0, 1920), "time_changer-off": ("w-night", 0, 0, 1920),
    "light_overlay": ("w-light_overlay", 400, 300, 1200),
}


def main():
    shots, out = map(Path, sys.argv[1:3])
    out.mkdir(parents=True, exist_ok=True)
    total = 0
    for name, (shot, left, top, width) in CUTS.items():
        part = Image.open(shots / (shot + ".png")).convert("RGB").crop((left, top, left + width, top + round(width * 9 / 16)))
        # Small parts are enlarged by whole pixels first, so that letters stay sharp.
        if width < 800:
            part = part.resize((part.width * 2, part.height * 2), Image.NEAREST)
        part.resize((800, 450), Image.LANCZOS).save(out / (name + ".jpg"), quality=80, optimize=True)
        total += (out / (name + ".jpg")).stat().st_size
    print(f"{len(CUTS)} pictures, {total >> 10} KB")


if __name__ == "__main__":
    main()
