"""The lobby in a newer version, for lobby.py --game VERSION. The package needs that version installed (atw-launch --install VERSION) and --driver has to be its mod
built with modern/build.py --test. The scene comes from lobby_scene.py, the game's side is modern/src/test, Lobby.java."""
import json, re, shutil, sys, time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parents[1] / 'scripts' / 'mac'))
import classic_measure as mac, lobby_rounds, lobby_scene  # noqa: E402

CALM = ['server difficulty peaceful', 'server gamerule advance_time false', 'server gamerule advance_weather false', 'server gamerule spawn_mobs false', 'server time set noon', 'server weather clear', 'server gamemode creative @a']


def prepare(package, out, a, before):
    game = package / 'data/games' / a.game
    if not game.exists(): sys.exit(f'{a.game} is not installed in this package: atw-launch --install {a.game}')
    if before['jar'] or a.mods: sys.exit('Jars of 1.8.9 do not fit here. Compare with switches, jvm: or env:.')
    (game / 'servers.dat').write_bytes(b'\x0a\x00\x00\x09\x00\x07servers\x0a\x00\x00\x00\x00\x00')
    options = game / 'options.txt'; text = options.read_text('latin1') if options.exists() else ''
    for key, value in dict(soundCategory_master='0.0', soundCategory_music='0.0', pauseOnLostFocus='false', fullscreen='false', maxFps='260', enableVsync='false', renderDistance=str(a.chunks), guiScale='3',
                           inactivityFpsLimit='"minimized"', tutorialStep='none', onboardAccessibility='false', skipMultiplayerWarning='true', joinedFirstServer='true').items(): text = mac.option(text, key, value)
    options.write_text(text, 'latin1')
    saves = game / 'saves'; shutil.rmtree(saves / 'lobby', ignore_errors=True)
    others = [world for world in saves.glob('*') if world.is_dir()]
    if a.world: shutil.copytree(a.world, saves / 'lobby')
    elif not others: sys.exit('This package has no world for the newer versions. Name one with --world FOLDER.')
    # The driver takes the first world of the list, the one played last.
    if a.world and (saves / 'lobby/level.dat').exists(): (saves / 'lobby/level.dat').touch()
    own, mod = package / f'lobby-own-{a.game}.jar', package / 'versions/mods' / f'ATW-{a.game}.jar'
    if not own.exists(): shutil.copy(mod, own)
    shutil.copy(a.driver, mod)
    lobby_scene.write(out / 'scene.txt')


def steps(out, a, rounds, extra, unseen=False):
    """All at once: the driver takes the file, plays it line by line, and ends the game."""
    folder = out.as_posix()
    play = ['wait 40', 'enter', 'wait 20', f'size {a.size.replace("x", " ")}', *CALM, 'server tp @a 0.5 200 -11', 'fly', 'wait 80', 'unlimit', f'lobby frames {folder}', f'lobby build {folder}/scene.txt', 'lobby enter', 'wait 40', 'settle 40', *(['lobby show off'] if unseen else []), *extra]
    for step in [more for _, some in rounds for more in some]:
        if not step.startswith(('mix ', 'side ', 'set ', 'outlines ')): sys.exit(f'"{step}" is not known in {a.game}: only set CLASS FIELD VALUE and outlines on|off')
    for number, (name, more) in enumerate(rounds):
        play += [f'lobby {step}' for step in more] + (['lobby round warm'] if number == 0 else []) + [f'lobby round {name}']
    play += ['lobby end']
    if a.ticks: play += [step for i in range(4) for step in (f'lobby round ticks{i + 1} ticks', 'lobby end')]
    # Java's recorder, for whoever wants to take a frame apart. Its round is slower and counts for nothing else.
    if a.profile: play += ['lobby record start', 'lobby round recorded', 'lobby end', f'lobby record {folder}/lobby.jfr']
    # Twice each: a picture shows the frame that was there when it was asked for.
    if a.picture: play += [f'lobby at {second}; snap lobby-{part}' for part, second in zip(('stand', 'turn', 'walk', 'fight', 'list'), (2, 5, 9.3, 14, 18))]
    # The world stands still, and only the switch changes between the two pictures. The game's clock for a frame stops with it.
    if a.still:
        for part, second in zip(('stand', 'turn', 'walk', 'fight', 'list'), (2, 5, 9.3, 14, 18)):
            play += [f'lobby at {second}; lobby hold on; pause only; wait 5', *(f'lobby set {a.still} {value}; wait 2; snap lobby-{part}-{name}; wait 3' for name, value in (('on', 'true'), ('off', 'false'), ('again', 'true'))), 'close; lobby hold off; wait 5']
    return [one.strip() for step in play for one in step.split('; ')] + ['wait 20', 'mark lobby done', 'quit']


