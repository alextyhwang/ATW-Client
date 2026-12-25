"""The launcher makes itself new, with a made-up server on this computer and a whole launcher that is clicked by a hand of its own (setup/update_run.cpp).

ATW_UPDATE_RUN=FOLDER/update_run-package python scripts/tests/test_update.py [NAME...]

FOLDER is a build with -DATW_TESTS=ON (target update_run). Qt's bin has to be in PATH. Each part has its own package, server and folder, so all of
them run at the same time. Without ATW_UPDATE_RUN only the parts that need no launcher run.
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parent), str(HERE.parent / "versions")]
import small  # noqa: E402
import update_copy  # noqa: E402

PROGRAMS = os.environ.get("ATW_UPDATE_RUN")
WINDOWS = os.name == "nt"
EXE = ".exe" if WINDOWS else ""
MAC = sys.platform == "darwin"
APP = "ATW Client.app"
LAUNCHER, GAME = f"{APP}/Contents/MacOS/atw-config" if MAC else f"atw-config{EXE}", f"atw-launch{EXE}"
MODS = "data/home/.weave/mods"
CODE = "made-up-word"
PLAYERS = {"config/settings.json": b'{"gameVersion": "1.8.9"}', "config/account.dat": b"secret", f"{update_copy.GAME}/options.txt": b"my keys", f"{update_copy.GAME}/saves/World/level.dat": b"world",
           "data/games/26.4.1/mods/Own.jar": b"mine", f"{MODS}/Mine.jar": b"my own mod", "data/home/.weave/atw-overlay.json": b"mine", "data/packs/Pack.zip": b"pack", "Notes.txt": b"in the way"}
# What an installed version brought: its large picture in the place of the small one, and its film, which no update knows.
LARGE, FILM = b"the large picture" * 5000, {"branding/film/1.8.9-1440.film": b"film" * 9999, "branding/film/1.8.9.json": b"{}"}


class Server:
    """Answers with parts of files. broken: how many answers stop halfway. wrong: gives other bytes for the files of the shelf."""

    def __init__(self, public):
        self.public, self.broken, self.wrong, self.asked, self.ranges, self.headers = public, 0, False, [], 0, []
        outer = self

        class Answer(BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def log_message(self, *_):
                pass

            def do_GET(self):
                path = outer.public / self.path.lstrip("/")
                outer.asked.append(self.path)
                outer.headers.append(dict(self.headers))
                if not path.is_file():
                    self.send_response(404)
                    self.send_header("Content-Length", "0")
                    return self.end_headers()
                data, start = path.read_bytes(), 0
                shelf = "/get/" not in self.path
                if outer.wrong and shelf:
                    data = bytes(len(data))
                if (wanted := self.headers.get("Range")):
                    start = int(wanted[6:].split("-")[0])
                    outer.ranges += 1
                self.send_response(206 if start else 200)
                if start:
                    self.send_header("Content-Range", f"bytes {start}-{len(data) - 1}/{len(data)}")
                self.send_header("Content-Length", str(len(data) - start))
                self.end_headers()
                if outer.broken and shelf and len(data) - start > 20000:
                    outer.broken -= 1
                    self.wfile.write(data[start:start + (len(data) - start) // 2])
                    self.wfile.flush()
                    self.close_connection = True
                    return self.connection.close()
                self.wfile.write(data[start:])

        self.http = ThreadingHTTPServer(("127.0.0.1", 0), Answer)
        self.http.handle_error = lambda *_: None      # a launcher that is stopped cuts its connections
        self.address = f"http://127.0.0.1:{self.http.server_port}/"
        threading.Thread(target=self.http.serve_forever, daemon=True).start()

    def close(self):
        self.http.shutdown()
        self.http.server_close()


def files(root):
    skipped = ("update-files", "data/lunar", "data/cache", "data/tmp", "logs")
    return {name: hashlib.sha256(path.read_bytes()).hexdigest() for name, path in update_copy.files(root) if not update_copy.under(name, skipped) and name != "update-notes.txt"}


def listed(words):
    return json.dumps({"server": "", "files": [["branding/scenes/1.8.9.jpg", hashlib.sha256(LARGE).hexdigest(), len(LARGE), ""]], "words": words}).encode()


class Package:
    """An installed launcher, the server it came from, and a newer build there."""

    def __init__(self, folder, starts=True, launcher=None, nightly=False):
        self.nightly = nightly
        self.root, self.next, self.public = folder / "ATW Cliént", folder / "next", folder / "server/public"
        self.server, self.stopped = Server(self.public), 0
        program = (Path(PROGRAMS) / f"update_run{EXE}").read_bytes() if PROGRAMS else b"program"
        game = Path(PROGRAMS or ".", f"../setup_test-package/setup_game{EXE}").resolve()
        old = {LAUNCHER: program, GAME: game.read_bytes() if game.exists() else b"game", "README.md": b"old words", "same.txt": b"the same" * 9000, "gone.dll": b"nobody needs it",
               "versions/files.json": listed("old"), "branding/scenes/1.8.9.jpg": b"small", "branding/scenes/1.17.jpg": b"small too", "versions/catalog.json": b'{"format": 1, "versions": []}', f"{MODS}/ATWOverlay.jar": b"old mod", f"{MODS}/ATWOff.jar": b"old, switched off", f"{MODS}/ATWOld.jar": b"old name"}
        new = {**old, "README.md": b"new words", "versions/files.json": listed(os.urandom(150000).hex()), "branding/scenes/1.8.9.jpg": b"small, painted again", "branding/scenes/1.17.jpg": b"small too, again", "branding/profiles/Somebody/keys.txt": b"new profile", f"{MODS}/ATWOverlay.jar": b"new mod", f"{MODS}/ATWOff.jar": b"new, switched off", "added/deep/new.txt": b"added",
               "empty.txt": b"", LAUNCHER: launcher or program + b"\0" * 64}
        if MAC:     # more bytes would break the program's own signature
            about = b'<?xml version="1.0" encoding="UTF-8"?><plist version="1.0"><dict><key>CFBundleExecutable</key><string>atw-config</string><key>CFBundleIdentifier</key><string>local.atw.test</string></dict></plist>'
            for content, words in ((old, b"old"), (new, b"new")):
                content |= {f"{APP}/Contents/Info.plist": about, f"{APP}/Contents/Resources/{words.decode()}.txt": words, f"{APP}/Contents/Resources/same.txt": b"same"}
            new[LAUNCHER] = launcher or program
        for name in ("gone.dll", f"{MODS}/ATWOld.jar"):
            del new[name]
        for root, content in ((self.root, old), (self.next, new)):
            for name, data in content.items():
                self.put(root, name, data)
            if MAC:
                (root / APP / "Contents/Resources/link").symlink_to("same.txt")
                if not (root is self.next and launcher):
                    subprocess.run(["codesign", "--force", "--sign", "-", root / APP], check=True, capture_output=True)
        self.old_build = self.publish(self.root, "1.0.2")
        time.sleep(0.01)
        self.new_build = self.publish(self.next, "1.0.3")
        for name, data in {**PLAYERS, **FILM, "branding/scenes/1.8.9.jpg": LARGE}.items():
            self.put(self.root, name, data)
        self.put(self.root, "config/theme.json", b'{"sounds": false, "accent": "blue"}')
        (self.root / MODS / "ATWOff.jar").rename(self.root / MODS / "ATWOff.jar.disabled")
        self.before = files(self.root)

    def put(self, root, name, data):
        path = root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        if name in (LAUNCHER, GAME):
            path.chmod(0o755)

    def publish(self, root, version):
        """As small.py does for a package that was made."""
        self.public.mkdir(parents=True, exist_ok=True)
        place = self.public / "get" / CODE
        place.mkdir(parents=True, exist_ok=True)
        notes = self.public.parent / "known.json"
        known = json.loads(notes.read_text()) if notes.exists() else {}
        kept = small.version, small.news, small.inner, small.big
        with LOCK:
            small.version, small.inner, small.big = lambda: version, lambda: "v77" if self.nightly and version == "1.0.3" else version, lambda wanted: not self.nightly
            small.news = lambda wanted, short: ["The launcher updates itself", "One line more"]
            try:
                latest = small.updates(root, [path.relative_to(root).as_posix() for path in root.rglob("*") if path.is_symlink() or path.is_file()], self.public, WINDOWS, f"{self.server.address}get/{CODE}", "windows", known.get("latest", {}), self.nightly)
            finally:
                small.version, small.news, small.inner, small.big = kept
        notes.write_text(json.dumps({"latest": latest}))
        small.scripts(place, {"windows": {"latest": latest}}, f"{self.server.address}get/{CODE}", WINDOWS)
        return latest

    def start(self, drive="click", ends=30, until="", **more):
        environment = {**os.environ, "QT_QPA_PLATFORM": "offscreen", "ATW_DRIVE": drive, "ATW_DRIVE_ENDS": str(ends), "ATW_DRIVE_UNTIL": until, "ATW_NO_PREPARE": "1", "ATW_DESKTOP_ENTRY": "0", "ATW_TEST_HOME": str(self.root / "home"),
                       **{name: str(self.root / "home") for name in ("HOME", "USERPROFILE", "APPDATA", "LOCALAPPDATA")}, **{key: str(value) for key, value in more.items()}}
        return subprocess.Popen([str(self.root / LAUNCHER)], cwd=self.root, env=environment, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def notes(self):
        path = self.root / "update-notes.txt"
        return path.read_text("utf-8").splitlines() if path.exists() else []

    def told(self, words, count=1, within=30):
        """Waits until this was noted so often."""
        for _ in range(int(within * 20)):
            if sum(words in line for line in self.notes()) >= count:
                return True
            time.sleep(0.05)
        return False

    def quiet(self, within=30):
        """Until every launcher of it has ended."""
        for _ in range(int(within * 20)):
            notes = self.notes()
            # One that was stopped in the middle says nothing at its end.
            if notes and sum(" starts" in line for line in notes) <= sum(line.endswith(" ends") for line in notes) + self.stopped:
                return True
            time.sleep(0.05)
        return False

    def state(self):
        path = self.root / "update-files/state"
        return path.read_text().strip() if path.exists() else ""

    def is_new(self):
        """What is different from how it should be after the update; empty when all is well."""
        now, wanted = files(self.root), dict(self.before)
        for name, digest in files(self.next).items():
            wanted[name + ".disabled" if name.endswith("ATWOff.jar") else name] = digest
        wanted["branding/scenes/1.8.9.jpg"] = self.before["branding/scenes/1.8.9.jpg"]
        for name in ("gone.dll", f"{MODS}/ATWOld.jar"):
            del wanted[name]
        if MAC:
            del wanted[f"{APP}/Contents/Resources/old.txt"]
            if subprocess.run(["codesign", "--verify", "--strict", "--deep", self.root / APP], capture_output=True).returncode:
                return ["the signature"]
            if "quarantine" in subprocess.run(["xattr", "-r", self.root / APP], capture_output=True, text=True).stdout:
                return ["the mark of a download"]
        return self.differences(now, wanted)

    def is_old(self):
        return self.differences(files(self.root), self.before)

    @staticmethod
    def differences(now, wanted):
        # The launcher itself writes its settings when it closes, and a made-up home for the test.
        return sorted(name for name in {*now, *wanted} if now.get(name) != wanted.get(name) and not name.startswith("home/") and name not in ("config/settings.json", "config/theme.json"))


LOCK = threading.Lock()


class Publishing(unittest.TestCase):
    def test_the_same_files_are_no_update_and_others_are(self):
        with tempfile.TemporaryDirectory() as folder:
            package = Package(Path(folder))
            self.addCleanup(package.server.close)
            first, second = package.old_build, package.new_build
            self.assertGreater(second["build"], first["build"])
            self.assertEqual(second["build"], package.publish(package.next, "1.0.3")["build"])
            (package.next / "README.md").write_bytes(b"newest words")
            self.assertGreater(package.publish(package.next, "1.0.3")["build"], second["build"])
            latest = json.loads((package.public / "get" / CODE / "latest.json").read_text())["systems"]["windows"]
            self.assertEqual({"version", "inner", "news", "big", "build", "list"}, set(latest))
            # Who missed a big update still sees the scene when a small one came after it.
            self.assertEqual(second["build"], latest["big"])

    def test_the_news_are_short(self):
        for short in ("windows", "mac", "linux"):
            self.assertLessEqual(len(small.news(small.inner(), short)), 3)
        self.assertEqual([["a"], ["b"]], [small.news("1.0.0", short, "## 1.0.0\n- [windows] a\n- [mac linux] b\n") for short in ("windows", "linux")])
        for text in ("## 1.0.0\n", "## 1.0.0\n- " + "long " * 12, "## 1.0.1\n- other\n"):
            with self.assertRaises(SystemExit):
                small.news("1.0.0", "mac", text)
        self.assertEqual(["one"], small.news("1.0.0", "mac", "## 1.0.1\n- other\n\n## 1.0.0\n- one\n\n## 0.9\n- old\n"))
        self.assertEqual([True, False, False], [small.big(each, "## v5 big\n- one\n\n## v4\n- two\n") for each in ("v5", "v4", "v")])
        self.assertEqual(["one"], small.news("v5", "mac", "## v5 big\n- one\n\n## v4\n- two\n"))

    def test_a_name_no_launcher_takes_stops_the_publishing(self):
        for name, good in (("branding/profiles/Some body/newer/mods/a.json", True), ("versions/files.json", True), (f"{MODS}/A.jar", True), ("config/a", False), ("branding/profiles/What?:/a", False), ("branding/End./a", False)):
            self.assertEqual(good, small.allowed(name), name)

    def test_both_programs_know_the_same_folders_of_the_player(self):
        source = (HERE.parents[1] / "src/updater/updatefiles.cpp").read_text("utf-8")
        for name, wanted in (("kTheirs", update_copy.THEIRS), ("kOurs", update_copy.OURS)):
            listed = source.split(name + "[] = {")[1].split("}")[0]
            self.assertEqual(sorted(wanted), sorted(part.strip().strip('"') for part in listed.split(",")))


@unittest.skipUnless(PROGRAMS, "needs ATW_UPDATE_RUN")
class Updating(unittest.TestCase):
    """The parts run together, a few at a time; each test then only looks at its own."""

    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        cls.addClassCleanup(cls.temp.cleanup)
        wanted = [name for name in unittest.defaultTestLoader.getTestCaseNames(cls) if not ONLY or any(each in name for each in ONLY)]
        cls.pool = ThreadPoolExecutor(6)
        cls.jobs = {name: cls.pool.submit(getattr(cls, "do" + name[4:])) for name in wanted}

    @classmethod
    def package(cls, name, **more):
        folder = Path(cls.temp.name, name)
        folder.mkdir()
        return Package(folder, **more)

    def result(self):
        for problem, good in self.jobs[self._testMethodName].result(80):
            with self.subTest(problem):
                self.assertTrue(good, problem)

    # An update as it should go: one click, everything of the player as before, nothing left behind.
    @classmethod
    def do_a_click_makes_it_new(cls):
        p = cls.package("click")
        first = p.start(until="button Play")
        yield "the new launcher shows the news", p.told("button Play")
        yield "no numbers for players", not any(" numbers v" in line for line in p.notes())
        yield "the old one ended by itself", first.wait(10) == 0
        yield "the old files are cleaned up", p.quiet() and not p.state()
        yield "it closes", p.quiet()
        yield f"other files: {p.is_new()}", not p.is_new()
        left = [path.name for path in (p.root / "update-files").iterdir()]
        yield f"left: {left}", not left
        same = json.loads((p.public.parent / "known.json").read_text())
        yield "only what changed was asked for", len(p.server.asked) - 2 <= (12 if MAC else 9) and same
        told = json.dumps(p.server.headers)
        yield "no names were sent", "secret" not in told and os.environ.get("USERNAME", "?!") not in told

    # Our own copies have the scene for every update, with our count in both launchers. Players never see it.
    @classmethod
    def do_a_nightly_copy_shows_our_own_numbers(cls):
        p, tag = cls.package("nightly", nightly=True), re.search(r"LCQT_VERSION_TAG (v\d+)", (HERE.parents[1] / "CMakeLists.txt").read_text("utf-8"))[1]
        p.start(until="button Play")
        yield "the new launcher shows the news", p.told("button Play")
        yield "both say the numbers", p.told(f"numbers {tag} > v77", 2, 1)
        yield "it closes", p.quiet()
        yield f"other files: {p.is_new()}", not p.is_new()

    # The connection breaks again and again, and only the rest comes the next time.
    @classmethod
    def do_a_broken_download_goes_on(cls):
        p = cls.package("broken")
        p.server.broken = 5
        p.start(until="button Play")
        yield "it arrives", p.told("button Play", within=35)
        yield "the rest was asked for", p.server.ranges >= 2
        yield "it closes", p.quiet()
        yield f"other files: {p.is_new()}", not p.is_new()

    # What does not have its hash is never offered.
    @classmethod
    def do_a_wrong_hash_is_nothing(cls):
        p = cls.package("wrong")
        p.server.wrong = True
        p.start(ends=9)
        yield "it opens and closes", p.quiet(35)
        yield "it asked for something", len(p.server.asked) > 2
        yield "no sign", not p.told("sign", within=0.1)
        yield f"other files: {p.is_old()}", not p.is_old()

    @classmethod
    def do_a_full_disk_is_nothing(cls):
        p = cls.package("full")
        p.start(ends=4, ATW_TEST_ROOM=1000)
        yield "it opens and closes", p.quiet() and p.told("window", within=0.1)
        yield "no sign", not p.told("sign", within=0.1)
        yield f"other files: {p.is_old()}", not p.is_old()

    # Neither the first time nor when the update is here already.
    @classmethod
    def do_without_internet_nobody_hears_of_it(cls):
        p = cls.package("offline")
        p.server.close()
        p.start(ends=4)
        yield "it opens and closes", p.quiet() and p.told("window", within=0.1)
        yield "no sign", not p.told("sign", within=0.1)
        yield f"other files: {p.is_old()}", not p.is_old()

    @classmethod
    def do_an_update_that_is_here_needs_no_internet(cls):
        p = cls.package("later")
        p.start(drive="look", until="sign")
        yield "it is offered", p.told("sign") and p.quiet()
        yield f"nothing happens unasked: {p.is_old()}", not p.is_old()
        p.server.close()
        p.start(until="button Play")
        yield "it is made", p.told("button Play") and p.quiet()
        yield f"other files: {p.is_new()}", not p.is_new()

    # The power goes after each of the steps. The next start finishes it, and there is always a launcher to start.
    @classmethod
    def do_the_power_goes(cls):
        parts = [cls.package(f"power{number}") for number in range(5)]
        with ThreadPoolExecutor(5) as each:
            for answers in each.map(cls.one_stop, parts, (1, 4, 9, 14, 15)):
                yield from answers

    @staticmethod
    def one_stop(p, stop):
        first = p.start(ATW_SWAP_STOPS=stop)
        code = first.wait(40)
        p.stopped = 1
        answers = [(f"{stop}: it stopped, code {code}", code == 9), (f"{stop}: in the middle", p.state() == "swapping"), (f"{stop}: a launcher is there", (p.root / LAUNCHER).is_file())]
        p.start(until="button Play")
        answers += [(f"{stop}: the news come", p.told("button Play")), (f"{stop}: it closes", p.quiet())]
        return answers + [(f"{stop}: other files: {p.is_new()}", not p.is_new())]

    # The new launcher is no program, or one that ends at once. The old one is there again, and says so.
    @classmethod
    def do_a_new_one_that_does_not_start(cls):
        ends = Path(os.environ["SystemRoot"], "System32/hostname.exe").read_bytes() if WINDOWS else b"#!/bin/sh\nexit 0\n"
        for name, launcher in (("noprogram", b"no program" * 999), ("ends", ends)):
            p = cls.package(name, launcher=launcher)
            p.start(until="button Try again")
            yield f"{name}: it says so", p.told("button Try again: The update did not start", within=25)
            yield f"{name}: other files: {p.is_old()}", not p.is_old() and p.quiet()
            p.start(ends=3)
            yield f"{name}: the old one still starts", p.told("window", 2) and p.quiet()
            yield f"{name}: and offers it no more", p.told("sign") and not p.told("sign", 2, 0.1)

    # The computer went off after the change, and then the new launcher ended before its window came.
    @classmethod
    def do_the_next_start_goes_back(cls):
        p = cls.package("tried")
        p.start(ATW_SWAP_STOPS=4).wait(40)
        p.stopped = 1
        p.start(drive="look", until="button Not now")
        yield "it is finished", p.told("button Play") and p.quiet()
        yield f"other files: {p.is_new()}", not p.is_new()
        (p.root / "update-files/state").write_text("tried")
        p.start(drive="look", ends=2)
        yield "the old one is started", p.told("window", 3) and p.quiet()
        yield f"other files: {p.is_old()}", not p.is_old()

    # Nothing is touched while the game runs, and nobody has to click again after it.
    @classmethod
    def do_the_game_comes_first(cls):
        p = cls.package("game")
        p.put(p.root, "game.txt", b"60000\n")
        p.before = files(p.root)
        game = subprocess.Popen([str(p.root / GAME)], cwd=p.root)
        time.sleep(0.5)
        running = game.poll() is None
        p.start(until="button Play")
        waits = p.told("says Just a moment")
        time.sleep(1.5)
        yield f"it waits: {p.is_old()}", running and waits and not p.is_old()
        game.kill()
        game.wait()
        yield "then it goes on by itself", p.told("button Play") and p.quiet()
        yield f"other files: {p.is_new()}", not p.is_new()

    @classmethod
    def do_not_now_leaves_everything(cls):
        p = cls.package("notnow", launcher=b"no program" * 999)
        p.start(drive="click,later", ends=9)
        yield "it is offered and fails", p.told("button Not now", within=25) and p.quiet()
        yield f"other files: {p.is_old()}", not p.is_old()


for _name in [name for name in vars(Updating) if name.startswith("do_")]:
    setattr(Updating, "test" + _name[2:], lambda self: self.result())
    # A thread runs all of it, and the test reads the answers.
    _all = vars(Updating)[_name].__func__
    setattr(Updating, _name, classmethod(lambda cls, _all=_all: list(_all(cls))))
ONLY = [argument for argument in sys.argv[1:] if not argument.startswith("-")]

if __name__ == "__main__":
    names = [f"{group}.{name}" for group, kind in (("Publishing", Publishing), ("Updating", Updating)) for name in unittest.defaultTestLoader.getTestCaseNames(kind) if not ONLY or any(each in name for each in ONLY)]
    unittest.main(argv=[sys.argv[0], *names], verbosity=2)
