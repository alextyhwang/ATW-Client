"""geode.py: the flight for 1.17, Caves & Cliffs: through a lush cave with dripleaves and glow berries, through a great geode whose crystals shine from within, and to the
lake with the axolotls of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import LIGHT, Look, cavern, into, join, passage, teeth
from takes import Film, Take

CAVE, LEVEL = (4000, 90, 4600), 9       # where geode.vox of scripts/scenes stands
LENS = 60
SMALL = ('air', 'water', 'light[', 'amethyst_cluster', 'large_amethyst_bud', 'medium_amethyst_bud', 'cave_vines', 'moss_carpet', 'short_grass', 'azalea', 'flowering_azalea', 'spore_blossom', 'big_dripleaf', 'small_dripleaf', 'glow_lichen')
BUDS = ('amethyst_cluster', 'amethyst_cluster', 'large_amethyst_bud', 'medium_amethyst_bud')


def rock(s, where, band):
    s.put(where, 'calcite')
    s.put(where & (band > .02), 'amethyst_block')
    s.put(where & (band < -.38), 'smooth_basalt')


def buds(s, clear, share):
    """Crystals on all sides of the amethyst, in groups."""
    air, stone, group = s.is_('air'), s.is_('amethyst_block', 'budding_amethyst', 'purple_stained_glass'), s.noise(7, 2)
    up, down, side = s.faces(air, stone)
    for face, where in dict(up=up, down=down, **side).items():
        for y, z, x in np.argwhere(where & clear & (s.r.random(s.n) < share * (.25 + 1.5 * (group > .2)))):
            s.one(x, y, z, f'{BUDS[s.r.integers(4)]}[facing={face},waterlogged=false]')


def vines(s, clear, share, longest=9):
    solid = (s.a > 0) & ~s.is_(*SMALL)
    _, down, _ = s.faces(s.is_('air'), solid)
    for y, z, x in np.argwhere(down & clear & (s.r.random(s.n) < share)):
        n = int(s.r.integers(1, longest))
        for k in range(n):
            if not s.names[s.a[y - k, z, x] - 1].endswith('air') or not clear[y - k, z, x]:
                break
            s.one(x, y - k, z, f'cave_vines{"[age=20," if k == n - 1 else "_plant["}berries={"true" if s.r.random() < .55 else "false"}]')


def dress(s, clear, much):
    buds(s, clear, .10 * much)
    vines(s, clear, .03 * much, 4)


LOOK = Look(rock, 'moss_block', dress, (), glow=11, many=.04)


def GATE():
    return passage(LOOK, 117)


def lush(t):
    """Moss, clay pools with dripleaves, spore blossoms on the roof and long strands of glow berries."""
    def stone(s, where, band):
        s.put(where, 'stone')
        s.put(where & (band > -.2), 'moss_block')
        s.put(where & (band < -.45), 'andesite')
        s.put(where & (np.abs(band + .3) < .05), 'rooted_dirt')

    def floor(s, fill, top):
        s.put(fill, 'moss_block')
        s.put(top & (s.noise(5, 2) > .55), 'clay')

    s = cavern(t, Look(stone, 'moss_block', None, ()), floor, bed='clay', rim='moss_block', seed=171)
    far, _ = s.away(t)
    clear = far > 2.8
    teeth(s, t, ('moss_block', 'stone', 'andesite'), lambda k, d, r: 'moss_block' if d > (r - 1) ** 2 else 'stone', many=16, long=(4, 9))
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .26), 'moss_carpet')
    s.put(up & (pick > .26) & (pick < .42), 'short_grass')
    s.put(up & clear & (pick > .42) & (pick < .47), 'flowering_azalea')
    s.put(up & clear & (pick > .47) & (pick < .50), 'azalea')
    s.put(down & clear & (pick < .012), 'spore_blossom')
    wet = np.roll(s.is_('water'), 1, 0) & s.is_('air')
    for y, z, x in np.argwhere(wet & clear & (pick < .06)):
        n = int(s.r.integers(0, 3))
        for k in range(-1, n):
            s.one(x, y + k, z, f'big_dripleaf_stem[facing=west,waterlogged={"true" if k < 0 else "false"}]')
        s.one(x, y + n, z, 'big_dripleaf[facing=west,tilt=none,waterlogged=false]')
    vines(s, clear, .055)
    s.put(s.is_('air') & (far < 18) & (far > 3) & (s.r.random(s.n) < .005), LIGHT % 13)
    return join(s, t, GATE())


def geode(t):
    """Crystals as tall as houses, with light in them."""
    def floor(s, fill, top):
        s.put(fill, 'calcite')
        s.put(top & (s.noise(9, 2) > -.1), 'moss_block')

    s = cavern(t, LOOK, floor, bed='calcite', rim='calcite', seed=172, wide=22, high=17)
    solid = ('amethyst_block', 'calcite', 'smooth_basalt', 'moss_block')
    crystal = lambda k, d, r: 'pearlescent_froglight[axis=y]' if r > 1.5 and d < (r * .4) ** 2 and k > 2 else 'purple_stained_glass' if d > (r - .9) ** 2 and (k * 7 + int(d)) % 5 < 2 else 'amethyst_block'
    teeth(s, t, solid, crystal, many=16, long=(8, 17), thick=(.13, .19), up=True)
    teeth(s, t, solid, crystal, many=20, long=(6, 14), thick=(.13, .19))
    far, _ = s.away(t)
    buds(s, far > 2.6, .10)
    vines(s, far > 2.8, .010, 12)
    s.put(s.is_('air') & (far < 18) & (far > 3) & (s.r.random(s.n) < .004), LIGHT % 11)
    return join(s, t, GATE())


def out(t):
    return join(into(t, LOOK, CAVE, LEVEL, wide=15), t, GATE())


def build(name, t):
    return {'a': lush, 'b': geode, 'e': out}[name](t)


AT = (3966, 102, 4647)
FILM = Film('1.17', -2, LENS, [
    Take('a', (8000, 180, 9200), 13, [(30, .8, 4), (40, 1.4, 7.5), (50, 1.4, 8.5), (60, .6, 7)], last=(76, 0, 0), looks=[(.25, 12, 0), (.55, -20, -3), (.8, -6, -1)]),
    Take('b', (8000, 180, 9500), 13, [(30, 1, 4.5), (41, 2, 8.5), (52, 2, 9.5), (62, 1, 7.5)], last=(78, 0, 0), looks=[(.2, 14, 2), (.5, -22, 3), (.8, -10, 0)]),
    Take('e', AT, 11, [(30, .2, 3)], final=(CAVE[0] + 13 - AT[0], CAVE[1] + 11.6 - AT[1], CAVE[2] + 50 - AT[2], -90, -8, 82), run=5),
], build)

if __name__ == '__main__':
    FILM.main()
