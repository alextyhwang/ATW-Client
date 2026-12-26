"""sulfur.py: the flight for 26.2, Chaos Cubed: along the pools and geysers of a sulfur cave, through a bath house of the new bricks where sulfur cubes
are at home, and out into the sulfur cave of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import LIGHT, Look, along, beam, gateway, hall, hang, into, join, mouth, passage
from takes import BACK, LONG, Film, Room, Take, drips, ease, spike

CAVE, LEVEL = (4000, 90, 4300), 6       # where sulfur.vox of scripts/scenes stands
LENS = 60


def rock(s, where, band):
    s.put(where, 'sulfur')
    s.put(where & (band < -.16), 'cinnabar')
    s.put(where & (np.abs(band + .1) < .05), 'tuff')
    s.put(where & (band > .62), 'cinnabar')


def dress(s, clear, much):
    hang(s, 'sulfur_spike', clear, .09 * much)
    solid = ~s.is_('air', 'water', 'light[', 'sulfur_spike') & (s.a > 0)
    up, _, _ = s.faces(s.is_('air'), solid)
    patch = s.noise(8, 2)
    for y, z, x in np.argwhere(up & clear & ((patch > .3) & (s.r.random(s.n) < .14 * much) | (s.r.random(s.n) < .01))):
        if s.names[s.a[y - 1, z, x] - 1].removeprefix('minecraft:') in ('sulfur', 'cinnabar', 'potent_sulfur'):
            drips(s, 'sulfur_spike', x, y, z, int(s.r.integers(1, 4)), 1)


LOOK = Look(rock, 'sulfur', dress, ('sulfur', 'cinnabar', 'tuff'), glow=14, many=.05)


def pools(t):
    """A long cave with steps of pools on both sides, and geysers in some of them."""
    last = t.last[0]
    s = Room((-14, -18, -34), (last + LONG + 28, 60, 84), 26)
    wy, wz = along(s, t)
    go = mouth(s.X, last)
    n1, n2, n3 = s.noise(22, 3), s.noise(10, 3), s.noise(5, 2)
    band = s.noise(24, 3, 3.2)
    rock(s, np.ones(s.n, bool), band)
    z, y = s.Z - wz - 2 * go, s.Y - wy
    open_ = np.sqrt((z / (4 + go * 21 + n1 * (1 + 5 * go))) ** 2 + ((y - 4 * go) / (4 + go * 15 + n2 * (1 + 2.5 * go))) ** 2) < 1
    s.put(open_, 'air')
    # The floor rises to both sides in steps of three, each a pool with a rim.
    base = -9 * go - 2.6 * (1 - go) + np.maximum(0, np.abs(z) - 5) * .52 * go + n1[14:15] * 2.2 * go
    step = 2
    q = np.floor(base / step) * step
    f = base / step - np.floor(base / step)
    fill = open_ & (y <= q + .6)
    top = fill & ~np.roll(fill, -1, 0)
    s.put(fill, 'sulfur')
    s.put(fill & (n3 > .6), 'cinnabar')
    pool = top & (f > .22) & (f < .95) & (go > .5)
    s.put(pool, 'water')
    for i in range(4):      # a pool has a rim: no water beside open air
        wa, ai = s.is_('water'), s.is_('air')
        leak = np.zeros_like(wa)
        for axis in (1, 2):
            for k in (1, -1):
                leak |= wa & np.roll(ai, k, axis)
        s.put(leak, 'polished_sulfur' if i else 'sulfur')
    wa = s.is_('water')
    under = np.roll(wa, -1, 0) & ~wa & (s.a > 0)
    s.put(under, 'potent_sulfur[potent_sulfur_state=wet]')
    s.put(under & (s.r.random(s.n) < .22), 'shroomlight')
    # Geysers: lava, potent sulfur and one block of water, always at work.
    for x, dz in ((33, -8), (42, 9), (52, -9), (60, 8)):
        zc = float(np.interp(x, t.p[:, 0], t.p[:, 2])) + 2 + dz
        i, _, k = s.cell(x, 0, zc)
        col = [j for j in range(3, 40) if s.a[j, k, i] and not s.names[s.a[j, k, i] - 1].endswith(('air', 'water')) and s.names[s.a[j + 1, k, i] - 1].endswith(('air', 'water'))]
        if not col:
            continue
        j = col[0]
        for dx in (-1, 0, 1):
            for dq in (-1, 0, 1):
                s.one(i + dx, j, k + dq, 'polished_sulfur')
                for h in range(1, 4):
                    s.one(i + dx, j + h, k + dq, 'air')
        s.one(i, j, k, 'water')
        s.one(i, j - 1, k, 'potent_sulfur[potent_sulfur_state=continuous]')
        s.one(i, j - 2, k, 'lava')
        print('   geyser at', x, j + s.corner[1], round(zc))
    beam(s, 50, 5, 9, 3.0, n3)
    beam(s, 64, 6, 13, 3.6, n3)
    far, _ = s.away(t)
    # Great spikes above and beside the way.
    _, down, _ = s.faces(s.is_('air'), s.is_('sulfur', 'cinnabar', 'tuff'))
    spots = np.argwhere(down & (s.Y > 6) & (s.X > LONG + 4) & (s.X < last - BACK - 4))
    s.r.shuffle(spots)
    done = []
    for y_, z_, x in spots:
        if len(done) > 34 or any((x - a) ** 2 + (z_ - b) ** 2 < 34 for a, b in done):
            continue
        long = s.r.uniform(4, 11)
        if far[max(0, y_ - int(long) - 4):y_ + 1, z_, x].min() < 4:
            continue
        ex, ey, ez = spike(s, x, y_ + 2, z_, long + 2, long * s.r.uniform(.14, .22), -1, lambda k, d, r: 'cinnabar' if (k // 3) % 3 == 0 else 'sulfur', .04)
        drips(s, 'sulfur_spike', ex, ey, ez, int(s.r.integers(2, 5)), -1)
        done.append((x, z_))
    dress(s, far > 2.8, .8)
    gateway(s, t, 'sulfur_bricks', 'cinnabar_bricks', 'lantern[hanging=false,waterlogged=false]', 'cinnabar_brick_wall[up=true]')
    s.put(s.is_('air') & (far < 16) & (far > 3) & (s.r.random(s.n) < .006), LIGHT % 14)
    return s


def bath(t):
    return hall(t, LOOK, 'sulfur_bricks', 'polished_sulfur', 'polished_cinnabar', 'chiseled_cinnabar', 'cinnabar_brick_slab[type=bottom]', 'cinnabar_brick_wall[up=true]',
                'lantern[hanging=true,waterlogged=false]', bright='shroomlight')


def build(name, t):
    s = {'a': pools, 'b': bath, 'e': lambda t: into(t, LOOK, CAVE, LEVEL)}[name](t)
    return join(s, t, passage(LOOK, 262))


# The menu's camera stands where the still picture was taken, at (9, 24, 58) of the cave.
AT = (3966, 113, 4352)
FILM = Film('26.2', 1, LENS, [
    Take('a', (8000, 180, 5000), 13, [(30, .8, 4), (40, 1.4, 7.5), (50, 1.2, 8.5), (60, .6, 7)], last=(76, 0, 0), looks=[(.25, 12, 3), (.55, -18, 5), (.8, -6, 2)]),
    Take('b', (8000, 180, 5300), 13, [(30, 1.4, 4.5), (41, 2.4, 8.5), (52, 2.4, 9.5), (62, 1.4, 7.5)], last=(78, 0, 0), looks=[(.2, 14, 0), (.5, -26, 4), (.8, -12, 2)]),
    Take('e', AT, 11, [(31, 1, 3.5)], final=(CAVE[0] + 15 - AT[0], CAVE[1] + 24 - AT[1], CAVE[2] + 58 - AT[2], -90, 5, LENS)),
], build)

if __name__ == '__main__':
    FILM.main()
