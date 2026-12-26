# A new Minecraft version, quickly

From "Mojang and Lunar released it" to "it is in the picker". What each script does is in [VERSIONS.md](VERSIONS.md#add-or-refresh-a-version); here is the order, what can run side by side, and how to know that a step is done.
The times are from an eight-core laptop with an empty cache.

`python scripts/versions/watch.py --state FILE` says when there is something to do, each step once: a new snapshot, the release, Lunar offering it with a mod loader, and each important speed mod. It asks three
small questions, takes a second and ends with 3 when something is new. `--without 26.4.1` tries it with a version we have.

| | Step | Time | Done when |
| --- | --- | --- | --- |
| 1 | `setup.py CACHE NEW OLD` | 6 s | it says "ready" |
| 2 | `changed.py CACHE JAVAP OLD NEW` | 10 s | you have read the list |
| 3 | `build.py --test --cache CACHE --out MODS --java JAVA NEW` | 12 s | "built": it compiles, and every place a mixin reaches for is there |
| 4 | `pin.py NEW`, `lunarlibs.py`, `speedmods.py` | 9 s for the speed mods | Lunar offers the version; the list says which speed mods are missing and why |
| 5 | the lists of a new version in [VERSIONS.md](VERSIONS.md#add-or-refresh-a-version): Fabric API, pack format, settings, catalog | by hand | its tests pass |
| 6 | `look.py PACKAGE NEW OUT --against OUT-OF-OLD` | 2 to 3 min on an idle computer | it ends with 0 and the sheet shows nothing that should not differ |
| 7 | the [lobby](LOBBY.md#in-2641), each of our changes on and off | 5 min a change | the numbers, with their spread |
| 8 | [the release](RELEASE.md) | | |

**Side by side:** 1 to 3 need Minecraft only, so they can be done before Lunar has the version. 4 waits for Lunar. 5 needs nothing of the others. 6 and 7 need a computer for themselves, 7 without anybody beside it.

## Reading the list of changes

- `moved` lines are ready rows for `MOVED` in `modern/build.py`. The sources then name the newest place, and older versions get theirs from the table. Turn a class around when the new version moved it.
- `gone` and `lost` are where code is needed. Look for the new call in the new version first, then write `//#if MC >= NEW` around both.
- Files that begin with `//#only MC == OLD` do nothing in the new version and say nothing about it. Go through them (`grep -rn "#only MC ==" modern/src`): most only need `>=`.
- A `//#if` around a single call hides a missing half as well. Everything compiled once while the test mod recorded no frames.

## What only a picture shows

- **Compare a start with a change from the beginning with one without.** Lunar records what stands still and plays it back, so switching within one start can show the same mistake twice.
- **"The same" only counts when the new way was taken.** Look for its line in the log.
- Renderers differ: 26.4 draws with Vulkan, 26.2 and 26.3 with OpenGL while Iris is on, a Mac with Metal.
- A step that waits for a time fails on a busy computer. Wait for a mark.
