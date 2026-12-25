# Fast starts

Why ATW starts quickly, where the caches are, how to look for a fault in them, and how to measure a change. What was tried before is in [SPEED_LOG.md](SPEED_LOG.md):
read it before you try something. Ideas that are left are in [PERFORMANCE.md](PERFORMANCE.md#ideas-left).

Without our part Lunar reads, renames and patches about 50,000 classes at every start. We keep the finished ones, and later starts only load them.

## The pieces

`modern/start/` holds the code, `modern/build.py` makes `ATW-start.jar` of it. `Patch` puts the calls to it into the package's own copy of Lunar. `cache` below is
`data/lunar/offline/multiver/cache`, for 1.8.9 `data/home/.lunarclient/offline/multiver/cache`. It can always be deleted.

| Piece | What it does | Where it is kept |
| --- | --- | --- |
| Class cache, `ClassCache` | keeps the game's classes with all mixins applied | `cache/<version>/<key>`, 45 to 75 MB, the three used last |
| Lambdas, `Lambdas` | Java makes a class for each of about 18,000 lambdas in a start; the plain ones are kept as ordinary classes | in the class cache |
| Loading ahead | up to six threads load the classes of the last start in their order while the game starts on its own thread. Nothing of a class runs there | |
| Java's class archive, `Archive` and `src/launch/classarchive.*` | after the game has closed an idle-priority Java stores the classes already read and checked. Java refuses an archive that does not match | `cache/atw-jvm/<version>`, 170 to 260 MB |
| 1.8.9, `Classic` | keeps what Lunar's own cache leaves out, and what a world needs later as long as the game runs | `cache/atw-store` |

- **Why not Lunar's cache alone:** with Fabric mods it stops before the mixins, because a mod's mixin plugin may answer differently next time. Ours records the
  answers and asks the plugins again at the next start. One other answer throws the cache away.
- The key is what is in Lunar's jars and the mods, not where they are. So a change in the mods folder makes a new cache.
- The archive is made after the first start and once more after the second with the same mods.
- 1.8.9: Weave turned Lunar's class cache off, and its folder had a new name every time; `Patch --classic` repairs both. Lunar's models of cosmetics are looked for
  only when `textures/assets/lunar/cosmetics/models` is there (`Models.cosmetics`), which saves 1,302 failed looks.
- 1.8.9 takes its class path in the order of the jars' dates, and its cache fits one order. Copy packages so that dates stay.

Outside the caches: the window of 1.8.9 is made once, full screen (`FullScreenHook`), and does not wait for Windows to ask for its icon (`IconHook`). Pictures and
title of our menus are prepared on other threads (`Pictures`, `Wordmark`), and `TextureReadHook` reads 1.8.9's pictures fast. On newer versions `Early`
(`-Datw.early=false` switches it off) moves Minecraft's test crash report to another thread and spares a second set-up of the window's surface.

## Patch

```powershell
java -cp ATW-start.jar com.atw.start.Patch data/lunar/offline/multiver                        # every version but 1.8.9
java -cp ATW-start.jar com.atw.start.Patch --classic data/home/.lunarclient/offline/multiver  # 1.8.9
```

`Setup` runs it on the player's computer after a download, `package.py` for 1.8.9. It has to come after the branding. Any Java from 17 on will do.

- Lunar's names change with every build, so each place is found by what it does. A place that is missing or there twice ends it with exit code 1 and the name of the
  place, and then no file has changed. A second run changes nothing.
- It also does what has nothing to do with speed: ATW's version line, the servers Lunar adds to the list, [the minimap](MAP.md#one-minimap) and [which of Lunar's
  pages may open](BRANDING.md#lunars-look-never-shows). The lists of places are at the top of `Patch.java`.

## Before the first start

After a download, an update or a change of the mods the launcher runs `atw-launch --prepare VERSION` behind everything else (`src/launch/preparation.*`). It is the
game's Java without a window: it loads the classes a start needs, finishes the rest on every core, writes the class cache and ends. Then it makes Java's archive. The
first start of 26.4.1 then takes 12 s instead of 30 to 50.

- **The names of the classes** come from `versions/starts/<version>.txt.gz`. `scripts/versions/classlists.py MODS PACKAGE...` makes these lists from caches of real
  starts, and `package.py` and `server.py` take them from `MODS/starts`. An old list does no harm. Make them again when Lunar's build or our mods changed much.
  The list of 1.8.9 only grows, because one session shows the menus and another a server. Before a release play a prepared package through [the lobby](LOBBY.md) and ask
  `classlists.py --check MODS PACKAGE`; if it names classes, run it without `--check`, which adds them.
- **Play those starts into a world**, with the mouse, our pages, animals and players, for a minute. The first class a cache lacks makes Lunar set up its whole
  renaming on the thread that draws: a standstill of one to three seconds on a weak laptop. `atw-late.txt` beside the cache notes what came after the menu.
- **The loading is on one thread.** With several, Mixin's lock and a class's lock stopped each other for good in one of four runs, and while Mixin sets itself up a
  class from another thread would be kept without the mods' changes.
- It first puts in, gets and holds back the same mods as a start does (`settle`, with `SpeedMods`). The key of the cache names every mod, so with one more or less it is made for nothing: the first start
  says "Class cache: recording" in `renderer.log` and takes two to three times as long. That line after a finished preparation is a fault.
- One that makes no progress for two minutes writes its threads into `prepare.log` and is tried once more with one thread for everything.
- The stamp in `data/lunar/atw-store/prepared` says for which files it was done. LAUNCH waits for a running one up to 90 s and gives it normal priority on Windows.
- `ATW_NO_PREPARE=1` switches it off.

`python scripts/versions/starts.py TRIED PACKAGE` copies the caches of a tried copy into a full package, so that even the first start there is fast. Its first lines
say how to try the copy. `--only-classic` takes 1.8.9 alone. Caches of 1.8.9 from Windows do not fit the Mac and Linux, which find another key. They hold Minecraft's
classes: for private packages only.

## When a start goes wrong

If a plugin answers differently or a cached start ends early, the cache goes, the game leaves with exit code 77 and the launcher starts it once more. That start
records a new cache. After three such starts in a row the mods are left to Lunar's own cache. The notes are in `cache/atw-starts`.

To look for a fault without all this, add to the Java arguments and delete the version's folder in `cache`:

- `-Datw.classCache=false`: no class cache
- `-Datw.classCache.lambdas=false`: only the lambdas stay as they were

`ichor-boot.log` stays empty: Lunar wrote every line twice.

## Measure a start

1. Time from the click until the menu can be seen. The loading window writes these seconds into `data/tmp/launch-show/whole-VERSION` after each start. Lunar's own "started" in the log comes one to
   two seconds earlier. Lines with `[ATW] Class cache:` in `logs/launcher/renderer.log` say whether the cache was used, or why not.
2. Use a copy of a package, with nothing else running.
3. Start each setup at least once unmeasured after any change of mods, jars or Java flags. The caches and Java's archive were made for the old ones.
4. Take turns, A B A B, at least three starts each, and compare medians. A difference inside the spread of equal starts is none.
5. Measure on a weak laptop too. Some gains show only there, some only on a fast PC.
6. Write the result into [SPEED_LOG.md](SPEED_LOG.md), above all when it brought nothing.

The small download runs 1.8.9 on Azul's Java 17, the full Windows package on GraalVM 17. Their starts are equally fast.

Tests: `scripts/tests/test_start_patch.py` works on made-up classes without Lunar's files (needs a JDK and `ASM_JARS`), `test_starts.py`, `test_class_path.py`.
