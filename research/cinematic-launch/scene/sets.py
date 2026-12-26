"""sets.py: places that more than one version's flight is built from: the passage, a hall with columns, the way into a cave of scripts/scenes.
What they are made of comes from the version, as a Look."""
import numpy as np
from takes import BACK, LONG, Room, bent, drips, ease, spike

LIGHT = 'light[level=%d,waterlogged=false]'


class Look:
    """rock(s, where, band) fills cells with the version's stone. floor: what lies on the ground of the passage. dress(s, clear, much) puts the small
    things on the rock that is there: spikes, crystals, plants; much is about 1. solid: how the names of its rock begin. rough: 0 for walls that
    somebody built."""
    def __init__(s, rock, floor, dress, solid, glow=9, many=.02, band=(16, 3, 2.2), rough=1.):
        s.rock, s.floor, s.dress, s.solid, s.glow, s.many, s.band, s.rough = rock, floor, dress, solid, glow, many, band, rough


def mouth(x, last):
    """0 in the passages, 1 where a place is as wide as it gets."""
    return ease((x - LONG + 3) / 16) * ease((last - BACK + 3 - x) / 16)


def along(s, t):
    """y and z of the camera's way at each x."""
    return [np.interp(s.X[0, 0], t.p[:, 0], t.p[:, k])[None, None] for k in (1, 2)]


def hang(s, name, clear, chance, longest=5):
    """Spikes that hang from the rock."""
    _, down, _ = s.faces(s.is_('air'), s.a > 0)
    down &= ~np.roll(s.is_('air', 'water', 'light['), -1, 0) & clear & (s.r.random(s.n) < chance)
    for y, z, x in np.argwhere(down):
        drips(s, name, x, y, z, int(s.r.integers(1, longest + 1)), -1)


def beam(s, x, y, z, wide, rough):
    """A shaft to the sky along the light of the morning sun (time 1500, and the shader pack's tilt of its path): it comes in over the far end."""
    k = s.Y - y
    s.put((k > -2) & (((s.X - x - 3.15 * k) / 2.6) ** 2 + (s.Z - z - .84 * k) ** 2 < (wide + rough) ** 2), 'air')


def passage(look, seed=264):
    s = Room((-BACK, -11, -17), (BACK + LONG + 1, 26, 34), seed)
    dy, dz, ledge = bent(s)
    n1, n2 = s.noise(9, 3) * look.rough, s.noise(5, 2) * look.rough
    look.rock(s, np.sqrt(dz ** 2 + dy ** 2) < 9.5 + n1, s.noise(*look.band))
    hole = np.sqrt((dz / (3.3 + n1 * .7 - ledge)) ** 2 + (dy / (3.7 + n2 * .8)) ** 2) < 1
    s.put(hole, 'air')
    s.put(hole & (dy < -2.6), look.floor)
    s.put(hole & (dy < -1.7) & (np.abs(dz) > 2.3), look.floor)
    look.dress(s, np.abs(dz) + np.abs(dy) > 2.4, 2)
    if look.glow:
        s.put(s.is_('air') & (s.r.random(s.n) < look.many), LIGHT % look.glow)
    # The way itself stays free.
    s.put((np.abs(dz) < 1.6) & (np.abs(dy) < 1.4) & (s.a > 0) & ~s.is_('light['), 'air')
    return s


def join(s, t, gate, free=1.7):
    """Puts the passages into a place, and frees the camera's way between them."""
    s.paste(gate)
    if t.last:
        s.paste(gate, t.last)
    far, _ = s.away(t)
    s.put((far < free) & ~s.is_('air', 'light[', 'water') & (s.X > LONG) & (s.X < (t.last[0] - BACK if t.last else 1e9)) & (s.a > 0), 'air')
    return s


