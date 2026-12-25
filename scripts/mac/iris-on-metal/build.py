"""Pure Metal with Iris on it, for shaders on the Mac (docs/METAL.md).

python3 scripts/mac/iris-on-metal/build.py FOLDER            fetch and patch the sources into FOLDER/source, on any system
python3 scripts/mac/iris-on-metal/build.py FOLDER --jar      then build FOLDER/pure-metal-VERSION.jar: Mac with Java 25 and the command line tools

Three parts, all under the Apache License 2.0 (LICENSE beside this file):
- Pure Metal, the version we ship, as it is;
- the files macos-metal-shaders adds for Iris, as they are;
- pure-metal.patch, what we change in both: the places where the two meet. What macos-metal-shaders changes besides, such as a
  third frame in flight (later pictures), more memory and thread priorities, is left out on purpose.

A new Pure Metal: change METAL and run this. Where the patch no longer fits, git leaves .rej files that show the place; repair
FOLDER/source and write the patch again with --write-patch. Before a new FORK read what it changes: it runs with the player's rights.
"""
import argparse
import hashlib
import os
import shutil
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
METAL = ("https://github.com/imCinq/pure-metal", "8f81f130e33315ea6e53eb3a68614a8fbf97284c")
FORK = ("https://github.com/LaTruellePT/macos-metal-shaders", "a0af64b90e42cc5d856cdc3e78a5947ea90c39d1")
CODE = "src/main/java/io/github/imcinq/puremetal/"
FROM_FORK = [CODE + "iris", CODE + "mixin/iris", CODE + "backend/MetalBackendBridge.java"]
MINE = ["-c", "user.name=ATW", "-c", "user.email=atw@localhost", "-c", "core.autocrlf=false", "-c", "advice.detachedHead=false"]


def git(folder, *words, **more):
    return subprocess.run(["git", "-C", str(folder), *MINE, *words], check=True, **more)


def sources(folder):
    """One checkout with two commits: the untouched parts, and our patch on them."""
    source = folder / "source"
    if source.exists():
        raise SystemExit(f"{source} is there already. Remove it for a fresh start.")
    source.mkdir(parents=True)
    git(source, "init", "-q")
    for address, commit in (METAL, FORK):
        git(source, "fetch", "-q", "--depth", "1", address, commit)
    git(source, "checkout", "-q", "-b", "parts", METAL[1])
    git(source, "checkout", "-q", FORK[1], "--", *FROM_FORK)
    git(source, "commit", "-q", "-m", "Pure Metal, and the Iris files of macos-metal-shaders")
    git(source, "checkout", "-q", "-b", "atw")
    git(source, "apply", "--index", "--reject", "--whitespace=nowarn", str(HERE / "pure-metal.patch"))
    git(source, "commit", "-q", "-m", "ATW")
    return source


def jar(folder):
    source = folder / "source"
    shutil.rmtree(source / "build/libs", ignore_errors=True)
    # Gradle and what it downloads stay in FOLDER. CI: the build looks for the name of this computer's user otherwise.
    env = {**os.environ, "GRADLE_USER_HOME": str(folder / "gradle"), "CI": "true"}
    subprocess.run(["sh", "gradlew", "--no-daemon", "--max-workers=4", "--console=plain", "-q", ":jar"], cwd=source, env=env, check=True)
    made = next((source / "build/libs").glob("pure-metal-*.jar"))
    target = folder / made.name
    shutil.copyfile(made, target)
    data = target.read_bytes()
    print(target, len(data), "bytes, sha512", hashlib.sha512(data).hexdigest())


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("folder", type=Path)
    parser.add_argument("--jar", action="store_true")
    parser.add_argument("--write-patch", action="store_true", help="write pure-metal.patch again from FOLDER/source")
    options = parser.parse_args()
    folder = options.folder.resolve()
    if options.write_patch:
        git(folder / "source", "add", "-A")
        with open(HERE / "pure-metal.patch", "wb") as patch:
            git(folder / "source", "diff", "--cached", "--no-color", "--full-index", "parts", stdout=patch)
        return
    if not (folder / "source").exists():
        sources(folder)
    if options.jar:
        if sys.platform != "darwin":
            raise SystemExit("The jar needs Apple's compiler.")
        jar(folder)


if __name__ == "__main__":
    main()
