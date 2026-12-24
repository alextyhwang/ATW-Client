# Measurements of the newer versions, December 2026

Word for word from the guides as they stood on December 24, 2026. The guides keep only what was decided from them:
[Downloads](../DOWNLOADS.md), [Map](../MAP.md), [Speed mods](../SPEED_MODS.md), [Metal](../METAL.md), [Shaders](../SHADERS.md), [Linux build](../LINUX_BUILD.md).

## Downloads

- `Downloads` uses HTTP/2 on 8 connections with up to 160 small files at once: 900 small files of Mojang's took 3.7 s on one connection,
1.5 s on four and 1.0 s on eight; more did not help.

Measured on December 23, 2026 on a fast line: 26.4.1 as the first version is 1.0 GB and took 16 s from the real servers, with everything prepared.
After it 1.21.11 needs 244 MB more and 1.16.5 451 MB, mostly old sounds. On a 100 Mbit line the first is about a minute and a half.

## The minimap

- Cost, December 2026 on an Intel laptop, median frame with 12 players near, two or three sessions of each. 1.21.11: ours before 3.46 ms, with Lunar's map on as well 3.56,
  the one map 3.45. 26.4.1: 4.41, 4.64 and 4.43. Differences below 0.05 ms are noise. A tick of the map takes 0.60 ms instead of 0.55.

- **Cost** of the map's tick, before and after, December 2026 on the desktop: in a cave 0.5 to 1.0 and 0.21 to 0.24 ms on 1.8.9, 0.47 and 0.27 ms on 26.4.1; under the sky the same as before.
  Drawing takes as long as it did. In the first second of a new place a tick can take 2 ms, as when the map first opens.

## Speed mods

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

## Renderers on the Mac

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

## What the shader looks cost on a laptop

"That laptop" is the Intel i5-1135G7 with Iris Xe of the speed mods above.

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

## What the shader looks cost on a Mac

Frames per second in one view of a new world, window of 1280 x 720 points on a Retina screen (2560 x 1440 pixels), Apple M3 Pro, December 23, 2026, one run each, so only for a rough idea:

| | Off | Mellow | MakeUp | BSL | Complementary |
| --- | --- | --- | --- | --- | --- |
| 26.4.1 | 285 | 173 | 85 | 63 | 48 |
| 1.21.11 | 384 | 160 | 93 | 71 | 57 |
| 1.20.1 | 243 | 152 | 78 | 62 | 49 |

## The renderer of 1.8.9 on Linux

The graphics driver's own OpenGL, not Zink as on Windows. Measured with `rounds.py` on December 23, 2026 on a laptop with Intel Iris Xe (Mesa 26.2, 1920x1080, 12 chunks,
three runs in turns, average frames per second):

| | Mesa's OpenGL | Zink | OpenGL with the drawing tricks our mods use on Zink |
| --- | --- | --- | --- |
| Looking around | 160 (145 to 162) | 78 (77 to 82) | 161 (158 to 162) |
| 40 players | 189 (178 to 189) | 97 (90 to 97) | 176 (174 to 195) |

The 1% lows of the same setup lay so far apart (15 to 61) that they say nothing. NVIDIA and AMD cards were not measured on Linux. To try Zink start with
`MESA_LOADER_DRIVER_OVERRIDE=zink GALLIUM_DRIVER=zink ./atw-launch --game-version 1.8.9`; the mods see the second name and turn their tricks on.
The newer versions keep Minecraft's own choice: OpenGL, and Vulkan from 26.4.
