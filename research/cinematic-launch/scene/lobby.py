"""lobby.py: the flight for 1.8.9. Over a Bed Wars lobby at sunrise: past the ship, past the lighthouse, and round to the menu's old view.

The map is a world of its own in the lab (LOBBY: its blocks as anvil.py saves them); it is not in the repo. Unlike the other films the two rooms
and the ending are far apart, so each is filmed for itself in a fresh copy of the world, from one floating island with a cave to the next. All
those islands are the same blocks, turned the same way, so the light in them is the same too.

lobby.py blocks | way FOLDER RATE SUB | check | plan PNG"""
import math, os, sys
from pathlib import Path
import numpy as np
from scipy.interpolate import make_interp_spline
sys.path.insert(0, str(Path(__file__).resolve().parents[3] / 'scripts/scenes'))
from build import Scene
from flight import SPEED, SWITCH, U, smooth

FINAL = (-17, 90.5, -39.5, 62, -5, 57)                     # where the old menu picture was taken (found by its trees), nearer and with a normal lens
SECONDS, ENDING, LONG = 11 + 5 / 12, 10.5, 28           # of a room, of the ending; blocks of a cave
LENS = 50                 # degrees from top to bottom: a normal video camera, about 26 mm
AHEAD, DOWN = 9, 30       # how far ahead it looks; blocks of the island's file below a cave's beginning
CORNER = (16, DOWN, 34)
# Where a cave begins (x, y, z), the places in between, where the next one begins.
WAYS = {
    'a': ((-125, 112, -26), [(-83, 111.5, -17), (-67, 109, -4), (-51, 106, -2)], (-36, 103, -10)),
    'b': ((3, 106, 0), [(43, 107, -3), (57, 107, -5.5), (72, 106, -6)], (88, 105, -14)),
    'e': ((-37, 92, -79), [(3, 93, -71), (4.5, 92.7, -60), (-.5, 91.5, -50)], None),
}


def cave(u):
    """The way through a cave, from its beginning: a bend, so that no one looks through."""
    u = np.asarray(u, float)
    return np.stack([u, .6 + .7 * np.sin(4 * np.pi * u / U + 1), -9 * np.sin(2 * np.pi * u / U)], -1)


class Way:
    def __init__(s, name):
        first, between, last = WAYS[name]
        before = cave(np.arange(-16, LONG + .1, 1.)) + first
        if last:
            after = cave(np.arange(-3, 14.1, 1.)) + last
        else:       # to rest on the menu's place, along its own look
            y, p = math.radians(FINAL[3]), math.radians(FINAL[4])
            look = np.array([-math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p)])
            after = np.array(FINAL[:3]) + look * np.arange(-12, 13, 2.)[:, None]
        pts = np.vstack([before, between, after])
        at = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1) ** .8)])
        curve = make_interp_spline(at, pts, k=3)
        p = curve(np.linspace(0, at[-1], 6000))
        s.p, s.s = p, np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(p, axis=0), axis=1))])
        near = lambda q: float(s.s[np.linalg.norm(p - q, axis=1).argmin()])
        s.first, s.out = near(cave(SWITCH) + first), near(cave(LONG) + first)
        s.last = near(cave(SWITCH) + last) if last else near(np.array(FINAL[:3]))
        s.ends = not last

    def at(s, q):
        return np.array([np.interp(q, s.s, s.p[:, k]) for k in range(3)])

    def poses(s, qs, ks):
        o = []
        for q, k in zip(qs, ks):
            here = s.at(q)
            d = s.at(q + AHEAD) - here
            d /= np.linalg.norm(d)
            a, c = s.at(max(q - 5, 0)), s.at(q + 5)
            u, v = here - a, c - here
            turn = math.degrees(math.atan2(u[0] * v[2] - u[2] * v[0], u[0] * v[0] + u[2] * v[2]))
            yaw, pitch = math.degrees(math.atan2(-d[0], d[2])), -math.degrees(math.asin(d[1])) * .7
            yaw = FINAL[3] + ((yaw - FINAL[3] + 180) % 360 - 180) * (1 - k)
            o.append(np.array([*here, yaw, FINAL[4] * k + pitch * (1 - k), turn * .16 * (1 - k), LENS + (FINAL[5] - LENS) * k]))
        return o

    def film(s, rate, sub):
        """The same speed in every cave; in the open, where everything is far away, a little faster."""
        if s.ends:
            n = round(ENDING * rate) * sub
            t, total, v = np.arange(n) / (n - 1), s.last - s.first, SPEED * ENDING / (s.last - s.first)
            f = v * t + (10 - 6 * v) * t ** 3 + (-15 + 8 * v) * t ** 4 + (6 - 3 * v) * t ** 5
            e = s.poses(s.first + total * f, smooth((t - .45) / .55))
            e[-1] = np.array([*FINAL[:5], 0, FINAL[5]])
            return e
        n = round(SECONDS * rate) * sub
        t = np.arange(n) / n * SECONDS
        slow = (s.out - s.first) / SPEED
        more = smooth((t - slow + .5) / 2.2) * smooth((SECONDS - .2 - t) / 2.2)
        extra = np.concatenate([[0], np.cumsum(more)[:-1]]) * SECONDS / n
        gain = (s.last - s.first - SPEED * SECONDS) / (more.sum() * SECONDS / n)
        return s.poses(s.first + SPEED * t + gain * extra, np.zeros(n))

    def lead(s, seconds, rate, sub):
        n = round(seconds * rate) * sub
        return s.poses(s.first - SPEED * np.arange(n, 0, -1) / (rate * sub), np.zeros(n))


