# Minecraft versions beside 1.8.9

How the 31 other versions run beside 1.8.9, and how to add or refresh one.

| For this | Read |
| --- | --- |
| The Fabric mod of these versions, and the test driver | [modern/README.md](../modern/README.md) |
| Getting a version onto the computer, our server, the small download | [DOWNLOADS.md](DOWNLOADS.md) |
| Class caches and why starts are quick | [FAST_START.md](FAST_START.md) |
| Sodium and the other mods every version starts with | [SPEED_MODS.md](SPEED_MODS.md) |
| Metal on the Mac | [METAL.md](METAL.md) |
| The minimap, the Shaders page, resource packs | [MAP.md](MAP.md), [SHADERS.md](SHADERS.md), [PACKS.md](PACKS.md) |

## Two clients in one package

1.8.9 runs on pinned Lunar files with Weave. Every other version runs on current Lunar files with one Fabric mod of ours. They share the launcher, the pack finder,
the accent color, the stats code, the menu pages and the map.

| | 1.8.9 | Every other version |
| --- | --- | --- |
| Lunar files | `data/home/.lunarclient` | `data/lunar`, one folder for all versions, as Lunar lays it out |
| Options, worlds, packs | `data/home/AppData/Roaming/.minecraft/lunarclient` | `data/games/<version>` |
| Java | `runtime/java` (17, on Windows with Mesa Zink) | `runtime/java-17`, `-21` or `-25`, Lunar's choice, without Zink |
| Mods | Weave, `data/home/.weave/mods` | `versions/mods`, copied to `data/games/<version>/mods` at each start |
| Renderer | OpenGL, on Windows through Zink | the game's own: Vulkan from 26.4, OpenGL before; on the Mac Metal from 26.3 |
| Launch code | `src/launch/offlinelauncher.cpp` | `src/launch/modernlaunch.cpp` |

- `src/core/versions/gameversions.*` is the one place that knows which versions exist. It reads `versions/catalog.json` from the package. Without that file only
  1.8.9 is offered.
- `scripts/versions/versions.json` pins the versions: everything Lunar has a mod loader for. 1.7.10, 1.12.2, 1.18.1 and 1.19 have none, so ATW leaves them out.
- Of the player's Java arguments only `-D...` reaches these versions (`portableArgs`). A collector or size chosen for 1.8.9's Java stops newer ones from starting.

## Add or refresh a version

In this order. CACHE, FILES and JARS are folders that are used again; keep FILES of a release.

```powershell
python scripts/versions/pin.py 26.4.1                    # ask Lunar which files the version needs now
python scripts/versions/lunarlibs.py GENESIS.JAR 26.4.1  # pin what Lunar's bootstrap would fetch by itself, into game.json
python scripts/versions/speedmods.py --cache JARS 26.4.1 # pick its speed mods (SPEED_MODS.md)
python modern/tools/setup.py CACHE 26.4.1                # Mojang's game and names, build tools
python modern/tools/names.py CACHE JAVA17 26.4.1         # readable names; not needed from 26.1 on
python modern/build.py --cache CACHE --out MODS --java JAVA25/bin/java.exe 26.4.1
python scripts/versions/server.py SERVER --mods MODS --packs PACKS   # our files, then upload the folder (DOWNLOADS.md)
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS --packs PACKS --server ADDRESS
python scripts/versions/check.py PACKAGE                 # does every server still have everything
```

`server.py` and `package.py` take every pinned version unless you name some, and a package then offers only those. So keep MODS from release to release: it needs the jar of each
version, not only of the one you refreshed. Players get the result with [a release](RELEASE.md).

