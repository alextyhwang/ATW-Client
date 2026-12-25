"""How well our fonts can be read, measured the same way for each of them.

python scripts/fonts/readability.py OUT [--part PART] [--with FILE.ttf 8]

OUT is a folder; each part writes a file of its own there. Without --part all run beside each other, in five to ten minutes. EasyOCR takes
most of it: --part EasyOCR --font 'ATW Pixel', one for each font, share it out.

PaddleOCR, EasyOCR, Windows   three programs for reading text read words of our menus and strings of letters that look alike, at real sizes
letters   a small network that has only seen this computer's ordinary fonts reads single letters, sharp and as an eye at arm's length sees them
shapes    what can be measured: the share of thin strokes, how open e, a and s stay after a slight blur, how long our lines get

Needs numpy, Pillow, fonttools, scipy, torch, rapidocr-onnxruntime, easyocr and, on Windows, winrt-Windows.Media.Ocr, all free and
without an account. Everything random has a fixed seed. No candidate is ever shown to the network before it is tested.
"""
import argparse
import asyncio
import json
import random
import subprocess
import sys
import time
from collections import Counter
from difflib import SequenceMatcher
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import gaussian_filter, grey_opening

import faces

THREADS = 3     # for each part; four of them run at once
GROUNDS = {"plain": 0, "picture": 0, "picture and shadow": 2}
EYE = .8        # deviation in pixels: about what an eye makes of a 110 dpi screen from 60 cm
LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
SAME = str.maketrans("COSUVWXZ", "cosuvwxz")    # differ only in size, which a letter alone does not show
ROOT = Path(__file__).resolve().parents[2]


def sizes(face): return face.whole[:3]     # two, three and four real pixels for a cell; a coarse font has no others


def menu_words():
    """Names and lines of our mods and words of the settings; the letters today's font has are enough for them."""
    texts = json.loads((ROOT / "res/mod-texts.json").read_text("utf-8"))
    names = [mod["name"] for group in texts.values() for mod in group.values() if isinstance(mod, dict) and "name" in mod]
    lines = [mod["line"] for group in texts.values() for mod in group.values() if isinstance(mod, dict) and "line" in mod]
    pick = random.Random(7)
    chosen = pick.sample(sorted({n for n in names if n.isascii()}), 14) + pick.sample(sorted({n for n in lines if n.isascii() and len(n) < 40}), 14)
    return chosen + ["Render distance", "Mipmap levels", "Max framerate 240", "Smooth lighting", "Reset settings", "Save and Quit to Title", "GUI scale", "Sensitivity 100%"]


def codes():
    pick = random.Random(11)
    alike = "Il1O05S8B6GQDrnmcldaeogqsz2vwu"
    return ["".join(pick.choice(alike) for _ in range(7)) for _ in range(14)]


