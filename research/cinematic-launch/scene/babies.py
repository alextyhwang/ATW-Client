"""babies.py: the flight for 26.1, Tiny Takeover: at the eye level of the animals over a meadow in warm light from the side, past lambs, calves and chicks with their
mothers, past a fox kit beside the way, to the herd of babies of its menu picture. The scene is Astra's; the land is the game's own (saved as baby.land).
The menu's camera looks toward -x, so the whole film is turned (takes.Film). See takes.py for what it understands."""
import sys
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, hill

LENS = 60


def rock(s, where, band):
    s.put(where, 'dirt')
    s.put(where & (band > -.1), 'coarse_dirt')
    s.put(where & (band > .3), 'rooted_dirt')
    s.put(where & (np.abs(band + .4) < .12), 'moss_block')


def dress(s, clear, much):
    """A burrow under the meadow: roots, moss, flowers that grow in, and glow berries for light."""
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'short_grass', 'moss_carpet', 'dandelion', 'cave_vines', 'hanging_roots', 'flowering_azalea[', 'golden_dandelion')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .30), 'moss_carpet')
    s.put(up & (pick > .30) & (pick < .46), 'short_grass')
    s.put(up & clear & (pick > .46) & (pick < .52), 'dandelion')
    s.put(up & clear & (pick > .52) & (pick < .56), 'golden_dandelion')
    s.put(down & clear & (pick < .16), 'hanging_roots[waterlogged=false]')
    s.put(down & clear & (pick > .84), 'cave_vines[age=20,berries=true]')


LOOK = Look(rock, 'moss_block', dress, (), glow=13, many=.05)
PLANTS = [('short_grass', .30), ('dandelion', .05), ('oxeye_daisy', .04), ('cornflower', .04), ('azure_bluet', .04)]


def build(name, t):
    land = Land('baby', turned=True)
    s = around(t)
    far, _ = s.away(t)
    h = land.height()
    i = np.clip((s.X + t.home[0] - land.corner[0]).astype(int), 0, h.shape[1] - 1)
    k = np.clip((s.Z + t.home[2] - land.corner[2]).astype(int), 0, h.shape[0] - 1)
    y, ground = s.Y + t.home[1], h[k, i]
    if name == 'e':      # a hole in the meadow, through which one would look into a valley far below
        hole = (np.abs(s.X + t.home[0] + 393) < 4) & (np.abs(s.Z + t.home[2] + 1405) < 4)
        s.put(hole & (y <= 118) & (y > ground), 'dirt')
        s.put(hole & (y == 118) & (y > ground), 'grass_block')
    # No high grass right before the lens, only low flowers.
    # What the menu's picture shows stays as it is.
    mine = s.X < 42 if name == 'e' else np.ones(s.n, bool)
    s.put((s.a == 0) & mine & (far < 4.5) & (y > ground) & (y <= ground + 3), 'air')
    pick = s.r.random(s.n)
    low = mine & s.is_('air') & (y == np.maximum(ground, 118 if name == 'e' else 0) + 1) & (far < 4.5) & (ground > 112)
    for flower, a, b in (('dandelion', 0, .03), ('oxeye_daisy', .03, .055), ('cornflower', .055, .08), ('short_grass', .08, .22), ('azure_bluet', .22, .245)):
        s.put(low & (pick >= a) & (pick < b), flower)
    return finish(s, t, hill(LOOK, 261, plants=PLANTS, deep=20, bushes=('azalea_leaves', 'flowering_azalea_leaves', 'oak_leaves'), cover=1, face=.95), land, radius=1.3)


FILM = Film('26.1', 0, LENS, [
    Take('a', (406, 119, 1356), 12, [(31, .3, 4), (41, .2, 6.5), (51, .2, 7)], last=(70, 0, 0), looks=[(.25, 8, 2), (.55, -16, 1), (.8, -4, 0)]),
    Take('b', (408, 121, 1430), 12, [(31, .8, 4), (41, 1.2, 6.5), (51, 1.0, 7)], last=(70, 0, 0), looks=[(.25, 10, 1), (.55, -20, 1), (.8, -4, 0)]),
    Take('e', (408, 121, 1404), 11, [(28, .4, 2.6), (36, -.1, 1.2)], final=(408 - 362.3, -1, 0, -90, -3, LENS), run=2),
], build, turned=True)

if __name__ == '__main__':
    if sys.argv[1] == 'map':
        Land('baby', turned=True).map(sys.argv[2], FILM.takes.values(), 6)
    else:
        FILM.main()
