"""coppertown.py: the flight for 1.21.9, The Copper Age: over a river toward the lit back of the copper town, down its street past the clock tower, and to the view of
its menu picture, where golems stand in the setting sun. See takes.py for what it understands."""
import sys
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, glade, hill, lit

LENS = 60
LAMP = 'waxed_copper_lantern[hanging=%s,waterlogged=false]'


def rock(s, where, band):
    s.put(where, 'mud_bricks')
    s.put(where & (band > .1), 'waxed_exposed_cut_copper')
    s.put(where & (band > .4), 'waxed_weathered_cut_copper')
    s.put(where & (band < -.35), 'tuff_bricks')
    s.put(where & (np.abs(band + .1) < .05), 'waxed_oxidized_cut_copper')


def dress(s, clear, much):
    """A cellar of the golems: copper lanterns, torchflowers in the cracks, a chest or two."""
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'torchflower', 'short_grass', 'waxed_copper_lantern', 'waxed_copper_chest')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .14), 'torchflower')
    s.put(up & (pick > .14) & (pick < .3), 'short_grass')
    s.put(up & clear & (pick > .975), 'waxed_copper_chest[facing=west,type=single,waterlogged=false]')
    s.put(down & clear & (pick < .07 * much), LAMP % 'true')


LOOK = Look(rock, 'moss_block', dress, (), glow=12, many=.04)
PLANTS = [('short_grass', .3), ('torchflower', .10), ('waxed_copper_lantern[hanging=false,waterlogged=false]', .02)]


def build(name, t):
    s, land = around(t), Land('copper')
    if name == 'e':      # a tree would hide the clock tower
        glade(s, t, land, 407, 1291, 15, 11)
        lit(s, t, land, 394, 412)
    if name == 'b':      # the way cuts two street lamps: they go as a whole
        gx, gz = s.X + t.home[0], s.Z + t.home[2]
        for x, z in ((439, 1286), (505, 1281)):
            s.put((np.abs(gx - x) < 3.5) & (np.abs(gz - z) < 3.5) & (s.Y + t.home[1] > land.at(x + 2, z + 2)) & (s.a == 0), 'air')
    return finish(s, t, hill(LOOK, 129, plants=PLANTS, deep=18, bushes=('oak_leaves', 'azalea_leaves', 'oak_leaves'), cover=1, face=.9, front=.1), land)


FILM = Film('1.21.9', -1, LENS, [
    Take('a', (388, 71, 1236), 13, [(32, 1, 4.5), (45, 1.6, 7.5), (58, 2, 7)], last=(80, 3, 2), looks=[(.25, 14, 0), (.55, 16, 2), (.8, 0, 0)]),
    Take('b', (417, 68, 1289), 13, [(32, .8, 2.5), (45, 1.2, 4), (58, 1, 3)], last=(82, 0, -2), looks=[(.25, 10, -6), (.55, 24, -8), (.8, -6, -1)]),
    Take('e', (376, 69, 1288), 11, [], final=(424 - 376, 0, 1292 - 1288, -90, -9, 75)),
], build)

if __name__ == '__main__':
    FILM.main()
