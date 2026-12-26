"""ghasts.py: the flight for 1.21.6, Chase the Skies: from one floating island to the next, high over the sea and a savanna coast in the evening sun, between happy
ghasts with their harnesses, to the sky of its menu picture. That one looks toward -x, so the film is turned (takes.Film)."""
import sys
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, hill

LENS = 62


def rock(s, where, band):
    s.put(where, 'stone')
    s.put(where & (band > .15), 'andesite')
    s.put(where & (band < -.35), 'mossy_cobblestone')
    s.put(where & (np.abs(band + .1) < .05), 'calcite')


def dress(s, clear, much):
    """A nest: moss, glow berries, and dried ghasts that wait for water."""
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'moss_carpet', 'short_grass', 'cave_vines', 'dried_ghast')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .35), 'moss_carpet')
    s.put(up & (pick > .35) & (pick < .5), 'short_grass')
    s.put(up & clear & (pick > .965), 'dried_ghast[facing=west,hydration=2,waterlogged=false]')
    s.put(down & clear & (pick > .80), 'cave_vines[age=20,berries=true]')
    s.put(down & clear & (pick < .06), 'lantern[hanging=true,waterlogged=false]')


LOOK = Look(rock, 'moss_block', dress, (), glow=13, many=.05)
PLANTS = [('short_grass', .3), ('dandelion', .04), ('white_tulip', .04)]


def build(name, t):
    return finish(around(t), t, hill(LOOK, 126, plants=PLANTS, deep=20, bushes=('flowering_azalea_leaves', 'azalea_leaves', 'flowering_azalea_leaves'), cover=1, face=.9, hang=19, front=.16, strands=('cave_vines_plant[berries=true]', 'cave_vines[age=20,berries=true]')), Land('ghast', turned=True))


FILM = Film('1.21.6', -5, LENS, [
    Take('a', (-2146, 111, 2030), 13, [(32, 1, 4), (45, 1.5, 7.5), (58, 1, 6)], last=(80, -2, 0), looks=[(.25, 8, -4), (.55, -18, -7), (.8, -4, -3)]),
    Take('b', (-2146, 106, 2122), 13, [(32, 1.2, 4), (45, 2.4, 7.5), (58, 2, 6)], last=(80, 0, 0), looks=[(.25, 10, 4), (.55, -16, 6), (.8, -4, 0)]),
    Take('e', (-2128, 106, 2074), 11, [], final=(2176 - 2128, 1.5, -2081 + 2074, -108, -9, 78)),
], build, turned=True)

if __name__ == '__main__':
    FILM.main()
