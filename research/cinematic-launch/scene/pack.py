"""pack.py OUT.film CHECK IN.hevc[@FIRST[:STEP]] ...: a film for the launcher.

Windows often has no decoder for H.265, but nearly every graphics card since 2015 does, and it wants to be told about each picture in a fixed
form (DXVA_PicParams_HEVC in Microsoft's "DirectX Video Acceleration Specification for High Efficiency Video Coding"). This reads the stream
once, here, so that the launcher only hands things on. CHECK is the picture (counted as shown) whose fingerprint the launcher compares: a card
or driver that gets it wrong is noticed before anyone sees it.

The film counts in 240ths of a second. FIRST is the number of the part's first picture and STEP how far apart they are: 4 (the default) for a room with 60 pictures a second,
1 for an ending with 240. Such an ending is in three layers (x265: temporal-layers=3), so the launcher can leave out those it does not need. CHECK counts in the same way and is in the first part.

File, little endian: "ATWFILM2", u16 width, height, pictures a second, slots; u32 pictures, check; 16 bytes MD5 of every eighth row of the check
picture's brightness; u32 size of the table; the table as qUncompress wants it; then the pictures. The table has, in decoding order: u32 place,
u32 size, u32 number as shown with the layer in its two highest bits, the picture parameters.

Made for what x265 writes here: one slice a picture, closed groups, no tiles, long term references, scaling lists or PCM. Anything else stops it.
"""
import hashlib, struct, subprocess, sys, zlib

PARAMS = struct.Struct('<HHH 12B b B HH II bb BB 19H 21H B bb B i 15B B 15i 8B 8B 8B HH I')


class Bits:
    def __init__(self, data):
        # 00 00 03 is written where 00 00 0x would look like the start of a picture.
        self.data, self.at = data.replace(b'\0\0\3', b'\0\0'), 0

    def u(self, n=1):
        v = 0
        for _ in range(n):
            v = v << 1 | self.data[self.at >> 3] >> (7 - (self.at & 7)) & 1
            self.at += 1
        return v

    def ue(self):
        n = 0
        while not self.u():
            n += 1
        return (1 << n) - 1 + self.u(n)

    def se(self):
        v = self.ue()
        return (v + 1) // 2 if v & 1 else -(v // 2)


def need(what, why):
    if not what:
        sys.exit('cannot pack this stream: ' + why)


def read_sets(b, index, count, sets):
    """One short-term reference picture set: (before, after) as lists of (distance, used), and how many the set it leans on has."""
    lean = 0
    if index and b.u():
        back = b.ue() + 1 if index == count else 1
        sign, size = b.u(), b.ue() + 1
        delta = -size if sign else size
        old = sets[index - back]
        old = old[0] + old[1]
        lean = len(old)
        both = []
        for d, _ in old + [(0, 0)]:
            used = b.u()
            if used or b.u():
                both.append((d + delta, used))
        return sorted((x for x in both if x[0] < 0), reverse=True), sorted(x for x in both if x[0] > 0), lean
    n, p = b.ue(), b.ue()
    before, after, d = [], [], 0
    for _ in range(n):
        d -= b.ue() + 1
        before.append((d, b.u()))
    d = 0
    for _ in range(p):
        d += b.ue() + 1
        after.append((d, b.u()))
    return before, after, lean


def read_sps(b):
    s = {}
    b.u(4)
    layers = b.u(3)
    b.u(1 + 88 + 8)
    if layers:
        there = [(b.u(), b.u()) for _ in range(layers)]
        b.u(2 * (8 - layers))
        for profile, level in there:
            b.u(88 * profile + 8 * level)
    b.ue()
    s['chroma'] = b.ue()
    need(s['chroma'] == 1, 'not 4:2:0')
    s['w'], s['h'] = b.ue(), b.ue()
    need(not b.u(), 'cropped')
    s['luma'], s['chromabits'] = b.ue(), b.ue()
    need(s['luma'] == s['chromabits'] == 0, 'not 8 bits')
    s['poc'] = b.ue()
    for _ in range(0 if b.u() else layers, layers + 1):
        s['buffering'] = b.ue()
        b.ue(), b.ue()
    for k in ('mincb', 'diffcb', 'mintb', 'difftb', 'inter', 'intra'):
        s[k] = b.ue()
    need(not b.u(), 'scaling lists')
    s['amp'], s['sao'] = b.u(), b.u()
    need(not b.u(), 'PCM')
    n = b.ue()
    s['sets'] = []
    for i in range(n):
        s['sets'].append(read_sets(b, i, n, s['sets']))
    need(not b.u(), 'long term references')
    s['mvp'], s['strong'] = b.u(), b.u()
    return s


