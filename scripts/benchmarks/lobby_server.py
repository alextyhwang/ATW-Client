"""A made-up lobby for 1.8.9 with the load of a large server's: the same packets at the same tick, every time.

    python scripts/benchmarks/lobby_server.py [--port 25630] [--file lobby.packets]

The scene is worked out once, written into FILE and only played back from there, so that the server takes next to nothing from the game beside it. It
listens on 127.0.0.1 and asks nobody for an account. All names are made up; the skins come from the test mod (weave-mods/atw-render-boost/src/driver).

One round is 20 seconds, 400 ticks, and ends as it began. The world's age is the tick in the round, so the game knows where in the scene it is.
What is in it is in docs/LOBBY.md; the counts are printed at the start."""
import argparse, array, hashlib, json, math, pickle, random, struct, sys, threading, time, zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'tests' / 'connect'))
from server import HOST, handshake, login_success, packet, placed, read_packet, read_varint, rival, status, text, varint  # noqa: E402

PORT = 25630
ROUND = 400
FLOOR = 72                # where feet stand
STEADY, POOL, MOVERS, FIGHTERS = 90, 20, 60, 6      # 90 players stay, 10 of 20 others are there at a time
HOLOGRAMS, FIGURES, TURNING = 90, 60, 20             # armor stands: only a name, or a figure with armor; so many of these turn
FAR = 10                  # chunks around the middle
PLAYER, STAND, FRAME, WITHER = 1000, 2000, 3000, 4000   # first ids


# ---- Bytes ----

def fixed(value): return int(math.floor(value * 32))
def turn(degrees): return struct.pack('b', (int(degrees * 256 / 360) + 128) % 256 - 128)
def place(x, y, z): return struct.pack('>Q', (x & 0x3FFFFFF) << 38 | (y & 0xFFF) << 26 | z & 0x3FFFFFF)
def words(value): return text(json.dumps({'text': value}))


def tag(kind, name, body): return bytes([kind]) + struct.pack('>H', len(name)) + name.encode() + body
def tag_text(name, value): raw = value.encode(); return tag(8, name, struct.pack('>H', len(raw)) + raw)
def compound(*parts): return b'\x0a\0\0' + b''.join(parts) + b'\0'


GLOW = compound(b'\x09\0\x04ench\x0a\0\0\0\1' + tag(2, 'id', b'\0\0') + tag(2, 'lvl', b'\0\4') + b'\0')


def item(number, damage=0, count=1, extra=b'\0'):
    return b'\xff\xff' if number is None else struct.pack('>hbh', number, count, damage) + extra


def leather(number, color): return item(number, extra=compound(tag(10, 'display', tag(3, 'color', struct.pack('>i', color)) + b'\0')))


def meta(*entries):
    """Entries are (index, kind, value). Kinds: 0 byte, 1 short, 2 int, 3 float, 4 text, 5 item."""
    out = b''
    for index, kind, value in entries:
        out += bytes([kind << 5 | index]) + (text(value) if kind == 4 else value if kind == 5 else struct.pack('>' + 'bhif'[kind], value))
    return out + b'\x7f'


# ---- The ground ----

