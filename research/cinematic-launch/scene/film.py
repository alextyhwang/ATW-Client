"""film.py FOLDER VERSION PART... --starts 4.5,18.5,... [--lut F] [--night]: the takes of a version become its film, in FOLDER/film.

A PART is FILE:FIRST:COUNT, pictures of a take with 240 a second; the last one is the ending, the others are the rooms. FIRST is where it begins after its
lead. What is in motion in a passage (light, water, smoke) is not the same in all takes, so for the .4 seconds before and after each change-over every take
goes softly over into the first one, which stands at the same place there: the picture never jumps, whatever follows what.

Out come VERSION-1440.film (H.265, packed by pack.py: rooms with 60 pictures a second, each the mean of three of four, which is a natural blur; the ending with
240 in three layers), VERSION.json, the launcher's picture at each of STARTS (seconds; the first in the first room, the others for faster starts), and beside
the folder menu-VERSION.jpg, the menu's picture. All parts at once need about ten cores for five minutes; --only and --join split the work."""
import argparse, json, subprocess, sys, time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE, SOFT, RATE = Path(__file__).resolve().parent, 96, 240
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('folder', type=Path)
p.add_argument('version')
p.add_argument('parts', nargs='+')
p.add_argument('--starts', required=True)
p.add_argument('--lut')
p.add_argument('--night', action='store_true', help="the menu's picture gets darker in the middle, as night.py makes it")
p.add_argument('--quality', type=int, default=28)
p.add_argument('--jobs', type=int, default=3, help='parts at the same time; 1 keeps to about four threads, for a computer somebody else needs too')
p.add_argument('--only', help='make only the parts with these numbers (0,1,2) and stop: also on another computer, which needs nothing but ffmpeg')
p.add_argument('--join', action='store_true', help='the parts are there already: make the film of them')
o = p.parse_args()
F, OUT = o.folder.resolve(), o.folder.resolve() / 'film'
OUT.mkdir(exist_ok=True)
parts = [(a, int(b), int(c)) for a, b, c in (x.rsplit(':', 2) for x in o.parts)]
begin, at = [], 0
for _, _, count in parts:
    begin.append(at / RATE)
    at += count
END = at / RATE
starts = sorted({round(float(x), 4) for x in o.starts.split(',')})
print('rooms at', [round(x, 3) for x in begin[:-1]], 'ending at', round(begin[-1], 3), 'end', round(END, 3))
X265 = 'log-level=error:info=0:open-gop=0:ref=4:aq-mode=3:aq-strength=0.8:pools=4:frame-threads=2'
COLOR = '-pix_fmt yuv420p -color_primaries bt709 -color_trc bt709 -colorspace bt709 -color_range tv'.split()


def run(command):
    r = subprocess.run(command, capture_output=True, text=True, cwd=F)
    if r.returncode or r.stderr.strip():
        sys.exit(f'{r.stderr[-1500:]}\n{command[-1]} failed')


def stills(i):
    """Which pictures of a part are needed by themselves: where the film can begin, and the ending's last."""
    last = i == len(parts) - 1
    n = [round((s - begin[i]) * (RATE if last else 60)) for s in starts if begin[i] <= s < begin[i] + parts[i][2] / RATE]
    return sorted({*n, *([parts[i][2] - 1] if last else [0] if not n else [])})