def into(t, look, cave, level, wide=13, seed=11, high=60, clear=3.6, water='water'):
    """The way out of the last passage into a cave that scripts/scenes builds, which begins at the place cave (stamp it first). level: its water."""
    s = Room((-14, -14, -30), (t.final[0] and int(t.final[0]) + 26, high, 72), seed)
    x0, y0 = cave[0] - t.at[0], cave[1] - t.at[1]
    go = ease((s.X - LONG + 2) / max(6, x0 - LONG + 6))
    wy, wz = along(s, t)
    n1, n2 = s.noise(12, 3), s.noise(6, 2)
    d = np.sqrt((s.Z - wz) ** 2 + ((s.Y - wy) * .95) ** 2)
    r = 4 + go * wide + n1 * (1 + 2 * go)
    hull = d < r + 7 + n2 * 2
    look.rock(s, hull, s.noise(20, 3, 2.2))
    hole = hull & (d < r)
    s.put(hole, 'air')
    s.put(hole & (s.Y <= y0 + level), water)
    s.put(hole & (s.Y <= y0 + level) & ((n1 > .05) | (s.X < LONG + 6)), look.floor)
    far, _ = s.away(t)
    look.dress(s, far > 2.6, 1)
    s.a[s.X >= x0 + 1] = 0
    # In the cave nothing hangs right before the camera.
    s.put((s.X >= x0 - 1) & (s.Y > y0 + level) & (far < clear), 'air')
    return s


def gateway(s, t, brick, trim, post, wall):
    """An arch of bricks where a room ends, with lamps beside it, so that the last seconds before the passage are not plain dark rock."""
    x0, (_, y, z) = t.last[0] - BACK - 1, t.place(t.into)
    q = np.sqrt((s.Z - z) ** 2 + ((s.Y - y) * .95) ** 2)
    for x, name, low, high in ((x0, brick, 3.6, 6.4), (x0 - 1, trim, 4.2, 5.4)):
        s.put((np.abs(s.X - x) < .6) & (q > low) & (q < high) & (s.Y > y - 4), name)
    for dx, dz in ((-2, -5), (-2, 5), (-6, -7), (-6, 7)):
        for h in range(-12, 0):
            if s.get(x0 + dx, y + h, z + dz).endswith(('air', '')) and not s.get(x0 + dx, y + h - 1, z + dz).endswith('air'):
                for k, name in enumerate((wall, wall, post)):
                    s.set(x0 + dx, y + h + k, z + dz, name)
                break
    s.put(s.is_('air') & (s.X > x0 - 16) & (s.X < x0) & (s.r.random(s.n) < .012), LIGHT % 12)


