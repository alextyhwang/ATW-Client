#!/usr/bin/env python3
"""Measures 1.8.9 on a Mac by itself: sharpness, frames, the frames that wait, and whether the pictures stay the same.

classic_measure.py PACKAGE --mods FOLDER [--only NAME,...] [--seconds 5] [--out FOLDER]

PACKAGE is a throwaway copy without an account (cp -cRp makes one for nothing). FOLDER has the jars to try and ATWMeasure
(gradlew driverJar in weave-mods/atw-render-boost). Works over SSH: the game starts in the desktop session, where LWJGL 2 needs to be.
Nobody may use the Mac meanwhile, because the game has to be in front. It plays alone in a world of its own and can reach no other computer."""
import argparse, json, os, plistlib, re, shutil, subprocess, sys, time
from pathlib import Path

HERE = Path(__file__).resolve().parent
SCENE = ['world measure 20261223', 'wait 60', 'free', 'server gamerule doDaylightCycle false', 'server gamerule doMobSpawning false', 'server time set 6000', 'server weather clear',
         'server difficulty peaceful', 'server tp @a 8 130 8 0 14', 'wait 20', 'pin 8.5 130 8.5 0 14', 'wait 20', 'front', 'info', 'ground vbo', 'settle 25', 'wall', 'crowd 40', 'wait 30', 'surface', 'wait 5']


def bench(name, setup, back=(), queue=False):
    return [*setup, 'wait 10', f'bench {name} SECONDS' + (' queue' if queue else ''), *back]


def ground(name, how): return [f'ground {how}', 'settle 12', 'outline on', *bench(name, [])]


def looks(name, like=''):
    """With and without outlines, in a fight, and in fog."""
    shot = lambda what: f'picture {name}-{what} {like}-{what}' if like else f'picture {name}-{what}'
    # Lunar places its HUD by a rule of its own, so each GUI scale is a picture to look at.
    return ['outline on', *(s for scale in (3, 2, 0) for s in (f'scale {scale}', 'wait 25', f'picture {name}-gui{scale}')), 'scale 0', 'wait 5', shot('on'), 'outline off', shot('off'), 'fight on', 'wait 5', shot('fight'), 'outline on', shot('fight-on'), 'fight off', 'server effect @a 15 30 0 true', 'wait 40', shot('fog'), 'server effect @a clear', 'wait 40']


def plan(old):
    """In turns: forwards and backwards, so that a Mac that gets warm does not decide."""
    both = lambda steps: [s for part in steps for s in part] + [s.replace('bench ', 'bench again-', 1) if s.startswith('bench ') else s for part in reversed(steps) for s in part]
    if old == 'points':
        return ['outline on', 'picture points-on', 'outline off', 'picture points-off', *both([ground('lists', 'lists'), ground('vbo', 'vbo')]), 'ground vbo', 'settle 12', *bench('plain', ['outline off'])]
    if old == 'sharp':
        return [*looks('sharp'), 'outline on', 'ground lists', 'settle 12', 'picture sharp-lists sharp-on', 'ground regions', 'settle 12', 'picture sharp-regions sharp-on', 'ground vbo', 'settle 12',
                *both([ground('lists', 'lists'), ground('vbo', 'vbo'), ground('regions', 'regions')]), 'ground vbo', 'settle 12',
                *both([bench('frame', ['update frame', 'outline on']), bench('lean', ['update lean'], ['update frame']), bench('engine', ['engine on'], ['engine off'])]),
                *bench('plain', ['outline off']), *bench('queue', ['outline on'], (), True), *bench('fence', ['limit fence'], ['limit none']), *bench('finish', ['limit finish'], ['limit none'])]
    if old.startswith('looks'): return looks(old, 'looks-old' if old == 'looks-new' else '')
    if old in ('shipped', 'now'):
        first = ['ground lists', 'settle 12'] if old == 'shipped' else ['ground regions', 'settle 12']
        return [*first, *both([bench('outlines', ['outline on']), bench('plain', ['outline off'])]), *bench('queue', ['outline on'], (), True), *([] if old == 'shipped' else
            ['value com.atw.feel.Input again', *bench('limit60', ['fps 60'], ['fps 260']), 'value com.atw.feel.Input again'])]
    if old.startswith('mouse'):
        # The wheel changes the slot only where Lunar's setting disableHotbarScrolling is off.
        sizes = [s for scale in (3, 2, 0) for s in (f'scale {scale}', 'wait 25', f'picture {old}-SIZE{scale}')]    # Lunar looks at the scale once a second
        inside = ['scale 0', 'active', 'play', 'wait 5', 'state caught', 'inventory', 'wait 5', 'state opened', 'hand wheel 0', 'hand click tab 1', 'wait 4', 'state clicked', 'hand click tab 0', 'wait 4', 'hand wheel -2', 'wait 4', 'state scrolled', 'close', 'wait 5']
        turns = ['active', 'unpin', 'play', 'wait 5', 'state before', *(s for speed in (500, 8000) for s in (f'hand turn 400 {speed}', 'wait 5', f'state turned-at-{speed}'))]
        world = ['pin 8.5 130 8.5 0 14', 'wait 3', 'active', 'play', 'wait 5', 'state aiming', 'hand click', 'wait 3', 'state broke', 'hand wheel -1', 'wait 3', 'state slot', 'hand wheel 1', 'wait 3', 'state slot-back']
        return ['value com.atw.feel.Moves skipped', *(s.replace('SIZE', 'window') for s in sizes), *inside, *turns, *world, 'value com.atw.feel.Moves skipped',
                'fullscreen', 'wait 30', 'front', 'info', *(s.replace('SIZE', 'full') for s in sizes), *inside, 'fullscreen', 'wait 30', 'info']
    if old == 'close':
        return both([['ground vbo', 'settle 12', *bench('vbo', ['outline on']), *bench('vbo-lean', ['update lean'], ['update frame'])],
                     ['ground regions', 'settle 12', *bench('regions', ['outline on']), *bench('regions-lean', ['update lean'], ['update frame'])]]) * 2
    return [*looks('players', 'sharp'), *both([bench('new', ['outline on']), bench('new-plain', ['outline off']), bench('new-lean', ['outline on', 'update lean'], ['update frame'])]),
            *bench('new-all', ['ground regions', 'settle 12', 'outline on', 'update lean']), *bench('new-all-engine', ['engine on'], ['engine off'])]