def one(i):
    """The graph of a part: soft at its beginning and, for a room, at its end."""
    file, first, count = parts[i]
    lead_file, lead, _ = parts[0]
    last = i == len(parts) - 1
    keys = sorted({0, *[s - begin[i] for s in starts if begin[i] < s < begin[i] + count / RATE]})
    # -ss before -i is exact here: every picture is decoded from the key picture before it.
    seek = lambda f, n, frames: ['-ss', f'{max(0, n - .5) / RATE:.6f}', '-t', f'{(frames + 2) / RATE:.6f}', '-i', str(F / f)]
    fix = lambda k, frames: f'[{k}:v]trim=end_frame={frames},setpts=N/{RATE}/TB,format=gbrp'
    inputs, graph = seek(file, first, count), []
    pieces = [(0, count)]
    if i:
        inputs += seek(lead_file, lead, SOFT)
    if not last:
        inputs += seek(lead_file, lead - SOFT, SOFT)
    names = []
    head, tail = (SOFT if i else 0), (SOFT if not last else 0)
    graph.append(f'{fix(0, count)},split=3[h][m][t]')
    if head:
        graph += [f'[h]trim=end_frame={head},setpts=N/{RATE}/TB[h1]', f'{fix(1, head)}[k1]', f"[h1][k1]blend=all_expr='B+(A-B)*N/{head}'[a]"]
        names.append('[a]')
    else:
        graph.append('[h]nullsink')
    graph.append(f'[m]trim=start_frame={head}:end_frame={count - tail},setpts=N/{RATE}/TB[b]')
    names.append('[b]')
    if tail:
        graph += [f'[t]trim=start_frame={count - tail},setpts=N/{RATE}/TB[t1]', f'{fix(2 if i else 1, tail)}[k2]', f"[t1][k2]blend=all_expr='A+(B-A)*N/{tail}'[c]"]
        names.append('[c]')
    else:
        graph.append('[t]nullsink')
    graph.append(f"{''.join(names)}concat=n={len(names)},setpts=N/{RATE}/TB,tmix=frames=3:weights='1 1 1'" + (f",lut3d=file='{o.lut}'" if o.lut else '') + ',format=gbrp[w]')
    see, rate = '[w]', RATE if last else 60
    if last and o.night:
        run([sys.executable, str(HERE / 'night.py'), str(F / 'night.png')])
        inputs += ['-loop', '1', '-framerate', str(RATE), '-i', str(F / 'night.png')]
        n = count / RATE
        graph += [f'[{2 if i else 1}:v]format=rgba,fade=in:st={n - 3.4}:d=3.2:alpha=1[n]', f"[w][n]overlay=format=gbrp:shortest=1:enable='gte(t,{n - 3.4})'[x]"]
        see = '[x]'
    graph.append(see + ('' if last else f"select='eq(mod(n\\,4)\\,2)',setpts=N/60/TB,") + f"split=2[y][z];[y]scale=in_color_matrix=bt601:out_color_matrix=bt709[out];[z]select='{'+'.join(f'eq(n,{n})' for n in stills(i))}',format=rgb24[pics]")
    shape = 'temporal-layers=3:bframes=3:b-adapt=0:keyint=9000:min-keyint=1:scenecut=0' if last else 'keyint=900:bframes=6'
    few = ['-threads', '2'] if o.jobs == 1 else []
    inputs = [q for part in ([*few, i] if i == '-ss' else [i] for i in inputs) for q in part]
    run(['ffmpeg', '-v', 'error', '-y', *(['-filter_threads', '1'] if few else []), *inputs, '-filter_complex_threads', '2' if few else '4', '-filter_complex', ';'.join(graph),
         '-map', '[out]', '-an', '-r', str(rate), '-c:v', 'libx265', '-preset', 'slow', '-crf', str(o.quality), '-x265-params', f'{X265}:{shape}', '-forced-idr', '1',
         '-force_key_frames', ','.join(f'{k:.6f}' for k in keys), *COLOR, '-f', 'hevc', str(F / f'part{i}.hevc'),
         # Single pictures, for the launcher and the menu.
         '-map', '[pics]', '-an', '-fps_mode', 'passthrough', '-f', 'image2', str(F / f'part{i}-%d.png')])
    return i


def picture(png, to, quality, sampling):
    run(['magick', str(png), '-quality', str(quality), '-sampling-factor', sampling, str(to)])


t0 = time.time()
with ThreadPoolExecutor(o.jobs) as pool:
    for i in pool.map(one, [] if o.join else [i for i in range(len(parts)) if not o.only or str(i) in o.only.split(',')]):
        print(f'part {i}: {(F / f"part{i}.hevc").stat().st_size / 1e6:.1f} MB after {time.time() - t0:.0f} s', flush=True)
if o.only:
    sys.exit()
for old in OUT.glob(f'{o.version}*'):
    old.unlink()
check = round(starts[0] * 60) * 4 + 104
subprocess.run([sys.executable, str(HERE / 'pack.py'), str(OUT / f'{o.version}-1440.film'), str(check),
                *[f"{F / f'part{i}.hevc'}@{round(begin[i] * RATE)}:{1 if i == len(parts) - 1 else 4}" for i in range(len(parts))]], check=True)
last = len(parts) - 1
for s in starts:
    i = max(i for i, b in enumerate(begin) if b <= s + 1e-6)
    n = stills(i).index(round((s - begin[i]) * (RATE if i == last else 60))) + 1
    picture(F / f'part{i}-{n}.png', OUT / (f'{o.version}.jpg' if s == starts[0] else f'{o.version}-{s:g}.jpg'), 82, '4:2:0')
picture(F / f'part{last}-{len(stills(last))}.png', F / f'menu-{o.version}.jpg', 92, '4:4:4')
about = {'starts': starts, 'start': starts[0], 'rooms': begin[:-1], 'ending': begin[-1], 'end': round(END - .5 / RATE, 6)}
(OUT / f'{o.version}.json').write_text(json.dumps(about) + '\n')
print(json.dumps(about), f'{sum(f.stat().st_size for f in OUT.iterdir()) / 1e6:.1f} MB, {time.time() - t0:.0f} s')
