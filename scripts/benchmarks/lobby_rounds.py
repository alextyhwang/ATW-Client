"""What decides between two variants of the lobby: who else used the computer in a round, and whether the difference is larger than chance.

    lobby_rounds.py FOLDER A1 B1 B2 A2 ...    once more for rounds that were played (their .frames files)

Whole rounds are not compared. The scene is cut into seconds, and each second of a round is compared with the same second of its partner, so the scene's own ups and
downs fall out. A pair's difference is the mean over its seconds without the two highest and lowest, so that one long pause does not decide; how sure it is comes from the pairs."""
import collections, ctypes, math, os, re, statistics, subprocess, sys, threading, time
from pathlib import Path

WINDOWS, MAC = os.name == 'nt', sys.platform == 'darwin'
SECONDS = range(1, 20)
# Student's t for 95 %, by pairs less one.
SURE = {1: 12.71, 2: 4.30, 3: 3.18, 4: 2.78, 5: 2.57, 6: 2.45, 7: 2.36, 8: 2.31, 9: 2.26, 10: 2.23, 11: 2.20}


class Watch(threading.Thread):
    """Notes three times a second how many cores the game and the others use, and what the graphics chip runs at."""
    def __init__(self, pid):
        super().__init__(daemon=True); self.pid, self.notes, self.over, self.chip = pid, [], False, (0, 0)
        try:
            self.asked = subprocess.Popen(['nvidia-smi', '--query-gpu=clocks.gr,utilization.gpu', '--format=csv,noheader,nounits', '-lms', '400'], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
            threading.Thread(target=self.listen, daemon=True).start()
        except OSError: self.asked = None
        if WINDOWS: self.game = ctypes.windll.kernel32.OpenProcess(0x1000, False, pid)

    def listen(self):
        for line in self.asked.stdout:
            try: self.chip = tuple(map(int, line.split(',')))
            except ValueError: pass

    def used(self):
        """Seconds of all cores together, and of the game."""
        if WINDOWS:
            idle, kernel, user, _, k, u = (ctypes.c_ulonglong() for _ in range(6)); at = ctypes.byref
            ctypes.windll.kernel32.GetSystemTimes(at(idle), at(kernel), at(user))
            ctypes.windll.kernel32.GetProcessTimes(ctypes.c_void_p(self.game), at(_), at(_), at(k), at(u))
            return (kernel.value + user.value - idle.value) / 1e7, (k.value + u.value) / 1e7
        tick = os.sysconf('SC_CLK_TCK')
        whole = list(map(int, Path('/proc/stat').read_text().split('\n', 1)[0].split()[1:9])); own = Path(f'/proc/{self.pid}/stat').read_text().rsplit(')', 1)[1].split()
        return (sum(whole) - whole[3] - whole[4]) / tick, (int(own[11]) + int(own[12])) / tick

    def run(self):
        if MAC: return
        last, at = self.used(), time.perf_counter()
        while not self.over:
            time.sleep(.33)
            try: now, then = self.used(), time.perf_counter()
            except (OSError, IndexError): return
            whole, own = ((b - a) / (then - at) for a, b in zip(last, now))
            self.notes.append((time.time(), max(0, whole - own), own, *self.chip)); last, at = now, then

    def between(self, begin, end):
        some = [note for note in self.notes if begin + .3 <= note[0] <= end]
        if not some: return None
        return {'others': statistics.mean(n[1] for n in some), 'peak': max(n[1] for n in some), 'game': statistics.mean(n[2] for n in some), 'clock': min(n[3] for n in some), 'busy': statistics.mean(n[4] for n in some)}

    def end(self):
        self.over = True
        if self.asked: self.asked.kill()


# More than this beside the game and a round is called disturbed: a core that belongs to somebody else for the whole round, or three for a moment.
MANY, MOMENT = 1.0, 3.0


def disturbed(seen): return bool(seen) and (seen['others'] > MANY or seen['peak'] > MOMENT)


def frames(file):
    out = []
    for line in Path(file).read_text().splitlines():
        place, took, tick = line.split(); out.append((int(place) / 1e6, int(took) / 1e6, tick == '1'))
    return out


def seconds(some, only=None):
    """Mean milliseconds of a frame in each second of the scene; only: with (True) or without (False) a tick."""
    sums = collections.defaultdict(lambda: [0, 0])
    for place, took, tick in some:
        if only is None or tick == only: one = sums[int(place)]; one[0] += took; one[1] += 1
    return {second: total / count for second, (total, count) in sums.items() if second in SECONDS}


def slow(some, share=100):
    """The slowest hundredth of each second's frames, at least two, as their mean. A second has a tick in 20 frames, so ticks show here."""
    each = collections.defaultdict(list)
    for place, took, _ in some: each[int(place)].append(took)
    return {second: statistics.mean(sorted(own)[-max(2, len(own) // share):]) for second, own in each.items() if second in SECONDS}


def pair(one, two):
    """How much faster TWO is, as a logarithm."""
    apart = sorted(math.log(one[s] / two[s]) for s in one if s in two)
    cut = 2 if len(apart) > 8 else 0
    return statistics.mean(apart[cut:len(apart) - cut])


def verdict(pairs):
    """The difference in percent and how far off it may be, 19 times of 20."""
    middle = statistics.mean(pairs)
    if len(pairs) < 2: return 100 * (math.exp(middle) - 1), None
    return 100 * (math.exp(middle) - 1), 100 * SURE.get(len(pairs) - 1, 2.0) * statistics.stdev(pairs) / math.sqrt(len(pairs))


def partners(names):
    """Neighbors of different letters, each round once: A1 B1 B2 A2 gives (A1, B1) and (A2, B2). In equal rounds every second one plays B."""
    out, left = [], list(names)
    while len(left) > 1:
        one, two = left[:2]; left = left[2:]
        if one[0] == two[0]: out.append((one, two) if len(out) % 2 == 0 else (two, one))
        else: out.append((one, two) if one[0] == 'A' else (two, one))
    return out


def compare(folder, names, marked=()):
    """Prints the differences. Rounds in MARKED were disturbed: their pairs are left out while four others are there."""
    both = partners(names); clean = [p for p in both if not set(p) & set(marked)]
    if len(clean) >= 4 or clean and len(clean) == len(both): both = clean
    elif marked: print('Too few undisturbed pairs, so all of them are used. Play it again on a quiet computer.')
    data = {name: frames(Path(folder) / f'steps.txt.{name}.frames') for p in both for name in p}
    print(f'\nB against A, {len(both)} pairs, each second of the scene against itself:')
    for words, measure in (('average', seconds), ('frames without a tick', lambda some: seconds(some, False)), ('frames with a tick', lambda some: seconds(some, True)), ('slowest hundredth', slow)):
        each = [pair(measure(data[a]), measure(data[b])) for a, b in both]; middle, off = verdict(each)
        if off is None: print(f'  {words:22} {middle:+6.1f} %   one pair says nothing about chance'); continue
        # Fewer than four pairs can agree by luck.
        sure = abs(middle) > off and len(each) >= 4
        print(f'  {words:22} {middle:+6.1f} %  +- {off:.1f}   {("B is faster" if middle > 0 else "B is slower") if sure else "not decided"}   (pairs: {" ".join(f"{100 * (math.exp(p) - 1):+.1f}" for p in each)})')


if __name__ == '__main__': compare(sys.argv[1], sys.argv[2:])
