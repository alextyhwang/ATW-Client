"""takes.py: what the flights of all versions share: the camera's way, and the passage in which one part of a film gives way to another.

A film has rooms and an ending. Each is a take of its own, in a built place of its own, from one passage to the next. All passages of a film are
the same blocks, turned the same way, with a bend, so that where the film changes over the camera sees nothing but the passage. So any room can follow
any other, and the ending can follow each of them.

A version's file (deep.py and so on) has a Film with its Takes and a function that builds the blocks of each. It then understands

    blocks [TAKE...]            the voxel files, in SCENES_LAB/built
    way FOLDER RATE SUB         the camera's places, SUB for each of RATE pictures a second, with a lead of 2 seconds
    look FOLDER EVERY [TAKE...] single places, one every so many seconds, for pictures to judge by
    check                       speed, turns, and how near the way comes to a block

Places are those of a take: its first passage begins at (0, 0, 0) and leads toward +x (yaw -90), y up, z to the right."""
import math, os, re, sys
from pathlib import Path
import numpy as np
from scipy.interpolate import make_interp_spline
sys.path.insert(0, str(Path(__file__).resolve().parents[3] / 'scripts/scenes'))
from build import Scene, drips, spike  # noqa: F401  the versions take them from here

LONG, BACK, WAVE = 20, 8, 44     # a passage goes from -BACK to LONG
BEND = 5.0                        # how far it swings out: wider than it is, so that nobody looks through
CUT = 2.0                         # where in a passage the film changes over
SPEED = 5.8                       # blocks a second there
AHEAD, SOFT = 6, 7                # the camera looks where the way is AHEAD blocks on, evened out over SOFT to both sides
EVEN = 12                         # what a look aside is evened out over


def ease(x):
    x = np.clip(x, 0, 1)
    return x * x * x * (x * (6 * x - 15) + 10)


def passage(u):
    u = np.asarray(u, float)
    return np.stack([u, np.full_like(u, .6), -BEND * np.sin(2 * np.pi * u / WAVE)], -1)


def bent(s):
    """Of a passage's cells: how far above and beside the way they are, and how far a ledge on the inner side of the bend reaches in: without it
    one could look through."""
    c = passage(s.X)
    dz = (s.Z - c[..., 2]) * np.cos(np.arctan(BEND * 2 * np.pi / WAVE * np.cos(2 * np.pi * s.X / WAVE)))
    return s.Y - c[..., 1], dz, 2.2 * np.exp(-((s.X - WAVE / 4) / 6) ** 2) * (dz > 0)


def through(s):
    """How far one sees from where the film changes over, through a passage's cells that hide nothing."""
    clear = ~s.is_(*{n.removeprefix('minecraft:').split('[')[0] for n in s.names if not any(k in n for k in ('air', 'light[', 'crystal', 'icicle', 'snow[', 'lantern', 'grass', 'vine', 'leaves', 'coral[', 'fan['))}) if s.names else s.a == 0
    far = 0
    for a in np.linspace(-1.3, 1.3, 140):
        for b in np.linspace(-.6, .6, 40):
            d, p = np.array([np.cos(a) * np.cos(b), np.sin(b), np.sin(a) * np.cos(b)]), passage(CUT - .3)
            while True:
                i, j, k = np.round(p - .5 - s.corner).astype(int)
                if not (0 <= i < s.n[2] and 0 <= j < s.n[0] and 0 <= k < s.n[1]) or not clear[j, k, i]:
                    break
                far, p = max(far, p[0]), p + d * .15
    return round(float(far), 1)


