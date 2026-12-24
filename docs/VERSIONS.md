# More Minecraft versions

1.8.9 is the ATW Client this repository has always built: pinned Lunar files in
`data/home`, Weave 1.4.1 and the Weave mods. Every other version runs beside it on current
Lunar files with one Fabric mod, `modern/`. The two share the launcher, the pack finder,
the accent and the stats code, and nothing else. A package brings 1.8.9 complete and only describes the others; the launcher
downloads the one a player asks for (see "Getting a version").

| | 1.8.9 | Every other version |
| --- | --- | --- |
| Lunar files | `data/home/.lunarclient` | `data/lunar`, one folder for all versions, as Lunar lays it out |
| Options, worlds, packs | `data/home/AppData/Roaming/.minecraft/lunarclient` | `data/games/<version>` |
| Java | `runtime/java` (17, on Windows with Mesa Zink) | `runtime/java-17`, `-21` or `-25`, Lunar's choice, without Zink |
| Mods | Weave, `data/home/.weave/mods` | `versions/mods`, copied to `data/games/<version>/mods` at each start |
| Renderer | OpenGL through Zink on Windows | the game's own: Vulkan from 26.4, OpenGL before. On the Mac Metal from 26.3, else OpenGL |
| Launch code | `offlinelauncher.cpp` | `modernlaunch.cpp` |

`src/core/versions/gameversions.*` is the one place that knows which versions exist. It
reads `versions/catalog.json` from the package. Without that file only 1.8.9 is offered.

## Which versions

`scripts/versions/versions.json` pins 31 versions: everything on Lunar's list on December 22,
2026 that Lunar has a mod loader for. 1.7.10, 1.12.2, 1.18.1 and 1.19 have none, so ATW does not offer them.

## Add or refresh versions

```powershell
python scripts/versions/pin.py 26.4.1            # ask Lunar which files the version needs now
python modern/tools/setup.py CACHE 26.4.1        # Mojang's game and names, build tools
python modern/tools/names.py CACHE JAVA17 26.4.1 # readable names, for versions before 26.1
python modern/build.py --cache CACHE --out MODS --java JAVA25/bin/java.exe 26.4.1
python scripts/versions/speedmods.py --cache JARS 26.4.1 # pick its speed mods, see below
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS
```

- `pin.py` needs the Fabric API build Lunar expects for a new version. Lunar names it in the
  error it prints when the mods folder has none.
- `pin.py`, then `lunarlibs.py`: Lunar's bootstrap has a list of libraries it fetches from Mojang on the first start, without checking
  them. `game.json` pins them, with Mojang's version file and the game, so that the install brings them and the first start needs no internet.
- `package.py` also puts the included skins into `branding/skins`, from Minecraft's picture server and checked by hash (`skins.py`, which can be run alone; the list is `skins.json`).
- `package.py` writes the lists into a package made by `scripts/create_portable_bundle.ps1`, about 1.4 MB for 31 versions. To know every
  size and hash it downloads some files into its cache, from Lunar, Lunar's Maven mirror, Mojang and Azul only.
- `setup.py` also fetches the Eclipse compiler: the repository's Java 17 cannot read the classes of newer games.
- `versions/catalog.json` also carries `registry` (Lunar's class found by `lunarnames.py`), `speed` (the version's
  entry in `speedmods.json`), `ATW-look.jar` among the `mods`, and `pin`, which changes with any file of the version.
- The first start records the class cache (see "Fast starts"), and so does the first start after a change of the mods folder.

### Windows, Linux and the Mac

`versions.json` holds all three. A version is written there as Windows gets it, and its `systems` name what `linux/x64` and `darwin/arm64` get instead:
Java, Lunar's natives, and flags that come in front of the others. Those are 7 to 9 archives for all 31 versions together. Lunar's jars, Mojang's files, the mods and
everything on our server are the same everywhere, and `pin.py` stops if Lunar ever gives one system another jar.

- `scripts/versions/systems.py` is the one place that knows the systems. `systems.pinned(pin, system)` gives a version's pin as one system needs it.
- `pin.py VERSION` pins a version for all three. `pin.py --system linux/x64` only adds a system to what is pinned; it needs Windows to still get the pinned natives.
- `package.py` sees by the launcher in the package which system it is for (`atw-launch.exe`, `atw-launch`, `atw-launch.app`), and `files.json` and `catalog.json` in it are for that system
  alone, in the same form. With `--java` it writes a package for another system than the computer it runs on.
- Azul's Java for the Mac lies three folders deep in its archive (`strip` in `files.json`), and is a `.tar.gz` with links in it on both other systems.
- The packages themselves: [LINUX_BUILD.md](LINUX_BUILD.md) and [MAC_BUILD.md](MAC_BUILD.md).

**Lunar replaces its files every few days and keeps the old ones for a while; nobody says how long.** We may not host them, so once a
pinned file is gone, new installs of that version fail in every package that names it. What is installed keeps working. Players then need
a package with new pins. `python scripts/versions/check.py PACKAGE` asks every server in ten seconds whether it still has everything. Run it
before a release and regularly afterwards. Keep the cache of a release.

Lunar's HUD caching fails on 1.21.6 and 1.21.7 and hides the hotbar with every HUD mod. The launcher
turns it off for these two (`hudCaching` in the catalog). Check them again when their pins change.

## Getting a version

`VersionStore` (`src/core/versions/versionstore.*`) is all the windows know: state, progress, size, install, cancel, remove. Behind it
`VersionInstaller` works in a thread of its own, one version after the other.

| Files | From | Where they go |
| --- | --- | --- |
| Lunar's jars, browser, menu page, textures, data | Lunar | `data/lunar` |
| Sounds and pictures, version file, game, libraries | Mojang, Lunar's Maven mirror | `data/lunar/shared/assets`, `data/home/AppData/Roaming/.minecraft` |
| Java | Azul | `runtime/java-<n>` |
| Fabric API, speed mods | Lunar's mirror or Modrinth | `versions/mods`, `data/games/<version>/mods` |
| ATW's mods, menu script, setup program, converted pack | our server | `versions/mods`, `data/lunar`, `data/games/<version>/resourcepacks` |

- `versions/files.json` names every file with its place, size and hash, ours too. Whoever controls a server can only stop an install, not change
  what runs. New files therefore mean a new launcher package; there is no list on a server.
- `VersionFiles` compares that list with the disk. What another version has is not fetched again. Sounds that 1.8.9 has are hard links to its
  files, other files it has are copied. 1.8.9's own files are never written to.
- `Downloads` uses HTTP/2 on 8 connections with up to 160 small files at once: 900 small files of Mojang's took 3.7 s on one connection,
  1.5 s on four and 1.0 s on eight; more did not help. Files over 2 MB grow in `data/lunar/atw-store/parts` and go on where they
  stopped, if the server knows ranges. Cloudflare's does not, so those start again.
