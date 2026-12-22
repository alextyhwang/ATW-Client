"""How the ATW pack draws: its colors and shapes, applied to pictures it has never seen.

The pack knows two kinds of screens. "clear" ones (crafting table, furnace, anvil...) are thin gray lines on
nothing, so the world shows through; "solid" ones (inventory, chest) are near-black panels. Minecraft's own
screens use the same few grays for the same things everywhere, so a new screen is turned into either kind
by reading those grays: what is panel, what is the edge of a slot, what is an arrow.
"""
from functools import lru_cache

from PIL import Image

CLEAR = (0, 0, 0, 0)
BACK = (0x0E, 0x0E, 0x10, 120)           # behind the lines of a clear screen, or a block right in front hides them
LINE = (0x40, 0x40, 0x40, 255)
ARROW = (0x00, 0x4A, 0x7F, 255)
PANEL, WELL, LIGHT, DARK, WELL_EDGE, BLACK = ((r, g, b, 255) for r, g, b in (
    (0x1A, 0x1A, 0x1C), (0x0E, 0x0E, 0x10), (0x2B, 0x2B, 0x2D), (0x13, 0x13, 0x15), (0x12, 0x12, 0x14), (0x00, 0x00, 0x02)))
GLYPH = (0x6A, 0x6A, 0x72, 255)
BLUE = (0x19, 0x84, 0xFF, 255)
WHITE = (255, 255, 255, 255)

# Minecraft's grays: panel, slot, and the two edges of a slot or a panel.
V_PANEL, V_WELL, V_SHADE, V_LIGHT, V_LOW, V_BLACK = 0xC6, 0x8B, 0x37, 0xFF, 0x55, 0x00
SHADES = (0x37, 0x38)      # the crafter alone uses the second


@lru_cache(maxsize=None)
def gray(pixel):
    """The gray value of a pixel, or None for a color or nothing."""
    r, g, b, a = pixel
    return r if a and max(r, g, b) - min(r, g, b) <= 6 else None


def groups(picture, wanted):
    """Connected areas (4 neighbours) of the pixels for which wanted(pixel) holds."""
    width, height = picture.size
    good = {color for _, color in picture.getcolors(width * height) if wanted(color)}
    if not good:
        return []
    pixels = picture.load()
    left = {(x, y) for y in range(height) for x in range(width) if pixels[x, y] in good}
    found = []
    while left:
        stack, area = [left.pop()], []
        while stack:
            spot = x, y = stack.pop()
            area.append(spot)
            for near in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                if near in left:
                    left.remove(near)
                    stack.append(near)
        found.append(area)
    return found


def contour(area):
    """The outermost pixels of an area."""
    inside = set(area)
    return [(x, y) for x, y in area if not {(x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)} <= inside]


def frames(picture):
    """Pixels of a panel's own rim: near the outer black line or the end of the picture's content."""
    width, height = picture.size
    pixels, rim = picture.load(), set()
    empty = lambda x, y: not (0 <= x < width and 0 <= y < height) or not pixels[x, y][3]
    outer = {(x, y) for y in range(height) for x in range(width) if pixels[x, y][3] and gray(pixels[x, y]) == V_BLACK
             and any(empty(x + dx, y + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1))}
    for x, y in outer:
        for dx in range(-3, 4):
            for dy in range(-3, 4):
                rim.add((x + dx, y + dy))
    place = panel(picture, outer)
    if place:                                               # also where another part of the sheet touches the panel
        left, top, right, bottom = place
        rim |= {(x, y) for x in range(left, right + 1) for y in range(top, bottom + 1) if min(x - left, right - x, y - top, bottom - y) < 3}
        outer |= {(x, y) for x in range(left, right + 1) for y in range(top, bottom + 1) if min(x - left, right - x, y - top, bottom - y) == 0 and gray(pixels[x, y]) == V_BLACK}
    return outer, rim


def wells(source):
    """Every slot and sunken area as (x, y, width, height): a dark edge at the top and the left, both long enough."""
    pixels, (width, height) = source.load(), source.size
    shades = {color for _, color in source.getcolors(width * height) if color[3] and gray(color) in SHADES}
    dark = {(x, y) for y in range(height) for x in range(width) if pixels[x, y] in shades}
    found = []
    for x, y in sorted(dark):
        if (x - 1, y) in dark or (x, y - 1) in dark:
            continue
        right, down = 1, 1
        while (x + right, y) in dark:
            right += 1
        while (x, y + down) in dark:
            down += 1
        if right >= 9 and down >= 9 and x + 2 < width and y + 2 < height and gray(pixels[x + 2, y + 2]) != V_PANEL:
            found.append((x, y, right + 1, down + 1))
    return found