def hall(t, look, brick, tile, trim, carved, slab, wall, lamp, post='lantern[hanging=false,waterlogged=false]', seed=7, roof=21, bright='sea_lantern', pool='water', sky=True):
    """A hall of a version's bricks, built into a cave, with a pool in the middle and, with sky, a hole in the roof over it. The camera slides through its columns."""
    last = t.last[0]
    s = Room((-14, -14, -30), (last + LONG + 28, roof + 31, 76), seed)
    mid_z, floor_y = 6, -7
    x0, x1 = LONG + 6, last - BACK - 5
    _, way = along(s, t)
    go = mouth(s.X, last)
    n1, n2, n3 = s.noise(18, 3), s.noise(9, 2), s.noise(5, 2)
    look.rock(s, np.ones(s.n, bool), s.noise(22, 3, 2.4))
    z = s.Z - (mid_z * go + way * (1 - go))
    y = s.Y - .6
    open_ = np.sqrt((z / (4 + go * 19 + n1 * (1 + 2.5 * go))) ** 2 + ((y - go * 5) / (4 + go * (roof - 4) + n2 * (1 + 2 * go))) ** 2) < 1
    s.put(open_, 'air')
    inside = (s.X > x0) & (s.X < x1)
    ground = open_ & (s.Y <= floor_y + np.where(inside, 0, 3 * (1 - go)))
    s.put(ground, look.floor)
    lines = (np.abs(s.X % 8 - 4) < 1) | (np.abs((s.Z - mid_z) % 8 - 4) < 1)
    flat = ground & (s.Y == floor_y) & inside
    s.put(flat, tile)
    s.put(flat & lines, brick)
    s.put(flat & lines & (s.r.random(s.n) < .10), carved)
    mid = (x0 + x1) / 2
    round_ = np.sqrt(((s.X - mid) / 13) ** 2 + ((s.Z - mid_z) / 5) ** 2)
    s.put(ground & (round_ < 1.16) & (s.Y == floor_y), trim)
    s.put(ground & (round_ < 1) & (s.Y == floor_y), pool)
    s.put(ground & (round_ < 1) & (s.Y < floor_y), brick)
    s.put(ground & (round_ < .92) & (s.Y == floor_y - 1) & (s.r.random(s.n) < .12), bright)
    rows, places = (mid_z - 11, mid_z + 11), range(int(x0) + 3, int(x1), 9)
    corners = ((-1, -1), (-1, 1), (1, -1), (1, 1))

    def ring(x, h, z_, r, name):
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                s.set(x + dx, floor_y + h, z_ + dz, name)

    for row in rows:
        for i, x in enumerate(places):
            broken = (row > mid_z and i == 1) or (row < mid_z and i == 4)
            for h in range(1, (5 if broken else roof - floor_y) + 1):
                ring(x, h, row, 1, carved if h % 6 == 0 else brick)
                if h % 6 == 0:
                    for dx, dz in corners:
                        s.set(x + dx, floor_y + h, row + dz, trim)
            ring(x, 1, row, 2, tile)
            for dx, dz in corners:
                s.set(x + 2 * dx, floor_y + 2, row + 2 * dz, slab)
            if broken:
                for _ in range(26):
                    a, r = s.r.uniform(0, 6.28), s.r.uniform(1, 4)
                    s.set(x + r * np.cos(a), floor_y + 1 + (r < 2), row + r * np.sin(a), s.r.choice([brick, tile, slab]))
                continue
            ring(x, 13, row, 2, trim)
            s.set(x, floor_y + 12, row + (2 if row < mid_z else -2), lamp)
    arch = np.zeros(s.n, bool)
    for x in places:      # across: round arches that carry the roof
        q = np.sqrt((s.Z - mid_z) ** 2 + ((s.Y - (floor_y + 13)) * 1.05) ** 2)
        arch |= (np.abs(s.X - x) < 1.6) & (q > 10) & (q < 12.4) & (s.Y > floor_y + 13)
    for row in rows:      # along: small arches
        u = (s.X - places[0]) % 9 - 4.5
        q = np.sqrt(u ** 2 + ((s.Y - (floor_y + 11)) * .9) ** 2)
        arch |= (np.abs(s.Z - row) < 1.3) & (q > 3.6) & (s.Y > floor_y + 11) & (s.Y < floor_y + 17) & (s.X > places[0]) & (s.X < places[-1])
    arch &= s.is_('air')
    s.put(arch, brick)
    s.put(arch & (n2 > .3), tile)
    s.put(arch & (n3 > .85), trim)
    if sky:
        beam(s, mid + 10, 9, mid_z - 1, 3.6, n3)
        beam(s, mid + 21, 8, mid_z + 3, 2.6, n3)
    for x in range(int(x0) + 7, int(x1) - 2, 9):
        for dz in (-7, 7):
            for h in (1, 2):
                s.set(x, floor_y + h, mid_z + dz, wall)
            s.set(x, floor_y + 3, mid_z + dz, post)
    far, _ = s.away(t)
    look.dress(s, far > 2.6, 1)
    gateway(s, t, brick, trim, post, wall)
    s.put(s.is_('air') & (far < 16) & (far > 3) & (s.r.random(s.n) < .002), LIGHT % 10)
    return s


def cavern(t, look, floor, pools=True, bed='clay', rim='stone', bright='sea_lantern', seed=8, wide=21, high=15, deep=9):
    """A long wide cave whose floor rises to both sides in steps, with pools in them. floor(s, fill, top) covers the ground."""
    last = t.last[0]
    s = Room((-14, -18, -34), (last + LONG + 28, 60, 84), seed)
    wy, wz = along(s, t)
    go = mouth(s.X, last)
    n1, n2 = s.noise(22, 3), s.noise(10, 3)
    look.rock(s, np.ones(s.n, bool), s.noise(24, 3, 3.2))
    z, y = s.Z - wz - 2 * go, s.Y - wy
    open_ = np.sqrt((z / (4 + go * wide + n1 * (1 + 5 * go))) ** 2 + ((y - 4 * go) / (4 + go * high + n2 * (1 + 2.5 * go))) ** 2) < 1
    s.put(open_, 'air')
    base = -deep * go - 2.6 * (1 - go) + np.maximum(0, np.abs(z) - 5) * .52 * go + n1[14:15] * 2.2 * go
    q = np.floor(base / 2) * 2
    f = base / 2 - np.floor(base / 2)
    fill = open_ & (y <= q + .6)
    top = fill & ~np.roll(fill, -1, 0)
    floor(s, fill, top)
    if pools:
        s.put(top & (f > .22) & (f < .95) & (go > .5), 'water')
        for i in range(4):      # a pool has a rim: no water beside open air
            wa, ai = s.is_('water'), s.is_('air')
            leak = np.zeros_like(wa)
            for axis in (1, 2):
                for k in (1, -1):
                    leak |= wa & np.roll(ai, k, axis)
            s.put(leak, rim)
        wa = s.is_('water')
        under = np.roll(wa, -1, 0) & ~wa & (s.a > 0)
        s.put(under, bed)
        s.put(under & (s.r.random(s.n) < .16), bright)
    return s