def run(package, out, a, before, rounds, extra, unseen, start, stop, games, properties):
    """As lobby.run: one start, and the lines of each round."""
    prepare(package, out, a, before); file = out / 'steps.txt'
    file.write_text('\n'.join(steps(out, a, rounds, [f'lobby {step}' for step in extra], unseen)) + '\n', 'utf8')
    config = package / 'config/settings.json'; settings = json.loads(config.read_text('utf-8-sig')); kept = settings.setdefault('lobbyKept', settings.get('jvmArgs', ''))
    settings['jvmArgs'] = ' '.join([kept, *properties, f'-Datw.selftest={file.as_posix()}', *before['jvm']]); config.write_text(json.dumps(settings, indent=1))
    log = package / 'logs/launcher/renderer.log'; log.unlink(missing_ok=True)
    began, lines, watch, times, busy, end = time.time(), [], None, {}, {}, start()
    try:
        while time.time() - began < 200 + 21 * (len(rounds) + 10):
            time.sleep(1)
            text = log.read_text('utf8', 'replace') if log.exists() else ''
            lines = [line.split('[ATWTEST] ', 1)[1] for line in text.splitlines() if '[ATWTEST] ' in line]
            for line in lines:
                key = tuple(line.split(' ')[:2])
                if key[0] in ('ROUND', 'BENCH') and key not in times: times[key] = time.time(); busy[key] = lobby_rounds.programs()
            if watch is None and any(line.startswith('lobby entered') for line in lines) and games(): watch = lobby_rounds.Watch(games()[0]); watch.start()
            if 'MARK lobby done' in lines: break
            if watch and not watch.alive(): print('  the game ended by itself; see logs/launcher in the package'); break
            if any(line.startswith(('ERROR lobby', 'ERROR enter')) for line in lines): break
        else: print('  not finished in time')
    finally:
        if watch: watch.end(out / 'steps.txt.watch')
        time.sleep(3); stop(); end()
        shutil.copy(package / f'lobby-own-{a.game}.jar', package / 'versions/mods' / f'ATW-{a.game}.jar')
    for line in lines:
        if line.startswith(('ERROR', 'NOT SETTLED', 'lobby ', 'recorder: Stopped')): print('  ' + line[:260])
    if found := re.search(r'Using graphics backend [^\n]{0,80}', text): print('  ' + found[0])
    for picture in (package / 'data/games' / a.game / 'screenshots').glob('lobby-*.png'): shutil.move(picture, out / picture.name)
    results = {}
    for name in [name for name, _ in rounds] + [f'ticks{i + 1}' for i in range(4) if a.ticks]:
        results[name] = {kind: line for line in lines for kind in ('BENCH', 'PARTS') if line.startswith(f'{kind} {name} ')}
        if ('ROUND', name) in busy and ('BENCH', name) in busy:
            took = {who: used - busy['ROUND', name][who] for who, used in busy['BENCH', name].items() if who not in ('System Idle Process', 'ATW Client.exe')}
            results[name]['who'] = ', '.join(f'{who} {used / 19:.1f}' for who, used in sorted(took.items(), key=lambda one: -one[1])[:4] if used > 3)
        if watch and ('ROUND', name) in times: results[name]['seen'] = watch.between(times['ROUND', name], times.get(('BENCH', name), time.time()))
    return results