def island():
    """A floating rock with grass on top and a cave through it, as the lobby's own islands look. Only blocks that 1.8.9 has."""
    pad = 16
    s = Scene(LONG + 2 * pad, 56, 56, 1891)
    X, Y, Z = s.X - pad, s.Y - DOWN, s.Z - 34     # this cell is where the cave begins
    c = cave(X)
    dy, dz = Y - c[..., 1], (Z - c[..., 2]) * np.cos(np.arctan(9 * 2 * np.pi / U * np.cos(2 * np.pi * X / U)))
    n1, n2, n3 = s.noise(9, 3), s.noise(14, 2), s.noise(5, 2)
    middle = (LONG - 1) / 2
    end = np.clip(np.minimum(X + 1, LONG - X) / 9, 0, 1) ** .55
    side, along = np.abs(dz), np.abs(X - middle) / middle
    # Flat above, a few ragged points below, like the islands around it; and always rock enough around the cave.
    deep = 5 + 15 * np.clip(1 - along ** 2, 0, 1) * np.clip(1 - (side / 13) ** 1.5, 0, 1) * (.75 + .55 * n2) + 5 * np.clip(n1, 0, 1)
    wide = 6 + 6 * end + 3.2 * n2 + 2.5 * n1
    solid = np.where(dy > 0, (dy < 4.6 + 1.6 * end + 1.6 * n2) & (side < wide * (1 - .02 * dy ** 2)), (dy > -deep) & (side < wide * (1 - .55 * np.clip(-dy / deep, 0, 1) ** 1.6)))
    solid |= np.sqrt(dz ** 2 + dy ** 2) < 5.6
    solid &= (X >= -1 - 2 * np.clip(n1, -1, .9)) & (X <= LONG + 2 * np.clip(n1, -.9, 1))
    hole = np.sqrt((dz / (3.3 + n3 * .9)) ** 2 + (dy / (3.1 + n3 * .7)) ** 2) < 1
    s.put(solid, 'stone')
    s.put(solid & (n2 > .25), 'andesite')
    s.put(solid & (n1 < -.55), 'cobblestone')
    s.put(solid & (np.abs(n3) < .06), 'mossy_cobblestone')
    top = np.zeros(s.n, bool)
    top[:-1] = solid[:-1] & ~solid[1:] & (dy[:-1] > 2)
    ledge = np.zeros(s.n, bool)
    ledge[:-1] = solid[:-1] & ~solid[1:] & (side[:-1] > 5) & (dy[:-1] > -6)
    top |= ledge
    under = np.zeros(s.n, bool)
    for k in (1, 2):
        under[:-k] |= top[k:]
    s.put(under & solid, 'dirt')
    s.put(top, 'grass_block')
    open_ = hole & (X >= -3) & (X <= LONG + 2)
    s.put(open_, 'air')
    # Inside: ore, and glowstone in the ceiling and the floor's edges that lights the way.
    wall = np.zeros(s.n, bool)
    for ax in (0, 1, 2):
        for w in (1, -1):
            wall |= np.roll(open_, w, ax)
    wall &= solid & ~open_ & (X > 1) & (X < LONG - 2)
    pick = s.r.random(s.n)
    vein = s.noise(4, 1)
    for k, name in enumerate(('gold_ore', 'diamond_ore', 'emerald_ore', 'iron_ore')):
        s.put(wall & (vein > .72) & (np.floor(X / 5).astype(int) % 4 == k), name)
    for x in range(3, LONG - 1, 4):
        side = 1 if x // 4 % 2 else -1
        for dx, dzz, up in ((0, 2.6 * side, 1.9), (2, -2.9 * side, -1.6)):
            q = cave(x + dx)
            for r in np.arange(0, 4, .25):
                i, j, k = round(x + dx + pad), round(q[1] + up * (1 + r / 4) + DOWN), round(q[2] + dzz * (1 + r / 4) + 34)
                if 0 <= i < s.n[2] and solid[j, k, i] and not open_[j, k, i]:
                    s.one(i, j, k, 'glowstone')
                    break
    # Grass, flowers and hanging vines outside.
    up = np.zeros(s.n, bool)
    up[1:] = s.a[:-1] == s.id('grass_block')
    up &= s.a == 0
    s.put(up & (pick < .20), 'short_grass')
    s.put(up & (pick > .97), 'poppy')
    for y, z, x in np.argwhere(up & (pick > .30) & (pick < .33) & (np.abs(X - middle) < 9)):      # bushes
        for dx, dy_, dz_ in ((0, 0, 0), (1, 0, 0), (0, 0, 1), (0, 1, 0), (-1, 0, 0)):
            if s.at(x + dx, y + dy_, z + dz_) in (0, s.id('short_grass')):
                s.one(x + dx, y + dy_, z + dz_, 'oak_leaves[persistent=true]')
    # Two spruces as the lobby has them, and vines down the sides.
    for x, tall in ((7, 13), (19, 10)):
        i, k = x + pad, round(cave(x)[2] + (3 if x > 10 else -3) + 34)
        base = max(np.where(s.a[:, k, i] == s.id('grass_block'))[0], default=None)
        if base is None:
            continue
        for h in range(tall):
            r = 0 if h < 2 else max(0, (tall - h) * .34 + (.7 if h % 3 == 0 else -.4 if h % 3 == 2 else 0))
            for dx in range(-5, 6):
                for dz_ in range(-5, 6):
                    if 0 < dx * dx + dz_ * dz_ <= r * r + .2 and s.at(i + dx, base + 1 + h, k + dz_) == 0:
                        s.one(i + dx, base + 1 + h, k + dz_, 'spruce_leaves[persistent=true]')
            s.one(i, base + 1 + h, k, 'dark_oak_log[axis=y]' if h < tall - 1 else 'spruce_leaves[persistent=true]')
    for f, w in (('north', 1), ('south', -1)):
        by = np.roll(s.a == s.id('stone'), -w, 1) & (s.a == 0) & (dy < 2)
        for y, z, x in np.argwhere(by & (s.r.random(s.n) < .03)):
            for q in range(int(s.r.integers(2, 8))):
                if y - q < 0 or s.a[y - q, z, x]:
                    break
                s.one(x, y - q, z, f'vine[{"south" if f == "north" else "north"}=true]')
    s.save('lobbycave')


