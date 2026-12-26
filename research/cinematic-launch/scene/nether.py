"""nether.py: the flight for 1.16, the Nether Update: from one floating rock to the next over the lava sea, past striders and falls of lava, between the crimson
forests, to the view of its menu picture. See takes.py for what it understands."""
import sys
import numpy as np
from sets import Look
from takes import Film, Take
from wild import Land, around, finish, hill

LENS = 62
SMALL = ('air', 'light[', 'crimson_roots', 'crimson_fungus', 'weeping_vines', 'lantern', 'iron_chain', 'nether_sprouts')


def rock(s, where, band):
    """What piglins built: blackstone, polished and cracked, with gold in it."""
    s.put(where, 'blackstone')
    s.put(where & (band > -.1), 'polished_blackstone_bricks')
    s.put(where & (band > .35), 'cracked_polished_blackstone_bricks')
    s.put(where & (band < -.40), 'basalt[axis=y]')
    s.put(where & (np.abs(band + .25) < .07), 'gilded_blackstone')
    s.put(where & (band > .62), 'crimson_hyphae[axis=x]')


def dress(s, clear, much):
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, down, _ = s.faces(s.is_('air'), solid)
    pick = s.r.random(s.n)
    s.put(np.roll(up, -1, 0) & (pick < .12), 'gold_block')
    s.put(up & (pick > .12) & (pick < .45), 'crimson_roots')
    s.put(up & clear & (pick > .94), 'crimson_fungus')
    s.put(down & clear & (pick < .06), 'lantern[hanging=true,waterlogged=false]')
    s.put(np.roll(down, 1, 0) & (pick > .90), 'shroomlight')
    for y, z, x in np.argwhere(down & clear & (pick > .84)):
        n = int(s.r.integers(1, 4))
        for k in range(n):
            if s.names[s.a[y - k, z, x] - 1].endswith('air'):
                s.one(x, y - k, z, 'weeping_vines[age=20]' if k == n - 1 else 'weeping_vines_plant')


LOOK = Look(rock, 'crimson_nylium', dress, (), glow=15, many=.13)


def GATE():
    s = hill(LOOK, 116, grass='crimson_nylium', under='netherrack', moss='nether_wart_block', plants=[('crimson_roots', .35), ('crimson_fungus', .06)], deep=16, bushes=('nether_wart_block',),
                cover=.7, face=.75, hang=17, front=.10, strands=('weeping_vines_plant', 'weeping_vines[age=20]'))
    s.put(s.is_('nether_wart_block') & (s.r.random(s.n) < .012), 'shroomlight')
    return s


def build(name, t):
    return finish(around(t), t, GATE(), Land('nether'))


FILM = Film('1.16', -4, LENS, [
    Take('a', (152, 54, -184), 13, [(32, -3, 5), (45, -9, 8), (58, -7, 7)], last=(80, 0, 3), looks=[(.25, 8, -6), (.55, -20, -7), (.8, -6, -3)]),
    Take('b', (142, 58, -134), 13, [(32, -2, 4), (45, -4, 7), (58, -4, 5)], last=(80, 0, -2), looks=[(.25, 12, -6), (.55, -18, -8), (.8, -6, -4)]),
    Take('e', (187, 51, -133), 11, [], final=(236 - 187, -1, -128 + 133, -98, -3, 74)),
], build)

if __name__ == '__main__':
    if sys.argv[1] == 'map':
        Land('nether').map(sys.argv[2], FILM.takes.values(), 5)
    else:
        FILM.main()
