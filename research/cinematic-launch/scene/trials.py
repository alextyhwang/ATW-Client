"""trials.py: the flight for 1.21, Tricky Trials: through a tall chamber of tuff and copper with its galleries, through an arena where the trial spawners
burn, and into the great nave of its menu picture. See takes.py for what it understands."""
import numpy as np
from sets import LIGHT, Look, gateway, join, passage
from takes import BACK, LONG, Film, Room, Take, ease

NAVE = (4000, 90, 4900)      # where hall.vox of scripts/scenes stands
LENS = 64
BULB, SOUL = 'waxed_copper_bulb[lit=true,powered=false]', 'soul_lantern[hanging=%s,waterlogged=false]'


def rock(s, where, band):
    s.put(where, 'tuff_bricks')
    s.put(where & (band > .35), 'polished_tuff')
    s.put(where & (band < -.45), 'tuff')
    s.put(where & (np.abs(s.Y - 5) < .6), 'waxed_exposed_cut_copper')
    s.put(where & (np.abs(s.Y - 4) < .6) & (s.X.astype(int) % 5 == 0), 'chiseled_tuff_bricks')


def dress(s, clear, much):
    if much < 2:
        return
    # Of the passage only: a lamp in the wall every few blocks.
    air = s.is_('air')
    solid = s.is_('tuff', 'polished_tuff', 'chiseled', 'waxed')
    wall = solid & (np.roll(air, 1, 1) | np.roll(air, -1, 1))
    s.put(wall & (s.X.astype(int) % 6 == 2) & (s.Y.astype(int) == 2), BULB)
    s.put(wall & (s.X.astype(int) % 6 == 5) & (s.Y.astype(int) == 2), 'waxed_oxidized_copper_bulb[lit=true,powered=false]')


LOOK = Look(rock, 'waxed_cut_copper', dress, (), glow=8, many=.02, rough=.25)


def shell(t, wide, high, deep, seed):
    """A straight room of bricks around the way, and what it takes to furnish it: its middle, floor and roof."""
    last = t.last[0]
    s = Room((-14, -deep - 8, -wide - 14), (last + LONG + 28, deep + high + 20, 2 * wide + 40), seed)
    rock(s, np.ones(s.n, bool), s.noise(14, 3))
    x0, x1 = LONG + 5, last - BACK - 4
    mid = 6
    box = (s.X >= x0) & (s.X <= x1) & (np.abs(s.Z - mid) <= wide) & (s.Y > -deep) & (s.Y < high)
    s.put(box, 'air')
    # From the passages into the room the walls fall back.
    for a, b in ((LONG - 1, x0 + 1), (x1 - 1, last - BACK + 1)):
        far, _ = s.away(t)
        open_ = 3.4 + 2.4 * (np.abs(s.X - (a if a < 40 else b)) / 6).clip(0, 1)
        s.put((s.X >= a) & (s.X <= b) & (far < open_) & (s.Y > -2.4), 'air')
    return s, x0, x1, mid, box


def lamp(s, x, y, z, warm=True, chain=0):
    ring = 'waxed_copper_grate[waterlogged=false]' if warm else 'waxed_oxidized_copper_grate[waterlogged=false]'
    light = BULB if warm else 'waxed_exposed_copper_bulb[lit=true,powered=false]'
    for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)):
        s.set(x + dx, y, z + dz, light if not dx and not dz else ring)
    for dx, dz in ((2, 0), (-2, 0), (0, 2), (0, -2)):
        s.set(x + dx, y, z + dz, light)
    for h in range(1, chain):
        s.set(x, y + h, z, 'iron_chain[axis=y,waterlogged=false]')


