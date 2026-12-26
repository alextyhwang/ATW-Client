"""pale.py: the flight for 1.21.4, The Garden Awakens: through the pale garden of its menu picture itself, past creakings between the trunks, along a stream in
another part of the garden, and out to the picture's own view. See takes.py for what it understands."""
import numpy as np
from sets import Look, forest, inside, into, join, passage
from takes import BACK, LONG, Film, Take, bent
from wild import overgrow

GARDEN = (4000, 90, 5800)      # where pale.vox of scripts/scenes stands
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
            if s.a[y - q, z, x] and s.names[s.a[y - q, z, x] - 1].endswith('air'):
                s.one(x, y - q, z, MOSS[q == n - 1])
    s.put(up & s.is_('air') & (pick < .3), 'pale_moss_carpet[bottom=true]')
    s.put(up & s.is_('air') & (pick > .3) & (pick < .3 + .10 * much), 'open_eyeblossom')
    for name, where in side.items():
        face = {'south': 'north', 'north': 'south', 'east': 'west', 'west': 'east'}[name]
        s.put(where & clear & s.is_('air') & (pick > .93), f'resin_clump[{face}=true]')


LOOK = Look(rock, 'pale_moss_block', dress, (), glow=11, many=.045)


def GATE():
    s = passage(LOOK, 1214)
    dy, dz, _ = bent(s)
    n = s.noise(9, 3)
    return overgrow(s, .95, ('pale_oak_leaves',), n, n, np.sqrt(dy ** 2 + dz ** 2) < 4.4)


def garden(t):
    """The garden of the picture, once more somewhere else, flown through along its path."""
    return inside(t, 'pale', (8, 11, 45), GATE())


def stream(t):
    """Another part: old trees around a shallow stream that catches the sky."""
    s = forest(t, LOOK, 'pale_oak_log', ['pale_oak_leaves'], 'pale_moss_block', strands=MOSS, thick=2, tall=(15, 23), gap=9.5, seed=1214, roof=.50,
               flowers=[('pale_moss_carpet[bottom=true]', .20), ('short_grass', .08), ('open_eyeblossom', .08)])
    wz = np.interp(s.X[0, 0], t.p[:, 0], t.p[:, 2])[None, None]
    bed = np.abs(s.Z - wz - 1.5 - 1.6 * np.sin(s.X / 9)) < 2.7 + .8 * s.noise(9, 2)
    ground = s.is_('pale_moss_block', 'dirt')
    skin = ground & ~np.roll(ground, -1, 0)
    level = int(np.median(s.Y[skin & bed & (s.X > LONG) & (s.X < t.last[0] - BACK)]))
    wet = bed & (s.X > LONG + 5) & (s.X < t.last[0] - BACK - 5)
    s.put(wet & (s.Y > level - 1) & (s.Y < level + 7) & ~s.is_('pale_oak'), 'air')
    s.put(wet & (s.Y <= level - 1) & (s.Y > level - 3), 'water')
    s.put(wet & (s.Y == level - 3), 'pale_moss_block')
    s.put(wet & (s.Y == level - 3) & (s.r.random(s.n) < .10), 'sea_lantern')
    hearts = np.argwhere(s.is_('pale_oak_log'))
    s.r.shuffle(hearts)
    for y, z, x in hearts[:26]:
        s.one(x, y, z, 'creaking_heart[axis=y,creaking_heart_state=awake,natural=true]')
    far, _ = s.away(t)
    s.put((s.a == 0) & (far < 16) & (far > 3.5) & (s.r.random(s.n) < .0016), 'light[level=9,waterlogged=false]')
    return join(s, t, GATE())


def out(t):
    return join(into(t, LOOK, GARDEN, 8, wide=20, water='pale_moss_block'), t, GATE())


def build(name, t):
    return {'a': garden, 'b': stream, 'e': out}[name](t)


AT = (3962, 101, 5846)
FILM = Film('1.21.4', -4, LENS, [
    Take('a', (8000, 180, 7000), 13, [(32, 0, 4), (46, .2, 3), (60, .3, 0)], last=(76, 0, -4), looks=[(.25, 6, -6), (.55, -12, -8), (.8, 0, -5)]),
    Take('b', (8000, 180, 7300), 13, [(30, .2, 4), (40, 0, 7.5), (50, 0, 8.5), (60, 0, 7)], last=(76, 0, 0), looks=[(.25, 12, -5), (.55, -20, -6), (.8, -8, -4)]),
    Take('e', AT, 11, [], final=(GARDEN[0] + 5 - AT[0], GARDEN[1] + 12.4 - AT[1], GARDEN[2] + 45.5 - AT[2], -86, -11, 78)),
], build)

if __name__ == '__main__':
    FILM.main()