class Take:
    """points: places between the passages. last: where the next passage begins, or final: x y z yaw pitch lens of the menu's picture.
    slow: the share of an ending's time in which it comes to rest; run: how many blocks before the menu's place it already flies along its look. looks: (share of the way, yaw aside, pitch): where the camera looks besides straight on."""
    def __init__(s, name, at, seconds, points, last=None, final=None, looks=(), slow=.62, run=12):
        s.name, s.at, s.seconds, s.points, s.last, s.final, s.looks, s.slow, s.run = name, at, seconds, points, last, final, looks, slow, run

    def ready(s, film):
        s.film = film
        before = passage(np.arange(-BACK - 6, LONG + .1, 1.))
        if s.last:
            after = passage(np.arange(-SOFT, LONG + .1, 1.)) + s.last
        else:       # to rest at the menu's place, along its own look
            y, p = math.radians(s.final[3]), math.radians(s.final[4])
            look = np.array([-math.sin(y) * math.cos(p), -math.sin(p), math.cos(y) * math.cos(p)])
            after = np.array(s.final[:3]) + look * np.arange(-s.run, 13, 2.)[:, None]
        pts = np.vstack([before, *([s.points] if len(s.points) else []), after])
        t = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1) ** .8)])
        s.p = make_interp_spline(t, pts, k=3)(np.linspace(0, t[-1], 60000))
        s.s = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(s.p, axis=0), axis=1))])
        near = lambda q: float(s.s[np.linalg.norm(s.p - q, axis=1).argmin()])
        s.begin, s.out = near(passage(CUT)), near(passage(LONG))
        s.end = near(passage(CUT) + s.last) if s.last else near(np.array(s.final[:3]))
        s.into = near(passage(-BACK) + s.last) if s.last else s.end
        # The direction along the way, evened out. In a passage it needs only what is the same in all of them.
        q = np.arange(0, s.s[-1], .1)
        a, b = (np.stack([np.interp(np.clip(q + d, 0, s.s[-1]), s.s, s.p[:, k]) for k in (0, 2)], -1) for d in (AHEAD - 4, AHEAD + 4))
        yaw = np.degrees(np.unwrap(np.arctan2(-(b - a)[:, 0], (b - a)[:, 1])))
        even = lambda v, wide: np.convolve(np.pad(v, wide * 10, 'edge'), (w := np.hanning(2 * wide * 10 + 1)) / w.sum(), 'valid')
        s.along, s.yaw = q, even(yaw, SOFT)
        # Looks aside begin and end outside of the passages.
        first, last = s.out - 4, s.into - EVEN / 2 if s.last else s.end
        x = [0, first, *[first + (last - first) * k for k, _, _ in s.looks], last, s.s[-1]]
        s.aside = even(np.interp(q, x, [0, 0, *[a for _, a, _ in s.looks], 0, 0]), EVEN)
        s.tilt = even(np.interp(q, x, [film.tilt, film.tilt, *[p for _, _, p in s.looks], film.tilt, film.tilt]), EVEN)
        return s

    def place(s, q):
        return np.array([np.interp(q, s.s, s.p[:, k]) for k in range(3)])

    def poses(s, qs, ks, ls=None):
        o, g = [], s.final or (0, 0, 0, 0, s.film.tilt, s.film.lens)
        for q, k, l in zip(qs, ks, ks if ls is None else ls):
            y, p = np.interp(q, s.along, s.yaw) + np.interp(q, s.along, s.aside), np.interp(q, s.along, s.tilt)
            o.append(np.array([*s.place(q), g[3] + ((y - g[3] + 180) % 360 - 180) * (1 - k), p + (g[4] - p) * k, 0, s.film.lens + (g[5] - s.film.lens) * l]))
        return o

    def way(s, rate, sub):
        """The same speed in every passage; in the open, where everything is farther away, a little faster."""
        n = round(s.seconds * rate) * sub
        if not s.last:
            # From the passage's speed to the one that is needed, then slower and slower over the last part of the time, and to rest.
            t = np.arange(n) / (n - 1)
            down = np.clip((t - 1 + s.slow) / s.slow, 0, 1)
            shape, more = 1 - down * down * (3 - 2 * down), ease(t * s.seconds / 3)
            whole = lambda v: np.concatenate([[0], np.cumsum(((v[1:] + v[:-1]) / 2))]) * s.seconds / (n - 1)
            one, two = whole(SPEED * (1 - more) * shape), whole(more * shape)
            q = one + two * (s.end - s.begin - one[-1]) / two[-1]
            # The menu's pictures have a wider lens than the flight. It opens over most of the way, while the camera still moves, so that nobody notices.
            e = s.poses(s.begin + q, ease((q / q[-1] - .2) / .8), ease((t - .22) / .78))
            e[-1] = np.array([*s.final[:5], 0, s.final[5]])
            return e
        t = np.arange(n) / n * s.seconds
        slow = (s.out - s.begin) / SPEED
        more = ease((t - slow + 1) / 2.4) * ease((s.seconds - (s.end - s.into) / SPEED + .6 - t) / 2.4)
        extra = np.concatenate([[0], np.cumsum(more)[:-1]]) * s.seconds / n
        gain = (s.end - s.begin - SPEED * s.seconds) / (more.sum() * s.seconds / n)
        return s.poses(s.begin + SPEED * t + gain * extra, np.zeros(n))

    def lead(s, seconds, rate, sub):
        n = round(seconds * rate) * sub
        return s.poses(s.begin - SPEED * np.arange(n, 0, -1) / (rate * sub), np.zeros(n))


