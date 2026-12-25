"""The lobby of lobby_server.py as text, for versions whose packets we do not write ourselves: lobby_scene.py FILE

The test driver of the newer versions (modern/src/test, Lobby.java) plays it in a world on this computer. It stands UP blocks higher, clear of that world's own ground.
A line is a word and its parts, with tabs between them:

    do COMMAND                          the ground and what is on it, for the game's own server
    player NUMBER NAME ID PREFIX SUFFIX COLOR SLOT=ITEM[*COLOR][!]...     ! glows, *COLOR is dyed leather
    here NUMBER X Y Z YAW PITCH         who is there at the beginning
    stand NUMBER X Y Z YAW NAME FIGURE SLOT=ITEM...
    frame NUMBER X Y Z ITEM             an item, or map:NUMBER
    side NUMBER TEXT                    the sidebar's lines
    tick NUMBER                         from here on: what happens in that tick
"""
import itertools, math, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import lobby_server as lobby  # noqa: E402

UP = 128
COLORS = 'white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
WOODS = 'oak spruce birch jungle acacia dark_oak'.split()
FLOWERS = 'poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy'.split()
BLOCKS = {0: 'air', 2: 'grass_block', 3: 'dirt', 9: 'water', 17: 'oak_log', 18: 'oak_leaves[persistent=true]', 31: 'short_grass', 37: 'dandelion', 45: 'bricks', 85: 'oak_fence', 89: 'glowstone', 155: 'quartz_block'}
ITEMS = {276: 'diamond_sword', 277: 'diamond_shovel', 278: 'diamond_pickaxe', 261: 'bow', 345: 'compass', 399: 'nether_star', 267: 'iron_sword', 288: 'feather', 340: 'book', 322: 'golden_apple', 355: 'red_bed', 368: 'ender_pearl', 346: 'fishing_rod', 264: 'diamond'}
KINDS = {298: 'leather', 306: 'iron', 310: 'diamond', 314: 'golden'}
PIECES = ('helmet', 'chestplate', 'leggings', 'boots')
SPARKS = ('flame', 'happy_villager', 'dust', 'splash', 'crit', 'heart', 'note', 'portal', 'witch', 'flame')


def block(state):
    number, kind = state >> 4, state & 15
    if number == 1: return 'polished_andesite' if kind == 6 else 'stone'
    if number == 5: return WOODS[kind] + '_planks'
    if number == 35: return COLORS[kind] + '_wool'
    if number == 38: return FLOWERS[kind]
    if number == 95: return COLORS[kind] + '_stained_glass'
    if number == 98: return ('stone_bricks', 'mossy_stone_bricks', 'cracked_stone_bricks')[kind]
    if number == 126: return WOODS[kind] + '_slab'
    if number == 159: return COLORS[kind] + '_terracotta'
    return BLOCKS[number]


def item(number):
    for first, kind in KINDS.items():
        if first <= number < first + 4: return f'{kind}_{PIECES[number - first]}'
    return ITEMS[number]


def ground():
    """Only what can be seen: the floor, one layer under it, and what stands on it. Equal blocks beside each other are one command."""
    out = []
    floor = lobby.FLOOR - 1
    for cx, cz, cells in lobby.land():
        x0, z0 = cx * 16, cz * 16
        out.append(f'fill {x0} {floor - 1 + UP} {z0} {x0 + 15} {floor - 1 + UP} {z0 + 15} stone')
        for y in range(floor, floor + 40):
            layer = cells[(y - 48) << 8:(y - 47) << 8]
            if not any(layer): continue
            open_, runs = {}, []
            for z in range(17):
                row = {}
                if z < 16:
                    x = 0
                    for state, same in itertools.groupby(layer[z << 4:(z + 1) << 4]):
                        wide = len(list(same))
                        if state: row[x, x + wide - 1, state] = z
                        x += wide
                for key, begin in open_.items():
                    if key not in row: runs.append((key, begin, z - 1))
                open_ = {key: open_.get(key, z) for key in row}
            for (x1, x2, state), z1, z2 in runs:
                name = block(state)
                out.append(f'setblock {x0 + x1} {y + UP} {z0 + z1} {name}' if x1 == x2 and z1 == z2 else f'fill {x0 + x1} {y + UP} {z0 + z1} {x0 + x2} {y + UP} {z0 + z2} {name}')
    return out


def furniture():
    out, y = [], lobby.FLOOR + UP
    for i in range(40):
        words = ','.join(f"'{line}'" for line in (f'Game {i + 1}', 'Open', f'{i * 7 % 16}/16 players', 'Click to join'))
        out.append(f'setblock {-20 + i % 20 * 2} {y + 1 + i // 20 * 2} {lobby.WALL - 1} oak_wall_sign[facing=north]{{front_text:{{messages:[{words}]}}}}')
    for i in range(24):
        angle = i / 24 * 2 * math.pi
        patterns = ','.join(f'{{pattern:"minecraft:{p}",color:"{COLORS[15 - c]}"}}' for p, c in (('gradient', i % 16), ('cross', (i + 5) % 16), ('border', 15)))
        out.append(f'setblock {round(18 * math.sin(angle))} {y} {round(18 * math.cos(angle))} {COLORS[15 - i % 15]}_banner[rotation={round(i * 16 / 24) & 15}]{{patterns:[{patterns}]}}')
    for i in range(16): out.append(f'setblock {-24 + i * 3} {y} -22 ' + (f'player_head[rotation={i}]' if i % 2 else 'chest[facing=south]'))
    return out