def teeth(s, t, solid, pick, many=30, long=(4, 11), thick=(.14, .22), up=False, tip=None, room=4.):
    """Great spikes that hang into a cave beside and above the way, or with up stand on its floor. pick(k, d, r): their blocks. tip: what the thin end is made of."""
    last = t.last[0]
    far, _ = s.away(t)
    above, below, _ = s.faces(s.is_('air'), s.is_(*solid))
    spots = np.argwhere((above if up else below) & ((s.Y < 3) if up else (s.Y > 6)) & (s.X > LONG + 4) & (s.X < last - BACK - 4))
    s.r.shuffle(spots)
    done = []
    for y, z, x in spots:
        if len(done) >= many:
            break
        n = s.r.uniform(*long)
        a, b = (y, y + int(n) + 4) if up else (max(0, y - int(n) - 4), y + 1)
        r = n * s.r.uniform(*thick)
        if any((x - i) ** 2 + (z - k) ** 2 < 34 for i, k in done) or far[a:b, z, x].min() < room + r:
            continue
        ex, ey, ez = spike(s, x, y - 2 if up else y + 2, z, n + 2, r, 1 if up else -1, pick, .04)
        if tip:
            drips(s, tip, ex, ey, ez, int(s.r.integers(2, 5)), 1 if up else -1)
        done.append((x, z))


def forest(t, look, trunk, leaves, ground, under='dirt', strands=None, flowers=(), thick=1, tall=(15, 24), gap=8.5, seed=3, wide=46, roof=.62, crown=6.2, log='[axis=y]'):
    """Old trees around the way, on ground that rises to both sides, so that nobody sees where it ends. leaves: names, one for each tree. strands:
    (upper, tip): what hangs from the crowns. flowers: (name, share) on the ground. roof: how much of the crowns is there; the rest lets the sun through."""
    last = t.last[0]
    s = Room((-14, -14, -wide + 6), (last + LONG + 28, 54, 2 * wide), seed)
    wy, wz = along(s, t)
    go = mouth(s.X, last)
    n1, n2, n3 = s.noise(20, 3), s.noise(8, 2), s.noise(5, 2)
    z = s.Z - wz
    top = wy - 2.6 * (1 - go) - go * (5.2 - 1.6 * n1[14:15]) + np.maximum(0, np.abs(z) - 13) ** 1.35 * .20 + np.maximum(0, np.abs(s.X - last / 2 - 6) - last / 2 - 14) * .8
    solid = s.Y <= top
    s.put(solid, under)
    skin = solid & (s.Y > top - 1)
    s.put(skin, ground)
    far, _ = s.away(t)
    h = np.where(solid.any(0), solid.shape[0] - 1 - solid[::-1].argmax(0), 0)
    done = []
    order = [(x, k) for x in range(4, s.n[2] - 4) for k in range(4, s.n[1] - 4)]
    s.r.shuffle(order)
    crowns = np.zeros(s.n, bool)
    kind = np.zeros(s.n, np.uint8)
    for x, k in order:
        j = h[k, x]
        if any((x - a) ** 2 + (k - b) ** 2 < (gap * m) ** 2 for a, b, m in done) or far[min(j + 6, s.n[0] - 1), k, x] < 4.2 + thick:
            continue
        up = int(s.r.integers(*tall))
        m = s.r.uniform(.8, 1.25)
        done.append((x, k, m))
        for q in range(-2, up):
            for dx in range(thick):
                for dz in range(thick):
                    s.one(x + dx, j + q, k + dz, trunk + log)
            if q < 2:      # roots
                for dx, dz in ((-1, 0), (thick, 0), (0, -1), (0, thick)):
                    if s.r.random() < .75 - .3 * q:
                        s.one(x + dx, j + q, k + dz, trunk + log)
        r = crown * m
        d = ((s.X - s.corner[0] - x - thick / 2) / r) ** 2 + ((s.Z - s.corner[2] - k - thick / 2) / r) ** 2 + ((s.Y - s.corner[1] - j - up) / (r * .5)) ** 2
        new = (d < 1 + .35 * n3) & ~crowns
        crowns |= new
        kind[new] = 1 + int(s.r.integers(len(leaves)))
    crowns &= (s.a == 0) & (far > 3.4) & ((n2 + 1) / 2 < roof + .25)
    for i, name in enumerate(leaves):
        s.put(crowns & (kind == i + 1), f'{name}[distance=1,persistent=true,waterlogged=false]')
    pick = s.r.random(s.n)
    if strands:
        below = np.roll(crowns, -1, 0) & (s.a == 0)
        for y, k, x in np.argwhere(below & (pick < .13)):
            n = int(s.r.integers(1, 7))
            for q in range(n):
                if y - q < 1 or s.a[y - q, k, x] or far[y - q, k, x] < 3:
                    break
                s.one(x, y - q, k, strands[0] if q < n - 1 else strands[1])
    up = np.roll(skin, 1, 0) & (s.a == 0)
    low = 0.
    patch = s.noise(9, 2)
    for name, share in flowers:
        s.put(up & (pick >= low) & (pick < low + share * (1 + patch)), name)
        low += share * 2
    return s