class Room(Scene):
    """The blocks of a take. corner: the place of its cell 0 0 0."""
    def __init__(s, corner, size, seed):
        super().__init__(*size, seed)
        s.corner = np.array(corner)
        s.X, s.Y, s.Z = s.X + corner[0], s.Y + corner[1], s.Z + corner[2]

    def cell(s, x, y, z):
        return int(round(x)) - s.corner[0], int(round(y)) - s.corner[1], int(round(z)) - s.corner[2]

    def set(s, x, y, z, name):
        s.one(*s.cell(x, y, z), name)

    def get(s, x, y, z):
        v = s.at(*s.cell(x, y, z))
        return s.names[v - 1] if v else ''

    def is_(s, *names):
        """Where a block's name begins like one of these."""
        k = [i + 1 for i, n in enumerate(s.names) if n.removeprefix('minecraft:').startswith(names)]
        return np.isin(s.a, k)

    def away(s, take, over=1.):
        """How far each cell is from the camera's way, and how far along it."""
        from scipy.spatial import cKDTree
        go = take.s[::60] <= (take.s[-1] if take.last else take.end)      # beyond the menu's place nobody flies
        t = cKDTree(take.p[::60][go] * [1, over, 1])
        d, i = t.query(np.stack([s.X.ravel() + .5, (s.Y.ravel() + .5) * over, s.Z.ravel() + .5], -1), workers=8)
        return d.reshape(s.n).astype(np.float32), take.s[::60][i].reshape(s.n).astype(np.float32)

    def faces(s, open_, rock):
        """Open cells above rock, below rock, and beside it toward each side."""
        r = lambda axis, way: open_ & np.roll(rock, way, axis)
        up, down = r(0, 1), r(0, -1)
        up[0], down[-1] = False, False
        return up, down, {'south': r(1, 1), 'north': r(1, -1), 'east': r(2, 1), 'west': r(2, -1)}

    def paste(s, gate, at=(0, 0, 0)):
        i, j, k = np.array(gate.corner) + at - s.corner
        y, z, x = gate.n
        a, b = [max(0, -v) for v in (j, k, i)], [min(m, n - v) for m, n, v in zip(gate.n, s.n, (j, k, i))]
        g = gate.a[a[0]:b[0], a[1]:b[1], a[2]:b[2]]
        ids = np.array([0] + [s.id(n) for n in gate.names], np.uint8)
        part = s.a[j + a[0]:j + b[0], k + a[1]:k + b[1], i + a[2]:i + b[2]]
        part[g > 0] = ids[g][g > 0]