PACKAGE is one made by `scripts/create_portable_bundle.ps1`, or for [Linux](LINUX_BUILD.md) or the [Mac](MAC_BUILD.md). PACKS comes from [the pack
converter](PACKS.md#the-atw-pack-for-newer-versions), ADDRESS from [our server](DOWNLOADS.md#our-server).

A version that is new to ATW also needs:

- its Fabric API build in `FABRIC_API` of `pin.py`. Lunar names the build in the error it prints when the mods folder has none.
- its pack format in `src/core/packs/packversion.cpp`, for the words in the pack list.
- every new option in a group of the Settings tab: run `scripts/tests/test_settings_groups.py` with `ATW_MC_CACHE` set to CACHE.
- a look at the shader looks in a world, written down with `shaderlooks.py seen` ([SHADERS.md](SHADERS.md)). Until then it offers none.
- the list of its classes from real starts, `classlists.py` ([FAST_START.md](FAST_START.md#before-the-first-start)).

Notes on the scripts:

- Lunar's bootstrap fetches libraries from Mojang at the first start and never checks a hash. `lunarlibs.py` pins them, so the install brings them checked and the
  first start needs no internet.
- `python modern/tools/changed.py CACHE JAVAP 26.4 26.4.1` says in six seconds what a new version changes for us: which classes our sources use moved (ready rows for `MOVED` in `build.py`), are gone, or lost a
  method. It works in both directions, so also for bringing a change to an older version.
- `modern/build.py` compiles with Eclipse's compiler, because the repository's Java 17 cannot read the classes of newer games.
- `package.py` writes only lists into the package. To know sizes and hashes it downloads some files into FILES, from Lunar, Lunar's Maven mirror, Mojang, Azul and
  Minecraft's picture server (the included skins, `skins.py`).
- `pin` in `catalog.json` changes with any file of the version. An installed version with another pin fetches what changed.

## Windows, Linux and the Mac

`versions.json` has each version as Windows gets it. `systems` in it names what `linux/x64` and `darwin/arm64` get instead: Java, Lunar's natives, and flags in front
of the others. All jars, Mojang's files and our files are the same everywhere; `pin.py` stops if Lunar ever gives one system another jar.

- `scripts/versions/systems.py` is the one place that knows the systems.
- `pin.py VERSION` pins for all three. `pin.py --system linux/x64` only adds a system to a pin, and needs Windows to still get the pinned natives.
- `package.py` sees by the launcher in the package which system it is for. With `--java` it writes a package for another system than the computer it runs on.
- Azul's Java for the Mac lies three folders deep in its archive (`strip`).

## Traps

- **Lunar replaces its files every few days and keeps the old ones for a while; nobody says how long.** We may not host them. Once a pinned file is gone, new
  installs of that version fail in every package that names it, and players need a package with new pins. What is installed keeps working. Run `check.py` before a
  release and regularly afterwards; it takes ten seconds.
- **1.21.6 and 1.21.7: Lunar's HUD caching hides the hotbar** with every HUD mod. The launcher turns it off for these two (`BROKEN_HUD_CACHING` in `package.py`).
  Check again when their pins change.
- **1.21.5: the text of F3 is upside down and slanted** with HUD caching on, also without our map and in packages before December 26. It follows the turned view of the small cross in the middle. Not looked
  into yet, last in line.
- **OBS and Overwolf put Vulkan layers into every Vulkan game, even while they are closed.** OBS's hook from March 2024 crashed 26.4.1 (`graphics-hook64.dll`). From
  26.4 the launcher turns both layers off, so record these versions with a window or screen capture. `ATW_KEEP_CAPTURE_LAYERS=1` leaves them on.
- **Zink is for 1.8.9 only.** From about 1.21.5 on Minecraft uses OpenGL's direct state access, and with it Zink 26.3.2 waits 126 ms at every second frame: 14 FPS.
  `MESA_EXTENSION_OVERRIDE=-GL_ARB_direct_state_access` removes the wait. Then Zink is as fast as NVIDIA's OpenGL without mods and slower with Sodium, so it brings
  nothing.

## Bring a copy somebody plays with up to date

`python scripts/update_copy.py NEW COPY --backup FOLDER` puts the program of a new package into COPY, on every system. Sign-ins, settings, profiles, servers, worlds,
packs, screenshots, skins and downloaded versions stay. Close the game and the launcher first. `--dry` only counts. Copies of the small download [update
themselves](UPDATES.md). Test: `scripts/tests/test_update_copy.py`.
