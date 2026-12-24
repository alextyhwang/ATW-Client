"""Runs a started test game through every way a connection can break off. README.md says how to start one.

    python scripts/tests/connect/cases.py --log GAME.log --steps STEPS.txt [--ends] [NAME...]

Without --ends: Cancel and Esc in every case, about 40 s. With --ends: the attempts that must end by themselves, about 4 minutes."""
import argparse, re, sys, time
from pathlib import Path

SESSION, NAME, JOINED = 'sessionserver', 'slowname', 'joined'
# name, address, what hangs
PLACES = [('silent', '127.0.0.1:25601', NAME), ('deaf', '127.0.0.1:25602', NAME), ('account check hangs', '127.0.0.1:25603', SESSION),
          ('silent after the key', '127.0.0.1:25603', JOINED), ('silent after the login', '127.0.0.1:25604', NAME),
          ('packets dropped', '10.255.255.1:25571', NAME), ('name hangs', 'slowname.test:25602', NAME), ('SRV hangs', 'made.slowsrv.test', NAME)]
# name, address, what hangs, seconds from and to, words on the Disconnected screen
ENDS = [('silent', '127.0.0.1:25601', NAME, 28, 33, 'Timed out'), ('account check hangs', '127.0.0.1:25603', SESSION, 28, 33, 'Timed out'),
        ('packets dropped', '10.255.255.1:25571', NAME, 15, 33, 'timed out'), ('name hangs', 'slowname.test:25602', NAME, 28, 33, 'Timed out'),
        ('closes', '127.0.0.1:25606', NAME, 0, 3, ''), ('slow but alive', '127.0.0.1:25605', NAME, 78, 84, '')]
AT_ONCE = 500  # milliseconds


class Game:
    def __init__(self, log, steps):
        self.log, self.steps = log, steps

    def text(self):
        return self.log.read_text('utf-8', 'replace')

    def send(self, *steps):
        part = self.steps.with_suffix('.part')
        part.write_text('\n'.join(steps) + '\n')
        for _ in range(100):
            try:
                part.replace(self.steps)
                return
            except PermissionError:  # the game is just reading it
                time.sleep(.02)

    def screens(self, start):
        """(milliseconds, screen) since a place in the log, without its number."""
        return [(int(t), s.split(' @')[0].strip()) for t, s in re.findall(r'\[ATWTEST\] WATCH (\d+) (?!STILL|MOVES)(.*)', self.text()[start:])]

    def wait(self, start, wanted, seconds):
        end = time.time() + seconds
        while time.time() < end:
            for moment, screen in self.screens(start):
                if wanted(screen):
                    return moment, screen
            time.sleep(.05)
        return None

    def connect(self, address, hangs):
        start = len(self.text())
        self.send('prop atw.test.hang ' + (SESSION if hangs == SESSION else NAME), 'prop atw.test.joined ' + str(hangs == JOINED).lower(), 'connect ' + address)
        shown = self.wait(start, lambda s: s.startswith('ConnectScreen'), 5)
        return start, shown and shown[0]


def cancelled(game, name, address, hangs, how):
    start, shown = game.connect(address, hangs)
    if not shown:
        return 'the connecting screen did not come'
    time.sleep(.3 if 'slowsrv' in address else 1.2)  # the SRV lookup gives up after a second
    before = len(game.text())
    if game.screens(start)[-1][1].split()[0] != 'ConnectScreen':
        return 'over before the press: ' + game.screens(start)[-1][1]
    game.send('cancel ' + how)
    # Between two screens the watch may catch a third for a moment.
    back = game.wait(before, lambda s: s.startswith('Before'), 4)
    pressed = re.search(r'NOW (\d+)', game.text()[before:])
    if not back or not pressed:
        return 'not back after 4 s: ' + game.screens(start)[-1][1]
    took = back[0] - int(pressed[1])
    return None if took <= AT_ONCE else f'only after {took} ms'


def ended(game, name, address, hangs, least, most, words):
    start, shown = game.connect(address, hangs)
    if not shown:
        return 'the connecting screen did not come'
    end = game.wait(start, lambda s: s.startswith('DisconnectedScreen'), most + 5)
    if not end:
        game.send('cancel esc')
        return f'nothing after {most + 5} s'
    time.sleep(.2)  # the words come a moment after the screen
    took, screen = (end[0] - shown) / 1000, game.screens(start)[-1][1]
    return None if least <= took <= most and words.lower() in screen.lower() else f'{screen} after {took:.1f} s'


def main():
    options = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    options.add_argument('--log', type=Path, required=True)
    options.add_argument('--steps', type=Path, required=True)
    options.add_argument('--ends', action='store_true')
    options.add_argument('names', nargs='*')
    chosen = options.parse_args()
    game, bad = Game(chosen.log, chosen.steps), 0
    runs = [(one[0], '', ended, one) for one in ENDS] if chosen.ends else [(one[0], how, cancelled, (*one, how)) for one in PLACES for how in ('mouse', 'esc')]
    first = len(game.text())
    for name, how, check, one in runs:
        if chosen.names and name not in chosen.names:
            continue
        wrong = check(game, *one)
        bad += bool(wrong)
        print(f'{"FAILED" if wrong else "ok":7}{name:24}{how:7}{wrong or ""}', flush=True)
    if not chosen.ends:
        # Whatever a cancelled attempt still had to say has had its time by now.
        count = len(game.screens(first))
        time.sleep(5)
        late = game.screens(first)[count:]
        bad += bool(late)
        print('FAILED something came back: ' + str(late) if late else 'ok     nothing came back')
    sys.exit(1 if bad else 0)


if __name__ == '__main__':
    main()
