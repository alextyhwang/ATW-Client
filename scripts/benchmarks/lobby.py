#!/usr/bin/env python3
"""Plays the made-up lobby in a test package of 1.8.9 and says how fast it was. Windows, Linux and the Mac; docs/LOBBY.md explains it.

    lobby.py PACKAGE                                              one round
    lobby.py PACKAGE --a "set CLASS FIELD true" --b "set CLASS FIELD false"    A B B A A B B A within one start
    lobby.py PACKAGE --a jar:old/ATWOverlay-0.1.0.jar --b jar:new/ATWOverlay-0.1.0.jar    A B B A A B B A, a start each
    lobby.py PACKAGE --profile                                    where one frame goes, from one more round
    lobby.py PACKAGE --allocations                                who makes garbage, from one more round with Java's recorder

A variant is a list with ';' between its parts: jar:FILE takes the place of the mod with that name, jvm:-Dx=y is a Java argument, env:NAME=VALUE a variable
for the game, and everything else is a step of the test mod (weave-mods/atw-render-boost/src/driver), such as "set" or "outline off".

PACKAGE is a throwaway copy without an account. The game can reach no other computer. Nothing else may run on this one while it measures."""
import argparse, json, os, re, shutil, socket, statistics, subprocess, sys, time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / 'scripts' / 'mac'))
import classic_measure as mac  # noqa: E402  its small helpers; the Mac's way to start a game
sys.path.insert(0, str(HERE))
import lobby_clock, lobby_modern, lobby_profile, lobby_rounds, lobby_server  # noqa: E402

WINDOWS, MAC = os.name == 'nt', sys.platform == 'darwin'
JAVA = 'java.exe' if WINDOWS else 'java'
FIRST = ['free', 'scale 3', 'connect 127.0.0.1:PORT', 'wait 60', 'close', 'fps 260', 'settle 15', 'outline on', 'entered', 'info']
# A program that keeps the game off the screen: open prints {"name"}, launch --desktop NAME --cwd DIR -- PROGRAM, close NAME.
# ATW_DESKTOP_SHARED names one that is there already and stays.
# The first is compared with the second: a quarter of the pixels. What costs the same there is not pixels.
SIZES = ('2296x1292', '1148x646', '2560x1440') if WINDOWS else ('1280x720', '640x360', '1920x1080')
DESKTOP = os.environ.get('ATW_DESKTOP')


def games(package):
    """The game's own process. In a Windows package Java is called ATW Client.exe, so its folder counts, not its name."""
    if MAC: return mac.games(package)
    if WINDOWS:
        ask = f"Get-Process | Where-Object {{ $_.Path -like '{package}\\runtime\\*' }} | ForEach-Object Id"
        return [int(line) for line in subprocess.run(['powershell', '-NoProfile', '-c', ask], capture_output=True, text=True).stdout.split()]
    found = []
    for process in Path('/proc').glob('[0-9]*'):
        try:
            if os.readlink(process / 'exe').startswith(str(package) + '/') and os.readlink(process / 'exe').endswith('/java'): found.append(int(process.name))
        except OSError: pass
    return found


def stop(package):
    # Everything that runs from this folder is ended, so it has to be one of our packages and nothing above it.
    if not (package / ('atw-launch.exe' if WINDOWS else 'atw-launch.app' if MAC else 'atw-launch')).exists(): sys.exit(f'{package} is no package')
    if not WINDOWS: return mac.stop(package) if MAC else [os.kill(pid, 9) for pid in games(package)]
    subprocess.run(['powershell', '-NoProfile', '-c', f"Get-Process | Where-Object {{ $_.Path -like '{package}\\*' }} | Stop-Process -Force"], capture_output=True)


def of_version(package, version):
    """A newer version runs on a Java of its own somewhere in the package."""
    if MAC or not WINDOWS: return games(package)
    ask = f"Get-Process | Where-Object {{ $_.Path -like '{package}\\*' -and $_.Name -in 'java','javaw','ATW Client' }} | Sort-Object WS -Descending | ForEach-Object Id"
    return [int(line) for line in subprocess.run(['powershell', '-NoProfile', '-c', ask], capture_output=True, text=True).stdout.split()]