def screen(picture, clear=True, bare=False, known=None):
    """A whole container screen in the pack's look. bare leaves out the drawings between the slots; known names slots
    that pipes run into, as (x, y), so that they are not recognized."""
    source = picture.convert("RGBA")
    pixels, (width, height) = source.load(), source.size
    outer, rim = frames(source)
    slots = wells(source)
    if known:
        slots = [s for s in slots if s[1] > 75] + [(x, y, 18, 18) for x, y in known]
    result = Image.new("RGBA", source.size, CLEAR)
    out = result.load()
    # the hole behind the player or the horse is open in the pack
    holes = {spot for area in groups(source, lambda p: p == (0, 0, 0, 255)) if len(set(area) - outer) > 400 for spot in area} - outer
    covered = {(x, y) for left, top, w, h in slots for x in range(left, left + w) for y in range(top, top + h)}
    for y in range(height):
        for x in range(width):
            pixel, value = pixels[x, y], gray(pixels[x, y])
            if not pixel[3]:
                continue
            if clear:
                if (x, y) in covered:
                    if value is None and not earth(pixel):
                        out[x, y] = pixel
                    elif value is not None and 0x40 < value < 0x73:
                        out[x, y] = ARROW                  # the faint picture of what belongs into a slot
                elif value is None:
                    out[x, y] = CLEAR if bare else pixel
                elif (x, y) in outer:
                    out[x, y] = LINE
                elif bare or (x, y) in rim and value in (V_LIGHT, V_LOW, V_PANEL):
                    continue
                elif value in SHADES or value == V_LOW:
                    out[x, y] = LINE
                elif value not in (V_PANEL, V_WELL, V_LIGHT, V_BLACK):
                    out[x, y] = tone(value, True)
            elif value is None:
                out[x, y] = WELL if earth(pixel) else pixel
            elif (x, y) in holes:
                out[x, y] = CLEAR
            elif (x, y) in outer or value == V_BLACK:
                out[x, y] = BLACK[:3] + (pixel[3],)
            else:
                out[x, y] = {V_LIGHT: LIGHT, V_LOW: DARK, V_PANEL: PANEL, V_WELL: WELL, V_SHADE: WELL_EDGE}.get(value) or tone(value, False)
    if not bare:
        signs(source, result, clear, covered)
    if clear:
        square(result, source, outer)
        for area in groups(source, earth):
            if len(area) > 100 and area[0] not in covered:
                left, top = min(x for x, _ in area), min(y for _, y in area)
                slots.append((left, top, max(x for x, _ in area) - left + 1, max(y for _, y in area) - top + 1))
        ends = {(left + w, y) for left, top, w, h in slots for y in range(top, top + h)}
        floors = {(x, top + h) for left, top, w, h in slots for x in range(left, left + w)}
        for left, top, w, h in slots:
            for y in range(top, top + h):
                out[left + w - 1, y] = LINE
                if (left, top + h // 2) not in ends:
                    out[left, y] = LINE
            for x in range(left, left + w):
                out[x, top + h - 1] = LINE
                if (left + w // 2, top) not in floors:
                    out[x, top] = LINE
    return result


def panel(source, outer):
    """Left, top, right and bottom of the screen itself, read from its black rim. None when there is no such rim.
    Other parts of the sheet may touch it, so past the first line it only counts that a pixel is black."""
    pixels, (width, height) = source.load(), source.size
    black = lambda x, y: x < width and y < height and pixels[x, y][3] > 0 and gray(pixels[x, y]) == V_BLACK
    top = min((y for x, y in outer if x < 20), default=None)
    if top is None or not black(40, top):
        return None
    left = min((x for x, y in outer if y == top + 40), default=0)
    end, low = 40, top + 40
    while black(end + 1, top):
        end += 1
    while black(left, low + 1):
        low += 1
    right = next((x for x in range(end, end + 8) if black(x, top + 40)), None)
    bottom = next((y for y in range(low, low + 8) if black(40, y)), None)
    return None if right is None or bottom is None or bottom - top < 60 else (left, top, right, bottom)


def backed(made, source):
    """The clear screen with its dark ground."""
    source = source.convert("RGBA")
    place = panel(source, frames(source)[0])
    if place:
        left, top, right, bottom = place
        out = made.load()
        for y in range(top, bottom + 1):
            for x in range(left, right + 1):
                if not out[x, y][3]:
                    out[x, y] = BACK
    return made


def square(result, source, outer):
    """The pack's clear screens have a plain rectangle around them."""
    place = panel(source, outer)
    if place is None:
        return
    left, top, right, bottom = place
    out = result.load()
    for x, y in outer:
        if left <= x <= right and top <= y <= bottom:
            out[x, y] = CLEAR
    for x in range(left, right + 1):
        out[x, top] = out[x, bottom] = LINE
    for y in range(top, bottom + 1):
        out[left, y] = out[right, y] = LINE


def earth(pixel):
    """The brown ground behind patterns and recipes."""
    r, g, b, a = pixel
    return a and r > b and max(r, g, b) < 0x80 and 8 < r - b < 50 and abs(r - g) < 24


def tone(value, clear):
    """Any other gray: light parts become visible lines, dark ones step back."""
    if clear:
        return LINE if value < 0xB0 else CLEAR
    level = 0x12 + value * 0x50 // 255
    return level, level, level + 2, 255


def signs_of(source):
    """Arrows and plus signs: drawn in the slot gray, but without the edges of a slot."""
    pixels, (width, height) = source.load(), source.size
    for area in groups(source, lambda p: gray(p) == V_WELL):
        rim = contour(area)
        edges = sum(1 for x, y in rim for spot in ((x - 1, y), (x, y - 1), (x + 1, y), (x, y + 1))
                    if 0 <= spot[0] < width and 0 <= spot[1] < height and gray(pixels[spot]) in (*SHADES, V_LIGHT))
        if edges <= len(rim) // 3 and len(area) >= 6:
            yield area, rim


def signs(source, result, clear, covered):
    out = result.load()
    for area, rim in signs_of(source):
        if area[0] in covered:
            continue
        wide, tall = max(x for x, _ in area) - min(x for x, _ in area), max(y for _, y in area) - min(y for _, y in area)
        for x, y in area:
            out[x, y] = CLEAR if clear else GLYPH
        for x, y in rim if clear else ():
            out[x, y] = ARROW if 1.2 * tall < wide < 30 else LINE


def plate(picture, fill=PANEL, edge=BLACK, keep=None):
    """A button, tab or box: the silhouette of the original with the pack's fill and a one pixel edge.

    keep(pixel) says which pixels are the drawing on it and stay as they are.
    """
    source = picture.convert("RGBA")
    pixels, (width, height) = source.load(), source.size
    result = Image.new("RGBA", source.size, CLEAR)
    out = result.load()
    shape = [(x, y) for y in range(height) for x in range(width) if pixels[x, y][3] > 40]
    for x, y in shape:
        out[x, y] = pixels[x, y] if keep and keep(pixels[x, y]) else fill
    for x, y in contour(shape):
        out[x, y] = edge
    return result


def colored(pixel):
    """Part of a drawing: it has a color, or is a clear white or black line on a gray plate."""
    r, g, b, a = pixel
    return bool(a) and max(r, g, b) - min(r, g, b) > 24


def tinted(picture, low, high):
    """The same drawing between two colors, by brightness."""
    source = picture.convert("RGBA")
    pixels, (width, height) = source.load(), source.size
    result = Image.new("RGBA", source.size, CLEAR)
    out = result.load()
    for y in range(height):
        for x in range(width):
            r, g, b, a = pixels[x, y]
            if a:
                share = (r * 3 + g * 6 + b) / 2550
                out[x, y] = tuple(round(lo + (hi - lo) * share) for lo, hi in zip(low[:3], high[:3])) + (a,)
    return result


def lines(picture, color):
    """Every visible pixel in one color: the faint pictures in empty slots."""
    source = picture.convert("RGBA")
    alpha = source.getchannel("A").point(lambda a: 255 if a > 40 else 0)
    result = Image.new("RGBA", source.size, color)
    result.putalpha(alpha)
    return Image.composite(result, Image.new("RGBA", source.size, CLEAR), alpha)


def box(width, height, fill, edge):
    result = Image.new("RGBA", (width, height), edge)
    result.paste(fill, (1, 1, width - 1, height - 1))
    return result