def scenery(width, height, seed):
    """A dimmed landscape of blocks: light sky, leaves, stone and wood behind the words, as behind our main menu."""
    r = np.random.default_rng(seed)
    base = np.array([(118, 158, 205), (70, 110, 52), (122, 122, 122), (150, 116, 72), (52, 78, 40), (196, 188, 160)])
    cells = base[r.integers(0, len(base), (height // 32 + 2, width // 32 + 2))]
    big = np.kron(cells, np.ones((32, 32, 1)))[:height, :width]
    grain = np.kron(r.normal(0, 17, (height // 4 + 1, width // 4 + 1)), np.ones((4, 4)))[:height, :width]
    return Image.fromarray(np.clip((big + grain[..., None]) * .62, 0, 255).astype(np.uint8))


def shown(face, words, size, ground, seed):
    if ground == "plain":
        return faces.paint(face, words, size, at=(12, 10))
    cover, _ = face.line(words, size)
    return faces.paint(face, words, size, ground=scenery(cover.shape[1] + 24, cover.shape[0] + 20, seed), shadow=GROUNDS[ground] * max(1, size // 16), at=(12, 10))


# ---- Programs that read lines ---------------------------------------------------------------------------------------------------------------

def paddle():
    from rapidocr_onnxruntime import RapidOCR
    program = RapidOCR(intra_op_num_threads=THREADS)
    return lambda picture: "".join(r[0] for r in (program(np.asarray(picture)[..., ::-1], use_det=False, use_cls=False)[0] or []))


def easy():
    import easyocr
    import torch
    torch.set_num_threads(THREADS)
    program = easyocr.Reader(["en"], gpu=False, verbose=False)
    return lambda picture: "".join(program.recognize(np.asarray(picture.convert("L")), detail=0))


def windows():
    from winrt.windows.globalization import Language
    from winrt.windows.graphics.imaging import BitmapPixelFormat, SoftwareBitmap
    from winrt.windows.media.ocr import OcrEngine
    from winrt.windows.storage.streams import DataWriter
    program = OcrEngine.try_create_from_language(Language("en-US"))

    async def read(picture):
        writer = DataWriter()
        writer.write_bytes(picture.convert("RGBA").tobytes("raw", "BGRA"))
        bitmap = SoftwareBitmap.create_copy_from_buffer(writer.detach_buffer(), BitmapPixelFormat.BGRA8, picture.width, picture.height)
        return (await program.recognize_async(bitmap)).text
    return lambda picture: asyncio.run(read(picture))


READERS = {"PaddleOCR": paddle, "EasyOCR": easy, "Windows": windows}


def compare(truth, read, mixed):
    """How many letters were right; what was read instead goes into mixed."""
    a, b = (t.replace(" ", "") for t in (truth, read))
    right = 0
    for kind, a0, a1, b0, b1 in SequenceMatcher(None, a, b, False).get_opcodes():
        if kind == "equal":
            right += a1 - a0
        elif kind == "replace" and a1 - a0 <= 2 and b1 - b0 <= 2:
            mixed[f"{a[a0:a1]} as {b[b0:b1]}"] += 1
    return right, max(len(a), len(b))


def lines(fonts, program):
    read, out = READERS[program](), {}
    kinds = {"words": menu_words(), "alike": codes()}
    for font, face in fonts.items():
        for size in sizes(face):
            for ground in GROUNDS:
                row, mixed = {}, Counter()
                for kind, texts in kinds.items():
                    counts = [compare(t, read(shown(face, t, size, ground, i)), mixed) for i, t in enumerate(texts)]
                    row[kind] = sum(c[0] for c in counts) / sum(c[1] for c in counts)
                out[f"{font}|{size}|{ground}"] = {**row, "mixed": mixed.most_common(8)}
        print(program, font, {s: round(float(np.mean([v["words"] for k, v in out.items() if k.startswith(f"{font}|{s}|")])), 3) for s in sizes(face)}, flush=True)
    return out


# ---- A reader for single letters ------------------------------------------------------------------------------------------------------------

BOX = 36


def boxed(seen, base, size, letter):
    """A letter in a square of one and a half lines with the baseline always at the same height, scaled to BOX. letter says where its ink is."""
    import torch
    columns = np.where(letter.any(0))[0]
    middle, side = (columns[0] + columns[-1] + 1) // 2, max(1, round(size * .75))
    padded, top = np.pad(seen, side * 2), base + side * 2 - round(size * 1.05)
    part = torch.tensor(padded[top:top + 2 * side, middle + side:middle + 3 * side], dtype=torch.float32)
    return torch.nn.functional.interpolate(part[None, None], (BOX, BOX), mode="bilinear", align_corners=False, antialias=True)[0]


def ordinary():
    """Every upright Latin font of this computer that is no pixel font."""
    folder = next(f for f in map(Path, ("C:/Windows/Fonts", "/System/Library/Fonts", "/usr/share/fonts")) if f.exists())
    good = []
    for path in sorted(folder.rglob("*.tt[fc]")):
        try:
            font = ImageFont.truetype(str(path), 40)
            shapes = {bytes(font.getmask(x)) for x in LETTERS}
            if len(shapes) > 55 and font.getlength("n") > 8 and not any(w in " ".join(font.getname()).lower() for w in ("minecraft", "pixel", "symbol", "mdl", "icon", "script", "webding", "wingding")):
                good.append(path)
        except Exception:
            continue
    return good


def train(seed):
    import torch
    from torch import nn
    torch.manual_seed(seed)
    r, data, answers = random.Random(seed), [], []
    for path in ordinary():
        for real in r.sample((11, 14, 17, 21, 26, 34), 2):
            font = ImageFont.truetype(str(path), real)
            for index, name in enumerate(LETTERS):
                picture = Image.new("L", (real * 3, real * 3))
                draw = ImageDraw.Draw(picture)
                draw.fontmode = r.choice("1L")
                draw.text((real, real * 2), name, 255, font, anchor="ls")
                cover = np.asarray(picture, float) / 255
                if cover.any():
                    # The box is made for a line a little higher or lower than this one, because fonts fill their lines differently.
                    data.append(boxed(cover, real * 2, max(10, round(real * r.uniform(.85, 1.15))), cover))
                    answers.append(index)
    data, answers = torch.stack(data), torch.tensor(answers)
    net = nn.Sequential(nn.Conv2d(1, 32, 3, stride=2, padding=1), nn.BatchNorm2d(32), nn.ReLU(), nn.Conv2d(32, 64, 3, padding=1), nn.BatchNorm2d(64), nn.ReLU(),
                        nn.MaxPool2d(2), nn.Conv2d(64, 96, 3, padding=1), nn.BatchNorm2d(96), nn.ReLU(), nn.MaxPool2d(2), nn.Flatten(), nn.Dropout(.3), nn.Linear(96 * 16, 192), nn.ReLU(), nn.Linear(192, len(LETTERS)))
    rounds, batch = 6, 128
    steps = rounds * (len(data) // batch)
    best = torch.optim.AdamW(net.parameters(), 2e-3)
    slower = torch.optim.lr_scheduler.OneCycleLR(best, 4e-3, steps)
    blur = [torch.tensor(np.outer(g, g), dtype=torch.float32)[None, None] for g in (gaussian_filter(np.eye(1, 9, 4)[0], s) for s in (.01, .6, 1.1, 1.7))]
    for step in range(steps):
        pick = torch.randint(0, len(data), (batch,))
        x = nn.functional.conv2d(data[pick], blur[step % 4], padding=4)
        x = torch.roll(x, (r.randint(-1, 1), r.randint(-2, 2)), (2, 3)) * (.6 + .5 * torch.rand(batch, 1, 1, 1)) + torch.randn_like(x) * .12 * r.random()
        best.zero_grad()
        nn.functional.cross_entropy(net(x), answers[pick]).backward()
        best.step()
        slower.step()
    return net.eval(), len(data) // (2 * len(LETTERS))


def alone(fonts):
    import torch
    torch.set_num_threads(THREADS)
    out, nets, begun = {}, [], time.time()
    for seed in (1, 2, 3):
        net, known = train(seed)
        nets.append(net)
        print("letters: trained on", known, "fonts,", round(time.time() - begun), "s", flush=True)
    noise = np.random.default_rng(5)
    for font, face in fonts.items():
        for size in sizes(face):
            for sight, blur, grain in (("sharp", 0, 0), ("arm's length", EYE, 0), ("arm's length, picture behind", EYE, .16)):
                x, truth, times = [], [], 6 if grain else 1
                for name in LETTERS:
                    cover, base = face.line(name, size, 12)
                    for _ in range(times):
                        seen = gaussian_filter(cover, blur) if blur else cover
                        if grain:
                            spots = np.kron(noise.normal(0, grain, [n // 4 + 1 for n in cover.shape]), np.ones((4, 4)))[:cover.shape[0], :cover.shape[1]]
                            seen = np.clip(seen + spots * (1 - seen), 0, 1)
                        x.append(boxed(seen, base, size, cover))
                        truth.append(name)
                x, mixed, sure, right = torch.stack(x), Counter(), [], 0
                for net in nets:
                    with torch.no_grad():
                        share = net(x).softmax(1)
                    for name, row in zip(truth, share):
                        answer = LETTERS[int(row.argmax())]
                        good = answer.translate(SAME) == name.translate(SAME)
                        right += good
                        sure.append(float(sum(row[i] for i, other in enumerate(LETTERS) if other.translate(SAME) == name.translate(SAME))))
                        if not good:
                            mixed[f"{name} as {answer}"] += 1
                out[f"{font}|{size}|{sight}"] = {"right": right / len(sure), "sure": float(np.mean(sure)), "mixed": mixed.most_common(10)}
        print("letters", font, {s: round(out[f"{font}|{s}|arm's length"]["right"], 3) for s in sizes(face)}, flush=True)
    return out


# ---- What can be measured --------------------------------------------------------------------------------------------------------------------

def openings(cover):
    """The weakest gap between two lying strokes in the middle of a letter: 1 is black between white, 0 is closed."""
    seen, columns, worst = gaussian_filter(np.pad(cover, 6), EYE), np.where(cover.any(0))[0], 1.
    middle = 6 + (columns[0] + columns[-1] + 1) // 2
    row = seen[:, middle - 1:middle + 1].mean(1)
    peaks = [i for i in range(1, len(row) - 1) if row[i] >= row[i - 1] and row[i] > row[i + 1] and row[i] > .15]
    for a, b in zip(peaks, peaks[1:]):
        low, high = row[a:b + 1].min(), min(row[a], row[b])
        worst = min(worst, (high - low) / (high + low))
    return worst if len(peaks) > 1 else 0.


def shapes(fonts):
    out, words = {}, menu_words()
    for font, face in fonts.items():
        for size in sizes(face):
            thin, ink, stroke = 0, 0, stem(face, size)
            for name in LETTERS:
                cover, _ = face.line(name, size, 4)
                # Ink that no square of a stem's width covers belongs to a thinner stroke. Smoothed edges count by their part.
                thin += (cover - grey_opening(cover, (stroke, stroke))).sum()
                ink += cover.sum()
            capital, small = (np.where(face.line(n, size)[0].max(1) > .4)[0] for n in "Hx")
            out[f"{font}|{size}"] = {
                "stem": stroke, "whole": size in face.whole, "capitals": len(capital), "small letters": len(small), "thin": thin / ink,
                "open": {n: round(openings(face.line(n, size)[0]), 3) for n in "easgB8"},
                "width": sum(face.width(w, size) for w in words)}
        print("shapes", font, {s: (out[f"{font}|{s}"]["stem"], round(float(out[f"{font}|{s}"]["thin"]), 3), float(out[f"{font}|{s}"]["open"]["e"])) for s in sizes(face)}, flush=True)
    return out


def stem(face, size):
    """Width of the left stroke of n halfway up, in whole pixels."""
    cover, base = face.line("n", size)
    row = cover[base - max(2, size // 4)]
    first = np.where(row > .1)[0][0]
    run = 0.
    while row[first] > .1:
        run += row[first]
        first += 1
    return max(1, round(run))


def main():
    ask = argparse.ArgumentParser()
    ask.add_argument("out", type=Path)
    ask.add_argument("--part", choices=("shapes", "letters", *READERS))
    ask.add_argument("--with", dest="others", nargs=2, action="append", metavar=("FILE", "STEP"), help="another font, whose strokes are whole at multiples of STEP")
    ask.add_argument("--font", help="only this one, as in faces.candidates")
    given = ask.parse_args()
    given.out.mkdir(parents=True, exist_ok=True)
    if not given.part:
        parts = [p for p in ("shapes", "letters", *READERS) if p != "Windows" or sys.platform == "win32"]
        running = [subprocess.Popen([sys.executable, *sys.argv, "--part", p]) for p in parts]
        raise SystemExit(max(r.wait() for r in running))
    fonts = faces.candidates(given.others or ())
    if given.font:
        fonts = {given.font: fonts[given.font]}
    result = {"shapes": shapes, "letters": alone}[given.part](fonts) if given.part not in READERS else lines(fonts, given.part)
    (given.out / f"{given.part}{'-' + given.font if given.font else ''}.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), "utf-8")


if __name__ == "__main__":
    main()
