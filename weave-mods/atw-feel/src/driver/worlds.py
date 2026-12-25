"""A 1.8 server for tests of how ground appears. No account, one player, this computer only.
python3 worlds.py PORT [--rtt ms] [--loss share] [--rate KB/s] [--reno]
The player says where to go: "go lobby", "go island ORDER". Orders say when the position comes: first (as Spigot), again (every chunk empty at first and once more with the map), late (after the ground), split (a frame or more before it, ground after a pause),
middle (half of the ground before it); "empty" at the end also sends the empty chunks around. "near" goes there without another dimension."""
import argparse, heapq, math, random, socket, struct, threading, time, zlib
A = argparse.ArgumentParser(); A.add_argument('port', type=int); A.add_argument('--rtt', type=float, default=0); A.add_argument('--loss', type=float, default=0); A.add_argument('--rate', type=float, default=12000); A.add_argument('--view', type=int, default=12); A.add_argument('--seed', type=int, default=1)
O = A.parse_args(); rnd = random.Random(O.seed)
def vi(n):
    o = b''; n &= 0xffffffff
    while True:
        b = n & 127; n >>= 7; o += bytes([b | (128 if n else 0)])
        if not n: return o
def st(x): x = x.encode(); return vi(len(x)) + x
class B:
    def __init__(s, d): s.d = d; s.p = 0
    def r(s, n): x = s.d[s.p:s.p + n]; s.p += n; return x
    def vi(s):
        n = i = 0
        while True:
            b = s.r(1)[0]; n |= (b & 127) << 7 * i; i += 1
            if b < 128: return n
    def st(s): return s.r(s.vi()).decode()
class Line:
    """What a TCP connection over such a line does: rounds of a growing window, a lost piece holds up everything behind it for one round trip."""
    MSS = 1448
    def __init__(s, sock): s.sock = sock; s.q = []; s.c = threading.Condition(); s.window = 10.; s.limit = 1e9; s.free = s.last = 0; s.log = []; threading.Thread(target=s.run, daemon=True).start()
    def send(s, data):
        now = time.perf_counter(); rtt = O.rtt / 1000
        if not O.rtt and O.rate > 50000: s.sock.sendall(data); return
        with s.c:
            if now - s.free > max(.2, 2 * rtt): s.window = max(10., s.window / 2)
            for i in range(0, len(data), s.MSS):
                piece = data[i:i + s.MSS]; s.free = max(s.free, now) + max(len(piece) / (O.rate * 1024), rtt / s.window if rtt else 0); due = s.free + rtt / 2
                if O.loss and rnd.random() < O.loss: due += rtt * 1.1; s.limit = s.window = max(4., s.window * .7)
                else: s.window += 1 if s.window < s.limit else 1 / s.window
                s.last = max(s.last, due); s.q.append((s.last, piece))
            s.c.notify()
    def run(s):
        while True:
            with s.c:
                while not s.q: s.c.wait()
                due = s.q[0][0]
            left = due - time.perf_counter()
            if left > 0: time.sleep(min(left, .02)) if left > .002 else None; continue
            with s.c:
                now = time.perf_counter(); n = 0
                while n < len(s.q) and s.q[n][0] <= now: n += 1
                out = b''.join(p for _, p in s.q[:n]); del s.q[:n]
            try: s.sock.sendall(out)
            except OSError: return
# ---- worlds
def height(x, z): return int(62 + 9 * math.sin(x / 23) * math.cos(z / 19) + 5 * math.sin(x / 7 + z / 11) + 2 * math.sin(z / 3.1))
def lobby(cx, cz):
    """Hills with grass, stone, houses, trees and flowers: about five sections with something in them."""
    r = random.Random(cx * 7919 + cz * 104729); b = {}
    col = [[height(cx * 16 + x, cz * 16 + z) for x in range(16)] for z in range(16)]
    top = max(map(max, col)) + 26; blocks = [[0] * 256 for _ in range(top + 1)]
    for z in range(16):
        for x in range(16):
            h = col[z][x]; i = z << 4 | x
            for y in range(h + 1): blocks[y][i] = 7 << 4 if y == 0 else 2 << 4 if y == h else 3 << 4 if y > h - 4 else 16 << 4 if r.random() < .01 else 1 << 4
            if r.random() < .2: blocks[h + 1][i] = 31 << 4 | 1 if r.random() < .8 else 38 << 4 | r.randrange(9)
    for _ in range(3):
        x, z = r.randrange(3, 13), r.randrange(3, 13); h = col[z][x]
        for y in range(h + 1, h + 6): blocks[y][z << 4 | x] = 17 << 4
        for y in range(h + 4, h + 8):
            for dx in range(-2, 3):
                for dz in range(-2, 3):
                    if not blocks[y][z + dz << 4 | x + dx]: blocks[y][z + dz << 4 | x + dx] = 18 << 4
    if (cx * 3 + cz * 5) % 7 == 0:
        g = col[8][8]
        for y in range(g, min(g + 24, top)):
            for x in range(2, 14):
                for z in range(2, 14):
                    edge = x in (2, 13) or z in (2, 13); blocks[y][z << 4 | x] = ((95 << 4 | r.randrange(16)) if (x + z) % 4 == 1 and y % 6 in (2, 3) else 159 << 4 | (cx + cz) % 16) if edge else 5 << 4 if y % 6 == 0 else 0
    return blocks