def own():
    """What lobby_server.own puts into the player's hands and on them."""
    for slot, thing in (('armor.head', 'diamond_helmet!'), ('armor.chest', 'diamond_chestplate'), ('armor.legs', 'diamond_leggings'), ('armor.feet', 'diamond_boots'), ('hotbar.0', 'diamond_sword!'), ('hotbar.1', 'red_wool 64'),
                        ('hotbar.2', 'bow!'), ('hotbar.3', 'ender_pearl 16'), ('hotbar.4', 'golden_apple 8'), ('hotbar.8', 'nether_star!')):
        name, _, many = thing.partition(' ')
        yield f'item replace entity @a {slot} with ' + (name[:-1] + '[enchantment_glint_override=true]' if name.endswith('!') else name) + (f' {many}' if many else '')
    yield 'effect give @a speed infinite 1'
    yield 'effect give @a regeneration infinite 0'


SLOTS = {0: 'mainhand', 1: 'feet', 2: 'legs', 3: 'chest', 4: 'head'}


def clothes(number):
    """As lobby_server.clothes, by name."""
    held = (276, 261, 345, 399, 267, None, 288, 340)[number % 8]
    out = [f'mainhand={item(held)}' + ('!' if number % 5 == 0 else '')] if held else []
    if number % 2 == 0 or number < lobby.FIGHTERS:
        kind = (310, 306, 314, 298)[number // 2 % 4]
        for slot, piece in ((4, 0), (3, 1), (2, 2), (1, 3)):
            if number % 4 == 0 or slot in (1, 3): out.append(f'{SLOTS[slot]}={item(kind + piece)}' + (f'*{number * 1234567 & 0xFFFFFF}' if kind == 298 else '!' if number % 10 == 0 else ''))
    return out


def stands():
    for i in range(lobby.HOLOGRAMS + lobby.FIGURES):
        x, y, z, yaw, name, figure, n = lobby.stand(i)
        worn = [f'mainhand={item(276 + n % 3)}', f'feet=leather_boots*{n * 99991 & 0xFFFFFF}', 'legs=diamond_leggings', f'chest=leather_chestplate*{n * 54321 & 0xFFFFFF}', 'head=player_head' if n % 2 else 'head=diamond_helmet!'] if figure else []
        yield 'stand', i, f'{x:.3f}', f'{y + UP:.3f}', f'{z:.3f}', f'{yaw:.1f}', name, int(figure), *worn


def lines():
    for command in [*ground(), *furniture(), *own()]: yield 'do', command
    for number in range(lobby.STEADY + lobby.POOL):
        name, who = lobby.rival(number)
        yield 'player', number, name, who, lobby.RANKS[number % 6], ' \u00a7e[ATW]' if number % 7 == 0 else '', ('gray', 'green', 'green', 'aqua', 'aqua', 'gold')[number % 6], *clothes(number)
    for number in range(lobby.STEADY + lobby.POOL // 2): yield 'here', number, *where(*lobby.at(number, 0))
    yield from stands()
    for i in range(40):
        picture = i < 24
        x, y = (-3 + i % 6, lobby.FLOOR + 2 + i // 6) if picture else (-20 + (i - 24) * 2 + (12 if i >= 32 else 0), lobby.FLOOR + 5)
        yield 'frame', i, x, y + UP, lobby.WALL - 1, f'map:{i}' if picture else ('diamond_sword', 'bow', 'golden_apple', 'red_bed', 'ender_pearl', 'fishing_rod', 'diamond', 'diamond_pickaxe')[i % 8]
    for i, line in enumerate(lobby.LINES): yield 'side', i, line
    pieces = sorted(((x, z) for x in range(-lobby.FAR, lobby.FAR + 1) for z in range(-lobby.FAR, lobby.FAR + 1)), key=lambda at: at[0] ** 2 + at[1] ** 2)
    for tick, happens in enumerate(lobby.happens()):
        yield 'tick', tick
        for kind, *rest in happens:
            if kind == 'move': yield 'move', rest[0], *where(*rest[3], rest[4], rest[5])
            elif kind == 'place': yield 'place', rest[0], *where(*rest[2:])
            elif kind == 'comes': yield 'comes', rest[0], *where(*lobby.at(*rest))
            elif kind == 'turn': yield 'turn', rest[0], f'{rest[1] % 360:.1f}'
            elif kind == 'pings': yield 'pings', *(f'{n}={ping}' for n, ping in rest[0])
            elif kind == 'sparks': yield 'sparks', SPARKS[rest[0]], f'{rest[1]:.2f}', f'{rest[2] + UP:.2f}', f'{rest[3]:.2f}'
            elif kind == 'block': yield 'block', rest[0], rest[1] + UP, rest[2], block(rest[3])
            elif kind == 'blocks':
                for x, y, z, state in rest[2]: yield 'block', rest[0] * 16 + x, y + UP, rest[1] * 16 + z, block(state)
            elif kind == 'ground': yield 'ground', *pieces[60 + rest[0] * 3]       # the pieces lobby_server.scene sends once more
            elif kind != 'time': yield kind, *rest


def where(x, y, z, yaw, pitch): return f'{x:.3f}', f'{y + UP:.3f}', f'{z:.3f}', f'{yaw:.1f}', f'{pitch:.1f}'


def write(file):
    all_ = ['\t'.join(map(str, line)) for line in lines()]
    Path(file).write_text('\n'.join(all_) + '\n', 'utf8', newline='\n')
    return sum(line.startswith('do\t') for line in all_), len(all_)


if __name__ == '__main__': print('%d commands of %d lines' % write(sys.argv[1]))
