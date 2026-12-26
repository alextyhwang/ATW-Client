"""What of the game our sources use is different in another version, all at once and before the first build.

changed.py CACHE JAVAP HAVE WANT     HAVE is a version our mod is built for, WANT the new one (or an older one a change is brought to)

Both need setup.py, and names.py up to 1.21.11. It reads which classes the sources of HAVE import or name in mixins, and lists:
  moved   the class has another place in WANT: a row for MOVED in build.py
  gone    nothing of that name is there
  lost    a method or field of such a class whose name stands in our sources, and which WANT has not, or with other types
The compiler and tools/Hooks.java still have the last word. This says in seconds what to expect.
"""
import re
import subprocess
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
import build  # noqa: E402

NAME = re.compile(r"\b((?:com[./]mojang|net[./]minecraft)[./][a-z0-9_./]*[A-Z]\w*(?:\$\w+)*)")


def jar(cache, version):
    return cache / version / ("client.jar" if build.number(version) >= 260100 else "named.jar")


def sources(version):
    """Our sources as they are compiled for this version: name of the file, text."""
    mc = build.number(version)
    roots = [HERE / "src/main/java", HERE / "src/test/java", HERE.parent / "fast/src/main/java"]
    for path in [p for root in roots for p in root.rglob("*.java")] + list(build.SHARED):
        text = path.read_text("utf-8")
        if build.wanted(text, mc):
            yield path.name, build.moved(build.preprocess(text, mc, path.name), mc)


def classes(path):
    with zipfile.ZipFile(path) as file:
        return {name[:-6] for name in file.namelist() if name.endswith(".class")}


def members(javap, path, names):
    """Class to its members, each as (name, whole line without packages)."""
    found, now = {}, None
    names = sorted(names)
    for start in range(0, len(names), 150):
        run = subprocess.run([str(javap), "-p", "-cp", str(path), *[n.replace("/", ".") for n in names[start:start + 150]]], capture_output=True, text=True)
        for line in run.stdout.splitlines():
            head = re.search(r"\b(?:class|interface|enum) ([\w.$]+).*\{$", line)
            if head:
                now = found.setdefault(head[1].replace(".", "/"), {})
            elif now is not None and line.startswith("  ") and line.endswith(";"):
                plain = re.sub(r"\b(?:[a-z_0-9]+\.)+(?=[A-Z])", "", line.strip()[:-1]).split(" throws ")[0]
                word = re.search(r"([\w$]+)(?=\(|$)", plain)
                # Who may see it and where it was first written does not matter to a mixin or a call.
                if word and "lambda$" not in word[1]:
                    now.setdefault(word[1], set()).add(re.sub(r"\b(?:public|protected|private|final|abstract|synchronized|native|default) ", "", plain))
    return found


def main():
    cache, javap, have, want = Path(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4]
    before, after = classes(jar(cache, have)), classes(jar(cache, want))
    used, words, made_in = {}, {}, {}
    for file, text in sources(have):
        here = set()
        for name in NAME.findall(text):
            name = name.replace(".", "/")
            # An inner class is written with a point in Java.
            if name in before:
                here.add(name)
        for name in here:
            used.setdefault(name, set()).add(file)
        words[file] = set(re.findall(r"\w+", text))
        made_in[file] = {name.rsplit(".", 1)[-1] for name in re.findall(r"\bnew ([\w.]+)", text)}
    places = {}
    for name in after:
        places.setdefault(name.rsplit("/", 1)[1], []).append(name)
    pairs, moved, gone = {}, [], []
    for name in sorted(used):
        if name in after:
            pairs[name] = name
            continue
        same = places.get(name.rsplit("/", 1)[1], [])
        if len(same) == 1:
            moved.append((name, same[0]))
            pairs[name] = same[0]
        else:
            gone.append((name, same))
    newer = have if build.number(have) > build.number(want) else want
    print(f"{len(used)} classes of {have} are used; in {want} {len(moved)} moved, {len(gone)} are gone")
    for old, new in moved:
        now, was = (old, new) if newer == have else (new, old)
        print(f'  moved  ({build.number(newer)}, "{now.replace("/", ".")}", "{was.replace("/", ".")}"),    {", ".join(sorted(used[old])[:3])}')
    for name, same in gone:
        print(f"  gone   {name.replace('/', '.')}  {', '.join(sorted(used[name])[:4])}" + (f"  perhaps {' or '.join(same[:3])}" if same else ""))
    old, new = members(javap, jar(cache, have), pairs), members(javap, jar(cache, want), set(pairs.values()))
    count = 0
    for name in sorted(pairs):
        mine, theirs = old.get(name, {}), new.get(pairs[name], {})
        for word, lines in sorted(mine.items()):
            # A constructor only matters to who calls it, and every class has the rest.
            if word in ("equals", "hashCode", "toString"):
                continue
            made = word == name.rsplit("/", 1)[1].rsplit("$", 1)[-1] or word == name.rsplit("/", 1)[1]
            files = sorted(f for f in used[name] if (word.rsplit("$", 1)[-1] in made_in[f] if made else word in words[f]))
            if not files or lines <= theirs.get(word, set()):
                continue
            count += 1
            print(f"  lost   {name.rsplit('/', 1)[1]}.{word}  {', '.join(files[:4])}")
            for line in sorted(lines - theirs.get(word, set())):
                print(f"           {have}: {line}")
            for line in sorted(theirs.get(word, set()) - lines):
                print(f"           {want}: {line}")
    print(f"{count} members to look at")


if __name__ == "__main__":
    main()
