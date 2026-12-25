"""One short game that tells whether shader packs work here: it plays itself, takes the game's own pictures, counts frames and ends.

python3 try_packs.py try.json [PLAN]       PLAN: places (the usual one), cost, scale, smaller, auto, setting, words, compare, medium, packs, stress, plain, launcher; docs/METAL.md

No made-up mouse or keys: the test driver in our mod (modern/build.py --test) does the steps. Whatever happens, the game is closed
after four minutes, or "limit" seconds in try.json, by a second process of its own, so it also ends when this one is stopped. try.json says how the game starts:
java, args, cwd, env, world (copied into the game before each run; without it a new one is made), game (its folder, with the pack in shaderpacks, no servers), steps
(the driver's file), own (also Pure Metal's own Medium at the end) and, on a Mac, front (a program that brings the window of a process
to the front). To start through the launcher java is atw-launch, and log its logs/launcher/renderer.log.
Everything worth reading is in a new folder results-TIME beside try.json; summary.txt first.
"""
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import time
import uuid
import zipfile
from pathlib import Path

LIMIT = 236
PACK = "ComplementaryReimagined_r5.10.1.zip"
OTHERS = {"unbound": ("ComplementaryUnbound_r5.10.1.zip", "MEDIUM"), "bsl": ("BSL_v10.1.10.zip", "MEDIUM"), "makeup": ("MakeUp-UltraFast-9.6b.zip", "shadowless_medium"), "mellow": ("Mellow v3.5.1.zip", "FANCY")}
LOOKS = {"mellow": ("Mellow v3.5.1.zip", ("FAST", "FANCY", "FABULOUS")), "makeup": ("MakeUp-UltraFast-9.6b.zip", ("shadowless_low", "shadowless_medium", "high")), "reimagined": (PACK, ("LOW", "MEDIUM", "HIGH")),
         "unbound": ("ComplementaryUnbound_r5.10.1.zip", ("LOW", "MEDIUM", "HIGH")), "bsl": ("BSL_v10.1.10.zip", ("LOW", "MEDIUM", "HIGH"))}
SPIN = 7
# Places in the one world it is made for: a beach with trees and the sea to the south, and over that sea.
LAND, WATER = ("168.5 64 214.5", "0 5"), ("168.5 69 236.5", "0 14")
CLEAN = re.compile(r"(--accessToken[\"\s,]+|Session ID is |token[\"=: ]+)[^\s\"),]+", re.I)


def alive(process):
    return process.poll() is None


