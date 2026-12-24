<p align="center">
  <img src="branding/banners/readme-banner.png" alt="ATW Client">
</p>

<p align="center">
  <img alt="Minecraft 1.8.9 to 26.4.1" src="https://img.shields.io/badge/Minecraft-1.8.9%20to%2026.4.1-4779D8?style=flat-square">
  <img alt="Windows, Linux and Apple-silicon Mac" src="https://img.shields.io/badge/platform-Windows%20%7C%20Linux%20%7C%20macOS%20(Apple%20silicon)-343435?style=flat-square">
  <img alt="License GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-343435?style=flat-square">
</p>

ATW Client is a Minecraft client for people who want to press one button and play. It is a Qt/C++ launcher with a set of mods for
Lunar Client, built around 1.8.9 and Hypixel Bed Wars. 31 newer versions, from 1.16.5 to 26.4.1, run beside it with most of the ATW
mods. It started from [Youded-byte/lunar-client-qt](https://github.com/Youded-byte/lunar-client-qt).

- **Ready after the first start.** It brings key binds, options, servers, packs and Lunar profiles over from the Minecraft you have, signs you in
  with Microsoft in the browser, and downloads the versions you pick while you go on.
- **Fast without settings.** The launcher picks renderer, Java and speed mods for your version and computer: Vulkan on Windows for 1.8.9, Metal on
  the Mac from 26.3.
- **Packs, shaders and skins** in the launcher and in the game: your own resource packs and popular ones from Modrinth, five shader looks to try over the
  open world, skins and capes.
- **Your mods too.** Newer versions take any Fabric mod, and one page lists them all.
- **It updates itself** with one click, and says in plain words what went wrong when the game crashes.

<table>
  <tr>
    <td width="33%" align="center"><img src="branding/screenshots/launcher.png" alt="The launcher with its Mods tab"></td>
    <td width="67%" align="center"><img src="branding/screenshots/title-screen.jpg" alt="The main menu in the game"></td>
  </tr>
  <tr>
    <td align="center"><sub>The launcher</sub></td>
    <td align="center"><sub>The main menu</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="branding/screenshots/above-head-tag.png" alt="LevelHead stars and FKDR above a player"></td>
    <td align="center"><img src="branding/screenshots/bedwars-tab.png" alt="LevelHead Bed Wars stats in the tab list"></td>
  </tr>
  <tr>
    <td align="center"><sub>LevelHead above a player</sub></td>
    <td align="center"><sub>LevelHead Bed Wars stats in the tab list</sub></td>
  </tr>
</table>

## What's in the package

| Mod | What it does |
| --- | --- |
| [LevelHead](weave-mods/atw-levelhead/README.md) | Shows Hypixel network level, or Bed Wars stars and FKDR during Bed Wars games, above heads and in the tab list |
| [ATW's Overlay](weave-mods/optimal-zone/README.md) | Five mods in one: Lunar's minimap with a 3D map, players and waypoints on it, Player Outlines, Aim Point, Arrow Path and Base Alerts |
| [RawInput](weave-mods/raw-input/README.md) | Raw mouse input on Windows and Linux; a Weave 1.4.1 reconstruction of koxx12dev's RawInput 1.0.1 |
| NoHitDelay | Removes the 10-tick delay after a missed click |
| [Low Ping Feel](weave-mods/atw-feel/README.md) | Shows sure hits and thrown things at once and counts a click for the player you clicked on. Works by itself |
| [Safe Walk](weave-mods/atw-safe-walk/README.md) | Press K to stop walking over ledges. Jump to leave a block. Starts off |
| [Audio Follow](weave-mods/atw-audio-follow/README.md) | Optional Windows sound reload when the output device disconnects or AirSwitch signals a change |
| [Render Boost](weave-mods/atw-render-boost/README.md) | Caches parsed names and particle lighting, batches particle vertices and measures frame times on request |
| [Rebrand](weave-mods/atw-rebrand/README.md) | Puts the ATW logo in the game menus without touching your resource packs |

The minimap turns with the camera and keeps the real height of buildings; indoors it cuts them open so that you see the floor. **M** opens the
big map (**B** on newer versions), **=** and **-** zoom, and **Enter** frees the pointer for waypoints. A flat map is there too.

![Coast](branding/screenshots/atw-minimap-diorama-coast.png)
![After rotating](branding/screenshots/atw-minimap-diorama-rotation.png)
![Forest](branding/screenshots/atw-minimap-diorama-forest.png)

## Get it

There is no public download. Ask Alex.

It runs on 64-bit Windows 10 and 11, on Linux (x86_64, glibc 2.34 or newer) and on Macs with Apple Silicon and macOS 14.4 or newer. You need a Microsoft
account that owns Minecraft. For players: [Windows](docs/WINDOWS.md), [Linux](docs/LINUX.md), [Mac](docs/MAC.md).

## Build

The repository has the source. It does not have the game files and pictures a finished package also needs, so a fresh clone builds the
launcher and the mods, and the launcher starts no game until it lies in a package.

**The launcher** needs CMake 3.21, a C++17 compiler, Qt 6 (Core, Gui, Widgets, Svg, Network; DBus on Linux), zlib and Python 3:

```sh
cmake -S . -B cmake-build-programs -DCMAKE_BUILD_TYPE=Release -DATW_ONLY_PROGRAMS=ON -DCMAKE_PREFIX_PATH=/path/to/qt
cmake --build cmake-build-programs --config Release --target atw-launch atw-config
```

`atw-config` is the window, `atw-launch` starts the game.

### Tests

The launcher's tests need a build folder of their own, never used for a package. `atw-tests` is not in the default target: without it `ctest` runs old programs.

```sh
cmake -S . -B cmake-build-tests -DCMAKE_BUILD_TYPE=Release -DATW_ONLY_PROGRAMS=ON -DATW_TESTS=ON -DCMAKE_PREFIX_PATH=/path/to/qt
cmake --build cmake-build-tests --config Release --target atw-launch atw-config atw-tests
ctest --test-dir cmake-build-tests -C Release -j 5
python -m pytest scripts/tests
```

On Windows, Qt's `bin` and the compiler's have to be in `PATH`. The Python tests need `pytest` and `pillow`; more of them run with `JAVA_HOME` (a JDK 21), `ASM_JARS` and `ATW_MC_CACHE` set
(the cache of `modern/tools/setup.py`, and its `tools` folder).

### Mods

**The mods for 1.8.9** need PowerShell 7 and a Java 17 JDK. This builds and tests one of them:

```powershell
./scripts/build_mods.ps1 -Modules optimal-zone -JavaHome C:/path/to/jdk-17
```

More: [mods for 1.8.9](MODS.md), [the mod for newer versions](modern/README.md), and whole packages for [Windows](docs/PORTABLE.md),
[Linux](docs/LINUX_BUILD.md) and the [Mac](docs/MAC_BUILD.md). The [documentation map](docs/README.md) has every guide.

## Where things are

| Path | What is in it |
| --- | --- |
| `src` | The launcher: windows, sign-in, downloads, starting the game, updates |
| `weave-mods` | The mods for 1.8.9, and the menu pages all versions share |
| `modern` | The Fabric mod for newer versions, and what makes starts quick |
| `java` | Small Java agents and libraries for 1.8.9 |
| `scripts` | Building packages, pinning versions, tests, measurements |
| `res`, `branding` | Pictures, icons and words of the launcher; the [brand kit](branding/README.md) |
| `research` | Prototypes that are not part of the client |
| `docs` | The guides, and old reports in `docs/archive` |

Never commit tokens, account files, API keys, private settings or game files.

## Credits

Built on the [Lunar Client Qt](https://github.com/Youded-byte/lunar-client-qt)
launcher and [Java-Optimisations-MC](https://github.com/Youded-byte/Java-Optimisations-MC).
NoHitDelay is by nilsen84. The angled map was inspired by Dara Adedeji's
[Diorama](https://github.com/SunkenInTime/diorama) (MIT); no code of it is included.

Licensed under the [GNU GPL v3](LICENSE). ATW Client is an independent project
and is not affiliated with Mojang, Microsoft or Lunar Client.
