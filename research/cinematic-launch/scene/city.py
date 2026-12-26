"""city.py: the flight for 1.19, The Wild Update: through a sunken hall of deepslate that the sculk has taken, through the ancient city between its pillars, past a warden
and the great frame, and to the view of its menu picture down the same street. See takes.py for what it understands."""
import numpy as np
from sets import Look, gateway, hall, inside, into, join, passage
from takes import Film, Take

CITY = (4000, 90, 5400)      # where city.vox of scripts/scenes stands
LENS = 62
SOUL = 'soul_lantern[hanging=%s,waterlogged=false]'
SMALL = ('air', 'light[', 'sculk_sensor', 'sculk_shrieker', 'sculk_catalyst', 'sculk_vein', 'soul_', 'water')


def rock(s, where, band):
    s.put(where, 'deepslate')
    s.put(where & (band > .30), 'tuff')
    s.put(where & (np.abs(band + .1) < .13), 'cobbled_deepslate')
    s.put(where & (band < -.30), 'sculk')


def dress(s, clear, much):
    """Sculk over what is there, its sensors and shriekers, and lanterns of soul fire."""
    air = s.is_('air')
    solid = (s.a > 0) & ~s.is_(*SMALL)
    up, down, _ = s.faces(air, solid)
    pick, grown = s.r.random(s.n), s.noise(9, 3)
    s.put(np.roll(up, -1, 0) & (grown > .05), 'sculk')
    s.put(np.roll(down, 1, 0) & (grown > .25), 'sculk')
    s.put(up & clear & (pick < .020 * much), 'sculk_sensor[power=0,sculk_sensor_phase=active,waterlogged=false]')
    s.put(up & clear & (pick > .03) & (pick < .03 + .008 * much), 'sculk_shrieker[can_summon=true,shrieking=false,waterlogged=false]')
    s.put(up & clear & (pick > .06) & (pick < .06 + .018 * much), SOUL % 'false')
    s.put(down & clear & (pick < .016 * much), SOUL % 'true')


LOOK = Look(rock, 'deepslate_tiles', dress, (), glow=8, many=.02)


def GATE():
    return passage(LOOK, 119)


def sunken(t):
    """A hall whose pool is sculk and still water, lit by soul fire."""
    s = hall(t, LOOK, 'deepslate_bricks', 'deepslate_tiles', 'polished_deepslate', 'chiseled_deepslate', 'deepslate_brick_slab[type=bottom,waterlogged=false]', 'polished_deepslate_wall[up=true]', SOUL % 'true',
             post=SOUL % 'false', seed=119, sky=False)
    walls = s.is_('deepslate_bricks', 'deepslate_tiles')
    s.put(walls & (s.r.random(s.n) < .22), 'cracked_deepslate_bricks')
    near = walls & (np.roll(s.is_('air'), 1, 0) | np.roll(s.is_('air'), 1, 1) | np.roll(s.is_('air'), -1, 1) | np.roll(s.is_('air'), 1, 2) | np.roll(s.is_('air'), -1, 2))
    s.put(near & (s.noise(8, 3) > .25), 'sculk')
    # Basins of soul fire on every second column, on the side of the middle.
    far, _ = s.away(t)
    s.put(s.is_('air') & (far < 14) & (far > 3.5) & (s.r.random(s.n) < .0022), 'light[level=11,waterlogged=false]')
    return join(s, t, GATE())


def street(t):
    """The city of the picture, once more somewhere else: the way crosses its street and leaves beside the great frame."""
    s = inside(t, 'city', START, GATE())
    # Rock from the passage out to the wall of the cave, so that it does not stand there alone.
    last = np.array(t.last)
    y, z = s.Y + START[1], s.Z + START[2]
    side = (s.X > last[0] - 9) & (z < last[2] + START[2] + 4) & (y > 5) & (s.Y < 8 + 4 * s.noise(9, 2) - np.maximum(0, last[0] - 4 - s.X)) & s.is_('air')
    far, _ = s.away(t)
    rock(s, side & (far > 5), s.noise(16, 3, 2.2))
    gateway(s, t, 'deepslate_bricks', 'chiseled_deepslate', SOUL % 'false', 'polished_deepslate_wall[up=true]')
    return join(s, t, GATE())


def out(t):
    return join(into(t, LOOK, CITY, 9, wide=17, water='deepslate_tiles'), t, GATE())


def build(name, t):
    return {'a': sunken, 'b': street, 'e': out}[name](t)


START = (6, 15, 60)
AT = (3964, 102, 5454)
FILM = Film('1.19', -3, LENS, [
    Take('a', (8000, 180, 8000), 13, [(30, 1, 4), (40, 1.8, 7.5), (50, 1.8, 8.5), (60, .8, 7)], last=(76, 0, 0), looks=[(.25, 14, 2), (.55, -22, -4), (.8, -6, -2)]),
    Take('b', (8000, 180, 8300), 13, [(30, 1, 2), (42, 2, -3), (54, 2.5, -14)], last=(74, 0, -27), looks=[(.25, 6, -4), (.55, 34, 2), (.8, 26, 4)]),
    Take('e', AT, 11, [(27, .3, 2)], final=(CITY[0] + 6 - AT[0], CITY[1] + 12.5 - AT[1], CITY[2] + 58 - AT[2], -92, -13, 78), run=5),
], build)

if __name__ == '__main__':
    FILM.main()
