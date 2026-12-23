"""Draw one sprite for each big Minecraft version, in the style of the mod icons, and a review sheet with Pillow."""

from pathlib import Path

from PIL import Image, ImageDraw

import generate_mod_icons as mods

box, tile, save, start = mods.box, mods.tile, mods.save, mods.start
mods.sprites.clear()
start()


def rows(x, y, art, colors):
    """One letter for each pixel; a dot stays clear."""
    for j, line in enumerate(art):
        for i, c in enumerate(line):
            if c != ".":
                box(x + i, y + j, 1, 1, colors[c])


# 1.8.9: the sword everybody fought with
for i in range(12):
    box(7 + i, 14 - i, 4, 4, "165792")
for i in range(12):
    box(8 + i, 14 - i, 3, 3, "54dafe")
for i in range(12):
    box(8 + i, 14 - i, 2, 1, "ffffff")
    box(10 + i, 16 - i, 1, 1, "1c81c5")
for i in range(8):
    box(4 + i, 11 + i, 3, 2, "15657a")
    box(4 + i, 11 + i, 2, 1, "4cf9f1")
for i in range(4):
    box(3 + i, 19 - i, 3, 3, "7a3b25")
    box(4 + i, 19 - i, 1, 2, "ffbd41")
box(2, 19, 3, 3, "15657a")
box(2, 19, 2, 2, "4cf9f1")
save("1.8")

# 1.16: a portal to the Nether
tile(4, 2, 16, 20, "3a2a56", "6b4f96", "21173a")
for x, y in ((5, 7), (17, 12), (8, 3), (13, 19), (17, 5), (5, 16)):
    box(x, y, 2, 2, "55407c")
box(8, 6, 8, 12, "7a1fd0")
for x, y, h in ((8, 6, 5), (10, 10, 6), (12, 7, 4), (14, 12, 5), (9, 14, 3)):
    box(x, y, 1, h, "b45cff")
for x, y in ((11, 7), (13, 13), (9, 12), (14, 8)):
    box(x, y, 1, 2, "eec2ff")
save("1.16")

# 1.17: amethyst
rows(3, 2, [
    "........a.........",
    ".......aba........",
    ".......abb........",
    "......aabbc.......",
    "......aabbc.......",
    "..a...aabbc...a...",
    ".aab..aabbc..aab..",
    ".aabb.aabbc.aabbc.",
    ".aabbcaabbc.aabbc.",
    "..aabbaabbcaabbc..",
    "..aabbaabbcaabbc..",
    "...aabbabbcabbc...",
    "...aabbabbabbcc...",
    "....aabbbbabbc....",
    ".dddddddddddddddd.",
    "dddeddddeddddeddde",
    "eeeeeeeeeeeeeeeeee",
], {"a": "f3c8ff", "b": "b478f5", "c": "7038b8", "d": "5b5270", "e": "3a3349"})
save("1.17")

# 1.18: high mountains
rows(2, 3, [
    "............w.......",
    "...........wwb......",
    "...........wwbb.....",
    "....w.....wwwbb.....",
    "...wwb....wwwbbb....",
    "...wwbb..wwswbbb....",
    "..wwwbb..wsswsbbb...",
    "..wswsbb.sssssbbb...",
    ".wssssbbsssssssbbb..",
    ".sssssdssssssssddd..",
    ".ssssddssssssssdddd.",
    "sssssddsssssssddddd.",
    "ssssdddssssssdddddd.",
    "gggggggggggggggggggg",
    "hhhghhhhghhhhghhhghh",
    "tttttttttttttttttttt",
    "tttuttttutttttuttttu",
], {"w": "ffffff", "b": "acbcd0", "s": "8b96a8", "d": "61728e", "g": "8df06e", "h": "3fae4c", "t": "9a6238", "u": "7a4a2a"})
save("1.18")

# 1.19: the Warden
rows(2, 2, [
    "cc................cc",
    "bcc..............ccb",
    ".bcc............ccb.",
    ".bbc............cbb.",
    "..bb.dddddddddd.bb..",
    "..bbddddddddddddbb..",
    "...bdeeeeeeeeeedb...",
    "....deeeeeeeeeed....",
    "....deeeeeeeeeed....",
    "....deeeeeeeeeed....",
    "....dekkkkkkkked....",
    "....dkttttttttkd....",
    "....dkkkkkkkkkkd....",
    "...dddffffffffddd...",
    "..ddeeeeccceeeeedd..",
    "..deeeecwwceeeeeed..",
    "..deeeecwwceeeeeed..",
    "..dffffeccceeffffd..",
], {"c": "4cf9f1", "b": "15657a", "d": "1c4a5c", "e": "24687a", "f": "123544", "k": "0a1620", "t": "d8c9a0", "w": "ffffff"})
save("1.19")

# 1.20: a cherry tree
rows(2, 2, [
    ".......pppppp.......",
    ".....pwppppwpp......",
    "...pppppppppppppp...",
    "..pwpppppwpppppwpp..",
    ".pppppppppppppppppp.",
    ".ppwppqpppppwpqpppp.",
    "ppppppppqpppppppwppq",
    "pqppwpppppqpppqppppq",
    "qppppqpppwpppppppqpq",
    ".qqpppqqpppqqpppqqq.",
    "..qqqqq.tu.tuqqqq...",
    "....q...ttutu..q....",
    ".........ttu........",
    ".........ttu........",
    ".........ttu........",
    "........tttu........",
    "...gggggttuuggggg...",
    "..gghggggggghggggg..",
    "...hhhhhhhhhhhhhh...",
], {"p": "ffa9d6", "w": "ffe3f2", "q": "dd6fae", "t": "8a4f5c", "u": "5b303f", "g": "8df06e", "h": "3fae4c"})
save("1.20")

