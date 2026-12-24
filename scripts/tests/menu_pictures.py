"""Compares pictures of our menus with approved ones, so that nobody has to look at 31 versions after every change.

python scripts/tests/menu_pictures.py NEW APPROVED [--sheet SHEET.png] [--approve]

NEW and APPROVED hold VERSION/PAGE.png, taken by the test driver (modern/README.md) or launcher_pictures. Prints what changed and
where, makes a sheet (approved, new, difference) and ends with 1 when something changed or is missing. --approve takes the new ones
over. Pictures show Minecraft, so both folders stay outside the repository. Parts that always move are in menu_pictures.json:
{"PAGE or *": [[left, top, right, bottom], ...]} as shares of the picture.
"""
import argparse
import json
import shutil
import sys
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter

RULES = Path(__file__).with_suffix(".json")
CELL = 16           # pixels; a change has to fill a good part of one cell
STRONG = 26         # how far a color must move, of 255
SHARE = 0.12        # of a cell


def moving(rules, page):
    return [*rules.get("*", []), *rules.get(page, [])]


def changed_cells(old, new, hidden=()):
    """Cells of the grid in which the pictures really differ, as (column, row)."""
    a, b = old.convert("RGB"), new.convert("RGB")
    # Text that moved by less than a pixel or was smoothed another way is no change.
    a, b = a.filter(ImageFilter.BoxBlur(1)), b.filter(ImageFilter.BoxBlur(1))
    bands = ImageChops.difference(a, b).split()
    worst = ImageChops.lighter(ImageChops.lighter(bands[0], bands[1]), bands[2]).point(lambda v: 255 if v > STRONG else 0)
    draw = ImageDraw.Draw(worst)
    for left, top, right, bottom in hidden:
        draw.rectangle((left * a.width, top * a.height, right * a.width, bottom * a.height), fill=0)
    columns, rows = -(-a.width // CELL), -(-a.height // CELL)
    room = Image.new("L", (columns * CELL, rows * CELL))
    room.paste(worst)
    share = room.resize((columns, rows), Image.Resampling.BOX).load()
    return [(x, y) for y in range(rows) for x in range(columns) if share[x, y] >= SHARE * 255]


def compare(old, new, hidden=()):
    """None when equal, else a few words."""
    if old.size != new.size:
        return f"size {old.width}x{old.height} became {new.width}x{new.height}", []
    cells = changed_cells(old, new, hidden)
    if not cells:
        return None, []
    left, top = min(x for x, _ in cells) * CELL, min(y for _, y in cells) * CELL
    right, bottom = (max(x for x, _ in cells) + 1) * CELL, (max(y for _, y in cells) + 1) * CELL
    return f"{len(cells)} places between {left},{top} and {right},{bottom}", cells


def difference(new, cells):
    picture = new.convert("L").convert("RGB")
    draw = ImageDraw.Draw(picture)
    for x, y in cells:
        draw.rectangle((x * CELL, y * CELL, (x + 1) * CELL, (y + 1) * CELL), outline=(255, 60, 60), width=2)
    return picture


def pictures(folder):
    return {f"{p.parent.name}/{p.stem}": p for p in sorted(folder.glob("*/*.png"))}


def sheet(rows, target, width=640):
    if not rows:
        return
    height = max(round(new.height * width / new.width) for _, _, new, _ in rows) + 26
    whole = Image.new("RGB", (3 * width, len(rows) * height), (28, 29, 34))
    draw = ImageDraw.Draw(whole)
    for i, (name, old, new, cells) in enumerate(rows):
        draw.text((6, i * height + 7), name, fill="white")
        for j, picture in enumerate((old, new, difference(new, cells))):
            if picture is not None:
                picture = picture.convert("RGB")
                whole.paste(picture.resize((width - 4, round(picture.height * (width - 4) / picture.width))), (j * width, i * height + 24))
    whole.save(target)


def main(arguments=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("new", type=Path)
    parser.add_argument("approved", type=Path)
    parser.add_argument("--sheet", type=Path)
    parser.add_argument("--approve", action="store_true")
    options = parser.parse_args(arguments)
    rules = json.loads(RULES.read_text("utf-8")) if RULES.exists() else {}
    new, approved = pictures(options.new), pictures(options.approved)
    if not new:
        raise SystemExit(f"No pictures in {options.new}")
    versions = {name.split("/")[0] for name in new}
    rows, problems = [], []
    for name in sorted({*new, *(n for n in approved if n.split("/")[0] in versions)}):
        if name not in new:
            problems.append(f"{name}: no new picture")
            continue
        if name not in approved:
            problems.append(f"{name}: not approved yet")
            continue
        with Image.open(approved[name]) as a, Image.open(new[name]) as b:
            words, cells = compare(a, b, moving(rules, name.split("/")[1]))
            if words:
                problems.append(f"{name}: {words}")
                rows.append((name, a.copy(), b.copy(), cells))
    print(f"{len(new)} pictures of {len(versions)} versions, {len(problems)} to look at")
    print("\n".join(problems))
    if options.sheet:
        sheet(rows, options.sheet)
    if options.approve:
        for name, path in new.items():
            target = options.approved / (name + ".png")
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(path, target)
        print("approved")
        return 0
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