STARTS = {'points': ['-Datw.retina=false', '-Datw.mac.fast=regions'], 'sharp': ['-Datw.mac.fast=regions'], 'players': ['-Datw.mac.fast=players,regions'],
          'shipped': ['-Datw.retina=false', '-Datw.mac.fast=false'], 'now': [],    # v4 against what is on by itself today
          'looks-old': ['-Datw.mac.fast=false'], 'looks-new': ['-Datw.mac.fast=true'], 'looks-points': ['-Datw.retina=false'],    # pictures only
          'mouse': [], 'mouse-before': ['-Datw.retina=false', '-Datw.feel.off=moves'],    # a real mouse in menus and in a world
          'close': ['-Datw.mac.fast=players,regions']}    # the last two once more, in turns


# In the main menu, before there is a world: Singleplayer, and back.
BEFORE = ['front', 'wait 20', 'active', 'info', 'state menu', 'hand click design 0 34', 'wait 10', 'state singleplayer', 'close', 'wait 10']


def option(text, key, value):
    return re.sub(rf'(?m)^{key}:.*$', f'{key}:{value}', text) if re.search(rf'(?m)^{key}:', text) else text.rstrip('\n') + f'\n{key}:{value}\n'


def games(package):
    out = subprocess.run(['ps', '-axo', 'pid=,comm='], capture_output=True, text=True).stdout
    return [int(line.split(None, 1)[0]) for line in out.splitlines() if str(package) + '/' in line and line.rstrip().endswith('/java')]


def others(package):
    """Processor cores that other programs use now. A compiler beside the game makes every number worthless."""
    out = subprocess.run(['top', '-l', '2', '-n', '12', '-s', '1', '-stats', 'pid,cpu,command'], capture_output=True, text=True).stdout.rsplit('PID', 1)[-1]
    ours = {str(pid) for pid in games(package)}
    rows = [line.split(None, 2) for line in out.splitlines()[1:] if line.strip()]
    return sum(float(row[1]) for row in rows if row[0] not in ours and not row[2].startswith(('top', 'WindowServer', 'kernel_task'))) / 100


def quiet(package, limit=240):
    began = time.time()
    while others(package) > 1.5:
        if time.time() - began > limit: print('Other programs are busy. Do not believe these numbers.'); return
        time.sleep(3)


def stop(package):
    for signal in (15, 9):
        for pid in games(package):
            try: os.kill(pid, signal)
            except ProcessLookupError: pass
        for _ in range(20):
            if not games(package): return
            time.sleep(.2)


def desktop(package, out, version='1.8.9'):
    """A launch agent for the desktop session. Over SSH alone LWJGL 2 gets no display mode, and Java ends."""
    label = f'com.atw.measure.{os.getpid()}'; file = out / 'start.plist'
    file.write_bytes(plistlib.dumps({'Label': label, 'RunAtLoad': True, 'AbandonProcessGroup': True, 'LimitLoadToSessionType': 'Aqua', 'WorkingDirectory': str(package),
        'ProgramArguments': [str(package / 'atw-launch.app/Contents/MacOS/atw-launch'), '--offline', '--game-version', version], 'EnvironmentVariables': {'ALSOFT_DRIVERS': 'null', 'ATW_LAUNCH_SHOW': '0'}}))
    subprocess.run(['launchctl', 'bootout', f'gui/{os.getuid()}/{label}'], capture_output=True)
    subprocess.run(['launchctl', 'bootstrap', f'gui/{os.getuid()}', str(file)], check=True)
    return lambda: subprocess.run(['launchctl', 'bootout', f'gui/{os.getuid()}/{label}'], capture_output=True)


