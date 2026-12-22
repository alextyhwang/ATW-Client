# More Minecraft versions

1.8.9 is the ATW Client this repository has always built: pinned Lunar files in
`data/home`, Weave 1.4.1 and the Weave mods. Every other version runs beside it on current
Lunar files with one Fabric mod, `modern/`. The two share the launcher, the pack finder,
the accent and the stats code, and nothing else.

| | 1.8.9 | Every other version |
| --- | --- | --- |
| Lunar files | `data/home/.lunarclient` | `data/lunar`, one folder for all versions, as Lunar lays it out |
| Options, worlds, packs | `data/home/AppData/Roaming/.minecraft/lunarclient` | `data/games/<version>` |
| Java | `runtime/java` (17, with Mesa Zink) | `runtime/java-17`, `-21` or `-25`, Lunar's choice, without Zink |
| Mods | Weave, `data/home/.weave/mods` | `versions/mods`, copied to `data/games/<version>/mods` at each start |
| Renderer | OpenGL through Zink | the game's own: Vulkan from 26.4, OpenGL before |
| Launch code | `offlinelauncher.cpp` | `modernlaunch.cpp` |

`src/core/versions/gameversions.*` is the one place that knows which versions exist. It
reads `versions/catalog.json` from the package. Without that file only 1.8.9 is offered.

## Which versions

`scripts/versions/versions.json` pins 35 versions, everything on Lunar's list on December 22,
2026. Lunar has no mod loader for 1.7.10, 1.12.2, 1.18.1 and 1.19, so those start with
Lunar's own menus and the picker says "no ATW mods".

## Add or refresh versions

```powershell
python scripts/versions/pin.py 26.4.1            # ask Lunar which files the version needs now
python modern/tools/setup.py CACHE 26.4.1        # Mojang's game and names, build tools
python modern/tools/names.py CACHE JAVA17 26.4.1 # readable names, for versions before 26.1
python modern/build.py --cache CACHE --out MODS --java JAVA25/bin/java.exe 26.4.1
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS
```

- `pin.py` needs the Fabric API build Lunar expects for a new version. Lunar names it in the
  error it prints when the mods folder has none.
- `package.py` adds to a package made by `scripts/create_portable_bundle.ps1`. It downloads only from
  Lunar, Lunar's Maven mirror, Mojang and Azul, and checks every file against the pin.
- `setup.py` also fetches the Eclipse compiler: the repository's Java 17 cannot read the classes of newer games.
- Lunar keeps old files for a while, not forever. Keep the cache of a release.
- All versions together take about 6 GB, more than one GitHub release asset may have.
- On its first start each version downloads Mojang's libraries and builds a class cache.

Lunar's HUD caching fails on 1.21.6 and 1.21.7 and hides the hotbar with every HUD mod. The launcher
turns it off for these two (`hudCaching` in the catalog). Check them again when their pins change.

## The mod

One set of sources in `modern/src/main/java` serves every version. Lines between
`//#if MC >= 12100` and `//#endif` are kept per version; 1.21 is 12100 and 26.4.1 is 260401.
Keep them inside `game/` and `mixin/`, where possible, so that features never ask for the version.

- `game/Canvas`, `Pixels`, `Mc`, `View`: drawing, pictures, the renamed parts of the game, and
  where a point of the world is on screen. Lines in the world are drawn on the HUD from that,
  so they need no renderer and work the same with OpenGL and Vulkan.
- `game/Keys`: Minecraft 26.3 moved from GLFW to SDL3 and numbers keys differently. Settings keep GLFW's.
- `feature/`: the mods. Outlines use Minecraft's own glowing effect.
- `menu/`: main menu, pause menu, ATW Options and Packs. `Menus` puts them in the place of
  Lunar's, whose main menu is recognized by the class of the page inside its screen.
- `skin/GameButtons`: the look of Minecraft's own screens (options, worlds, servers, confirm, disconnect). `BackdropMixin`,
  `ListMixin`, `ButtonMixin`, `SliderMixin` and the like only say where. Lunar's pages, inventories, chat and signs are left alone;
  other mods' screens keep their background and get our buttons. An error turns it off until the next start and logs one line.
  Raised buttons are painted once for each height and state and then stretched, because their glow is about a thousand shapes.
- `Theme`, `PackLink` and the Hypixel stats classes are compiled from `weave-mods`. `build.py` lists them.
- `ModList` says what each mod does on a version. A mod without meaning says so there and in the
  launcher's Mods tab; the two lists must agree.

| Mod | Newer versions |
| --- | --- |
| Overlay | Big map on B, because M and N open Lunar's waypoints. Minimap, outlines, invisible players, projectile paths, optimal zone, base alerts. The map is a flat one; the diorama style, the cutaway indoors and the filled silhouettes exist only on 1.8.9 |
| Level Head | Bed Wars stats above players. Tab list tags, chat lookups and the game overview exist only on 1.8.9 |
| Safe Walk | Same edge check |
| No Hit Delay | Removes the wait after a miss. The attack cooldown of 1.9 stays, because the server decides it |
| Raw Input | Part of Minecraft since 1.13 |
| Render Boost | Rewrites 1.8.9's renderer; not available |
| Audio Follow | Part of Minecraft since 1.18 |

The launch animation, the closing fade, the skin page and switching accounts in the game also
exist only on 1.8.9. Accounts are switched in the launcher.

## Renderer

Zink is for 1.8.9 only. On December 22, 2026 the same world and view were measured with the game's own
FPS counter, 30 seconds each, on an RTX 4070 whose driver stops at 237 FPS:

| | OpenGL | Zink 26.3.2 |
| --- | ---: | ---: |
| 1.20.1 | 236 | 189 |
| 1.21.11 | 236 | 15 |

From 1.21.2 Minecraft drops to 30 FPS after a minute without input. Set `inactivityFpsLimit` to
`minimized` in both option files before measuring.

## Resource packs

The launcher's Packs tab and the game's Packs page show the packs of the chosen version. The
format comes from the game itself (`packFormat` in the catalog). Newer games write
`file/<name>` and accept a range of formats; `packselection.cpp` and `packbook.cpp` follow both
ways. When a new version appears, add its format to `packversion.cpp` for the words in the list.

## Capture programs and Vulkan

OBS and Overwolf install Vulkan layers that load into every Vulkan game, even while they are
closed. OBS's hook from March 2024 crashed 26.4.1 once (`graphics-hook64.dll`, access violation).
From 26.4 the launcher turns off both capture layers for the game with their own switches,
so record these versions with a window or screen capture. `ATW_KEEP_CAPTURE_LAYERS=1` in the
environment leaves the layers on.

## Testing

`modern/build.py --test` adds a driver (`modern/src/test`) that follows steps from the file in
`-Datw.selftest`: press buttons by name, create a world, place players only this client sees,
walk, draw a bow and report. The game answers on its log. From 26.3 the game drops key and mouse messages sent
to a window without focus, so on a hidden desktop use the driver's `keyevent` and `clickat`. Test packages need an empty server
list and volume 0. Settings copied from another package can name that package in
`jvmArgs`, for example as a GC log path; remove it, or the test writes there.
