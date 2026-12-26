"""spring.py: the flight for 1.21.5, Spring to Life: through a birch wood full of wildflowers along a brook, through a cherry grove where the new cows, pigs and chickens
graze, and to the pond of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import Look, brook, forest, join
from takes import BACK, LONG, Film, Room, Take
from wild import hill

GROVE = (4000, 90, 6100)      # where spring.vox of scripts/scenes stands
LENS = 62
FLOWERS = [('wildflowers[facing=north,flower_amount=4]', .11), ('wildflowers[facing=east,flower_amount=3]', .09), ('short_grass', .10), ('leaf_litter[facing=west,segment_amount=3]', .03),
           ('pink_tulip', .035), ('orange_tulip', .02), ('oxeye_daisy', .03), ('lily_of_the_valley', .015), ('bush', .012), ('firefly_bush', .012)]


def rock(s, where, band):
    """A hollow under an old birch: roots, earth and moss."""
    s.put(where, 'packed_mud')
    s.put(where & (band > .10), 'moss_block')
    s.put(where & (band > .50), 'birch_wood[axis=x]')
    s.put(where & (band < -.30), 'rooted_dirt')
    s.put(where & (np.abs(band + .15) < .07), 'birch_wood[axis=x]')


def dress(s, clear, much):
    solid = (s.a > 0) & ~s.is_('air', 'light[', 'wildflowers', 'short_grass', 'pink_tulip', 'cave_vines', 'hanging_roots', 'firefly_bush', 'lantern')
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(up & (pick < .30), 'wildflowers[facing=north,flower_amount=4]')
    s.put(up & (pick > .30) & (pick < .42), 'short_grass')
    s.put(up & (pick > .42) & (pick < .47), 'pink_tulip')
    s.put(up & clear & (pick > .97), 'firefly_bush')
    s.put(down & clear & (pick > .84), 'cave_vines[age=20,berries=true]')
    s.put(down & clear & (pick < .10), 'hanging_roots[waterlogged=false]')


LOOK = Look(rock, 'moss_block', dress, (), glow=13, many=.05)


def GATE():
    return hill(LOOK, 215, plants=[('wildflowers[facing=north,flower_amount=4]', .3), ('short_grass', .2), ('pink_tulip', .05)], deep=14, bushes=('flowering_azalea_leaves', 'azalea_leaves', 'birch_leaves'), cover=1, face=.9, front=.12)


def wood(t):
    """Birches, a brook that shines between them, and the ground yellow with wildflowers."""
    s = forest(t, LOOK, 'birch_log', ['birch_leaves', 'birch_leaves', 'birch_leaves', 'cherry_leaves'], 'grass_block', tall=(10, 16), gap=7.6, seed=215, roof=.62, crown=3.9, flowers=FLOWERS)
    return join(brook(s, t, 'grass_block', 'clay', rooted=('birch',)), t, GATE())


def grove(t):
    """Cherries that stand wide apart on a meadow."""
    s = forest(t, LOOK, 'cherry_log', ['cherry_leaves', 'cherry_leaves', 'birch_leaves'], 'grass_block', tall=(7, 11), gap=11.5, seed=216, roof=.80, crown=5.6,
               flowers=[('pink_petals[facing=north,flower_amount=4]', .10), ('pink_petals[facing=west,flower_amount=2]', .06), *FLOWERS[:3], ('oxeye_daisy', .03), ('pink_tulip', .04)])
    return join(s, t, GATE())


def out(t):
    """A meadow from the last hill to the edge of the picture's grove."""
    s = Room((-14, -26, -44), (GROVE[0] - t.at[0] + 14, 44, 92), 217)
    x0, ground = GROVE[0] - t.at[0], GROVE[1] + 9 - t.at[1]
    land = (s.X < x0) & (s.Y <= ground) & (s.Y > ground - 9 + 3 * s.noise(9, 2)) & (np.abs(s.Z - 2) < 36 + 5 * s.noise(9, 2))
    s.put(land, 'dirt')
    s.put(land & (s.Y == ground), 'grass_block')
    up, pick, low = np.roll(land & (s.Y == ground), 1, 0), s.r.random(s.n), 0
    for name, share in FLOWERS:
        s.put(up & (pick >= low) & (pick < low + share), name)
        low += share
    return join(s, t, GATE(), 2.2)


def build(name, t):
    return {'a': wood, 'b': grove, 'e': out}[name](t)


AT = (3972, 102, 6143)
FILM = Film('1.21.5', -2, LENS, [
    Take('a', (8000, 180, 8600), 13, [(32, .4, 4), (45, .8, 7.5), (58, .6, 7)], last=(80, 0, 0), looks=[(.25, 12, -4), (.55, -18, -4), (.8, -6, -2)]),
    Take('b', (8000, 180, 8900), 13, [(32, .8, 4), (45, 1.4, 8), (58, 1, 7)], last=(80, 0, -2), looks=[(.25, 12, -5), (.55, -18, -5), (.8, -6, -2)]),
    Take('e', AT, 11, [], final=(GROVE[0] + 7 - AT[0], GROVE[1] + 12.6 - AT[1], GROVE[2] + 46 - AT[2], -89, -5, 76), run=9),
], build)

if __name__ == '__main__':
    FILM.main()
