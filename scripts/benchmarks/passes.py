#!/usr/bin/env python3
"""Where the graphics chip and the game's thread spend a frame, section by section, from the test mod's "passes NAME SECONDS": passes.py FILE.passes [...]

The chip's times are means over every 16th frame. With a shader pack the names from "pack:" on, "deferred", "composite" and "final" are OptiFine's; the numbers count a pack's passes over the picture."""
import re, sys
from pathlib import Path


def table(path, least=.04):
    lines = Path(path).read_text('utf8').splitlines()
    head = dict(re.findall(r'(\w+)=([\d.]+)', lines[0]))
    parts = sorted(((float(chip), float(thread), name) for line in lines if line.startswith('# chip ') for chip, thread, name in [line[7:].split(' ', 2)]), reverse=True)
    print(f"\n{Path(path).name}: {float(head['frames']) / float(head['seconds']):.0f} FPS, chip {sum(p[0] for p in parts):.2f} ms a frame, thread {sum(p[1] for p in parts):.2f}")
    groups = (('shadow map', r'^shadow'), ('composites', r'^(composite|final|deferred|pack: mipmaps)'))
    for title, rule in groups:
        some = [p for p in parts if re.match(rule, p[2])]
        if some: print(f'  {title}: chip {sum(p[0] for p in some):.2f}, thread {sum(p[1] for p in some):.2f}')
    for chip, thread, name in parts:
        if chip >= least or thread >= 2 * least: print(f'    {chip:6.2f} {thread:6.2f}  {name}')


if __name__ == '__main__':
    print('  chip, thread: ms a frame')
    for path in sys.argv[1:]: table(path)