def brook(s, t, ground, bed, rooted=(), light='sea_lantern'):
    """Puts a shallow brook along the way of a forest, so that it catches the sky. rooted: what stands in it and stays."""
    wz = np.interp(s.X[0, 0], t.p[:, 0], t.p[:, 2])[None, None]
    line = np.abs(s.Z - wz - 1.5 - 1.6 * np.sin(s.X / 9)) < 2.7 + .8 * s.noise(9, 2)
    earth = s.is_(ground, 'dirt')
    skin = earth & ~np.roll(earth, -1, 0)
    level = int(np.median(s.Y[skin & line & (s.X > LONG) & (s.X < t.last[0] - BACK)]))
    wet = line & (s.X > LONG + 5) & (s.X < t.last[0] - BACK - 5)
    s.put(wet & (s.Y > level - 1) & (s.Y < level + 7) & ~s.is_(*(rooted or ('none',))), 'air')
    s.put(wet & (s.Y <= level - 1) & (s.Y > level - 3), 'water')
    s.put(wet & (s.Y == level - 3), bed)
    s.put(wet & (s.Y == level - 3) & (s.r.random(s.n) < .10), light)
    return s


def inside(t, name, start, gate, seed=5, free=1.9):
    """A take through a place that scripts/scenes built (built/NAME.vox), stamped once more somewhere else: the way begins at the place's cell START
    (x, y, z), and a passage leads in and out. So the flight shows the place of the menu's picture from within, and the picture itself stays as it is."""
    import gzip, os, struct
    from pathlib import Path
    with gzip.open(Path(os.environ['SCENES_LAB']) / f'built/{name}.vox') as f:
        names = [f.read(struct.unpack('>H', f.read(2))[0]).decode() for _ in range(struct.unpack('>i', f.read(4))[0])]
        x, y, z = struct.unpack('>3i', f.read(12))
        old = np.frombuffer(f.read(), np.uint8).reshape(y, z, x)
    corner = -np.array(start)
    far_x = max(x - start[0], int(t.last[0]) + LONG + 6)
    low = min(-start[1], -14)
    s = Room((min(-start[0], -BACK - 4), low, min(-start[2], -20)), (far_x + max(start[0], BACK + 4), max(y - start[1], 24) - low, max(z - start[2], int(t.last[2]) + 22) + max(start[2], 20)), seed)
    s.names = list(names)
    i, j, k = corner - s.corner
    s.a[j:j + y, k:k + z, i:i + x] = old
    return join(s, t, gate, free)