def world():
    """The map with solid blocks where the camera must not be: (y, z, x) booleans and its corner."""
    d = np.load(os.environ['LOBBY'])
    return (d['v'] > 0), d['at']


def check():
    from scipy.ndimage import distance_transform_edt
    solid, corner = world()
    pad = 45
    far = distance_transform_edt(~np.pad(solid, pad))
    for name in WAYS:
        w = Way(name)
        f = np.array(w.film(60, 1))
        i = np.floor(f[:, [1, 2, 0]] - corner[[1, 2, 0]] + pad).astype(int)
        i = np.clip(i, 0, np.array(far.shape) - 1)
        room = far[tuple(i.T)]
        speed = np.linalg.norm(np.diff(f[:, :3], axis=0), axis=1) * 60
        turn = np.abs((np.diff(f[:, 3]) + 180) % 360 - 180) * 60
        k = room.argmin()
        print(name, len(f), 'pictures,', f'{w.last - w.first:.0f} blocks, speed {speed.min():.1f} to {speed.max():.1f}, turns up to {turn.max():.0f} degrees a second;',
              f'nearest block {room[k]:.1f} away at {k / 60:.1f} s {tuple(np.round(f[k, :3], 0))}')


def plan(out):
    from PIL import Image, ImageDraw
    a = Image.open(Path(os.environ['LOBBY']).with_name('plan.png')).copy()
    corner = world()[1]
    d = ImageDraw.Draw(a)
    big = Image.new('RGB', (a.width + 600, a.height + 200), (14, 14, 30))
    big.paste(a, (400, 0))
    d = ImageDraw.Draw(big)
    for name, c in (('a', (255, 230, 60)), ('b', (90, 230, 255)), ('e', (255, 140, 255))):
        f = np.array(Way(name).film(20, 1))
        xy = [((p[0] - corner[0]) * 9 + 400, (p[2] - corner[2]) * 9) for p in f]
        d.line(xy, fill=c, width=4)
        for k in range(0, len(f), 20):
            y = math.radians(f[k][3])
            d.line((*xy[k], xy[k][0] - 40 * math.sin(y), xy[k][1] + 40 * math.cos(y)), fill=(255, 255, 255), width=2)
            d.text(xy[k], f'{k // 20} y{f[k][1]:.0f}', fill=c)
    big.save(out)


def write(out, rate, sub):
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    for name in WAYS:
        w = Way(name)
        f = w.lead(2, rate, sub) + w.film(rate, sub)
        (out / f'{name}.txt').write_text('\n'.join('%.4f %.4f %.4f %.4f %.4f %.4f %.3f' % tuple(p) for p in f) + '\n')
        print(name, len(f), 'places; cave islands go to', [tuple(int(v) for v in np.array(q) - CORNER) for q in (WAYS[name][0], WAYS[name][2]) if q])


if __name__ == '__main__':
    what = sys.argv[1]
    island() if what == 'blocks' else write(sys.argv[2], int(sys.argv[3]), int(sys.argv[4])) if what == 'way' else check() if what == 'check' else plan(sys.argv[2])
