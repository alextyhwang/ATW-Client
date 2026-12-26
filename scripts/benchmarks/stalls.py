#!/usr/bin/env python3
"""How even the frames are, how old the input is when a picture is finished, and what each stall was, from the test mod's "slow on" (1.8.9).

    stalls.py STEPS NAME [...] [--who FILE] [--sides A,B]      STEPS.NAME.parts and STEPS.NAME.latency

A stall is a frame that took 4 ms and three quarters more than the middle one. Its cause is the first of these that fits:
    computer    the witness thread stood still as well, for at least 40 % of the time lost, without Java's collector
    collector   Java's garbage collector ran
    other card  the card needed much longer, and another program drew at that moment (--who: notes of a watcher on the same clock)
    card        the card needed much longer
    a section   what the game's thread was in longest, beyond a middle frame
Look: from the turn of the camera to the finished picture. Click: from the last time the mouse and keys were read. Showing the picture on a screen comes on top."""
import argparse, bisect, re, statistics as st
from collections import Counter, defaultdict
from pathlib import Path


def share(some, part): some = sorted(some); return some[min(len(some) - 1, int(len(some) * part))]


def drawing(file):
    """When other programs used more than 4 % of the card."""
    found = []
    for line in Path(file).read_text('utf8', 'replace').splitlines() if file else []:
        m = re.match(r'(\d+) card (.+?) ([\d.]+)\s*$', line)
        if m and m[2] != 'Client.exe' and float(m[3]) > 4: found.append((int(m[1]) - 1.2e9, int(m[1]) + .2e9, m[2]))
    return found


def read(steps, name):
    lines = Path(f'{steps}.{name}.parts').read_text('utf8').splitlines(); names = lines[0][2:].split('|'); frames = []
    for line in lines[1:]:
        p = line.split(); parts = defaultdict(float)
        for x in p[9:]: a, b = x.split(':'); parts[names[int(a)]] += int(b) / 1e6
        frames.append(dict(at=int(p[0]), ms=int(p[1]) / 1e6, tick=p[2] == '1', pieces=int(p[3]), gc=int(p[5]), card=int(p[7]) / 1e6, parts=parts, side=0))
    ages, gaps = [], []
    for line in Path(f'{steps}.{name}.latency').read_text('utf8').splitlines():
        p = line.split()
        if p[0] == 'gap': gaps.append((int(p[1]), int(p[1]) + int(p[2])))
        elif p[0] != '#': ages.append([int(x) for x in p])
    starts = [f['at'] for f in frames]
    for turned, polled, sent, done, side in ages:
        i = bisect.bisect_right(starts, sent) - 1
        if 0 <= i < len(frames) and sent <= frames[i]['at'] + frames[i]['ms'] * 1e6 + 1e6: frames[i].update(side=side, look=(done - turned) / 1e6, click=(done - polled) / 1e6)
    return frames, gaps


def cause(f, usual, middle, card, gaps, others):
    lost, a, b = f['ms'] - middle, f['at'], f['at'] + f['ms'] * 1e6
    if f['gc'] > 0: return 'collector'
    if sum(max(0, min(b, y) - max(a, x)) for x, y in gaps) / 1e6 > .4 * lost: return 'computer'
    if f['card'] - card > .5 * lost: return 'other card' if any(x <= b and y >= a for x, y, _ in others) else 'card'
    return max(f['parts'], key=lambda k: f['parts'][k] - usual.get(k, 0), default='?')


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument('steps'); ask.add_argument('names', nargs='+'); ask.add_argument('--who'); ask.add_argument('--sides', default=''); ask.add_argument('--skip', type=float, default=0, help='seconds at the begin of each turn that do not count')
    a = ask.parse_args(); others = drawing(a.who); label = a.sides.split(',') if a.sides else []
    print(f'{"":26}{"FPS":>6}{"1% low":>7} | frame, ms: middle  spread  step  99th  longest | look: middle  99th | click: middle  99th | stalls')
    for name in a.names:
        frames, gaps = read(a.steps, name)
        if a.skip:
            begun, kept = 0, []
            for i, f in enumerate(frames):
                if not i or f['side'] != frames[i - 1]['side']: begun = f['at']
                if f['at'] - begun > a.skip * 1e9: kept.append(f)
            frames = kept
        for side in sorted({f['side'] for f in frames}):
            some = [f for f in frames if f['side'] == side]
            if len(some) < 50: continue
            ms = [f['ms'] for f in some]; middle, card = st.median(ms), st.median(f['card'] for f in some)
            near = [f for f in some if abs(f['ms'] - middle) < .1 * middle] or some; usual = defaultdict(float)
            for f in near:
                for k, v in f['parts'].items(): usual[k] += v / len(near)
            # From one frame to the next, only inside a turn.
            steps = [abs(x['ms'] - y['ms']) for x, y in zip(frames, frames[1:]) if x['side'] == y['side'] == side]
            slow = [f for f in some if f['ms'] > max(middle + 4, 1.75 * middle)]; causes = Counter(cause(f, usual, middle, card, gaps, others) for f in slow)
            worst = sorted(ms, reverse=True)[:max(1, len(ms) // 100)]
            look, click = [f['look'] for f in some if 'look' in f], [f['click'] for f in some if 'click' in f]
            print(f'{name + (" " + label[side] if side < len(label) else ""):26}{1000 / st.mean(ms):6.0f}{1000 / st.mean(worst):7.0f} | {middle:17.2f}{st.pstdev(ms):8.2f}{st.mean(steps):6.2f}{share(ms, .99):6.1f}{max(ms):9.1f} | '
                  f'{st.median(look):12.2f}{share(look, .99):6.1f} | {st.median(click):13.2f}{share(click, .99):6.1f} | {len(slow)} of {len(some)}: ' + ', '.join(f'{k} {v}' for k, v in causes.most_common(6)))


if __name__ == '__main__': main()