def island(cx, cz):
    """A fighting ring of five chunks with four small islands beside it; void in between."""
    top = 80; blocks = [[0] * 256 for _ in range(top)]; any_ = False
    for z in range(16):
        for x in range(16):
            wx, wz = cx * 16 + x - IX, cz * 16 + z - IZ; i = z << 4 | x; d = math.hypot(wx, wz)
            for px, pz, rad, base in ((0, 0, 24, 64), (56, 0, 9, 66), (-56, 0, 9, 66), (0, 56, 9, 60), (0, -56, 9, 70)):
                e = math.hypot(wx - px, wz - pz)
                if e < rad:
                    any_ = True
                    for y in range(max(1, int(base - (rad - e) * .8)), base + 1): blocks[y][i] = 2 << 4 if y == base else 159 << 4 | (y % 16)
                    if rad > 20 and 21 < e < 24 and int(math.degrees(math.atan2(wz, wx))) % 12 < 4:
                        for y in range(base + 1, base + 5): blocks[y][i] = 85 << 4
    return blocks if any_ else None
def caves(cx, cz):
    """Hills to 90 with winding tunnels, rooms and shafts."""
    blocks = [[0] * 256 for _ in range(96)]; s = math.sin
    for z in range(16):
        for x in range(16):
            wx, wz = cx * 16 + x, cz * 16 + z; h = height(wx, wz) + 8; i = z << 4 | x; a, b, c, d = s(wx / 9) + s(wz / 13), s(wz / 8) + s(wx / 15), wx / 17 + wz / 21, wx / 12 - wz / 10
            for y in range(h + 1):
                if y > 4 and (abs(a + s(y / 6 + c)) < .33 and abs(b + s(y / 7 + d)) < .45 or s(wx / 19) + s(wz / 17) + s(y / 9) > 2.55): continue
                blocks[y][i] = 7 << 4 if y == 0 else 2 << 4 if y == h else 1 << 4
    return blocks
C = {}
IX, IZ = 1000, -2008
LIGHTS = [bytes(rnd.choice((0xff, 0xff, 0xff, 0xfe, 0xef, 0xdd)) for _ in range(2048)) for _ in range(64)]      # as hard to pack as real light
def pack(blocks):
    """mask, bytes: blocks, light, light of the sky, biomes"""
    mask = 0; data = light = b''
    for s in range(16):
        rows = blocks[s * 16:s * 16 + 16] if blocks else []
        if not any(any(r) for r in rows): continue
        mask |= 1 << s; rows = rows + [[0] * 256] * (16 - len(rows)); data += struct.pack('<4096H', *(v for r in rows for v in r)); light += LIGHTS[rnd.randrange(64)]
    n = bin(mask).count('1'); return mask, data + light + b''.join(LIGHTS[rnd.randrange(64)] for _ in range(n)) + b'\x01' * 256
def spiral(cx, cz, view):
    return sorted(((cx + x, cz + z) for x in range(-view, view + 1) for z in range(-view, view + 1)), key=lambda p: (max(abs(p[0] - cx), abs(p[1] - cz)), p))
print('building', flush=True); t = time.time(); L, I = {}, {}
for p in spiral(0, 0, O.view): L[p] = pack(lobby(*p))
c = (IX >> 4, IZ >> 4)
for p in spiral(*c, 5):
    b = island(*p)
    if b: I[p] = pack(b)