def land():
    """A square of patterns with houses, trees and water around it, in chunks of four sections."""
    dice = random.Random(8)
    chance = [[dice.random() for _ in range(64)] for _ in range(64)]
    stone, grass, dirt = 1 << 4, 2 << 4, 3 << 4
    out = []
    for cx, cz in sorted(((x, z) for x in range(-FAR, FAR + 1) for z in range(-FAR, FAR + 1)), key=lambda at: at[0] ** 2 + at[1] ** 2):
        cells = array.array('H', [stone]) * (256 * (FLOOR - 1 - 48)) + array.array('H', [0]) * (4096 * 4 - 256 * (FLOOR - 1 - 48))

        def put(x, y, z, block): cells[(y - 48) << 8 | z << 4 | x] = block
        for z in range(16):
            for x in range(16):
                wx, wz = cx * 16 + x, cz * 16 + z
                away = max(abs(wx), abs(wz))
                luck = chance[wx & 63][wz & 63]
                if away <= 40:       # the square
                    pattern = (wx // 3 + wz // 3) % 4
                    put(x, FLOOR - 1, z, (155 << 4, 98 << 4, 159 << 4 | abs(wx * wz) % 16, 1 << 4 | 6)[pattern])
                    if away == 40 and (wx + wz) % 2: put(x, FLOOR, z, 85 << 4)
                    if wx % 13 == 6 and wz % 13 == 6:      # lamps on posts
                        for y in range(3): put(x, FLOOR + y, z, 85 << 4)
                        put(x, FLOOR + 3, z, 89 << 4)
                    elif away > 25 and luck > .97: put(x, FLOOR, z, 38 << 4 | int(luck * 1000) % 8)
                elif away <= 46: put(x, FLOOR - 1, z, 9 << 4)       # water around it
                else:
                    put(x, FLOOR - 1, z, grass)
                    house = (cx + cz) % 2 == 0
                    if house and 2 <= x <= 13 and 2 <= z <= 13:
                        high = 8 + (cx * 7 + cz * 3) % 14
                        wall = x in (2, 13) or z in (2, 13)
                        for y in range(high):
                            if wall: put(x, FLOOR + y, z, 95 << 4 | (cx * 3 + cz) & 15 if y % 4 in (1, 2) and (x + z) % 4 < 2 else (5 << 4 | (cx + cz) % 6 if (x + z) % 5 else 17 << 4))
                            elif y % 4 == 3: put(x, FLOOR + y, z, 5 << 4 | 1)
                        put(x, FLOOR + high, z, 126 << 4 | cz % 6 if wall else 45 << 4)
                    elif not house and (x - 8) ** 2 + (z - 8) ** 2 <= 20:      # a tree
                        if x == z == 8:
                            for y in range(9): put(x, FLOOR + y, z, 17 << 4)
                        for y in range(5, 11):
                            if (x - 8) ** 2 + (z - 8) ** 2 + (y - 7) ** 2 * 2 <= 20 and not (x == z == 8 and y < 9) and luck < .93: put(x, FLOOR + y, z, 18 << 4 | 4)
                    elif luck > .7: put(x, FLOOR, z, 31 << 4 | 1 if luck < .95 else 37 << 4)
        # The wall behind the figures, for signs, frames and heads.
        if cz == 1 and -2 <= cx <= 1:
            for x in range(16):
                for y in range(7): put(x, FLOOR + y, 9, 98 << 4 | (x + y) % 3)
        out.append((cx, cz, cells))
    return out


def world():
    out, light = [], bytes(2048 * 4)
    for cx, cz, cells in land():
        if sys.byteorder == 'big': cells.byteswap()
        out.append(packet(0x21, struct.pack('>iibH', cx, cz, 1, 0b1111000) + varint(4 * 12288 + 256) + cells.tobytes() + light + b'\xff' * (2048 * 4) + b'\1' * 256))
    return out


WALL = 25    # z of that wall


def furniture():
    """Signs, banners, heads and chests: what Minecraft draws one by one."""
    out = []
    def block(x, y, z, state): out.append(packet(0x23, place(x, y, z) + varint(state)))
    for i in range(40):
        x, y = -20 + i % 20 * 2, FLOOR + 1 + i // 20 * 2
        block(x, y, WALL - 1, 68 << 4 | 2)
        out.append(packet(0x33, place(x, y, WALL - 1) + b''.join(words(line) for line in (f'\u00a71Game {i + 1}', '\u00a7lOpen', f'{i * 7 % 16}/16 players', '\u00a72Click to join'))))
    for i in range(24):      # banners around the square
        angle = i / 24 * 2 * math.pi
        x, z = round(18 * math.sin(angle)), round(18 * math.cos(angle))
        block(x, FLOOR, z, 176 << 4 | round(i * 16 / 24) & 15)
        patterns = b''.join(tag_text('Pattern', p) + tag(3, 'Color', struct.pack('>i', c)) + b'\0' for p, c in (('gra', i % 16), ('cr', (i + 5) % 16), ('bo', 15)))
        out.append(packet(0x35, place(x, FLOOR, z) + b'\6' + compound(tag_text('id', 'Banner'), tag(3, 'x', struct.pack('>i', x)), tag(3, 'y', struct.pack('>i', FLOOR)), tag(3, 'z', struct.pack('>i', z)),
                                                                          tag(3, 'Base', struct.pack('>i', i % 15)), b'\x09\0\x08Patterns\x0a' + struct.pack('>i', 3) + patterns)))
    for i in range(16):      # heads and chests
        x, z = -24 + i * 3, -22
        block(x, FLOOR, z, (144 << 4 | 1) if i % 2 else (54 << 4 | 3))
        if i % 2: out.append(packet(0x35, place(x, FLOOR, z) + b'\4' + compound(tag_text('id', 'Skull'), tag(1, 'SkullType', b'\3'), tag(1, 'Rot', bytes([i])), *(tag(3, n, struct.pack('>i', v)) for n, v in (('x', x), ('y', FLOOR), ('z', z))))))
    return out


def frames():
    """A picture of 6 by 4 maps, and 16 items in frames."""
    out = []
    for i in range(40):
        picture = i < 24
        x, y = (-3 + i % 6, FLOOR + 2 + i // 6) if picture else (-20 + (i - 24) * 2 + (12 if i >= 32 else 0), FLOOR + 5)
        inside = item(358, i) if picture else item((276, 261, 322, 355, 368, 346, 264, 278)[i % 8], 1 if i % 8 == 2 else 0)
        # Which way it looks is the number at the end: 2 is north.
        out.append(packet(0x0E, varint(FRAME + i) + b'\x47' + struct.pack('>iii', x * 32, y * 32, (WALL - 1) * 32) + b'\0' + turn(180) + struct.pack('>i', 2) + bytes(6)))
        out.append(packet(0x1C, varint(FRAME + i) + meta((8, 5, inside), (9, 0, 0))))
        if picture:
            colors = bytes(4 + ((px >> 3) * 5 + (py >> 3) * 3 + i * 7 + (px * py >> 7)) % 136 for py in range(128) for px in range(128))
            out.append(packet(0x34, varint(i) + b'\0' + varint(0) + bytes([128, 128, 0, 0]) + varint(len(colors)) + colors))
    return out


# ---- Who is there ----

RANKS = ['\u00a77', '\u00a7a[VIP] ', '\u00a7a[VIP\u00a76+\u00a7a] ', '\u00a7b[MVP] ', '\u00a7b[MVP\u00a7c+\u00a7b] ', '\u00a76[MVP\u00a72++\u00a76] ']


def spot(number):
    """Around the middle, close together near it."""
    angle = number * 2.399963229728653
    away = 3.5 + 17 * ((number % 45) / 45) ** .8
    return away * math.sin(angle), away * math.cos(angle)


def at(number, tick):
    """Where a player is and looks. Every way ends after one round where it began."""
    x, z = spot(number)
    part = tick / ROUND * 2 * math.pi
    if number < FIGHTERS:    # around the place of the fight, in front of the camera
        a = part * (5 + number % 3) * (-1 if number % 2 else 1) + number
        x, z, y = .5 + (1.6 + number * .25) * math.sin(a), 7.2 + (1.2 + number * .2) * math.cos(a), max(0, math.sin(part * 24 + number)) * 1.1
        return x, FLOOR + y, z, math.degrees(math.atan2(-(.5 - x), 11 - z)), 5
    if number < MOVERS or number >= STEADY:
        speed, wide = 2 + number % 4, 2 + number % 3
        x += wide * math.sin(part * speed + number)
        z += wide * math.cos(part * speed)
        y = max(0, math.sin(part * 40 + number)) * 1.1 if number % 6 == 0 else 0
        return x, FLOOR + y, z, math.degrees(-math.atan2(math.cos(part * speed + number), -math.sin(part * speed))), 10 * math.sin(part * 3 + number)
    return x, FLOOR, z, number * 47 + 40 * math.sin(part * 5 + number), 8 * math.sin(part * 7 + number)


def clothes(number):
    """Slot and item: every second player wears something, every fifth of it glows."""
    held = (276, 261, 345, 399, 267, None, 288, 340)[number % 8]
    out = [(0, item(held, extra=GLOW if number % 5 == 0 and held else b'\0') if held else item(None))]
    if number % 2 == 0 or number < FIGHTERS:
        kind = (310, 306, 314, 298)[number // 2 % 4]
        for slot, piece in ((4, 0), (3, 1), (2, 2), (1, 3)):
            if number % 4 == 0 or slot in (1, 3): out.append((slot, leather(298 + piece, number * 1234567 & 0xFFFFFF) if kind == 298 else item(kind + piece, extra=GLOW if number % 10 == 0 else b'\0')))
    return out


def listed(numbers):
    out = b''
    for number in numbers:
        name, who = rival(number)
        out += who.bytes + text(name) + varint(0) + varint(2) + varint(20 + number * 37 % 260) + b'\0'
    return packet(0x38, varint(0) + varint(len(numbers)) + out)


def appears(number, tick):
    name, who = rival(number)
    x, y, z, yaw, pitch = at(number, tick)
    held = (276, 261, 345, 399, 267, None, 288, 340)[number % 8]
    out = packet(0x3E, text(f'{9 - number % 6}{name}'[:16]) + b'\0' + text(name) + text(RANKS[number % 6]) + text(' \u00a7e[ATW]' if number % 7 == 0 else '') + b'\0' + text('always') + b'\x0f' + varint(1) + text(name))
    out += packet(0x0C, varint(PLAYER + number) + who.bytes + struct.pack('>iii', fixed(x), fixed(y), fixed(z)) + turn(yaw) + turn(pitch) + struct.pack('>h', held or 0)
                  + meta((0, 0, 0), (1, 1, 300), (6, 3, 20.0), (7, 2, 0), (8, 0, 0), (9, 0, 0), (10, 0, 0x7F), (17, 3, 0.0), (18, 2, 0)))
    for slot, thing in clothes(number): out += packet(0x04, varint(PLAYER + number) + struct.pack('>h', slot) + thing)
    return out + packet(0x19, varint(PLAYER + number) + turn(yaw))


def goes(number):
    name, who = rival(number)
    return packet(0x13, varint(1) + varint(PLAYER + number)) + packet(0x3E, text(f'{9 - number % 6}{name}'[:16]) + b'\1') + packet(0x38, varint(4) + varint(1) + who.bytes)


def stand(i):
    """Place, direction, name, whether it is a figure, and its number among its kind."""
    figure = i >= HOLOGRAMS
    n = i - HOLOGRAMS if figure else i
    if figure:
        a = n / FIGURES * 2 * math.pi
        x, y, z = 14.5 * math.sin(a) + (n % 3 - 1) * 1.7, FLOOR, 14.5 * math.cos(a) + (n % 2) * 1.5
    else:       # three lines above every second figure
        a = n // 3 * 2 / FIGURES * 2 * math.pi
        x, y, z = 14.5 * math.sin(a) + (n // 3 * 2 % 3 - 1) * 1.7, FLOOR + 2.1 + .28 * (2 - n % 3), 14.5 * math.cos(a)
    name = f'\u00a7e\u00a7lGame {n + 1}' if figure else ('\u00a7b\u00a7lCLICK TO PLAY', f'\u00a7a{100 + n * 13} players', '\u00a77v2.1 \u00a7fSolo & Teams')[n % 3]
    return x, y, z, math.degrees(math.atan2(x, -z)), name, figure, n


def stands():
    out = []
    for i in range(HOLOGRAMS + FIGURES):
        x, y, z, yaw, name, figure, n = stand(i)
        out.append(packet(0x0E, varint(STAND + i) + b'\x4e' + struct.pack('>iii', fixed(x), fixed(y), fixed(z)) + turn(0) + turn(yaw) + struct.pack('>i', 0)))
        out.append(packet(0x1C, varint(STAND + i) + meta((0, 0, 0 if figure else 0x20), (2, 4, name), (3, 0, 1), (6, 3, 20.0), (10, 0, 4 | 8 if figure else 1 | 16))))
        if figure:
            for slot, thing in ((0, item(276 + n % 3)), (1, leather(301, n * 99991 & 0xFFFFFF)), (2, item(312)), (3, leather(299, n * 54321 & 0xFFFFFF)), (4, item(397, 3) if n % 2 else item(310, extra=GLOW))):
                out.append(packet(0x04, varint(STAND + i) + struct.pack('>h', slot) + thing))
    return out


LINES = ['\u00a77 12/25/26 \u00a78L12', '', 'Rank: ', 'Achievements: ', 'Level: ', ' ', 'Lobby: ', 'Players: ', '  ', 'Coins: ', 'Tokens: ', '   ', '\u00a7emade-up.test']


def sidebar():
    out = [packet(0x3B, text('SBoard') + b'\0' + text('\u00a7e\u00a7lLOBBY') + text('integer'))]
    for i, line in enumerate(LINES):
        key = f'\u00a7{i:x}\u00a7r'
        out.append(packet(0x3E, text(f'team_{i}') + b'\0' + text(f'team_{i}') + text(line[:16]) + text('') + b'\0' + text('always') + b'\x0f' + varint(1) + text(key)))
        out.append(packet(0x3C, text(key) + b'\0' + text('SBoard') + varint(len(LINES) - i)))
    out.append(packet(0x3D, b'\1' + text('SBoard')))
    out.append(packet(0x3B, text('health') + b'\0' + text('health') + text('hearts')) + packet(0x3D, b'\0' + text('health')))
    return out


def own():
    """The player's own things, and the boss whose bar stands at the top."""
    slots = [item(None)] * 45
    for slot, thing in ((5, item(310, extra=GLOW)), (6, item(311)), (7, item(312)), (8, item(313)), (36, item(276, extra=GLOW)), (37, item(35, 14, 64)), (38, item(261, extra=GLOW)), (39, item(368, 0, 16)), (40, item(322, 0, 8)), (44, item(399, extra=GLOW))): slots[slot] = thing
    # Its bar is there while it is in view, so one stands on each side, under the ground.
    boss = [(.5, FLOOR - 12, 45), (.5, FLOOR - 12, -45)]
    return [packet(0x30, b'\0' + struct.pack('>h', 45) + b''.join(slots)), packet(0x06, struct.pack('>f', 20) + varint(20) + struct.pack('>f', 5)), packet(0x1F, struct.pack('>f', .4) + varint(37) + varint(2000)),
            packet(0x1D, varint(7) + b'\1\1' + varint(32000) + b'\0'), packet(0x1D, varint(7) + b'\x0a\0' + varint(32000) + b'\0'),
            *(packet(0x0F, varint(WITHER + n) + b'\x40' + struct.pack('>iii', fixed(x), fixed(y), fixed(z)) + bytes(3) + bytes(6)
                   + meta((0, 0, 0x20), (2, 4, '\u00a7e\u00a7lWELCOME TO THE LOBBY'), (3, 0, 1), (6, 3, 250.0), (15, 0, 1), (20, 2, 1000))) for n, (x, y, z) in enumerate(boss))]


# ---- What changes ----

def happens():
    """What happens in each tick of a round, as tuples that belong to no version. A player's or a stand's number is its own, not the packet's."""
    ticks = [[] for _ in range(ROUND)]
    here = {}
    def move(number, tick):
        x, y, z, yaw, pitch = at(number, tick)
        was, here[number] = here[number], (fixed(x), fixed(y), fixed(z))
        return 'move', number, was, here[number], (x, y, z), yaw, pitch

    pool = [STEADY + i for i in range(POOL)]
    inside = set(range(STEADY)) | set(pool[:POOL // 2])
    for number in inside: here[number] = tuple(map(fixed, at(number, 0)[:3]))
    for tick, out in enumerate(ticks):
        if tick % 20 == 0: out.append(('time', tick))
        if tick % 10 == 5:      # one comes, one goes
            turn_of = tick // 10
            gone, new = pool[turn_of % POOL], pool[(turn_of + POOL // 2) % POOL]
            out.append(('goes', gone)); inside.discard(gone)
            out.append(('comes', new, tick)); inside.add(new)
            here[new] = tuple(map(fixed, at(new, tick)[:3]))
        for number in sorted(inside):
            moves = number < MOVERS or number >= STEADY
            if (tick + number) % (2 if moves else 10) == 0: out.append(move(number, tick))
            if (tick * 7 + number * 13) % 97 == 0: out.append(('swing', number))
        if tick == 0:       # exactly the same beginning in every round
            for number in sorted(inside): out.append(('place', number, here[number], *at(number, 0)))
        for n in range(TURNING):
            if (tick + n) % 2 == 0: out.append(('turn', HOLOGRAMS + n * 3, tick * 3.6 + n * 40))
        for n in range(0, HOLOGRAMS, 9):
            if (tick + n) % 20 == 0: out.append(('rename', n + 1, f'\u00a7a{100 + n * 13 + tick // 20} players'))
        if tick % 4 == 0:       # the title moves, as they do
            name, bright = 'LOBBY', tick // 4 % 10
            out.append(('title', '\u00a7e\u00a7l' + name if bright > 4 else '\u00a76\u00a7l' + name[:bright] + '\u00a7f\u00a7l' + name[bright] + '\u00a7e\u00a7l' + name[bright + 1:]))
        if tick % 20 == 10:
            for i, value in ((2, 'MVP\u00a7c+'), (3, f'\u00a7e{900 + tick}'), (4, '\u00a7337'), (6, f'\u00a7aL{tick // 40 + 1}'), (7, f'\u00a7a{40000 + tick * 3:,}'), (9, f'\u00a76{1000 + tick * 10:,}'), (10, f'\u00a72{tick}')):
                out.append(('line', i, value[:16]))
            out.append(('around', '\u00a7bYou are in a made-up lobby', f'\u00a7aRanks, boosters and more, {tick // 20}'))
        if tick % 100 == 50: out.append(('pings', [(n, 20 + (n * 37 + tick) % 260) for n in sorted(inside)]))
        if tick % 40 == 20: out.append(('health', tick // 40))
        for n in range(10):       # particles
            if (tick + n) % 4 == 0: out.append(('sparks', n, 12 * math.sin(n * .63), FLOOR + 1.2, 12 * math.cos(n * .63)))
        if tick % 5 == 0:       # single blocks, then sixteen at once, then a whole piece of ground
            i = tick // 5
            out.append(('block', -12 + i * 5 % 25, FLOOR - 1, -12 + i * 7 % 25, 35 << 4 | i % 16))
        if tick % 10 == 0:
            i = tick // 10
            out.append(('blocks', (0, -1, 1, 0)[i % 4], (1, 0, 0, -1)[i % 4], [(n % 4 + 6, FLOOR - 1, n // 4 + 6, 159 << 4 | (n + i) % 16) for n in range(16)]))
        if tick % 40 == 30: out.append(('ground', tick // 40))
        if tick % 5 == 2: out.append(('sound', tick // 5 % 4))
        if tick % 20 == 7:
            n = tick // 20 * 11 % STEADY
            out.append(('chat', RANKS[n % 6] + rival(n)[0], '\u00a7f: anyone for a game? \u00a7bthis is line ' + str(tick // 20)))
        if tick % 40 == 0: out.append(('bar', f'\u00a7e+{tick // 40} coins'))
        if 240 <= tick < 320:        # the fight: strikes, red players, sparks
            for n in range(FIGHTERS):
                if (tick + n * 3) % 5 == 0: out.append(('swing', n))
                if (tick + n * 2) % 10 == 0: out.append(('hit', n))
            if tick % 12 == 0: out.append(('hurt', 20 - tick // 12 % 5))
        if tick == 320: out.append(('well',))
    return ticks


def rounds():
    """The same as 1.8.9's packets."""
    who = lambda number: varint(PLAYER + number)
    def move(number, was, now, _, yaw, pitch):
        far = [a - b for a, b in zip(now, was)]
        if any(abs(d) > 127 for d in far): return packet(0x18, who(number) + struct.pack('>iii', *now) + turn(yaw) + turn(pitch) + b'\1') + packet(0x19, who(number) + turn(yaw))
        return packet(0x17, who(number) + struct.pack('bbb', *far) + turn(yaw) + turn(pitch) + b'\1') + packet(0x19, who(number) + turn(yaw))
    write = {
        'time': lambda tick: packet(0x03, struct.pack('>qq', tick, -6000)),
        'goes': goes, 'comes': lambda number, tick: listed([number]) + appears(number, tick), 'move': move,
        'swing': lambda number: packet(0x0B, who(number) + b'\0'),
        'place': lambda number, now, x, y, z, yaw, pitch: packet(0x18, who(number) + struct.pack('>iii', *now) + turn(yaw) + turn(pitch) + b'\1'),
        'turn': lambda number, yaw: packet(0x16, varint(STAND + number) + turn(yaw) + b'\0\1'),
        'rename': lambda number, name: packet(0x1C, varint(STAND + number) + meta((2, 4, name))),
        'title': lambda name: packet(0x3B, text('SBoard') + b'\2' + text(name) + text('integer')),
        'line': lambda i, value: packet(0x3E, text(f'team_{i}') + b'\2' + text(f'team_{i}') + text(LINES[i][:16]) + text(value) + b'\0' + text('always') + b'\x0f'),
        'around': lambda above, below: packet(0x47, words(above) + words(below)),
        'pings': lambda all_: packet(0x38, varint(2) + varint(len(all_)) + b''.join(rival(n)[1].bytes + varint(ping) for n, ping in all_)),
        'health': lambda number: packet(0x3C, text(rival(number)[0]) + b'\0' + text('health') + varint(20)),
        'sparks': lambda n, x, y, z: packet(0x2A, struct.pack('>i?fffffffi', (26, 21, 30, 3, 10, 34, 29, 24, 13, 26)[n], False, x, y, z, .5, .6, .5, .02, 8)),
        'block': lambda x, y, z, state: packet(0x23, place(x, y, z) + varint(state)),
        'blocks': lambda cx, cz, all_: packet(0x22, struct.pack('>ii', cx, cz) + varint(len(all_)) + b''.join(bytes([x << 4 | z, y]) + varint(state) for x, y, z, state in all_)),
        'ground': lambda n: ('ground', n),
        'sound': lambda n: packet(0x29, text(('random.click', 'note.pling', 'mob.villager.idle', 'random.orb')[n]) + struct.pack('>iiifB', 40, FLOOR * 8, 40, .5, 63)),
        'chat': lambda name, said: packet(0x02, text(json.dumps({'text': '', 'extra': [{'text': name}, {'text': said}]})) + b'\0'),
        'bar': lambda said: packet(0x02, words(said) + b'\2'),
        'hit': lambda n: packet(0x1A, struct.pack('>ib', PLAYER + n, 2)) + packet(0x0B, who(n) + b'\4') + packet(0x0B, who(n) + b'\5'),
        'hurt': lambda health: packet(0x06, struct.pack('>f', health) + varint(20) + struct.pack('>f', 5)) + packet(0x1A, struct.pack('>ib', 7, 2)),
        'well': lambda: packet(0x06, struct.pack('>f', 20) + varint(20) + struct.pack('>f', 5)),
    }
    return [[write[kind](*rest) for kind, *rest in tick] for tick in happens()]


def whole(raw):
    """All packets one after another, as they go out once compression is on."""
    import io
    out, stream, count = [], io.BytesIO(raw), 0
    while stream.tell() < len(raw):
        body = stream.read(read_varint(stream))
        count += 1
        inner = varint(len(body)) + zlib.compress(body, 6) if len(body) >= 256 else b'\0' + body
        out.append(varint(len(inner)) + inner)
    return b''.join(out), count


def scene():
    ground = world()
    # Far enough not to stand in one, near enough to be seen.
    again = [ground[60 + i * 3] for i in range(ROUND // 40)]
    joined = packet(0x01, struct.pack('>iBbBB', 7, 2, 0, 0, 100) + text('flat') + b'\0') + packet(0x05, place(0, FLOOR, 0)) + packet(0x39, b'\5' + struct.pack('>ff', .05, .1))
    people = [*range(STEADY), *range(STEADY, STEADY + POOL // 2)]
    first = b''.join([joined, packet(0x08, struct.pack('>dddffb', .5, FLOOR, -11, 0, 0, 0)), *ground, *furniture(), *frames(), *sidebar(), listed(people), *(appears(n, 0) for n in people), *stands(), *own()])
    ticks = [b''.join(again[one[1]] if isinstance(one, tuple) else one for one in tick) for tick in rounds()]
    enter, packets = whole(first)
    done = [whole(tick) for tick in ticks]
    return {'enter': enter, 'ticks': [raw for raw, _ in done], 'counts': f'{len(people)} players, {HOLOGRAMS + FIGURES} armor stands, 40 frames, {len(ground)} chunks; {packets} packets to enter, then '
            f'{sum(n for _, n in done) * 20 / ROUND:.0f} packets and {sum(len(raw) for raw, _ in done) * 20 / ROUND / 1024:.0f} KB a second'}


def saved(file):
    """The scene from its file, or new when this program has changed since."""
    mark = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    if file and file.exists():
        kept = pickle.loads(file.read_bytes())
        if kept.get('mark') == mark: return kept
    made = {**scene(), 'mark': mark}
    if file: file.write_bytes(pickle.dumps(made))
    return made


def serve(connection, made, say):
    stream = connection.makefile('rb')
    _, body = read_packet(stream)
    protocol, _, _, wants = handshake(body)
    if wants == 1: return status(stream, connection, protocol)
    _, body = read_packet(stream)
    name = body.read(read_varint(body)).decode()
    if protocol != 47: return
    connection.setsockopt(6, 1, 1)
    connection.sendall(packet(3, varint(256)) + (lambda raw: varint(len(raw) + 1) + b'\0' + raw)(login_success(47, name)[1:]))
    connection.sendall(made['enter'])
    say(f'{protocol}: entered')
    gone = threading.Event()

    def listen():
        try:
            while stream.read(4096): pass
        except OSError: pass
        gone.set()
    threading.Thread(target=listen, daemon=True).start()
    began, tick, late = time.perf_counter(), 0, 0
    alive = (lambda raw: varint(len(raw) + 1) + b'\0' + raw)(packet(0, varint(1))[1:])
    while not gone.is_set():
        wait = began + tick / 20 - time.perf_counter()
        if wait > 0: time.sleep(wait)
        elif wait < -.02: late += 1
        connection.sendall(made['ticks'][tick % ROUND] + (alive if tick % 100 == 0 else b''))
        tick += 1
    say(f'gone after {tick} ticks, {late} of them late')


def main():
    import socket
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument('--port', type=int, default=PORT); ask.add_argument('--file', type=Path)
    a = ask.parse_args()
    began = time.time(); made = saved(a.file)
    print(f'{made["counts"]} ({time.time() - began:.1f} s)', flush=True)
    with socket.create_server((HOST, a.port)) as door:
        print('ready', flush=True)
        while True:
            connection, _ = door.accept()
            def one(connection=connection):
                try:
                    with connection: serve(connection, made, lambda line: print(line, flush=True))
                except (OSError, EOFError) as error: print(f'over: {error.__class__.__name__}', flush=True)
            threading.Thread(target=one, daemon=True).start()


if __name__ == '__main__': main()
