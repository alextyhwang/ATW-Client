"""lobby_events.py FILE...: what each event of the test mod's step `events` adds to a frame, and which of them the slowest hundredth of the frames holds.

An event can be in a slow frame by chance. So beside its share there stands the share it has in all frames."""
import sys
import numpy as np

names, rows = None, []
for path in sys.argv[1:]:
    with open(path) as text:
        names = text.readline().split()[1:]
        rows += [tuple(map(int, line.split())) for line in text]
rows = np.array(rows)
took, has = rows[:, 0] / 1e6, np.column_stack([rows[:, 1] >> i & 1 for i in range(len(names))]).astype(bool)
slow = took >= np.sort(took)[-max(1, len(took) // 100)]
print(f'{len(took)} frames, {1000 / took.mean():.0f} FPS, 1% low {1000 / took[slow].mean():.0f}; slowest hundredth from {took[slow].min():.2f} ms, on average {took[slow].mean():.2f}')
parts = sorted(set(rows[:, 2]))
cut = np.minimum(took, np.percentile(took, 99.8))
table = np.column_stack([has] + [rows[:, 2] == part for part in parts]).astype(float)
found, *_ = np.linalg.lstsq(table, cut, rcond=None)
reach = 1.96 * np.sqrt(np.diag(np.linalg.pinv(table.T @ table)) * ((cut - table @ found) ** 2).sum() / (len(cut) - table.shape[1]))
for i, name in enumerate(names):
    alone = has[:, i] & (has.sum(1) == 1)
    print(f'  {name:5} adds {found[i]:.3f} ms +- {reach[i]:.3f}; in {100 * has[:, i].mean():4.1f} % of all frames, {100 * has[slow, i].mean():4.1f} % of the slowest' + (f'; alone in the frame: middle {np.median(took[alone]):.2f} ms' if alone.any() else ''))
none = ~has.any(1)
print(f'  none of them: {100 * none.mean():.1f} % of all, {100 * none[slow].mean():.1f} % of the slowest, middle {np.median(took[none]):.2f} ms')
kinds = sorted(((kind, int((has[slow] == kind).all(1).sum())) for kind in {tuple(row) for row in has[slow]}), key=lambda one: -one[1])
print('  together in the slowest: ' + ', '.join('+'.join(name for name, on in zip(names, kind) if on) + f' {count}' if any(kind) else f'none {count}' for kind, count in kinds[:8]))
