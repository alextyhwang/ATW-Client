"""camp.py: the flight for 1.21.3, Bundles of Bravery: through a winter forest at night, from one lit tent to the next and along a frozen brook under the northern lights,
and into the camp of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import Look, brook, forest, join
from takes import BACK, LONG, Film, Take
from wild import Land, around, finish, hill

LENS = 60
LAMP = 'lantern[hanging=%s,waterlogged=false]'


def rock(s, where, band):
    s.put(where, 'spruce_wood[axis=x]')
    s.put(where & (band > .05), 'snow_block')
    s.put(where & (band > .42), 'packed_ice')
    s.put(where & (band < -.35), 'stone')
    s.put(where & (np.abs(band + .2) < .06), 'dark_oak_wood[axis=x]')


def dress(s, clear, much):
    """Where travellers rest: lanterns, barrels, wool in bright colours."""
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'lantern', 'snow[', 'red_carpet', 'yellow_carpet', 'cyan_carpet')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .35), 'snow[layers=1]')
    for k, color in enumerate(('red', 'yellow', 'cyan')):
        s.put(up & clear & (pick > .40 + .03 * k) & (pick < .43 + .03 * k), f'{color}_carpet')
    s.put(up & clear & (pick > .965), 'barrel[facing=up,open=false]')
    s.put(up & clear & (pick > .55) & (pick < .57), LAMP % 'false')
    s.put(down & clear & (pick < .06 * much), LAMP % 'true')


LOOK = Look(rock, 'snow_block', dress, (), glow=12, many=.04)
SNOW = [('snow[layers=1]', .22), ('snow[layers=2]', .10), ('fern', .02), ('sweet_berry_bush[age=3]', .012)]


def GATE():
    return hill(LOOK, 213, grass='snow_block', under='dirt', moss='snow_block', plants=[('snow[layers=1]', .4)], deep=15, bushes=('spruce_leaves', 'spruce_leaves', 'snow_block'), cover=.9, face=.85, front=.12)


def tent(s, x, z, one, two):
    """A small tent of wool with a lamp in it, open toward the way, a fire before it."""
    i, _, k = s.cell(x, 0, z)
    ground = [j for j in range(2, s.n[0] - 12) if s.a[j, k, i] and s.names[s.a[j, k, i] - 1].removeprefix('minecraft:').startswith(('snow_block', 'dirt')) and not s.a[j + 1:j + 5, k, i].any()]
    if not ground:
        return
    y = ground[0]
    for dx in range(-3, 4):
        for dz in range(-3, 4):
            for q in range(1, 8):
                s.a[y + q, k + dz, i + dx] = 0
            s.one(i + dx, y, k + dz, 'spruce_planks' if abs(dx) < 3 else 'snow_block')
            h = 4 - abs(dx)
            if 0 < h:
                s.one(i + dx, y + h, k + dz, f'{one if (dz + 3) // 2 % 2 else two}_wool')
    s.one(i, y + 3, k, LAMP % 'true')
    s.one(i, y + 1, k + (1 if z < 0 else -1), 'barrel[facing=up,open=false]')
    s.one(i - 5, y + 1, k, 'campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')


def woods(t, seed, water):
    s = forest(t, LOOK, 'spruce_log', ['spruce_leaves'], 'snow_block', tall=(11, 19), gap=8.6, seed=seed, roof=.55, crown=4.2, flowers=SNOW)
    crowns = s.is_('spruce_leaves')
    s.put(np.roll(crowns, 1, 0) & (s.a == 0) & (s.r.random(s.n) < .8), 'snow[layers=1]')
    if water:
        brook(s, t, 'snow_block', 'packed_ice', rooted=('spruce',))
        s.put(s.is_('water') & ~np.roll(s.is_('water'), -1, 0), 'ice')
    colors = (('orange', 'yellow'), ('red', 'white'), ('cyan', 'white'), ('magenta', 'pink'))
    for n, (x, dz) in enumerate(((36, 10), (46, -9), (56, 11), (64, -9))):
        z = float(np.interp(x, t.p[:, 0], t.p[:, 2])) + dz
        tent(s, x, z, *colors[(n + water * 2) % 4])
    # Lamps on posts beside the way.
    for x in range(30, 72, 8):
        for dz in (-5, 5):
            i, _, k = s.cell(x, 0, float(np.interp(x, t.p[:, 0], t.p[:, 2])) + dz)
            j = next((j for j in range(s.n[0] - 6, 1, -1) if s.a[j, k, i] and s.names[s.a[j, k, i] - 1].removeprefix('minecraft:') == 'snow_block'), None)
            if j:
                for q in (1, 2):
                    s.one(i, j + q, k, 'spruce_fence')
                s.one(i, j + 3, k, LAMP % 'false')
    return join(s, t, GATE())


def build(name, t):
    if name == 'e':
        return finish(around(t), t, GATE(), Land('camp213'))
    return woods(t, 213 if name == 'a' else 214, name == 'b')


AT = (-30, 83, 4)
FILM = Film('1.21.3', -2, LENS, [
    Take('a', (8000, 180, 10100), 13, [(32, .8, 4), (45, 1.2, 7.5), (58, 1, 7)], last=(80, 0, 0), looks=[(.25, 12, -2), (.55, -20, 2), (.8, -6, -2)]),
    Take('b', (8000, 180, 10400), 13, [(32, .8, 4), (45, 1, 7.5), (58, .8, 6)], last=(80, 0, -2), looks=[(.25, 12, -3), (.55, -20, 2), (.8, -6, -2)]),
    Take('e', AT, 11, [], final=(1 - AT[0], 83.6 - AT[1], 6.5 - AT[2], -84, -9, 78), run=4),
], build)

if __name__ == '__main__':
    FILM.main()
