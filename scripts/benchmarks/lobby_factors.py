"""lobby_factors.py FILE...: what each switch of the test mod's step `factors` does to the frame of a tick and to those after it, with the reach of each number (19 of 20).

Every tick had another random half of the switches on, so all ticks count for each of them. The longest hundredth is cut to its edge: one pause of Java would hide the rest."""
import sys
import numpy as np

names, rows = None, []
for path in sys.argv[1:]:
    with open(path) as text:
        head = text.readline().split()[1:]
        assert names in (None, head), 'files with other switches'
        names = head
        rows += [tuple(map(int, line.split())) for line in text]
rows = np.array(rows)
for place in range(rows[:, 0].max() + 1):
    own = rows[rows[:, 0] == place]
    if len(own) < 50: continue
    took = np.minimum(own[:, 1], np.percentile(own[:, 1], 99)) / 1e6
    parts = sorted(set(own[:, 3]))
    table = np.column_stack([(own[:, 2] >> i & 1) for i in range(len(names))] + [own[:, 3] == part for part in parts]).astype(float)
    found, *_ = np.linalg.lstsq(table, took, rcond=None)
    left = took - table @ found
    reach = 1.96 * np.sqrt(np.diag(np.linalg.pinv(table.T @ table)) * (left @ left) / (len(took) - table.shape[1]))
    print(f'\n{"frame of the tick" if place == 0 else f"frame {place} after it"}: {len(own)} frames, middle {np.median(took):.3f} ms, with everything as it is {np.mean(found[len(names):]):.3f}')
    for i in np.argsort(found[:len(names)]):
        if place > 3 and abs(found[i]) <= reach[i]: continue
        print(f'  {found[i]:+.3f} ms  +- {reach[i]:.3f}  {names[i]}{"" if abs(found[i]) > reach[i] else "   not decided"}')
