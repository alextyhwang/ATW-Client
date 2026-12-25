#!/usr/bin/env python3
"""What the slowest hundredth of the frames is made of, from the test mod's "slow on" (1.8.9).

    slow_frames.py FILE.parts [...]          one table for each measurement

The first column is a frame in the middle: the parts of the frames between the 45th and the 55th hundredth. The second is what a slow frame has on top. The kinds
below say how many of the slow frames had a tick, sent ground, met the garbage collector or loaded classes, against all frames."""
import statistics, sys
from collections import defaultdict
from pathlib import Path

KINDS = ('began', 'took', 'tick', 'pieces', 'bytes', 'gc', 'classes', 'chip', 'waited')


def read(path):
    lines = Path(path).read_text('utf8').splitlines()
    names, frames = lines[0][2:].split('|'), []
    for line in lines[1:]:
        words = line.split()
        frame, parts = dict(zip(KINDS, map(int, words))), defaultdict(int)
        for word in words[len(KINDS):]:
            which, took = word.split(':')
            parts[names[int(which)]] += int(took)
        frames.append((frame, parts))
    return frames


def mean(frames):
    out = defaultdict(float)
    for _, parts in frames:
        for name, took in parts.items(): out[name] += took / len(frames) / 1e6
    return out


def table(path, most=14):
    frames = sorted(read(path), key=lambda one: one[0]['took'])
    count = len(frames)
    if count < 200: return print(f'{path}: only {count} frames')
    slow, middle = frames[-(count // 100):], frames[int(count * .45):int(count * .55)]
    took = lambda some: statistics.mean(one['took'] for one, _ in some) / 1e6
    print(f"\n{Path(path).name}: {count} frames, {1e3 / took(frames):.0f} FPS, 1% low {1e3 / took(slow):.0f}; a middle frame {took(middle):.2f} ms, a slow one {took(slow):.2f}, longest {frames[-1][0]['took'] / 1e6:.1f}")
    usual, late = mean(middle), mean(slow)
    print('  on top of a middle frame, ms: ' + ', '.join(f'{name} {late[name] - usual[name]:+.2f}' for name in sorted(late, key=lambda name: usual[name] - late[name])[:most] if late[name] - usual[name] > .03))
    share = lambda some, test: 100 * sum(1 for one, _ in some if test(one)) / len(some)
    for name, test in (('with a tick', lambda f: f['tick']), ('ground sent', lambda f: f['pieces']), ('garbage collector', lambda f: f['gc']), ('classes loaded', lambda f: f['classes'])):
        print(f'  {name}: {share(slow, test):.0f} % of the slow ones, {share(frames, test):.0f} % of all')
    chip = lambda some: statistics.mean([one['chip'] for one, _ in some if one['chip'] > 0] or [0]) / 1e6
    print(f'  the graphics card: {chip(middle):.2f} ms in a middle frame, {chip(slow):.2f} in a slow one; ground sent: {statistics.mean(f["bytes"] for f, _ in frames) / 1024:.0f} KB a frame, {statistics.mean(f["bytes"] for f, _ in slow) / 1024:.0f} in a slow one')
    for frame, parts in frames[:-6:-1]:
        print(f"    {frame['took'] / 1e6:6.1f} ms: " + ', '.join(f'{name} {part / 1e6:.1f}' for name, part in sorted(parts.items(), key=lambda one: -one[1])[:4]) + f"; tick {frame['tick']}, pieces {frame['pieces']}, gc {frame['gc']} ms, classes {frame['classes']}, card {frame['chip'] / 1e6:.1f}")


if __name__ == '__main__':
    for path in sys.argv[1:]: table(path)
