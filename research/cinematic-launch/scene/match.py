"""match.py NEW OLD OUT.cube [STRENGTH]: the colours of a version's menu picture so far (OLD) for its film, as a table for film.py --lut and loop.py --lut.

NEW is the flight's last picture, from the same camera. Only colours are compared, smoothly (a polynomial, the more certain the more pixels have a colour),
so that light that moved between the two does not matter much."""
import sys
import numpy as np
from PIL import Image

N = 33


def terms(c):
    r, g, b = c[..., 0], c[..., 1], c[..., 2]
    one = np.ones_like(r)
    return np.stack([one, r, g, b, r * r, g * g, b * b, r * g, r * b, g * b, r ** 3, g ** 3, b ** 3], -1)


new, old = (np.asarray(Image.open(f).convert('RGB').resize((480, 270), Image.BOX)).astype(float).reshape(-1, 3) / 255 for f in sys.argv[1:3])
strength = float(sys.argv[4]) if len(sys.argv) > 4 else 1
keep = np.abs(new - old).max(1) < .35
for _ in range(4):      # what differs most is not colour but something that moved
    x = terms(new[keep])
    pull = np.diag([0, *[2.] * 3, *[6.] * 9]) * keep.sum() / 4e3
    target = old[keep] - new[keep]
    w = np.linalg.solve(x.T @ x + pull, x.T @ target)
    off = np.abs(new + terms(new) @ w - old).max(1)
    keep = off < max(.06, np.quantile(off, .8))
g = np.linspace(0, 1, N)
b, gg, r = np.meshgrid(g, g, g, indexing='ij')
c = np.stack([r, gg, b], -1).reshape(-1, 3)
out = np.clip(c + strength * terms(c) @ w, 0, 1)
with open(sys.argv[3], 'w') as f:
    f.write(f'LUT_3D_SIZE {N}\n' + '\n'.join('%.6f %.6f %.6f' % tuple(p) for p in out) + '\n')
after = np.clip(new + strength * terms(new) @ w, 0, 1)
print('difference before %.1f, after %.1f of 255; mean colour %s -> %s, wanted %s' % (np.abs(new - old).mean() * 255, np.abs(after - old).mean() * 255, *[(q.mean(0) * 255).round() for q in (new, after, old)]))