class Film:
    def __init__(s, version, tilt, lens, takes, build, turned=False):
        """turned: the whole film flies toward -x. Everything is planned toward +x all the same, and turned round when it is written."""
        s.version, s.tilt, s.lens, s.build, s.turned = version, tilt, lens, build, turned
        for t in takes:
            t.home = np.array(t.at) * (-1, 1, -1) if turned else np.array(t.at)
        s.takes = {t.name: t.ready(s) for t in takes}

    def write(s, out, rate, sub):
        out = Path(out)
        out.mkdir(parents=True, exist_ok=True)
        for t in s.takes.values():
            f = t.lead(2, rate, sub) + t.way(rate, sub)
            save(out / f'{t.name}.txt', f, t.at, s.turned)
            print(t.name, len(f), 'places')

    def look(s, out, every, names):
        for name in names or s.takes:
            t = s.takes[name]
            f = t.way(60, 1)
            save(Path(out) / f'{name}-look.txt', f[::round(every * 60)] + ([] if t.last else [f[-1]]), t.at, s.turned)

    def check(s):
        from scipy.ndimage import distance_transform_edt
        for t in s.takes.values():
            a, corner = load(f'{s.version}-{t.name}')
            far = distance_transform_edt(~np.pad(a, 6))
            f = np.array(t.way(60, 1))
            i = np.clip(np.floor(f[:, [1, 2, 0]] - corner[[1, 2, 0]] + 6).astype(int), 0, np.array(far.shape) - 1)
            room = far[tuple(i.T)]
            speed = np.linalg.norm(np.diff(f[:, :3], axis=0), axis=1) * 60
            turn = np.abs((np.diff(f[:, 3]) + 180) % 360 - 180) * 60
            k = room.argmin()
            print(t.name, f'{len(f) / 60:.1f} s, {t.end - t.begin:.0f} blocks, speed {speed.min():.1f} to {speed.max():.1f}, turns up to {turn.max():.0f} and nods {np.abs(np.diff(f[:, 4])).max() * 60:.0f} degrees a second;',
                  f'nearest block {room[k]:.1f} at {k / 60:.1f} s {tuple(np.round(f[k, :3], 0))}')

    def main(s):
        what, more = sys.argv[1], sys.argv[2:]
        if what == 'blocks':
            for name in more or s.takes:
                r = s.build(name, s.takes[name])
                for q, end in ((r, ''), *([(r.back, '-back')] if hasattr(r, 'back') else [])):
                    if s.turned:
                        q.a, q.names = q.a[:, ::-1, ::-1].copy(), [turn(n) for n in q.names]
                    q.save(f'{s.version}-{name}{end}')
                if s.turned:
                    r.a = r.a[:, ::-1, ::-1]
                np.savez_compressed(Path(os.environ['SCENES_LAB']) / f'built/{s.version}-{name}.npz', solid=(r.a > 0) & ~r.is_('air', 'water', 'light[', 'bubble_column'), corner=r.corner)
                print('   stamp', f'LAB/built/{s.version}-{name}.vox', *(np.array(s.takes[name].at) + (r.corner if not s.turned else np.array([-r.corner[0] - r.n[2], r.corner[1], -r.corner[2] - r.n[1]]))))
        elif what == 'way':
            s.write(more[0], int(more[1]), int(more[2]))
        elif what == 'look':
            s.look(more[0], float(more[1]), more[2:])
        else:
            s.check()


def load(name):
    d = np.load(Path(os.environ['SCENES_LAB']) / f'built/{name}.npz')
    return d['solid'], d['corner']


def turn(name):
    """A block's name when what it stands in is turned round."""
    other = {'north': 'south', 'south': 'north', 'east': 'west', 'west': 'east'}
    return re.sub(r'\b(north|south|east|west)\b', lambda m: other[m[0]], name) if '[' in name else name


def save(path, poses, at, turned=False):
    if turned:
        poses = [np.array([-p[0], p[1], -p[2], p[3] + 180, *p[4:]]) for p in poses]
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    Path(path).write_text('\n'.join('%.4f %.4f %.4f %.4f %.4f %.4f %.3f' % (p[0] + at[0], p[1] + at[1], p[2] + at[2], *p[3:]) for p in poses) + '\n')
