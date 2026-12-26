#!/usr/bin/env python3
"""One start of a newer version: into a world, the standard pictures, and what is different from another start.

    look.py PACKAGE VERSION OUT --driver ATW-VERSION.jar --world FOLDER [--against FOLDER] [--env NAME=VALUE ...] [--steps "step; step"]

PACKAGE is a test package of its own without an account that has VERSION (atw-launch --install VERSION). The jar is built with modern/build.py --test. The game can reach no
other computer and has no sound. OUT gets the pictures, log.txt and said.txt, what the driver answered. --against names the OUT of a start before, of this version or of another: the
pictures are laid over each other, and sheet.jpg shows both and where they differ. Clouds, the shimmer of enchanted things and the edge of the map always do.

It ends with 1 when the game did not get into the world, a step failed, a mixin found nothing, or one of our parts switched itself off. On Windows ATW_DESKTOP has to name the program that
keeps the game on a hidden desktop (scripts/benchmarks/lobby.py)."""
import argparse, os, re, shutil, sys, time
from pathlib import Path
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts/benchmarks'))
import lobby, lobby_modern  # noqa: E402

CALM = ['server difficulty peaceful', 'server gamerule advance_time false', 'server gamerule advance_weather false', 'server time set noon', 'server weather clear', 'server gamemode creative @a']
# Every menu page, then the world: nobody, players with things in their hands, and stands with the same things. Lunar records what stands still, so both ways are looked at.
PAGES = ['screen', 'snap 01-menu']
WORLD = [*CALM, 'server tp @a 0.5 120 0.5', 'fly', 'look 0 10', 'settle 30', 'snap 02-world', 'crowd 36', 'hands', 'poses on', 'wait 100', 'snap 03-players', 'server tp @a 0.5 200 0.5', 'wait 20', 'hands stands',
         'wait 200', 'snap 04-stands', 'open options', 'wait 60', 'snap 05-options', 'tab 0', 'wait 60', 'snap 06-mods', 'tab 3', 'wait 80', 'snap 07-shaders', 'close', 'works']
BAD = re.compile(r'\[ATWTEST\] (?:ERROR|NOT SETTLED)|Mixin apply .* failed|InjectionError|InvalidInjection|is switched off|are off, the game|NoSuchMethodError|NoSuchFieldError|NoClassDefFoundError: (?:com/atw|net/minecraft)|^!')
# A test game has no internet and no account, and says so at length.
USUAL = re.compile(r'UnknownHost|WebSocket|LC Auth|LC Assets|Session ID|accessToken|authlib|Realms|WATCH')


