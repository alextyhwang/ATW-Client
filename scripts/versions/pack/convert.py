"""Turn the 1.8.9 ATW pack into an interface pack for newer Minecraft versions.

python scripts/versions/pack/convert.py PACK.zip --cache CACHE --out DIR [VERSION...]

CACHE is the folder of modern/tools/setup.py: CACHE/<version>/client.jar tells which pictures a version has,
how they are laid out and which pack format it wants. Missing ones are downloaded from Mojang. The result is DIR/<version>/<name of the original>.zip,
which scripts/versions/package.py --packs DIR puts into a package. The pack and everything made from it is
private: never commit it.

A picture comes from the pack itself wherever the version still has it. What the pack cannot know is made
from the version's own picture with the pack's shapes and colors (paint.py). Blocks stay Minecraft's.
"""
import argparse
import concurrent.futures as cf
import io
import json
import os
import re
import sys
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import names
import paint
from PIL import Image, ImageChops

ASSETS = "assets/minecraft/"
TEXTURES = ASSETS + "textures/"
GUI = "gui/"
# Screens the pack draws as closed dark panels; every other one is lines on nothing.
SOLID = {"generic_54", "shulker_box", "inventory", "bundle", "gamemode_switcher"}
# Left to Minecraft: photos and logos, and pieces that already look the same on 1.8.9 (its tooltips are drawn by code).
LEAVE = re.compile(r"^(sprites/tooltip/|sprites/realm|realms/|title/|hanging_signs/|signs/|presets/|sprites/icon/(?!ping|draft)|sprites/container/slot_highlight|"
                   r"sprites/recipe_book/slot_highlight|sprites/container/bundle/slot_highlight|sprites/world_list/(error|warning)|sprites/container/cartography_table/(map|scaled|dupl|locked)|"
                   r"sprites/friends/(?!background|tab|toast)|sprites/pause_menu|sprites/player_list|sprites/pending_invite|sprites/toast/(?!advancement|recipe$|system|tutorial|now)|"
                   r"menu_|inworld_|header_|footer_|tab_header|advancements/backgrounds|accessibility|info_icon|chat_tags|unseen_|sprites/realm_status|sprites/widget/loading|"
                   r"sprites/hud/crosshair_attack|sprites/hud/locator_bar_(dot|arrow)|sprites/backup|sprites/statistics/item_(dropped|picked))")
EMPTY_ON_PURPOSE = {"container/enchanting_table/enchantment_slot_disabled"}
RED, PALE = (0xA8, 0x30, 0x30, 255), (0xC9, 0xC9, 0xD2, 255)


def boxes(table):
    """The coordinate lists of names.py as name -> [(sheet, x, y, width, height)]."""
    found = {}
    for sheet, rows in table.items():
        for row in filter(None, (r.strip() for r in rows.split(","))):
            name, *numbers = row.split()
            found.setdefault(name, []).append((sheet, *map(int, numbers)))
    return found


def places(table):
    """The same lists the other way round: sheet -> [(name, x, y, width, height)]."""
    return {sheet: [(row.split()[0], *map(int, row.split()[1:])) for row in rows.split(",") if row.strip()] for sheet, rows in table.items()}


CLASSIC, SHEETS, PLACES = boxes(names.CLASSIC), boxes(names.SHEETS), places(names.SHEETS)
# The drawings between their slots are left out, as the pack does. The pipes of the brewing stand hide its slots.
BARE = {"brewing_stand": ((16, 16), (78, 16), (55, 50), (78, 57), (101, 50)), "loom": None}
MADE = {}                                               # screens stay the same over many versions


class Files:
    """Pictures and other files of a ZIP or JAR."""

    def __init__(self, path):
        self.zip = zipfile.ZipFile(path)
        self.names = set(self.zip.namelist())
        self.seen = {}

    def read(self, name):
        return self.zip.read(name)

    def picture(self, name):
        """textures/<name>.png as RGBA, or None."""
        if name not in self.seen:
            path = TEXTURES + name + ".png"
            self.seen[name] = Image.open(io.BytesIO(self.read(path))).convert("RGBA") if path in self.names else None
        return self.seen[name]


def empty(picture):
    return picture is None or picture.getbbox() is None


def squeeze(picture, width):
    """Narrower by leaving out the middle, so both rims stay."""
    if picture.width <= width:
        return picture
    left, right = (width + 1) // 2, width // 2
    result = Image.new("RGBA", (width, picture.height))
    result.paste(picture.crop((0, 0, left, picture.height)), (0, 0))
    result.paste(picture.crop((picture.width - right, 0, picture.width, picture.height)), (left, 0))
    return result


