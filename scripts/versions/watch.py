#!/usr/bin/env python3
"""Is there a new Minecraft version, and what of it is ready for us? Three small questions, to Mojang, Lunar and Modrinth; nothing is downloaded.

    watch.py [--state FILE] [--without VERSION]

It names every step once: a snapshot (setup.py and changed.py can already look at it), the release, Lunar offering it with a mod loader (pin.py works), and each of the mods without which it
makes no sense. --state remembers what was said, --without treats a version as unknown, to try it. It ends with 3 when there is something new, with 0 when there is not, and with 1 when
somebody did not answer. What to do then: docs/NEW_VERSION.md."""
import argparse, json, re, sys, urllib.parse
from pathlib import Path

import pin

MODRINTH = 'https://api.modrinth.com/v2/project/{}/version?'
# In the order in which a version is worth more with them.
MODS = {'fabric-api': 'Fabric API', 'sodium': 'Sodium', 'lithium': 'Lithium', 'immediatelyfast': 'ImmediatelyFast', 'entityculling': 'Entity Culling', 'iris': 'Iris'}


def parts(version):
    return [int(number) for number in version.split('.')] if re.fullmatch(r'\d+(\.\d+)+', version) else None


def newer(versions, known):
    """Mojang's versions since the newest one we have, oldest first: (name, whether it is a release)."""
    rows, top = [], max(known, key=parts)
    for one in versions:
        if one['id'] == top: break
        if one['id'] not in known and one['type'] in ('release', 'snapshot'): rows.append((one['id'], one['type'] == 'release'))
    return rows[::-1]


def news(versions, offered, known, mods):
    """Everything there is to say now, as key and words. offered: Lunar's versions with a mod loader. mods(version): names of those that are out."""
    rows = newer(versions, known); releases = [name for name, release in rows if release]; said = []
    snapshots = [name for name, release in rows if not release]
    # Only the newest one: there is one every week.
    if snapshots and rows[-1][0] == snapshots[-1]: said.append((f'snapshot {snapshots[-1]}', f'Mojang has a snapshot: {snapshots[-1]}. See what changes: setup.py and changed.py.'))
    for name in releases:
        said.append((f'release {name}', f'Mojang has released {name}. Steps 1 to 3 of docs/NEW_VERSION.md can begin.'))
        if name in offered: said.append((f'lunar {name}', f'Lunar offers {name} with a mod loader. Pin it: pin.py {name}.'))
        said += [(f'{mod} {name}', f'{mod} is out for {name}.') for mod in mods(name)]
    # A version Lunar has, though we never took it.
    return said + [(f'lunar {name}', f'Lunar offers {name}, which ATW does not have.') for name in offered if name not in known and name not in releases and parts(name) and parts(name) > max(map(parts, known))]


def out(version):
    found = []
    for project, name in MODS.items():
        asked = urllib.parse.urlencode({'loaders': '["fabric"]', 'game_versions': json.dumps([version]), 'include_changelog': 'false'})
        if json.loads(pin.fetch(MODRINTH.format(project) + asked)): found.append(name)
    return found


def main():
    ask = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ask.add_argument('--state', type=Path); ask.add_argument('--without', action='append', default=[]); a = ask.parse_args()
    known = [version for version in json.loads(pin.PINS.read_text('utf-8')) if version not in a.without]
    told = set(json.loads(a.state.read_text('utf-8'))) if a.state and a.state.exists() else set()
    try:
        versions = json.loads(pin.fetch(pin.MANIFEST))['versions']
        listed = json.loads(pin.fetch(pin.API + '/metadata/versions/lunar?' + urllib.parse.urlencode({**pin.BASE, 'branch': 'master'})))
        offered = [one['id'] for group in listed['versions'] for one in group['subversions'] if 'fabric' in [module['id'] for module in one['modules']]]
        rows = [(key, words) for key, words in news(versions, offered, known, out) if key not in told]
    except (OSError, ValueError, KeyError) as error: sys.exit(f'Somebody did not answer as usual: {error!r}')
    for _, words in rows: print(words)
    if a.state and rows: a.state.write_text(json.dumps(sorted(told | {key for key, _ in rows}), indent=1) + '\n', 'utf-8')
    if not rows: print(f'Nothing new after {max(known, key=parts)}.')
    sys.exit(3 if rows else 0)


if __name__ == '__main__': main()
