"""autumn.py: the flight for 26.3, the dappled forest: along a river between poplars, past an abandoned camp on its bank, and out over the red and orange treetops
to its menu picture. All in land the game made itself (saved as camp.land). See takes.py for what it understands."""
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, glade, hill

LENS = 60


def rock(s, where, band):
    s.put(where, 'dirt')
    s.put(where & (band > -.2), 'coarse_dirt')
    s.put(where & (band > .15), 'poplar_wood[axis=x]')
    s.put(where & (band > .5), 'rooted_dirt')
    s.put(where & (np.abs(band + .45) < .10), 'mossy_cobblestone')


def dress(s, clear, much):
    """Shelf mushrooms on the roots, litter on the floor, and lanterns somebody left."""
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'leaf_litter', 'short_grass', 'red_shrub', 'lantern')
    wood = s.is_('poplar_wood')
    air = s.is_('air')
    _, _, side = s.faces(air, wood)
    for name, where in side.items():
        s.put(where & clear & (s.r.random(s.n) < .22 * much), f'shelf_mushroom[age=1,facing={name}]')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .45), 'leaf_litter[facing=north,segment_amount=4]')
    s.put(up & (pick > .45) & (pick < .55), 'leaf_litter[facing=east,segment_amount=3]')
    s.put(up & clear & (pick > .90), 'red_shrub')
    s.put(down & clear & (pick < .05 * much), 'lantern[hanging=true,waterlogged=false]')


LOOK = Look(rock, 'coarse_dirt', dress, (), glow=12, many=.04)
PLANTS = [('short_grass', .16), ('leaf_litter[facing=south,segment_amount=4]', .2), ('red_shrub', .05)]


def tree(s, x, y, z, tall, kind):
    """A poplar: slim, its leaves from two blocks above the ground."""
    for h in range(tall):
        r = min(3.2, .9 + (tall - h) * .55) if h > 2 else 0
        for dx in range(-3, 4):
            for dz in range(-3, 4):
                if 0 < abs(dx) + abs(dz) <= r and s.at(x + dx, y + h, z + dz) == 0:
                    s.one(x + dx, y + h, z + dz, f'{kind}_poplar_leaves[distance=1,persistent=true,waterlogged=false]')
        s.one(x, y + h, z, 'poplar_log[axis=y]' if h < tall - 1 else f'{kind}_poplar_leaves[distance=1,persistent=true,waterlogged=false]')


def trees(s, up):
    spots = np.argwhere(up & (s.X > -4) & (s.X < 15) & (s.Y > 3))
    s.r.shuffle(spots)
    done = []
    for y, z, x in spots:
        if len(done) == 3 or any(abs(x - a) + abs(z - b) < 9 for a, b in done):
            continue
        tree(s, x, y, z, int(s.r.integers(7, 11)), ('red', 'orange', 'yellow')[len(done)])
        done.append((x, z))


def build(name, t):
    land = Land('camp')
    s = around(t)
    if name == 'b':
        glade(s, t, land, -972, 1950, 13, 10)
    return finish(s, t, hill(LOOK, 263, plants=PLANTS, deep=18, trees=trees, bushes=('orange_poplar_leaves', 'red_poplar_leaves', 'yellow_poplar_leaves'), moss='moss_block', cover=1, face=.95), land)


AT = (-1064, 86, 1984)
FILM = Film('26.3', 2, LENS, [
    Take('a', (-1100, 68, 1911), 14, [(31, .5, 9.3), (44, .8, 18.7), (58, 1.2, 26.1), (70, 1.8, 30.8)], last=(88, 2, 28), looks=[(.25, 4, 1), (.55, -8, 0), (.8, -14, 1)]),
    Take('b', (-1024, 68, 1924), 13, [(31, .4, 4.5), (44, .7, 10.5), (58, 1, 16.5), (69, 1.6, 20.5)], last=(86, 2, 18), looks=[(.25, 6, 3), (.5, 14, 4), (.8, -6, 1)]),
    Take('e', AT, 11, [(31, 1, 3)], final=(-1012 - AT[0], 87.5 - AT[1], 2000 - AT[2], -58, 8, 66)),
], build)

if __name__ == '__main__':
    if __import__('sys').argv[1] == 'map':
        Land('camp').map(__import__('sys').argv[2], FILM.takes.values(), 6)
    else:
        FILM.main()
