"""pots.py: the flight for 1.20.3, Bats and Pots: through a hall of mud bricks where the sun falls on rows of pots, through ruins that lie under layers of clay, and into
the potter's vault of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import LIGHT, Look, along, cavern, gateway, hall, join, passage
from takes import BACK, LONG, Film, Room, Take, ease

VAULT = (4000, 90, 5100)      # where pots.vox of scripts/scenes stands
LENS = 62
POT = 'decorated_pot[facing=%s,cracked=false,waterlogged=false]'
SMALL = ('air', 'light[', 'decorated_pot', 'lantern', 'hanging_roots', 'candle', 'water')


def rock(s, where, band):
    s.put(where, 'packed_mud')
    s.put(where & (band > -.05), 'mud_bricks')
    s.put(where & (band > .38), 'terracotta')
    s.put(where & (band < -.42), 'bricks')
    s.put(where & (np.abs(band + .25) < .06), 'chiseled_sandstone')


def dress(s, clear, much):
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    for k, face in enumerate(('north', 'south', 'east', 'west')):
        s.put(up & clear & (pick > .012 * much * k) & (pick < .012 * much * (k + 1)), POT % face)
    s.put(up & clear & (pick > .97), 'candle[candles=3,lit=true,waterlogged=false]')
    s.put(down & clear & (pick < .10), 'hanging_roots[waterlogged=false]')
    s.put(down & clear & (pick > 1 - .035 * much), 'lantern[hanging=true,waterlogged=false]')


LOOK = Look(rock, 'smooth_sandstone', dress, (), glow=11, many=.03, rough=.6)


def GATE():
    return passage(LOOK, 1203)


def nave(t):
    s = hall(t, LOOK, 'mud_bricks', 'smooth_sandstone', 'bricks', 'chiseled_sandstone', 'mud_brick_slab[type=bottom,waterlogged=false]', 'mud_brick_wall[up=true]', 'lantern[hanging=true,waterlogged=false]', seed=1203, pool='sand', bright='suspicious_sand[dusted=2]')
    return join(s, t, GATE())


def ruins(t):
    """Under the earth: layers of clay in all colours, sand on the ground, walls and rows of pots that somebody left."""
    def layers(s, where, band):
        tone = np.floor((s.Y + 3 * s.noise(20, 2)) / 3).astype(int) % 7
        for k, name in enumerate(('terracotta', 'packed_mud', 'orange_terracotta', 'brown_terracotta', 'packed_mud', 'red_terracotta', 'yellow_terracotta')):
            s.put(where & (tone == k), name)

    def floor(s, fill, top):
        s.put(fill, 'sand')
        s.put(top & (s.noise(6, 2) > .4), 'suspicious_sand[dusted=1]')
        s.put(top & (s.noise(8, 2) > .35), 'packed_mud')

    s = cavern(t, Look(layers, 'sand', None, ()), floor, pools=False, seed=1204)
    wy, wz = along(s, t)
    air = s.is_('air')
    # Broken walls with arches across, and piers.
    broken = s.noise(6, 2)
    for x in (32, 45, 58):
        z, y = s.Z - wz - 2, s.Y - wy
        q = np.sqrt((z / 1.15) ** 2 + (np.maximum(0, y - 1)) ** 2)
        wall = air & (np.abs(s.X - x) < 1.6) & (q > 7) & (s.Y < 9 + 5 * broken) & (np.abs(z) < 19)
        s.put(wall, 'mud_bricks')
        s.put(wall & (q < 8.4), 'bricks')
        s.put(wall & (broken > .6), 'chiseled_sandstone')
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, _, _ = s.faces(s.is_('air'), solid)
    far, _ = s.away(t)
    rows = up & (far > 3) & (np.floor(s.Z).astype(int) % 5 == 0) & (np.floor(s.X).astype(int) % 2 == 0) & (s.noise(8, 2) > -.1)
    s.put(rows, POT % 'west')
    dress(s, far > 2.8, .8)
    gateway(s, t, 'mud_bricks', 'bricks', 'lantern[hanging=false,waterlogged=false]', 'mud_brick_wall[up=true]')
    s.put(s.is_('air') & (far < 18) & (far > 3) & (s.r.random(s.n) < .006), LIGHT % 13)
    return join(s, t, GATE())


def out(t):
    """Only the passage before the vault, and a doorway in its end wall behind the camera."""
    x0 = VAULT[0] - t.at[0]
    s = Room((-14, -14, -24), (x0 + 16, 34, 52), 5)
    rock(s, s.X < x0 + 2, s.noise(14, 3))
    wy, wz = along(s, t)
    go = ease((s.X - LONG + 2) / 5)
    s.put((s.X > LONG - 1) & (s.X < x0 + 2) & (np.sqrt((s.Z - wz) ** 2 + (s.Y - wy) ** 2) < 3.5 + go), 'air')
    s.put(s.is_('air') & (s.Y < wy - 2.6), 'smooth_sandstone')
    s.a[s.X > x0 + 2] = 0
    return join(s, t, GATE())


def build(name, t):
    return {'a': nave, 'b': ruins, 'e': out}[name](t)


AT = (3972, 100, 5122)
FILM = Film('1.20.3', 0, LENS, [
    Take('a', (8000, 180, 10700), 13, [(30, 1, 4), (40, 1.8, 7.5), (50, 1.8, 8.5), (60, .8, 7)], last=(76, 0, 0), looks=[(.25, 14, 2), (.55, -24, -3), (.8, -8, 0)]),
    Take('b', (8000, 180, 11000), 13, [(30, .8, 4), (40, 1.4, 7.5), (50, 1.4, 8.5), (60, .6, 7)], last=(76, 0, 0), looks=[(.25, 12, 0), (.55, -20, 0), (.8, -6, 0)]),
    Take('e', AT, 11, [], final=(VAULT[0] + 4 - AT[0], 101 - AT[1], 5123 - AT[2], -90, -2, 80), run=8),
], build)

if __name__ == '__main__':
    FILM.main()
