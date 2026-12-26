"""trails.py: the flight for 1.20, Trails & Tales: down along a river between cherry trees, through a grove where sniffers walk, and to the view of its menu
picture. The land is the game's own with every tree a cherry (saved as pink.land). See takes.py for what it understands."""
import sys
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, hill

LENS = 64


def rock(s, where, band):
    s.put(where, 'stone')
    s.put(where & (band > -.25), 'mud_bricks')
    s.put(where & (band > .12), 'packed_mud')
    s.put(where & (band > .45), 'mossy_stone_bricks')
    s.put(where & (np.abs(band + .5) < .12), 'cherry_wood[axis=x]')


def dress(s, clear, much):
    """What the diggers of the trail ruins left: pots, suspicious gravel, lanterns; and petals that the wind brought in."""
    small = ('air', 'light[', 'pink_petals', 'short_grass', 'lantern', 'decorated_pot')
    solid = (s.a > 0) & ~s.is_(*small)
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .5), 'pink_petals[facing=north,flower_amount=4]')
    s.put(up & (pick > .5) & (pick < .62), 'pink_petals[facing=west,flower_amount=2]')
    s.put(up & clear & (pick > .955), 'decorated_pot[facing=north,cracked=false,waterlogged=false]')
    s.put(down & clear & (pick < .05 * much), 'lantern[hanging=true,waterlogged=false]')
    floor = np.roll(up, -1, 0)
    s.put(floor & (s.r.random(s.n) < .08), 'suspicious_gravel[dusted=0]')


LOOK = Look(rock, 'coarse_dirt', dress, (), glow=12, many=.04)
PLANTS = [('short_grass', .12), ('pink_petals[facing=north,flower_amount=4]', .25), ('pink_petals[facing=east,flower_amount=3]', .15)]


def trees(s, up):
    """Two cherries on the hill: a bent trunk and flat round crowns."""
    spots = np.argwhere(up & (s.X > -3) & (s.X < 14) & (s.Y > 3))
    s.r.shuffle(spots)
    done = []
    for y, z, x in spots:
        if len(done) == 2 or any(abs(x - a) + abs(z - b) < 11 for a, b in done):
            continue
        tall, lean = int(s.r.integers(5, 8)), 1 if len(done) else -1
        for h in range(tall):
            s.one(x + lean * (h // 3), y + h, z, 'cherry_log[axis=y]')
        for cx, cy, r in ((x + lean * 2, y + tall, 3.6), (x - lean * 2, y + tall - 1, 2.6)):
            for dx in range(-4, 5):
                for dy in range(-1, 3):
                    for dz in range(-4, 5):
                        if (dx * dx + dz * dz) / r ** 2 + dy * dy / 3.2 < 1 and s.at(cx + dx, cy + dy, z + dz) == 0:
                            s.one(cx + dx, cy + dy, z + dz, 'cherry_leaves[distance=1,persistent=true,waterlogged=false]')
        done.append((x, z))


def build(name, t):
    s = around(t)
    return finish(s, t, hill(LOOK, 120, plants=PLANTS, deep=18, trees=trees, bushes=('cherry_leaves', 'flowering_azalea_leaves', 'cherry_leaves'), cover=1, face=.9), Land('pink'))


AT = (-690, 128, 1599)
FILM = Film('1.20', 3, LENS, [
    Take('a', (-642, 90, 1656), 13, [(32, -3, 8), (44, -8, 14), (56, -11, 18)], last=(80, -13, 16), looks=[(.25, 8, 8), (.55, -14, 5), (.8, -4, 3)]),
    Take('b', (-664, 127, 1524), 13, [(32, 0, 5.5), (43, 1, 8), (54, 1, 7.5)], last=(78, 0, -2), looks=[(.25, 14, 7), (.55, -20, 6), (.8, -4, 4)]),
    Take('e', AT, 11, [], final=(-640 - AT[0], 126.3 - AT[1], 1590 - AT[2], -114, 2, 74)),
], build)

if __name__ == '__main__':
    if sys.argv[1] == 'map':
        Land('pink').map(sys.argv[2], FILM.takes.values(), 5)
    else:
        FILM.main()
