"""peaks.py: the flight for 1.18, the second part of Caves & Cliffs: through a cave as deep as the new world, with veins of ore and dripstone, down a snowy valley
into the morning sun, and to the mountain of its menu picture. See takes.py for what it understands."""
import sys
import numpy as np
from sets import LIGHT, Look, cavern, join, teeth
from takes import Film, Take, bent, drips
from wild import Land, around, finish, hill

LENS = 60
SMALL = ('air', 'water', 'light[', 'pointed_dripstone', 'snow[', 'lantern', 'cave_vines', 'glow_lichen')


def rock(s, where, band):
    s.put(where, 'stone')
    s.put(where & (band > .15), 'dripstone_block')
    s.put(where & (band > .50), 'calcite')
    s.put(where & (band < -.35), 'deepslate')
    for k, ore in enumerate(('copper_ore', 'iron_ore', 'gold_ore')):
        s.put(where & (np.abs(band - .3 + .22 * k) < .10) & (s.r.random(s.n) < .10), ore)


def dress(s, clear, much):
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    for where, way, share in ((down, -1, .045), (up, 1, .02)):
        for y, z, x in np.argwhere(where & clear & (pick < share * much)):
            drips(s, 'pointed_dripstone', x, y, z, int(s.r.integers(1, 4)), way)
    s.put(up & s.is_('air') & (pick > .5) & (pick < .8), 'snow[layers=1]')
    s.put(down & s.is_('air') & clear & (pick > .95), 'lantern[hanging=true,waterlogged=false]')


LOOK = Look(rock, 'snow_block', dress, (), glow=12, many=.04)


def trees(s, up):
    """Two spruces on the hill, under snow."""
    spots = np.argwhere(up & (s.X > -2) & (s.X < 13) & (s.Y > 3))
    s.r.shuffle(spots)
    done = []
    for y, z, x in spots:
        if len(done) == 2 or any(abs(x - a) + abs(z - b) < 9 for a, b in done):
            continue
        tall = int(s.r.integers(9, 13))
        for h in range(3, tall + 2):
            r = max(0, (tall + 1 - h) * .42) if h % 2 else max(0, (tall + 1 - h) * .25)
            q = int(r + 1)
            for dx in range(-q, q + 1):
                for dz in range(-q, q + 1):
                    if dx * dx + dz * dz <= r * r + .4 and s.at(x + dx, y + h, z + dz) == 0:
                        s.one(x + dx, y + h, z + dz, 'spruce_leaves[distance=1,persistent=true,waterlogged=false]')
                        if s.at(x + dx, y + h + 1, z + dz) == 0:
                            s.one(x + dx, y + h + 1, z + dz, 'snow[layers=1]')
        for h in range(tall):
            s.one(x, y + h, z, 'spruce_log[axis=y]')
        done.append((x, z))


def GATE():
    return hill(LOOK, 118, grass='snow_block', under='stone', moss='snow_block', plants=[('snow[layers=2]', .3)], deep=18, trees=trees, bushes=('spruce_leaves', 'spruce_leaves', 'snow_block'), cover=.8, face=.8, front=.10)


def BARE():
    """The same passage for a cave: no snow and no trees around it. Inside it is the same block for block."""
    s = GATE()
    dy, dz, _ = bent(s)
    around_ = np.sqrt(dy ** 2 + dz ** 2) > 4.8
    s.a[around_ & s.is_('spruce_', 'snow[')] = 0
    s.put(around_ & s.is_('snow_block'), 'dripstone_block')
    return s


def depths(t):
    """Deepslate below, stone above, ore in both, and water that mirrors them."""
    def stone(s, where, band):
        rock(s, where, band)
        low = where & (s.Y < 3 + 5 * s.noise(12, 2))
        s.put(low, 'deepslate')
        s.put(low & (band > .35), 'tuff')
        vein, pick = s.noise(6, 2), s.r.random(s.n)
        for k, (up, down) in enumerate((('copper_ore', 'deepslate_copper_ore'), ('iron_ore', 'deepslate_iron_ore'), ('gold_ore', 'deepslate_gold_ore'), ('emerald_ore', 'deepslate_diamond_ore'))):
            here = where & (vein > .62) & (np.floor((s.noise(17, 2) + 1.2) * 4).astype(int) % 4 == k) & (pick < .5)
            s.put(here & ~low, up)
            s.put(here & low, down)

    def floor(s, fill, top):
        s.put(fill & (s.noise(8, 2) > .3), 'dripstone_block')

    s = cavern(t, Look(stone, 'stone', None, ()), floor, bed='dripstone_block', rim='dripstone_block', seed=181, wide=24, high=20)
    kinds = ('stone', 'deepslate', 'dripstone_block', 'tuff', 'calcite')
    teeth(s, t, kinds, lambda k, d, r: 'dripstone_block', many=34, long=(5, 14), tip='pointed_dripstone')
    teeth(s, t, kinds, lambda k, d, r: 'dripstone_block', many=14, long=(4, 9), up=True, tip='pointed_dripstone')
    far, _ = s.away(t)
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    for y, z, x in np.argwhere(down & (far > 3) & (pick < .02)):
        n = int(s.r.integers(1, 7))
        for k in range(n):
            if not s.names[s.a[y - k, z, x] - 1].endswith('air') or far[y - k, z, x] < 2.8:
                break
            s.one(x, y - k, z, f'cave_vines{"[age=20," if k == n - 1 else "_plant["}berries=true]')
    s.put(up & (far > 3) & (pick > .994), 'lantern[hanging=false,waterlogged=false]')
    s.put(s.is_('air') & (far < 18) & (far > 3) & (s.r.random(s.n) < .005), LIGHT % 13)
    return join(s, t, BARE())


def build(name, t):
    return depths(t) if name == 'a' else finish(around(t), t, GATE(), Land('peak'))


AT = (3124, 134, -1214)
FILM = Film('1.18', -2, LENS, [
    Take('a', (8000, 180, 9800), 13, [(30, .8, 4), (40, 1.4, 7.5), (50, 1.4, 8.5), (60, .6, 7)], last=(76, 0, 0), looks=[(.25, 12, 2), (.55, -22, 3), (.8, -6, 0)]),
    Take('b', (3142, 135, -1198), 13, [(32, -1, 5), (45, -4, 9), (58, -8, 8)], last=(80, -13, 1), looks=[(.25, 6, -4), (.55, -22, -3), (.8, -6, -4)]),
    Take('e', AT, 11, [], final=(3170 - AT[0], 140 - AT[1], -1225 - AT[2], -142, -11, 75)),
], build)

if __name__ == '__main__':
    if sys.argv[1] == 'map':
        Land('peak').map(sys.argv[2], list(FILM.takes.values())[1:], 5)
    else:
        FILM.main()