# 1.21: the mace
tile(5, 2, 14, 11, "7d8aa6", "d5dcea", "414b63")
box(3, 5, 2, 5, "acbcd0")
box(19, 5, 2, 5, "61728e")
for x in (7, 15):
    for y in (4, 8):
        box(x, y, 2, 2, "ffbd41")
box(10, 5, 4, 4, "54dafe")
box(10, 5, 4, 1, "ffffff")
box(10, 13, 4, 8, "3d7bd0")
box(10, 13, 1, 8, "8fc2ff")
box(13, 13, 1, 8, "23498a")
box(9, 20, 6, 2, "ffbd41")
box(9, 21, 6, 1, "b26831")
save("1.21")

# 26.1: small animals
rows(4, 3, [
    "....yyyyyyy.....",
    "...ylllyyyyy....",
    "...yllyyyyyy....",
    "...ykyyyykyy....",
    "...ykyyyykyo....",
    "...yyyrryyyo....",
    "...yyrrrryyo....",
    "...oyyrryyoo....",
    "....yyyyyyo...y.",
    "...yyyyyyyyyyyy.",
    "..yylyyyyyyyyyo.",
    "..yllyyoyyyyyyo.",
    "..yyyyyooyyyyo..",
    "...yyyyyoooyoo..",
    "....ooooooooo...",
    ".....r....r.....",
    ".....r....r.....",
    "....rrr..rrr....",
], {"y": "ffe04b", "l": "fff7b0", "o": "e09a2b", "k": "1d2336", "r": "ff8a2b"})
save("26.1")

# 26.2: a sulfur cube
tile(3, 4, 18, 17, "d8d43c", "fbf9a0", "8f8a20")
box(5, 6, 14, 11, "ece95a")
for x, y, w_, h_ in ((5, 6, 3, 2), (15, 14, 4, 3), (12, 6, 2, 1), (5, 14, 2, 2)):
    box(x, y, w_, h_, "c2bc2c")
for x in (7, 14):
    box(x, 9, 3, 4, "1d2336")
    box(x, 9, 1, 2, "ffffff")
box(10, 14, 4, 2, "8f3f2a")
box(6, 2, 3, 2, "fbf9a0")
box(16, 1, 2, 2, "fbf9a0")
save("26.2")

# 26.3: a camp in the woods
rows(2, 2, [
    "...n................",
    "...n.......o........",
    "..nmn.....oop.......",
    "..nmn.....oop.......",
    ".nnmnn...ooopp......",
    ".nmmmn...olopp......",
    "..nmn...oollopp.....",
    ".nnmnn..ololopp.....",
    ".nmmmn.oollkkopp....",
    "nnmmmnnololkkkpp....",
    "nmmmmmoollkkkkopp...",
    "...t..ololkkkkkpp...",
    "...t.oollkkkkkkopp..",
    "...t.ololkkkkkkkpp..",
    "...toollkkkkkkkkopp.",
    "ggggololkkkkkkkkkppg",
    "gghggggggggghggggggg",
    "hhhhhhhhhhhhhhhhhhhh",
], {"n": "6bef94", "m": "318272", "t": "7a4a2a", "o": "ff8f45", "l": "ffc27a", "p": "b2502b", "k": "3a1d1a", "g": "8df06e", "h": "3fae4c"})
save("26.3")

# 26.4: frost
for x, y, w_, h_ in ((11, 2, 2, 20), (2, 11, 20, 2)):
    box(x, y, w_, h_, "ffffff")
for i in range(7):
    for x, y in ((5 + i, 5 + i), (18 - i, 5 + i), (5 + i, 18 - i), (18 - i, 18 - i)):
        box(x, y, 1, 1, "ffffff")
        box(x, y + 1, 1, 1, "8fdcff")
for a, b, c, d in ((8, 4, 15, 4), (8, 19, 15, 19)):
    for x, y in ((a, b), (c, d)):
        box(x, y, 1, 1, "8fdcff")
for x, y in ((9, 5), (14, 5), (9, 18), (14, 18), (5, 9), (5, 14), (18, 9), (18, 14), (4, 8), (4, 15), (19, 8), (19, 15)):
    box(x, y, 1, 1, "8fdcff")
box(10, 10, 4, 4, "54dafe")
box(11, 11, 2, 2, "ffffff")
save("26.4")


def write_icons():
    folder = Path(__file__).resolve().parents[1] / "res" / "version-icons"
    folder.mkdir(parents=True, exist_ok=True)
    order = sorted(mods.sprites, key=lambda name: [int(part) for part in name.split(".")])
    sheet = Image.new("RGB", (6 * 220, 2 * 230), "#37373C")
    labels = ImageDraw.Draw(sheet)
    for index, name in enumerate(order):
        icon = mods.sprites[name]
        icon.save(folder / (name + ".png"))
        x, y = index % 6 * 220, index // 6 * 230
        large = icon.resize((168, 168), Image.Resampling.NEAREST)
        sheet.paste(large, (x + 8, y + 8), large)
        sheet.paste(icon, (x + 184, y + 8), icon)
        double = icon.resize((48, 48), Image.Resampling.NEAREST)
        sheet.paste(double, (x + 172, y + 120), double)
        labels.text((x + 92, y + 200), name, fill="white", anchor="mm")
    sheet.save(folder / "sheet.png")


if __name__ == "__main__":
    write_icons()
