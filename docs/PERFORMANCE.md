# Performance

What makes the game fast by default and why, what was tried without gain, how to measure, and which ideas are left. Mostly about 1.8.9, whose tricks are our own;
newer versions run on [speed mods](SPEED_MODS.md). Starting quickly has [its own guide](FAST_START.md). Every trial with its numbers goes into the
[speed log](SPEED_LOG.md): read it before trying something, and add yours, above all when it brought nothing.

## Rules

- On by default only what was measured faster, in turns with the old way, and is stable with Lunar. Everything else is off or gone.
- Looks, distance, particles and what a player can see stay as they are. The work gets cheaper, not less.
- **Nothing a server can see changes.** Hypixel allows what speeds up the client and forbids changing how it talks to the server. Doing the same work sooner is fine. Leaving out a wait
  the server sees is not: closing "Loading terrain" early, ending the resource pack screen early, reporting another chunk speed, answering keep-alives differently.
- Numbers below come from separate tests. They do not add up.

## On by default in 1.8.9

| What | Where | Why it is on |
| --- | --- | --- |
| Players, armor, things in hands and outlines in a handful of draws | [Overlay](../weave-mods/optimal-zone/docs/RENDERING.md) | 71 % more FPS in the lobby, on top of the names; worn heads and shining things 23 % more. On Linux 84 to 210 FPS with the names |
| Names above heads in one buffer | [Overlay](../weave-mods/optimal-zone/docs/RENDERING.md) | 166 to 210 FPS in the lobby, 1% low 57 to 86, half the garbage |
| Name parse cache | [Render Boost](../weave-mods/atw-render-boost/README.md) | 473 to 532 FPS in Bed Wars Practice ([numbers](archive/NAME_PARSE_PERFORMANCE.md)) |
| OptiFine's Render Regions | option in the package | 626 to 1,017 FPS over terrain on an RTX 4070 ([numbers](archive/RENDER_REGIONS_QUALIFICATION.md)), no difference on Intel Iris Xe. On the Mac see [below](#189-on-the-mac) |
| The ground in one draw a region, without the sides that look away | [Render Boost](../weave-mods/atw-render-boost/README.md#the-ground) | 290 to 387 FPS over terrain on the weak laptop. In the lobby on the RTX 4070 drawing the ground takes 0.08 instead of 0.35 ms, on the M3 Pro 0.30 instead of 0.57 ms, there with all sides |
| Item frames' wood kept (not on a Mac), their maps and the round shadows in one draw each | Render Boost | In the lobby on the RTX 4070 40 item frames take 0.09 instead of 0.34 ms. On the M3 Pro all of the lobby's entities 7.9 instead of 8.6 ms |
| Lunar's motion blur in one pass instead of three | [Render Boost](../weave-mods/atw-render-boost/README.md) | On the M3 Pro the chip needs 0.13 of 3.6 ms less, on the RTX 4070 no difference. The same picture |
| The ground in view, not searched again when the camera turns | [Render Boost](../weave-mods/atw-render-boost/README.md#the-ground-in-view) | 7 % more frames in the lobby on the RTX 4070, 8 % on the M3 Pro |
| The ground from 20 bytes a corner in place of 28 | [Render Boost](../weave-mods/atw-render-boost/README.md#packed-ground) | With our Metal library a frame in a landscape is 0.04 to 0.08 ms shorter on the M3 Pro, of 0.72 to 0.94 |
| Ground that no straight look can reach is not drawn | [Render Boost](../weave-mods/atw-render-boost/README.md#the-ground-in-view) | A frame in a forest 0.05 of 1.48 ms shorter on the laptop, 0.08 of 0.82 on the M3 Pro with our Metal library |
| Signs, banners and chests from one buffer | [Render Boost](../weave-mods/atw-render-boost/README.md#signs-banners-and-chests) | 3.7 % more frames in the lobby on the RTX 4070, with 80 of them |
| All of the map appears after a change of world, and sooner | [Render Boost](../weave-mods/atw-render-boost/README.md#how-the-ground-appears) | Up to 50 of 50 maps stayed incomplete, now none. On the weak laptop at 67 FPS a lobby is whole 2.9 instead of 5.5 s after its first chunk, and the server took 3.1 s to send all of it, also what is out of view |
| With a limit or VSync, new ground is built and sent in the time a frame would wait | [Render Boost](../weave-mods/atw-render-boost/README.md#with-a-limit-or-vsync) | After a turn at 60 FPS all of it is there in 0.33 instead of 1.75 s on the RTX 4070, in 0.39 instead of 1.68 s on the laptop, with no more late frames than before |
| The sky after the ground, and no empty picture over the screen | [Render Boost](../weave-mods/atw-render-boost/README.md#the-sky-after-the-ground) | 12.1 and 1.5 % more FPS in the lobby at full screen on the weak laptop, whose chip is the limit there; nothing on the RTX 4070 |
| Your own blocks built beside the tick, shown in the same frame | [Render Boost](../weave-mods/atw-render-boost/README.md#the-players-own-blocks) | A frame with such a block takes 1.0 instead of 2.0 ms on the RTX 4070, 4.4 instead of 7.8 ms on the weak laptop |
| Small chunk buffers at first | Render Boost | 977 to 256 MB beside a 3 GB heap. Speed not measured |
| No repeated chunk lists for players close together | Render Boost | With 80 players spread out that loop took 70 instead of 235 µs |
| Fast reading of pictures | Render Boost | The weak laptop starts 4 s sooner |
| Label text and one sidebar check per frame | [LevelHead](../weave-mods/atw-levelhead/README.md) | It caused about half of what a lobby allocated |
| Outline colors from the stencil mask, heads on the map in one batch | [Overlay](../weave-mods/optimal-zone/docs/RENDERING.md) | 121 to 171 FPS with 80 players, together with the chunk lists |
| Windows: Mesa Zink, and with it players, labels and particles in fewer, larger draws | [Vulkan](VULKAN.md) | 211 to 215 FPS where NVIDIA's OpenGL had 171, with 80 players; a heavier scene reached 351 once every trick was in |
| Windows with a 7800X3D: a core for the game's thread | [Vulkan](VULKAN.md#scheduling-on-windows) | 310 to 334 FPS |

The Zink tricks are off on other drivers because they gained nothing there: on the laptop's own OpenGL 176 instead of 189 FPS with 40 players.

### 1.8.9 on the Mac

It draws with Apple's OpenGL 2.1, which macOS turns into Metal, call by call on the game's thread. **That thread is the limit, not the graphics chip**: with the ground in vertex buffers, four times the pixels cost 2 %. So what
helps is fewer calls. FPS of an M3 Pro, 1200 x 780 points, 12 chunks, 40 players, every second in armor, outlines on, December 24, 2026:

| | FPS |
| --- | --- |
| As in v4, one pixel per point | 80, 85 |
| All pixels, nothing else changed | 70, 72 |
| The ground from vertex buffers | 116, 117 |
| Players, labels and particles as on Zink | 143, 152, 168 |
| Render Regions | 175, 187, 192, 195 |
| LWJGL tells OpenGL about its window only when that changed | 196, 204, 205, 206 |
| What is on today, in the same quarter of an hour as the first row | 210, 211 |

- **The ground.** OptiFine's Render Regions need `ARB_copy_buffer`, which Apple does not have. OptiFine then not only leaves them out: as long as the option is on, it takes the vertex buffers away too, whatever "Use
  VBOs" says, and draws from display lists. `RegionCopies` in Render Boost moves the ground without that extension. Where even that is not possible, the option counts as off, and the buffers stay.
- **The window.** After each frame LWJGL calls `NSOpenGLContext`'s update, for which Lunar's build goes to macOS's main thread and waits, 0.3 ms every time (`MacFrames`).
- `-Datw.mac.fast=false` in the Java arguments switches all of it off, `-Datw.mac.fast=players,update,regions` names what stays on.
- Without outlines v4 had 95 and 98 FPS, today 224 and 227.
- Hardly anything waits behind the graphics chip: at the end of a frame 0.4 frames on average were not drawn yet. So a limit on waiting frames brought nothing, and `glFinish` cost a fifth of the frames.

RawInput and NoHitDelay change how the game feels, not its frame rate or ping.

**Memory and Java.** `recommendedHeapMb` in `src/util/systemmemory.h` gives 1.5 to 3 GB by the computer's memory, `heapMb` 4 GB for 26.x where it has 16. 26.x runs with ZGC, from Lunar
(`scripts/versions/versions.json`). A version without a collector there gets Minecraft's own G1 settings (`modernlaunch.cpp`), 1.8.9 G1 with a pause goal of 50 ms (`config.cpp`). Java arguments
in the settings pass a filter: on 1.8.9 what `sanitizeJvmArgs` lists, on newer versions only `-D`.


## Things in hands and bodies on 1.21.11 and 26.2 to 26.4.1

What somebody holds, wears as a block, dropped or put into a frame, the bodies of players and armor stands, and the outlines of all these are written by the game corner by corner in every frame. With `crowd/Copies`
(26.2 to 26.4.1) and `crowd/CopiesOld` (1.21.11) each of them lies on the graphics card once, and a frame only says where its copies are. Switches: `ATW_COPIES=0` for all, `ATW_COPIES_BODY_OUTLINES=0` for the game's body outlines, and `ATW_COPIES_BODIES=1` turns on full body copies. The switches are also `Copies.on`, `Copies.bodyOutlines` and `Copies.bodies` while the game runs.

- **The game keeps its draws.** For each texture it gets one shape without area, so it binds everything as always, and inside that draw our copies follow. When it has nothing else to draw there, its draw becomes ours, so
  there are never more draws than before. Fog, light, textures and what Lunar or a mod does around a draw count for the copies too, on OpenGL, Vulkan and Metal.
- **Only where the game draws in this frame.** Lunar records an entity that stands still once, in a buffer of its own, and plays that back. A copy would be missing in the recording, and the thing gone for as long as nobody
  moves. So copies ride along only when the corners go into the game's own buffer (`Copies.games`, `CopiesOld.games`). To check it, compare a start with copies from the beginning with one without (`ATW_COPIES=0`), with the
  test driver's `hands stands`: switching within one start shows the same recording twice.
- **The shader is the game's own,** or a resource pack's, with a layer before its `main` (`CopyShader`): place, normal and light of a corner are worked out from the model and the copy's record. For things 26.4.1 gives the
  records as a buffer with one entry per copy, 1.21.11 as a uniform block.
- **A body has one record for each of its parts** (`Bones`), in a uniform block in both versions. A corner's color says which part it belongs to. We step in where the game writes the corners (`Model.renderToBuffer`): by then
  Lunar and everybody else have turned, hidden or moved the parts, and only the writing is left. So poses, cosmetics and emotes stay what they are.
- **The game does it itself** for first person and screens, moving and half see-through pictures, a shader pack, Lunar's own color for what shines and its outlines with depth, and the first two times something is seen; of
  bodies also ghosts, skins that shine, models with parts of another mod's making, and everything but players and armor stands. A shader that cannot be made keeps that texture with the game; any other error switches copies
  off with one line in the log.
- **Skins** are drawn with a type whose faces the game sorts, because a skin could be half see-through. `Skins` looks at each picture once on another thread when it goes to the graphics card. Without such points the order
  makes no difference; a picture nobody could look at stays with the game.
- **One net under all of it** (`Net` in `fast/`): the first error, also a class or method that another mod's version lacks, switches our part off for good with one line in the log, and the game draws everything. When Iris
  cannot say whether a pack draws, that is such an error.
- **Before bodies are ever switched on** `Body.same()` has to look at the shapes too. It compares the list of a part's shapes by identity and counts its children, so a mod that changes a model in place would leave the old
  shape on the screen.
- **What draws twice at the same depth has to go one way.** A mob's shining eyes are its body once more, and two ways of working out a place differ in the last digit. Before other models ride along, all their layers have to.
- **What a thing is** says its list of faces. In 26.4.1 that list never changes. In 1.21.11 whoever holds something refills a list of their own, so there the faces are compared one by one.
- Lunar measures from the corners how much of the picture the outlines need. For each outlined copy it gets the corners of its box, as lines without area.
- On by itself on 1.21.11 and from 26.2 on, on a Mac from 26.3 on, where they draw with Metal. 26.4 was only tried on the laptop: nothing we use of the game differs from 26.4.1.
- Player and armor-stand outlines can use the existing per-part body copy model while the body itself stays with the game. `BONES` keeps every visible head, arm, leg and armor part, with the same outline color and depth rules. `ATW_COPIES_BODY_OUTLINES=0` restores the game's second body draw.
- 26.2 draws the shine of enchanted things as a second pass at the same depth, so those stay with the game there. Its shaders find attributes by name, so ours have no numbers (`PLACED`).
- `-Datw.copies.log=true` writes every 300 frames what rides along and what does not, with the reason.

## On by default in the newer versions, besides the speed mods

| What | Where | Why it is on |
| --- | --- | --- |
| Things in hands and their outlines lie on the graphics card once ([below](#things-in-hands-and-bodies-on-12111-and-262-to-2641)). 1.21.11, 26.2, 26.3 and 26.4.1 | `modern/`, `fast/` | In the lobby 16 %, 18 %, 30 % and 31 % more frames with an RTX 4070 under Windows, and better slowest ones |
| Work of a tick that nobody waits for comes in the frames after it: the [map's look at the ground](MAP.md) and the game's random look at blocks that drip or spark (`RandomBlocks`). Spawners look how far away a player is first (`NearPlayer`) | `modern/` | In the lobby of 26.4.1 frames with a tick are 16 % faster, the slowest twentieth 10 %. On by itself on 26.3 and 26.4.1, not on a Mac yet, and on 26.2 and 1.21.11 under Windows only: on a weak laptop with Linux the slowest frames got nothing from it (`Atw.AFTER_TICK`). The log says once which way it goes |

## Tried, brought nothing

| What | Result |
| --- | --- |
| Asking OpenGL for errors less often | 12.13 to 12.19 FPS, and the slowest frames took twice as long |
| Keeping letters as display lists | Lunar already draws text in batches, so the hook never applies |
| Our own vertex array cache for terrain | 566 FPS without, 547 with it. Render Regions do the job |
| Keeping the encoded and the hover form of names | +0.6 % and +0.2 %, less than two equal runs differ |
| Keeping formatted team names; reusing hit boxes for the arrow path | Safe, but no gain was ever seen |
| A faster event bus for Weave | No gain in the game, removed |
| Particle vertices with wider writes (`ATW_FAST_PARTICLES`) | 293 against 294 FPS |
| Skin parts from a buffer the processor fills (`ATW_BODY_BATCH`) | 226 against 244 FPS, and shading differs |
| Outline scale in the shader, a display list for outline colors, label colors kept, triangles instead of quads for skins | Each slower than its control |
| Mac: Apple's second OpenGL thread (`kCGLCEMPEngine`) | 176 instead of 192 FPS; without the faster paths 120 instead of 119 |
| Higher process priority | Nothing measurable |
| Zink's own options, Mesa's second OpenGL thread | Nothing or slower, on Windows and on Linux with Intel |
| 8 instead of 12 chunks with a crowd | The same. The time goes into players |
| 1.8.9 on Azul's Java 17 instead of GraalVM | The same start |
| G1 instead of ZGC on 26.x, with 2 and with 3 GB | More long frames |

The first four rows and the formatted names are still in Render Boost, off. Turn one on by default only after a new measurement.
`ATW_FAST_TERRAIN=1` (Overlay; skips chunks already visited in OptiFine's search) is open: a small gain on the fast PC that vanished in fresh starts, and no valid run on the laptop, where that search
takes 24 to 40 % of the game's thread.

## Measure

Use a copy of a package, alone on a quiet computer. A forgotten game in the background halves every number. Start each setup once unmeasured after changing jars or flags.

| What | With |
| --- | --- |
| Newer versions | A package with the test driver (`modern/build.py --test`): `settle`, `unlimit`, then `bench NAME SECONDS spin`, `sweep`, `fly` or `still`; `crowd 40` for players |
| Is it real | `scripts/benchmarks/rounds.py`: three runs each in turns. It judges average and 1% low; for collectors also compare `p99`, `max` and `over33` |
| 1.8.9 with everything a large lobby has, any computer | [The lobby](LOBBY.md): one command, two variants in turns, and where a frame goes |
| 1.8.9 with a crowd, fast Windows PC | The [lab probe](VULKAN.md#measure-with-the-lab-probe) |
| 1.8.9 on the Mac | [`scripts/mac/classic_measure.py`](../scripts/mac/classic_measure.py) in a copy of a package without an account: about eight minutes, no hands, also over SSH. It compares its pictures too and says when one is empty or when other programs disturbed a run |
| 1.8.9 terrain or one spot | [`/atwboost bench 30 10 moving`](../weave-mods/atw-render-boost/README.md#benchmark) in a loaded world |
| 1.8.9 on a server | `ATW_LOBBY_TIMING=1` ([Render Boost](../weave-mods/atw-render-boost/README.md#live-multiplayer-frame-timing)) |
| The map alone | `/atwoverlay perfreset`, walk, `/atwoverlay perf` |
| Java flags of newer versions | `jvm` of the version in `versions/catalog.json` of a test package |
| Pauses of the collector | `-Xlog:gc*:file=...` there. With ZGC look for "Allocation Stall" |

- Compare averages and counts of long frames. The 1% lows of 1.8.9 on the laptop lay between 15 and 61 for one and the same setup.
- Limits hide gains: the driver's frame limit, VSync, and hidden desktops (64 FPS on 1.8.9, 128 on 26.4.1 with Vulkan). On the Mac the game has to be the active program.
- Decide on a weak laptop as well as on a fast PC.

## Ideas left

From two searches of December 2026, with sources and expected gains: [frames](archive/research/fps-2026-12.md) and
[loading and network](archive/research/loading-and-network-2026-12.md). What was tried of them since is in the speed log. Best first, one at a time.

Frames:

1. Pure Metal's Render Scale at 50 to 75 % on the Mac (26.x). Retina draws four times the pixels. Alex has to like the picture.
2. Slipstream on 1.21.11 on the Mac: another way to show frames. Check our menus, Lunar's editor and resizing.
3. Lunar's Lazy Chunk Loading "Medium" on 1.8.9. Fewer long frames while flying, but ground may come later, which matters when bridging.
4. [Real Metal for 1.8.9](research/metal-1.8.9.md).
5. Compiler threads at low priority and transparent huge pages on Linux (flags in the speed log).
6. Particle Core on newer versions, in a scene full of particles. It brings 11 MB of libraries.
7. Ixeris on Windows: mouse and keys on a thread of their own. Somebody has to play for that test.
8. Sidebar and chat of 1.8.9 kept as finished text, like names.
9. Shaders of 1.8.9 made ready while loading, since Mesa keeps none on Windows. Count hitches of a first and a second visit first.

Starts, downloads and joining:

1. Music and other languages after the game can be played: 389 of about 1,000 MB of a new version.
2. The 0.48 s after "Removed all accounts" in Lunar's start, then its next largest wait.
3. A start with a network that never answers, to see whether anything waits for it.
4. ModernFix's `dynamic_resources` and `dynamic_entity_renderers`. Off by default there because mods break.
5. The address the server list just found, kept for a minute.

Settled, so leave them: the time a numeric address costs (Minecraft compares the name behind it with Mojang's list of blocked servers); Java's AOT cache in place of our archive, until it links classes
of other loaders; GraalVM on 26.x; exceptions in Windows Defender; RenderScale, which breaks on Lunar; Gnetum and Dynamic FPS, which do what Lunar does; C2ME and VMP, which speed up the server side.
Argentum may not be copied, and PolyPatcher only read for ideas.
