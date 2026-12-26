"""wild.py: takes in the open, in land the game made itself or that scripts/scenes built. The picture game saves the land ("save" step), a version's way is
planned through it, and what is added is only the hills with the passages in them and what is told by the version."""
import gzip, os, struct
from pathlib import Path
import numpy as np
from takes import BACK, LONG, Room, bent, turn, ease


class Land:
    def __init__(s, name, turned=False):
        """turned: as a turned film sees it (takes.Film)."""
        f = gzip.open(Path(os.environ['SCENES_LAB']) / f'land/{name}.land')
        s.names = [f.read(struct.unpack('>H', f.read(2))[0]).decode().removeprefix('minecraft:') for _ in range(struct.unpack('>i', f.read(4))[0])]
        *corner, x, y, z = struct.unpack('>6i', f.read(24))
        s.corner = np.array(corner)
        s.a = np.frombuffer(f.read(), '>u2').reshape(y, z, x)
        if turned:
            s.a, s.names, s.corner = s.a[:, ::-1, ::-1], [turn(n) for n in s.names], np.array([-corner[0] - x, corner[1], -corner[2] - z])
        s.solid = ~s.are('air', 'cave_air', 'void_air', 'water', 'short_grass', 'tall_grass', 'fern', 'large_fern', 'leaf_litter', 'red_shrub', 'snow[', 'light', 'vine', 'pink_petals',
                         'wildflowers', 'dandelion', 'poppy', 'azure_bluet', 'oxeye', 'cornflower', 'lily', 'allium', 'bush', 'dead_bush', 'firefly', 'sweet_berry', 'seagrass', 'kelp', 'tall_seagrass')
        s.ground = s.solid & ~s.are('leaves', 'log', 'wood', 'bee', 'cactus', 'bamboo', 'mushroom')

    def are(s, *names):
        def like(n):
            n = n.split('[')[0] if not any(q.endswith('[') for q in names) else n
            return any(n == q or n.startswith(q) or ('_' + q) in n for q in names)
        return np.array([like(n) for n in s.names])[s.a]

    def height(s):
        """The y of the highest ground in each column, by z and x."""
        up = s.ground[::-1]
        return np.where(up.any(0), s.ground.shape[0] - 1 - up.argmax(0), 0) + s.corner[1]

    def at(s, x, z):
        return int(s.height()[int(z - s.corner[2]), int(x - s.corner[0])])

    def map(s, out, ways=(), scale=4):
        """A picture from above, with the ways of takes over it."""
        from PIL import Image, ImageDraw
        h = s.height().astype(float)
        top = s.solid[::-1].argmax(0)
        names = s.a[::-1][top, np.arange(h.shape[0])[:, None], np.arange(h.shape[1])[None]]
        colors = {'water': (50, 90, 200), 'red_': (190, 50, 40), 'orange_': (225, 130, 40), 'yellow_': (225, 200, 60), 'leaves': (60, 140, 60), 'grass': (110, 170, 80), 'sand': (220, 210, 150), 'snow': (240, 245, 250),
                  'stone': (130, 130, 130), 'dirt': (130, 95, 65), 'cherry': (240, 160, 200), 'ice': (150, 190, 250), 'log': (90, 60, 40)}
        table = np.array([next((c for k, c in colors.items() if k in n.split('[')[0]), (150, 140, 130)) for n in s.names], float)
        water = s.are('water').any(0) & (s.are('water')[::-1].argmax(0) < top)
        img = table[names]
        img[water] = (50, 90, 200)
        shade = np.clip(1 + (h - np.roll(h, 1, 1)) * .10, .6, 1.4)[..., None]
        img = Image.fromarray(np.clip(img * shade, 0, 255).astype(np.uint8)).resize((h.shape[1] * scale, h.shape[0] * scale), 0)
        d = ImageDraw.Draw(img)
        for x in range(-(-s.corner[0] // 20) * 20, s.corner[0] + h.shape[1], 20):
            d.text(((x - s.corner[0]) * scale, 0), str(x), fill=(255, 255, 255))
        for z in range(-(-s.corner[2] // 20) * 20, s.corner[2] + h.shape[0], 20):
            d.text((0, (z - s.corner[2]) * scale), str(z), fill=(255, 255, 255))
        for t in ways:
            f = np.array(t.way(4, 1))
            xy = [((p[0] + t.home[0] - s.corner[0]) * scale, (p[2] + t.home[2] - s.corner[2]) * scale) for p in f]
            d.line(xy, fill=(255, 255, 255), width=3)
            for p, q in list(zip(f, xy))[::4]:
                y = np.radians(p[3])
                d.line((*q, q[0] - 24 * np.sin(y), q[1] + 24 * np.cos(y)), fill=(255, 0, 255), width=2)
        img.save(out)


def leafy(name):
    return f'{name}[distance=1,persistent=true,waterlogged=false]' if name.endswith('leaves') else name


def hill(look, seed=264, grass='grass_block', under='dirt', plants=(), deep=14, trees=None, bushes=('oak_leaves',), moss='moss_block', cover=.62, face=0., hang=0, front=.05, strands=None):
    """The passage of an open take: a low rock with a cave, grown over with bushes and moss, wide enough below to stand on the land. cover: how much of its sides is
    grown over. face: from 0 to 1, how thick leaves hang over the two ends, which one flies toward: bare rock there is a dull wall. hang: an island
    in the air instead, that reaches so many blocks down in a few points. front: how much light there is on the end one flies toward. strands: (upper, tip):
    what hangs from under an island."""
    s = Room((-BACK, -11 - deep, -19), (BACK + LONG + 1, 28 + deep, 38), seed)
    dy, dz, ledge = bent(s)
    n1, n2, n3 = s.noise(9, 3), s.noise(5, 2), s.noise(12, 2)
    end = np.clip(np.minimum(s.X + BACK + 1, LONG + 1 - s.X) / 7, 0, 1) ** .5
    wide = 6.4 + 1.6 * end + 1.8 * n3 + 1.2 * n1 + np.maximum(0, -dy - 3) * .30
    hull = (np.abs(dz) < wide * np.sqrt(np.clip(1 - np.maximum(0, dy / (6.2 + 1.2 * end + 1.3 * n1)) ** 2.2, 0, 1))) & (dy < 9.5)
    hull &= (s.X > -BACK + 1.2 * n1) & (s.X < LONG - 1.2 * n2 + .5)
    if hang:
        mid, half = (LONG - BACK) / 2, (LONG + BACK) / 2
        down = np.clip(1 - ((s.X - mid) / half) ** 2, 0, 1) * np.clip(1 - (np.abs(dz) / 10) ** 1.5, 0, 1) * np.clip(.8 + .6 * n1 + .5 * n2, .1, 1.3)
        hull = (hull | ((np.abs(dz) < wide) & (dy < 0) & (s.X > -BACK + 1.2 * n1) & (s.X < LONG))) & (dy > -5 - (hang - 5) * down) & (np.abs(dz) < (8.5 + 1.5 * n3) * np.clip(1 + (dy + 3) / hang * .7, .2, 1))
    hull |= (np.sqrt(dz ** 2 + dy ** 2) < 5.6)
    look.rock(s, hull, s.noise(*look.band))
    hole = np.sqrt((dz / (3.3 + n1 * .7 - ledge)) ** 2 + (dy / (3.7 + n2 * .8)) ** 2) < 1
    s.put(hole, 'air')
    s.put(hole & (dy < -2.6), look.floor)
    s.put(hole & (dy < -1.7) & (np.abs(dz) > 2.3), look.floor)
    outside = ~hole & (s.a == 0)
    top = (s.a > 0) & ~hole & np.roll(outside, -1, 0) & (dy > -12)
    for k in (1, 2):
        s.put(np.roll(top, -k, 0) & (s.a > 0) & ~hole & (np.sqrt(dz ** 2 + dy ** 2) > 5.4), under)
    s.put(top, grass)
    # The sides: moss, and bushes that hang over the edge and frame the openings.
    skin = np.zeros(s.n, bool)
    for axis in (1, 2):
        for k in (1, -1):
            skin |= np.roll(outside, k, axis)
    skin &= (s.a > 0) & ~hole & ~top
    s.put(skin & (n1 > 1 - 2 * cover), moss)
    bush = np.zeros(s.n, bool)
    for axis, k in ((0, 1), (1, 1), (1, -1), (2, 1), (2, -1)):
        bush |= np.roll((skin | top) & (n2 > .05) & (s.r.random(s.n) < cover), k, axis)
    bush &= (s.a == 0) & (np.sqrt(dz ** 2 + dy ** 2) > 4.6)
    for k, name in enumerate(bushes):
        s.put(bush & (np.floor((n3 + 1.2) * 3).astype(int) % len(bushes) == k), leafy(name))
    up = np.roll(top, 1, 0) & (s.a == 0)
    pick = s.r.random(s.n)
    low = 0
    for name, chance in plants:
        s.put(up & (pick >= low) & (pick < low + chance), name)
        low += chance
    look.dress(s, np.abs(dz) + np.abs(dy) > 2.4, 2)
    if look.glow:
        s.put(s.is_('air') & (s.r.random(s.n) < look.many), 'light[level=%d,waterlogged=false]' % look.glow)
    s.put((np.abs(dz) < 1.6) & (np.abs(dy) < 1.4) & (s.a > 0) & ~s.is_('light['), 'air')
    if trees:
        trees(s, up)
    # Some light on the rock around the opening one flies toward, which mostly lies in its own shadow.
    s.put((s.a == 0) & (np.abs(s.X + BACK + 1.5) < 1) & (np.sqrt(dz ** 2 + dy ** 2) > 3) & (np.sqrt(dz ** 2 + dy ** 2) < 8) & (s.r.random(s.n) < front), 'light[level=11,waterlogged=false]')
    if strands:
        below = np.roll(s.a > 0, -1, 0) & (s.a == 0) & ~np.roll(s.is_('light[', 'air'), -1, 0) & (dy < -4) & (s.r.random(s.n) < .10)
        for y, z, x in np.argwhere(below):
            for q in range(n := int(s.r.integers(2, 8))):
                if s.at(x, y - q, z) == 0:
                    s.one(x, y - q, z, strands[q == n - 1])
    return whole(overgrow(s, face, bushes, n1 + .5 * n2, n3, hole) if face else s)


def whole(s):
    """Without what hangs beside a hill in the air, such as a few leaves."""
    from scipy.ndimage import label
    body = (s.a > 0) & ~s.is_('air', 'light[')
    parts, _ = label(body, np.ones((3, 3, 3)))
    size = np.bincount(parts.ravel())
    size[0] = 0
    s.a[body & (parts != size.argmax())] = 0
    return s


def overgrow(s, face, bushes, thick, patch, hole):
    """Leaves in patches of one colour in front of a hill's two ends, up to three deep and thinner toward the opening. The hill itself keeps every block, so
    a passage stays the same as in takes that are filmed already."""
    big = Room((s.corner[0] - 4, *s.corner[1:]), (s.n[2] + 8, s.n[0], s.n[1]), 77)
    wider = lambda m: np.pad(m, ((0, 0), (0, 0), (4, 4)), 'edge')
    empty = np.pad(s.a == 0, ((0, 0), (0, 0), (4, 4)), constant_values=True)
    rock = np.pad((s.a > 0) & ~hole, ((0, 0), (0, 0), (4, 4)))
    dy, dz, _ = bent(big)
    ring = np.sqrt(dz ** 2 + dy ** 2)
    tone = np.floor((wider(patch) + 1.2) * 3).astype(int) % len(bushes)
    for out, end in ((-1, big.X < 0), (1, big.X > LONG - 8)):
        front = rock & np.roll(empty, -out, 2) & end
        for k in range(3):
            grown = np.roll(front, out * (k + 1), 2) & empty & (ring > 4.3 + .5 * k) & (big.r.random(big.n) < face * (1 - .3 * k)) & (wider(thick) > -.9 + .5 * k)
            for i, name in enumerate(bushes):
                big.put(grown & (tone == i), leafy(name))
    big.paste(s)
    return big


def glade(s, t, land, x, z, wide, long=None):
    """No trees in an oval of the land (its own x and z): room for what stands there."""
    h = land.height()
    long = long or wide
    gx, gz = s.X + t.home[0], s.Z + t.home[2]
    i, k = np.clip((gx - land.corner[0]).astype(int), 0, h.shape[1] - 1), np.clip((gz - land.corner[2]).astype(int), 0, h.shape[0] - 1)
    inside = ((gx - x) / wide) ** 2 + ((gz - z) / long) ** 2 < 1
    s.put(inside & (s.Y + t.home[1] > h[k, i]) & (s.a == 0), 'air')


def lit(s, t, land, x0, x1, share=.03, level=10, wide=9):
    """Light over the ground beside the way between two x of the land, where it lies in the dark."""
    h = land.height()
    gx, gz = s.X + t.home[0], s.Z + t.home[2]
    i, k = np.clip((gx - land.corner[0]).astype(int), 0, h.shape[1] - 1), np.clip((gz - land.corner[2]).astype(int), 0, h.shape[0] - 1)
    over = s.Y + t.home[1] - h[k, i]
    far, _ = s.away(t)
    s.put((s.a == 0) & (gx > x0) & (gx < x1) & (over > 1) & (over < 4) & (far < wide) & (far > 2) & (s.r.random(s.n) < share), f'light[level={level},waterlogged=false]')


def around(t, high=46, low=30, wide=40, seed=3):
    """An empty room for what is added to the land along a take. Cells that stay empty leave the land as it is."""
    ends = [t.last] if t.last else [t.final[:3]]
    xs, ys, zs = zip(*([tuple(p) for p in t.p[::200]] + [tuple(e) for e in ends]))
    x0, x1 = -BACK - 4, int(max(xs)) + (LONG + 4 if t.last else 14)
    if t.last:
        x1 = int(t.last[0]) + LONG + 4
    z0, z1 = int(min(zs)) - wide // 2, int(max(zs)) + wide // 2
    y0, y1 = int(min(ys)) - low, int(max(ys)) + high // 2
    return Room((x0, y0, z0), (x1 - x0, y1 - y0, z1 - z0), seed)


def finish(s, t, gate, land, radius=2.6):
    """The passages, the free way between them, and beside the voxel file one that puts the land back."""
    s.paste(gate)
    if t.last:
        s.paste(gate, t.last)
    far, how = s.away(t)
    i, j, k = s.corner + t.home - land.corner
    y, z, x = s.n
    a, b = [max(0, -v) for v in (j, k, i)], [min(m, n - v) for m, n, v in zip(s.n, land.a.shape, (j, k, i))]
    solid = np.zeros(s.n, bool)
    solid[a[0]:b[0], a[1]:b[1], a[2]:b[2]] = land.solid[j + a[0]:j + b[0], k + a[1]:k + b[1], i + a[2]:i + b[2]]
    between = (how > t.out - 1) & (how < (t.into + 1 if t.last else 1e9))
    clear = (far < radius) & between & (solid | (s.a > 0)) & ~s.is_('air', 'light[')
    # A tree in the way goes as a whole, and what grew on freed ground too: loose ends in the air would be seen.

    def here(cells):
        m = np.zeros(s.n, bool)
        m[a[0]:b[0], a[1]:b[1], a[2]:b[2]] = cells[j + a[0]:j + b[0], k + a[1]:k + b[1], i + a[2]:i + b[2]]
        return m

    logs, leaves = here(land.are('log', 'wood')), here(land.are('leaves'))
    from scipy.ndimage import label
    from scipy.spatial import cKDTree
    parts, _ = label(logs, np.ones((3, 3, 3)))
    felled = np.unique(parts[logs & (clear | ((s.a > 0) & ~s.is_('air', 'light[')))])
    if len(felled) and logs.any():
        gone = logs & np.isin(parts, felled[felled > 0])
        at = np.argwhere(logs)
        near = parts[tuple(at[cKDTree(at).query(np.argwhere(leaves))[1]].T)]
        crown = np.zeros(s.n, bool)
        crown[leaves] = np.isin(near, felled[felled > 0])
        # Leaves that no trunk holds, where somebody made room before.
        crown[leaves] |= cKDTree(at).query(np.argwhere(leaves))[0] > 8
        clear |= (gone | crown) & (s.a == 0)
    s.put(clear, 'air')
    small = here(~land.solid & ~land.are('air', 'cave_air', 'water'))
    for _ in range(2):
        s.put(small & (np.roll(s.is_('air'), 1, 0) | ((far < radius) & between)) & (s.a == 0), 'air')
    back = Room(s.corner, (x, y, z), 1)
    old = np.zeros(s.n, int)
    old[a[0]:b[0], a[1]:b[1], a[2]:b[2]] = land.a[j + a[0]:j + b[0], k + a[1]:k + b[1], i + a[2]:i + b[2]]
    changed = s.a > 0
    kinds = np.unique(old[changed])
    if len(kinds) > 254:
        raise SystemExit('too many kinds of blocks to put back')
    for n in kinds:
        back.a[changed & (old == n)] = back.id(land.names[n])
    s.back = back
    return s
