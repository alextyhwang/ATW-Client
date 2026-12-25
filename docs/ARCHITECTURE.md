# How ATW Client is put together

A package is one folder: two small programs, Lunar and Minecraft's files, our mods, and everything of the player. Nothing is installed elsewhere.

## The programs

Both are built from `src/` with CMake. They share the code in `ATW_CORE_SOURCES` and differ by their entry in `src/apps`.

| Program | What it does |
| --- | --- |
| `atw-config` | The launcher's window. LAUNCH starts `atw-launch` |
| `atw-launch` | Signs in, builds the game's command, shows the loading window, starts Java, watches the game and explains a crash |

`atw-launch` also runs without a window for one job at a time: `--install` and `--remove` a version, `--prepare` its first start, `--packs` and `--shaders`
as the engine of those pages in the game, `--account-work` for the saved sign-in. `atw-client` and `atw-test-exe` are old targets behind `ATW_BUILD_LEGACY_TARGETS`.

| Folder | Content |
| --- | --- |
| `src/config` | Settings: schema, defaults, reading and writing |
| `src/auth` | Sign-in, saved accounts, master password |
| `src/core` | Everything without a window: versions and downloads, packs, shaders, mods, import, skins |
| `src/launch` | Starting the game, the loading window and its film, crash reports |
| `src/gui` | The window: pages, widgets, `style/atwtheme.*` |
| `src/updater` | The launcher replacing itself |

## Two kinds of game

| | 1.8.9 | The newer versions |
| --- | --- | --- |
| Our code | Several mods in `weave-mods/`, loaded by Weave | One mod in `modern/`, built once for each version, loaded by Fabric inside Lunar |
| Start | `offlinelauncher.cpp` | `modernlaunch.cpp`, with our changes to the loader in `modern/start` |
| Lunar's files | `data/home/.lunarclient` | `data/lunar` |
| Game folder | `data/home/AppData/Roaming/.minecraft/lunarclient` | `data/games/<version>` |
| Java | `runtime/java` (17) | `runtime/java-*` |

Both have the same menus: `modern/build.py` compiles files of `weave-mods/atw-rebrand` and other mods a second time (`SHARED`), against stand-ins for 1.8.9's classes in
`modern/src/main/java/com/atw/modern/old`. **A change in a shared file changes every version, so build both.**

1.8.9 stays on Lunar's build of May 2026, because our changes to its jars are made for exactly that one.

## How launcher and game talk

- **At the start:** Java properties named `atw.*`, set in `src/launch`.
- **While it loads:** small files in the folder `atw.show` (`launchshow.h` and `Show.java`): progress, what is loading, when the menu can be seen.
- **While it runs:** the game starts `atw-launch --packs` or `--shaders` and both talk in lines of JSON (`LauncherLink.java`, `src/util/lineservice.*`). So launcher and game show the same
  things from one engine. A new feature that both need goes there, not into two places.
- **Settings:** `config/settings.json` and `config/theme.json` belong to the launcher, `data/home/.weave` to our mods.

## What is in a package

| Path | Content |
| --- | --- |
| `config/` | The launcher's settings, the sealed sign-in (`account.dat`), accent and sounds |
| `data/home/` | Java's home for 1.8.9: Lunar, Weave with our mods, Minecraft |
| `data/games/`, `data/lunar/` | The newer versions |
| `data/looks/` | Shader packs, once for all versions |
| `versions/` | `catalog.json` (what a version starts with), `files.json` (every file with hash and source), `update.json` (small download only) |
| `branding/` | Pictures, films, included skins and profiles |
| `runtime/` | Java and Weave |
| `logs/` | The launcher's log and the game's output |

Saved settings win over defaults in the source. When a default seems to have no effect, look into `config/settings.json`.