def compare(mine, theirs, out):
    """Prints how much of each picture differs and makes one sheet of all."""
    from PIL import Image, ImageChops
    rows = []
    for picture in sorted(mine.glob('*.png')):
        other = theirs / picture.name
        if not other.exists(): print(f'  {picture.name}: not there before'); continue
        a, b = Image.open(picture).convert('RGB'), Image.open(other).convert('RGB')
        if a.size != b.size: print(f'  {picture.name}: {a.size} against {b.size}'); continue
        apart = ImageChops.difference(a, b); points = apart.convert('L').histogram()
        print(f'  {picture.name}: {100 * sum(points[9:]) / (a.size[0] * a.size[1]):5.2f} % of the points differ')
        rows.append([one.resize((640, 640 * a.size[1] // a.size[0])) for one in (a, b, apart.point(lambda value: min(255, value * 6)))])
    if not rows: return
    sheet = Image.new('RGB', (1920, sum(row[0].size[1] for row in rows))); top = 0
    for row in rows:
        for column, one in enumerate(row): sheet.paste(one, (640 * column, top))
        top += row[0].size[1]
    sheet.save(out / 'sheet.jpg', quality=88); print(f'  {out / "sheet.jpg"}: this start, the other one, six times the difference')


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument('package', type=Path); ask.add_argument('game'); ask.add_argument('out', type=Path); ask.add_argument('--driver', type=Path, required=True); ask.add_argument('--world', type=Path, required=True)
    ask.add_argument('--against', type=Path); ask.add_argument('--env', action='append', default=[]); ask.add_argument('--steps', default='', help='in place of the standard ones in the world'); ask.add_argument('--size', default='1280x720'); ask.add_argument('--limit', type=int, default=420)
    a = ask.parse_args(); a.chunks, a.mods, a.visible = 8, [], False
    if lobby.WINDOWS and not (lobby.DESKTOP and Path(lobby.DESKTOP).is_file()): sys.exit('ATW_DESKTOP has to name the program that keeps the game on a hidden desktop.')
    if lobby.MAC: sys.exit('Not on the Mac: a game there opens on the screen somebody works at.')
    package, out = a.package.resolve(), a.out.resolve(); out.mkdir(parents=True, exist_ok=True)
    if [p for p in (package / 'config').iterdir() if 'account' in p.name.lower() or p.suffix == '.dat']: sys.exit('This package has an account. Take a copy without one.')
    for old in [*out.glob('*.png'), *out.glob('*.txt'), *out.glob('*.jpg')]: old.unlink()
    before = {'jar': [], 'jvm': [], 'env': a.env}; began = time.time(); lobby.stop(package)
    lobby_modern.prepare(package, out, a, before)
    shots = package / 'data/games' / a.game / 'screenshots'
    for old in shots.glob('[0-9][0-9]-*.png'): old.unlink()
    world = [step.strip() for step in a.steps.split(';') if step.strip()] or WORLD
    steps = ['wait 60', *PAGES, 'enter', 'wait 20', f'size {a.size.replace("x", " ")}', *world, 'wait 30', 'mark all looked at', 'quit']
    (out / 'steps.txt').write_text('\n'.join(steps) + '\n', 'utf8'); (out / 'hosts.txt').write_text('127.0.0.1 localhost\n')
    config = package / 'config/settings.json'; kept = config.read_text('utf-8-sig')
    import json
    settings = json.loads(kept); settings['jvmArgs'] = ' '.join([settings.get('lobbyKept', settings.get('jvmArgs', '')), f'-Djdk.net.hosts.file={(out / "hosts.txt").as_posix()}', f'-Datw.selftest={(out / "steps.txt").as_posix()}'])
    config.write_text(json.dumps(settings, indent=1))
    log = package / 'logs/launcher/renderer.log'; log.unlink(missing_ok=True); text = ''; menu = there = None; end = lobby.start(package, out, a, before)
    try:
        while time.time() - began < a.limit:
            time.sleep(.5); text = log.read_text('utf8', 'replace') if log.exists() else ''
            if menu is None and '[ATWTEST] ready' in text: menu = time.time() - began
            if there is None and '[ATWTEST] entered' in text: there = time.time() - began
            if 'MARK all looked at' in text: break
            if menu and not lobby.of_version(package, a.game): print('  the game ended by itself'); break
    finally:
        time.sleep(2); lobby.stop(package); end(); config.write_text(kept)
        shutil.copy(package / f'lobby-own-{a.game}.jar', package / 'versions/mods' / f'ATW-{a.game}.jar')
    lines = [re.sub(r'^\[[\d:]+\] \[[^\]]*\]: (?:\[STDOUT\]: )?', '', line) for line in text.splitlines() if not USUAL.search(line)]
    (out / 'log.txt').write_text('\n'.join(lines) + '\n', 'utf8'); (out / 'said.txt').write_text('\n'.join(line for line in lines if '[ATWTEST]' in line or '[ATW]' in line) + '\n', 'utf8')
    for picture in shots.glob('[0-9][0-9]-*.png'): shutil.move(picture, out / picture.name)
    bad = sorted({line[:220] for line in lines if BAD.search(line)}); done = 'MARK all looked at' in text
    clock = lambda at: f'{at:.0f} s' if at else 'never'
    print(f'{a.game}: menu after {clock(menu)}, world after {clock(there)}, {len(list(out.glob("*.png")))} pictures, all in {time.time() - began:.0f} s' + ('' if done else '   NOT FINISHED'))
    for line in bad[:20]: print('  ! ' + line)
    if a.against: compare(out, a.against.resolve(), out)
    sys.exit(0 if done and not bad else 1)


if __name__ == '__main__': main()
