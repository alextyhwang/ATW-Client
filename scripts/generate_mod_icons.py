"""Draw the ATW menu sprites and a four-times review sheet with Pillow."""

from PIL import Image, ImageDraw, ImageFilter

from pathlib import Path

sprites = {}


def start():
    global im, draw
    im = Image.new("RGBA", (24, 24))
    draw = ImageDraw.Draw(im)


def box(x, y, w, h, c):
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill="#" + c)


def outlined(shape):
    shadow = shape.getchannel("A").filter(ImageFilter.MaxFilter(3))
    out = Image.new("RGBA", shape.size, "#15151f")
    out.putalpha(shadow)
    out.alpha_composite(shape)
    return out


def save(n):
    sprites[n] = outlined(im)
    start()


def tile(x, y, w, h, c, l, d):
    box(x, y, w, h, d)
    box(x, y, w, h - 2, c)
    box(x, y, w, 1, l)
    box(x, y, 1, h - 2, l)


w = "ffffff"
g = "acbcd0"
b = "61728e"
p = "54dafe"
a = "165792"
r = "f95458"
y = "ffbd41"
k = "1d2336"
m = "6bef94"
start()
for i, col in enumerate([m, p, y, r]):
    tile(
        3 + 5 * i,
        15 - 4 * i,
        4,
        5 + 4 * i,
        col,
        w,
        ["318272", "1c81c5", "b26831", "9b324d"][i],
    )
save("fps")
start()
for x, j in [(2, 13), (9, 13), (16, 13), (9, 5)]:
    tile(x, j, 6, 7, p if j == 5 else g, w, a if j == 5 else b)
    box(x + 2, j + 2, 2, 2, k)
save("keystrokes")
start()
for i, j, z, h in [
    (10, 2, 4, 6),
    (10, 16, 4, 6),
    (2, 10, 6, 4),
    (16, 10, 6, 4),
    (11, 11, 2, 2),
]:
    box(i, j, z, h, r)
    box(i, j, z, 1, "ffb3af")
for i, j in [(5, 5), (5, 16), (16, 5), (16, 16)]:
    box(i, j, 3, 3, w)
save("crosshair")
start()
for i in range(11):
    box(7 + i, 13 - i, 4, 4, a)
    box(8 + i, 13 - i, 3, 3, p)
    box(8 + i, 13 - i, 2, 1, w)
for i in range(6):
    box(2 + i, 19 - i, 3, 3, "aa5733")
    box(3 + i, 19 - i, 1, 2, y)
for i in range(8):
    box(3 + i, 10 + i, 3, 2, "15657a")
    box(3 + i, 10 + i, 2, 1, "4cf9f1")
box(2, 19, 3, 3, p)
save("reach_display")
start()
for i in range(4):
    tile(3 + i * 5, 16 - i * 4, 4, 4 + i * 4, m, "cdffbb", "2c9c6a")
save("ping")
start()
tile(5, 5, 14, 15, g, w, b)
box(7, 3, 10, 3, w)
box(7, 19, 10, 2, b)
box(8, 7, 8, 10, k)
box(7, 8, 10, 8, k)
for i in range(4):
    box(8 + i * 2, 14 - i * 2, 2, 2, w if i < 2 else r)
save("coordinates")
start()
tile(2, 4, 20, 8, "ae58de", "ffb5ff", "623887")
for x in range(5, 19, 4):
    box(x, 7, 2, 2, w)
tile(7, 13, 10, 9, "c28b65", "fbe0bd", "8c5040")
box(7, 13, 10, 3, "684335")
for x in (8, 14):
    box(x, 17, 2, 2, "35324e")
save("level_head")
start()
tile(3, 4, 18, 16, "d1a977", "ffe4a7", "975136")
for x in (5, 11, 16):
    box(x, 6, 3, 11, "7abb56")
for i in range(6):
    box(5 + i * 2, 13 - i, 3, 3, "55bdff")
box(10, 8, 4, 4, r)
box(11, 12, 2, 2, r)
save("minimap")
start()
for i in range(3):
    tile(
        3,
        4 + 6 * i,
        18,
        4,
        ["ff767e", "60a3ff", m][i],
        w,
        ["943d57", "3a5097", "32856f"][i],
    )
    box(5, 5 + i * 6, 2, 1, k)
    box(15, 5 + i * 6, 4, 1, k)
save("scoreboard")
start()
tile(5, 4, 14, 16, w, w, g)
box(3, 7, 18, 8, w)
box(7, 7, 10, 9, k)
box(6, 12, 12, 4, k)
box(10, 6, 4, 4, r)
box(11, 10, 2, 4, "f9ad96")
save("cps")
start()
tile(4, 6, 16, 14, p, w, a)
box(6, 4, 12, 4, p)
box(7, 4, 10, 1, w)
box(8, 12, 8, 8, k)
box(4, 9, 16, 2, "21acdb")
box(6, 7, 3, 2, w)
save("armorstatus")
start()
for i in range(4):
    box(2 + i * 2, 10 - i * 2, 20 - i * 4, 5 + i * 4, y)
box(8, 8, 8, 9, "fff49d")
box(7, 9, 10, 7, "fff49d")
for i in range(3):
    box(8 + i * 2, 13 - i * 2, 3, 2, "bb6d23")
save("time_changer")
start()
box(2, 2, 20, 20, "7b4132")
box(2, 7, 20, 14, "d98553")
box(4, 8, 16, 11, "ffbf82")
box(2, 3, 20, 4, "472b27")
box(6, 6, 6, 3, "472b27")
box(18, 6, 4, 6, "472b27")
for x in [4, 14]:
    box(x, 12, 5, 3, w)
    box(x + 2, 12, 2, 3, "395481")
box(10, 17, 4, 2, "974339")
save("avatar")
start()
tile(3, 5, 18, 16, "985a3c", "da9462", "60302a")
box(3, 4, 18, 5, "81d24b")
box(3, 4, 18, 2, "b5f372")
for x, j in [(4, 8), (9, 9), (13, 8), (18, 9)]:
    box(x, j, 2, 3, "569a37")
for x, j in [(4, 13), (9, 16), (14, 12), (17, 16)]:
    box(x, j, 3, 2, "c5835b")
save("grass")

# save() starts a fresh canvas. Coordinates always refer to the 24px grid.
violet, plum, pink = "ae58de", "623887", "ffb5ff"
gold, cream, red, rose, green = "b26831", "fff49d", "9b324d", "ffb3af", "318272"
wood, umber, sand = "c28b65", "684335", "fbe0bd"


def disc(x, z, d, c):
    cut = 2 if d < 12 else 4
    for i in range(0, cut + 1, 2):
        box(x + i, z + cut - i, d - 2 * i, d - 2 * cut + 2 * i, c)


def star(x, z, c):
    box(x - 1, z - 4, 2, 8, c)
    box(x - 4, z - 1, 8, 2, c)
    box(x - 2, z - 2, 4, 4, c)
    box(x - 1, z - 1, 2, 2, w)