NOTHING = pack(None)
EMPTY = {p: pack(None) for p in spiral(*c, 8) if p not in I}
raw = b''.join(v[1] for v in L.values()); print(f'lobby {len(L)} chunks {len(raw) >> 20} MB, {len(zlib.compress(raw, 6)) >> 10} KB on the line, island {len(I)} chunks, {time.time() - t:.0f} s', flush=True)
class Player:
    def __init__(s, sock): s.sock = sock; s.f = sock.makefile('rb'); s.limit = -1; s.line = Line(sock); s.lock = threading.Lock(); s.busy = 0; s.dim = 0
    def send(s, i, d=b''):
        p = vi(i) + d
        if s.limit >= 0: p = vi(len(p)) + zlib.compress(p, 6) if len(p) >= s.limit else vi(0) + p
        with s.lock: s.line.send(vi(len(p)) + p)
        if i == 0x26 and s.limit >= 0 and s.keep[0][0] in L: s.ready[s.keep] = vi(len(p)) + p
    def packet(s):
        n = i = 0
        while True:
            b = s.f.read(1)
            if not b: raise EOFError
            n |= (b[0] & 127) << 7 * i; i += 1
            if b[0] < 128: break
        d = B(s.f.read(n))
        if s.limit >= 0:
            z = d.vi()
            if z: d = B(zlib.decompress(d.d[d.p:]))
        return d
    ready = {}
    def bulk(s, some, pause=.05, each=10):
        """Up to ten chunks a tick, as Spigot. Packed only once, so that the server never is the slow part."""
        items = list(some.items()); due = time.perf_counter()
        for i in range(0, len(items), each):
            part = items[i:i + each]; name = tuple((p, len(d)) for p, (_, d) in part)
            if name in s.ready:
                with s.lock: s.line.send(s.ready[name])
                due += pause; time.sleep(max(0, due - time.perf_counter())); continue
            s.keep = name
            s.send(0x26, b'\x01' + vi(len(part)) + b''.join(struct.pack('>iiH', *p, m) for p, (m, _) in part) + b''.join(d for _, (_, d) in part))
            due += pause; time.sleep(max(0, due - time.perf_counter()))
    def place(s, x, y, z, yaw=0., pitch=0.): s.send(0x08, struct.pack('>dddffb', x, y, z, yaw, pitch, 0))
    def world(s, dim): s.send(0x07, struct.pack('>iBB', dim, 1, 0) + st('flat' if dim == 0 else 'default')); s.dim = dim
    def fly(s): s.send(0x39, struct.pack('>bff', 6 | 1, 0., .1))
    def go(s, words):
        if words[0] == 'hop': s.place(8.5 + 16 * int(words[1]), 92., 8.5, 45., 25.); return
        if words[0] == 'caves' and not C: C.update((p, pack(caves(*p))) for p in spiral(0, 0, 8))
        where, order = words[0], words[1] if len(words) > 1 else 'first'; ground = dict(L if where == 'lobby' else C if where == 'caves' else I); mx, mz = (0, 0) if where != 'island' else (rnd.randrange(-400, 400), rnd.randrange(-400, 400))
        if 'empty' in words: ground.update(EMPTY)
        if mx or mz: ground = {(x + mx, z + mz): v for (x, z), v in ground.items()}
        if 'near' not in words: s.world(-1); s.world(0)
        s.fly(); at = (8.5, 92., 8.5, 45., 25.) if where != 'island' else (IX + mx * 16 + .5, 72., IZ + mz * 16 - 40.5, 0., 12.)
        if order == 'first': s.place(*at); s.bulk(ground)
        elif order == 'late': s.bulk(ground); time.sleep(.15); s.place(*at)
        elif order == 'split': time.sleep(.15); s.place(*at); time.sleep(.1); s.bulk(ground)
        elif order == 'again': s.place(*at); s.bulk({p: NOTHING for p in ground}); time.sleep(.6); s.bulk(ground)
        elif order == 'middle': items = list(ground.items()); s.bulk(dict(items[:len(items) // 2])); time.sleep(.05); s.place(*at); s.bulk(dict(items[len(items) // 2:]))
        s.send(0x02, st('{"text":"arrived"}') + b'\x00')
    def run(s):
        d = s.packet(); d.vi(); d.vi(); d.st(); d.r(2); state = d.vi()
        if state != 2: return
        s.packet(); s.packet; s.send(3, vi(256)); s.limit = 256; s.send(2, st('00000000-0000-0000-0000-000000000001') + st('Tester'))
        s.send(1, struct.pack('>iBbBB', 1, 1, 0, 1, 20) + st('flat') + b'\x00'); s.fly()
        threading.Thread(target=s.alive, daemon=True).start(); s.place(8.5, 92., 8.5, 45., 25.); threading.Thread(target=s.bulk, args=(L,), daemon=True).start()
        while True:
            d = s.packet(); i = d.vi()
            if i == 1:
                t = d.st().split()
                if t[0] == 'go': threading.Thread(target=s.go, args=(t[1:],), daemon=True).start()
                if t[0] == 'line': O.rtt, O.loss, O.rate = float(t[1]), float(t[2]), float(t[3])
    def alive(s):
        while True: s.send(0, vi(7)); time.sleep(5)
v = socket.create_server(('127.0.0.1', O.port))
class Dry(Player):
    def __init__(s): s.limit = 256; s.lock = threading.Lock(); s.line = type('L', (), {'send': lambda *a: None})()
Dry().bulk(L, 0); print('ready', flush=True)
while True:
    c_, _ = v.accept(); c_.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    def one(p):
        try: p.run()
        except (EOFError, OSError, struct.error, IndexError): pass
    threading.Thread(target=one, args=(Player(c_),), daemon=True).start()