def split(variant):
    """What a variant changes before a start, and its steps while the game runs."""
    parts = [part.strip() for part in (variant or '').split(';') if part.strip()]
    before = {kind: [part[len(kind) + 1:] for part in parts if part.startswith(kind + ':')] for kind in ('jar', 'jvm', 'env')}
    return before, [part for part in parts if not part.startswith(('jar:', 'jvm:', 'env:'))]


def prepare(package, out, a, before):
    game = package / 'data/home/AppData/Roaming/.minecraft/lunarclient'
    (game / 'servers.dat').write_bytes(b'\x0a\x00\x00\x09\x00\x07servers\x0a\x00\x00\x00\x00\x00')
    # Every byte as it is: Windows writes the pack's name in its own letters.
    text = (game / 'options.txt').read_text('latin1')
    for key, value in dict(soundCategory_master='0.0', soundCategory_music='0.0', pauseOnLostFocus='false', fullscreen='false', maxFps='260', enableVsync='false', renderDistance=str(a.chunks), guiScale='3').items():
        text = mac.option(text, key, value)
    (game / 'options.txt').write_text(text, 'latin1')
    lunar = game / 'optionsLC.txt'
    if lunar.exists():
        saved = json.loads(lunar.read_text('latin1')); saved.update(fullscreen='false', pauseOnLostFocus='false'); lunar.write_text(json.dumps(saved, separators=(',', ':'), ensure_ascii=False), 'latin1')
    hosts = out / 'hosts.txt'; hosts.write_text(f'127.0.0.1 localhost\n127.0.0.1 {socket.gethostname()}\n')
    config = package / 'config/settings.json'; settings = json.loads(config.read_text('utf-8-sig'))
    kept = settings.setdefault('lobbyKept', settings.get('jvmArgs', ''))
    settings['jvmArgs'] = ' '.join([kept, f'-Djdk.net.hosts.file={hosts.as_posix()}', f'-Datw.measure={(out / "steps.txt").as_posix()}', *before['jvm']])
    settings['windowWidth'], settings['windowHeight'] = map(int, a.size.split('x'))
    config.write_text(json.dumps(settings, indent=1))
    # The package's own mods are kept once, so that a variant's jars never stay behind.
    mods, own = package / 'data/home/.weave/mods', package / 'lobby-own-mods'
    if not own.exists(): shutil.copytree(mods, own)
    for jar in mods.glob('*.jar'): jar.unlink()
    for jar in [*own.glob('*.jar'), *map(Path, a.mods), *map(Path, before['jar']), a.driver]: shutil.copy(jar, mods / jar.name)


