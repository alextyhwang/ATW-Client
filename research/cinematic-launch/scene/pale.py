"""pale.py: the flight for 1.21.4, The Garden Awakens: under the hanging moss of a pale garden where creakings stand, through a hall of resin bricks, and
into the garden of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import Look, forest, hall, into, join, passage
from takes import Film, Take

CAVE = (4000, 90, 5800)      # where pale.vox of scripts/scenes stands
LENS = 62
MOSS = ('pale_hanging_moss[tip=false]', 'pale_hanging_moss[tip=true]')


def rock(s, where, band):
    s.put(where, 'pale_oak_wood[axis=x]')
    s.put(where & (band > .05), 'pale_moss_block')
    s.put(where & (band > .45), 'rooted_dirt')
    s.put(where & (np.abs(band + .5) < .10), 'resin_block')


def dress(s, clear, much):
    air = s.is_('air')
    solid = s.is_('pale_oak_wood', 'pale_moss_block', 'rooted_dirt', 'resin')
    up, down, side = s.faces(air, solid)
    pick = s.r.random(s.n)
    for y, z, x in np.argwhere(down & clear & (pick < .16)):
        n = int(s.r.integers(1, 4))
        for q in range(n):
            if s.names[s.a[y - q, z, x] - 1].endswith('air'):
                s.one(x, y - q, z, MOSS[q == n - 1])
    s.put(up & s.is_('air') & (pick < .3), 'pale_moss_carpet[bottom=true]')
    s.put(up & s.is_('air') & (pick > .3) & (pick < .3 + .10 * much), 'open_eyeblossom')
    for name, where in side.items():
        face = {'south': 'north', 'north': 'south', 'east': 'west', 'west': 'east'}[name]
        s.put(where & clear & s.is_('air') & (pick > .93), f'resin_clump[{face}=true]')


LOOK = Look(rock, 'pale_moss_block', dress, (), glow=11, many=.045)


def garden(t):
    s = forest(t, LOOK, 'pale_oak_log', ['pale_oak_leaves'], 'pale_moss_block', strands=MOSS, thick=2, tall=(15, 23), gap=9.5, seed=1214, roof=.55,
               flowers=[('pale_moss_carpet[bottom=true]', .20), ('short_grass', .10), ('open_eyeblossom', .07)])
    hearts = np.argwhere(s.is_('pale_oak_log'))
    s.r.shuffle(hearts)
    for y, z, x in hearts[:26]:
        s.one(x, y, z, 'creaking_heart[axis=y,creaking_heart_state=awake,natural=true]')
    far, _ = s.away(t)
    s.put((s.a == 0) & (far < 16) & (far > 3.5) & (s.r.random(s.n) < .0016), 'light[level=9,waterlogged=false]')
    return s


def resin(t):
    return hall(t, LOOK, 'resin_bricks', 'pale_oak_planks', 'stripped_pale_oak_log[axis=y]', 'chiseled_resin_bricks', 'resin_brick_slab[type=bottom]', 'resin_brick_wall[up=true]',
                'lantern[hanging=true,waterlogged=false]', bright='sea_lantern')


def build(name, t):
    s = {'a': garden, 'b': resin, 'e': lambda t: into(t, LOOK, CAVE, -30, wide=20)}[name](t)
    return join(s, t, passage(LOOK, 1214))


AT = (3962, 101, 5846)
FILM = Film('1.21.4', 0, LENS, [
    Take('a', (8000, 180, 7000), 13, [(30, .2, 4), (40, 0, 7.5), (50, 0, 8.5), (60, 0, 7)], last=(76, 0, 0), looks=[(.25, 12, -5), (.55, -20, -7), (.8, -8, -3)]),
    Take('b', (8000, 180, 7300), 13, [(30, 1.4, 4.5), (41, 2.4, 8.5), (52, 2.4, 9.5), (62, 1.4, 7.5)], last=(78, 0, 0), looks=[(.2, 14, 0), (.5, -26, 4), (.8, -12, 2)]),
    Take('e', AT, 11, [(30, .6, 2)], final=(CAVE[0] + 8 - AT[0], CAVE[1] + 12.4 - AT[1], CAVE[2] + 45.5 - AT[2], -86, -10, LENS)),
], build)

if __name__ == '__main__':
    FILM.main()