- Below Java's `user.home` Lunar looks for `.minecraft` where the system usually has it. `FS::linkMinecraftFolder` links that place to ours on Linux and the Mac; otherwise
  Lunar fetches all libraries again without checking them.
- Zip archives are unpacked by `com.atw.start.Setup`, `.tar.gz` (Java for Linux and the Mac) by `tarball.*`, which keeps links and programs.
- When all parts of something are here, it is made while the rest still arrives: `com.atw.start.Setup` in `ATW-start.jar`, run with the
  package's Java 17, unpacks, puts ATW's name into Lunar's jars (`Brand`), adds our calls (`Patch`) and links our script into the menu page.
  `package.py` runs the same program on the same jars and pins what comes out, so a player gets the bytes we tested. The branding
  has to equal that of `patch_lunar_branding.py`, which 1.8.9 uses; `test_setup.py` checks it.
- Everything is made in `atw-store/work` and moved to its place in one step. The last file is the mark `atw-store/ready/<version>` with the
  version's `pin`. `GameVersions::installed()` reads only that. An install that ends anywhere before has no mark, and the next one
  uses what is there. A package with other pins makes the mark stale, and only what changed is fetched.
- `have.txt` notes which file was checked, so that nothing is read twice. A file without a note is read once.
- Removing takes what no other installed version needs. `data/games` stays, and so do the libraries that came with 1.8.9 (`keep` in the list).
- `atw-launch --install VERSION...` and `--remove VERSION...` do the same without a window, and `package.py --install` uses that to make a package with
  versions in it. `ATW_FILES` names a folder with files by hash that is looked into first, such as the packager's cache.
- Started by a desktop icon, `atw-launch` does not download. It says that the version is not here yet and opens the launcher.

Measured on December 23, 2026 on a fast line: 26.4.1 as the first version is 1.0 GB and took 16 s from the real servers, with everything prepared.
After it 1.21.11 needs 244 MB more and 1.16.5 451 MB, mostly old sounds. On a 100 Mbit line the first is about a minute and a half.

### Our server

Its files are ours alone: `ATW-<version>.jar`, `ATW-look.jar`, `ATW-start.jar`, `modern/ui` and the packs, named by their SHA-256.

```powershell
python scripts/versions/server.py SERVER --mods MODS --packs PACKS       # SERVER/public and SERVER/wrangler.jsonc
npx wrangler deploy                                                      # in SERVER: puts the folder online and prints its address
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS --packs PACKS --server https://ADDRESS
python scripts/versions/check.py PACKAGE
```

- It is a Cloudflare Worker with static files and no code: free, 25 MB per file, 20,000 files. Nothing lists the names; an unknown one is a 404.
- Keep SERVER for the next release. Files of older releases have to stay in it, because an upload replaces the whole folder and people's launchers
  still ask for them.
- The repository is public and the pack is private, so the address is only in the package. Without `--server` our files go into the package
  (`versions/files`, 21 MB with three packs).

### The small download

What people get is the launcher alone, about 22 MB. `small.py` makes it of a finished package of any system:

```powershell
python scripts/versions/small.py PACKAGE OUT --cache FILES --server SERVER --code WORD
npx wrangler deploy                                                      # in SERVER, as above
```

It prints the line people paste: `irm https://ADDRESS/get/WORD/windows | iex` in PowerShell, `curl -fsSL https://ADDRESS/get/WORD/unix | bash` on a Mac or
Linux. The scripts are in `scripts/setup`. A file a terminal downloads has no mark "from the internet", so neither SmartScreen nor Gatekeeper asks.
The same line again brings the newest version and keeps everything of the player. WORD is only in the address, never in the repository.
Installed launchers get it by themselves ([UPDATES.md](UPDATES.md)), so each run of `small.py` and the upload after it is an update for everybody.

- `catalog.json` has `classic` with a pin, and then 1.8.9 is a version that is downloaded like the others (`Version::bundled()` is false).
- Minecraft's files come from Mojang, or from `.minecraft`, Prism, PolyMC, Modrinth or CurseForge on that computer when their content is right
  (`Disk::nearby`). They are copied, never linked, and nothing is written there. `ATW_NEARBY` names other folders for a test.
- Java is Azul's 17 with Mesa's OpenGL put into it on Windows. It comes first, together with what the skin page needs, because it also runs our setup program.
  Windows unpacks that one with its own `tar.exe`, which only gets relative paths: it cannot open names outside the system's code page.
- Files of ours above 24 MB are on the server in pieces packed with zlib (`File::pieces`).
- Not in it: the class cache, which has Minecraft's classes in it. The first start of 1.8.9 makes it and is slower for that.
- The pictures of the versions are in it small, and the large ones come with the first version.
- `clean_package.py` runs over it, and what it calls personal is never put on the server.

## Fast starts

A start used to read, rename and patch about 50,000 classes again each time. Now the first start keeps the finished ones, and
later starts only load them. `modern/start/` holds the code, `build.py` makes `ATW-start.jar` of it, and that jar is also the
program that puts our calls into the package's private copy of Lunar:

```powershell
java -cp ATW-start.jar com.atw.start.Patch data/lunar/offline/multiver                        # every version but 1.8.9
java -cp ATW-start.jar com.atw.start.Patch --classic data/home/.lunarclient/offline/multiver  # 1.8.9
```

It needs any Java from 17 on and nothing else, so it can run after a download on the player's computer. All versions share the three jars it changes. Lunar's
names change with every build, so it finds each place by what it does. A place that is missing or there twice ends it with
exit code 1 and the name of the place, and then no file has changed. A second run changes nothing.
Run it after the branding, as `com.atw.start.Setup` does for a download. For 1.8.9 `package.py` runs it.

- **Class cache** (`ClassCache`). Lunar's own cache stops before the mixins, because mods' mixin plugins may answer differently
  each time. Ours records their answers, asks them again at the next start, and keeps the classes with all mixins applied. Its
  key is what is in Lunar's jars and the mods, not where they are. It lives in `cache/<version>/<key>` (65 MB; the three used last stay).
- **Lambdas** (`Lambdas`). Java makes a class for each lambda when it is first used, about 18,000 in a start. The cache holds the
  plain ones as ordinary classes. Anything unusual stays a lambda. The second start notes which ones a start needs.
- **Loading ahead**. While the game starts on one thread, up to six others load the classes of the last start in their order.
  Nothing of a class runs there.
- **Java's class archive** (`Archive`, `launch/classarchive.*`). After a game has closed, an idle-priority Java reads those classes
  once more and Java keeps them checked in `cache/atw-jvm/<version>` (170 to 260 MB). Java itself refuses an archive
  that does not match. Made after the first and once more after the second start with the same mods.
- **1.8.9** (`Classic`). Weave turns Lunar's class cache off and its folder had a new name every time; both are repaired. Classes made
  outside that cache and Lunar's emotes go into `cache/atw-store`, and so does what a world needs later, as long as the game runs. Weave, its mods and OptiFine load as before.