def end(pid):
    if os.name == "nt":
        subprocess.run(["taskkill", "/F", "/T", "/PID", str(pid)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    else:
        try:
            os.killpg(pid, signal.SIGKILL)
        except OSError:
            pass


def guard(pid, until):
    """The second process: waits for the end of the time, or of the game."""
    while time.time() < until:
        time.sleep(1)
        try:
            os.kill(pid, 0) if os.name != "nt" else None
        except OSError:
            return
    end(pid)


def profile(pack, name):
    """A pack's own Low, Medium or High as the lines Iris reads, as ShaderFiles::setProfile writes them."""
    with zipfile.ZipFile(pack) as files:
        text = files.read(next(n for n in files.namelist() if n.endswith("shaders/shaders.properties"))).decode("utf-8", "replace")
    text = re.sub(r"\\\r?\n\s*", "", text)
    profiles = dict(re.findall(r"(?m)^\s*profile\.(\w+)\s*=\s*(.*?)\s*$", text))
    values = {}

    def add(which):
        for word in profiles[which].split():
            if word.startswith("profile."):
                add(word[8:])
            elif word.startswith("!"):
                values[word[1:]] = "false"
            elif "=" in word or ":" in word:
                key, value = re.split("[=:]", word, maxsplit=1)
                values[key] = value
            else:
                values[word] = "true"
    add(name)
    return "".join(f"{key}={value}\n" for key, value in values.items())


class Run:
    def __init__(self, about, folder):
        self.about, self.folder, self.began, self.done = about, folder, time.time(), set()
        self.limit = about.get("limit", LIMIT)
        self.game, self.steps = Path(about["game"]), Path(about["steps"])
        self.log = Path(about.get("log", folder / "game.log"))
        self.log.unlink(missing_ok=True)
        self.summary = open(folder / "summary.txt", "w", encoding="utf-8", buffering=1)
        self.steps.parent.mkdir(parents=True, exist_ok=True)
        self.steps.unlink(missing_ok=True)
        for old in (self.game / "screenshots").glob("try-*.png"):
            old.unlink()
        # The same start every time: the world as it came, no pack.
        if about.get("world"):
            shutil.rmtree(self.game / "saves", ignore_errors=True)
            shutil.copytree(about["world"], self.game / "saves/try")
        (self.game / "config").mkdir(exist_ok=True)
        (self.game / "config/iris.properties").write_text("enableShaders=false\ndisableUpdateMessage=true\nshaderPack=\n")
        env = {**os.environ, **about.get("env", {})}
        self.process = subprocess.Popen([about["java"], *about["args"]], cwd=about["cwd"], env=env, stdout=open(folder / ("launcher.log" if "log" in about else "game.log"), "w"), stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, start_new_session=True)
        apart = {"creationflags": 0x00000208} if os.name == "nt" else {"start_new_session": True}
        self.guard = subprocess.Popen([sys.executable, str(Path(__file__).resolve()), "--guard", str(self.process.pid), str(self.began + self.limit)], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, **apart)

    def left(self):
        return self.began + self.limit - 6 - time.time()

    def say(self, words):
        line = f"{time.time() - self.began:6.1f}  {words}"
        print(line, flush=True)
        self.summary.write(line + "\n")

    def text(self, since=0):
        if not self.log.exists():
            return ""
        with open(self.log, "rb") as file:
            file.seek(since)
            return file.read().decode("utf-8", "replace")

    def wait(self, words, since, seconds):
        until = time.time() + min(seconds, max(0, self.left()))
        while time.time() < until and alive(self.process):
            if words in self.text(since):
                return True
            time.sleep(0.1)
        return words in self.text(since)

    def do(self, steps, seconds=30):
        """Gives the driver steps and waits for its answer. What it says goes into the summary."""
        if not alive(self.process) or self.left() <= 0:
            return False
        mark, since = uuid.uuid4().hex[:8], self.log.stat().st_size
        part = self.steps.with_suffix(".part")
        part.write_text("\n".join([s.strip() for s in steps.split(";") if s.strip()] + ["mark " + mark]) + "\n")
        part.replace(self.steps)
        good = self.wait("MARK " + mark, since, seconds)
        for line in self.text(since).splitlines():
            found = re.search(r"\[ATWTEST\] (?!MARK|WATCH)(.*)", line)
            if found:
                self.say("    " + found[1][:260])
            elif re.search(r"\[ATW\].*(does not|did not|not work)|Failed to (compile|load|reload|create).*(shader|pack|pipeline)|(shader|pipeline).*(compilation failed|failed to)", line, re.I):
                self.say("  ! " + CLEAN.sub(r"\1<removed>", line)[-300:])
        if not good:
            # Nothing after a game that no longer answers is worth waiting for.
            self.limit = 0
            self.say("  ! no answer to: " + steps[:120] + ("" if alive(self.process) else f"  (the game ended with {self.process.poll()})"))
        return good

    def look(self, name, before, wait=50):
        """A look that goes wrong is written down, and the next one gets its turn."""
        try:
            self.one(name, before, wait)
        except Exception as error:
            self.say(f"  ! {name} failed: {error!r}")

    def one(self, name, before, wait):
        """One look: load it, some seconds of turning with every frame counted, then a picture."""
        if self.left() < 22:
            self.say(f"{name}: no time left")
            return
        self.say(name)
        self.do(f"{before}; wait {wait}; pack; bench {name} {SPIN} spin; wait {SPIN * 20 + 10}", 45)
        self.do(f"look {(WATER if name.endswith('water') else LAND)[1]}; wait 12; snap try-{name}; wait 8", 20)

    def play(self, plan):
        if not self.wait("[ATWTEST] ready", 0, self.about.get("start", 100)):
            self.say("  ! the menu never came")
            return
        self.say("menu")
        self.front()
        if not self.do("enter; wait 20", 60):
            return
        packs = self.game / "shaderpacks"
        place = f"server tp @a {LAND[0]}; arrive {LAND[0]}; " if self.about.get("world") else ""
        self.do("unlimit; server gamerule advance_time false; server gamerule advance_weather false; server weather clear; server time set 2500; server gamemode creative @a; close;"
                f"{place}look {LAND[1]}; settle 8; chams on; invis on", 40)
        # One within reach for the mark where to click, one further away, one nobody sees.
        self.do("fake Near 1.2 0 2.4; fake Rival 3 0 9; fake Ghost -3 0 7 invisible; wait 10; state; pack", 15)
        self.look("off", "wait 1", 5)
        getattr(self, plan)(packs)
        self.do("quit", 5)

    def front(self):
        """A covered window on a Mac gets no more frames than the screen shows. This only activates the game's own window."""
        if self.about.get("front"):
            told = subprocess.run([self.about["front"], str(self.process.pid)], capture_output=True, text=True, timeout=10)
            self.say("    window: " + (told.stdout + told.stderr).strip()[:200])

    def memory(self, when):
        """All of the process, on a Mac with what it holds on the graphics chip, and Java's part."""
        pid = str(self.process.pid)
        if "log" in self.about:
            pid = (subprocess.run(["pgrep", "-n", "-f", str(self.game.parents[2]) + "/runtime/"], capture_output=True, text=True).stdout.split() or [pid])[0]
        whole = "?"
        if sys.platform == "darwin":
            told = subprocess.run(["footprint", pid], capture_output=True, text=True, timeout=30).stdout
            found = re.search(r"Footprint: ([\d.]+ \w+)", told)
            whole = found[1] if found else told[:80]
        self.say(f"    memory {when}: {whole}")
        self.do("heap", 15)

    def packs(self, packs):
        """The other four, Nether and End with the main one, and what players do with the window and the packs."""
        for name, (file, level) in OTHERS.items():
            if (packs / file).exists():
                (packs / (file + ".txt")).write_text(profile(packs / file, level))
                self.look(name, f"shader {file}")
        (packs / (PACK + ".txt")).write_text(profile(packs / PACK, "MEDIUM"))
        self.look("medium", f"shader {PACK}")
        self.memory("with the main pack")
        for name, step in (("reloaded", "loadpacks; wait 100"), ("small", "size 900 560; wait 30; window"), ("large", "size 1500 850; wait 30; window"), ("fullscreen", "full on; wait 60; window"), ("window-again", "full off; wait 60; window")):
            if self.left() > 60:
                self.do(f"{step}; pack; snap try-{name}; wait 8", 40)
        self.do("server gamemode spectator @a")
        for name, where in (("nether", "the_nether"), ("end", "the_end")):
            if self.left() > 25:
                self.say(name)
                self.do(f"server execute in minecraft:{where} as @p run tp @s 60 75 0 90 10; wait 100; settle 6; pack; bench {name} 5 spin; wait 110; look 90 10; wait 10; snap try-{name}; wait 8", 60)
        self.memory("at the end")

    def stress(self, packs):
        """As long as there is time: flying over new ground, back, the pack built again. What it holds must not grow from round to round."""
        (packs / (PACK + ".txt")).write_text(profile(packs / PACK, "LOW"))
        self.look("low", f"shader {PACK}")
        self.memory("at first")
        turn = 0
        while self.left() > 50 and alive(self.process):
            turn += 1
            self.do(f"server gamemode spectator @a; server tp @a 168 110 214; wait 10; look -90 20; bench flight{turn} 20 fly; wait 410; server tp @a {LAND[0]}; look {LAND[1]}; wait 20; shader {PACK}; wait 60; pack", 60)
            self.memory(f"after round {turn}")
        self.do("snap try-after; wait 8")

    def launcher(self, packs):
        """What a player does: started by the launcher, the look chosen as on the Shaders page."""
        self.do("tab 3; wait 80; looks; snap try-page; wait 8; pick reimagined; wait 260; looks; snap try-page-chosen; wait 8; close; wait 10", 60)
        self.look("chosen", "wait 1", 5)
        self.memory("with the look")
        self.do("tab 3; wait 40; pick mellow; wait 160; looks; close; wait 30; pack; snap try-second; wait 8", 60)

    def plain(self, packs):
        """No pack: what a build costs those who never use one. Three times the same turn, once everything is built."""
        self.do("settle 20; wait 40", 40)
        for turn in range(1, 4):
            self.front()
            self.do(f"bench plain{turn} 10 spin; wait 210", 30)
        self.memory("without a pack")

    def medium(self, packs):
        """The places with Medium alone, for a renderer that does not survive a change of the pack."""
        (packs / (PACK + ".txt")).write_text(profile(packs / PACK, "MEDIUM"))
        self.look("medium", f"shader {PACK}")
        self.look("medium-night", "server time set 18000", 30)
        self.look("medium-water", f"server time set 2500; server gamemode spectator @a; server tp @a {WATER[0]}; wait 20; settle 6", 10)

    def cost(self, packs):
        """Every look and level: frames, and on Vulkan the chip's time for each pass. "only" in try.json names some of them, "size" the window."""
        only = self.about.get("only")
        self.do((f"size {self.about['size']}; wait 30; " if "size" in self.about else "") + ("offscreen on; " if self.about.get("offscreen") else "") + "window; settle 10", 30)
        for look, (file, levels) in LOOKS.items():
            for word, level in zip(("low", "medium", "high"), levels):
                name = f"{look}-{word}"
                if only and name not in only or not (packs / file).exists() or self.left() < 14:
                    continue
                (packs / (file + ".txt")).write_text(profile(packs / file, level))
                self.say(name)
                seconds = self.about.get("seconds", SPIN)
                self.do(f"shader {file}; wait {self.about.get('warm', 60)}; pack", 60)
                self.do(f"bench {name} {seconds} {self.about.get('motion', 'spin')} {self.about.get('timer', 'gpu')}; wait {seconds * 20 + 4}; look {LAND[1]}", 60)

    def scale(self, packs):
        """The world drawn smaller and scaled up, against full size, and the same pictures of each. "sizes": percent of each side, with the scaler and sharpening."""
        name = self.about.get("only", ["reimagined-medium"])[0]
        look, word = name.rsplit("-", 1)
        file, levels = LOOKS[look]
        (packs / (file + ".txt")).write_text(profile(packs / file, levels[("low", "medium", "high").index(word)]))
        self.do((f"size {self.about['size']}; wait 20; " if "size" in self.about else "") + f"window; shader {file}; wait 60; settle 5; pack", 60)
        for size in self.about.get("sizes", ["100", "67 METALFX LOW", "50 METALFX LOW", "50 METALFX LOW", "67 METALFX LOW", "100"]):
            tag = f"{word}-{size.replace(' ', '-')}"
            again = tag in self.done
            self.done.add(tag)
            self.do(f"worldscale {size}; wait 20; bench {tag}{'-again' if again else ''} 5 spin {self.about.get('timer', '')}; wait 104", 40)
            if self.about.get("nopictures"):
                continue
            for place, (at, way) in {"beach": LAND, "trees": ("168.5 64 214.5", "60 -4")}.items() if not again else ():
                self.do(f"look {way}; wait 14; snap try-{tag}-{place}; wait 8", 20)
            self.do(f"look {LAND[1]}", 10)

    def smaller(self, packs):
        """Night, water and the Nether at each of "sizes", from the same spot: whether a smaller world still looks right there."""
        name = self.about.get("only", ["reimagined-medium"])[0]
        look, word = name.rsplit("-", 1)
        file, levels = LOOKS[look]
        (packs / (file + ".txt")).write_text(profile(packs / file, levels[("low", "medium", "high").index(word)]))
        self.do((f"size {self.about['size']}; wait 20; " if "size" in self.about else "") + f"window; shader {file}; wait 60; settle 5; pack", 60)
        nether = "server time set 2500; server execute in minecraft:the_nether as @p run tp @s 60 75 0 90 10; wait 100; settle 6; look 90 10"
        for place, there in (("day", f"look {LAND[1]}"), ("night", "server time set 18000; wait 30"),
                             ("water", f"server time set 2500; server gamemode spectator @a; server tp @a {WATER[0]}; look {WATER[1]}; wait 20; settle 6"), ("nether", nether)):
            self.do(there, 40)
            for size in self.about.get("sizes", ["100", "67 BILINEAR LOW"]):
                self.do(f"worldscale {size}; wait 24; snap try-{word}-{place}-{size.split()[0]}; wait 8", 20)

    def auto(self, packs):
        """The size the renderer picks by itself, look by look: what it is after a while, and the frames then."""
        self.do((f"size {self.about['size']}; wait 20; " if "size" in self.about else "") + "window; worldscale", 30)
        for name in self.about.get("only", ["reimagined-low", "reimagined-medium"]):
            look, word = name.rsplit("-", 1)
            file, levels = LOOKS[look]
            (packs / (file + ".txt")).write_text(profile(packs / file, levels[("low", "medium", "high").index(word)]))
            self.do(f"shader {file}; wait 60; worldscale; look {LAND[1]}; bench {name}-first 14 sweep; wait 284; worldscale; bench {name}-then 8 spin; wait 164; worldscale", 70)
        self.do("shader off; wait 30; worldscale; bench off-again 4 spin; wait 84; worldscale", 40)

    def setting(self, packs):
        """The switch "Shaders at full size" on the Settings page, and what it does to the size."""
        file, levels = LOOKS["reimagined"]
        (packs / (file + ".txt")).write_text(profile(packs / file, levels[1]))
        self.do((f"size {self.about['size']}; wait 20; " if "size" in self.about else "") + f"shader {file}; wait 60; look {LAND[1]}; wait 200; worldscale", 60)
        self.do(f"tab {self.about.get('tab', 1)}; wait 20; group Performance; wait 20; snap try-setting-off; wait 8; set atw.shaders.full flip; wait 20; snap try-setting-on; wait 8; close; wait 60; worldscale", 40)
        self.do("set atw.shaders.full flip; wait 240; worldscale", 40)

    def compare(self, packs):
        """One switch of the driver, off and on in turns with the chip's times, and the same pictures of both. "switch" names it, "scale" the size of the world."""
        name, switch = self.about.get("only", ["reimagined-medium"])[0], self.about["switch"]
        look, word = name.rsplit("-", 1)
        file, levels = LOOKS[look]
        (packs / (file + ".txt")).write_text(profile(packs / file, levels[("low", "medium", "high").index(word)]))
        self.do((f"size {self.about['size']}; wait 20; " if "size" in self.about else "") + f"window; shader {file}; wait 60; settle 5; pack" + (f"; worldscale {self.about['scale']}" if "scale" in self.about else ""), 60)
        for turn, way in enumerate(self.about.get("turns", ["off", "on", "on", "off"])):
            self.do(f"{switch} {way}; look {LAND[1]}; wait 14; bench {switch}-{way}{turn} 5 spin {self.about.get('timer', '')}; wait 104", 40)
        for time in () if self.about.get("nopictures") else (2500, 6000, 11500):
            for way in ("off", "on"):
                self.do(f"{switch} {way}; server time set {time}; look {self.about.get('view', '60 20')}; wait 24; snap try-{switch}-{way}-{time}; wait 8", 30)

    def words(self, packs):
        """Names, a sign, floating words and outlines, by the pack and at full size, and films of small movements for shimmer. "only", "sizes", "films"."""
        # In another world than the one it is made for, everything stands on a floor of its own, that much higher.
        higher = self.about.get("higher", 0)
        land = f"168.5 {64 + higher} 214.5"

        def raised(steps):
            return re.sub(r"(setblock|fill|text_display|minecraft:text_display) (\S+) ([\d.]+) (\S+)( \S+ [\d]+ \S+)?", lambda m: f"{m[1]} {m[2]} {float(m[3]) + higher:g} {m[4]}" + (" {} {} {}".format(m[5].split()[0], int(m[5].split()[1]) + higher, m[5].split()[2]) if m[5] and m[1] == "fill" else m[5] or ""), steps)
        if higher:
            self.do(raised("server fill 150 63 200 186 63 246 minecraft:sandstone; server fill 163 62 235 176 63 244 minecraft:water; wait 10") + f"; server tp @a {land}; arrive {land}; look 0 5; settle 8; fake Closer 1.2 0 2.4; fake Farther 3 0 9; wait 10", 40)
        self.do(raised("""server setblock 167 64 219 minecraft:oak_sign[rotation=8]{front_text:{messages:["One sign","with small","words on it","64 blocks"]}}; server setblock 170 64 220 minecraft:glass; server fill 171 64 221 173 66 221 minecraft:stone;"""
                """server summon minecraft:text_display 169.6 66.5 221 {text:"Floating words",billboard:"center"}; server summon minecraft:text_display 172 65.4 223 {text:"Behind the wall, never seen",billboard:"center"}; server summon minecraft:text_display 167.3 64.35 216.0 {text:"Behind the hand",billboard:"center"}; server summon minecraft:text_display 167.5 63.2 238 {text:"Behind and in water",billboard:"center"}"""), 20)
        self.do((f"size {self.about['size']}; wait 20; " if "size" in self.about else "") + f"window", 30)
        # Without a pack first: what is missing there is no fault of the words.
        self.do("look 0 8; wait 30; snap try-words-nopack; wait 8", 20)
        many = len(self.about.get("only", [1]))
        for name in self.about.get("only", ["reimagined-medium"]):
            look, word = name.rsplit("-", 1)
            file, levels = LOOKS[look]
            (packs / (file + ".txt")).write_text(profile(packs / file, levels[("low", "medium", "high").index(word)]))
            self.do(f"shader {file}; wait 60; settle 5; pack", 60)
            for size in self.about.get("sizes", ["100 BILINEAR LOW pack", "100 BILINEAR LOW full", "67 BILINEAR LOW full"]):
                *scale, way = size.split()
                tag = f"{scale[0]}-{way}" if many < 2 else f"{look}-{scale[0]}-{way}"
                self.do((f"worldscale {' '.join(scale)}; " if self.about.get("metal", True) else "") + f"fullwords {'on' if way == 'full' else 'off'}; look 0 8; wait 24; snap try-words-{tag}; wait 8", 30)
                if self.about.get("night"):
                    self.do(f"server time set 18000; wait 24; snap try-words-{tag}-night; wait 8; server time set 2500; wait 10", 30)
                for motion, view in (("turn", "60 -4"), ("walk", "60 -4")) if tag in self.about.get("films", ["100-full", "67-full"]) else ():
                    self.do(f"server tp @a {land}; look {view}; wait 16; film {motion}-{tag} 48 {motion} 1500 420 900 640; wait 5; server tp @a {land}; arrive {land}", 60)

    def places(self, packs):
        for level in ("LOW", "MEDIUM"):
            (packs / (PACK + ".txt")).write_text(profile(packs / PACK, level))
            # The same pack once more reads the new file. Off in between would build everything twice.
            self.look(level.lower(), f"shader {PACK}")
        self.look("medium-night", "server time set 18000", 30)
        self.look("medium-water", f"server time set 2500; server gamemode spectator @a; server tp @a {WATER[0]}; wait 20; settle 6", 10)
        if self.about.get("own"):
            self.look("puremetal-medium", f"shader off; server tp @a {LAND[0]}; server gamemode creative @a; ownlook MEDIUM; wait 20; settle 6", 40)

    def finish(self):
        if alive(self.process):
            self.do("quit", 5)
        for _ in range(60):
            if not alive(self.process):
                break
            time.sleep(0.1)
        self.say(f"the game {'had to be closed' if alive(self.process) else 'closed by itself, ' + str(self.process.poll())}")
        end(self.process.pid)
        if (self.game / "screenshots/film").exists():
            shutil.move(self.game / "screenshots/film", self.folder / "film")
        for picture in (self.game / "screenshots").glob("try-*.png"):
            shutil.copy(picture, self.folder)
        for pattern in ("logs/latest.log", "crash-reports/*", "hs_err*", "config/puremetal.properties", "config/iris.properties", "options.txt"):
            for file in self.game.glob(pattern):
                if file.is_file() and file.stat().st_mtime > self.began - 1:
                    shutil.copy(file, self.folder)
        for file in Path(self.about["cwd"]).glob("hs_err*"):
            if file.stat().st_mtime > self.began:
                shutil.copy(file, self.folder)
        if "log" in self.about:
            shutil.copy(self.log, self.folder / "game.log")
            shutil.copy(self.log.with_name("main.log"), self.folder)
        for file in self.folder.glob("*.log"):
            file.write_text(CLEAN.sub(r"\1<removed>", file.read_text("utf-8", "replace")), "utf-8")
        whole = (self.folder / "game.log").read_text("utf-8", "replace")
        self.say("What the renderer and Iris said:")
        seen = set()
        for line in whole.splitlines():
            if re.search(r"Using graphics backend|Pure Metal|\bIris\b|iris\]|Metal (shader|entry|render|compute)", line) and "ATWTEST" not in line and line[-120:] not in seen and len(seen) < 60:
                seen.add(line[-120:])
                self.summary.write("  " + line[:300] + "\n")
        pictures = sorted(p.name for p in self.folder.glob("try-*.png"))
        self.say(f"{len(pictures)} pictures: {', '.join(pictures)}")
        self.say(f"done, all in {self.folder}")


def main():
    if sys.argv[1] == "--guard":
        guard(int(sys.argv[2]), float(sys.argv[3]))
        return
    about = Path(sys.argv[1]).resolve()
    folder = about.parent / time.strftime("results-%H%M%S")
    folder.mkdir()
    run = Run(json.loads(about.read_text("utf-8")), folder)
    try:
        run.play(sys.argv[2] if len(sys.argv) > 2 else "places")
    except Exception as error:
        run.say(f"  ! this script failed: {error!r}")
    finally:
        run.finish()


if __name__ == "__main__":
    main()