def read_pps(b):
    p = {}
    b.ue(), b.ue()
    p['dependent'], p['output'], p['extra'], p['hiding'], p['cabac'] = b.u(), b.u(), b.u(3), b.u(), b.u()
    p['l0'], p['l1'], p['qp'] = b.ue(), b.ue(), b.se()
    p['constrained'], p['skip'], p['delta'] = b.u(), b.u(), b.u()
    p['depth'] = b.ue() if p['delta'] else 0
    p['cb'], p['cr'] = b.se(), b.se()
    p['offsets'], p['weighted'], p['biweighted'], p['bypass'] = b.u(), b.u(), b.u(), b.u()
    need(not b.u(), 'tiles')
    p['sync'], p['across'] = b.u(), b.u()
    p['override'] = p['off'] = p['beta'] = p['tc'] = 0
    if b.u():
        p['override'], p['off'] = b.u(), b.u()
        if not p['off']:
            p['beta'], p['tc'] = b.se(), b.se()
    need(not b.u(), 'scaling lists')
    p['modification'], p['merge'], p['extension'] = b.u(), b.ue(), b.u()
    return p


def flags(*parts):
    v = at = 0
    for value, bits in parts:
        v |= (value & (1 << bits) - 1) << at
        at += bits
    return v


def pack(parts, target, check):
    data, table, slots, shown, about = bytearray(), bytearray(), 0, set(), set()
    for source, first, step in parts:
        slots = max(slots, part(source, first, step, data, table, shown, about))
    need(len({each[:2] for each in about}) == 1, 'the parts have different sizes')
    need(check in shown, 'there is no such check picture')
    source, first, step = parts[0]
    w, h = next(iter(about))[:2]
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', source, '-vf', f'select=eq(n\\,{(check - first) // step})', '-frames:v', '1', '-pix_fmt', 'yuv420p', '-f', 'rawvideo', '-'],
                         capture_output=True, check=True).stdout
    need(len(raw) == w * h * 3 // 2, 'the check picture cannot be read')
    print_of = hashlib.md5(b''.join(raw[y * w:(y + 1) * w] for y in range(0, h, 8))).digest()
    packed = struct.pack('>I', len(table)) + zlib.compress(bytes(table), 9)
    with open(target, 'wb') as f:
        f.write(b'ATWFILM2' + struct.pack('<4H2I', w, h, 240, slots, len(shown), check) + print_of + struct.pack('<I', len(packed)) + packed + data)
    print(f'{target}: {w} x {h}, {len(shown)} pictures, {slots} slots, table {len(packed) / 1e3:.0f} KB, {(len(packed) + len(data)) / 1e6:.1f} MB')


def part(source, first, step, data, table, all_shown, about):
    stream = open(source, 'rb').read()
    # What lies between two starts (00 00 01); a zero before a start belongs to the start.
    starts, at = [], stream.find(b'\0\0\1')
    while at >= 0:
        starts.append(at + 3)
        at = stream.find(b'\0\0\1', at + 3)
    sps = pps = None
    layers = {}
    known, slots, shown, group, last, count = {}, 0, set(), 0, 0, 0
    groups_end = 0
    for i, at in enumerate(starts):
        nal = bytearray(stream[at:starts[i + 1] - 3 if i + 1 < len(starts) else len(stream)].rstrip(b'\0'))
        kind, layer = nal[0] >> 1 & 63, (nal[1] & 7) - 1
        if kind == 33:
            sps = read_sps(Bits(nal[2:]))
        elif kind == 34:
            pps = read_pps(Bits(nal[2:]))
        if kind >= 32:
            continue
        b = Bits(nal[2:200])
        need(b.u(), 'more than one slice a picture')
        key, idr = 16 <= kind <= 23, kind in (19, 20)
        need(idr or not key, 'open groups')
        if key:
            b.u()
        b.ue()
        b.u(pps['extra'])
        b.ue()
        if pps['output']:
            b.u()
        before, after, lean, bits = [], [], 0, 0
        if idr:
            group = groups_end
            poc = last = 0
            known, layers = {}, {}
        else:
            size = sps['poc'] + 4
            low, top = b.u(size), 1 << size
            high = last & -top
            old = last & top - 1
            high += top if low < old and old - low >= top // 2 else -top if low > old and low - old > top // 2 else 0
            poc = high + low
            n = len(sps['sets'])
            if not b.u():
                at0 = b.at
                before, after, lean = read_sets(b, n, n, sps['sets'])
                bits = b.at - at0
            else:
                before, after, _ = sps['sets'][b.u((n - 1).bit_length()) if n > 1 else 0]
                lean = 0
        # Later numbers count from the last picture others may lean on, in the lowest layer.
        if nal[1] & 7 == 1 and not (kind < 16 and kind % 2 == 0) and not 6 <= kind <= 9:
            last = poc
        # What stays: everything the set names, used now or only later.
        refs = [(poc + d, used, side) for side, part in ((0, before), (1, after)) for d, used in part]
        for r, _, _ in refs:
            need(r in known, f'picture {poc} needs {r}, which is gone')
        known = {r: known[r] for r, _, _ in refs}
        slot = min(set(range(16)) - set(known.values()))
        slots = max(slots, slot + 1)
        lists = [[], []]
        for n, (_, used, side) in enumerate(refs):
            if used:
                lists[side].append(n)
        fill = lambda x, n, v=255: (list(x) + [v] * n)[:n]
        need(len(refs) <= 15 and max(map(len, lists)) <= 8, 'too many references')
        number = first + (group + poc) * step
        need(layer < 3 and all(layers[r] <= layer for r, used, _ in refs if used), f'picture {number} leans on a higher layer')
        # Both decoders are told of a stream without layers.
        if kind in (2, 3):
            nal[0] = (kind - 2) << 1
        nal[1] = 1
        table += struct.pack('<III', len(data), len(nal) + 3, number | layer << 30) + PARAMS.pack(
            sps['w'] >> sps['mincb'] + 3, sps['h'] >> sps['mincb'] + 3,
            flags((sps['chroma'], 2), (0, 1), (0, 3), (0, 3), (sps['poc'], 4)),
            slot, sps['buffering'], sps['mincb'], sps['diffcb'], sps['mintb'], sps['difftb'], sps['inter'], sps['intra'], len(sps['sets']), 0,
            pps['l0'], pps['l1'], pps['qp'], lean, bits, 0,
            flags((0, 1), (sps['amp'], 1), (sps['sao'], 1), (0, 1), (0, 4), (0, 4), (0, 2), (0, 2), (0, 1), (0, 1), (sps['mvp'], 1), (sps['strong'], 1),
                  (pps['dependent'], 1), (pps['output'], 1), (pps['extra'], 3), (pps['hiding'], 1), (pps['cabac'], 1)),
            flags((pps['constrained'], 1), (pps['skip'], 1), (pps['delta'], 1), (pps['offsets'], 1), (pps['weighted'], 1), (pps['biweighted'], 1),
                  (pps['bypass'], 1), (0, 1), (pps['sync'], 1), (0, 1), (0, 1), (pps['across'], 1), (pps['override'], 1), (pps['off'], 1),
                  (pps['modification'], 1), (pps['extension'], 1), (key, 1), (idr, 1), (key, 1)),
            pps['cb'], pps['cr'], 0, 0, *[0] * 40, pps['depth'], pps['beta'], pps['tc'], pps['merge'], poc,
            *fill([known[r] for r, _, _ in refs], 15), 0, *fill([r for r, _, _ in refs], 15, 0),
            *fill(lists[0], 8), *fill(lists[1], 8), *[255] * 8, 0, 0, count + 1)
        data += b'\0\0\1' + nal
        need(group + poc not in shown and number not in all_shown, 'two pictures at one time')
        all_shown.add(number)
        shown.add(group + poc)
        groups_end = max(groups_end, group + poc + 1)
        known[poc] = slot
        layers[poc] = layer
        count += 1
    need(shown == set(range(count)), 'pictures missing')
    # The rest may be another one in each part: both systems are told of it with the part's first picture.
    need(not sps['sets'], 'lists of references that belong to the stream')
    about.add((sps['w'], sps['h'], source))
    return slots


if __name__ == '__main__':
    given = []
    for each in sys.argv[3:]:
        name, _, where = each.partition('@')
        begins, _, apart = where.partition(':')
        given.append((name, int(begins or 0), int(apart or 4)))
    pack(given, sys.argv[1], int(sys.argv[2]))