- 1.8.9 also reads its class cache on several threads, and looks for the models of cosmetics only when `textures/assets/lunar/cosmetics/models` is there (`Models.cosmetics`).
- The window of 1.8.9 is made once, full screen, instead of small first (`FullScreenHook`). The title and pictures of our
  menus are prepared on other threads (`Pictures`, `Wordmark`).

- **Before the first start** (`launch/preparation.*`). After a download, an update or a change of the mods the launcher runs `atw-launch --prepare VERSION`
  behind everything else: the game's Java without a window, which loads the classes a start needs, finishes the rest on every core, writes the class cache and ends
  (`ClassCache.prepare`, `Classic.prepare`), then Java's archive. The first start of 26.4.1 then takes 12 s instead of 30 to 50. The names come from
  `versions/starts/ID.txt.gz`; `scripts/versions/classlists.py` makes those lists from caches of real starts. An old list does no harm.
  The first class that a cache lacks makes Lunar set up its whole renaming on the thread that draws. So the lists also hold what comes after the menu
  (`atw-late.txt` beside the cache notes it), and the starts they are made from have to go into a world.
  The loading is on one thread: with several, Mixin's lock and a class's lock stopped each other in one of four runs, and while Mixin sets itself up a class from another thread would be kept without the mods' changes.
  A stamp in `data/lunar/atw-store/prepared` says for which files it was done. LAUNCH waits for a preparation up to 90 s and gives it normal priority. One that
  makes no progress for two minutes writes its threads into `prepare.log` and is tried once more on one thread. `ATW_NO_PREPARE=1` switches it off.

If a plugin answers differently or a cached start ends early, the cache goes, the game leaves with exit code 77 and the launcher starts it
once more; that start records a new cache. After three such starts in a row the mods are left to Lunar's own cache. The notes
are in `cache/atw-starts`. To look for a fault without all this, add `-Datw.classCache=false` to the Java arguments, or
`-Datw.classCache.lambdas=false` for the lambdas alone, and delete the version's folder in `cache`. `ichor-boot.log` stays empty now:
Lunar wrote every line twice. `cache` can always be deleted.

`python scripts/versions/starts.py TRIED PACKAGE` copies the caches of a tried copy into a package, so that even the first start there is
fast (`--only-classic` for 1.8.9 alone, 42 MB). They do not depend on the folder or the computer, only on the jars and mods. Those of 1.8.9 from Windows do not fit the Mac and Linux.

`Patch` also writes "ATW Client 1.21.11" in place of Lunar's version line and leaves out the servers Lunar adds to the
server list. Servers the player saved stay.

`scripts/tests/test_start_patch.py` tests all of it on made-up classes, without Lunar's files (needs a JDK and `ASM_JARS`).

## The mod

One set of sources in `modern/src/main/java` serves every version. Lines between
`//#if MC >= 12100` and `//#endif` are kept per version; 1.21 is 12100 and 26.4.1 is 260401.
Keep them inside `game/` and `mixin/`, where possible, so that features never ask for the version.

- `game/Canvas`, `Pixels`, `Mc`, `View`: drawing, pictures, the renamed parts of the game, and
  where a point of the world is on screen. Lines in the world are drawn on the HUD from that,
  so they need no renderer and work the same with OpenGL and Vulkan.
- `game/Keys`: Minecraft 26.3 moved from GLFW to SDL3 and numbers keys differently. Settings keep GLFW's.
- `feature/`: the mods. Outlines use Minecraft's own glowing effect.
- `menu/`: `AtwScreen` passes frames, clicks and keys on; `Menus` puts our menus in the place of Minecraft's and Lunar's.
- The menu pages are the ones of 1.8.9: `build.py` compiles the files listed in `SHARED` from
  `weave-mods/atw-rebrand` as they are and points their imports at the small stand-ins in `old/`. The layer
  under them (`Paint`, `Backdrop`, `Sprites`, ...) lives in `modern/`, in the same package
  `com.atw.rebrand.skin`. Change a page there and both clients change.
- `game/Canvas.draw(Batch, texture)` is the one drawing call of the menus: rectangles with a color at each corner,
  or a picture. The player on the Skin page is drawn on the processor (`LookModel`), so no renderer has to know it.
- `ATW-look.jar` holds pictures, letters, icons and sounds for all versions.
- The Settings tab: `game/Setting` is one row, whoever it belongs to. `game/GameOptions` reads every option from Minecraft's own list, known by the key of its name, and sets it as
  Minecraft's screens do; `VideoPage` does what those screens do when they open and close. `KeyBinds`, `Languages`, `SkinParts` and `HostWorld` are the rest, `link/SodiumOptions` is what
  Sodium and the mods on its page add. `SettingsPage.PLACES` says which group an option is in. A new one shows at the end of General until it is named there, and
  `scripts/tests/test_settings_groups.py` fails: set `ATW_MC_CACHE` to the folder of `setup.py` and run it for every new version.
- `skin/GameButtons`: the look of Minecraft's own screens (options, worlds, servers, confirm, disconnect). `BackdropMixin`,
  `ListMixin`, `ButtonMixin`, `SliderMixin` and the like only say where. Lunar's pages, inventories, chat and signs are left alone;
  other mods' screens keep their background and get our buttons. An error turns it off until the next start and logs one line.
  Raised buttons are painted once for each height and state and then stretched, because their glow is about a thousand shapes.
- `ConnectMixin`, `ConnectThreadMixin` and `AbortMixin` (from 1.20): "Connecting to the server" can always be left, see below.
- `ModList` has the switches of our mods on a version. A mod without meaning says so there and in the
  launcher's Mods tab; the two lists must agree. What each mod does is in `res/mod-texts.json`.

| Mod | Newer versions |
| --- | --- |
| Minimap | Lunar's minimap mod with our map in it, as on 1.8.9, see "One minimap". Big map on B, because M and N open Lunar's waypoints; Enter frees the pointer on it |
| Player Outlines, Aim Point, Arrow Path, Base Alerts | The filled silhouettes exist only on 1.8.9 |
| Level Head | Bed Wars stats above players. Tab list tags, chat lookups and the game overview exist only on 1.8.9 |
| Safe Walk | Same edge check |
| No Hit Delay | Removes the wait after a miss. The attack cooldown of 1.9 stays, because the server decides it |
| Raw Input | Part of Minecraft since 1.13 |
| Render Boost | Rewrites 1.8.9's renderer; not available |
| Audio Follow | Part of Minecraft since 1.18 |

Each of these is a `Part` (`Part.java`), or several: five errors within ten seconds switch a part off, a line in the chat says so and
the Mods page shows it with its switch, which tries it again. It comes back at the next start, but not after three such
starts in a row. Whatever the hooks call goes through `Part.run` or `Part.ask`, also questions the game asks while drawing: an error
there would end the game. `Atw.guard` is for what we cannot do without. On 1.8.9 Weave hands errors on to the game, so Overlay
wraps its listeners in `OverlayPart` and Level Head its tags.

