# Metal on the Mac

What the newer versions draw with on a Mac, how the launcher decides it, and which mods for Metal were tried.

26.3, 26.4 and 26.4.1 start with [Pure Metal](https://github.com/imCinq/pure-metal) (imCinq, Apache-2.0), a [speed mod](SPEED_MODS.md) that only the Mac gets. It
draws where the game's Graphics API is left on "Default". Everything else there, 1.8.9 too, draws with Apple's OpenGL. What makes that faster is in [Performance](PERFORMANCE.md#189-on-the-mac), and
there is [a plan for real Metal in 1.8.9](research/metal-1.8.9.md).

## How it is decided

- **Iris and Pure Metal exclude each other**, but for [our own build](#iris-on-pure-metal). Iris 1.12 knows OpenGL and Vulkan and ends the game on any other renderer. `speedmods.txt` says so with `~iris`, and
  `GameMods::holdBack` lets one of them wait before each start, by what `ShaderFiles::renderer` says. An Iris the player added always wins.
- So the Shaders page says that shaders need OpenGL and offers it for the next start, if a look was seen with Apple's OpenGL on that version or the player has packs of their own. From there "Use Metal" leads back.
  Otherwise it says in one line that there are none yet (`ShaderDesk::openGlHelps`).
- **When Metal does not work**: after a start that does not reach the menu Minecraft itself writes "opengl" into `options.txt`. Without the mod (switched off, not
  downloaded, held back) the launcher passes `--graphicsBackend opengl`, because 26.4's own choice, Vulkan through MoltenVK, stutters.
- `ShaderFiles::renderer` and the shader looks say `apple` for Apple's OpenGL, `vulkan` for MoltenVK and `metal` for the mod.

## Iris on Pure Metal

On 26.4.1 shaders are drawn with Metal, by our own build of Pure Metal on which Iris 1.12 runs. **A package gets it when `pure-metal-VERSION+atw.N.jar` lies beside our mods** (MODS of `package.py`; `OWN_BUILDS` in
`server.py` says for which versions). It then takes the place of Modrinth's file and comes with the version, from our server. Without it the package has the file from Pure Metal's makers, and the Shaders page offers no look on Metal.

`scripts/mac/iris-on-metal/build.py` makes that build. It fetches Pure Metal and [macos-metal-shaders](https://github.com/LaTruellePT/macos-metal-shaders), a copy of
it with the Iris part, both at fixed commits and under the Apache License 2.0, and puts `pure-metal.patch` on top.

- **The patch leaves out what has nothing to do with Iris**: a third frame in flight, which shows clicks later, a pool of up to 4 GB for buffers and other thread priorities. Keep it so when a newer copy is taken in.
- **Read a newer copy before it is built.** It runs with the player's rights. The code of these commits was read: it opens no connection, starts no program and brings no finished library.
- The build says about itself that it runs beside Iris: `"atw:beside": ["iris"]` under `custom` in its `fabric.mod.json`. The launcher then lets both in (`GameMods::besideInstead`, `ShaderFiles::metalRunsPacks`). The file from
  Pure Metal's makers does not say it, so nothing changes with that one.
- While a pack is on, Pure Metal's own looks and the simpler far ground rest. Its "Metal 4" is off as soon as Iris is there.
- **With a pack the world's size follows the screen's rate by itself** (`AutoScale`, changed by our patch): 100, 85 or 67 % of each side, no smaller, because leaves run together below that. It goes down when the chip needs more than 87 % of
  the time a frame has, and up again after 30 seconds at the earliest, because each step builds the pack's pictures anew. The last step is remembered (`packStep` in `config/puremetal.properties`). HUD, words and outlines keep the screen's
  size ([Shaders](SHADERS.md#below-a-pack)). "Shaders at full size" in the Settings under Performance keeps it at 100 % (`packScale=full`).
- It uses Pure Metal's own smooth scaler with light sharpening. MetalFX makes leaves harsh and gives letters halos, and its temporal one needs jitter and motion vectors, which packs do not give.
- A new Iris can move the seven places the build hooks into (`mixin/iris`). A hook that finds nothing says so only in the log.
- **Metal has no triangle fans.** The sky's dome is one, and drawn as triangles it leaves a flat grey sky and a dark hole at night (`MetalBackendBridge.drawFan`).

M3 Pro, 2560x1440 in a window, 12 chunks, Complementary Reimagined at the same places, average FPS / 1% low, December 2026:

| | Metal | Apple's OpenGL |
| --- | --- | --- |
| Low, day | 92 / 75 | 67 / 29 |
| Medium, day | 63 / 56 | 48 / 22 |
| Medium, night | 71 / 63 | 56 / 25 |
| Medium, over water | 52 / 43 | 42 / 4 |

On Medium the others reached, with Metal: Mellow 252, MakeUp 159, BSL 73, Complementary Unbound 56. With Apple's OpenGL the game [crashes when the pack is changed](SHADERS.md#known-failures).

**Without a pack it costs nothing**: 625 / 261 with our build and Iris in the game, 615 / 281 with the one from Pure Metal's makers.

The whole game takes 7 to 8 GB with a pack, its part on the graphics chip included, and 6.5 GB without. It stayed there over seven rounds of flying and building the pack again. A Mac with 8 GB was not tried.

`scripts/mac/shaders/try_packs.py` tries a build: a game that plays itself and ends itself, with pictures, frames and a summary. Its plans: `places` for the pictures and frames above, `packs` for the other packs, Nether, End, F3+T
and window sizes, `stress` for memory. The same script runs on Windows and Linux. Compare the pictures with those of another renderer: names above heads are faint and the sea has small pale marks with Complementary everywhere.

## Measure

macOS gives a window that is not the active program about half as many pictures, and Pure Metal shows a frame whenever there is a free one. **Bring the game to the
front before measuring.**

M3 Pro, 2560x1440 in a window, 12 chunks, with our mods, average FPS / 1% low, December 2026 ([all ten
renderers](archive/VERSIONS_MEASUREMENTS_2026-12.md#renderers-on-the-mac)):

| | Turning | 40 players |
| --- | --- | --- |
| 26.4.1 Pure Metal | 847 / 434 | 773 / 430 |
| 26.4.1 Apple's OpenGL | 438 / 164 | 350 / 144 |
| 26.4.1 Vulkan, MoltenVK | 347 / 46 | 353 / 61 |
| 26.3 Pure Metal | 956 / 447 | 883 / 438 |
| 26.3 Apple's OpenGL | 640 / 195 | 464 / 149 |

## Tried and not taken

- mcopt, Ciderlight, Nativium: averages at best like Pure Metal's, but 1% lows of 90 to 230 instead of 430. mcopt and Ciderlight also leave Sodium out.
- MineMetal and Mine2Metal: slower in both. Metallum: as slow as MoltenVK.
- Mesa Zink on KosmicKrisp, 1.21.11: 30 to 60 % of Apple's OpenGL. Zink was not measured on 1.8.9 there.
- MetalCraft (1.21.11) does not start beside Lunar and Sodium: both rewrite the same class of Sodium.
- Never run: Anneal updates itself and can send reports, Cadence starts other programs, MetalRender may not be passed on.
