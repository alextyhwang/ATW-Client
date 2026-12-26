"""wolves.py: the flight for 1.20.5, Armored Paws: from a den over a savanna by the sea, past wolves in their new armor and armadillos, and across the water to the
view of its menu picture. That one looks toward -x, so the film is turned (takes.Film)."""
import sys
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, hill

LENS = 56


def rock(s, where, band):
    s.put(where, 'packed_mud')
    s.put(where & (band > .12), 'coarse_dirt')
    s.put(where & (band > .45), 'acacia_wood[axis=x]')
    s.put(where & (band < -.35), 'granite')
    s.put(where & (np.abs(band + .1) < .06), 'orange_terracotta')


def dress(s, clear, much):
    """A den: dry grass, hay, roots and a few lanterns."""
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'short_grass', 'dead_bush', 'hanging_roots', 'lantern', 'bone_block')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(np.roll(up, -1, 0) & (pick < .10), 'hay_block[axis=x]')
    s.put(up & (pick > .12) & (pick < .55), 'short_grass')
    s.put(up & clear & (pick > .95), 'bone_block[axis=x]')
    s.put(down & clear & (pick < .20), 'hanging_roots[waterlogged=false]')
    s.put(down & clear & (pick > .94), 'lantern[hanging=true,waterlogged=false]')


LOOK = Look(rock, 'coarse_dirt', dress, (), glow=13, many=.05)


def build(name, t):
    gate = hill(LOOK, 125, plants=[('short_grass', .45), ('dandelion', .02)], deep=16, bushes=('acacia_leaves', 'acacia_leaves', 'azalea_leaves'), cover=1, face=.9, front=.10)
    return finish(around(t), t, gate, Land('wolf', turned=True))


AT = (-2171, 72, 2119)
FILM = Film('1.20.5', -4, LENS, [
    Take('a', (-2222, 73, 2098), 13, [(32, -.5, 5), (45, -1.5, 8), (58, -1, 7)], last=(80, 0, 0), looks=[(.25, 10, -4), (.55, -18, -4), (.8, -6, -3)]),
    Take('b', (-2214, 73, 2150), 13, [(32, -.5, 4), (45, -1.5, 7), (58, -1, 5)], last=(80, 0, -2), looks=[(.25, 10, -5), (.55, -18, -5), (.8, -6, -3)]),
    Take('e', AT, 11, [], final=(2215.2 - 2171, 69 - 72, -2123 + 2119, -75, -8, 64), run=8),
], build, turned=True)

if __name__ == '__main__':
    if sys.argv[1] == 'map':
        Land('wolf', turned=True).map(sys.argv[2], FILM.takes.values(), 5)
    else:
        FILM.main()
