"""Long frames: is it us, the game, Java or the computer? Windows only.

    lobby_clock.py PID FILE      a clock outside the game, until the game ends: every millisecond the time and how far the game's thread has really run
    lobby_clock.py FOLDER        what the long frames of the rounds in FOLDER were

Java's System.nanoTime and Python's perf_counter are the same counter of Windows, so both sides can be laid on each other. Java's log of its own stops
(-Xlog with timenanos) is on that counter too."""
import bisect, collections, ctypes, re, sys, time
from ctypes import wintypes
from pathlib import Path


def threads(pid):
    class Entry(ctypes.Structure): _fields_ = [('size', wintypes.DWORD), ('usage', wintypes.DWORD), ('id', wintypes.DWORD), ('owner', wintypes.DWORD), ('base', wintypes.LONG), ('delta', wintypes.LONG), ('flags', wintypes.DWORD)]
    k = ctypes.WinDLL('kernel32'); k.CreateToolhelp32Snapshot.restype = k.OpenThread.restype = wintypes.HANDLE
    all_ = wintypes.HANDLE(k.CreateToolhelp32Snapshot(4, 0)); one = Entry(size=ctypes.sizeof(Entry)); out = []
    more = k.Thread32First(all_, ctypes.byref(one))
    while more:
        if one.owner == pid: out.append(one.id)
        more = k.Thread32Next(all_, ctypes.byref(one))
    k.CloseHandle(all_)
    return k, out


def watch(pid, file):
    k, ids = threads(pid); count = ctypes.c_ulonglong()
    def cycles(handle): return count.value if k.QueryThreadCycleTime(handle, ctypes.byref(count)) else None
    open_ = {i: wintypes.HANDLE(k.OpenThread(0x0800, False, i)) for i in ids}
    before = {i: cycles(h) for i, h in open_.items()}; time.sleep(1); after = {i: cycles(h) for i, h in open_.items()}
    # The one that draws is by far the busiest.
    game = open_[max((i for i in open_ if before[i] is not None and after[i] is not None), key=lambda i: after[i] - before[i])]
    with open(file, 'w') as out:
        lines = []
        while True:
            now, ran = time.perf_counter_ns(), cycles(game)
            if ran is None or lines and ran == last_ran and now - moved > 5e9: break
            if not lines or ran != last_ran: moved = now
            last_ran = ran; lines.append(f'{now} {ran}\n')
            if len(lines) >= 1000: out.writelines(lines[:-1]); lines = lines[-1:]; out.flush()
            time.sleep(.001)


def report(folder, names=None, limit=12):
    folder = Path(folder); raw = (folder / 'clock.txt').read_text().splitlines(); notes = [tuple(map(int, line.split())) for line in raw if line.count(' ') == 1]
    at = [note[0] for note in notes]; fastest = sorted((b[1] - a[1]) / (b[0] - a[0]) for a, b in zip(notes, notes[20:]) if b[0] > a[0]); rate = fastest[int(len(fastest) * .98)]
    stops, loaded = [], []
    for line in (folder / 'java.log').read_text('utf8', 'replace').splitlines() if (folder / 'java.log').exists() else ():
        if found := re.match(r'\[(\d+)ns\].*Safepoint "(\w+)".*Total: *(\d+) ns', line): end = int(found[1]); stops.append((end - int(found[3]), end, found[2]))
        elif found := re.match(r'\[(\d+)ns\] (\S+) source: ', line): loaded.append((int(found[1]), found[2]))
    seen = []
    for line in (folder / 'steps.txt.slow').read_text('utf8').splitlines() if (folder / 'steps.txt.slow').exists() else ():
        when, _, stack = line.partition(' '); seen.append((int(when), stack))
    import lobby_profile
    kinds, rows, total, spent = collections.Counter(), [], 0, collections.Counter()
    for file in sorted(folder.glob('steps.txt.*.frames')):
        if names and file.name.split('.')[2] not in names: continue
        lines = file.read_text().splitlines(); began = int(lines[0][2:]); total += len(lines) - 1
        for line in lines[1:]:
            place, took, tick, *_ = line.split(); took = int(took)
            if took < limit * 1e6: continue
            end = began + int(place) * 1000; begin = end - took
            a, b = bisect.bisect_left(at, begin), min(bisect.bisect_right(at, end), len(at) - 1)
            if b - a < 2: continue
            ran = (notes[b][1] - notes[a][1]) / rate / (at[b] - at[a])
            hole = max(q - p for p, q in zip(at[a:b], at[a + 1:b + 1])) / 1e6
            java = sum(max(0, min(end, e) - max(begin, s)) for s, e, _ in stops) / 1e6
            inside = [stack for when, stack in seen if begin < when <= end + 2e6]
            where = collections.Counter(next(name for name, rule in lobby_profile.RULES if re.search(rule, stack)) for stack in inside).most_common(1)
            top = collections.Counter(stack.rsplit(';', 1)[-1] for stack in inside).most_common(1)
            classes = [name for when, name in loaded if begin <= when <= end]
            lost = took / 1e6 * (1 - min(1, ran))
            kind = 'the thread worked' if ran > .75 else 'Java stood still (collector and the like)' if java > lost * .5 and java > 1 else 'the whole computer stood' if hole > lost * .5 else 'the thread waited or was pushed aside'
            kinds[kind] += 1; spent[kind] += took / 1e6
            rows.append((took / 1e6, file.name.split('.')[2], int(place) / 1e6, kind, ran, java, hole, tick, where[0][0] if where else '-', lobby_profile.short(top[0][0]) if top else '-', classes))
    print(f'\nFrames over {limit} ms: {len(rows)} of {total}' + ''.join(f'\n  {count:4} {spent[kind]:7.0f} ms  {kind}' for kind, count in kinds.most_common()))
    print('  the longest:  ms, round, second, what, share the thread ran, ms Java stood, longest hole of the clock outside, where')
    for took, name, place, kind, ran, java, hole, tick, where, top, classes in sorted(rows, reverse=True)[:14]: print(f'  {took:6.1f} {name:>4} {place:5.1f}  {kind:42} {ran * 100:3.0f} %  {java:5.1f}  {hole:5.1f}  {"tick, " if tick == "1" else ""}{where}: {top}' + (f'; loaded {len(classes)} classes: {", ".join(name.rsplit(".", 1)[-1][-40:] for name in classes[-3:])}' if classes else ''))
    parts = collections.Counter((row[3], row[8]) for row in rows); print('  most often: ' + '; '.join(f'{count} x {kind}, {where}' for (kind, where), count in parts.most_common(6)))


if __name__ == '__main__': watch(int(sys.argv[1]), sys.argv[2]) if len(sys.argv) > 2 else report(sys.argv[1])