### Connecting to a server

Cancel and Esc leave "Connecting to the server" at once, whatever the network does, and a cancelled attempt is dead: its connection is
cut and nothing it still brings is shown or joined. After 8 seconds without a sign of life a line says that the server has not answered
yet, after 30 the attempt ends with Minecraft's "Timed out". Every byte from the server starts the clock again, and once the server let
us in only Minecraft's own limits count, so queues and resource packs are not touched. `connect/Attempt` has these rules for all versions.

- 1.8.9 (`ConnectHook`, `connect/Connecting` in atw-rebrand) had three faults. Lunar drops the press on Cancel until the connection is up
  (`blockDisconnectButton`), because Minecraft would otherwise still join a cancelled server. Minecraft asks the account servers on its network
  thread, and Cancel waited for that thread, which froze the game. The SRV lookup ran on the client thread before the screen even came.
- Newer versions: Esc did nothing, and a name lookup that hangs had no limit.
- A name lookup inside Windows cannot be interrupted. The thread of a cancelled attempt ends when Windows answers, without any effect.

## The map

The angled map ("Map style: 3D") is the same code in every Minecraft: `weave-mods/optimal-zone`, package `com.atw.optimalzone.map`.
Nothing in there knows Minecraft. `build.py` compiles it into the newer versions as it is.

