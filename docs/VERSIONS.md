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
- `package.py` adds to a package made by `scripts/create_portable_bundle.ps1`. It downloads only from
  Lunar, Lunar's Maven mirror, Mojang and Azul, and checks every file against the pin.
- `setup.py` also fetches the Eclipse compiler: the repository's Java 17 cannot read the classes of newer games.
- Lunar keeps old files for a while, not forever. Keep the cache of a release.
- All versions together take about 6 GB, more than one GitHub release asset may have.
- On its first start each version downloads its speed mods and Mojang's libraries. That start also records the class cache
  (see "Fast starts"), and so does the first start after a change of the mods folder.
- `versions/catalog.json` also carries `registry` (Lunar's class found by `lunarnames.py`), `speed` (the version's
  entry in `speedmods.json`) and `ATW-look.jar` among the `mods`.
- `package.py` copies Lunar's menu page `data/lunar/ui/<sha>` to `data/lunar/ui-atw/<sha>` with the files of `modern/ui/`
  and our script tag in it. It makes that copy anew each time, so it follows the pin. Lunar's own folder stays as it is.

Lunar's HUD caching fails on 1.21.6 and 1.21.7 and hides the hotbar with every HUD mod. The launcher
turns it off for these two (`hudCaching` in the catalog). Check them again when their pins change.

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
Run it after `patch_lunar_branding.py`, as `package.py` does.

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
  outside that cache and Lunar's emotes go into `cache/atw-store`. Weave, its mods and OptiFine load as before.
- The window of 1.8.9 is made once, full screen, instead of small first (`FullScreenHook`). The title and pictures of our
  menus are prepared on other threads (`Pictures`, `Wordmark`).

If a plugin answers differently or a cached start ends early, the cache goes, the game leaves with exit code 77 and the launcher starts it
once more; that start records a new cache. After three such starts in a row the mods are left to Lunar's own cache. The notes
are in `cache/atw-starts`. To look for a fault without all this, add `-Datw.classCache=false` to the Java arguments, or
`-Datw.classCache.lambdas=false` for the lambdas alone, and delete the version's folder in `cache`. `ichor-boot.log` stays empty now:
Lunar wrote every line twice. `cache` can always be deleted.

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
- `skin/GameButtons`: the look of Minecraft's own screens (options, worlds, servers, confirm, disconnect). `BackdropMixin`,
  `ListMixin`, `ButtonMixin`, `SliderMixin` and the like only say where. Lunar's pages, inventories, chat and signs are left alone;
  other mods' screens keep their background and get our buttons. An error turns it off until the next start and logs one line.
  Raised buttons are painted once for each height and state and then stretched, because their glow is about a thousand shapes.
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

## Speed mods

Every version starts with the usual Fabric optimization mods, built around Sodium. `scripts/versions/speedmods.txt` lists
them in order of importance; `speedmods.py` turns that into `speedmods.json` for all versions in about 20 seconds. For
each mod it takes the newest release (then beta, then alpha) made for exactly that Minecraft, checks what the jar
itself needs and breaks, and puts the libraries it requires in front. It prints what it left out and why. To drop a
mod on one version, write `!1.21.11` behind it in the list and the reason above it.

A new mod also needs a name and one plain line in `res/fabric-mods.json`, which the launcher's Mods tab and the game's
Mods page both read, and a picture named after its Fabric id: draw it in `scripts/generate_mod_icons.py` and list the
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
sides speak through small files in `data/tmp/launch-show`, listed in `launchshow.h`. The window is found by its class:
`LWJGL` on 1.8.9, `GLFW30`, and `SDL_app` from 26.3. How long a start takes is remembered per version.

On all of these versions Lunar loads the game's files behind its own splash, before the game's first frame, and cancels
Minecraft's loading screen until its menu is up (`LoadingMixin` therefore only sees later loading, such as new resource
packs). `game/FirstFrames` paints our loading screen over that splash: `PresentMixin` hooks the place where a finished
picture goes to the window, and `Raster` draws the page on the processor, because no renderer is ready yet. The bar is
Minecraft's own count of what is loaded, and the launcher hears it too. The menu then takes over (`Loading.missed`).

`package.py` puts ATW's logo and name into Lunar's own files with `scripts/patch_lunar_branding.py`, as the build does for 1.8.9.
A resource of the same name in our mod does not win over Lunar's.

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

Lunar's editor for places on screen, and its profiles, stay Lunar's ("Edit HUD", "Profiles"). Right Shift opens our Mods
page, also from our menus. In a world Lunar's key opens its editor first; `Menus` recognizes that page by the setting
`MOD_MENU_KEYBIND` it holds and puts ours there, unless "Edit HUD" asked for it. The key itself is fixed in our code
(`AtwScreen.MENU_KEY`): a player who changes it in Lunar's controls gets the new key in a world only.

## Renderer

Zink is for 1.8.9 only, because it brings nothing elsewhere. It first looked broken: 1.21.11 ran at 14 FPS. From
the 1.21.5 to 1.21.8 changes on, Minecraft uses OpenGL's direct state access, and with it Zink 26.3.2 waits about
126 ms at every second frame before showing it, even in an empty menu. `MESA_EXTENSION_OVERRIDE=-GL_ARB_direct_state_access`
removes the wait. Then Zink is as fast as NVIDIA's OpenGL on plain 1.21.11, and slower with Sodium.

From 1.21.2 Minecraft drops to 30 FPS after a minute without input. Set `inactivityFpsLimit` to
`minimized` in both option files before measuring.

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

`modern/build.py --test` adds a driver (`modern/src/test`) that follows steps from the file in
`-Datw.selftest`: press buttons by name, create a world, place players only this client sees,
walk, draw a bow and report. `point`, `find`, `use`, `size`, `scale` and `loadpacks` cover the menus. `-Datw.slowStart=MS` holds
every startup frame for pictures. The game answers on its log. From 26.3 the game drops key and mouse messages sent
to a window without focus, so on a hidden desktop use the driver's `keyevent` and `clickat`. Test packages need an empty server
list and volume 0. Settings copied from another package can name that package in
`jvmArgs`, for example as a GC log path; remove it, or the test writes there.