def tower(t):
    """A tall chamber: galleries on three floors, copper that is new on one side and green on the other, water far below."""
    wide, high, deep = 17, 24, 15
    s, x0, x1, mid, box = shell(t, wide, high, deep, 121)
    z = s.Z - mid
    side = np.where(z > 0, 1, 0)
    pick = s.r.random(s.n)
    floor = box & (s.Y == -deep + 1)
    s.put(floor, 'waxed_cut_copper')
    s.put(floor & (np.abs(z) < 7), 'water')
    s.put(np.roll(floor & (np.abs(z) < 7), -1, 0), 'waxed_oxidized_cut_copper')
    s.put(np.roll(floor & (np.abs(z) < 7) & (pick < .06), -1, 0), 'sea_lantern')
    # Pilasters and bands on the walls.
    skin = (np.abs(np.abs(z) - wide - 1) < .5) & (s.X >= x0) & (s.X <= x1) & (s.Y > -deep) & (s.Y < high)
    at = (s.X - x0).astype(int) % 9
    level = (s.Y + deep).astype(int) % 11
    s.put(skin & (level == 9), 'waxed_chiseled_copper')
    s.put(skin & (level == 9) & (side == 0), 'waxed_oxidized_chiseled_copper')
    s.put(skin & (level < 8) & (at > 2) & (at < 8), 'waxed_exposed_cut_copper')
    s.put(skin & (level < 8) & (at > 2) & (at < 8) & (side == 0), 'waxed_oxidized_cut_copper')
    s.put(skin & (level < 8) & (at == 5), 'chiseled_tuff_bricks')
    pillar = box & (np.abs(np.abs(z) - wide + 1.5) < 2) & (at < 3)
    s.put(pillar, 'tuff_bricks')
    s.put(pillar & (level == 9), 'chiseled_tuff_bricks')
    s.put(pillar & (level == 4) & (at == 1) & (np.abs(z) < wide - 2.5), BULB)
    # Galleries with rails.
    for y in (-deep + 11, -deep + 22, -deep + 33):
        deck = box & (s.Y == y) & (np.abs(z) > wide - 7) & ~pillar
        s.put(deck, 'waxed_weathered_copper_grate[waterlogged=false]')
        s.put(deck & (side == 1), 'waxed_copper_grate[waterlogged=false]')
        edge = box & (np.abs(np.abs(z) - wide + 7) < .6)
        s.put(edge & (s.Y == y), 'waxed_cut_copper')
        s.put(edge & (s.Y == y + 1), 'waxed_exposed_copper_bars[east=true,west=true,north=false,south=false,waterlogged=false]')
        s.put(edge & (s.Y >= y + 1) & (s.Y < y + 3) & (at == 1), 'chiseled_tuff')
        for x in range(int(x0) + 10, int(x1), 9):
            for k in (-1, 1):
                s.set(x, y + 3, mid + k * (wide - 7), (SOUL % 'false') if k < 0 else 'lantern[hanging=false,waterlogged=false]')
    # Bridges across, below and above the way.
    for x, y in ((x0 + 12, -deep + 11), (x0 + 30, -deep + 11), (x0 + 21, -deep + 33)):
        b = box & (np.abs(s.X - x) < 2.5) & (np.abs(z) < wide - 6)
        s.put(b & (s.Y == y), 'waxed_cut_copper')
        s.put(b & (s.Y == y) & (np.abs(s.X - x) < 1), 'waxed_copper_grate[waterlogged=false]')
        s.put(b & (s.Y == y + 1) & (np.abs(s.X - x) > 1.6), 'waxed_copper_bars[east=false,west=false,north=true,south=true,waterlogged=false]')
    for x, y, w in ((x0 + 8, 13, 0), (x0 + 24, 10, 1), (x0 + 38, 14, 1)):
        lamp(s, x, y, mid + (4 if w else -4), bool(w), high - y)
    gateway(s, t, 'waxed_cut_copper', BULB, 'lantern[hanging=false,waterlogged=false]', 'chiseled_tuff')
    s.put(s.is_('air') & box & (pick < .003), LIGHT % 9)
    return s