def run(package, out, name, steps, properties, size, limit):
    game = package / 'data/home/AppData/Roaming/.minecraft/lunarclient'
    (game / 'servers.dat').write_bytes(b'\x0a\x00\x00\x09\x00\x07servers\x0a\x00\x00\x00\x00\x00')
    text = (game / 'options.txt').read_text('utf8')
    for key, value in dict(soundCategory_master='0.0', soundCategory_music='0.0', pauseOnLostFocus='false', fullscreen='false', maxFps='260', enableVsync='false', useVbo='true', renderDistance='12', guiScale='0').items():
        text = option(text, key, value)
    (game / 'options.txt').write_text(text, 'utf8')
    lunar = game / 'optionsLC.txt'
    if lunar.exists():
        saved = json.loads(lunar.read_text('utf8')); saved.update(fullscreen='false', pauseOnLostFocus='false'); lunar.write_text(json.dumps(saved, separators=(',', ':')), 'utf8')
    hosts = out / 'hosts.txt'; hosts.write_text('127.0.0.1 localhost\n')
    asked = out / f'{name}.txt'; asked.write_text('\n'.join(steps) + '\n'); [old.unlink() for old in out.glob(f'{name}.txt.hand*')]; found = Path(str(asked) + '.out'); found.unlink(missing_ok=True)
    config = package / 'config/settings.json'; settings = json.loads(config.read_text('utf-8-sig'))
    kept = re.sub(r'\s*-D(jdk\.net\.hosts\.file|atw\.\S+?)=\S+', '', settings.get('jvmArgs', ''))
    settings['jvmArgs'] = ' '.join([kept.strip(), f'-Djdk.net.hosts.file={hosts}', f'-Datw.measure={asked}', *properties]); settings['windowWidth'], settings['windowHeight'] = size
    config.write_text(json.dumps(settings, indent=1))
    stop(package); quiet(package); began = time.time(); end = desktop(package, out); lines = []; busy = {}
    try:
        while time.time() - began < limit:
            time.sleep(.5); lines = found.read_text('utf8').splitlines() if found.exists() else []
            for number, order in re.findall(r'^HAND (\d+) (.*)$', '\n'.join(lines), re.M):
                done = Path(f'{asked}.hand{number}')
                if not done.exists(): done.write_text(subprocess.run([str(out / 'hand'), *order.split()], capture_output=True, text=True).stdout)
            if lines and not name.startswith('mouse'): busy[len(lines)] = max(busy.get(len(lines), 0), others(package))
            if lines and lines[-1] == 'DONE': break
            if time.time() - began > 25 and not games(package): print(f'{name}: the game ended'); break
        else: print(f'{name}: not finished after {limit} s')
    finally: end(); time.sleep(1); stop(package)
    print(f'== {name}: {time.time() - began:.0f} s')
    # A line is written when its run is over, so what was busy before it belongs to it.
    return [line + (f'   DISTURBED, others used {busy[i]:.1f} cores' if line.startswith('BENCH') and busy.get(i, 0) > 1.5 else '') for i, line in enumerate(lines)]


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument('package', type=Path); ask.add_argument('--mods', type=Path, required=True); ask.add_argument('--only', default='shipped,now,looks-old,looks-new')
    ask.add_argument('--seconds', default='5'); ask.add_argument('--size', default='1200x780'); ask.add_argument('--out', type=Path); ask.add_argument('--steps', help='these steps instead, with ;')
    a = ask.parse_args(); package = a.package.resolve(); out = (a.out or package.parent / 'measured').resolve(); out.mkdir(parents=True, exist_ok=True)
    if [p for p in (package / 'config').iterdir() if 'account' in p.name.lower() or p.suffix == '.dat']: sys.exit('This package has an account. Take a copy without one.')
    home = package / 'data/home/.weave/mods'; library = out / 'measure.dylib'
    for jar in a.mods.glob('*.jar'): shutil.copy(jar, home / jar.name)
    subprocess.run(['clang', '-O2', '-dynamiclib', '-framework', 'AppKit', '-framework', 'OpenGL', str(HERE / 'classic_measure.m'), '-o', str(library)], check=True)
    subprocess.run(['clang', '-O2', '-framework', 'ApplicationServices', str(HERE / 'classic_hand.c'), '-o', str(out / 'hand')], check=True)
    began = time.time()
    try:
        for name in a.only.split(','):
            steps = [f'library {library}', *(BEFORE if name.startswith('mouse') else []), *SCENE, *([s.strip() for s in a.steps.split(';')] if a.steps else plan(name)), 'errors', 'quit']
            for line in run(package, out, name, [s.replace('SECONDS', a.seconds) for s in steps], STARTS[name], tuple(map(int, a.size.split('x'))), 280):
                if not line.startswith(('EXTENSIONS', 'READY', 'DONE', 'crowd')): print('  ' + line)
    finally: (home / 'ATWMeasure-0.1.0.jar').unlink(missing_ok=True)
    print(f'all: {time.time() - began:.0f} s, pictures in {out}')


if __name__ == '__main__': main()