def heart(x, z, c=r, d=red):
    for i, width in enumerate([10, 10, 8, 6, 4, 2]):
        box(x + 5 - width // 2, z + 2 + i, width, 1, d if i >= 4 else c)
    for j in [1, 6]:
        box(x + j, z, 3, 2, c)
    box(x + 2, z + 1, 2, 2, w)


def head(x, z, c=wood):
    tile(x, z, 10, 9, c, sand, umber)
    box(x, z, 10, 3, umber)
    for j in (1, 7):
        box(x + j, z + 4, 2, 2, k)


def frame(x, z, width, h, c):
    for i in (0, width - 2):
        box(x + i, z, 2, h, c)
    for i in (0, h - 2):
        box(x, z + i, width, 2, c)


def gem(x, z):
    tile(x + 2, z, 10, 10, p, w, a)
    box(x, z + 2, 14, 5, a)
    box(x, z + 2, 12, 4, p)
    box(x + 2, z + 2, 3, 3, w)
    for i in range(3):
        box(x + 4 + i, z + 9 + i, 6 - 2 * i, 2, a)
    box(x + 5, z + 7, 4, 3, "21acdb")


def cloud(x, z):
    tile(x, z + 3, 16, 5, g, w, b)
    tile(x + 4, z, 8, 7, w, w, g)
    box(x + 2, z + 3, 12, 3, w)


def play(x, z, c):
    for i in range(4):
        box(x + i * 2, z + i, 2, 9 - i * 2, c)


def camera():
    tile(3, 7, 18, 12, g, w, b)
    tile(7, 4, 8, 5, g, w, b)
    box(3, 10, 18, 5, k)
    disc(7, 8, 10, w)
    box(9, 10, 6, 6, a)
    box(10, 10, 3, 3, p)
    box(17, 8, 3, 2, r)


def bottle(c, d):
    tile(9, 2, 6, 5, wood, sand, umber)
    tile(7, 6, 10, 4, g, w, b)
    box(9, 8, 6, 5, g)
    box(10, 8, 2, 4, w)
    disc(6, 10, 12, b)
    tile(5, 12, 14, 9, g, w, b)
    box(7, 12, 10, 8, d)
    box(7, 12, 10, 6, c)
    box(8, 12, 3, 3, w)
    box(13, 16, 2, 2, w)


def chest(x, z):
    tile(x, z, 18, 15, wood, sand, umber)
    tile(x, z, 18, 7, y, cream, umber)
    tile(x + 7, z + 4, 4, 7, g, w, b)


# Inventory and character
gem(5, 5)
box(5, 20, 14, 2, b)
save("2d_items")

head(6, 3)
box(16, 4, 3, 8, umber)
tile(6, 12, 12, 10, p, w, a)
tile(3, 12, 5, 8, wood, sand, umber)
tile(16, 12, 5, 8, wood, sand, umber)
box(10, 12, 4, 2, wood)
save("3d_skins")

tile(2, 3, 16, 10, m, w, green)
box(5, 12, 4, 3, green)
for x in (5, 9, 13):
    box(x, 7, 2, 2, k)
tile(11, 10, 11, 11, g, w, b)
box(14, 13, 5, 4, k)
box(16, 13, 1, 2, g)
save("auto_text_hotkey")

frame(3, 3, 18, 18, p)
box(3, 3, 18, 2, w)
box(3, 19, 18, 2, a)
tile(7, 7, 10, 10, wood, sand, umber)
box(7, 7, 10, 4, m)
save("block_outline")

for x in (5, 16):
    tile(x, 3, 3, 6, g, w, b)
tile(5, 6, 14, 8, k, b, plum)
for x in (6, 14):
    box(x, 9, 4, 2, pink)
tile(2, 15, 20, 5, plum, violet, k)
tile(2, 15, 14, 5, violet, pink, plum)
save("bossbar")

tile(7, 9, 15, 9, p, w, a)
box(16, 17, 4, 3, a)
tile(2, 4, 17, 11, w, w, g)
box(5, 14, 3, 3, g)
for x in (5, 9, 13):
    box(x, 8, 2, 2, k)
save("chat")

for i in range(3):
    for j in range(3):
        tile(3 + 6 * i, 3 + 6 * j, 5, 5, m if (i + j) % 2 else "81d24b", cream, green)
for i in (8, 14):
    box(i, 2, 2, 20, y)
    box(2, i, 20, 2, y)
save("chunk_borders")

disc(3, 3, 18, b)
disc(3, 2, 18, p)
disc(5, 4, 14, w)
box(11, 6, 2, 7, k)
box(11, 11, 6, 2, k)
box(11, 11, 2, 2, r)
save("clock")

for i, c in enumerate([r, y, m, p, violet]):
    tile(
        2 + i * 4,
        6 - abs(2 - i),
        4,
        13 + abs(2 - i),
        c,
        w,
        [red, gold, green, a, plum][i],
    )
save("color_saturation")

# Boxing glove and a two-hit counter
tile(3, 7, 12, 10, r, rose, red)
tile(5, 5, 8, 6, r, rose, r)
tile(12, 11, 5, 6, r, rose, red)
tile(4, 17, 10, 5, w, w, b)
for z in (2, 6, 10):
    box(15, z, 7, 2, y)
box(20, 3, 2, 4, y)
box(15, 7, 2, 4, y)
save("combo")

for z in (3, 18):
    tile(4, z, 16, 4, wood, sand, umber)
for i in range(5):
    for z in (7 + i, 17 - i):
        box(6 + i, z, 12 - 2 * i, 1, g)
        if i < 4:
            box(8 + i, z, 8 - 2 * i, 1, k)
box(9, 9, 6, 2, y)
box(11, 11, 2, 5, y)
box(8, 16, 8, 2, y)
save("cooldowns")

frame(2, 4, 20, 16, red)
frame(3, 5, 18, 14, r)
heart(7, 8)
save("damage_tint")

tile(4, 5, 16, 16, w, w, g)
tile(4, 5, 16, 6, r, rose, red)
for x in (7, 15):
    tile(x, 3, 2, 5, g, w, b)
for x in (7, 11, 15):
    for z in (12, 16):
        box(x, z, 2, 2, r if x == 11 and z == 12 else b)
save("day_counter")

tile(2, 7, 20, 10, k, b, "111526")
for x in range(4, 21, 4):
    box(x, 9, 2, 5 if x % 8 == 4 else 3, w)
for i in range(4):
    box(8 + i, 3 + i * 2, 8 - i * 2, 2, r)
box(11, 15, 2, 5, r)
save("direction_hud")

disc(12, 3, 10, y)
cloud(2, 6)
for x, z, d in [(5, 13, 17), (2, 16, 14), (8, 19, 12)]:
    box(x, z, d, 2, g if z == 16 else w)
save("fog")

for i in range(5):
    box(2 + 2 * i, 4 + 2 * i, 20 - 4 * i, 2, a if i else w)
    for x in (2 + i * 2, 20 - i * 2):
        box(x, 4 + i * 2, 2, 3, p)
for i in range(3):
    box(5 + i * 2, 16 - 2 * i, 14 - i * 4, 2 + 4 * i, w)
box(9, 14, 6, 6, a)
box(10, 14, 2, 2, p)
save("fov")

for i in range(4):
    box(2 + 2 * i, 10 - 2 * i, 20 - 4 * i, 4 + 4 * i, w)
disc(7, 7, 10, p)
box(9, 9, 6, 6, a)
box(10, 8, 3, 3, w)
save("freelook")

tile(4, 8, 14, 13, violet, pink, plum)
box(7, 6, 8, 3, violet)
box(8, 14, 6, 7, k)
for i in range(5):
    box(4 + 2 * i, 16 - 2 * i, 2, 3, pink)
star(18, 6, y)
save("glint_colorizer")

head(7, 3, r)
tile(6, 12, 12, 9, r, rose, red)
for x in (3, 17):
    tile(x, 11, 4, 8, r, rose, red)
box(9, 13, 6, 2, rose)
save("hit_color")

frame(4, 2, 16, 20, r)
tile(9, 5, 6, 6, g, w, b)
tile(8, 11, 8, 8, p, w, a)
box(2, 7, 20, 2, rose)
save("hitbox")


for x in (9, 15):
    tile(x, 2, 3, 6, wood, sand, umber)
box(16, 6, 4, 14, umber)
tile(8, 6, 9, 15, wood, sand, umber)
for i in range(5):
    box(8 - i, 7 + i, 6, 6, wood)
tile(2, 12, 7, 6, sand, w, wood)
box(3, 14, 2, 2, umber)
box(10, 8, 3, 3, k)
heart(12, 14)
save("horse_stats")

camera()
for x in (1, 20):
    box(x, 4, 3, 4, r)
    box(x, 16, 3, 4, r)
heart(7, 9)
save("hurt_cam")

for x in (3, 18):
    tile(x, 12, 3, 7, wood, sand, umber)
tile(2, 9, 20, 7, r, rose, red)
tile(2, 7, 7, 7, w, w, g)
box(2, 14, 20, 2, wood)
save("hypixel_bedwars")

for x, z in [(3, 6), (10, 3), (17, 6)]:
    tile(x, z, 4, 10, y, cream, gold)
tile(3, 11, 18, 9, y, cream, gold)
box(10, 12, 4, 5, red)
box(10, 12, 3, 3, r)
for x in (5, 16):
    box(x, 13, 3, 2, w)
save("hypixel_mod")

for i in (0, 4, 8):
    tile(3, 4 + i, 12, 6, y, cream, gold)
tile(13, 10, 9, 12, k, b, k)
for z in (12, 15, 18):
    box(15, z, 5, 2, w)
box(18, 12, 2, 8, w)
save("item_counter")

box(2, 19, 20, 2, green)
for x in (5, 10, 15):
    box(x, 17, 3, 3, m)
tile(4, 13, 16, 5, p, w, a)
box(10, 3, 4, 6, y)
for i in range(3):
    box(7 + 2 * i, 7 + 2 * i, 10 - 4 * i, 2, y)
save("item_physics")

gem(2, 3)
for i in range(6):
    box(14 + i, 14 + i, 3, 3, wood)
disc(7, 7, 12, g)
disc(9, 9, 8, k)
box(11, 11, 4, 4, p)
save("item_tracker")

for x, z in [(11, 2), (11, 18), (2, 11), (18, 11)]:
    box(x, z, 2 if x == 11 else 4, 4 if x == 11 else 2, y)
for x in (4, 17):
    for z in (4, 17):
        box(x, z, 3, 3, y)
disc(6, 6, 12, y)
box(8, 8, 8, 8, cream)
box(9, 9, 3, 3, w)
save("lighting")

tile(2, 6, 20, 11, green, m, "215554")
for x in (4, 10, 16):
    tile(x, 8, 4, 7, k, b, "111526")
for x in range(3, 21, 3):
    box(x, 17, 2, 3, y)
save("memory")

tile(3, 4, 18, 16, b, w, k)
for i, c in enumerate([w, g, "8394ac"]):
    box(6, 7 + i * 4, 9, 2, c)
    box(15, 7 + i * 4, 3, 2, [g, "8394ac", b][i])
save("menu_blur")

for x, c, d in [(2, m, green), (11, p, a)]:
    for i in range(7):
        box(x + 2 * (3 - abs(3 - i)), 5 + 2 * i, 5, 2, d)
        box(x + 2 * (3 - abs(3 - i)), 4 + 2 * i, 4, 2, c)
save("momentum")

for x, z, c in [(5, 6, b), (2, 10, g), (4, 14, b)]:
    box(x, z, 12, 3, c)
    box(x + 5, z, 8, 3, p)
tile(12, 5, 10, 14, p, w, a)
box(14, 8, 3, 3, w)
save("motion_blur")

tile(8, 3, 8, 12, m, w, green)
for x in (5, 17):
    box(x, 10, 2, 6, g)
box(6, 15, 12, 2, g)
box(11, 16, 2, 4, g)
box(7, 19, 10, 2, w)
for z in (6, 10):
    box(8, z, 4, 2, green)
save("mumble_link")

for i in range(6):
    box(2 + i, 11 - i, 10 + i, 2 + i * 2, y)
box(7, 6, 14, 2, cream)
box(7, 16, 14, 2, gold)
box(6, 10, 3, 3, k)
box(12, 10, 7, 3, gold)
save("nametag")

tile(3, 5, 17, 16, violet, pink, plum)
tile(5, 15, 15, 5, w, w, b)
box(5, 6, 2, 9, plum)
star(14, 9, p)
star(19, 5, y)
save("neu")

head(7, 10)
tile(5, 4, 14, 8, b, g, k)
box(2, 9, 20, 3, k)
box(6, 13, 12, 4, k)
for x in (8, 14):
    box(x, 14, 2, 2, w)
save("nick_hider")

for i in range(9):
    box(4 + i, 4 + i, 4, 4, b)
for i in range(7):
    box(5 + i, 4 + i, 2, 2, w)
for i in range(7):
    box(10 + i, 16 - i, 3, 2, y)
for i in range(5):
    box(14 + i, 14 + i, 3, 3, wood)
box(15, 3, 7, 2, p)
for i in range(4):
    box(20 - 2 * i, 5 + i * 2, 2, 2, p)
save("one_seven_visuals")

chest(3, 5)
save("pack_display")

tile(2, 4, 9, 6, y, cream, gold)
tile(2, 7, 20, 13, y, cream, gold)
for i, c in enumerate([r, p, m]):
    box(5 + i * 5, 9, 4, 7, c)
tile(2, 12, 20, 9, wood, sand, umber)
box(9, 14, 6, 2, cream)
save("pack_organizer")

star(8, 9, y)
star(17, 16, p)
star(18, 5, pink)
box(4, 17, 3, 3, m)
save("particle_changer")

disc(3, 2, 16, green)
disc(5, 4, 12, w)
box(10, 5, 2, 6, k)
box(10, 9, 5, 2, k)
tile(3, 13, 18, 7, m, w, green)
for x in (3, 17):
    box(x, 18, 4, 4, green)
box(6, 14, 2, 5, k)
box(5, 16, 5, 2, k)
box(14, 16, 2, 2, a)
box(17, 14, 2, 2, red)
save("playtime")

bottle(r, red)
save("potion_effects")

for i in range(16):
    for x, c, d in [(3 + i, p, a), (18 - i, r, red)]:
        box(x, 3 + i, 3, 3, d if i < 11 else umber)
        box(x, 3 + i, 2, 2, c if i < 11 else wood)
for i in range(7):
    for x in (3 + i, 19 - i):
        box(x, 11 + i, 2, 2, y)
box(3, 3, 3, 2, w)
box(18, 3, 3, 2, w)
save("pvp_info")

for i in range(5):
    box(10 - i, 2 + 2 * i, 7, 2, y)
box(5, 10, 14, 3, cream)
for i in range(5):
    box(10 - i, 12 + 2 * i, 7 - i, 2, y)
save("quickplay")

tile(2, 7, 15, 12, g, w, b)
for i in range(3):
    box(16 + 2 * i, 10 - i, 2, 6 + i * 2, g)
disc(3, 3, 8, k)
disc(11, 3, 8, k)
for x in (5, 13):
    box(x, 5, 4, 4, w)
box(6, 12, 5, 4, r)
save("replaymod")

for i in range(7):
    box(3 + i, 18 - i, 3, 3, w)
box(2, 17, 3, 5, g)
box(3, 19, 5, 3, g)
disc(7, 3, 14, umber)
tile(9, 4, 11, 10, "d98553", sand, wood)
box(7, 10, 9, 5, "d98553")
box(11, 6, 5, 2, cream)
save("saturation")

disc(2, 4, 16, green)
disc(4, 6, 12, m)
box(6, 8, 4, 3, w)
box(14, 12, 4, 10, gold)
box(11, 15, 10, 4, gold)
box(14, 11, 4, 10, y)
box(11, 14, 10, 4, y)
save("sba")

camera()
save("screenshot")

tile(3, 4, 18, 16, plum, pink, violet)
for i, d in enumerate([8, 6, 8]):
    box(5, 7 + i * 4, d, 2, w)
box(15, 6, 4, 11, k)
tile(15, 9, 4, 6, p, w, a)
save("scrollable_tooltips")

for z in (3, 10):
    tile(3, z, 18, 6, b, w, k)
    box(5, z + 2, 3, 2, m)
    box(11, z + 2, 7, 2, g)
box(11, 16, 2, 4, g)
box(4, 19, 16, 2, g)
box(10, 18, 4, 4, p)
save("server_address")

tile(2, 4, 20, 16, p, w, a)
disc(12, 6, 8, cream)
for i in range(5):
    box(3, 15 - i * 2, 10 - i * 2, 2, green)
    box(11 - 2 * i, 15 - i, 4, 2, m)
box(3, 16, 18, 2, a)
star(18, 6, y)
save("shader_pack_display")

bottle(violet, plum)
star(18, 7, y)
star(5, 16, p)
save("shiny_pots")

tile(3, 4, 18, 16, violet, pink, plum)
box(3, 10, 18, 6, plum)
tile(7, 9, 10, 7, cream, w, gold)
for x in (8, 13):
    box(x, 11, 3, 3, k)
save("shulker_preview")

for i in range(4):
    box(3 + i * 2, 12 + i * 2, 18 - 4 * i, 3, wood if i < 2 else umber)
tile(2, 10, 20, 5, "81d24b", "b5f372", green)
box(9, 5, 3, 6, umber)
tile(5, 3, 11, 6, m, "cdffbb", green)
box(17, 5, 4, 3, w)
save("skyblock")

head(4, 10)
box(4, 13, 4, 5, umber)
box(11, 14, 3, 2, k)
box(5, 5, 14, 3, p)
for i in range(3):
    box(15 + i * 2, 2 + i * 2, 3, 9 - i * 4 if i < 2 else 2, p)
save("snaplook")

tile(2, 9, 6, 7, g, w, b)
for i in range(4):
    box(6 + 2 * i, 8 - 2 * i, 2, 9 + 4 * i, p if i < 3 else a)
for x, z, h in [(15, 9, 7), (19, 6, 13)]:
    box(x, z, 2, h, m)
    for j in (z - 1, z + h - 1):
        box(x - 1, j, 2, 2, m)
save("sound_changer")

tile(9, 2, 6, 5, g, w, b)
tile(17, 5, 4, 5, r, rose, red)
disc(4, 6, 16, b)
disc(4, 5, 16, g)
disc(6, 7, 12, k)
box(11, 8, 2, 6, r)
box(10, 12, 4, 3, w)
save("stopwatch")

tile(3, 3, 18, 18, k, g, b)
for i, c in enumerate([p, m, r]):
    box(5, 5 + 5 * i, 4, 4, c)
    box(11, 6 + 5 * i, 8, 2, w)
save("tab")

for x, c, d in [(3, p, a), (13, m, green)]:
    tile(x, 5, 8, 8, c, w, d)
    tile(x - 1, 14, 10, 6, c, w, d)
    for j in (1, 5):
        box(x + j, 8, 2, 2, k)
save("team_view")

tile(2, 6, 20, 9, y, cream, gold)
for x in (5, 10, 15):
    box(x, 9, 4, 3, cream)
for x in (3, 19):
    box(x, 3, 2, 2, w)
box(6, 17, 12, 2, w)
save("titles")

tile(3, 6, 18, 15, r, rose, red)
for x in (6, 11, 16):
    box(x, 7, 2, 12, red)
box(3, 10, 18, 7, w)
for z in (10, 13, 16):
    box(9, z, 6, 1, k)
box(13, 10, 2, 4, k)
box(9, 13, 2, 4, k)
box(11, 3, 5, 3, b)
star(18, 5, y)
save("tnt_countdown")

head(11, 5)
for i in range(4):
    box(9 - 2 * i, 10 + i, 6, 5, p)
tile(3, 15, 10, 4, b, g, k)
box(10, 18, 3, 4, a)
box(3, 19, 5, 3, a)
box(14, 14, 4, 5, wood)
box(4, 3, 3, 5, m)
for i in range(2):
    box(2 + i * 2, 6 + i * 2, 8 - 4 * i, 2, m)
save("toggle_sneak")

box(11, 3, 3, 6, umber)
tile(14, 2, 6, 5, m, w, green)
disc(3, 6, 14, gold)
disc(7, 6, 14, gold)
tile(4, 8, 16, 11, y, cream, gold)
box(7, 18, 10, 3, gold)
heart(7, 10)
save("uhc_overlay")

box(5, 20, 14, 2, b)
disc(5, 2, 14, red)
disc(6, 2, 12, r)
for i in range(4):
    box(7 + i, 12 + i * 2, 10 - 2 * i, 2, r)
box(9, 6, 6, 5, w)
save("waypoints")

disc(12, 2, 10, y)
cloud(2, 5)
for x in (5, 11, 17):
    box(x, 14, 2, 4, p)
    box(x - 1, 17, 2, 3, a)
save("weather_changer")

frame(7, 3, 14, 14, a)
for i in range(5):
    for x in (3, 15):
        for z in (7, 19):
            box(x + i, z - i, 2, 2, w)
frame(3, 7, 14, 14, p)
for x in (2, 14):
    for z in (6, 18):
        box(x, z, 4, 4, y)
save("worldedit_cui")

for i in range(7):
    box(12 + i, 12 + i, 4, 4, wood)
disc(2, 2, 16, g)
disc(4, 4, 12, a)
box(6, 6, 8, 8, p)
box(7, 7, 4, 3, w)
save("zoom")

disc(7, 3, 10, g)
tile(5, 14, 14, 7, p, w, a)
for x in (3, 18):
    tile(x, 16, 3, 5, p, w, a)
save("profile_default")

# Our own mods, named by their Weave mod id
# Someone behind a wall, seen by their outline
for x, z, wide in [(3, 4, 8), (12, 4, 9), (3, 9, 4), (8, 9, 8), (17, 9, 4), (3, 14, 8), (12, 14, 9), (3, 19, 4), (8, 19, 8), (17, 19, 4)]:
    tile(x, z, wide, 4 if z < 19 else 3, "76829a", g, "4a566e")
for x, z, wide, high in [(8, 4, 8, 7), (6, 10, 12, 7), (8, 16, 8, 6)]:
    box(x, z, wide, high, m)
for x, z, wide, high in [(9, 5, 6, 5), (7, 11, 10, 5), (9, 15, 6, 6)]:
    box(x, z, wide, high, k)
save("atw-outlines")

# The green square on the nearest part of a player
head(7, 3)
tile(5, 13, 14, 8, p, w, a)
for x, z, wide, high in [(11, 8, 8, 2), (11, 14, 8, 2), (11, 8, 2, 8), (17, 8, 2, 8)]:
    box(x, z, wide, high, m)
box(14, 11, 2, 2, w)
save("atw-aim")

# An arrow's way through the air
for x, z in [(3, 14), (5, 10), (8, 7), (12, 5), (16, 7)]:
    box(x, z, 2, 2, y)
box(17, 9, 3, 7, y)
for i in range(3):
    box(15 + i, 15 + i, 7 - 2 * i, 1, y)
box(18, 9, 1, 6, w)
box(14, 19, 8, 2, r)
box(2, 17, 5, 4, wood)
box(2, 17, 5, 1, sand)
save("atw-paths")

# A bed and a warning over it
tile(2, 15, 20, 5, r, "ffb3af", "9b324d")
box(2, 15, 6, 3, w)
box(3, 20, 2, 2, wood)
box(19, 20, 2, 2, wood)
for i in range(5):
    box(11 - i, 2 + 2 * i, 2 + 2 * i, 2, y)
box(11, 5, 2, 4, k)
box(11, 10, 2, 1, k)
save("atw-alerts")

head(7, 12)
tile(2, 3, 20, 7, k, b, k)
star(6, 6, y)
for x in (12, 15, 18):
    box(x, 5, 2, 3, p)
save("atw-levelhead")

tile(2, 14, 11, 7, "8c5040", "c28b65", umber)
box(2, 12, 11, 3, m)
box(2, 12, 11, 1, "cdffbb")
tile(5, 3, 5, 8, p, w, a)
box(8, 9, 5, 3, a)
for z in (3, 7, 11, 15, 19):
    box(16, z, 3, 3, r)
save("atw-safe-walk")

for i in range(6):
    box(11 - i, 3 + i, 2 + 2 * i, 1, m)
box(9, 9, 6, 5, m)
box(9, 9, 2, 5, "cdffbb")
for i in range(4):
    box(3 + i * 5, 20 - i, 4, 2 + i, [r, y, p, m][i])
box(9, 14, 6, 2, green)
save("atw-render-boost")

tile(6, 3, 12, 18, g, w, b)
box(6, 3, 12, 7, w)
box(11, 3, 2, 7, b)
box(10, 5, 4, 5, k)
box(11, 6, 2, 3, p)
save("rawinput")

for i in range(9):
    box(11 + i, 12 - i, 3, 3, g)
    box(11 + i, 12 - i, 2, 1, w)
for i in range(5):
    box(8 + i, 11 + i, 3, 2, y)
for i in range(4):
    box(4 + i, 19 - i, 3, 3, wood)
for i, z in enumerate((4, 8)):
    box(3, z, 6 - 2 * i, 2, p)
save("nohitdelay")

for i in range(2):
    tile(2 + 5 * i, 16 - 4 * i, 4, 5 + 4 * i, m, "cdffbb", "318272")
for i in range(5):
    box(17 - i, 2 + 2 * i, 5, 2, y)
box(13, 10, 9, 2, "ffe89a")
for i in range(4):
    box(17 - i, 12 + 2 * i, 4 - i // 2, 2, y)
box(13, 20, 2, 1, "e08a2c")
save("atw-feel")

for x in (3, 17):
    tile(x, 11, 4, 8, p, w, a)
box(5, 4, 14, 2, g)
box(3, 6, 3, 5, g)
box(18, 6, 3, 5, b)
box(6, 4, 12, 1, w)
box(10, 11, 2, 7, m)
box(12, 11, 3, 2, m)
box(8, 16, 4, 3, m)
save("atw-audio-follow")

tile(3, 3, 18, 18, "4779d8", "76a5ff", "2f4876")
for i in range(6):
    box(11 - i, 5 + 2 * i, 2, 3, w)
    box(12 + i, 5 + 2 * i, 2, 3, w)
box(8, 12, 8, 2, w)
save("atw-rebrand")

# Lunar's mods that only newer versions have. Shapes that are not boxes are maps: one letter per pixel.
INK = dict(
    w=w, g=g, b=b, k=k, p=p, a=a, r=r, R=red, o=rose, y=y, Y=gold, c=cream, m=m, M="cdffbb", G=green, v=violet, V=plum, i=pink,
    t=wood, u=umber, s=sand, l="4779d8", L="76a5ff", D="2f4876", e="81d24b", E="569a37", h="b5f372", d="975136", n="8394ac",
)


def art(x, z, *rows):
    for j, row in enumerate(rows):
        for i, letter in enumerate(row):
            if letter != ".":
                box(x + i, z + j, 1, 1, INK[letter])


def lift():
    """What is drawn so far, to lay something with an outline of its own over it."""
    below = im.copy()
    start()
    return below


def onto(below):
    global im, draw
    im = Image.alpha_composite(below, outlined(im))
    draw = ImageDraw.Draw(im)


def creeper(x, z, c, l, d):
    tile(x, z, 10, 10, c, l, d)
    for j in (2, 6):
        box(x + j, z + 2, 2, 2, k)
    box(x + 4, z + 4, 2, 3, k)
    box(x + 3, z + 5, 4, 2, k)
    for j in (3, 6):
        box(x + j, z + 7, 1, 1, k)


# The line of words above the hotbar
for x, d in [(3, 5), (9, 3), (13, 8)]:
    box(x, 5, d, 3, y)
    box(x, 5, d, 1, cream)
tile(2, 11, 20, 9, g, w, b)
for x in (4, 10, 16):
    box(x, 13, 4, 4, k)
box(5, 14, 2, 2, p)
box(17, 14, 2, 2, r)
save("action_bar")

box(10, 3, 4, 12, w)
box(6, 7, 12, 4, w)
box(10, 14, 4, 1, g)
box(6, 10, 4, 1, g)
box(14, 10, 4, 1, g)
tile(3, 18, 18, 3, b, g, k)
box(3, 18, 11, 3, y)
box(3, 18, 11, 1, cream)
save("attack_indicator")

tile(2, 4, 20, 16, k, b, "111526")
for x in (5, 13):
    art(x, 7, ".wwww.", "wwwwww", "ww..gg", "ww....", "ww....", "ww..ww", "gwwwwg", ".gggg.")
box(5, 17, 14, 1, p)
save("audio_subtitles")

tile(2, 3, 20, 14, w, w, g)
box(5, 17, 4, 2, g)
box(5, 19, 2, 2, g)
art(7, 4, "....yyyyy", "...yyyyy.", "..yyyyy..", ".yyyyyyyy", "YYYyyyyY.", "...yyyY..", "..yyyY...", "..yyY....", ".yyY.....", ".yY......")
save("auto_text_actions")

for z, h, c in [(3, 4, "2f4876"), (7, 4, plum), (11, 4, violet), (15, 3, "ff9ec0"), (18, 3, "ffc48a")]:
    box(2, z, 20, h, c)
box(2, 3, 20, 1, "76a5ff")
box(2, 3, 1, 18, "76a5ff")
box(2, 19, 20, 2, gold)
art(13, 5, "..cccc..", ".ccc....", "ccc.....", "ccc.....", "ccc....c", "cccc..cc", ".cccccc.", "..cccc..")
for x, z in [(5, 6), (9, 9), (19, 7)]:
    box(x, z, 2, 2, w)
box(4, 15, 9, 2, w)
box(6, 13, 5, 2, w)
save("custom_skies")

tile(2, 4, 20, 17, g, w, b)
tile(4, 5, 16, 12, w, w, g)
art(5, 7, "kkkkk..kkkkk", "kk.....kkkkk", "kkkk......kk", "kkkk....kkkk", "kk........kk", "kk.....kkkkk", "kk.....kkkkk")
save("f3_display")

tile(4, 6, 18, 12, b, g, k)
box(2, 4, 2, 17, w)
box(2, 19, 2, 2, g)
for x in (6, 14):
    disc(x, 8, 7, k)
    box(x + 2, 9, 3, 5, p)
    box(x + 1, 10, 5, 3, p)
    box(x + 3, 11, 1, 1, w)
for x in range(6, 14, 2):
    box(x, 18, 1, 2, y)
save("gpu_usage")

frame(2, 3, 20, 18, b)
box(2, 3, 20, 1, g)
tile(2, 11, 10, 10, p, w, a)
box(4, 14, 6, 1, w)
box(4, 16, 4, 1, w)
art(12, 5, "..yyyyyy", "....yyyy", ".....yyy", "....yyyy", "...yyy.y", "..yyy...", ".yyy....", "yyy.....")
save("gui_scale")

box(2, 3, 20, 4, y)
for i in range(4):
    for x in (4, 10, 16):
        box(x - i + 2, 3 + i, 3, 1, k)
box(2, 7, 20, 1, gold)
tile(3, 13, 8, 8, wood, sand, umber)
box(3, 13, 8, 3, "81d24b")
box(3, 13, 8, 1, "b5f372")
for i in range(4):
    box(16 - i, 10 + i, 2 + 2 * i, 1, w)
box(15, 14, 4, 7, w)
box(15, 20, 4, 1, g)
box(18, 14, 1, 7, g)
save("height_limit")

for x in (2, 16):
    frame(x, 4, 6, 7, gold)
tile(6, 3, 12, 9, y, cream, gold)
box(8, 11, 8, 3, y)
box(8, 13, 8, 1, gold)
box(8, 5, 2, 5, w)
box(11, 14, 2, 3, gold)
tile(7, 17, 10, 4, "8c5040", wood, umber)
save("hypixel_stats")

tile(2, 3, 20, 18, g, w, b)
for i in range(3):
    for j in range(3):
        box(4 + 6 * i, 5 + 5 * j, 4, 4, b if (i, j) not in ((0, 0), (2, 0), (1, 1)) else k)
box(4, 5, 4, 4, p)
box(4, 5, 2, 2, w)
box(16, 5, 4, 4, y)
box(16, 5, 4, 1, cream)
box(10, 10, 4, 4, r)
box(10, 10, 2, 1, rose)
save("inventory_mod")

art(3, 3, "....wwwwwww......", "...wppppppppp.tt.", "...aaaaapppppttu.", ".........ppppptu.", ".........tuppppp.", "........ttu.pppp.", ".......ttu..apppp", "......ttu....appp", ".....ttu.....appp", "....ttu......appp", "...ttu.......appp", "..ttu.........app", ".ttu..........ap.", "ttu..............", "tu...............")
star(13, 18, pink)
save("item_customizer")

tile(2, 4, 13, 10, w, w, g)
tile(4, 13, 9, 5, w, w, g)
for x in (4, 10):
    box(x, 8, 3, 4, k)
box(8, 11, 1, 2, k)
for x in (6, 8, 10):
    box(x, 15, 1, 3, k)
box(17, 7, 2, 11, m)
box(19, 7, 3, 2, m)
box(20, 9, 2, 3, m)
tile(14, 16, 5, 4, m, "cdffbb", green)
save("kill_sounds")

# A straw target pushed back
box(15, 17, 3, 4, umber)
box(12, 20, 9, 1, umber)
tile(13, 10, 7, 8, y, cream, gold)
box(11, 11, 11, 2, wood)
box(11, 11, 11, 1, sand)
head(12, 2)
art(2, 6, "....r....", "....rr...", "....rrr..", "oooorrrr.", "rrrrrrrrr", "RRRRrrrR.", "....rrR..", "....rR...", "....R....")
save("knockback_trainer")

for i in range(2):
    for j in range(2):
        tile(2 + 10 * i, 2 + 10 * j, 10, 10, b, g, k)
for x, z in [(2, 2), (12, 12), (2, 12)]:
    art(x + 2, z + 2, "rr..rr", "rrrrrr", ".rrrr.", "rrrrrr", "rr..rr")
box(14, 4, 6, 5, y)
box(14, 4, 6, 1, cream)
box(16, 5, 2, 3, w)
save("light_overlay")

tile(2, 14, 20, 6, "81d24b", "b5f372", green)
for x in (7, 12, 17):
    box(x, 15, 1, 4, "569a37")
for x, z, c, l, d in [(3, 6, r, rose, red), (10, 4, p, w, a), (17, 6, y, cream, gold)]:
    tile(x, z, 4, 5, c, l, d)
    box(x + 1, z + 5, 2, 2, c)
save("locator_bar")

for i in range(5):
    box(11 - 2 * i, 2 + 2 * i, 2 + 4 * i, 2, y)
    box(11 - 2 * i, 20 - 2 * i, 2 + 4 * i, 2, gold if i < 2 else y)
    box(11 - 2 * i, 2 + 2 * i, 2, 2, cream)
box(11, 6, 2, 7, k)
box(11, 15, 2, 2, k)
save("markers")

tile(2, 3, 20, 17, k, b, "111526")
for i in range(5):
    box(9 + i, 6 + i // 2 + (i % 2) * 0, 1, 9 - 2 * (i // 2) - (i % 2) * 0, w)
play(9, 5, w)
box(4, 16, 16, 2, b)
box(4, 16, 9, 2, m)
box(12, 15, 2, 4, w)
save("media_player")

# A pig and its piglet
tile(2, 3, 13, 13, "ff9ec0", "ffd3e2", "c75f8a")
for x in (3, 11):
    box(x, 7, 3, 2, w)
    box(x + (0 if x == 11 else 1), 7, 2, 2, k)
tile(6, 10, 5, 4, "e07aa2", "ff9ec0", "c75f8a")
for x in (7, 9):
    box(x, 11, 1, 2, umber)
tile(14, 13, 8, 8, "ff9ec0", "ffd3e2", "c75f8a")
for x in (15, 20):
    box(x, 15, 1, 2, k)
box(17, 17, 3, 2, "c75f8a")
save("mob_size")

# Fire over the screen
tile(2, 3, 20, 18, a, p, k)
art(3, 8, "....y............y", "....y.....y......y", ".y..yy....yy.....y", ".yy.yyy..yyy.y..yy", "yyy.yyyyyyyy.yy.yy", "yyyyyycyyyyyyyyyyy", "yycyyccyyccyyycyyc", "yccyccccccccyccccc", "ccccccwwccccccwwcc", "cwwcwwwwwcwwcwwwww")
box(2, 18, 20, 1, gold)
save("overlay_mod")

tile(6, 2, 5, 4, wood, sand, umber)
tile(5, 6, 7, 3, g, w, b)
tile(2, 9, 13, 11, g, w, b)
box(4, 10, 9, 8, m)
box(4, 16, 9, 2, green)
box(5, 11, 2, 3, w)
tile(12, 11, 10, 10, k, b, k)
art(14, 13, "wwwwww", "wwwwww", "....ww", ".wwwww", "....ww", "wwwwww", "wwwwww")
save("potion_counter")

for i in range(5):
    box(12 + i, 6 - i, 2, 2, g)
box(16, 1, 3, 2, r)
tile(2, 7, 20, 14, "8c5040", wood, umber)
disc(4, 10, 8, k)
disc(5, 11, 6, g)
box(7, 13, 2, 2, b)
box(14, 10, 6, 3, cream)
box(16, 10, 1, 3, r)
for x in (14, 18):
    box(x, 15, 2, 2, y)
save("radio")

for x in (2, 11):
    for i in range(5):
        box(x + 2 * i, 11 - 2 * i, 2, 3 + 4 * i, p)
        box(x + 2 * i, 11 - 2 * i, 2, 1, w)
        box(x + 2 * i, 13 + 2 * i, 2, 1, a)
save("rewind")

tile(2, 4, 20, 16, k, g, "111526")
box(2, 4, 20, 3, g)
box(2, 4, 20, 1, w)
box(4, 5, 2, 1, r)
box(7, 5, 2, 1, y)
art(5, 10, "mm....", ".mm...", "..mm..", "..mm..", ".mm...", "mm....")
box(12, 14, 6, 2, w)
save("server_command_config")

tile(4, 3, 16, 12, "4779d8", "76a5ff", "4779d8")
for i in range(4):
    box(4 + 2 * i, 15 + 2 * i if i < 3 else 20, 16 - 4 * i, 2 if i < 3 else 1, "4779d8" if i < 1 else "2f4876")
box(4, 13, 1, 4, "76a5ff")
box(19, 4, 1, 13, "2f4876")
box(11, 4, 2, 15, w)
box(5, 8, 14, 2, w)
box(11, 17, 2, 3, g)
save("shields")

disc(4, 2, 16, w)
box(4, 9, 16, 10, w)
for x in (4, 10, 16):
    box(x, 19, 4, 2, w)
    box(x, 20, 4, 1, g)
box(18, 8, 2, 12, g)
for x in (7, 13):
    box(x, 8, 3, 4, a)
    box(x, 8, 2, 2, p)
box(10, 14, 3, 2, k)
save("speclook")

tile(3, 4, 18, 17, y, cream, gold)
box(15, 15, 6, 6, gold)
draw.rectangle((18, 18, 20, 20), fill=(0, 0, 0, 0))
draw.rectangle((19, 17, 20, 17), fill=(0, 0, 0, 0))
draw.rectangle((17, 19, 17, 20), fill=(0, 0, 0, 0))
for z, d in [(9, 12), (12, 12), (15, 8)]:
    box(6, z, d, 1, "8c5040")
tile(10, 2, 4, 5, r, rose, red)
save("sticky_notes")

box(5, 2, 5, 8, "4779d8")
box(14, 2, 5, 8, "4779d8")
box(5, 2, 2, 8, "76a5ff")
box(17, 2, 2, 8, "2f4876")
for i in range(3):
    box(7 + i, 7 + i, 10 - 2 * i, 2, "4779d8")
disc(5, 8, 14, gold)
disc(5, 7, 14, y)
box(9, 8, 5, 1, cream)
box(11, 10, 3, 8, w)
box(10, 11, 2, 2, w)
save("tier_tagger")

tile(2, 3, 20, 15, "2a1740", violet, violet)
box(21, 3, 1, 15, violet)
for i in range(3):
    box(4 + 6 * i, 6, 4, 4, plum)
box(4, 6, 4, 4, p)
box(4, 6, 2, 2, w)
box(10, 6, 4, 4, m)
box(10, 6, 2, 1, w)
box(4, 13, 7, 2, b)
art(12, 11, "w.......", "ww......", "www.....", "wwww....", "wwwww...", "wwwwww..", "wwwwwww.", "wwwwg...", "wg.wg...", "...gg...")
save("tooltip_preview")

tile(2, 11, 20, 4, gold, y, "8c5040")
tile(6, 2, 12, 10, y, cream, gold)
for x in (8, 14):
    box(x, 5, 2, 3, green)
    box(x, 5, 2, 1, m)
box(11, 7, 2, 3, gold)
tile(7, 12, 10, 6, y, cream, gold)
tile(9, 17, 6, 4, y, cream, gold)
box(11, 13, 2, 2, m)
save("totem_counter")

for i in range(14):
    box(3 + i, 16 - i, 4, 2, y)
    box(3 + i, 16 - i, 2, 1, cream)
box(3, 18, 19, 3, w)
box(3, 20, 19, 1, g)
for x, z, h in [(13, 9, 2), (15, 10, 2), (16, 12, 2), (17, 13, 4)]:
    box(x, z, 2, h, p)
save("view_angles")

tile(4, 13, 16, 8, "985a3c", "da9462", "60302a")
box(4, 13, 16, 3, "81d24b")
box(4, 13, 16, 1, "b5f372")
tile(5, 2, 14, 9, w, w, g)
box(10, 11, 4, 1, g)
art(9, 3, ".kkkk.", "kk..kk", "...kk.", "..kk..", "......", "..kk..")
save("waila")

# The Fabric mods every version starts with
# A speed gauge near its end
for i, (x, z, dx, dz, c) in enumerate([(2, 11, 4, 6, r), (3, 8, 4, 4, r), (5, 6, 4, 4, r), (7, 4, 10, 4, y), (15, 6, 4, 4, m), (17, 8, 4, 4, m), (18, 11, 4, 6, m)]):
    box(x, z, dx, dz, c)
box(7, 4, 10, 1, cream)
box(2, 11, 1, 6, rose)
box(6, 10, 12, 7, k)
box(8, 8, 8, 9, k)
for i in range(6):
    box(11 + i, 14 - i, 2, 2, w)
box(10, 14, 4, 3, w)
tile(2, 17, 20, 4, g, w, b)
save("sodium")

for x, z, dx, dz in [(9, 2, 6, 20), (2, 9, 20, 6), (4, 4, 5, 5), (15, 4, 5, 5), (4, 15, 5, 5), (15, 15, 5, 5)]:
    box(x, z, dx, dz, g)
disc(4, 4, 16, g)
for x, z, dx in [(9, 2, 6), (4, 4, 5), (15, 4, 5), (2, 9, 2), (20, 9, 2)]:
    box(x, z, dx, 1, w)
for x, z, dx in [(9, 21, 6), (4, 19, 5), (15, 19, 5), (2, 14, 2), (20, 14, 2)]:
    box(x, z, dx, 1, b)
disc(6, 6, 12, k)
art(8, 7, "...pppp.", "..pppp..", ".pppp...", "ppppppp.", "...ppp..", "..ppp...", "..pp....", ".pp.....", ".p......")
save("lithium")

for i in range(7):
    box(12 + i, 9 - i, 4, 3, wood)
    box(12 + i, 9 - i, 2, 1, sand)
art(7, 10, "..gggg..", ".gggggg.", ".bbggggg", "..bbbgg.")
art(4, 13, "..pppp..", ".pppppp.", ".pwpppa.", "pwppppa.", "ppppaa..", "aaaa....")
for z, d in [(5, 7), (9, 4)]:
    box(3, z, d, 2, y)
save("immediatelyfast")

for i in range(3):
    box(3 + 2 * i, 6 - 2 * i, 14 - 4 * i, 2 + 4 * i, w)
disc(6, 3, 8, p)
box(8, 5, 4, 4, a)
box(8, 4, 2, 2, w)
creeper(11, 8, "3f8f63", green, "215554")
tile(8, 13, 14, 8, g, w, b)
save("entityculling")

# A block without its hidden side
for i in range(5):
    box(11 - 2 * i, 2 + i, 2 + 4 * i, 1, m)
    box(3 + 2 * i, 7 + i, 18 - 4 * i, 1, m)
box(11, 2, 2, 1, "cdffbb")
for i in range(9):
    box(3 + i, 7 + (i + 1) // 2, 1, 10, green)
    box(3 + i, 15 + (i + 1) // 2, 1, 2, "215554")
for i in range(9):
    if i % 4 < 2:
        box(12 + i, 20 - (i + 1) // 2, 1, 2, g)
for z in (8, 12):
    box(20, z, 1, 2, g)
save("moreculling")

tile(2, 3, 20, 18, "4779d8", "76a5ff", "2f4876")
for z, x, c in [(6, 13, y), (11, 5, m), (16, 9, r)]:
    box(4, z + 1, 16, 1, "2f4876")
    box(x, z - 1, 4, 4, c)
    box(x, z - 1, 4, 1, w)
save("cloth-config")

for i in range(4):
    for x, z, dx, dz in [(2, 5 + 4 * i, 3, 2), (15, 5 + 4 * i, 4, 2), (4 + 3 * i, 2, 2, 3), (4 + 3 * i, 18, 2, 3)]:
        box(x, z, dx, dz, y)
tile(4, 4, 13, 15, violet, pink, plum)
tile(6, 7, 8, 8, k, b, k)
box(13, 19, 2, 2, "15151f")
below = lift()
box(15, 10, 4, 6, m)
box(15, 10, 1, 6, "cdffbb")
for i in range(5):
    box(12 + i, 16 + i, 10 - 2 * i, 1, m if i < 3 else green)
onto(below)
save("ferritecore")

for i in range(8):
    box(5 + i, 16 - i, 4, 4, g)
    box(5 + i, 16 - i, 2, 1, w)
disc(11, 2, 10, g)
box(14, 2, 4, 6, k)
art(2, 16, "wwww", "wggg", "gg.g", "gggg", ".bbb")
save("badoptimizations")

# The world, there and back
disc(2, 2, 16, "2f7bd0")
box(6, 2, 8, 1, p)
box(4, 4, 6, 5, m)
box(6, 9, 3, 2, m)
box(12, 3, 3, 4, m)
box(5, 13, 4, 3, m)
box(6, 16, 8, 2, "1c5aa0")
box(16, 13, 1, 1, "15151f")
below = lift()
for i in range(3):
    box(13 - i, 9 + i, 2 + 2 * i, 1, y)
    box(18 - i, 21 - i, 2 + 2 * i, 1, m)
box(13, 12, 2, 9, y)
box(13, 12, 1, 9, cream)
box(18, 11, 2, 8, m)
box(18, 11, 1, 8, "cdffbb")
onto(below)
save("krypton")

# A rocket
box(10, 2, 4, 2, r)
box(9, 4, 6, 2, r)
tile(8, 6, 8, 11, w, w, g)
box(14, 6, 2, 9, g)
box(10, 8, 4, 4, p)
box(10, 8, 2, 2, "cfe0ff")
for x, l in ((5, r), (16, red)):
    box(x, 13, 3, 5, l)
box(10, 17, 4, 2, y)
box(11, 19, 2, 2, cream)
save("modernfix")

box(10, 2, 4, 2, b)
tile(8, 4, 8, 3, b, g, k)
tile(6, 7, 12, 11, y, cream, gold)
box(8, 9, 8, 6, cream)
box(10, 10, 4, 4, w)
tile(6, 18, 12, 3, b, g, k)
for x in (6, 17):
    box(x, 7, 1, 11, b)
save("scalablelux")

# Night sky with a big star
tile(2, 3, 20, 18, "2f4876", "4779d8", k)
for i in range(4):
    box(11 - (i // 2), 5 + i, 2 + 2 * (i // 2), 1, y)
    box(11 - (i // 2), 18 - i, 2 + 2 * (i // 2), 1, y)
    box(5 + i, 11 - (i // 2), 1, 2 + 2 * (i // 2), y)
    box(18 - i, 11 - (i // 2), 1, 2 + 2 * (i // 2), y)
box(9, 9, 6, 6, y)
box(10, 10, 4, 4, w)
for x, z in [(4, 5), (18, 6), (5, 17), (17, 17)]:
    box(x, z, 2, 2, "76a5ff")
save("starlight")

# A torch
tile(10, 11, 4, 11, wood, sand, umber)
box(8, 5, 8, 6, y)
box(9, 3, 5, 9, y)
box(10, 2, 2, 2, y)
box(8, 10, 8, 1, gold)
box(10, 6, 4, 4, cream)
box(11, 7, 2, 3, w)
for x, z in [(4, 4), (18, 4), (3, 9), (19, 9)]:
    box(x, z, 2, 2, y)
save("phosphor")

# A power button
tile(2, 3, 20, 18, green, m, "215554")
for x, z, dx, dz in [(6, 9, 2, 6), (16, 9, 2, 6), (7, 7, 2, 3), (15, 7, 2, 3), (7, 14, 3, 2), (14, 14, 3, 2), (9, 16, 6, 2)]:
    box(x, z, dx, dz, w)
box(11, 5, 2, 7, w)
save("lazydfu")

# An open chest in a hurry
tile(8, 11, 14, 10, wood, sand, umber)
tile(8, 3, 14, 6, y, cream, gold)
box(9, 9, 12, 2, k)
box(10, 9, 10, 2, cream)
tile(13, 10, 4, 5, g, w, b)
for z, x in [(5, 3), (10, 2), (15, 4)]:
    box(x, z, 7 - x, 2, p)
save("betterblockentities")

# A bar of polished steel with a spark
for i in range(6):
    box(7 - i, 8 + 2 * i, 13, 2, w if i == 0 else "cfe0ff" if i < 3 else g)
    box(20 - i, 8 + 2 * i, 2, 2, b)
box(1, 20, 14, 2, b)
for i in range(4):
    box(9 - i, 11 + 2 * i, 3, 2, w)
box(17, 1, 2, 8, y)
box(14, 4, 8, 2, y)
box(16, 3, 4, 4, cream)
box(17, 4, 2, 2, w)
save("puremetal")

# Light through a prism
for i, c in enumerate([r, y, m, p, violet]):
    box(11, 7 + 2 * i, 5, 2, c)
    box(15, 8 + 2 * i, 4, 2, c)
    box(18, 9 + 2 * i, 4, 2, c)
box(1, 13, 6, 2, w)
for i in range(8):
    box(9 - i, 3 + 2 * i, 2 + 2 * i, 2, "76a5ff")
    box(9 - i, 3 + 2 * i, 2, 2, "cfe0ff")
box(2, 19, 16, 2, "4779d8")
box(8, 11, 3, 5, "cfe0ff")
save("iris")

# Plug and socket
tile(2, 8, 7, 9, y, cream, gold)
box(1, 11, 2, 3, gold)
for z in (9, 14):
    box(9, z, 4, 2, g)
    box(9, z, 4, 1, w)
tile(15, 7, 7, 11, p, w, a)
box(15, 9, 2, 2, k)
box(15, 14, 2, 2, k)
save("indium")

# Four blocks of glass, one frame
box(2, 3, 20, 18, "7fdcf7")
box(11, 5, 2, 14, "a6ecff")
box(4, 11, 16, 2, "a6ecff")
frame(2, 3, 20, 18, g)
box(2, 3, 20, 2, w)
box(2, 3, 2, 16, w)
box(2, 20, 20, 1, b)
for i in range(6):
    box(12 - i, 6 + i, 3, 1, w)
    box(17 - i, 11 + i, 2, 1, w)
save("continuity")

# One creeper, two skins
tile(3, 3, 9, 18, m, "cdffbb", green)
tile(12, 3, 9, 18, y, cream, gold)
box(12, 3, 1, 16, y)
for x in (5, 15):
    box(x, 7, 4, 4, k)
box(10, 11, 4, 5, k)
box(8, 13, 8, 4, k)
for x in (8, 14):
    box(x, 17, 2, 2, k)
save("entity_texture_features")

# For mods that have no picture here
tile(3, 7, 15, 14, "4779d8", "76a5ff", "2f4876")
box(8, 2, 6, 4, "4779d8")
box(8, 2, 6, 1, "76a5ff")
box(8, 2, 1, 4, "76a5ff")
box(9, 5, 4, 3, "4779d8")
box(18, 11, 4, 6, "4779d8")
box(18, 11, 4, 1, "76a5ff")
box(18, 16, 4, 1, "2f4876")
box(17, 12, 2, 4, "4779d8")
draw.rectangle((3, 12, 5, 15), fill=(0, 0, 0, 0))
draw.rectangle((9, 18, 12, 21), fill=(0, 0, 0, 0))
box(9, 17, 4, 1, "2f4876")
box(3, 11, 3, 1, "2f4876")
box(5, 9, 3, 2, "cfe0ff")
save("missing")


def write_icons():
    folder = Path(__file__).resolve().parents[1] / "res" / "mod-icons"
    folder.mkdir(parents=True, exist_ok=True)
    columns = 9
    rows = (len(sprites) + columns - 1) // columns
    sheet = Image.new("RGB", (columns * 144, rows * 120), "#37373C")
    labels = ImageDraw.Draw(sheet)
    for index, (name, icon) in enumerate(sorted(sprites.items())):
        icon.save(folder / (name + ".png"))
        x = index % columns * 144 + 72
        z = index // columns * 120
        large = icon.resize((96, 96), Image.Resampling.NEAREST)
        sheet.paste(large, (x - 48, z), large)
        labels.text((x, z + 102), name, fill="white", anchor="mm")
    sheet.save(folder / "sheet.png")


if __name__ == "__main__":
    write_icons()