def arena(t):
    """The trial: spawners that burn blue in the middle, vaults in the walls, pots and fires around."""
    wide, high, deep = 19, 15, 7
    s, x0, x1, mid, box = shell(t, wide, high, deep, 122)
    z = s.Z - mid
    cx = (x0 + x1) / 2
    pick = s.r.random(s.n)
    ring = np.sqrt(((s.X - cx) / 1.25) ** 2 + z ** 2)
    floor = box & (s.Y == -deep + 1)
    s.put(floor, 'polished_tuff')
    s.put(floor & (ring % 5 < 1), 'chiseled_tuff')
    s.put(floor & (ring < 12), 'waxed_cut_copper')
    s.put(floor & (np.abs(ring - 9) < 1), 'waxed_oxidized_copper_grate[waterlogged=false]')
    s.put(np.roll(floor & (np.abs(ring - 9) < 1), -1, 0), 'waxed_oxidized_copper_bulb[lit=true,powered=false]')
    s.put(floor & (ring < 5), 'waxed_oxidized_cut_copper')
    # Steps up to the walls.
    for k in (1, 2):
        s.put(box & (s.Y == -deep + 1 + k) & (ring > 15 + 2 * k), 'tuff_bricks')
        s.put(box & (s.Y == -deep + 1 + k) & (np.abs(ring - 15.5 - 2 * k) < .5), 'polished_tuff')
    # A round roof with ribs.
    dome = box & (s.Y > 5 + 9 * np.sqrt(np.clip(1 - (ring / 21) ** 2, 0, 1)))
    s.put(dome, 'tuff_bricks')
    s.put(dome & (np.abs(np.abs(np.arctan2(z, s.X - cx)) % (np.pi / 4) - np.pi / 8) < .05), 'waxed_oxidized_cut_copper')
    # Eight pillars with fires at their feet.
    for i in range(8):
        a = i * np.pi / 4 + np.pi / 8
        x, zz = cx + 1.25 * 14 * np.cos(a), mid + 14 * np.sin(a)
        for h in range(2, 16):
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    s.set(x + dx, -deep + h, zz + dz, 'chiseled_tuff_bricks' if h % 6 == 0 else 'waxed_oxidized_copper' if h == 2 else 'tuff_bricks')
        fx, fz = cx + 1.25 * 11.5 * np.cos(a), mid + 11.5 * np.sin(a)
        s.set(fx, -deep + 2, fz, 'chiseled_tuff')
        s.set(fx, -deep + 3, fz, 'soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]' if zz < mid else 'campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]')
        s.set(x - 2 * np.cos(a), 1, zz - 2 * np.sin(a), 'waxed_oxidized_copper_grate[waterlogged=false]')
        s.set(x - 2 * np.cos(a), 2, zz - 2 * np.sin(a), SOUL % 'false' if zz < mid else 'lantern[hanging=false,waterlogged=false]')
    for dx, dz, bad in ((-8, 0, True), (8, 0, True), (0, -6, False), (0, 6, True)):
        s.set(cx + dx, -deep + 1, mid + dz, 'waxed_chiseled_copper')
        s.set(cx + dx, -deep + 2, mid + dz, f'trial_spawner[ominous={"true" if bad else "false"},trial_spawner_state=active]')
    # Vaults in niches of both walls.
    for x in range(int(x0) + 6, int(x1) - 2, 8):
        for k, face in ((-1, 'south'), (1, 'north')):
            zz = mid + k * (wide + 1)
            for h in range(4, 9):
                for dx in (-1, 0, 1):
                    s.set(x + dx, -deep + h, zz, 'air')
                    s.set(x + dx, -deep + h, zz + k, 'waxed_oxidized_chiseled_copper' if k < 0 else 'waxed_chiseled_copper')
            s.set(x, -deep + 4, zz, f'vault[facing={face},ominous={"true" if (x // 8) % 2 else "false"},vault_state=active]')
            s.set(x, -deep + 8, zz, BULB if k > 0 else 'waxed_oxidized_copper_bulb[lit=true,powered=false]')
    for _ in range(12):
        a, r = s.r.uniform(0, 6.28), s.r.uniform(12.5, 16)
        x, zz = cx + 1.25 * r * np.cos(a), mid + r * np.sin(a)
        if s.get(x, -deep + 2, zz).endswith('air'):
            s.set(x, -deep + 2, zz, 'decorated_pot[facing=west,cracked=false,waterlogged=false]')
    lamp(s, round(cx) - 9, 9, mid - 3, False, 6)
    lamp(s, round(cx) + 9, 9, mid + 4, True, 6)
    gateway(s, t, 'waxed_oxidized_cut_copper', 'waxed_oxidized_copper_bulb[lit=true,powered=false]', SOUL % 'false', 'chiseled_tuff')
    s.put(s.is_('air') & box & (pick < .003), LIGHT % 9)
    return s


def nave(t):
    """Only the passage before the nave's open end."""
    x0 = NAVE[0] - t.at[0]
    s = Room((-14, -14, -24), (x0 + 16, 34, 52), 5)
    rock(s, s.X < x0 + 1, s.noise(14, 3))
    go = ease((s.X - LONG + 2) / 6)
    s.put((s.X > LONG - 1) & (s.X < x0 + 2) & (np.abs(s.Z - np.interp(s.X[0, 0], t.p[:, 0], t.p[:, 2])[None, None]) < 3.4 + 3 * go) & (np.abs(s.Y - 1) < 4 + 2 * go), 'air')
    s.a[s.X > x0 + 1] = 0
    return s


def build(name, t):
    return join({'a': tower, 'b': arena, 'e': nave}[name](t), t, passage(LOOK, 121))


AT = (3966, 99, 4920)
FILM = Film('1.21', 0, LENS, [
    Take('a', (8000, 180, 6000), 13, [(30, 1, 4), (40, 2, 7.5), (50, 2, 8.5), (60, 1, 7)], last=(76, 0, 0), looks=[(.25, 14, 5), (.55, -24, -3), (.8, -8, 0)]),
    Take('b', (8000, 180, 6300), 13, [(30, 1, 4.5), (41, 1.5, 8.5), (52, 1.5, 9.5), (62, .8, 7.5)], last=(78, 0, 0), looks=[(.2, 16, 5), (.5, -28, 7), (.8, -12, 3)]),
    Take('e', AT, 11, [(28, .4, 3.2)], final=(NAVE[0] + 12 - AT[0], NAVE[1] + 9 - AT[1], NAVE[2] + 26 - AT[2], -91, -6, LENS)),
], build)

if __name__ == '__main__':
    FILM.main()
