# Change a 1.8.9 Weave mod

The one guide for the mods in `weave-mods`: build, install, what they share, and how a setting gets into the menu. Then read the README of the mod you change.
The mod for newer Minecraft versions is in [`modern`](modern/README.md); `weave-mods/optimal-zone/src/main/java/com/atw/optimalzone/map` is compiled into both.

Everything is for Lunar's Minecraft 1.8.9 with Weave Loader, API and Gradle plugin 1.4.1 and Java 17. Keep these versions together: mods for Weave 0.2.6 do not load.

## Build and install

From the repository root in PowerShell 7:

```powershell
./scripts/build_mods.ps1 -Modules optimal-zone -JavaHome C:/path/to/jdk-17
./scripts/build_mods.ps1 -Modules optimal-zone -JavaHome C:/path/to/jdk-17 -Install
```

The first command builds and tests and replaces nothing. `-Install` also copies the jar to `weave-mods/runtime` and `build/data/home/.weave/mods`, keeps the old ones under
`upgrade-work/integration/backups` and leaves a switched-off mod switched off. Restart Minecraft to load it. Your own `%USERPROFILE%/.weave` has nothing to do with this package.

The default build set is LevelHead, Rebrand, RawInput, NoHitDelay, Overlay,
Render Boost, Safe Walk and Low Ping Feel. Select the optional Audio Follow with
`-Modules atw-audio-follow`.
Without `-JavaHome` it takes `runtime/java`, which a fresh clone does not have. `-Offline` requires populated caches.

Some tests need the game itself and are skipped without it: `ATW_BAKED` names a package's `bake.cache`, `ATW_LUNAR_JAR` names the pinned `lunar.jar`, `ATW_NAMED_JAR` and `ATW_OPTIFINE_JAR` the ones Rebrand's build file describes.

In a package the game's log is `data/home/.lunarclient/offline/multiver/logs/latest.log`, the launcher's are in `logs/launcher`. Take single lines out of them: they can hold account data.

## What the mods share

- **Chat commands.** LevelHead has the only bridge that turns an outgoing chat packet into a command, for all mods, also while its own tags are off. Typed commands reach Weave's chat event by themselves; Lunar's
  auto-text hotkeys send the packet directly. If a hotkey's command arrives at the server as an unknown one, look at the bridge (`ATWLevelHead`, `ChatPacketOrigin`), not at the command. A second bridge would run
  each command twice.
- **Leave `GuiScreen` and the clipboard methods alone.** A broad hook there once ended the game with a `VerifyError`.
- **No Minecraft class before `init()`.** Constructors and `preInit` run before the game's classes may load. Build everything that needs the game in `init()`.
- **A hook that does not recognize the code leaves it alone** and says so in the log. Lunar and OptiFine rewrite the same methods, so check the instructions you replace, and require exactly one match.
- **After a new 1.8.9 build of Lunar** check what depends on its scrambled names: Overlay's `LunarNames` ([Overlay](weave-mods/optimal-zone/README.md#one-minimap)), the
  [name parse cache](weave-mods/atw-render-boost/README.md#the-name-parse-cache) and [Rebrand](weave-mods/atw-rebrand/README.md).
- **Files** a mod keeps go to `.weave` under Java's `user.home`, which the launcher points at the package's `data/home`. Keys and tokens never go into the source or the log.
- **Lookups on servers of others** go through LevelHead's cache for each mode. Do not ask past it.
- Overlay draws each player once ([its rules](weave-mods/optimal-zone/AGENTS.md)). Do not draw players a second time from another mod.
- Nothing may change what the server sees ([Performance](docs/PERFORMANCE.md#rules)).

Which speed tricks are on, and what was tried without gain: [Performance](docs/PERFORMANCE.md). A trick that is off stays off unless the task is to measure it.

## Add a setting or a mod

- **A setting:** one row in the mod's `*Settings` class ([all keys and types](weave-mods/MODULE_SETTINGS.md)). Change the value through the same code as the mod's command, so both save alike.
- **A new mod:** a folder with a Gradle wrapper, `META-INF/atw-module` and a `*Settings` class. Then name it in
  - `scripts/build_mods.ps1` (allowed names, the default set, `$outputs`) and `scripts/verify_portable_bundle.ps1`
  - `.gitignore`, which leaves out everything under `weave-mods` it does not list
  - `src/core/mods/weavemods.cpp` and the test beside it, `scripts/tests/setup/setup_test.cpp`
  - `res/mod-texts.json` for its words ([keys](docs/SHARED_PAGES.md#what-a-mod-does); one without a counterpart in the newer versions needs `"only": "1.8.9"`), the list of ids in
    `ModAboutTest`, and `scripts/generate_mod_icons.py` with `res.qrc` for its picture
  - the default set above, the number of default mods in [docs/PORTABLE.md](docs/PORTABLE.md), and the table in [README.md](README.md)

## The mods

- Lunar's menus, our look and the Mods page: [Rebrand](weave-mods/atw-rebrand/README.md).
- LevelHead commands/config: [module README](weave-mods/atw-levelhead/README.md).
- Overlay rendering: [scoped instructions](weave-mods/optimal-zone/AGENTS.md).
- RawInput continuity: [module README](weave-mods/raw-input/README.md).
- Safe Walk controls and movement hook in the [module README](weave-mods/atw-safe-walk/README.md).
- Low Ping Feel (hits, clicks, block count and throws without waiting for the server): [module README](weave-mods/atw-feel/README.md).
- Render Boost hooks/benchmark: [module README](weave-mods/atw-render-boost/README.md).
- Audio output follow (reload sound on default-device change, optional build):
  [module README](weave-mods/atw-audio-follow/README.md).
- NoHitDelay has one hook: where `clickMouse` sets the wait after a missed click to ten ticks, it asks `NoHitDelay.ticks()`.