def start(package, out, a, before):
    """Starts the game and returns what ends its surroundings."""
    values = {'ALSOFT_DRIVERS': 'null', 'ATW_LAUNCH_SHOW': '0', **dict(pair.split('=', 1) for pair in before['env'])}
    if MAC:
        os.environ.update(values)
        return mac.desktop(package, out, a.game)
    program = [str(package / ('atw-launch.exe' if WINDOWS else 'atw-launch')), '--offline', '--game-version', a.game]
    if DESKTOP and not a.visible:
        script = out / 'game.cmd'
        script.write_text('@echo off\n' + ''.join(f'set {key}={value}\n' for key, value in values.items()) + f'cd /d "{package}"\n{subprocess.list2cmdline(program)}\n')
        shared = os.environ.get('ATW_DESKTOP_SHARED')
        name = shared or json.loads(subprocess.check_output([sys.executable, DESKTOP, 'open', '--label', 'ATW lobby']))['name']
        subprocess.check_output([sys.executable, DESKTOP, 'launch', '--desktop', name, '--cwd', str(package), '--', str(script)])
        return (lambda: None) if shared else lambda: subprocess.run([sys.executable, DESKTOP, 'close', name], capture_output=True)
    subprocess.Popen(program, cwd=package, env={**os.environ, **values}, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return lambda: None


def recorder(package, out):
    """Java's own recorder, from outside. It ends by itself inside the round: the game may be gone right after it."""
    (out / 'lobby.jfr').unlink(missing_ok=True)
    order = ['JFR.start', 'name=lobby', f'settings={HERE / "lobby.jfc"}', 'duration=17s', f'filename={out / "lobby.jfr"}']
    done = subprocess.run([str(package / 'runtime/java/bin' / ('jcmd.exe' if WINDOWS else 'jcmd')), str(games(package)[0]), *order], capture_output=True, text=True)
    if done.returncode: print('  the recorder does not answer: ' + (done.stderr or done.stdout).strip()[:300])


def run(package, out, a, before, rounds, extra):
    """One start: the round the game joins in and one more that nobody counts, for Java to compile what it needs, then the rounds asked for. Gives the lines of each."""
    if a.game != '1.8.9':
        if a.late or a.chip or a.allocations: sys.exit('--late, --chip and --allocations are for 1.8.9')
        stop(package); hosts = out / 'hosts.txt'; hosts.write_text(f'127.0.0.1 localhost\n127.0.0.1 {socket.gethostname()}\n')
        return lobby_modern.run(package, out, a, before, rounds, extra, bool(DESKTOP and not a.visible), lambda: start(package, out, a, before), lambda: stop(package), lambda: of_version(package, a.game), [f'-Djdk.net.hosts.file={hosts.as_posix()}'])
    steps = [*FIRST, *extra, *(['show off'] if DESKTOP and not a.visible else [])]
    if MAC: steps = [f'library {out / "measure.dylib"}', 'front', *steps]
    for number, (name, more) in enumerate(rounds):
        steps += [*more, *(['round warm'] if number == 0 else []), f'round {name}']
    if a.late: extra = [*extra]; steps.insert(len(FIRST), f'late {a.late}')
    if a.ticks: steps += [f'round ticks{i + 1} ticks' for i in range(4)]
    if a.chip: steps += [step for size in SIZES for step in (f'size {size.replace("x", " ")}', 'wait 20', 'chip', f'round chip{size}')]; before = {**before, 'jvm': [*before['jvm'], '-Datw.measure.chip=true']}
    if a.profile: steps += ['round profile 12']
    if a.allocations: steps += ['round recorded']
    # Pictures stop the game's clock for a moment, so they come last.
    if a.picture: steps += [f'at {second} ; picture lobby-{part}' for part, second in zip(('stand', 'turn', 'walk', 'fight', 'list'), (2, 5, 9.3, 14, 18))]
    steps = [one.strip().replace('PORT', str(a.port)) for step in steps for one in step.split(' ; ')]
    file, found = out / 'steps.txt', out / 'steps.txt.out'
    file.write_text('\n'.join([*steps, 'errors', 'quit']) + '\n'); found.unlink(missing_ok=True)
    if a.late: before = {**before, 'jvm': [*before['jvm'], f'-Xlog:gc*,safepoint,class+load:file={(out / "java.log").as_posix()}:timenanos']}
    stop(package); prepare(package, out, a, before)
    began, lines, recording, end, watch, times, busy = time.time(), [], False, start(package, out, a, before), None, {}, {}
    clock = None
    try:
        while time.time() - began < 110 + 21 * (len(rounds) + 8):
            time.sleep(1)
            lines = found.read_text('utf8').splitlines() if found.exists() else []
            for line in lines:
                key = tuple(line.split(' ')[:2])
                if key[0] in ('ROUND', 'BENCH') and key not in times: times[key] = time.time(); busy[key] = lobby_rounds.programs()
            if watch is None and 'READY' in lines and games(package): watch = lobby_rounds.Watch(games(package)[0]); watch.start()
            if a.late and clock is None and ('ROUND', 'warm') in times: clock = subprocess.Popen([sys.executable, str(HERE / 'lobby_clock.py'), str(games(package)[0]), str(out / 'clock.txt')])
            if lines and lines[-1] == 'DONE': break
            if a.allocations and not recording and 'ROUND recorded' in lines: recorder(package, out); recording = True
            if time.time() - began > 40 and not (watch.alive() if watch else games(package)): print('  the game ended by itself; see logs/launcher in the package'); break
        else: print('  not finished in time')
    finally:
        if watch: watch.end(out / 'steps.txt.watch')
        time.sleep(1); stop(package); end()
    # A test mod that loads Minecraft's classes too early takes our own changes out of them, and the numbers would be of another game.
    log = package / 'logs/launcher/renderer.log'
    if log.exists() and 'Installed client chunk center deduplication' not in log.read_text('utf8', 'replace'): print('  Render Boost did not get into the game. Do not believe these numbers.')
    for line in lines:
        if line.startswith(('ERROR', 'EMPTY', 'SIZE', 'INFO', 'NOT SETTLED')): print('  ' + line[:260])
    results = {}
    for name in [name for name, _ in rounds] + [f'chip{size}' for size in SIZES] * a.chip + [f'ticks{i + 1}' for i in range(4) if a.ticks] + ['profile'] * a.profile + ['recorded'] * a.allocations:
        results[name] = {kind: line for line in lines for kind in ('BENCH', 'PARTS') if line.startswith(f'{kind} {name} ')}
        if ('ROUND', name) in busy and ('BENCH', name) in busy:
            took = {who: used - busy['ROUND', name][who] for who, used in busy['BENCH', name].items() if who not in ('System Idle Process', 'ATW Client.exe')}
            results[name]['who'] = ', '.join(f'{who} {used / 19:.1f}' for who, used in sorted(took.items(), key=lambda one: -one[1])[:4] if used > 3)
        if watch and ('ROUND', name) in times: results[name]['seen'] = watch.between(times['ROUND', name], times.get(('BENCH', name), time.time()))
    return results


def numbers(line): return {key: float(value) for key, value in re.findall(r'(\w+)=([\d.]+)(?=[%\s]|ms|KB|$)', line)}


def show(name, found):
    if 'BENCH' not in found: return print(f'{name:>8}  nothing')
    n = numbers(found['BENCH'])
    gc = re.search(r'gc=(\S+)', found['BENCH'])[1]
    print(f'{name:>8}  {n["fps"]:7.1f} FPS   1% low {n["low1"]:6.1f}   0.1% low {n["low01"]:6.1f}   longest {n["longest"]:6.2f} ms   {n["frames"]:.0f} frames   {n["made"]:.0f} KB a frame   collector {gc}   processor {n["cpu"]:.3f} ms')
    print('          ' + found['PARTS'].split(' ', 2)[2])
    if 'draws' in n: print(f'          {n["draws"]:.0f} draws a frame')
    seen = found.get('seen')
    if seen: print(f'          others used {seen["others"]:.1f} cores, at most {seen["peak"]:.1f}; the game {seen["game"]:.1f}; chip {seen["busy"]:.0f} % busy, never below {seen["clock"]} MHz; Java compiled {n["compiler"] / 1000:.1f} s' + ('   DISTURBED' if lobby_rounds.disturbed(seen) else '') + ('   WAITED FOR THE CHIP: is another program drawing?' if seen['game'] < .85 else '') + (f' by {found["who"]}' if found.get('who') else ''))
    if seen and seen.get('laptop'): core, power, heat = seen['laptop']; print(f'          fastest core at {core:.0f} MHz; the chip was braked by its power limit {power:.0f} % of the time, by heat {heat:.0f} %')


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument('package', type=Path); ask.add_argument('--a'); ask.add_argument('--b'); ask.add_argument('--rounds', type=int, help='8 when A and B take turns within one start, else 1'); ask.add_argument('--turns', default='ABBAABBA')
    ask.add_argument('--mods', nargs='*', default=[], help='jars for every variant'); ask.add_argument('--steps', default='', help='steps for every variant')
    ask.add_argument('--profile', action='store_true'); ask.add_argument('--allocations', action='store_true'); ask.add_argument('--chip', action='store_true', help='where the graphics chip spends a frame'); ask.add_argument('--ticks', action='store_true', help='four rounds more in which only ticks are looked at, every look with its time'); ask.add_argument('--late', type=int, metavar='MS', help='what frames longer than this were: us, Java or the computer'); ask.add_argument('--game', default='1.8.9', help='a newer version that is installed in the package'); ask.add_argument('--world', type=Path, help='a saved world for the newer versions'); ask.add_argument('--picture', action='store_true'); ask.add_argument('--still', metavar='"CLASS FIELD"', help='newer versions: five places where the world stands still, a picture with this switch on and one with it off'); ask.add_argument('--visible', action='store_true', help='on the screen, with frames shown')
    ask.add_argument('--size', default='1440x900' if MAC else '2560x1440'); ask.add_argument('--chunks', type=int, default=12); ask.add_argument('--port', type=int, default=lobby_server.PORT)
    ask.add_argument('--driver', type=Path, default=ROOT / 'weave-mods/atw-render-boost/build/libs/ATWMeasure-0.1.0.jar'); ask.add_argument('--out', type=Path)
    a = ask.parse_args()
    # Somebody may be using this screen, and frames shown on it are held to its rate.
    if WINDOWS and not a.visible and not (DESKTOP and Path(DESKTOP).is_file()): sys.exit('ATW_DESKTOP has to name the program that keeps the game on a hidden desktop. Only --visible opens it on the screen.')
    package = a.package.resolve(); out = (a.out or package.parent / (package.name + '-lobby')).resolve(); out.mkdir(parents=True, exist_ok=True)
    if [p for p in (package / 'config').iterdir() if 'account' in p.name.lower() or p.suffix == '.dat']: sys.exit('This package has an account. Take a copy without one.')
    if MAC: subprocess.run(['clang', '-O2', '-dynamiclib', '-framework', 'AppKit', '-framework', 'OpenGL', str(ROOT / 'scripts/mac/classic_measure.m'), '-o', str(out / 'measure.dylib')], check=True)
    log = (out / 'server.log').open('w')
    server = subprocess.Popen([sys.executable, str(HERE / 'lobby_server.py'), '--port', str(a.port), '--file', str(out / 'lobby.packets')], stdout=log, stderr=subprocess.STDOUT)
    extra = [step for step in a.steps.split(';') if step.strip()]
    began, results = time.time(), []
    for old in out.glob('steps.txt.*.frames'): old.unlink()
    try:
        if a.b is None:
            before, steps = split(a.a)
            results = list(run(package, out, a, before, [(f'R{i + 1}', steps if i == 0 else []) for i in range(a.rounds or 1)], extra).items())
        else:
            variants = {'A': split(a.a), 'B': split(a.b)}
            names = [(f'{letter}{a.turns[:i + 1].count(letter)}', letter) for i, letter in enumerate(a.turns)]
            same = variants['A'][0] == variants['B'][0]
            if same:
                sides = [f'side {letter.lower()} {step}' for letter in 'AB' for step in variants[letter][1]]
                results = list(run(package, out, a, variants['A'][0], [(f'M{i + 1}', ['mix ' + ('odd' if i % 2 else 'even')]) for i in range(a.rounds or 8)], [*extra, *sides]).items())
            else:
                for name, letter in names: results += run(package, out, a, variants[letter][0], [(name, variants[letter][1])], extra).items()
    finally: server.terminate(); server.wait(); log.close()
    print((out / 'server.log').read_text().splitlines()[0])
    for name, found in results: show(name, found)
    rates = [numbers(found['BENCH'])['fps'] for name, found in results if 'BENCH' in found]
    if rates and all(29 < rate < 30.5 for rate in rates): sys.exit('INVALID: 30 frames a second in every round is the limit of a game nobody plays, not its speed.')
    names = [name for name, found in results if name[0] in 'AB' and 'BENCH' in found]
    played = [name for name, found in results if name[0] == 'R' and 'BENCH' in found]
    if len(played) > 1: lobby_rounds.typical(out, played)
    if a.late: lobby_clock.report(out, None, a.late); lobby_clock.hundredth(out, [name for name, found in results if name[0] in 'RM' and 'BENCH' in found])
    if a.b is not None and same: lobby_rounds.compare_turns(out, [name for name, found in results if name[0] == 'M' and 'BENCH' in found])
    elif a.b is not None: lobby_rounds.compare(out, names, [name for name, found in results if lobby_rounds.disturbed(found.get('seen'))])
    print('\n' + lobby_rounds.word([(found.get('seen'), found.get('who')) for name, found in results if 'BENCH' in found and not name.startswith('chip')]))
    print(f'{time.time() - began:.0f} s, everything in {out}')
    # The shares hold, but looking costs a tenth of the frames, so the milliseconds are those of the round nobody looked at.
    if a.profile and (out / 'steps.txt.profile').exists(): lobby_profile.table(out / 'steps.txt.profile', None, 1000 / numbers(results[0][1]['BENCH'])['fps'])
    noted = [out / f'steps.txt.chip{size}.chip' for size in SIZES]
    if a.chip and all(file.exists() for file in noted): lobby_profile.chip(noted[0], noted[1]); lobby_profile.chip(noted[2])
    if a.allocations and (out / 'lobby.jfr').exists(): subprocess.run([str(package / 'runtime/java/bin' / JAVA), str(HERE / 'LobbyAllocations.java'), str(out / 'lobby.jfr')])


if __name__ == '__main__': main()
