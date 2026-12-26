"""What decides between two variants of the lobby: who else used the computer in a round, and whether the difference is larger than chance.

    lobby_rounds.py FOLDER A1 B1 B2 A2 ...    once more for rounds that were played (their .frames files)

Whole rounds are not compared. The scene is cut into seconds, and each second of a round is compared with the same second of its partner, so the scene's own ups and
downs fall out. A pair's difference is the mean over its seconds without the two highest and lowest, so that one long pause does not decide; how sure it is comes from the pairs."""
import bisect, collections, ctypes, math, os, re, statistics, subprocess, sys, threading, time
from pathlib import Path

try: import psutil
except ImportError: psutil = None      # only for the names of the others

WINDOWS, MAC = os.name == 'nt', sys.platform == 'darwin'
SECONDS = range(1, 20)
# Student's t for 95 %, by pairs less one.
SURE = {1: 12.71, 2: 4.30, 3: 3.18, 4: 2.78, 5: 2.57, 6: 2.45, 7: 2.36, 8: 2.31, 9: 2.26, 10: 2.23, 11: 2.20}


class Intel:
    """For Intel's chips on Linux what nvidia-smi says elsewhere: the chip's clock and how long it worked for the game. And what a laptop is about: the clock of the fastest core and which brake is on."""
    HEAT = ('prochot', 'thermal', 'ratl', 'vr_thermalert')

    def __init__(self, pid):
        self.gt = next(iter(sorted(Path('/sys/class/drm').glob('card*/gt/gt0'))), None)
        if not self.gt or not (self.gt / 'rps_act_freq_mhz').exists(): raise OSError('no Intel chip')
        self.pid, self.files, self.count, self.mhz, self.last = pid, [], 0, 0, None

    def worked(self):
        """Nanoseconds so far. The game has its connection to the chip open several times: each is counted once."""
        if self.count % 20 == 0: self.files = [file for file in Path(f'/proc/{self.pid}/fdinfo').iterdir() if 'drm-engine-render' in file.read_text()]
        self.count += 1; seen = {}
        for file in self.files:
            try: text = file.read_text()
            except OSError: continue
            who, ran = re.search(r'drm-client-id:\s*(\d+)', text), re.search(r'drm-engine-render:\s*(\d+)', text)
            if who and ran: seen[who[1]] = int(ran[1])
        return sum(seen.values())

    def look(self):
        now, at = self.worked(), time.perf_counter_ns()
        busy = 100 * max(0, now - self.last[0]) / (at - self.last[1]) if self.last else 0
        self.last = now, at
        # 0 while it sleeps between two frames.
        self.mhz = int((self.gt / 'rps_act_freq_mhz').read_text()) or self.mhz
        on = [file.name.removeprefix('throttle_reason_') for file in self.gt.glob('throttle_reason_*') if file.name != 'throttle_reason_status' and file.read_text().strip() == '1']
        core = max((int(file.read_text()) for file in Path('/sys/devices/system/cpu').glob('cpu[0-9]*/cpufreq/scaling_cur_freq')), default=0) // 1000
        return self.mhz, busy, (core, any(one.startswith('pl') for one in on), any(one in self.HEAT for one in on))


