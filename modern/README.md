# The ATW mod for newer Minecraft versions

One Fabric mod for every version but 1.8.9: how the sources are laid out, how it works with Lunar, and how to test it. Adding a version and the whole build are in
[docs/VERSIONS.md](../docs/VERSIONS.md#add-or-refresh-a-version).

```powershell
python modern/build.py --cache CACHE --out MODS --java JAVA25/bin/java.exe 26.4.1 1.21.11 [--test]
```

## One set of sources

`src/main/java` serves every version. Lines between `//#if MC >= 12100` and `//#endif` are kept per version; 1.21 is 12100 and 26.4.1 is 260401. `//#only RULE` in
the first line keeps a whole file to some versions. A place a mixin reaches for can be missing in one version and still compile, so every build looks
them all up in that version's jar (`tools/Hooks.java`) and fails by name. Keep these marks inside `game/` and `mixin/` where possible, so that features never ask for the version.

| Folder | What is in it |
| --- | --- |
| `game/` | `Canvas`, `Pixels`, `Mc`, `View`, `Keys`: drawing, pictures, the renamed parts of the game, where a point of the world is on screen, keys. The loading screen and the settings |
| `feature/` | the mods |
| `menu/` | `AtwScreen` passes frames, clicks and keys on; `Menus` puts our menus in the place of Minecraft's and Lunar's |
| `link/` | everything that talks to Lunar and to other mods |
| `mixin/` | the hooks. They only say where; the work is elsewhere |
| `crowd/` | [things in hands and bodies as copies](../docs/PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). The core without game classes is in [`fast/`](../fast) |
| `shaders/` | [what we change below a shader pack](../docs/SHADERS.md#below-a-pack). `tools/setup.py` fetches Iris and Sodium to compile against |
| `cit/` | [custom item textures](../docs/PACKS.md#custom-item-textures) |
| `old/`, `com/atw/rebrand/skin` | what the shared menu pages stand on |
| `start/` (beside `src`) | [`ATW-start.jar`](../docs/FAST_START.md): caches and the changes in Lunar's own files |

- **The menu pages are those of 1.8.9.** `build.py` compiles the files listed in `SHARED` from `weave-mods/atw-rebrand` as they are and points their imports at the
  stand-ins in `old/`. The layer under them (`Paint`, `Backdrop`, `Sprites`, ...) is here, in the same package. **Change a shared page and both clients change.** The
  [map](../docs/MAP.md) and the stats code are shared too.
- `Canvas.draw(Batch, texture)` is the one drawing call of the menus: rectangles with a color at each corner, or a picture. The player on the Skin page is drawn on
  the processor (`LookModel`), so no renderer has to know it.
- **Lunar shows a picture of the HUD for 50 ms.** What moves with the view (the map, Aim Point, Arrow Path, Level Head tags) is drawn in `Atw.fresh`, under the HUD and in every frame. `Atw.hud` is inside that
  picture. Which hook is where: [MAP.md](../docs/MAP.md#fresh-in-every-frame).
- Lines in the world are drawn on the HUD, from where `View` says a point is. So they need no renderer and work the same with OpenGL, Vulkan and Metal. Outlines use
  Minecraft's own glowing effect.
- Minecraft 26.3 moved from GLFW to SDL3 and numbers keys differently. Settings keep GLFW's numbers; `Keys` translates.
- `ATW-look.jar` holds pictures, letters, icons and sounds for all versions.

## The mods

`ModList` has the switches. The launcher's Mods tab and the game must agree on which mods a version has; `res/mod-texts.json` says it with `only`.

| Mod | On newer versions |
| --- | --- |
| Minimap | Lunar's minimap mod with our map in it: [MAP.md](../docs/MAP.md#one-minimap) |
| Player Outlines, Aim Point, Arrow Path, Base Alerts | as on 1.8.9, but outlines instead of filled silhouettes |
| Level Head | Bed Wars stats above players. Tab list tags, chat lookups and the game overview exist only on 1.8.9 |
| Safe Walk | the same |
| Client badges | [the same](../docs/CLIENT_MARKS.md), a setting and no mod |
| No Hit Delay | removes the wait after a miss. The attack cooldown of 1.9 stays, because the server decides it |
| Raw Input, Audio Follow | not here: part of Minecraft since 1.13 and 1.18 |
| Render Boost | not here: it rewrites 1.8.9's renderer. [Speed mods](../docs/SPEED_MODS.md) do this |

**Everything a hook calls goes through `Part.run` or `Part.ask`**, also questions the game asks while drawing: an error there would end the game. Five errors within
ten seconds switch a part off. A line in the chat says so, and its switch on the Mods page tries it again. It comes back at the next start, but not after three such
starts in a row. `Atw.guard` is for what we cannot do without. On 1.8.9 `OverlayPart` does the same for Overlay.

## Menus and settings

- **Settings tab.** `game/GameOptions` reads every option from Minecraft's own list, known by the key of its name, and sets it as Minecraft's screens do.
  `link/SodiumOptions` is what Sodium and the mods on its page add. `SettingsPage.PLACES` says which group an option is in. A new one shows at the end of General
  until it is named there, and `scripts/tests/test_settings_groups.py` fails.
- **Minecraft's own screens** (options, worlds, servers, confirm, disconnect) get their look from `skin/GameButtons`. Lunar's pages, inventories, chat and signs are
  left alone; other mods' screens keep their background and get our buttons. An error turns it off until the next start.
- Raised buttons are painted once for each height and state and then stretched, because their glow is about a thousand shapes.
- **The loading screen.** Lunar loads the game's files behind its own splash, before the game's first frame, and cancels Minecraft's loading screen until its menu is
  up. So `FirstFrames` paints ours over that splash: `PresentMixin` hooks the place where a finished picture goes to the window, and `Raster` draws on the processor,
  on a thread of its own, because no renderer is ready yet. `LoadingMixin` only sees later loading, such as new packs. The launcher's half:
  [MOTION.md](../docs/MOTION.md#launch-animation).

## Working with Lunar

Lunar's names change with every build, so nothing scrambled is written down. Things are found by what they do or by the few names Lunar keeps (`getId`, `isEnabled`,
`setEnabled`, `get`, `update`, `reset`). `scripts/versions/lunarnames.py` finds the one class to start from. What of Lunar's may be seen at all is in
[BRANDING.md](../docs/BRANDING.md#lunars-look-never-shows).

- **Lunar's mods** on the Mods page (`link/LunarMods`): their names, words and choices come from Lunar's menu page, a web page without network in which `ui/atw.js`
  runs. The script speaks through the page's console, which Lunar writes to the game's log. `link/Bridge` listens there and keeps those lines out of the files. We
  answer in `atw-state.json` beside the page.
- The page's copy of a mod's settings is often old, and it cannot switch mods. So `link/LunarParts` reads and changes Lunar's own objects.
- **The menu key** is Lunar's own (`modMenu` in its controls, usually Right Shift), also when the player changes it, and opens our menu from our pages too. In a
  world Lunar's key opens its editor first. `Menus` recognizes that page by the setting `MOD_MENU_KEYBIND` it holds and puts ours in its middle.
- Lunar listens for a new key only while its own page is open. So our rows record it and send Lunar's name for it: `KEY_H`, or an object with `value`, `shift`,
  `control`, `alt` and `modifier` (`Option.bind`).
- **Accounts** (`link/LunarAccounts`): this Lunar asks its own launcher to renew an account before every switch and when one is added, and refuses without it. So we
  switch on Lunar's own objects, with the token our launcher has renewed. "Add account" and "Sign in again" start `atw-launch --sign-in --from-game`, and Lunar then
  reads its file again. Which tokens the file has: [SIGN_IN.md](../docs/SIGN_IN.md#what-the-game-gets).
- **Connecting** can always be cancelled (`ConnectMixin`, `ConnectThreadMixin`, `AbortMixin`): [CONNECTING.md](../docs/CONNECTING.md).
- **Other mods** (`link/OtherMods`) hand over their settings screens as to Mod Menu: [SPEED_MODS.md](../docs/SPEED_MODS.md#settings-pages-of-mods).
- A resource in our mod does not win over one of the same name in Lunar's jars. ATW's logo and name are therefore put into Lunar's files (`Brand` in `start/`).

## Test it

To try a build in a package, let `package.py` write it in and `atw-launch --install VERSION` fetch it ([DOWNLOADS.md](../docs/DOWNLOADS.md)). By hand: `ATW-VERSION.jar` and `ATW-look.jar` belong in
`versions/mods`, `ATW-start.jar` in `data/lunar/atw-store`.

`build.py --test` adds a driver (`src/test`). It takes steps from the file named in `-Datw.selftest`, one a line, deletes the file, and answers on the log with
`[ATWTEST]`. All steps are the `case` lines of `Driver.java`; the ones to know:

| Steps | For |
| --- | --- |
| `enter`, `press LABEL`, `cmd /...`, `crowd 40`, `fake ...` | getting into the first world, pressing buttons, players only this client sees |
| `settle SECONDS` | waits for two seconds with every visible chunk built. Reports elapsed milliseconds including that confirmation. A timeout invalidates the run |
| `unlimit`, `bench NAME SECONDS still`, `snap NAME` | uncap the world, time the scene, then save the game's own PNG in screenshots. Use `menu` on the title screen or `spin`, `sweep` and `fly` in the world. Reset the view between motions |
| `fighters 40`, `fighters 80`, `traffic 10 8` | grow the local crowd to that many armored players, enable outlines and minimap, then apply ten rotation updates and emit eight critical particles per tick. `traffic 0 0` stops both. These calls exercise the client handler only |
| `places`, `screen` | where everything that can be clicked lies, in pixels of the window, and which screen is open. For clicks from outside, with the system's own pointer: the steps below press inside the game, which also works when a real click does nothing |
| `open`, `show`, `point`, `tap`, `find`, `use`, `size`, `scale`, `loadpacks` | the menus |
| `rows ask`, `list FILE` | every setting and mod into a file, for the [search](../docs/SHARED_PAGES.md#searching) |
| `settings`, `group NAME`, `set ID flip` (or `step 1`, `slide 0.5`, `reset`, `press`, `write WORDS`) | the Settings tab: count, open a group, use one setting |
| `fail MINIMAP PATHS`, `fail`, `works` | makes parts (or pages, such as `MainMenu`) throw, ends that, lists what is on |
| `mapdraws FRAMES`, `mapfilm NAME FRAMES` | how often map, path, aim point and tags are drawn and how long that takes; a picture of each frame while the view turns one degree a frame |
| `kept on`, `kept off` | draws the map and the marks inside the picture Lunar keeps of the HUD, and back, to `bench` both in turns |
| `ground NAME` | waits for the next change of world, then says how many pieces of ground are drawn, and how many after building everything anew. Fewer means that some were lost |
| `bench`, `culling`, `map ...`, `cost` | [measuring](../docs/PERFORMANCE.md#measure), [culling](../docs/SPEED_MODS.md#traps), [the map](../docs/MAP.md#test-and-measure) |

The `BENCH` line includes the full sample and two subsets. `tickFrames` counts frame intervals that include at least one game tick.
`renderFrames` counts those in between. Each nonempty subset reports mean milliseconds and its own 1% low.
Use the full `low1` for the decision. The split helps explain it.

- Use a package of your own with an empty server list and volume 0. Settings copied from another package can name that package in `jvmArgs`; remove that, or the test
  writes there.
- From 26.3 the game drops key and mouse messages sent to a window without focus. On a hidden desktop use `keyevent` and `clickat`.
- From 1.21.2 Minecraft drops to 30 FPS after a minute without input. Set `inactivityFpsLimit` to `minimized` in `options.txt` and Lunar's `optionsLC.txt`.
- `-Datw.slowStart=MS` holds every frame of the start, for pictures. `-Datw.plainMenus=true` leaves Minecraft's menus.
- Compare pictures of our pages, VERSION/PAGE.png, with `scripts/tests/menu_pictures.py NEW APPROVED --sheet S.png`. They show Minecraft, so they stay outside the
  repository.
- Connections that break off: [scripts/tests/connect](../scripts/tests/connect/README.md). Mods that crash on purpose:
  [scripts/tests/crash-mods](../scripts/tests/crash-mods/README.md).