| Shared by all | Each side has its own |
| --- | --- |
| `TerrainCache`: which places are looked at per tick, heights, light, shadows, cutout, what is uploaded | `Ground`: reading loaded blocks. `render/LoadedGround` on 1.8.9, `game/Land` on newer versions |
| `diorama.glsl`: the shader. `MapProjection`: tilt and scale | The lines around it: `map/DioramaShader` (OpenGL's fixed functions, 1.8.9 and 1.16.5), `modern/shaders/diorama.fsh` |
| `Inside`: whether the player is in a cave or a building. `Slice`: which columns belong to it | Only what fills a block: `Ground.matter` |
| `MapArt`: frame, markers, sizes, colors. `MapZoom`, `AutoZoom` | `MapSheet`, `MapPen`: a texture sent in parts, and plain shapes |

`game/Diorama` hands the shader to the pipeline a version has, together with the game's own vertex shader for textured shapes:

- 1.16.5 has none for shaders, so it is an OpenGL program as on 1.8.9.
- 1.17 to 1.21.1: a `ShaderInstance`. 1.21.2 to 1.21.4: a `CompiledShaderProgram`. Both from our own text, not from the game's list.
- 1.21.5: a `RenderPipeline` as a layer of the interface. Drawing straight to the screen flickers there, because Lunar draws the
  interface into a picture and shows that for several frames.
- 1.21.6 and later: a `RenderPipeline` as one more shape of the interface. So OpenGL, Vulkan and ports to Metal need nothing extra.

A shader that fails in the game's own list would take the resource packs or the start along, so ours is never on it. `Diorama.ready` tries
it once. When it fails, the log says so in one line and the map is painted flat on the processor.

The numbers of a frame (turn, heights, opening) travel in a texture of 16 by 1, because shapes of the interface have no uniforms of
their own. The interface can be set larger than on 1.8.9; `Minimap.unit` keeps the map at the size it has there.

### One minimap

Lunar's minimap keeps its card, its switch, its place and size in the HUD editor and its server rules; the map in it is ours
([the README of 1.8.9's module](../weave-mods/optimal-zone/README.md#one-minimap) says which settings count). Lunar's names change with every
build, so nothing scrambled is written down:

- `com.atw.start.Patch` changes three classes in the package's `lunar.jar`: the mod (on in a profile that says nothing), its HUD item (asks a function
  under the system property `atw.map` in every frame, with its place and scale) and what collects its chunks (seven methods that end at once while
  that function is there). A Lunar in which one of them is not found stops the packaging.
- `link/LunarMap` leaves that function, reads Lunar's settings through `LunarParts`, and finds the waypoints by the list Lunar's own minimap draws them from.
  Without the patched jar (`atw.map.lunar` is not set) our map has a card and a corner of its own, as before.
- Lunar's units on the HUD are as large in every window. Size 1 of the map is the size ours always had, which grows with the window (`Minimap.usualPixels`),
  so it does not cover a small one.
- `feature/MapScreen` is the pointer on the big map. New and changed waypoints open Lunar's own page for them.
- The page behind the card is put together in `OptionRows.minimap`: ours by name, Lunar's by id.
- Cost, December 2026 on an Intel laptop, median frame with 12 players near, two or three sessions of each. 1.21.11: ours before 3.46 ms, with Lunar's map on as well 3.56,
  the one map 3.45. 26.4.1: 4.41, 4.64 and 4.43. Differences below 0.05 ms are noise. A tick of the map takes 0.60 ms instead of 0.55.

### Caves and rooms

With "Caves and rooms: Automatic" the map changes to the cave or building the player is in and back by itself, the same on every version.
"Off" is how it was before: the surface, with an opening of 10 blocks around a player under a roof.

- **When** (`Inside`): something solid is overhead (leaves and water do not count), and in at least 11 of 16 directions, at the height of the head, there
  is a wall before there are three columns under the sky. How far a direction is followed grows with the height of the ceiling, from 8 to 32 blocks. So a tree,
  a bridge and an overhang stay outside, and the Nether is always inside. It has to stay like that for 8 ticks in a closed room, 16 in an open one,
  and 10 ticks to go back out. Who turns round within 5 seconds, as in a doorway, waits 15 ticks longer. The change itself is instant: two maps faded into each other
  can be read less well than either, and the waiting already keeps it from flickering.
- **What** (`Slice`): a flood of open space from the player outwards, up to 122 blocks, with one floor for each column. It ends below the ceiling (the
  middle one of those around, 3 to 12 blocks above the feet), so each floor of a house has its own map, and 32 blocks below. Every pass begins at the player again.
- **Fair play.** Only what is connected to the player is looked at. Any other cave, a room without a way in and solid rock are the same empty dark. Walls have the color of the block one sees from
  the inside, and ores have the color of their stone. Once the flood was under the sky it goes 6 blocks into another covered place, so the house next door stays closed.
  Doors count as a way, iron ones do not. Ground under the sky that is lower than the cut is shown a little darker.
- **How.** The slice is a third `TerrainCache`, with one sample per block, beside the small and the big map of the surface. Both maps draw it. It is made when it is first needed (about 3.5 MB, and 0.8 MB
  of textures) and gets the time per tick the surface had; the surface keeps the small share the big map otherwise gets, so it is ready at the door. The big map comes as close as 1 block per pixel.

- **Cost** of the map's tick, before and after, December 2026 on the desktop: in a cave 0.5 to 1.0 and 0.21 to 0.24 ms on 1.8.9, 0.47 and 0.27 ms on 26.4.1; under the sky the same as before.
  Drawing takes as long as it did. In the first second of a new place a tick can take 2 ms, as when the map first opens.

Ideas came from Xaero's Minimap (a roof of a certain size, a least time between changes) and JourneyMap (slices, glass and leaves), read in their public descriptions only, and from the source of
[MapWriter](https://github.com/daveyliam/mapwriter) (MIT: only what is connected to the player) and [JustMap](https://github.com/Bulldog83/JustMap) (LGPL-3.0: sky light). No code was copied.

Settings of ours: `mapRooms` in `atw-modern.json`, `rooms` in `atw-overlay.json`. `map3d` in `atw-modern.json`, `diorama` in `atw-overlay.json` on 1.8.9. Without a choice in the file the map is 3D.

## Speed mods

Every version starts with the usual Fabric optimization mods, built around Sodium. `scripts/versions/speedmods.txt` lists
them in order of importance; `speedmods.py` turns that into `speedmods.json` for all versions in about 20 seconds. For
each mod it takes the newest release (then beta, then alpha) made for exactly that Minecraft, checks what the jar
itself needs and breaks, and puts the libraries it requires in front. It prints what it left out and why. To drop a
mod on one version, write `!1.21.11` behind it in the list and the reason above it. `@darwin/arm64` keeps a mod to one system, `~iris`
names a mod it cannot run beside.

A new mod also needs its words in `res/mod-texts.json` ([What a mod does](UI_DESIGN.md#what-a-mod-does)), and an icon named after its Fabric id: draw it in `scripts/generate_mod_icons.py` and list the
file in `res.qrc`. Mods without one get the puzzle piece.

The files are not in the package, because of their licenses. `launch/speedmods.cpp` downloads what is missing from
Modrinth before a start, all at once, checks size and SHA-512, and says how far it is in the launch animation and the
launcher window. Without internet the game starts without them and the next start tries again.

`core/mods/gamemods.cpp` owns `data/games/<version>/mods`:

- `atw-speed.json` says which files are ours. A newer pick replaces our older file once it has arrived; a mod that is
  no longer picked goes. A file whose hash is not the one we put there belongs to the player and is never touched.
- A jar the player added with the same Fabric id counts instead of ours.
- `atw-off.txt` lists the jars switched off, one name per line. The game's Mods page and the launcher's Mods tab
  (Manage) both write it. Only a start renames files, `X.jar` to `X.jar.disabled` and back. A speed mod on the list is
  not downloaded, also when the pick changes.
- A speed mod whose library is off or missing waits for that start, because Fabric would refuse to start the game.

### With ATW and Lunar

Tested together with Lunar and ATW on December 22, 2026: outlines, HUD, menus, Packs page with a pack, Lunar's editor
and every settings page. Measuring them is separate work. None of them needs a config of ours.

| | 26.4.1 | 1.21.11 | 1.16.5 |
| --- | --- | --- | --- |
| Sodium, Lithium, Entity Culling, FerriteCore, ModernFix, Iris | yes | yes | yes |
| ImmediatelyFast, BadOptimizations, ScalableLux, Better Block Entities | yes | yes | no build |
| Krypton | no build | yes | yes |
| More Culling, which needs Cloth Config | no build | yes | no build |
| Phosphor (in place of ScalableLux; the two exclude each other), LazyDFU | | | yes |

Measured on December 22, 2026, on one PC with nothing else open (1920x1080, 16 chunks, average of two runs, FPS / 1% low; the
last column is the default set with the ATW pack, connected glass and random mobs):

| | No speed mods | Sodium alone | Default set |
| --- | --- | --- | --- |
| 26.4.1 looking around | 2331 / 626 | 2924 / 839 | 2785 / 911 |
| 26.4.1 80 players and 40 mobs | 721 / 327 | 977 / 378 | 1073 / 433 |
| 1.21.11 looking around | 1146 / 345 | 1945 / 585 | 2172 / 537 |
| 1.21.11 80 players and 40 mobs | 595 / 199 | 699 / 225 | 1042 / 333 |
| 1.16.5 looking around | 826 / 291 | 1334 / 461 | 1321 / 461 |
| 1.16.5 80 players and 40 mobs | 184 / 68 | 260 / 157 | 322 / 132 |

Neither the pack, nor glass and mobs, nor Entity Culling made a difference beyond the noise of about 10 percent. Entity Culling
has nothing to hide in these open scenes. A forgotten game in the background halved every number once: `tasklist` first.

On a weak laptop (Intel i5-1135G7 with its Iris Xe graphics, Linux, 1920x1080, 10 chunks, runs taken in turns with `rounds.py` on December 23, 2026;
average FPS / 1% low):

| | No speed mods | Default set |
| --- | --- | --- |
| 1.21.11 looking around, 3 runs | 152 / 53 | 172 / 64 |
| 1.21.11 crowd of 40, 3 runs | 178 / 65 | 250 / 82 |
| 26.4.1 Vulkan, looking around, 2 runs | 156 / 62 | 163 / 56, within the noise |
| 26.4.1 Vulkan, crowd of 40, 2 runs | 206 / 82 | 237 / 103 |

With the set, 26.4.1 averages about 5 percent more on OpenGL there, but its 1% lows are lower than on Vulkan in both scenes. So the game's own choice, Vulkan, stays.

Particle Core works too, but is off the list: 11 MB with its two libraries, and nobody has measured a gain yet.

- Outlines win over culling at the game's own two questions, not in any mod: `EntityCullMixin` answers after Sodium
  whether an entity is in view, `SectionCullMixin` whether its part of the world was ever built. Entity Culling
  asks for the glow itself. Don't use its whitelist function: on 1.16.5 a whitelisted player that was already
  hidden stays hidden. `Culling` in the test driver (`culling`) reports what really reached the renderer.
- ImmediatelyFast draws the plain copy of an invisible player's outline after the colored one, which made it white
  on 1.21.11; `InvisibleTintMixin` colors both from 1.21.9, where the game draws it that way.
- Fabric API for 1.16.5 to 1.18.2 comes from Modrinth. Lunar's mirror has files of the right name there without
  any module, and mods that need them start halfway: Entity Culling then only works while the camera moves.
- ImmediatelyFast's author lists Lunar as unsupported, without a reason. That outline is all we found broken.
- VulkanMod 0.6.8 on 1.21.11 (instead of Sodium, Iris and Better Block Entities) runs with our menus, HUD and Lunar's
  editor, but swaps red and blue in every outline, so a red team looks blue. Its mistake, not worked around.
- ModernFix on 1.18.2, 1.19.2 and 1.20.1 to 1.20.3 repairs leaked buffers by freeing them, but Lunar has freed them
  already, and the game goes down (`UnsafeBufferHelper.free` on the finalizer thread in `hs_err_pid*.log`). So the
  launcher starts every version with `-Dmodernfix.config.mixin.bugfix.buffer_builder_leak=false`.
- Most mods keep their config in `data/lunar/offline/multiver/config`, the folder the game starts in, so one file
  serves every version. Sodium on 1.16.5 uses the version's own folder.
- Lunar listens for a new key only while its own page is open, so our rows record it and send Lunar's name for it:
  `KEY_H`, or an object with `value`, `shift`, `control`, `alt` and `modifier` for settings that take combinations (`Option.bind`).
- Our menus open with Lunar's own menu key, `modMenu` in its controls, also when the player changes it.
- The Mods page opens a mod's settings through Mod Menu's API, whose names ATW brings along. Our copy must have every
  method of the real one, because with Mod Menu installed the game takes either for everybody. Libraries are
  recognized by Mod Menu's own mark. Sodium has no entry, so its Video Settings page stands in, also for mods with
  a tab there. BadOptimizations opens its text file instead of a page; that is all it has.

## Launch animation

The opening and the closing fade (`launch/launchshow.*`, `launch/closefade.*`) run for every version with our menus. Both
sides speak through small files in `data/tmp/launch-show`, listed in `launchshow.h`. On Windows the window is found by its class:
`LWJGL` on 1.8.9, `GLFW30`, and `SDL_app` from 26.3; elsewhere by the game's process (`util/gamewindow.h`). How long a start takes is remembered per version.

On all of these versions Lunar loads the game's files behind its own splash, before the game's first frame, and cancels
Minecraft's loading screen until its menu is up (`LoadingMixin` therefore only sees later loading, such as new resource
packs). `game/FirstFrames` paints our loading screen over that splash: `PresentMixin` hooks the place where a finished
picture goes to the window, and `Raster` draws the page on the processor, because no renderer is ready yet. The bar is
Minecraft's own count of what is loaded, and the launcher hears it too. The menu then takes over (`Loading.missed`).

The install puts ATW's logo and name into Lunar's own files (`Brand` in `modern/start`), as the build does for 1.8.9.
A resource of the same name in our mod does not win over Lunar's.

## When the game stops by itself

A window names the mod or the cause that probably did it and offers to start without it: [CRASH_HELP.md](CRASH_HELP.md).

## Accounts

`data/lunar/settings/game/accounts.json` has the same form as the file of 1.8.9. The launcher writes both, always the
same, without the `refreshToken` key, and takes over a switch made in either. This Lunar no longer talks to
Microsoft: it asks its own launcher to renew an account before every switch and when one is added, and refuses without it.
So `link/LunarAccounts` switches on Lunar's own objects, with the token our launcher has renewed. "Add account"
starts `atw-launch --sign-in --from-game`: the same sign-in window as in the launcher, over the game. It writes the new
account into both files, Lunar reads its file again and the game switches to it. "Sign in again" on an expired account
goes the same way. Because the key is missing, Lunar marks
the current account as invalid, so the list goes by whether the token has expired.

## One page for every mod

The Mods page lists ATW's mods, the player's own Fabric mods and Lunar's. Three sources:

- `ModList` for ours.
- `link/OtherMods` for jars in the version's mods folder. A mod made for Mod Menu hands over its settings screen
  through the two small interfaces in `com.terraformersmc.modmenu.api`, so Mod Menu is not needed.
- `link/LunarMods` for Lunar's. Its names, words and choices come from Lunar's menu page, a web page (WebKit, no
  network) in which `modern/ui/atw.js` runs. The script speaks through the page's console, which Lunar writes to the
  game's log (`link/Bridge` listens there and keeps those lines out of the files); we answer in `atw-state.json`
  beside the page. The same way it lists, switches, adds and removes accounts.
- The page's copy of a mod's settings is often old and it cannot switch mods, so `link/LunarParts` reads and changes
  Lunar's own objects. They are found by the few names Lunar does not scramble (`getId`, `isEnabled`,
  `setEnabled`, `get`, `update`, `reset`). `scripts/versions/lunarnames.py` finds the one class to start from.

Lunar's editor for places on screen stays Lunar's, with our menu in its middle. Profiles are a page of ours on Lunar's own list (`link/LunarProfiles`). Right Shift opens our Mods
page, also from our menus. In a world Lunar's key opens its editor first; `Menus` recognizes that page by the setting
`MOD_MENU_KEYBIND` it holds and puts ours there. What of Lunar's may be seen at all is in [BRANDING.md](BRANDING.md#lunars-look-never-shows). The key itself is fixed in our code
(`AtwScreen.MENU_KEY`): a player who changes it in Lunar's controls gets the new key in a world only.

## Renderer

Zink is for 1.8.9 only, because it brings nothing elsewhere. It first looked broken: 1.21.11 ran at 14 FPS. From
the 1.21.5 to 1.21.8 changes on, Minecraft uses OpenGL's direct state access, and with it Zink 26.3.2 waits about
126 ms at every second frame before showing it, even in an empty menu. `MESA_EXTENSION_OVERRIDE=-GL_ARB_direct_state_access`
removes the wait. Then Zink is as fast as NVIDIA's OpenGL on plain 1.21.11, and slower with Sodium.

From 1.21.2 Minecraft drops to 30 FPS after a minute without input. Set `inactivityFpsLimit` to
`minimized` in both option files before measuring.

### Metal on the Mac

26.3, 26.4 and 26.4.1 start with [Pure Metal](https://github.com/imCinq/pure-metal) (imCinq, Apache-2.0), a speed mod that only the Mac gets. It draws where the
game's Graphics API is left on "Default". Everything else there draws with Apple's OpenGL.

- **Iris and Pure Metal exclude each other**: Iris 1.12 knows OpenGL and Vulkan and ends the game on any other renderer. `speedmods.txt` says so with
  `~iris`, and `GameMods::holdBack` lets one of them wait before each start, by what `ShaderFiles::renderer` says. A player's own Iris always wins.
- So the Shaders page says that shaders need OpenGL and offers it for the next start; from there "Use Metal" leads back.
- **Fall-back**: a start with Metal that does not reach the menu makes Minecraft itself write "opengl" into `options.txt`. Without the mod (switched off,
  not downloaded, held back) the launcher passes `--graphicsBackend opengl`, because 26.4's own choice, Vulkan through MoltenVK, stutters.
- `ShaderFiles::renderer` and the looks say `apple` for Apple's OpenGL, `vulkan` for MoltenVK and `metal` for the mod.

Measured on December 23, 2026: M3 Pro, macOS 27.0.1, on power, 2560x1440 in a window, 12 chunks, Lunar with our mods, runs in turns; median average FPS / 1% low
while turning in a village, and with 40 players. Without a number of runs it was one.

| | Turning | 40 players |
| --- | --- | --- |
| 26.4.1 Pure Metal 1.4.0 (3 runs) | **847 / 434** | **773 / 430** |
| 26.4.1 Apple's OpenGL (4) | 438 / 164 | 350 / 144 |
| 26.4.1 Vulkan, MoltenVK (3) | 347 / 46 | 353 / 61 |
| 26.4.1 Ciderlight 0.1.21, no Sodium (2) | 557 / 90 | 647 / 91 |
| 26.3 Pure Metal 1.1.1 (3) | **956 / 447** | **883 / 438** |
| 26.3 Apple's OpenGL (3) | 640 / 195 | 464 / 149 |
| 26.3 mcopt 0.3.0-alpha.2, no Sodium (3) | 987 / 215 | 942 / 232 |
| 26.3 MineMetal 0.1.3 (3) | 751 / 425 | 840 / 378 |
| 26.3 Nativium 1.0.0 | 846 / 168 | 779 / 168 |
| 26.3 Mine2Metal 0.0.2 | 608 / 348 | 544 / 276 |
| 26.3 Ciderlight 0.1.21, no Sodium | 582 / 102 | 682 / 97 |
| 26.3 Vulkan, MoltenVK | 410 / 48 | 445 / 50 |
| 26.3 Metallum 0.0.25 | 391 / 51 | 400 / 51 |
| 1.21.11 Apple's OpenGL | 646 / 200 | 400 / 140 |
| 1.21.11 Mesa Zink on KosmicKrisp | 197 / 85 | 233 / 106 |

Pure Metal draws every counted frame completely and shows one whenever macOS has a free picture. macOS gives a window that is not the active program about half as many
pictures, so bring the game to the front before measuring. MetalCraft (1.21.11) does not start beside Lunar and Sodium: both rewrite the same class of Sodium.
Anneal updates itself and can send reports, Cadence starts other programs, MetalRender may not be passed on; none of them was run. Zink on 1.8.9 was not measured.

## Shaders

A page in the game, "Shaders": a few looks as large pictures, a preview over the whole window, a trial over the open world. Off comes first and is
the default. The launcher has them as a plain list inside Packs. Two engines draw them, OptiFine on 1.8.9 and Iris everywhere else, and the
page is the same for both.

| Part | What it does |
| --- | --- |
| `res/shader-looks.json` | The looks: name, one line, weight, the pack's own Low, Medium and High, files by hash, and on which version and renderer each was seen working |
| `src/core/shaders/shaderdesk.*` | Which looks are offered, every word, downloads, questions. The launcher's list and, through `atw-launch --shaders` (`shaderservice.h`), the game's page |
| `src/core/shaders/shaderfiles.*` | What Iris and OptiFine read: the pack in use, a pack's settings, the renderer in `options.txt` |
| `Shaders`, `ShaderLink`, `ShadersPage`, `ShaderPreview`, `ShaderTry`, `ShaderPictures` in ATW Rebrand | Loading a pack in the game, watching over it, the pages and their pictures; shared by 1.8.9 and the newer versions |
| `GameShaders`, one in ATW Rebrand and one in `modern/` | OptiFine and Iris behind the interface `ShaderEngine`, by reflection |

- **A look is offered only where it was seen**, in a world, with outlines, minimap and world marks. After looking, write it down:
  `python scripts/versions/shaderlooks.py seen 26.4.1 vulkan mellow makeup reimagined unbound bsl`. It replaces what was written for that version
  and renderer, so name every look that works. `... files` takes the packs' newest files.
- Packs come from Modrinth to the player's own computer when a look is clicked, and are checked by SHA-512. They are never in our package:
  most may not be passed on. They lie in `shaderpacks` in the version's game folder, beside the player's own.
- Low, Medium and High are profiles of the packs. `ShaderFiles::setProfile` writes one into `<pack>.txt`, which Iris and OptiFine
  both read. The first one is chosen by the graphics card's memory; after that only the player changes it. A look's own names for
  the three stand in the list. Below 50 FPS the page and one line in the chat offer something lighter: a lower step, then a lighter look, then Off.
- `light` means 60 FPS and more on Low on a laptop with Intel Iris Xe at 1920 x 1080, `heavy` less than that. On a computer with less than 3 GB
  of graphics memory the page says "Too heavy here" for the heavy ones. Nothing is chosen by itself.
- The pictures show Minecraft, so they are not in the repository: `res/menu/shaders`, copied to `branding/shaders`, which the game gets as
  `-Datw.shaders`. `<look>-<place>.jpg` (1920 x 1080; places are day, sunset, night, rain, water, cave, nether) and `<look>-card.jpg`, with
  `off` for Minecraft without shaders. One set serves all versions. Without them the pages show colors.
  `scripts/scenes/lookset.py SHOTS OUT` makes them from 4K shots taken with the picture tools.
- 26.2 and later draw with OpenGL or Vulkan (`preferredGraphicsBackend`). If looks were seen with one only, if one failed, or on an AMD card on Windows,
  where Iris itself recommends OpenGL, the page offers "Use OpenGL". It counts from the next start.
  Iris for 26.2 ends the game while it starts with Vulkan, so while Iris is on, 26.2 starts with OpenGL and the page says so (`ShaderFiles::beforeStart`).
- All five looks were seen on every version, except: MakeUp has wrong colors on 1.16.5 and is white on 1.17.1, and Mellow stays black on 1.16.5 and does nothing on 1.17.1.
  BSL works on 1.16.5 with NVIDIA, not with Mesa on Linux, where the page turns it off again.
- On the Mac looks were seen on 26.4.1 (Vulkan through MoltenVK), 1.21.11 and 1.20.1 (Apple's OpenGL): all five, with outlines and minimap. On 1.16.5 none works with Apple's
  OpenGL ("Buffer blending is not supported on this platform") and the page turns each off again. The other versions were not looked at there, so they offer none.
- 1.8.9: outlines, optimal zone and paths are drawn after the pack has finished its picture, against the pack's depth (`AfterShaders` in Overlay).
- Fast Render, antialiasing and anisotropic filtering stop OptiFine's shaders, and its Render Quality above 1 draws the world at up to four times the pixels. They
  go off with a look and come back with Off.

### What the looks cost

Frames per second on that laptop (Mesa 26.2, full screen, the same view while turning, December 2026). Without a look the first and the last
measurement differ, probably because the world is still loading at the first.

| | 1.21.11 OpenGL | 26.4.1 Vulkan | 26.4.1 OpenGL |
| --- | --- | --- | --- |
| Off, before and after | 153, 237 | 160, 204 | 156, 234 |
| Mellow Low, Medium, High | 121, 91, 77 | 85, 84, - | 101, 100, - |
| MakeUp Low, Medium, High | 88, 67, 31 | 79, -, - | 89, -, - |
| BSL Low, Medium, High | 37, 32, 26 | 33, -, - | 39, -, - |
| Complementary Low, Medium, High | 30, 23, 17 | 24, -, - | 30, -, - |
| Complementary Unbound Low, Medium, High | 30, 23, 18 | 24, -, - | 33, -, - |

### When a pack takes the game down

`atw-shader-loading` in the version's game folder (`data/games/<version>`, for 1.8.9 `data/home/AppData/Roaming/.minecraft/lunarclient`) is there while a
pack is new to the running game: the game writes it when the pack is about to be built and removes it once the world was
drawn with it for three seconds, when the pack turns out not to work, and when the game is closed as usual. **If the game has ended and the file is
still there, the game died with that pack.** Its first line is the pack's file, its second a name to show. The next start removes it, turns shaders
off and says so on the page (`ShaderFiles::beforeStart`). `src/core/shaders/shaderfiles.h` is where this is defined.

A pack that only fails to load goes off again at once, with a sentence.

## Resource packs

The launcher's Packs tab and the game's Packs page show the packs of the chosen version. The
format comes from the game itself (`packFormat` in the catalog). Newer games write
`file/<name>` and accept a range of formats; `packselection.cpp` and `packbook.cpp` follow both
ways. When a new version appears, add its format to `packversion.cpp` for the words in the list.

## ATW pack and custom item textures

1.8.9 starts with the private "ATW's Pack". `scripts/versions/pack/` turns that ZIP into an interface pack for each other
version; blocks stay Minecraft's. **The pack and everything made from it is private: never commit it, not even a picture.**

```powershell
python scripts/versions/pack/convert.py "PACK.zip" --cache CACHE --out PACKS   # all versions in about 20 s
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS --packs PACKS
```

- `CACHE` is the folder of `modern/tools/setup.py`; a client jar missing there comes from Mojang. The converter reads names, layouts and the pack format from each
  version's own `client.jar` and refuses a file name the version does not know, so a new version needs no list.
- `names.py`: what pictures were renamed to, and where the single pictures of 1.20.2 sat in the old sheets.
- `paint.py`: how the pack draws. Minecraft's screens use the same few grays for panel, slot and edge everywhere; a screen the
  pack never had is redrawn from those as lines (like the pack's crafting table) or as dark panels (chest, inventory).
  Where a screen still looks as in 1.8.9, the pack's own pixels are used.
- Two things differ from 1.8.9 so that everything can be read: screens made of lines have a light dark ground, and their
  titles are light (`assets/atw/look.json`, read by the mod's `TitleMixin`; other packs keep dark titles).
- Until 1.21.1 Minecraft draws most screens without transparency; with the pack on, `ClearScreenMixin` turns it on.
- `--extras glass,mobs,sky` also adds the pack's connected glass, random mobs and sky under `assets/minecraft/optifine`, for
  the mods that read them. The sky alone is 15 MB per version. Seen working on 1.20.1, 1.21.11 and 26.4.1 with all speed mods:
  Continuity for glass (not on 1.16.5 and 1.21.9; Sodium before 0.6 also needs Indium), Entity Texture Features for mobs, and
  Nuit with Nuit Interop for the sky. Where Nuit Interop is missing (1.21.3, 1.21.5 to 1.21.10) Skyboxify does the same.
- Left out: the pack's language file, blocks, chests, and mobs whose model unfolds differently today.
- The launcher turns the pack on at the first start of a version (`PackSelection::applyDefault`), as on 1.8.9. A saved list,
  even an empty one, is a choice and stays.

`modern/.../cit/` gives every version MCPatcher's and OptiFine's custom item textures, for any pack with
`assets/minecraft/{mcpatcher,optifine}/cit`. When packs load, `Maker` turns each rule into an ordinary item model in a
small pack in memory (`CitPack`), and the game bakes it like its own, whatever the renderer. `Cit.find` then only picks the model: by
item first, and the answer stays on the stack until its name, lore, damage, count or enchantments change. Names and lore are turned
back into text with color codes, because that is what rules are written for. Old names, numbers and damage values
go through the tables Minecraft itself uses to update old worlds.
Until 1.21.3 the game has to be told which models to bake (`CitBakeMixin`). Ours go in after its own items: Fabric's loader gets
ready somewhere at the start of that list, at another place in each version, and turns earlier models into the pink and black one.

Supported: `items`/`matchItems`, `damage`, `stackSize`, `enchantmentIDs`, `enchantmentLevels`, `nbt.display.Name`, `nbt.display.Lore`
(plain, `pattern:`, `ipattern:`, `regex:`, `iregex:`, `!`), `weight`, `texture`, `texture.<name>`, `model`. Not supported: `type=armor`,
`type=enchantment`, other `nbt.` rules, `damageMask`, `hand`; such a rule is left out and named in the log. A rule with only a
picture also works on blocks, which OptiFine 1.8.9 ignores.

Tests without Minecraft files: `scripts/tests/test_pack_convert.py` (needs Pillow) and `scripts/tests/test_cit_rules.py` (needs a JDK and Gson).

## Capture programs and Vulkan

OBS and Overwolf install Vulkan layers that load into every Vulkan game, even while they are
closed. OBS's hook from March 2024 crashed 26.4.1 once (`graphics-hook64.dll`, access violation).
From 26.4 the launcher turns off both capture layers for the game with their own switches,
so record these versions with a window or screen capture. `ATW_KEEP_CAPTURE_LAYERS=1` in the
environment leaves the layers on.

## Testing

**Menus.** `scripts/tests/menu_pictures.py NEW APPROVED --sheet S.png` compares pictures of our pages, VERSION/PAGE.png, with approved ones and
names what changed. `scripts/tests/launcher_pictures/run.py` takes the launcher's pages without a window. The pictures show Minecraft, so they
stay outside the repository.

**Speed.** `scripts/benchmarks/rounds.py` runs setups in turns, three times each, waits for a calm computer before every run and calls a
difference real only when all runs of one setup beat all of the other by more than runs of the same setup differ. Start a measurement with
the driver's `settle SECONDS`, which waits until every chunk in view is built.

**Connections.** `scripts/tests/connect` has a made-up server that breaks off in every way and runs 1.8.9 and the newer versions through it; its README says how.

**Broken parts.** `fail MINIMAP PATHS` makes parts throw, `fail` ends that, `works` lists which are on.

`modern/build.py --test` adds a driver (`modern/src/test`) that follows steps from the file in
`-Datw.selftest`: press buttons by name, create a world, place players only this client sees,
walk, draw a bow and report. `point`, `find`, `use`, `size`, `scale` and `loadpacks` cover the menus; `settings` counts the settings of each group, `group NAME` opens one, and `set ID flip`, `step 1`, `slide 0.5`, `reset`, `press` or `write WORDS` uses one. `-Datw.slowStart=MS` holds
every startup frame for pictures. The game answers on its log. From 26.3 the game drops key and mouse messages sent
to a window without focus, so on a hidden desktop use the driver's `keyevent` and `clickat`. Test packages need an empty server
list and volume 0. Settings copied from another package can name that package in
`jvmArgs`, for example as a GC log path; remove it, or the test writes there.

## Bringing a copy up to date

`scripts/update_copy.py NEW COPY --backup FOLDER` puts the program of a new package into a copy somebody plays with, on Windows, Mac and Linux. Sign-ins, settings,
profiles, options, servers, worlds, packs, screenshots, skins and downloaded versions stay. Close the game and the launcher first. `--dry` only counts.
`scripts/tests/test_update_copy.py` tests it.