def badge(picture, fill=paint.PANEL, edge=paint.BLACK, margin=2):
    """A small button: new plate, old drawing. The drawing is what differs from the plate's main color inside its rim."""
    source = picture.convert("RGBA")
    width, height = source.size
    pixels = source.load()
    ring = [pixels[x, y] for y in range(margin, height - margin) for x in range(margin, width - margin)
            if (x in (margin, width - margin - 1) or y in (margin, height - margin - 1)) and pixels[x, y][3]]
    main = max(set(ring), key=ring.count) if ring else paint.WHITE
    result = paint.plate(source, fill, edge)
    out = result.load()
    for y in range(margin, height - margin):
        for x in range(margin, width - margin):
            pixel = pixels[x, y]
            if pixel[3] > 40 and sum(abs(a - b) for a, b in zip(pixel[:3], main[:3])) > 90 and out[x, y] != edge:
                out[x, y] = pixel
    return result


class Look:
    """The old pack, asked for one picture of the new layout at a time."""

    def __init__(self, pack):
        self.pack = pack

    def region(self, table, name):
        """The picture from the first of the pack's sheets that has a place for it."""
        spot = next((s for s in table.get(name, ()) if self.pack.picture(GUI + s[0]) is not None), None)
        if spot is None:
            return None
        sheet = self.pack.picture(GUI + spot[0])
        scale = sheet.width / 256 if sheet.width >= 256 else sheet.width / 128
        x, y, w, h = (round(v * scale) for v in spot[1:])
        return sheet.crop((x, y, x + w, y + h))

    def picture(self, path):
        return Image.open(io.BytesIO(self.pack.read(path))).convert("RGBA") if path.endswith(".png") else None

    def button(self, state):
        return self.region(CLASSIC, "widget/button") if state == "" else self.region(CLASSIC, "widget/button_disabled") if state == "disabled" \
            else self.region(SHEETS, "widget/button_highlighted")

    def tab(self, name, size):
        """Creative tabs became 26 wide; the pack's are 28 wide and stand 28 apart."""
        _, side, state, number = re.match(r"(.*)tab_(top|bottom)_(selected|unselected)_(\d)", name).groups()
        sheet = self.pack.picture(GUI + "container/creative_inventory/tabs")
        column = 28 * min(int(number) - 1, 5)
        row = {"top": 0, "bottom": 64}[side] + (32 if state == "selected" else 0)
        return squeeze(sheet.crop((column, row, column + 28, row + 32)), size[0])

    def sprite(self, name, vanilla):
        """One piece of the interface in the pack's look."""
        size, last = vanilla.size, name.rsplit("/", 1)[-1]
        lit, off, chosen = "highlighted" in last or "focused" in last, "disabled" in last, "selected" in last and "unselected" not in last
        edge = paint.BLUE if lit else paint.WHITE if chosen else paint.LINE
        if name == "container/slot":
            return paint.screen(vanilla, True)
        if "creative_inventory/tab_" in name:
            return self.tab(name, size)
        if name in ("widget/slider_highlighted", "widget/realms_button_highlighted", "friends/tab_highlighted"):
            return self.button("highlighted")
        if name.startswith("widget/realms_button") or name == "friends/tab":
            return self.button("disabled" if off else "")
        if name.startswith(("container/inventory/effect_background", "hud/effect_background")):
            own = self.region(CLASSIC, "container/inventory/effect_background_large")
            if "large" in last:
                return own
            result = paint.plate(vanilla, paint.PANEL, paint.PANEL)
            return paint.plate(vanilla, paint.PANEL, paint.ARROW) if "ambient" in last else result
        own = self.region(CLASSIC, name)
        if own is None or own.getbbox() is None and name not in EMPTY_ON_PURPOSE:
            own = self.region(SHEETS, name) if not name.startswith(("advancements/", "container/horse", "container/bundle")) else None
        if own is not None and (own.getbbox() or name in EMPTY_ON_PURPOSE):
            return own if own.size == size else own.resize(size, Image.NEAREST)
        return self.make(name, last, vanilla, edge, lit, off, chosen)

    def make(self, name, last, vanilla, edge, lit, off, chosen):
        size = vanilla.size
        if last in ("error", "out_of_stock"):
            arrow = self.region(CLASSIC, "container/anvil/error")
            result = Image.new("RGBA", size)
            result.paste(arrow, ((size[0] - arrow.width) // 2, (size[1] - arrow.height) // 2))
            return result
        if name.startswith("container/slot/"):
            return self.hint(last, vanilla)
        if name == "container/horse/chest_slots":
            return paint.screen(vanilla, True)
        if re.match(r"container/(horse|loom)/\w+_slot$", name):
            return self.faint(vanilla, "loom" not in name)
        if last.startswith("scroller"):
            if last == "scroller_background":
                return paint.box(*size, paint.WELL, paint.WELL)
            return paint.plate(vanilla, paint.PANEL if off else paint.LIGHT, paint.LINE if off else paint.GLYPH)
        if name.startswith("boss_bar/"):
            return self.boss(last, vanilla)
        if name.startswith("advancements/"):
            if "_frame_" in name:
                return paint.plate(vanilla, paint.ARROW if last.endswith("_obtained") else paint.LIGHT, paint.BLUE if last.endswith("_obtained") else paint.GLYPH)
            if "box" in name:
                return paint.plate(vanilla, paint.ARROW if last == "box_obtained" else paint.PANEL if last == "box_unobtained" else paint.WELL, paint.BLACK)
            return paint.plate(vanilla, paint.PANEL, edge)
        if name.startswith("toast/"):
            if last in ("recipe", "tutorial"):              # their words are black and dark purple
                return paint.plate(vanilla, PALE, paint.BLACK)
            if last == "system":
                return paint.plate(vanilla, paint.PANEL, paint.ARROW, lambda p: p[0] > 140 and p[2] < 130)
            return paint.plate(vanilla, paint.PANEL, paint.LINE)
        if last in ("background", "background_dark", "toast_background"):
            return paint.screen(vanilla, False)
        if name.startswith("recipe_book/"):
            if last.startswith("slot_"):
                return paint.plate(vanilla, paint.LIGHT if "many" in last else paint.WELL, RED if "uncraftable" in last else paint.GLYPH)
            if last.startswith("page_"):
                return paint.plate(vanilla, paint.PANEL, paint.BLUE if lit else paint.GLYPH)
            if last.startswith("tab"):
                return paint.plate(vanilla, paint.PANEL, edge)
            if last == "overlay_recipe":
                return paint.plate(vanilla, paint.PANEL, paint.GLYPH)
            if "overlay" in last:
                return paint.tinted(vanilla, paint.WELL, paint.BLUE if lit else (0xB0, 0x50, 0x50) if off else paint.GLYPH)
            return badge(vanilla, paint.PANEL, paint.BLUE if lit else paint.LINE)
        if name.startswith(("container/stonecutter/recipe", "container/loom/pattern")):
            fill = paint.ARROW if lit else paint.PANEL if chosen else paint.WELL
            return badge(vanilla, fill, paint.WHITE if chosen else paint.LINE) if "loom" in name else paint.plate(vanilla, fill, paint.WHITE if chosen else paint.LINE)
        if name.startswith("container/villager/experience_bar"):
            return paint.tinted(vanilla, paint.BLACK, paint.LIGHT) if last.endswith("background") else paint.tinted(vanilla, (0, 40, 90), (150, 210, 255))
        if name.startswith("container/villager/"):
            return vanilla
        if name == "container/brewing_stand/fuel_length" or name.startswith("container/bundle/bundle_progressbar_fill"):
            return paint.box(*size, paint.ARROW, paint.ARROW)
        if name.startswith("container/bundle/"):
            return vanilla if last.endswith("full") else paint.plate(vanilla, paint.WELL, paint.LINE)
        if name == "container/crafter/disabled_slot":
            return paint.box(*size, paint.LIGHT, paint.LINE)
        if name.startswith("container/crafter/"):
            return vanilla
        if name.startswith("gamemode_switcher/"):
            return paint.plate(vanilla, paint.WELL, paint.LINE) if last == "slot" else self.ring(vanilla, paint.BLUE)
        if name.startswith("hud/hotbar_offhand"):
            return self.offhand(last.endswith("left"), size)
        if name.startswith("hud/hotbar_attack"):
            return paint.tinted(vanilla, (20, 30, 34), (70, 90, 98)) if last.endswith("background") else paint.tinted(vanilla, (30, 90, 130), (190, 230, 255))
        if name.startswith("hud/heart/frozen") or name.startswith("hud/air") or name == "hud/armor_empty":
            return vanilla
        if name.startswith("hud/"):
            return paint.tinted(vanilla, paint.BLACK, paint.GLYPH)
        if name.startswith("widget/slot_frame"):
            return self.ring(vanilla, paint.LINE)
        if name.startswith("widget/text_field") or name.startswith("widget/preedit"):
            return paint.plate(vanilla, paint.WELL, paint.BLUE if lit else paint.GLYPH)
        if name.startswith("widget/slider_handle"):
            return paint.plate(vanilla, paint.LIGHT, paint.BLUE if lit else paint.GLYPH)
        if name.startswith("widget/tab") or name.startswith("friends/tab"):
            return paint.plate(vanilla, paint.PANEL, paint.BLUE if lit else paint.WHITE if chosen else paint.LINE)
        return badge(vanilla, paint.PANEL, paint.BLUE if lit else paint.WHITE if chosen else paint.BLACK if off else paint.LINE)

    def hint(self, what, vanilla):
        """The faint picture of what belongs into a slot. The shield goes with the pack's armor, the others are blue as its lapis is."""
        own = self.pack.picture("items/empty_armor_slot_" + what)
        if own is not None:
            return own
        helmet = self.pack.picture("items/empty_armor_slot_helmet")
        inks = [c for _, c in sorted(helmet.getcolors(1024), reverse=True) if c[3] > 100] if helmet and what == "shield" else []
        return paint.lines(vanilla, inks[0] if inks else paint.ARROW)

    def ring(self, vanilla, color):
        """Only the frame of a picture whose middle is open."""
        return paint.lines(vanilla, color)

    def faint(self, vanilla, slot):
        """The drawing of what belongs into a slot, in blue, with the lines of the slot if it has them."""
        result = Image.new("RGBA", vanilla.size)
        pixels, out = vanilla.load(), result.load()
        for y in range(vanilla.height):
            for x in range(vanilla.width):
                rim = slot and x in (0, vanilla.width - 1) or slot and y in (0, vanilla.height - 1)
                value = paint.gray(pixels[x, y])
                if rim:
                    out[x, y] = paint.LINE
                elif value is not None and value < 0x80:
                    out[x, y] = paint.ARROW
        return result

    def boss(self, last, vanilla):
        """The pack has one boss bar; the others are the same bar in Minecraft's colors."""
        if last.startswith("notched"):
            return paint.tinted(vanilla, paint.BLACK, paint.LIGHT)
        part = "background" if last.endswith("background") else "progress"
        own = self.region(CLASSIC, "boss_bar/pink_" + part)
        if part == "background":
            return own
        colors = [p[:3] for p in vanilla.get_flattened_data() if p[3]]
        strong = max(colors, key=lambda c: max(c) - min(c)) if colors else (255, 255, 255)
        bright = tuple(min(255, round(v * 255 / max(1, max(strong)))) for v in strong)
        return paint.tinted(own, tuple(v // 6 for v in bright), tuple(min(255, v + 70) for v in bright))

    def offhand(self, left, size):
        """The slot beside the hotbar, cut from the pack's hotbar."""
        bar = self.region(CLASSIC, "hud/hotbar")
        cell = bar.crop((0, 0, 22, 22))
        result = Image.new("RGBA", size)
        result.paste(cell, (0 if left else size[0] - 22, 1))
        return result


class Pack:
    """What goes into one version's ZIP. A name the version does not know is refused, not written."""

    def __init__(self, jar):
        self.jar, self.files, self.unknown = jar, {}, []

    def picture(self, name, picture, meta=None):
        path = TEXTURES + name + ".png"
        if path not in self.jar.names:
            self.unknown.append(path)
            return False
        data = io.BytesIO()
        picture.save(data, "PNG", optimize=True)
        self.files[path] = data.getvalue()
        # How a picture is stretched belongs to the picture and is only read from the same pack.
        if meta is None and "/sprites/" in path and path + ".mcmeta" in self.jar.names:
            meta = self.jar.read(path + ".mcmeta")
        if meta is not None:
            self.files[path + ".mcmeta"] = meta
        return True


def merged(new, old, pack, clear, bare=False, known=None):
    key = tuple(p and p.tobytes() for p in (new, old, pack)) + (clear,)
    if key not in MADE:
        made = mix(new, old, pack, clear, bare, known)
        MADE[key] = paint.backed(made, new) if clear else made
    return MADE[key].copy()


def mix(new, old, pack, clear, bare, known):
    """A screen of the pack in a new layout: the pack's own pixels where the screen did not change, made ones elsewhere.

    A slot or an arrow is taken as a whole, so none is half old and half new."""
    made = paint.screen(new, clear, bare, known)
    if old is None or pack is None or old.size != new.size or pack.size != new.size:
        return made
    a, b = new.load(), old.load()
    areas = [[(x, y) for x in range(left, left + w) for y in range(top, top + h)] for left, top, w, h in paint.wells(new)]
    areas += [area for area, _ in paint.signs_of(new)]
    changed = {spot for area in areas if any(a[spot] != b[spot] for spot in area) for spot in area}
    result, own = made.load(), pack.load()
    outer, rim = paint.frames(new)
    changed -= rim
    for y in range(new.height):
        for x in range(new.width):
            same = a[x, y] == b[x, y] or (x, y) in rim
            if known and y < 76 and not 96 <= x <= 106 and (x, y) not in rim:
                continue                                    # the brewing stand's slots all moved
            if same and a[x, y][3] and (x, y) not in changed:
                result[x, y] = own[x, y]
    return made


def interface(out, look, jar, classic, seven_tabs):
    pack = look.pack
    prefix = TEXTURES + GUI
    for path in sorted(n for n in jar.names if n.startswith(prefix) and n.endswith(".png")):
        name = path[len(prefix):-4]
        if LEAVE.match(name):
            continue
        new = jar.picture(GUI + name)
        if name.startswith("sprites/"):
            piece = name[8:]
            out.picture(GUI + name, look.sprite(piece, new))
            continue
        own, before = pack.picture(GUI + name), classic.picture(GUI + name)
        short = name.rsplit("/", 1)[-1]
        if name == "container/creative_inventory/tabs" and seven_tabs:
            out.picture(GUI + name, tabs(look, new))
        elif name in ("book", "options_background", "demo_background", "stream_indicator") and own is not None:
            out.picture(GUI + name, own if name != "demo_background" else paint.screen(new, False))
        elif name == "light_dirt_background":
            out.picture(GUI + name, pack.picture(GUI + "options_background").resize(new.size, Image.NEAREST))
        elif name in ("icons", "widgets", "resource_packs", "server_selection", "spectator_widgets", "container/stats_icons", "container/creative_inventory/tabs", "world_selection"):
            out.picture(GUI + name, sheet(look, name, new, own if own is not None else pack.picture(GUI + "server_selection")))
        elif name.startswith("container/"):
            made = merged(new, before, own, short not in SOLID, short in BARE, BARE.get(short))
            made = pieces(look, name, new, made)
            if short == "inventory" and TEXTURES + "mob_effect/speed.png" not in jar.names:
                made.paste(own.crop((0, 198, 144, 252)), (0, 198))      # effect icons were part of the inventory until 1.13
            out.picture(GUI + name, made)
        elif name in ("slider", "bars"):
            out.picture(GUI + name, sheet(look, name, new, Image.new("RGBA", new.size)))
        else:
            made = merged(new, None, None, False)
            if name == "recipe_book":                      # the magnifier
                glass = new.crop((8, 12, 24, 28))
                ground = max(glass.getcolors(256))[1]
                made.paste(glass, (8, 12), Image.eval(ImageChops.difference(glass.convert("RGB"), Image.new("RGB", glass.size, ground[:3])).convert("L"), lambda v: 255 if v > 6 else 0))
            out.picture(GUI + name, pieces(look, name, new, made))


def tabs(look, new):
    result = Image.new("RGBA", new.size)
    for row, state in enumerate(("top_unselected", "top_selected", "bottom_unselected", "bottom_selected")):
        for column in range(7):
            result.paste(look.tab(f"tab_{state}_{column + 1}", (26, 32)), (column * 26, row * 32))
    for name, x, y, w, h in PLACES["container/creative_inventory/tabs"]:
        if "scroller" in name:
            result.paste(look.sprite(name, new.crop((x, y, x + w, y + h))), (x, y))
    return result


# The recipe book's button stood in the screens themselves at first.
BUTTONS = {sheet: [("recipe_book/button", x, y, 20, 18), ("recipe_book/button_highlighted", x, y + 19, 20, 18)]
           for sheet, x, y in (("container/inventory", 178, 0), ("container/crafting_table", 0, 168))}


def pieces(look, name, new, result):
    """The small parts beside a screen in the same sheet."""
    for piece, x, y, w, h in PLACES.get(name, []) + BUTTONS.get(name, []):
        if "creative_inventory/tab_" in piece:
            continue                                        # the pack's own row of tabs, or made by tabs()
        if x + w <= new.width and y + h <= new.height:
            part = new.crop((x, y, x + w, y + h))
            if part.getbbox():
                result.paste(part if LEAVE.match("sprites/" + piece) else look.sprite(piece, part), (x, y))
    return result


def sheet(look, name, new, own):
    """A sheet of small parts: the pack's, with what later versions added to it."""
    result = own.copy() if own.size == new.size else own.resize(new.size, Image.NEAREST)
    result = pieces(look, name, new, result)
    if name == "slider":
        for row, state in ((40, ""), (60, "_highlighted")):
            part = new.crop((0, row, 200, row + 20))
            result.paste(paint.plate(part, paint.LIGHT, paint.BLUE if state else paint.GLYPH), (0, row))
        result.paste(look.button("disabled"), (0, 0))
    return result


def moved(out, look, jar, classic):
    """Everything that is not the interface: items, armor, effects, particles, paintings, sky pictures, mobs."""
    pack, prefix = look.pack, TEXTURES
    for path in sorted(n for n in pack.names if n.startswith(prefix) and n.endswith(".png")):
        name = path[len(prefix):-4]
        kind = name.split("/", 1)[0]
        if kind in ("gui", "blocks", "font", "painting", "particle", "map") or name.startswith("entity/chest/"):
            continue
        meta = pack.read(path + ".mcmeta") if path + ".mcmeta" in pack.names else None
        if kind == "items":
            old = name[6:]
            targets = [name] + ["item/" + n for n in names.ITEMS.get(old, old).split()]
        else:
            targets = [name] + names.MOVED.get(name, "").split()
        own = pack.picture(name)
        if name == "misc/enchanted_item_glint" and TEXTURES + "misc/forcefield.png" in jar.names and purple(jar.picture(name) or jar.picture("misc/enchanted_glint_item")):
            # The game colored the shimmer itself until 1.14; since then the color is in the picture.
            own = Image.merge("RGBA", [c.point(lambda v, f=f: min(255, round(v * f))) for c, f in zip(own.split(), (0.69, 0.33, 1.11, 1))])
        for target in targets:
            if prefix + target + ".png" not in jar.names:
                continue
            if target == "misc/enchanted_glint_armor":              # laid on more strongly, so it is a darker picture
                own = Image.merge("RGBA", [c.point(lambda v: v * 2 // 5) for c in own.split()[:3]] + [own.getchannel("A")])
            made = fitted(own, classic.picture(name), jar.picture(target)) if kind == "entity" else own
            if made is not None:
                out.picture(target, made, meta)
    for path in sorted(jar.names):                          # such hints were item pictures until 1.21.3
        found = re.match(re.escape(prefix) + r"(item/empty_(?:armor_)?slot_(\w+))\.png$", path)
        if found:
            out.picture(found[1], look.hint(found[2], jar.picture(found[1])))
    frames(out, pack, jar, "clock", 64)
    frames(out, pack, jar, "compass", 32)
    cut(out, pack.picture("particle/particles"), names.PARTICLES, "particle/", 128, 8, jar)
    cut(out, pack.picture("painting/paintings_kristoffer_zetterstrand"), names.PAINTINGS, "painting/", 256, 16, jar)
    cut(out, pack.picture("map/map_icons"), names.MAP_ICONS, "map/decorations/", 32, 8, jar)
    icons = pack.picture(GUI + "container/inventory")
    if icons is not None:
        cut(out, icons.crop((0, icons.height * 198 // 256, icons.width, icons.height)), names.EFFECTS, "mob_effect/", 256, 18, jar)
    moon = pack.picture("environment/moon_phases")
    if moon is not None and TEXTURES + "environment/celestial/moon/full_moon.png" in jar.names:
        w, h = moon.width // 4, moon.height // 2
        for i, phase in enumerate(names.MOON):
            out.picture("environment/celestial/moon/" + phase, moon.crop((i % 4 * w, i // 4 * h, (i % 4 + 1) * w, (i // 4 + 1) * h)))


def purple(picture):
    r, g, b, _ = picture.resize((1, 1)).getpixel((0, 0)) if picture else (0, 0, 0, 0)
    return b > g + 20


def same_shape(old, new):
    """A mob's picture fits only while its model unfolds the same way: compare what is filled."""
    if old is None or new is None or old.size != new.size:
        return False
    a, b = (p.getchannel("A").point(lambda v: 255 if v > 20 else 0).tobytes() for p in (old, new))
    return sum(x == y for x, y in zip(a, b)) >= 0.985 * len(a)


def fitted(own, old, new):
    """A mob's picture for today's model, or None. Cows and pigs got room below the old picture in 1.21.5."""
    if same_shape(old, new):
        return own
    if old is None or new is None or own.size != old.size or new.width != old.width or new.height != 2 * old.height:
        return None
    if not same_shape(old, new.crop((0, 0, old.width, old.height))):
        return None
    result = new.copy()
    result.paste(own, (0, 0))
    return result


def cut(out, sheet_picture, table, folder, base, cell, jar):
    if sheet_picture is None:
        return
    scale = sheet_picture.width / base
    for name, (x, y, *size) in table.items():
        if TEXTURES + folder + name + ".png" in jar.names:
            w, h = size or (1, 1)
            part = sheet_picture.crop(tuple(round(v * cell * scale) for v in (x, y, x + w, y + h)))
            if part.getbbox():
                out.picture(folder + name, part)


def frames(out, pack, jar, item, count):
    """Clock and compass were one tall picture and are single ones since 1.9."""
    tall = pack.picture("items/" + item)
    if tall is None or tall.height < tall.width * 2:
        return
    have = tall.height // tall.width
    for i in range(count):
        for folder in ("item/", "items/"):
            name = f"{folder}{item}_{i:02d}"
            if TEXTURES + name + ".png" in jar.names:
                row = i * have // count
                out.picture(name, tall.crop((0, row * tall.width, tall.width, (row + 1) * tall.width)))


def fonts(out, pack, jar):
    for path in sorted(n for n in pack.names if n.startswith(TEXTURES + "font/") and n.endswith(".png") and n in jar.names):
        out.files[path] = pack.read(path)


def words(out, pack, jar, index):
    """Splash texts and eating sounds have the same names everywhere."""
    for path in (n for n in pack.names if n.startswith((ASSETS + "texts/splashes", ASSETS + "sounds/"))):
        if path in jar.names or path[len("assets/"):] in index:
            out.files[path] = pack.read(path)


def models(out, pack, jar):
    """The pack holds swords and shears a little smaller in the first person; the same share of today's size."""
    for path in sorted(n for n in pack.names if n.startswith(ASSETS + "models/item/") and n.endswith(".json")):
        if path not in jar.names:
            continue
        try:
            scale = json.loads(pack.read(path))["display"]["firstperson"]["scale"][0] / 1.7
            model = json.loads(jar.read(path))
        except (KeyError, ValueError, IndexError):
            continue
        size = round(0.68 * scale, 3)
        parent = model.get("parent", "")
        if "handheld" not in parent and "generated" not in parent:
            continue
        model["display"] = {"firstperson_righthand": {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [size] * 3},
                            "firstperson_lefthand": {"rotation": [0, 90, -25], "translation": [1.13, 3.2, 1.13], "scale": [size] * 3}}
        out.files[path] = json.dumps(model, indent=1).encode()


COLORS = ("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")


def lower(name):
    """A file name as newer versions insist on."""
    return re.sub(r"[^a-z0-9/._-]", "_", name.lower())


def rules(out, pack, look, jar, extras):
    """MCPatcher's folders under OptiFine's names: item textures always; glass, mobs and sky only for the mods that read them."""
    start = ASSETS + "mcpatcher/"
    for path in sorted(n for n in pack.names if n.startswith(start) and not n.endswith(("/", ".psd", ".ini", ".db"))):
        name = path[len(start):]
        folder = name.split("/", 1)[0]
        if folder == "cit":
            out.files[ASSETS + "optifine/" + lower(name)] = links(path, pack.read(path))
        elif folder == "ctm" and "glass" in extras and name.startswith("ctm/glass"):
            data = pack.read(path)
            out.files[ASSETS + "optifine/" + lower(name)] = glass(data.decode("latin-1")).encode("latin-1") if name.endswith(".properties") else data
        elif folder == "sky" and "sky" in extras:
            source = re.search(r"(?m)^source=\./([^\r\n]+)", pack.read(path).decode("latin-1")) if name.endswith(".properties") else None
            if source and path.rsplit("/", 1)[0] + "/" + source[1].strip() not in pack.names:
                continue                                    # the pack has rules for pictures it does not have
            out.files[ASSETS + "optifine/" + lower(name)] = links(path, pack.read(path))
        elif folder == "mob" and "mobs" in extras:
            base = re.sub(r"\d+$", "", name[4:-4])
            for target in ("entity/" + base, *names.MOVED.get("entity/" + base, "").split()):
                own = look.picture(path)
                made = fitted(own, own, jar.picture(target)) if TEXTURES + target + ".png" in jar.names else None
                if made is not None:
                    data = io.BytesIO()
                    made.save(data, "PNG", optimize=True)
                    out.files[ASSETS + "optifine/random/" + target + re.search(r"\d+$", name[:-4])[0] + ".png"] = data.getvalue()


def links(path, data):
    """The names inside a rule or model, spelled like the files now are."""
    if path.endswith(".properties"):
        return re.sub(r"(?m)^(\s*(?:texture|model|source)[^=\n]*=)([^\r\n]*)", lambda m: m[1] + lower(m[2].strip()), data.decode("latin-1")).encode("latin-1")
    if path.endswith(".json"):
        return re.sub(r'("layer\d+"\s*:\s*")([^"]*)', lambda m: m[1] + lower(m[2]), data.decode("utf-8-sig")).encode()
    return data


def glass(text):
    """Stained glass was one block with a number and is sixteen blocks now."""
    number = re.search(r"(?m)^metadata=(\d+)\s*$", text)
    if number:
        text = text.replace("matchBlocks=stained", "matchBlocks=" + COLORS[int(number[1])] + "_stained").replace(number[0], "")
    return text.replace("matchTiles=glass", "matchBlocks=glass")


def pack_format(jar, version):
    """The resource pack format the game names itself, as (major, minor)."""
    try:
        value = json.loads(jar.read("version.json"))["pack_version"]
    except KeyError:
        return {"1.12.2": 3}.get(version, 1), 0
    if isinstance(value, int):
        return value, 0
    return value.get("resource_major", value.get("resource")), value.get("resource_minor", 0)


def convert(source, version, jar_path, classic_path, target, index_path=None, extras=()):
    pack, jar, classic = Files(source), Files(jar_path), Files(classic_path)
    out, look = Pack(jar), Look(pack)
    major, minor = pack_format(jar, version)
    index = set(json.loads(Path(index_path).read_text("utf-8"))["objects"]) if index_path else set()
    interface(out, look, jar, classic, major >= 12)          # creative tabs since 1.19.3
    moved(out, look, jar, classic)
    fonts(out, pack, jar)
    words(out, pack, jar, index)
    models(out, pack, jar)
    rules(out, pack, look, jar, extras)
    meta = json.loads(pack.read("pack.mcmeta"))["pack"]
    about = {"pack_format": major, "description": meta["description"]}
    if major >= 65:
        about.update(min_format=[major, 0], max_format=[major, minor])
    out.files["pack.mcmeta"] = json.dumps({"pack": about}, indent=1, ensure_ascii=True).encode()
    # Titles of screens are dark gray, made for light panels. The ATW mod reads this and draws them light.
    out.files["assets/atw/look.json"] = json.dumps({"title": "#A9A9B4"}).encode()
    for name in ("pack.png", "credits.txt"):
        if name in pack.names:
            out.files[name] = pack.read(name)
    target.mkdir(parents=True, exist_ok=True)
    final = target / Path(source).name
    part = target / "new.part"
    with zipfile.ZipFile(part, "w", zipfile.ZIP_DEFLATED) as zipped:
        for name in sorted(out.files):
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            zipped.writestr(info, out.files[name])
    os.replace(part, final)
    return version, len(out.files), final.stat().st_size, sorted(set(out.unknown))


def clients(cache, wanted):
    """Each version's client.jar; one that the mod's build did not fetch comes from Mojang, checked by its hash."""
    missing = [v for v in wanted if not (cache / v / "client.jar").exists()]
    if missing:
        sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "modern/tools"))
        import setup
        entries = {v["id"]: v for v in json.loads(setup.get(setup.MANIFEST))["versions"]}
        for version in missing:
            meta = json.loads(setup.put(cache / version / "version.json", entries[version]["url"], entries[version]["sha1"]).read_text("utf-8"))
            setup.put(cache / version / "client.jar", meta["downloads"]["client"]["url"], meta["downloads"]["client"]["sha1"])


def several(jobs):
    return [convert(*job) for job in jobs]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("pack", type=Path)
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--extras", default="", help="glass, mobs, sky: files for Continuity, Entity Texture Features and a sky mod")
    parser.add_argument("--indexes", type=Path, help="folder with Mojang's asset indexes, to check sound names")
    parser.add_argument("versions", nargs="*")
    options = parser.parse_args()
    pins = json.loads((Path(__file__).resolve().parent.parent / "versions.json").read_text("utf-8"))
    wanted = options.versions or [v for v in pins if v != "1.7.10"]      # that one takes the pack as it is
    clients(options.cache, [*wanted, "1.8.9"])
    classic = options.cache / "1.8.9/client.jar"                         # to see what changed since
    jobs = []
    for version in wanted:
        index = options.indexes / (pins[version]["assets"]["id"] + ".json") if options.indexes else None
        jobs.append((options.pack, version, options.cache / version / "client.jar", classic, options.out / version, index if index and index.exists() else None, options.extras.split(",")))
    share = -(-len(jobs) // min(8, len(jobs)))
    with cf.ProcessPoolExecutor(min(8, len(jobs))) as pool:
        for done in pool.map(several, [jobs[i:i + share] for i in range(0, len(jobs), share)]):
            for version, count, size, unknown in done:
                print(f"{version}: {count} files, {size >> 10} KB" + (f", unknown names: {unknown}" if unknown else ""), flush=True)


if __name__ == "__main__":
    main()
