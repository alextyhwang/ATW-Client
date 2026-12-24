"""Says whether one setup is really faster than another, or only luckier.

python scripts/benchmarks/rounds.py OUT.json --runs 3 "A=COMMAND" "B=COMMAND" [...]

Runs the setups in turns (A B A B A B), so that a computer that warms up or slows down treats all alike. Each command does one
run and prints lines like "BENCH scene fps=812.4 low1=233.0" (modern/src/test's Bench does). Before every run it waits until
nothing else uses the computer, and it never starts beside another game. The answer compares medians with how far the runs of the same setup lie apart: a difference inside that is none.
rounds.py --read OUT.json shows the answer again.
"""
import argparse
import json
import re
import statistics
import subprocess
import sys
import time
from pathlib import Path

LINE = re.compile(r"BENCH (\S+) (.*)")
NUMBER = re.compile(r"(\w+)=([\d.]+)")
GAMES = ("java.exe", "javaw.exe", "atw client.exe", "atwbench.exe")


def read_bench(text):
    """{scene: {fps: 1.0, low1: 1.0}} from what a run printed."""
    return {m[1]: {k: float(v) for k, v in NUMBER.findall(m[2])} for m in LINE.finditer(text)}


def spread(values):
    """How far apart runs of one setup lie, as a share of their median."""
    middle = statistics.median(values)
    return (max(values) - min(values)) / middle if middle else 0.0


def verdict(first, second):
    """("faster" | "slower" | "no difference", change, noise). Never says more than the runs can carry."""
    a, b = statistics.median(first), statistics.median(second)
    change = b / a - 1 if a else 0.0
    noise = max(spread(first), spread(second), 0.02)
    apart = min(second) > max(first) or max(second) < min(first)
    if len(first) < 2 or len(second) < 2 or not apart or abs(change) <= noise:
        return "no difference", change, noise
    return ("faster" if change > 0 else "slower"), change, noise


def report(rows, base=None):
    """Rows of {setup, scenes} to lines of text."""
    names = list(dict.fromkeys(row["setup"] for row in rows))
    base = base or names[0]
    lines = []
    for scene in dict.fromkeys(s for row in rows for s in row["scenes"]):
        for key in ("fps", "low1"):
            of = {n: [r["scenes"][scene][key] for r in rows if r["setup"] == n and key in r["scenes"].get(scene, {})] for n in names}
            if not of[base]:
                continue
            lines.append(f"{scene} {'average' if key == 'fps' else '1% low'}")
            for name in names:
                if not of[name]:
                    continue
                text = f"  {name}: {statistics.median(of[name]):.0f} ({min(of[name]):.0f} to {max(of[name]):.0f}, {len(of[name])} runs)"
                if name != base:
                    word, change, noise = verdict(of[base], of[name])
                    text += f", {word}" + (f" by {abs(change):.0%}" if word != "no difference" else f" beyond the noise of {noise:.0%}")
                lines.append(text)
        for key, words in (("p99", "99 of 100 frames took at most, ms"), ("over33", "frames over 33 ms")):
            of = {n: [r["scenes"][scene][key] for r in rows if r["setup"] == n and key in r["scenes"].get(scene, {})] for n in names}
            if of[base]:
                lines.append(f"{scene} {words}")
                lines += [f"  {n}: {statistics.median(of[n]):g} ({min(of[n]):g} to {max(of[n]):g})" for n in names if of[n]]
    return lines


def order(names, runs):
    return [name for _ in range(runs) for name in names]


def games():
    if sys.platform != "win32":
        names = []
        for entry in Path("/proc").glob("[0-9]*/comm"):
            try:
                names.append(entry.read_text().strip())
            except OSError:
                pass        # ended meanwhile
        return ["java"] if "java" in names else []
    listed = subprocess.run(["tasklist", "/fo", "csv", "/nh"], capture_output=True, text=True).stdout.lower()
    return [g for g in GAMES if f'"{g}"' in listed]


def busy():
    """Share of all processors in use over two seconds."""
    if sys.platform != "win32":
        def read():
            times = [int(v) for v in Path("/proc/stat").read_text().split("\n", 1)[0].split()[1:9]]
            return times[3] + times[4], sum(times)

        idle, whole = read()
        time.sleep(2)
        idle, whole = (b - a for a, b in zip((idle, whole), read()))
        return 1 - idle / whole if whole else 0.0
    import ctypes

    def read():
        times = [ctypes.c_ulonglong() for _ in range(3)]
        ctypes.windll.kernel32.GetSystemTimes(*[ctypes.byref(t) for t in times])
        return [t.value for t in times]

    a = read()
    time.sleep(2)
    b = read()
    idle, kernel, user = (y - x for x, y in zip(a, b))
    return 1 - idle / (kernel + user) if kernel + user else 0.0


def quiet(limit, patience):
    """Waits for a calm computer. What still ran is the answer when it never gets calm."""
    end = time.time() + patience
    while True:
        open_games, load = games(), busy()
        if not open_games and load < limit:
            return None
        if time.time() > end:
            return f"games open: {', '.join(open_games) or 'none'}, processors {load:.0%} busy"
        time.sleep(3)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("out", type=Path)
    parser.add_argument("setups", nargs="*", metavar="NAME=COMMAND")
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--read", action="store_true")
    parser.add_argument("--load", type=float, default=0.12, help="how busy the processors may be before a run")
    parser.add_argument("--patience", type=int, default=600, help="seconds to wait for a calm computer")
    options = parser.parse_args()
    if options.read:
        print("\n".join(report(json.loads(options.out.read_text("utf-8"))["rows"])))
        return
    setups = dict(s.split("=", 1) for s in options.setups)
    if len(setups) < 1 or options.runs < 1:
        parser.error("name at least one setup")
    rows = []
    for name in order(setups, options.runs):
        problem = quiet(options.load, options.patience)
        if problem:
            raise SystemExit("The computer did not get calm: " + problem)
        done = subprocess.run(setups[name], shell=True, capture_output=True, text=True, errors="replace")
        scenes = read_bench(done.stdout + done.stderr)
        if done.returncode or not scenes:
            raise SystemExit(f"{name} did not finish a run:\n{(done.stdout + done.stderr)[-1500:]}")
        rows.append({"setup": name, "at": time.strftime("%Y-%m-%d %H:%M:%S"), "scenes": scenes})
        options.out.write_text(json.dumps({"rows": rows}, indent=1) + "\n", "utf-8", newline="\n")
        print(name, " ".join(f"{s}={v.get('fps', 0):.0f}" for s, v in scenes.items()), flush=True)
    print("\n".join(report(rows)))


if __name__ == "__main__":
    main()