class Watch(threading.Thread):
    """Notes three times a second how many cores the game and the others use, and what the graphics chip runs at."""
    def __init__(self, pid):
        super().__init__(daemon=True); self.clock = []; self.pid, self.notes, self.over, self.chip = pid, [], False, (0, 0)
        try:
            self.asked = subprocess.Popen(['nvidia-smi', '--query-gpu=clocks.gr,utilization.gpu', '--format=csv,noheader,nounits', '-lms', '400'], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
            threading.Thread(target=self.listen, daemon=True).start()
        except OSError: self.asked = None
        self.intel = None
        if sys.platform.startswith('linux') and not self.asked:
            try: self.intel = Intel(pid)
            except OSError: pass
        if WINDOWS:
            # Before other programs, for both variants alike. It changes nothing on a quiet computer.
            import winreg
            with winreg.OpenKey(winreg.HKEY_LOCAL_MACHINE, r'HARDWARE\DESCRIPTION\System\CentralProcessor\0') as chip: self.speed = winreg.QueryValueEx(chip, '~MHz')[0] * 1e6
            self.game = ctypes.windll.kernel32.OpenProcess(0x1000 | 0x200, False, pid); ctypes.windll.kernel32.SetPriorityClass(ctypes.c_void_p(self.game), 0x80)

    def listen(self):
        for line in self.asked.stdout:
            try: self.chip = tuple(map(int, line.split(',')))
            except ValueError: pass

    def alive(self):
        """Asked often, so it must cost nothing."""
        if WINDOWS: code = ctypes.c_ulong(); return bool(ctypes.windll.kernel32.GetExitCodeProcess(ctypes.c_void_p(self.game), ctypes.byref(code))) and code.value == 259
        try: os.kill(self.pid, 0); return True
        except OSError: return False

    def used(self):
        """Seconds of all cores that others used, and those of the game."""
        if WINDOWS:
            idle, kernel, user, _, k, u, ran = (ctypes.c_ulonglong() for _ in range(7)); at = ctypes.byref; game = ctypes.c_void_p(self.game)
            ctypes.windll.kernel32.GetSystemTimes(at(idle), at(kernel), at(user)); ctypes.windll.kernel32.GetProcessTimes(game, at(_), at(_), at(k), at(u)); ctypes.windll.kernel32.QueryProcessCycleTime(game, at(ran))
            # The others are the whole less the game, both in Windows' times: those count in steps of a clock tick, and what they miss of the game they miss in both.
            # Whether the game had to wait is told by its cycles, which miss nothing.
            return (kernel.value + user.value - idle.value - k.value - u.value) / 1e7, ran.value / self.speed
        tick = os.sysconf('SC_CLK_TCK')
        whole = list(map(int, Path('/proc/stat').read_text().split('\n', 1)[0].split()[1:9])); own = Path(f'/proc/{self.pid}/stat').read_text().rsplit(')', 1)[1].split()
        ran = int(own[11]) + int(own[12]); return (sum(whole) - whole[3] - whole[4] - ran) / tick, ran / tick

    def run(self):
        if MAC: return
        last, at = self.used(), time.perf_counter()
        while not self.over:
            time.sleep(.33)
            try: now, then = self.used(), time.perf_counter()
            except (OSError, IndexError): return
            laptop = None
            if self.intel:
                try: *self.chip, laptop = self.intel.look()
                except (OSError, ValueError): pass
            others, own = ((b - a) / (then - at) for a, b in zip(last, now))
            self.notes.append((time.time(), max(0, others), own, *self.chip, laptop)); self.clock.append((time.perf_counter_ns(), own)); last, at = now, then

    def between(self, begin, end):
        some = [note for note in self.notes if begin + .3 <= note[0] <= end]
        if not some: return None
        return {'others': statistics.mean(n[1] for n in some), 'peak': max(n[1] for n in some), 'game': statistics.mean(n[2] for n in some), 'clock': min(n[3] for n in some), 'busy': statistics.mean(n[4] for n in some),
                'moments': [(n[1] > 2, n[2] < .85) for n in some],
                'laptop': [statistics.median(n[5][0] for n in some if n[5]), *(100 * statistics.mean(n[5][k] for n in some if n[5]) for k in (1, 2))] if any(n[5] for n in some) else None}

    def end(self, file=None):
        if file: file.write_text(''.join(f'{at} {own:.2f}\n' for at, own in self.clock))
        self.over = True
        if self.asked: self.asked.kill()


def programs():
    """Processor seconds of every program so far, by name."""
    out = collections.Counter()
    for one in psutil.process_iter(['name', 'cpu_times']) if psutil else ():
        if one.info['cpu_times']: out[one.info['name']] += one.info['cpu_times'].user + one.info['cpu_times'].system
    return out


def free(file):
    """Whether at a moment of the game's clock the game's thread ran without waiting: then nobody else had the graphics chip. A note covers the third of a second before it."""
    notes = [(int(at), float(own)) for at, own in (line.split() for line in Path(file).read_text().splitlines())] if Path(file).exists() else []
    times = [at for at, _ in notes]
    # Stamps make the game itself wait now and then, so for the chip only a clear standstill counts.
    def answer(moment, least=.85):
        i = bisect.bisect_left(times, moment)
        return not notes or i < len(notes) and all(notes[k][1] > least for k in range(max(0, i - 1), min(len(notes), i + 2)))
    return answer


# More than this beside the game and a round is called disturbed: a core that belongs to somebody else for the whole round, or three for a moment.
MANY, MOMENT = 1.0, 3.0


# From here on others take something from the game on average.
SOME = .5


def word(found):
    """One word for all rounds: may a number stand alone, or does only the comparison count? It cannot be kinder than its worst round."""
    watched = [(seen, who) for seen, who in found if seen]
    if not watched: return 'not watched: nobody knows whether the computer was quiet'
    moments = [one for seen, _ in watched for one in seen['moments']]; share, waited = (100 * sum(some) / len(moments) for some in zip(*((a or b, b) for a, b in moments)))
    bad = sum(disturbed(seen) for seen, _ in watched); others = statistics.mean(seen['others'] for seen, _ in watched)
    if not bad and others < SOME and share < 5: return 'QUIET: these numbers can stand alone'
    names = collections.Counter()
    for _, who in watched:
        for one in (who or '').split(', '):
            name, _, cores = one.rpartition(' ')
            if name: names[name.removesuffix('.exe')] += float(cores)
    return (f'DISTURBED in {bad} of {len(watched)} rounds, others took {others:.1f} cores on average' + (f', most of it {names.most_common(1)[0][0]}' if names else '') +
            (f'; the graphics chip was taken {waited:.0f} % of the time' if waited >= 5 else '') + ': only a comparison in turns counts, a number alone is too low')


def disturbed(seen): return bool(seen) and (seen['others'] > MANY or seen['peak'] > MOMENT)


def frames(file):
    out = []
    for line in Path(file).read_text().splitlines():
        if line.startswith('#'): continue
        place, took, tick, *side = line.split(); out.append((int(place) / 1e6, int(took) / 1e6, tick == '1', side == ['1']))
    return out


def seconds(some, only=None):
    """Mean milliseconds of a frame in each second of the scene; only: with (True) or without (False) a tick."""
    sums = collections.defaultdict(lambda: [0, 0])
    for place, took, tick, _ in some:
        if only is None or tick == only: one = sums[int(place)]; one[0] += took; one[1] += 1
    return {second: total / count for second, (total, count) in sums.items() if second in SECONDS}


def slow(some, share=100):
    """The slowest hundredth of each second's frames, at least two, as their mean. A second has a tick in 20 frames, so ticks show here."""
    each = collections.defaultdict(list)
    for place, took, *_ in some: each[int(place)].append(took)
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


def typical(folder, names):
    """Of several equal rounds: in each second of the scene the middle one, so that a second somebody else disturbed does not count."""
    data = [frames(Path(folder) / f'steps.txt.{name}.frames') for name in names]
    def middle(measure):
        each = [measure(some) for some in data]; return statistics.mean(statistics.median(one[s] for one in each) for s in SECONDS)
    plain, without, ticks = (middle(lambda some, only=only: seconds(some, only)) for only in (None, False, True))
    whole = sorted(statistics.mean(sorted(t for _, t, *_ in some)[-max(1, len(some) // 100):]) for some in data)
    print(f'\nTypical of {len(data)} rounds: {1000 / plain:.0f} FPS if every second counts the same, {plain:.2f} ms a frame, {without:.2f} without a tick, {ticks:.2f} with one; 1% low {1000 / statistics.median(whole):.0f}')


# ---- Two variants in turns within a round ----

HALF, FRESH = .5, .1       # seconds of a turn, and how much of its beginning does not count: the switch comes with a tick, and caches fill


def turns(some, measure):
    """The measure of each half second: {place: (value, which variant)}."""
    each = collections.defaultdict(list)
    for place, took, tick, side in some:
        if 1 <= place < 19.5 and place % HALF >= FRESH: each[int(place / HALF)].append((took, tick, side))
    out = {}
    for place, own in each.items():
        side = own[-1][2]; value = measure([(took, tick) for took, tick, s in own if s == side])
        if value: out[place] = value, side
    return out


def crossed(one, two):
    """From two rounds with the variants the other way round: four turns, both places and both rounds once with A and once with B, so place and round fall out."""
    out = []
    for place in range(2, 38, 2):
        four = [r.get(p) for r in (one, two) for p in (place, place + 1)]
        if None in four or four[0][1] == four[1][1] or four[0][1] != four[3][1] or four[1][1] != four[2][1]: continue
        out.append(sum(math.log(value) * (-1 if side else 1) for value, side in four) / 2)
    return out


def trimmed(some, share=.2):
    """Mean without the highest and lowest fifth, and how far off it may be, 19 times of 20 (Yuen)."""
    own = sorted(some); n = len(own); cut = int(n * share); kept = own[cut:n - cut]
    held = [min(max(v, kept[0]), kept[-1]) for v in own]
    return statistics.mean(kept), 2.0 * statistics.stdev(held) / ((1 - 2 * share) * math.sqrt(n))


def mean(own): return statistics.mean(t for t, _ in own) if own else None


MEASURES = (('average', mean), ('frames without a tick', lambda own: mean([o for o in own if not o[1]])), ('frames with a tick', lambda own: mean([o for o in own if o[1]])),
            ('slowest twentieth', lambda own: statistics.mean(sorted(t for t, _ in own)[-max(1, len(own) // 20):])))


def calm(data):
    """The rounds without the seconds in which the whole computer was slow: under half the FPS of the middle second. A second holds both variants, so both lose the same.
    Also what to say about it, or None. A Mac on a weak charger jumps to a fifth of its speed for up to a minute."""
    each = []
    for some in data:
        sums = collections.defaultdict(lambda: [0, 0])
        for place, took, *_ in some: one = sums[int(place)]; one[0] += took; one[1] += 1
        each.append({second: 1000 * count / total for second, (total, count) in sums.items() if 1 <= second < 20 and total})
    speeds = sorted(fps for one in each for fps in one.values())
    if not speeds: return data, None
    middle = statistics.median(speeds); slow_ones = [{second for second, fps in one.items() if fps < middle / 2} for one in each]; left = sum(map(len, slow_ones))
    said = f'{left} of {len(speeds)} seconds ran under half the speed of the middle one ({middle:.0f} FPS) and are left out' if left else None
    if left * 3 > len(speeds): said += '. That is more than a third: THIS RUN DOES NOT COUNT'
    # The middle second can be a slow one itself. Some seconds of the scene show little and are always fast, so each is held against the same second of the best round.
    elif sum(fps < max(other.get(second, 0) for other in each) / 2 for one in each for second, fps in one.items()) * 3 > len(speeds):
        said = (said + '. ' if said else '') + 'More than a third of the seconds took twice as long as in the best round: THIS RUN DOES NOT COUNT'
    return [[frame for frame in some if int(frame[0]) not in gone] for some, gone in zip(data, slow_ones)], said


def compare_turns(folder, names):
    data, said = calm([frames(Path(folder) / f'steps.txt.{name}.frames') for name in names])
    print(f'\nB against A, in turns of half a second over {len(data)} rounds:')
    if said: print(f'  {said}')
    for side, letter in ((False, 'A'), (True, 'B')):
        own = sorted(took for some in data for place, took, _, s in some if s == side and 1 <= place < 19.5 and place % HALF >= FRESH)
        if own: print(f'  {letter}: {1000 / statistics.mean(own):.0f} FPS, 1% low {1000 / statistics.mean(own[-max(1, len(own) // 100):]):.0f}')
    for words, measure in MEASURES:
        each = [turns(some, measure) for some in data]; units = [u for i in range(0, len(each) - 1, 2) for u in crossed(each[i], each[i + 1])]
        if len(units) < 10: print(f'  {words:22} too little to compare'); continue
        # The units are logarithms, so that faster and slower weigh the same. In percent that only looks alike while they are small.
        log, reach = trimmed(units); sure = abs(log) > reach; middle = 100 * (math.exp(log) - 1); off = 100 * math.exp(log) * (math.exp(reach) - 1)
        print(f'  {words:22} {middle:+6.1f} %  +- {off:.1f}   ' + (('B is faster' if middle > 0 else 'B is slower') if sure else f'not decided: a difference below {off:.1f} % would not show'))


if __name__ == '__main__': compare(sys.argv[1], sys.argv[2:])
