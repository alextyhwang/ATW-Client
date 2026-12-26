# Speed log

What was tried to make ATW Client start and run faster, what it brought, and what was dropped. Read it before you try something. How the kept parts work is in
[FAST_START.md](FAST_START.md) and [PERFORMANCE.md](PERFORMANCE.md), which also say how to measure.

**Add yours**: one change at a time, measured in turns with the old way, one row at the top of its table, with the date. Keep a change only when it helps and nothing
gets worse. A row that says "no" is worth as much as one that says "yes".

Computers: **A** is a fast Windows PC with an NVIDIA card. **B** is a weak Linux laptop (i5-1135G7, Iris Xe, 16 GB), the one that counts most. **C** is a MacBook Pro
(M3 Pro). Tests are in singleplayer or against a server on the same computer, never on somebody else's server. Rows without a date are from December 24, 2026; single
runs are in [the archive](archive/SPEED_LOG_2026-12-24.md). Seconds are medians from the click, until the menu can be seen unless a row says "started", Lunar's own
word one to two seconds earlier.

## Open

| Change | What is known |
|---|---|
| 2026-12-25, C, 1.8.9 [Metal driver experiment](research/metal-1.8.9.md#private-metal-experiment) | Apple, 40 players at 2400×1560, one frame of 19,602 calls. Player loop 11,868 including 1,647 state queries, terrain 5,203, map 1,434. [Game trial below](#legacy-metal-driver). |
| 1.8.9: skip neighbors already visited in the search for the ground in view (`ATW_FAST_TERRAIN=1`, off). That search is 24 to 40 % of the game's thread | one pair on B, flying 160 to 119 FPS, 40 players 89 to 52, but other programs ran. Not valid |
| Java on Linux: compiler threads at a lower priority (`-XX:ThreadPriorityPolicy=1 -XX:CompilerThreadPriority=6`), transparent huge pages (`-XX:+UseTransparentHugePages`). Both work without root in Java 17, 21 and 25 | not measured. In 26.4.1 the three compiler threads take three times as much as the one that draws, while new land comes |
| Versions other than 26.4.1: lists for preparations with the classes that come after the menu (below) | not measured. All lists have to be made again for each release |

## Native Metal

C, 2026-12-26. Iris pass-merge experiment on M3 Pro, 26.4.1, Complementary Reimagined Medium, 2560×1440 requested and 2864×1610 Metal target. The baseline chip profile was 4.372 ms for the main color pass, 1.263 ms for the color-plus-depth pass, 0.859 ms for the 1024×1024 shadow pass, then 0.056 and 0.053 ms small passes. Keeping the Iris encoder parked for same-attachment merge was built as a candidate. Clean single-start checks at the same fixed world, time and camera measured 136.8 FPS baseline and 137.4 FPS candidate, with p50 frame times of 7.233 and 7.121 ms. The change was below the 3% threshold and was dropped. The candidate was not accepted for picture comparison. BSL and MakeUp were not run with the rejected candidate.

### Our own OpenGL on Metal

C, 2026-12-25. [Our library](../src/mac/atwgl/README.md) in the running game against Apple's OpenGL: 40 players, 30 named stands, motion blur, map and outlines on, 12 chunks. Average FPS / 1% low, two seconds a round. Two starts each: Apple,
ours, ours, Apple at the first size and ours, Apple, Apple, ours at the next two.

| Picture | Apple's OpenGL | Ours |
|---|---|---|
| 2400×1560 | 262/86, 262/119, 264/123, 257/109, 268/89, 257/124 | 458/250, 477/213, 424/31, 476/263, 455/184, 473/259. The 31 was one shader compiled in play, built beforehand since |
| 2560×1440 | 267/122, 262/124, 244/125, 243/83 | 463/252, 476/263, 456/246, 472/185 |
| 3024×1964, full screen | 199/100, 194/99, 184/97, 182/97 | 349/209, 360/140, 347/206, 359/196 |
| 2716×1698, [the lobby](LOBBY.md), one start and one round of 19 s each | 193/104 | 368/197 |

| Step, one frame of the older recording, replayed back to back | Per frame, ms | Pixels |
|---|---|---|
| Apple's OpenGL | 2.54 | |
| Ours, every pass as the game asks | 1.88, later the same day 1.62 | 142 of 3,744,000 differ by more than 32 in the world, in the menu none by more than 1 |
| The HUD straight into the window's picture | 1.50 against 1.62 in turns | the same as without |

| Step, in the running game at 2400×1560 | Before | After | Pixels |
|---|---|---|---|
| World, motion blur and HUD in one pass, switched at random every 16 frames, three blocks of 3,300 frames | chip 3.03, 2.97, 2.95 ms with up to three frames under way, a frame 1.97, 1.93, 1.92 ms | chip 2.57, 2.49, 2.46, a frame 1.73, 1.69, 1.67 | the same, in the replay |
| Depth for the outlines copied on the chip instead of through memory, one start each | 540 FPS on average, one pass half of the time | 593 and 623, 880 without outlines | the same, in the replay |

After the one pass, before the depth: 2560×1440 559/181, 573/283, 560/276, 586/299 against 240/82, 253/118, 251/119, 246/116 with Apple's OpenGL in turns. Full screen 3024×1964 360/106 and 366/133 with a compiler beside it, then 406/239 and
413/176, against 180/92, 182/102, 182/96, 181/74.

**A long run**, 20 minutes in one start at 2400×1560: six rounds with a fight, the inventory, a change of packs, full screen, another world and back. 617 to 628 FPS at the start of each round, 602 to 639 at its end, 449 to 457 in full screen,
1,801 to 1,818 over flat land. No drift, no late pipeline, no unknown call. The game's memory rose from 5.6 to 6.1 GB, ever slower. Two leaks were found and closed
since: programs were never deleted, and memory of frames never went back (96 instead of up to 623 MB now). Then the
third and largest part: every texture had its place on the chip at once, also 108 large ones that nobody ever drew. Now they wait packed until their first draw, and depth until the first draw that uses it.

| After two worlds and two changes of packs, one start each | Apple's OpenGL | Ours before | Ours now |
|---|---|---|---|
| The whole game | 4.50 and 5.07 GB | 5.79 | 5.27 |
| Of that graphics, without Java's own share, which changes by half a gigabyte from start to start | 1.12 GB both times | 2.07 | 1.41 |
| Textures on the chip | | 757 MB | 309, and 33 for 3,832 that wait |

The lobby afterwards: 392/207 in one round. The run over 30 minutes has still to be made with this.

Sides of the ground that look away left out (`GroundSides`), in the game, switched at random: chip 2.155 instead of 2.292 ms, −6.0 % (−0.145 to −0.072 ms), rounds of 491 to 501 instead of 471 to 490 FPS, no ground pixel differs. Slower with Apple's
OpenGL, so the agent switches it on only for this library.

**Full screen before December 25, 11:30 showed nothing of ours**: the layer stayed on the closed window. The numbers above for 3024×1964 are therefore without the way to the screen. Since then the layer goes along.

C, 2026-12-25, M3 Pro, 3024×1964, v11's mods, one start each. Where one frame goes, from `ATW_GL_TIMES`:

| ms a frame | Landscape | Lobby |
|---|---|---|
| Frame | 1.89 | 1.86 |
| The game's thread: Java and its calls | 0.63 | 1.11 to 1.27 |
| The library at the frame's end | 0.13 | 0.25 to 0.35 |
| Waiting for the chip | 1.14 | 0.25 to 0.53 |
| Chip: corners / pixels, which overlap | 0.56 / 1.74 | 0.6 / 1.5 to 1.7 |

What the landscape's frame of 1.58 ms saves without one kind of draw, left out at random in the running game (`ATW_GL_OMIT`). The parts do not add up: ground with holes 0.58 (700,000 corners), our map's relief 0.17 to 0.20, motion blur 0.14 to
0.19, the custom sky's three layers about 0.2, Lunar's HUD picture 0.14 to 0.16, solid ground 0.11, the empty outline picture 0.07 to 0.09. With nothing drawn 0.24 remain for the chip. In the lobby the scene changes too much, small numbers there are chance.

| Step | Lobby, full screen, FPS / 1% low | Pixels |
|---|---|---|
| The layer goes along, no copy of the whole picture | 537/268 | |
| Encoding on a thread of its own, the sky after the solid ground, cheaper draws | 587/242 and 589/253 | four frames the same, in the replay |

v12's mods, landscape at 3024×1964, each switched at random every 16 frames in one start, middle of about 1,600 frames each way, three blocks:

| Step | Frame, ms, without and with |
|---|---|
| Colors in half precision; up to 2 of 255 differ | 1.175/1.164, 1.158/1.058, 1.138/1.089 |
| Sky after the solid ground | 1.174/1.259 while the world still loaded, then 1.197/1.111, 1.156/1.095 |
| Lunar's HUD picture and the empty outline picture only in squares that hold something | 1.080/0.972, 0.999/0.846, 1.019/0.942, 1.088/0.990 |

The map's relief kept as a picture (`MapPicture`), landscape at 3024×1964, eight rounds of three seconds in turns: 719, 787, 703, 771 without, 896, 846, 752, 861 with it.

The lobby in full screen with v12's mods: 707/276 with the version that went out, 724/285 with half precision and single squares in one draw, which makes 400 draws of 1,000. One start and one round each.

**The long run**, 17 minutes, five rounds of 40 players, a fight, the inventory, other packs, full screen and back, another world: 760 to 870 FPS in the window at 2560×1560, 680 to 700 in full screen, no drift. The whole game 4.95, 5.10, 5.17, 5.24 and
5.29 GB at the same point of each round. Not compared with Apple's OpenGL.

A run before it stood still after 9.5 minutes. That was Minecraft: leaving a world waits without end for a server that has ended already (`LeavingHook`). In a loop of 50 times in and out, the hook was needed 7 times.

The crowd's share, [the lobby](LOBBY.md), full screen, 2716×1698, v13, December 25, always on and off every half second within one start:

| Step | FPS | Difference |
|---|---|---|
| Bodies and names [handed over in one call each](../fast/README.md#straight-to-metal) instead of through OpenGL | 687 to 698 | +1.4 %, +- 0.5. It spares the thread, and here the chip is the limit |
| For comparison: the crowd worked out but not drawn | 693 to 893 | +29.2 %, +- 5.0, about 0.32 ms of 1.44 |
| the same without bodies and armor; without names | 674 to 782; 679 to 734 | +16.1 %, +- 3.6; +8.1 %, +- 0.9 |
| Boxes without a hole: not mixed, and only the three sides toward the eye | 681 to 707 | +4.2 %, +- 0.5. Same picture |
| Names: faint letters only where something hides them, and each letter's square as tight as its picture. One round of six disturbed | 614 to 658, three quiet rounds at 736 on average | +3.4 %, +- 1.0. The first changes no pixel; the second 278 at edges of letters, where rounding tips the other way |
| v14: one record for each person, the chip works out how they stand (`People`) | 796 to 811 | +1.2 %, +- 1.1. The thread spares more than that, but in the calm parts it waits for the chip in up to half of the frames |
| v15: of a box with a hole only the sides that have one are mixed (`Direct.sides`) | 785 to 825 | +4.3 %, +- 2.3; slowest twentieth +4.6 %, +- 3.2. Same picture to the last pixel |

What the crowd costs the chip in pixels, before that last step: a still scene, 90 players and 50 stands, 2560×1560, one kind of draw left out at a time (`ATW_GL_OMIT=1` with `ATW_GL_TIMES=1`), of 0.49 ms a frame: boxes with a hole 0.065, worn heads 0.019,
letters 0.038 in view and 0.022 faint, things in hands 0.016, shapes behind walls 0.011. Boxes without a hole cost nothing that could be measured.

### One Metal pass

C, 2026-12-25, 2400×1560, 40 players and 30 named stands, motion blur, map and outlines on. In the game with nightly and Apple's OpenGL: 244 to 250 FPS, 1% low 118 to 124, the game's thread 2.1 to 2.4 ms, the chip 92 to 97 % busy.

| Nightly's frame of 3,496 calls, replayed without a window, ms | Per frame | Calls | Chip | Decision |
|---|---|---|---|---|
| Apple's OpenGL | 2.65 to 2.89 | 0.35 to 0.50 | 2.56 to 2.61 | the mark |
| Metal driver | 4.05 | 4.03 | 3.46 | no |
| Metal driver, native ground | 3.05 | 1.59 | 3.48 | no. No hybrid in this driver can win |

One start of the hybrid with crowd and ground in Metal: 80 FPS, thread 3.5 to 4.0 ms, still bound to the display, wrong picture. Left out one at a time from Apple's replay, of about 3.2 ms: motion blur's three passes 1.05, ground 0.76,
last copy 0.34, HUD 0.25, all living things with names 0.11, sky 0.10.

| [Native scene](research/metal-1.8.9.md#one-pass-and-what-it-needs), older recording with 19,443 calls | Chip, ms | Pixels that differ |
|---|---|---|
| As the game draws it, 8 passes | 3.25 | |
| A shader for each kind of draw | 2.70 | 0 |
| and solid quads without a discard | 2.56 | 0 |
| and the sky last, one pass from sky to HUD, no copies | 1.69 | 0 |

Window and display took about 1 ms on top of Apple's replay.

C, 2026-12-25. [Native terrain in the driver](research/metal-1.8.9.md#native-terrain-inside-the-driver).
Same game setup as [the driver](#legacy-metal-driver), including the fixed uniform cache. Two turns, Apple then
hybrid, hybrid then Apple. All four completed with zero GL errors. No background disturbance flag on reported samples.
The driver forces 120 Hz display sync. The first hybrid fight ended across a measurement file read and is excluded.

| Trial | Apple | Metal with native terrain | Decision |
|---|---|---|---|
| 40 players, average / slowest 1% FPS | 216.1 / 106.6 and 221.8 / 124.5 | 120.0 / 89.3 and 120.0 / 91.9 | Keep Apple. Hybrid swap 2.25 and 2.23 ms, Apple 1.06 and 1.09. |
| Fight | 221.5 / 133.2 and 217.5 / 116.3 | 77.8 / 61.5 | One clean hybrid sample. |
| Same 19,443 calls in driver replay, native terrain off then on, 120 repeats | Driver alone, issue 7.62 ms, through finish 12.49 | Issue 4.56 ms, through finish 9.00 | First pair. The 406 terrain calls cost 3.092 then 0.107 ms in a separate profile. GPU query rose from 4.29 to 5.46 ms. |

C, 2026-12-25. [Native scene](research/metal-1.8.9.md#native-scene-replay) from the same 19,443-call recording as
the driver tests below. 40 players at 2400×1560, 300 prepared frames per run, Apple/Metal/Metal/Apple at nice 19,
background CPU peaked at 1.04 cores. Wall interval in ms with up to three unfinished GL frames or two on Metal.
GL includes recorded uploads. Metal reuses the prepared meshes and textures while copying state and poses per frame.
No Java, presentation or window. These timings cannot be converted into in-game FPS.

| Step | Apple | Native Metal | Scope |
|---|---|---|---|
| Full scene, compatible terrain ranges combined, other draws in original order | 4.601 and 4.568 | 2.985 and 2.973. Median submit 0.194 and 0.185, GPU 2.959 and 2.958 | About 35% less elapsed time for prepared work. Of 3,744,000 pixels, 3 differ by more than 8 in a channel, none by more than 32. Before trail blending, 2,377 and 161 respectively, mostly distant foliage. |

C, 2026-12-25. [Body test](research/metal-1.8.9.md#native-body-test) from a 40-player recording, 2400×1560,
two runs of 1,000 repeats after warmup, background CPU at most 1.50 cores. Times in ms. No window.

| Step | Apple control | Native Metal | Scope |
|---|---|---|---|
| Instance 40 skinned bodies in one draw | 40 original body draws on black | Median submit 0.0084 both runs, GPU 0.1137 and 0.1135, mean frame interval 0.1324 and 0.1322 | 16 pixels differ, 12 by more than 8 in a channel. Isolated rendering cost only. No game speedup established. |

## Legacy Metal driver

C, 2026-12-25, 1.8.9 at 2400×1560, distance 12, Render Regions, map and outlines on. Four offline launches in Apple, Metal, Metal, Apple order.
Both 40-player pictures and both fight pictures per driver showed 40 entities. The counter at the end of timing ranged from 36 to 40.
All launches finished with zero GL errors, foreground throughout, no disturbance flag. Pairs are average FPS / slowest 1% FPS.

| Trial | Apple | Metal via metalgldrv | Decision |
|---|---|---|---|
| 40 players, five seconds | 222.3 / 87.8 and 216.7 / 101.9 | 31.5 / 20.6 and 30.6 / 17.3 | Keep Apple. Roughly seven times faster. |
| Fight, four seconds | 221.3 / 58.5 and 201.7 / 48.5 | 28.4 / 14.5 and 30.4 / 27.5 | Keep Apple. Short samples, especially for lows. |
| [Same recorded calls](research/metal-1.8.9.md#replaying-a-frame), independent of timing | Zero RGB differences against the game's own crowd, fight and inventory screenshots | With saved client arrays in display lists and inverse-model-view normal rescaling, 699, 718 and 52 pixels respectively differ by more than 8 in any channel out of 3,744,000 | Good reference for the native renderer. Small edge differences remain. |

Same computer, offscreen, 40 players, 2400×1560, 19,443 recorded calls, 200 repeats per run after warmup. Median ms, old/new/new/old.
The most expensive calls before the change were display lists (12.36 ms), multi-draw terrain (7.27) and arrays (1.59). Profiling pointed to repeated lookup of built-in uniforms.

| Step | Before | After | Decision |
|---|---|---|---|
| 2026-12-25, reuse unchanged fixed uniforms | Issue 23.05 and 23.35, through finish 29.96 and 30.41 | Issue 7.64 and 7.81, through finish 12.64 and 12.82 | Keep in the lab. Six frames including the menu, both terrain paths, fight and inventory identical between builds. Apple issues the crowd frame in 2.49 to 2.83. |

2026-12-25, C, [back-to-back Apple replay](research/metal-1.8.9.md#finding-the-cost-of-a-pass), same 40-player frame. Four passes, forward/reverse/reverse/forward,
96 repeats after 32 warmups per case. Background CPU peaked at 1.46 cores. Full median 4.20 ms (4.13–4.42). No window swap. Omissions are diagnostic only.
The changes overlap and can alter occlusion, synchronization and clock speed. A slower result after omitting a stage cannot establish its individual cost.

| Omitted or changed | Median ms | Difference from full, ms |
|---|---|---|
| Player loop including names and outlines | 3.12 | −1.08 |
| Alpha-tested terrain, 1,000,836 of 1,237,320 vertices | 3.35 | −0.85 |
| Sky | 4.11 | −0.09 |
| Map | 4.13 | −0.07 |
| Lunar HUD framebuffer and composite | 4.15 | −0.05 |
| Outlines | 4.26 | +0.06 |
| Three static terrain draws | 4.44 | +0.24 |
| Names | 4.64 | +0.44 |
| All terrain | 4.79 | +0.59 |
| Three post effects | 4.99 | +0.79 |
| Final copy | 5.06 | +0.86 |
| One static terrain draw, wrong layer state | 5.15 | +0.95 |

## Starts of the newer versions

| Change | Before | After | Kept |
|---|---|---|---|
| Loading picture that opens at its place and always answers (`LaunchShow`, `StartWords`, `Steps`; 1.8.9: `Answers`). For smoothness | C 26.4.1 11.1 and 8.5 s, 1.8.9 12.4 and 9.5 s | 8.5 s; 11.8 s, after 14.9 s with a new mod jar | yes. One or two starts each |
| Classes that come after the menu are noted (`atw-late.txt`) and go into the lists for preparations; 2,847 more names on 26.4.1 | B: 0.8 s without a picture right after the menu, preparation 82 s | none, preparation 105 s | yes |
| First picture of the loading screen begun when the window opens; Lunar's title screen does without its small world and player (`Patch.later`, `Patch.ageless`) | A 1.21.11 12.9 s, 26.4.1 7.3 s | 11.0 s, 6.7 s | yes |
| Without Lunar's check of its own lists of items and enchantments (`Patch.unchecked`). It sets up all of world generation, and where the game starts it finds nothing | A, the game's thread: 1.21.11 0.21 s, 26.4.1 0.38 s | 0.01 s, 0.05 s | yes |
| 26.4.1: loading screen painted by a thread of its own (`FirstFrames`) | A 8.3 s | 7.5 s | yes |
| 26.4.1: test crash report on another thread, no clearing of memory for a 10 MB reserve, window surface made once (`Early`) | A 10.1 s | 8.5 s | yes |
| 26.4.1: 150 classes of the menu that the list lacked. The first missing one makes Lunar set up its whole renaming | A, from "started" to the menu: 1.6 s | 0.7 s | yes |
| 26.4.1: class cache made right after the download | first start, "started": A 30 to 50 s, B 50 s | A 12.3 s, B 16 s | yes |
| The same with all cores loading classes | B, the preparation: 49 s with one thread | 44 s | no: one of four runs locked itself up |

## Starts of 1.8.9

| Change | Before | After | Kept |
|---|---|---|---|
| The class store goes on learning while the game runs (`Classic.keep`). A class that only a world needs made Lunar set up its renaming on the thread that draws, in every session anew | B: up to 1.8 s without a picture in each session | none from the third session on | yes. One series |
| The fast reader for pictures (`TextureReadHook`) with every graphics driver. Same pixels in 1,040 random pictures | B 19.6 s; with another program at work 34.2 s | 15.3 s; 30.3 s | yes |
| Full copies on the Mac and Linux: a class cache recorded on the same system. The one from Windows is never looked at there | first start: C 27.5 s, B 50.9 s | C 11.8 s, B 26.6 s | yes |
| Another thread draws letters and our title early | A 8.4 s | 11.0 s: Java's own window system starts before the game's. The title alone: 8.5 s | no |
| LWJGL waits 60 ms instead of 500 for Windows to ask for the icon, twice per start (`IconHook`); emotes and all classes of our mods stored by the preparation. On a hidden desktop nobody ever asks, so on a real one the icon may gain less | A 10.6 s | 9.1 s | yes |
| Class cache unpacked on several threads, its files summed up by their lists | A 10.9 s | 10.0 s | yes |
| Azul's Java 17 (small download) instead of GraalVM (full package) | A 12.0 s | 12.6 s | the same within the noise. Azul uses half the processor time |
| Helper threads load the classes of the last start ahead | A 9.7 s | 9.7 s | no: started before Weave was ready it left our changes out |
| Caches made after the download too; the preparation waits until Lunar has written its own | first start: A 22.9 s | 13.9 s | yes |
| Jars in the order the shipped cache was made with | first start: A 26 s | 12.7 s | yes |

## While playing

| Change | Before | After | Kept |
|---|---|---|---|
| December 26: up to 1.21.4 the corners of the map and of lines go to the game's buffer in one go (`game/Corners`), and from 1.17 on the numbers of the map's shader are uniforms in place of a texture. The map's drawing on the game's thread, middle of six times 1,500 frames, 18 players, old and new in turns | B 1.20.1: 236 and 203 µs; 1.21.1: 143 and 142; 1.16.5: 208 | B 137 and 123; 115 and 112; 129 | yes |
| December 26: 1.21.1 and 1.20.1, the map's ground kept as a picture as on 1.8.9, its shader only when something changed. On and off in one game, 24 pairs of a second from the same view, a busy laptop | B the shader in every frame | B middle frame 0.01 and 0.02 ms better, pairs apart by 0.3 ms | no: nothing that can be seen above the noise |
| December 26: up to 1.21.4, all heads and shapes of the map in one draw from one texture (`game/Heads`); up to 1.21.1 all tags in one, and the map's words; everywhere the lines of Arrow Path and Aim Point in one. 1.20.4, Intel Iris Xe, 1280 x 720, 18 players with tags, a pearl in the hand. In every frame against in Lunar's picture, 10 pairs of two seconds from the same view, one start each | B the middle frame costs 1.4 ms more, 212 to 171 FPS | B 0.40 ms, 263 to 239 FPS. The same picture | yes |
| 26.4.1, [the lobby](LOBBY.md#in-2641), Vulkan, quiet, NVIDIA 596.49: [bodies of players and stands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), a record per part, about 108 a frame with their outlines. On and off in turns, six rounds. Where the time of models goes instead was not looked at any more; armor was not built | A 414 FPS, 1% low 138 | 415, 140: 1.8 %, +- 2.0, not decided. B, Intel, Mesa 26.2.5: 102 to 105, 3.8 %, +- 1.7 | set aside on the branch `crowd-modern`, bodies are still on there |
| 26.4.1, the same lobby and driver: [things in hands and their outlines as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), once a draw with nothing else in it is ours alone. Bodies the game's way on both sides, six rounds | A 334 FPS, 1% low 109 | 407, 133: 27.5 % faster, +- 3.9. Frames with a tick 15.9 %, +- 4.1; the slowest twentieth 19.5 %, +- 5.4 | yes |
| 26.4.1, [the lobby](LOBBY.md#in-2641), Vulkan, quiet, NVIDIA 596.49: [things in hands and their outlines as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641) of finished models, inside the game's own draws. On and off in turns, six rounds, measured before the shelf of models moved to `fast/` | A 340 FPS, 1% low 135 | 403, 156: 22.1 % faster, +- 2.3. Frames with a tick 12.3 %, +- 3.4; the slowest twentieth 14.2 %, +- 4.0 | yes |
| 1.21.1 and 1.20.1, the limit of drawing held things as copies: 80 armored players with swords who turn, the swords drawn and left out altogether in turns of 4 s, six groups, Intel Iris Xe. A picture shows that they are gone | B 194 and 207 FPS | 192 and 209. At most -0.8 %, +- 4.5, and 1.2 %, +- 4.4 | not built. On a fast PC, which waits for the processor, it was not tried |
| 26.3: sides of solid blocks that look away from the sun not sent into a pack's shadow map (`SunSides`). It builds there with nothing but its version line. On 26.4.1 it was 2 % of a frame | - | not measured | no: too little to show |
| 26.4, [the lobby](LOBBY.md#in-2641), Vulkan, Intel Iris Xe, Mesa 26.2.5, while other programs took 5.6 cores: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). Four rounds. Frozen moments the same with and without | B 18 FPS, 1% low 5 | 21, 5. Average 24.2 % faster, +- 10.4; the slowest twentieth 25.0 %, +- 17.8 | yes, as on 26.4.1, whose code is the same |
| 1.21.11, [the lobby](LOBBY.md#in-2641), OpenGL, NVIDIA 596.49, 2560 x 1440, other programs took 2.8 cores: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). Five rounds | A 182 FPS, 1% low 62 | 210, 72. Average 16.3 % faster, +- 3.5; frames with a tick 10.3 %, +- 2.6; the slowest twentieth 15.2 %, +- 6.1 | yes |
| 1.21.11, the same: work after the tick. Five rounds. On the laptop, five rounds, two of them disturbed: frames with a tick 7.1 % faster, +- 3.0, the slowest twentieth not decided, 6.0 %, +- 7.1 | A 237 FPS, 1% low 81 | 240, 85. Frames with a tick 11.9 % faster, +- 5.9; the slowest twentieth 7.2 %, +- 7.0; average not decided: 1.4 %, +- 4.7 | yes, under Windows |
| 1.21.11, [the lobby](LOBBY.md#in-2641), OpenGL, Intel Iris Xe, Mesa 26.2.5, 1920 x 1080, quiet: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). Four rounds. Pictures of five frozen moments are the same with and without | B 81 FPS, 1% low 28 | 88, 32. Average 11.4 % faster, +- 6.3; the slowest twentieth not decided: 17.5 %, +- 28.1 | yes |
| 1.21.11, 80 armored players who turn, with things in their hands, Intel Iris Xe, Mesa 26.2.5: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), after the repair for Lunar's recordings. Turns of 4 s, six groups | B 245 FPS, 1% low 80 | 268, 108. Average 10.0 % faster, +- 8.9; 1% low 47 %, +- 47: too uneven | see the rows above |
| 26.4.1 and 26.3, the lobby on an M3 Pro, Metal, once more with a look every three seconds at what else runs: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). Six rounds each. For 5 to 60 seconds at a time the whole Mac fell to about 48 FPS, probably because its charger was too weak. These seconds are left out on both sides ([the rule](LOBBY.md#measure)): 32 and 33 of 114 | C 26.4.1: 266 FPS; 26.3: 298. 1% low in rounds without a slow second 122 and 122; 146 and 124 | 287; 320. 1% low 133 and 143; 145 and 162. Average 10.5 % faster, +- 3.3, and 9.9 %, +- 4.3; the slowest twentieth 12.1 %, +- 11.3, and not decided: 6.6 %, +- 11.0 | yes |
| 26.4.1, the lobby on an M3 Pro, Metal (Pure Metal), 1440 x 900: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). Four rounds, in the last one the Mac ran at half its speed; 5 of 76 seconds are left out. Pictures of five frozen moments are the same with and without | C 235 FPS, 1% low 60 | 257, 73. Average 10.0 % faster, +- 4.6; the slowest twentieth 7.7 %, +- 6.5 | see the row above |
| 26.3, the same: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). Two of four rounds at a third of the speed, so the numbers do not count. Pictures the same | C - | - | see the row above |
| 26.4.1 and 26.3, the same Mac: work after the tick. The Mac was slow nearly all the time, so neither run counts | C - | - | off on the Mac until it is measured |
| 26.4.1, [the lobby](LOBBY.md#in-2641), Vulkan, NVIDIA 596.49, 2560 x 1440, other programs took 6.3 cores: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), after the repair for Lunar's recordings. On and off every half second, five rounds | A 186 FPS, 1% low 75 | 240, 76. Average 30.8 % faster, +- 4.2; frames with a tick 20.0 %, +- 4.5; the slowest twentieth 18.4 %, +- 6.2 | yes |
| 26.2, the same, OpenGL, other programs took 2.3 cores: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), plain things only | A 245 FPS, 1% low 87 | 291, 96. Average 18.4 % faster, +- 4.1; frames with a tick 9.9 %, +- 4.9; the slowest twentieth 12.5 %, +- 5.8 | yes |
| 26.3, [the lobby](LOBBY.md#in-2641), OpenGL, NVIDIA 596.49, 2560 x 1440, other programs took 1.1 cores: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641). On and off every half second, five rounds | A 285 FPS, 1% low 97 | 367, 126. Average 29.7 % faster, +- 2.9; frames with a tick 19.8 %, +- 5.0; the slowest twentieth 26.3 %, +- 6.8 | yes |
| 26.2, the same lobby, OpenGL, Intel Iris Xe, Mesa 26.2.5, 1920 x 1080, quiet: [things in hands as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), plain things only. Six rounds. Before the faces were compared one by one every thing was new in each frame, and it was 1.5 % slower | B 89 FPS, 1% low 45 | 97, 50. Average 11.9 % faster, +- 2.2; the slowest twentieth 11.0 %, +- 5.3 | yes |
| 26.3, [the lobby](LOBBY.md#in-2641), OpenGL, NVIDIA 596.49, 2560 x 1440, other programs took 2.2 cores: the map's look at the ground and random blocks after the tick, spawners look at the distance first. Five rounds | A 294 FPS, 1% low 103 | 294, 111. Frames with a tick 12.2 % faster, +- 4.2; the slowest twentieth 8.2 %, +- 4.6; average not decided: -1.4 %, +- 3.6 | yes |
| 26.2, the same work after the tick, Intel Iris Xe, Mesa 26.2.5, 1920 x 1080. Six rounds, twice | B 95 FPS, 1% low 37 | 92, 41. Frames with a tick 4.3 % faster, +- 2.3, those without 2.8 % slower, +- 1.9; the slowest twentieth not decided: -0.1 %, +- 5.1 | not yet, see the next row |
| 26.2, the same under Windows, NVIDIA 596.49, 2560 x 1440, other programs took 3.9 cores. Five rounds | A 213 FPS, 1% low 74 | 220, 86. Frames with a tick 12.7 % faster, +- 4.4; the slowest twentieth 11.1 %, +- 4.2; average not decided: 2.3 %, +- 3.6 | yes, under Windows |
| 26.3, the same lobby and laptop: the map's look at the ground and random blocks after the tick, spawners look at the distance first, all together. Six rounds | B 100 FPS, 1% low 42 | 100, 49. Frames with a tick 8.9 % faster, +- 2.6; the slowest twentieth 11.0 %, +- 4.8; average 2.4 %, +- 1.6 | yes |
| 26.3, [the lobby](LOBBY.md#in-2641), OpenGL, Intel Iris Xe, Mesa 26.2.5, 1920 x 1080, quiet: [things in hands and their outlines as copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), after the repair for Lunar's recordings. On and off every half second, four rounds | B 90 FPS, 1% low 43 | 99, 54. Average 14.6 % faster, +- 5.8; frames with a tick 13.2 %, +- 5.5; the slowest twentieth 18.1 %, +- 11.8 | yes |
| 1.21.11, the same copies, NVIDIA 596.49: 100 players with things and outlines in a scene of our own, four pairs of 4 s, the first pair left out as the game was still warming up | A 540 FPS | 737: 36 % faster | yes |
| December 26: the map of the newer versions keeps the corners of shapes that never change (`stamp`, as on 1.8.9) and sends the shader's numbers only when they changed. 26.4.1, Vulkan, NVIDIA 596.49, no window, 8 players, round map. In every frame against in Lunar's picture, 16 pairs of two seconds from the same view, one start each | A the middle frame costs 0.165 ms more, the slowest 1% 1.4 ms | A 0.09 ms, 0.2 ms. The last pairs were disturbed by other programs. What is left: ground and its numbers, a draw for each player's head | yes |
| December 26: newer versions, the map, Aim Point, Arrow Path and tags [out of the picture Lunar keeps of the HUD](MAP.md#fresh-in-every-frame), for smoothness and not for speed. 26.2, 40 players with tags | A map in 84 of 1,000 frames, the others in 131 of 1,500 | A in every frame. It costs what the row above says. The line of sight of each tag is looked up once a tick | yes |
| December 25: 1.8.9 with BSL on High, 2560x1440, NVIDIA 596.49, while other programs worked: [the end of a frame waited awake](../weave-mods/atw-render-boost/README.md#the-end-of-a-frame) in place of `Thread.yield`. Standing and in flight, 144 FPS and no limit, in turns of half a second, 48 s of each | A 41 stalls while the processor was given away, 449 ms in all; from one frame to the next at 144 FPS 1.2 to 1.8 ms | none; 0.9 to 1.1 ms. FPS and the age of the input the same (at 144 FPS 5.1 ms standing, 7.1 in flight until the card is done). Stalls for the card stay | yes |
| December 25: 1.8.9 with BSL, [the lobby](LOBBY.md), NVIDIA 596.49: [the ground as triangles](../weave-mods/atw-render-boost/README.md#triangles-under-a-shader-pack) from one list, without the geometry shader Zink uses for quads. In turns of half a second, 48 of each; seven of eight rounds disturbed | A 6.10 ms a frame | 0.65 ms less, +- 0.22. The same for people: 0.06 ms more, +- 0.22 | ground yes, people no. Same pictures with all five looks. Without a pack it brought nothing, see below |
| December 25: 1.8.9 with BSL on High, 2560x1440, in flight, NVIDIA 596.49: [another buffer beside a full region](../weave-mods/atw-render-boost/README.md#a-full-region-gets-another-beside-it) in place of a larger copy that waits for the graphics card. Two runs of each in one start; average and 1% low | A a buffer for each piece 153, 70 and 149, 64; regions that grow 161, 42 and 163, 45: 22 growths in 12 seconds took 340 ms | A 164, 94 and 161, 81: ten new buffers took 4 to 5 ms | yes, and regions with a pack again. No piece damaged in 18 checks on B with MakeUp and BSL, 208 further buffers |
| December 25: Silverbox leak check for RegionGaps, 1.8.9 with packs offline: 30 look changes and 10 world changes in one start, with `alive` snapshots after each block | no lifecycle counters or snapshots | look snapshots rose only 1166 to 1170 buffers and 135 to 142 MB, then held; every world snapshot was 1160 buffers and 82 MB, with 180 to 183 textures and 46 to 48 lists. Added `regionsGenerated`, `regionsDeleted` and `regionsLive` to the snapshots for the next run | no leak found in this run; no performance claim |
| December 25: 1.8.9 with BSL, [the lobby](LOBBY.md), NVIDIA 596.49: solid ground in the shadow map with the side toward the sun only (`Ground.sun`). On and off every half second, eight rounds | A 164 FPS | 167, 1.6 % faster, +- 0.1 | yes. Same shadows in low and high sun, BSL and Reimagined |
| December 25: the same: [where people are](../weave-mods/optimal-zone/docs/RENDERING.md), so that no shape behind walls comes over them, from the depth before and after the crowd. In place of drawing everybody five times more, a pixel to each side, against bright lines at night. Each left out in turns, two different runs | A 0.68 ms of a 6.35 ms frame, +- 0.08 | 0.18 ms, +- 0.18; five of eight rounds disturbed | yes. No line left, BSL and Reimagined, day and night |
| December 25: the same, for people: smooth colors in place of flat ones, so that Mesa leaves out a step on the chip | A 167 FPS | 167, 0.0 %, +- 0.1 | no |
| 1.8.9 with a shader pack, BSL, [the lobby](LOBBY.md), NVIDIA 596.49: [the crowd worked out once a frame by the graphics card](../weave-mods/optimal-zone/docs/RENDERING.md#a-crowd-in-a-handful-of-draws-crowdbodies) and drawn with the pack's programs into shadow map and picture. On and off every half second, eight rounds, two of them disturbed | A 95 FPS | 121, 36 % faster, +- 5; the slowest twentieth 34 %, +- 7 | yes. Same pictures with BSL and Reimagined by day, and on Silverbox with BSL on Low |
| December 25: 1.8.9 with a shader pack on High, 2560x1440: a buffer for each piece of ground in place of OptiFine's Render Regions, which left holes in it. With, without, without, with; average and 1% low | A BSL in a forest 228, 158 and 228, 142; in flight 157, 67 and 154, 65. Mellow 354, 179 and 355, 230; 352, 101 and 352, 108 | A BSL 219, 161 and 220, 165; 153, 90 and 153, 95. Mellow 341, 222 and 343, 211; 344, 151 and 347, 196 | yes, for right pictures |
| 1.8.9, [the lobby](LOBBY.md), v11, quiet: `groundLater` and `Animations.spread` together, on and off every half second, eight rounds. Their work lands in different frames, the pictures' mostly in the first after the tick, the map's in the second | A 638 FPS, 1% low 251 | 641, 279. Frames with a tick 27.0 % faster, +- 1.5; the slowest twentieth 17.3 %, +- 1.8; frames without a tick 1.4 % slower, +- 0.6, as they do that work now | yes |
| The same way: the map's pictures from arrays (`MapBatch.arrays`) | A 543 FPS, 1% low 203 | 626, 230. Average 13.1 % faster, +- 1.3 | yes |
| The same way: the font does not ask OpenGL for the color before each line (`TextColor.known`) | A 658 FPS, 1% low 317 | 661, 315. Average +0.5 %, +- 0.5: not decided | no, taken out again |
| December 25: 1.8.9, a tick without idle housekeeping (`LessWork`: random letters when read, old lines of text once a second, clouds ask the distance first) and the player list's icons in one go (`ListIcons`), all together, 8 rounds in turns, other programs busy 19 % of the time | A 858 FPS, 1% low 195 | 865, 198. Frames with a tick +7.3 %, +- 3.7; average +0.4 %, +- 2.5, and slowest twentieth +4.2 %, +- 4.8: not decided | yes |
| One drawing of the player list, 100 players, heads and hearts, in turns of 50 | A 0.45 and 0.61 ms; 0.69 before our own stripping of color codes went | B 0.31 and 0.45 ms, every pixel the same | yes |
| Lunar's loop over its pictures (8 % of a tick) once a second instead of on every tick | It also moves its animated pictures and puts loaded ones in place | not tried | no |
| 26.4.1, [the lobby](LOBBY.md#in-2641), quiet: the map looks at the ground in the two frames after a tick (`Minimap.groundLater`), random blocks two frames later (`RandomBlocks.later`), spawners look at the distance first (`NearPlayer`), all together. On and off every half second, eight rounds | A 336 FPS, 1% low 123 | 333, 133. Frames with a tick +16.0 %, +- 2.1, slowest twentieth +10.3 %, +- 3.8, average not decided: +0.6 %, +- 1.8 | yes |
| December 25: 1.8.9, the map's 3D ground kept as a picture (`MapPicture`): its shader runs only when the ground looks different, before the world, and other frames lay the picture over. [The lobby](LOBBY.md) on the Mac with our Metal library, 2716x1698, on and off every half second, four rounds | C 843 FPS, 1% low 372 | 871, 386. Average 3.7 % faster, +- 1.1; the slowest twentieth 4.3 %, +- 2.0. Redrawn frames are the same to the pixel; in between 3 to 5 % of the map's pixels differ, at edges of cells | yes. The lobby is flat. In a landscape, where the shader walks farther, full screen 3024x1964, eight rounds of three seconds in turns: 745 to 839 FPS, about 0.15 ms a frame |
| December 25: 1.8.9, a section of a chunk knows whether it holds any liquid, so entities do not search for water and lava where there is none, and the thousand random places around the player are read from the nine chunks at once. The profile gave both 16 % of a tick. [The lobby](LOBBY.md), quiet, on and off every half second, six rounds | A 1,208 FPS, 1% low 474 | 1,210, 516. Frames with a tick +0.8 %, +- 2.4; average 0.0 %, +- 1.2: not decided, though the answers were the same 286,000 times | no. The profile puts the wait for memory on whichever method is seen there: measure before believing a share |
| December 25: 1.8.9, the chat kept as a picture (`ChatPicture`), drawn anew every 50 ms like the rest of Lunar's HUD and at once when a line comes. [The lobby](LOBBY.md), on and off every half second, six rounds | A 1,181 FPS, 1% low 482 | 1,216, 505. Average 3.0 % faster, +- 0.8; frames with a tick 2.4 %, +- 2.0; the slowest twentieth 3.6 %, +- 3.0. The same pixels. C with our Metal library, 830 FPS, five rounds: average 0.0 %, +- 0.7 | yes, but not on Macs |
| December 25: 1.8.9, the tick's own frame cleared out: moving pictures, compass and clock all in the third frame after it, the map's look at known ground in up to eight parts, random blocks, light and the round over all chunks one each from the fourth frame on. [The lobby](LOBBY.md), quiet, on and off every half second, eight rounds | A 1,265 FPS, 1% low 529 | 1,255, 526. Frames with a tick 2.5 % faster, +- 1.6, all others 0.8 % slower, +- 0.7. Each alone, over the 13 frames from a tick on: 0.37, 0.30 and 0.35 ms more, +- 0.15, and none of them makes the tick's frame shorter. The moving pictures together cost their one frame 0.51 ms | no, taken out: work in pieces costs more than whole, and the slowest frames stay |
| December 25: 1.8.9, the player list's backgrounds and lines of text collected: one draw for all backgrounds, one for each page of the font, places and colors in the corners, in place of Lunar's display list for each line. 100 players, the thread's time for one drawing of the list, in turns | A 0.64 ms, NVIDIA 596.49; C with our Metal library 0.27 to 0.43 | A 0.52; C 0.46 to 0.65. On C, drawn over and over, the list costs as much with its lines not drawn at all, 0.28 to 0.37 ms | no. Finished display lists cost Metal nothing. And Lunar draws pings as numbers its own way, at once, so they ended up below what still waited |
| December 25: 1.8.9, the limit of the player list's own work, on the Mac with our Metal library, at the redraws of a running game, 100 players: an unchanged list played back from a recording; order, names, pings, heads and points still looked up to notice a change. Thrown at random for each redraw, 98 against 81 | C 0.363 ms for the list, +- 0.006: order 0.04, names 0.04, widths 0.04, text 0.14, icons and backgrounds 0.06 (`listclock`) | C 0.178, +- 0.004: 0.185 ms less, and at best, because our library does not know lists that draw while they are recorded. One redraw in four found a change and cost 0.31 ms more | not built: less than 0.2 ms of one frame in 50 ms, and most of that is lost again when pings or names change |
| December 25: 1.8.9, the limit of what Lunar does before each tick: all of it left out (`lunarBefore`) | a frame with a tick 2.0 to 2.3 ms on C | C 0.14 and 0.16 ms less, +- 0.04; A 0.07, +- 0.035 | not built: most of it has to happen |
| What a part of a frame costs at most: left out at random every eight frames, 1.8.9, [the lobby](LOBBY.md), quiet, December 25, middle of a frame of 0.76 ms (`Skip` in the test mod) | A chat 0.035 to 0.041 ms, particles 0.010 to 0.060, sky 0.023, hand 0.018 | | clouds, light map, random blocks, hearts and sidebar: below 0.01 ms in such a frame. Work on them can only help the frames in which they are drawn anew |
| December 25: 1.8.9, look-ups of a tick: entity data and chunks from arrays (`LookUps`), no look for walls around armor stands, the chunks around all players as bits (`ActiveChunks`), and Lunar's loop over all its pictures (12 % of a tick) only over those that load or move (`Pictures`). All together, [the lobby](LOBBY.md), on and off every half second, six rounds | A 1,183 FPS, 1% low 410 | 1,223, 485. Frames with a tick 16.4 % faster, +- 3.1; the slowest twentieth 9.7 %, +- 2.4; average 3.1 %, +- 1.1. The array look-ups and the stands alone, eight rounds: average +3.3 %, +- 2.0, frames with a tick +5.8 %, +- 4.0; drawing the crowd asks for entity data too. C with our Metal library, 833 FPS, hearts in one draw included, six rounds: frames with a tick +7.9 %, +- 1.9; average and slowest twentieth not decided | yes |
| 26.4.1, [the lobby](LOBBY.md#in-2641), v11, Vulkan, 2560 x 1440: what the outlines through walls cost. Off and on every half second, four rounds | A without 345 FPS, 1% low 114 | with them 246, 88: 28.7 % slower, +- 4.3, and about 70 of 180 draws a frame | they stay, but this is the largest single thing to make cheaper |
| 26.4.1, [the lobby](LOBBY.md#in-2641), Vulkan: outlines of players and armor stands as [copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641), the bodies stay with the game (`Copies.bodyOutlines`). NVIDIA 596.49, 2560 x 1440, eight rounds while other programs took 11.4 cores, and six rounds with 4.0; Intel Iris Xe, Mesa 26.2.5, five rounds. Frozen moments, and players who crouch, lie, hold shields or stand behind a wall, are the same with and without | A 171 FPS, 1% low 69; 249, 88. B 65, 13 | 176, 72; 248, 88; 67, 12. Average 4.8 % faster, +- 2.6; 3.1 %, +- 2.5; 3.6 %, +- 3.5. Frames with a tick 3.9 %, +- 2.6. The slowest twentieth only decided on the laptop: 5.0 %, +- 4.8 | yes, on 26.4 and 26.4.1, not on a Mac |
| 26.3, the same, OpenGL. NVIDIA 596.49, 2560 x 1440, eight rounds while other programs took 4.9 cores and drew too; Intel Iris Xe, Mesa 26.2.5, four rounds. The same pictures as above are the same with and without | A 124 FPS, 1% low 46. B 72, 19 | 127, 46; 70, 16. Average 3.2 % faster, +- 3.1, the slowest twentieth 5.6 %, +- 3.6, frames with a tick not decided: 0.3 %, +- 3.1. The laptop not decided: 1.2 %, +- 5.3 | yes, not on a Mac |
| 1.21.11, [the lobby](LOBBY.md#in-2641), OpenGL, NVIDIA 596.49, 2560 x 1440: what all names above heads cost at most, left out and back every half second (`Bench.noNames`). Six rounds on a busy computer; on the laptop, four rounds, not decided: -1.3 %, +- 7.7 | A 75 FPS, 1% low 24 | without them 74, 25. Average 5.6 % faster, +- 4.1; the slowest twentieth not decided: -0.2 %, +- 4.7 | open: a cheaper way to draw them can only save part of that |
| 26.4.1: armor as [copies](PERFORMANCE.md#things-in-hands-and-bodies-on-12111-and-262-to-2641) of its own, marked while the game hands armor over (`speed/crowds`, 2cd3e1d0). Read, not played: the game writes the corners later, when the mark is gone, so nothing would change. The outlines of players' armor ride along with `Copies.bodyOutlines` anyway, as it has the model of players | - | - | no. Armor itself has to be known when it is written, and its trim and shine have to go the same way in the same frame |
| 1.8.9, [the lobby](LOBBY.md), v11, quiet: `groundLater` and `Animations.spread` together, on and off every half second, eight rounds. Their work lands in different frames, the pictures' mostly in the first after the tick, the map's in the second | A 638 FPS, 1% low 251 | 641, 279. Frames with a tick 31.0 % faster, +- 2.0; the slowest twentieth 18.9 %, +- 2.1; frames without a tick 1.4 % slower, +- 0.5, as they do that work now | yes |
| The same way: the map's pictures from arrays (`MapBatch.arrays`) | A 543 FPS, 1% low 203 | 626, 230. Average 14.0 % faster, +- 1.5 | yes |
| The same way: the font does not ask OpenGL for the color before each line (`TextColor.known`) | A 658 FPS, 1% low 317 | 661, 315. Average +0.5 %, +- 0.5: not decided | no, stays off |
| 1.8.9, [the lobby](LOBBY.md): Lunar's motion blur in one pass instead of three (`frame.MotionBlur`), motion blur on. On and off every half second, eight rounds, quiet | A 563 FPS, 1% low 223 | 561, 224: not decided, a difference from 0.8 % on would have shown | costs nothing on A; it is there for C |
| 1.8.9, [the lobby](LOBBY.md): the map's look at the ground for a tick comes one frame later (`groundLater`). On and off every half second, eight rounds | A frames with a tick | 17.2 % faster, +- 1.9; the slowest twentieth 11.9 %, +- 2.2; average 0.9 %, +- 0.7 | yes |
| 1.8.9, the lobby: water, fire and other moving pictures of a tick are sent over the frames after it (`Animations.spread`). The same way | A frames with a tick | 9.0 % faster, +- 2.0; the slowest twentieth 6.4 %, +- 3.0; average the same, +- 1.0 | yes |
| 26.4.1 on the Mac with Complementary Reimagined: the world at 67 % of each side with Pure Metal's smooth scaler and light sharpening, words and outlines at full size, 67, 100, 67. Average and 1% low, December 25, a quiet hour | C 2560x1440: Low 96, 91; Medium 66, 62. 3024x1842: Low 71, 65; Medium 50, 43 | C Low 144 and 147, 109 and 131; Medium 98 and 106, 86 and 90. 3024x1842: Low 110 and 110, 98 and 88; Medium 77 and 81, 68 and 72 | yes, by itself when full size misses the screen's rate |
| 26.4.1: the outline effect's passes, and the depth for words of the world, only where outlined players and words are on the screen (`Spot`), three players in view, on, on, off, by the chip's own time | C 0.90 ms | C 0.68 and 0.68 ms. Same pictures at three times of day | yes. In a crowd around the player it saves nothing |
| December 25: 1.8.9, our map in three draws of one list of corners (`MapBatch`) instead of about five calls for each corner. The map's own time per frame, middle of 9,000 frames with four players on it; with 100 players in the lobby. Same picture | A 0.034 ms; 0.24 to 0.28 ms | A 0.020 ms; 0.09 to 0.15 ms, its look at the ground included | yes |
| The map of a room made on joining a world instead of at the first door (`Inside.make`). The first tick inside, replayed without a game | A 9 to 40 ms | A 6 ms at most, middle of the first second 3 | yes |
| 1.8.9: signs, banners and closed chests from one buffer, a draw for each picture (`StillTiles`) | A in the lobby, 80 of them, eight rounds in turns | 3.7 % more frames, +- 1.7, the slowest twentieth 3.9 %, +- 2.8. With 225 in view their share fell from about 1.0 to 0.1 ms | yes |
| 26.4.1: sides of solid blocks that look away from the sun are not sent into a pack's shadow map (`SunSides`). The shadow pass by the chip's own time, Complementary Reimagined, Medium, the world at 67 %, on, on, off, December 25 | C 3.02 ms | C 2.76 and 2.75 ms. Same pictures in the morning, at noon and in the evening | yes. 2 % of a frame |
| 26.4.1 on the Mac with Complementary Reimagined, 2560x1440: the world drawn at 67 and at 50 % of each side and scaled up by MetalFX (spatial), the HUD at full size. Average and 1% low, forwards and backwards, December 25 | C Medium 60 and 61 FPS, 50 and 56; Low 88 and 88, 75 and 76 | C 67 %: Medium 89 and 91, 77 and 82; Low 134 and 134, 124 and 120. 50 %: Medium 110 and 113, 80 and 58; Low 171 and 171, 117 and 139 | open: at 50 % leaves and vines are visibly softer. MetalFX makes leaves harsh and gives letters halos: at 67 % Pure Metal's smooth scaler with light sharpening is closer to full size and took 0.8 ms less (Medium 93 against 100 FPS, one run each). Of a Medium frame about 6.4 ms do not shrink with the size, of a Low one 4.0 |
| 26.4.1 with Complementary Reimagined, Medium, 2560x1440: the ground's shadow kept and renewed in slices (`KeptShadow`). The chip's own time for a frame, off, on, on, off, December 25 | A 4.38, 4.40 ms, of it shadows 0.66; 228, 227 FPS | A 4.26, 4.27 ms, shadows 0.53; 235, 234 FPS | no: 3 % is too little for a new way to go wrong. The code is on the branch `kept-shadow`. Other games may have run beside it, so the 1% lows (126 to 197) say nothing |
| The same on the M3 Pro, one pair for each level | C Low 88.1, Medium 61.6 and 61.3, High 51.6 FPS | C 88.2, 59.3 and 58.4, 47.3 | no: at 60 FPS there are 3 slices, and the ground on all sides is about three times what Iris draws |
| 1.8.9: ground after a change of world (`Loading`). A lobby of 625 chunks from a server on this computer, 12 chunks, from the first chunk until all in view is there, December 25, 2026 | B at 67 FPS 5.5 s, at 177 FPS 3.4 s; line of 60 ms with 1 % loss 7.2 s | B 2.9 s, 2.9 s; 5.4 s. The server takes 3.1 s to send it, over that line 6 s, with what is out of view | yes |
| The same while playing, parts off and on in turns, 28 to 35 changed blocks | B flying 262 FPS, longest frames 46 and 41 ms; turning 253, 61 to 64 ms; a block that changes close by 7.1 ms, while all is built anew 8.9 ms | B 275 FPS, 40 and 40 ms; 251, 62 to 67 ms; 7.1 and 8.7 ms. A turning 188 and 186 FPS, block 4.8 and 5.4 ms | yes: no price |
| The same with finished pieces sent for at most 1.5 ms a frame while playing, and more of them built ahead | B a block that changes close by, while all is built anew: 19 ms | 24 ms: it waits behind the others | no: only until the first view is whole |
| 1.8.9: the wood of item frames kept as one mesh (`FrameWood`) instead of a draw for each of its sides | A in the lobby, 40 frames 0.34 ms; B 0.54 ms; C all entities 8.6 ms | A 0.09 ms, the whole frame 0.37 ms less, 3 standard errors; B 0.19 ms; C 7.9 ms, 3 standard errors. December 25, C again, switched at random 1,505 times: a frame 0.08 ms longer (+- 0.04) | yes, not on the Mac |
| 1.8.9: maps in item frames in one draw from one texture (`FrameMaps`) | A in the lobby, 24 maps: 0.24 ms for all frames; B, 50 maps in view, all entities 0.51 and 0.50 ms | A 0.20 ms; B 0.23 and 0.22 ms | yes |
| 1.8.9: round shadows in one draw (`Shadows`). In the lobby on A the difference is lost in the noise | B, 64 animals, all entities 2.31 and 2.31 ms | 1.95 and 2.00 ms | yes |
| 1.8.9: sides of blocks that look away from the camera are not sent (`GroundSides`), on top of the next row. Same pictures at nine places | B over terrain, 12 chunks, turning: 297 and 307 FPS, 1% low 159 and 172, graphics chip 3.3 ms | 388 and 385 FPS, 202 and 199, 2.6 ms. A in the lobby: 0.02 ms more on the game's thread, the frame the same. C in the lobby: 0.35 instead of 0.25 ms for the ground, the frame no better | yes, not on the Mac |
| 1.8.9: one draw for each Render Region and layer instead of one whenever the next piece lies in another region (`Ground`) | A in the lobby, drawing the ground 0.35 ms; B 0.66 ms; C 0.57 ms | A 0.07 ms; B 0.25 ms; C 0.30 ms | yes |
| The same as triangles from a list the graphics card reads by itself, without the geometry shader Zink uses for quads; signs and chests too. December 25, the [lobby](LOBBY.md), turns of half a second over 8 rounds | A about 640 FPS | A 0.5 % less (+- 0.6), frames with a tick 0.2 % less (+- 1.3) | no: nothing beyond the noise, taken out again |
| 1.8.9: leaving out ground that stands behind other ground. An empty trial that tests the boxes of all hidden pieces and an eighth of the others against the depth and draws nothing less. December 25, 2026, a landscape at 8 chunks from a hill, in a forest and in flight, six seconds each, without, with, with, without | B at 1280x720 598, 663 and 590 FPS, at 1920x1080 355, 361 and 359. Of the ground's corners in view 45, 64 and 63 % are hidden. All solid ground costs the chip 0.70 to 1.05 ms | B at 1280x720 402, 431 and 378 FPS, at 1920x1080 262, 274 and 267. The test costs the thread 0.06 to 0.10 ms, but the chip 1.05 to 1.24 ms | no. The test alone costs more than all the solid ground it could save from. Leaving out every hidden corner for nothing would save about 0.3 to 0.5 ms |
| 1.8.9: the sky after the solid ground instead of below it (`SkyLater`), a pack with its own sky. December 25, 2026, the [lobby](LOBBY.md), turns of half a second over 8 rounds | B at 1920x1080 155 FPS, 1% low 83; at 1280x720 226 FPS. A at 2296x1292, NVIDIA 596.49, about 850 FPS | B at 1920x1080 12.1 % more (+- 0.4), slowest twentieth 9.0 % (+- 1.1); at 1280x720 with the next row 2.2 % (+- 0.6). A the same, +- 0.4 | yes. Every pixel the same at 30 places, among them the sun at the edge of a hill, night, rain, the void and a pit |
| 1.8.9: the picture of outlines is not laid over the screen while nothing glows (`OutlinePicture`). The same way | B at 1920x1080 174 FPS | B 1.5 % more (+- 0.4), slowest twentieth 1.7 % (+- 0.9) | yes |
| 1.8.9: the HUD without clearing the depth again, left out altogether to see what it could bring at best | B at 1920x1080 171 FPS | B 0.4 % more (+- 0.6) | no: nothing to win |
| 1.8.9: one pass over the pieces in view for all layers instead of one for each (`GroundLayers`), regions found by their place instead of by searching. Same pictures | B at 1280x720 229 FPS. A, NVIDIA 596.49, about 840 FPS | B 1.5 % more (+- 0.6), slowest twentieth the same (+- 1.4). A the same (+- 0.3), slowest twentieth 1.8 % less (+- 1.2) | not in: little for a new way through all of the ground. The code is on the branch `ground-lists` |
| 1.8.9: pieces with the player's own blocks begun by helpers in the tick and collected in the same frame (`OwnBlocks`). A lobby with 16 others who build, a block laid or broken five times a second, December 25, 2026. The frame of such a tick, middle and nine of ten, in turns A B B A within one game | A 2.08 and 3.02, 1.95 and 3.00 ms, any frame with a tick 0.97; B 7.8 and 11.3, 7.8 and 14.0 ms, any with a tick 4.4 | A 1.04 and 1.29, 1.02 and 1.17 ms; B 4.4 and 5.4, 4.4 and 5.3 ms. Every block in the same frame as before, no edge half done | yes |
| 1.8.9: what others build near the player, about 80 blocks a second | A frames with a tick 1.34 ms, those without 1.35 | | nothing to win: helpers build it |
| 1.8.9: the top and sides of grass, and all else without a hole in the layers with holes, drawn first and without the test for holes (`Holes`). They are 41 to 59 % of that layer. December 25, 2026, landscape, switched at random every 24 frames | C with our Metal library 1.03, 0.82 and 1.01 ms a frame at three places; B 1.65 ms of the chip at 720p; A in the lobby 718 FPS | C 0.03 ms less (+- 0.007) at each; B 0 to 0.08 ms less; A no difference (+- 1.1 %). Same picture on B, on C 60 of 4.7 million pixels a little different | yes |
| 1.8.9: only ground that a straight look from the camera can reach is drawn (`StraightLooks`), worked out by a helper beside the frame. A fifth to a half fewer corners in the solid ground. December 25, 2026, 8 chunks on B, 12 on C, switched at random every 24 frames | B in a forest 1.48 ms a frame; sprinting over open land 686 FPS, 1% low 204. C with our Metal library 1.03, 0.82 and 1.01 ms at three places. A in the lobby 702 FPS | B 0.05 ms less (+- 0.01); sprinting 708 FPS, 1% low 215. C 0.04, 0.08 and 0.02 ms less (+- 0.007). A 1.3 % more (+- 1.3), frames with a tick 2.9 % (+- 2.2). In 53,000 frames of running, falling, flying and looking through small holes nothing visible was missing but single pixels in 3 of them, at the border of two regions | yes. An earlier form, which copied more on the thread of the game and began anew with every piece that arrived, made the slowest hundredth 8 % worse while sprinting |
| 1.8.9: the ground with 20 bytes a corner in place of 28, and Metal functions of its own (`PackedGround`). December 25, 2026, landscape at 12 chunks, 2790x1698, switched at random every 24 frames | C with our Metal library 0.94, 0.72 and 0.86 ms a frame at three places; the longest frame of 20 1.8, 1.4 and 1.7 ms | C 0.08, 0.04 and 0.06 ms less (+- 0.01), the longest 0.12 to 0.16 ms less. About 2 % of the pixels by one step of 255 | yes, only with our library. The same functions reading the 28 bytes brought 0.01 to 0.03 ms, 16 bytes 0.02 ms more than 20, but texture places had to be rounded and it showed |
| 1.8.9: a full region gets another buffer beside it, nothing is copied and nothing waits (`RegionGaps.further`). December 25, 2026, driver 596.49, against one buffer that doubles and waits; ten turns each at 60 FPS, in turns within one game, two starts, other programs disturbed some | A 106 frames more than 3 ms late in ten turns; the layers 0.129 ms a frame. B 0.50 ms a frame, nothing waits | A 29 late; the layers 0.132 ms, no difference in quiet rounds. B 0.54 ms. 17 byte checks on A with 99 buffers added, none wrong; water and glass the same to the pixel | with Zink yes, elsewhere no. The first form began each area small: three to four buffers each cost 0.03 ms a frame on A. Now an area begins as large as areas needed lately |
| 1.8.9: the time a limited frame waits goes to new ground (`SpareTime`), and on Zink a region doubles when it is full. December 25, 2026, turning round to ground nobody has looked at, 12 chunks, four turns each way in turns within one game, until all is there; frames more than 3 ms late in those four turns | A (driver 596.49) 1.75 s at 60 FPS and 1.51 s at 144, 36 and 68 late. B 1.68 and 1.38 s, 0 and 17 late; at 120 1.54 s; VSync at 60 1.73 s | A 0.33 and 0.48 s, 19 and 22 late. B 0.39 and 0.59 s, 0 and 10 late; at 120 0.54 s; VSync 0.47 s. The player's own blocks all in the same frame as before (288 of 288), 120 changes of world whole and as fast. C with our Metal library, two turns each: 0.29 instead of 1.70 s at 60 FPS and 0.24 instead of 1.62 s at 144, 5 instead of 27 and 4 instead of 9 late | yes. With all builders busy it was 0.32 s at 144 on B, but every sixth frame was late, since ticks took twice as long |
| 1.8.9: the green edge over the sides of grass, a second quad on each, left out altogether to see what one quad with both pictures could bring at most. December 25, 2026, 12 chunks at 720p, switched at random every 24 frames | B 2.38, 2.09 and 1.90 ms a frame on a hill, in flight and in a forest | B 0.06 (+- 0.03) and 0.05 ms (+- 0.01) less, in the forest 0.03 (+- 0.01) more. C with our Metal library, of 0.76 to 0.92 ms: 0.03 ms (+- 0.01) less at all three places | not built: one quad needs a second look into the texture for each pixel, so less than that would be left |
| 1.8.9: a Render Region grows by our own hand (`RegionGrowth`): only what is used is copied, and the first step is larger. December 25, 2026, all ground anew at 12 chunks | B 66 growths a loading, one or two pieces wrong in 15 of 24 loadings | B 35 growths, 0.14 ms each, the longest 5 ms; 0 of 24 | yes, for the damage and not for speed |
| 1.8.9: `GroundSearch`, two rows below, while ground arrives: only what can be seen is built, and a walk because of a piece built for the first time waits until four times as long as the last walk has passed. December 25, 2026, turning round to ground nobody has looked at, 12 chunks, five times each way in turns, until all is there | B 1.74 to 1.95 s with the search as it was, 0.90 s with OptiFine's own; A 0.21 s with OptiFine's | B 0.87 s; A 0.18 s. On B after a change of world a lobby of 625 chunks 2.89 s, with OptiFine's 2.87, the line is the limit; a map of 25 chunks 0.30 and 0.29 s. 275 changes of world in all five orders, none with a hole. The gain in the lobby stays: A 9.6 % (+- 1.9) | yes. The first form was measured only with all ground built |
| 1.8.9: `GroundSearch`, the next row, on C. The [lobby](LOBBY.md), December 25, 2026, switched at random every 24 frames, 1,505 times | C 5.18 ms a frame | C 0.37 ms less (+- 0.04) | yes |
| 1.8.9: the search for the ground in view without the camera's direction, so that turning needs no new one (`GroundSearch`). It misses nothing OptiFine finds, in the lobby as over terrain; 250 changes of world, 50 in each order, all whole. December 25, the [lobby](LOBBY.md), turns of half a second over 8 rounds | A about 590 FPS | A 7.2 % more (+- 1.1), frames with a tick 3.6 % (+- 1.3), the slowest twentieth 6.9 % (+- 2.3). Where it comes from: that part of a frame takes 0.065 instead of 0.176 ms while walking and turning. An earlier form brought B 0.02 ms, within the noise | yes |
| 1.8.9: level lines over heads really in the names' buffer. December 25, the [lobby](LOBBY.md), a start each | A 642 and 654 FPS | A 838, 771, 784 and 788 FPS | yes. They were meant to be there before: the call from the other mod failed and nothing said so |
| 1.8.9: names and bodies are asked anew on a sign of change, otherwise twice a second and after one to four seconds (`Names.calm`, `Bodies.calm`). Lobby, turns of half a second over 8 rounds, before the line above | A | A +3.9 % (+- 1.5) | yes |
| 1.8.9: worn heads, blocks on stands and shining things in the crowd's buffers (`Bodies.heads`). Lobby, turns of half a second over 6 rounds | A | A +23.2 % (+- 3.7), frames with a tick +11.5 % (+- 3.0); heads alone +3.4 % (+- 0.8) | yes. Lunar shines things in one pass, not in the game's two |
| 1.8.9: shapes behind walls before the bodies, without a copy of the world's depth (`Bodies.early`). A the lobby, B and C 40 to 60 players, turns | A; B 181 FPS; C 257 FPS | A +0.6 % (+- 0.6); B 205 FPS, the chip 0.72 instead of 1.48 ms for living things; C 337 FPS | yes, for where the graphics chip is the limit |
| 1.8.9 on Windows without Zink, NVIDIA's own OpenGL: the crowd's buffers. December 25, lobby, a start each | A 158 FPS, 1% low 67 | A 963 FPS, 1% low 371 | yes, the same switch as on Linux. Same pictures |
| 1.8.9 on Linux: the crowd's buffers with Mesa's own driver, not only Zink. December 25, lobby, 1280x720, a start each | B 84 FPS, 1% low 48 | B 210 FPS, 1% low 92 | yes. The other Zink tricks together: +2.9 % (+- 13.7), left off there |
| 1.8.9: one record for each person instead of one for each box, and the graphics chip works out how they stand (`People`, `Direct.people`). December 25, lobby, turns of half a second over 5 rounds, same picture but for single pixels at edges | A: Zink, NVIDIA 596.49, 1,243 FPS; B: Mesa, 241 FPS | A 1,298 FPS, +3.5 % (+- 1.7); B 249 FPS, +2.5 % (+- 0.8) | yes, with OpenGL 3.3. Slowest twentieth not decided on either |
| 1.8.9: behind walls a flat shape in the team's color in place of the whole player, who is only that when wholly hidden (`Bodies.walls`). 100 players behind a solid wall, turns of half a second, two series | A 0.43 ms for all living things, 808 and 858 FPS | A 0.38 ms, 862 and 901 FPS; only the edge 0.37 ms | yes, mostly for the look: a whole player costs little by now |
| 1.8.9 on the Mac: names, then bodies in one buffer. 40 players and 30 named armor stands, turns of one second | C 177 FPS, living things 3.4 ms | C 233 FPS with names (2.4 ms), 290 with bodies too (0.53 ms) | yes. Same pictures; the old way had stripes between legs in armor |
| 1.8.9: Lunar's motion blur in one pass with two outputs, December 25, 2026. Switched at random every eight frames, 2400×1560, 40 players | C chip 3.62 and 3.63 ms, thread 2.18 and 2.29 | C chip 0.14 and 0.13 ms less, thread 0.13 and 0.10 less (the second not certain). No gain in FPS shown | yes. 0 of 3,744,000 pixels differ after four pictures in a row |
| 1.8.9 on the Mac: no clearing of the window, sky left out, no empty picture for glowing players. One recorded frame, each left out on its own | C 2.62 to 2.72 ms | C at most 0.05 ms less, within the noise | no. Every pass over the whole screen costs 0.3 ms there, the last copy 0.27 |
| 1.8.9 on the Mac: what the slowest hundredth of frames is, 8 to 14 ms. Window, full screen, a fence behind each frame, a limit of 200 | C 1% low 74 to 107 in a window, 93 to 100 full screen, at 190 to 250 FPS | C fence 99 to 104, limit of 240 FPS 120, of 200 FPS 112 | Two causes: a tick, 2.4 to 3.6 ms more in its frame, and a full queue while the chip is 93 to 99 % busy. A fence only moves the wait, a limit gives room |
| 1.8.9: players and armor stands with armor, shine, things in hands and outlines from one buffer of boxes (`crowd.Bodies`), names already in one buffer. December 25, the [lobby](LOBBY.md), turns of half a second over 8 rounds | A about 240 FPS | A about 410 FPS, 71 % (+- 6) more; frames with a tick 50 % (+- 4), the slowest twentieth 58 % (+- 5) | yes. The same pictures but for single pixels at edges; in a crowd outlines behind others now always show |
| 1.8.9: all names above heads, with levels, from one buffer (`crowd.Names`); each name is asked anew about once in 50 ms at a moment of its own, not all in the frame of a tick. December 25, the [lobby](LOBBY.md), A B B A in one start | A 174 and 159 FPS, 1% low 62 and 51, 0.1% low 25 and 37, 1.25 MB of garbage a frame | A 193 and 228 FPS, 1% low 74 and 98, 0.1% low 59 and 76, 0.62 MB | yes. Equal rounds differ by up to 18 %, but both new ones beat both old ones |
| 1.8.9 on the Mac, sharp picture with 40 players and outlines, 12 chunks; two to four rounds each, in turns. The ground from vertex buffers instead of display lists, which OptiFine takes while Render Regions are on and cannot work | C 70 FPS, 1% low 49 | 117, 56 | yes |
| The same: players, labels and particles in fewer draws, as on Zink, with shaders for OpenGL 2.1; marks cleared around a player only. Same pixels | C 117 FPS | 143 to 168 | yes |
| The same: Render Regions without `ARB_copy_buffer`, moving ground by reading it back | C 143 to 168 FPS | 175 to 195 | yes |
| The same, all of it together against v4 with a quarter of the pixels, two rounds each | C 80 and 85 FPS, without outlines 95 and 98 | 210 and 211, 224 and 227 | yes |
| The same: LWJGL tells OpenGL about its window only when that changed | C 175 to 195 FPS | 196 to 206, better in each of four pairs | yes |
| The same: Apple's second OpenGL thread (`kCGLCEMPEngine`) | C 192 FPS | 176 | no. One pair; two pairs without the rows above: 119, 120 |
| The same: at most one frame ahead (a fence), or none (`glFinish`) | C 118 FPS | 119; 97 | no: no frame ever waited behind the graphics chip |
| 1.8.9 on the Mac: all pixels of the screen, four times as many | C 119 FPS | 117 | yes, for the picture |
| 26.4.1: Lunar's own menu, which opens unseen behind ours after every world, is closed again (`Menus.rest`). Our main menu, window of 1280 x 720 | B 39 to 49 FPS, graphics chip 67 to 79 % busy | 120 FPS (the limit), 10 % | yes |
| 1.8.9, `atw-feel`: sure hits turn red at once. From the click to the red, middle of about 35 hits, made-up player on a server on this computer with added ping. One of 171 hits called sure in the last runs was wrong | A 60 ms ping 139 ms, 100 ms ping 203 to 230 ms | A 29 ms and 57 ms; 45 ms with 75 ms ping | yes |
| 1.8.9 on Linux, `atw-feel`: LWJGL remembers the window's size for 0.1 s instead of asking for each movement of the mouse (`Sizes`). Playing while the mouse reports 8,000 a second | B 12 FPS | B 239 FPS, all 39 clicks swung | yes |
| The same on the Mac, playing and in windows, at 2,000 a second, against 125 a second with it: clicks that swung, inventory clicks that worked, places right after dragging, our Settings' groups, list bar, switch and slider | C 40 of 40, 12 of 12, 27 of 27, 36 of 36 | C 39 of 39, 12 of 12, 27 of 27, 36 of 36, no later | yes. At 8,000 nothing was lost either, but macOS itself took 80 ms for each made-up click, so times say nothing there |
| The same in windows with a pointer: movements that wait are joined (`Moves`). At 2,000 a second, clicks in our Settings that did nothing within a second; places right after dragging a stack over nine slots three times | B 13 of 16; 9 of 27 | B 0 of 16; 27 of 27, the same at 8,000 | yes |
| 1.8.9 on the Mac, `atw-feel`: mouse movements no longer stand in line with the clicks (`Moves`). 58 clicks in 6 s at 62 to 75 FPS, 40 players, while the mouse reports 2,000 movements a second. From the click to the swing, middle, and clicks that never arrived | C 543 ms, 28 lost. The same with all of `atw-feel` off. With 0, 125 and 1,000 movements 27 to 33 ms, none lost | C 27 ms, none lost; at 4,000 movements 23 ms, none lost | yes |
| 1.8.9, `atw-feel` as on a Mac: 58 to 76 uneven FPS, the second reading of the mouse off, other games running beside it. From the click to the red, middle, all parts off and on in turns | A 60 ms ping 150 to 172 ms, 30 ms ping 110 ms | A 16 to 54 ms and 35 to 54 ms, longer in the first seconds on a server. Click to swing: 28 to 31 ms without, 24 to 39 ms with it, the 39 while the PC was busy | yes |
| The same: clicks made on the player that were sent as a hit, held for half of the time and for 8 ms, shorter than a frame (`Press.quick`) | A 89 of 104 and 117 of 130 | A 123 of 124 and 115 of 116 | yes |
| 1.8.9, `atw-feel`: with an FPS limit the mouse is read again after its sleep. From the click to the swing, 56 to 90 clicks each | A 60 FPS 40.9 ms, 30 FPS 60.7 ms (no limit 27 ms) | A 27.2 ms and 31.3 ms | yes |
| 1.8.9, `atw-feel`: a click counts for the player it was made on. 30 clicks on a player 2.5 blocks away while the crosshair runs over them at 250 degrees a second | A 17 of 30 sent as a hit | A 30 of 30 | yes |
| 1.8.9: our ticks moved in steps of 12 ms, to arrive just before the server's. 15 hits each | A 85 ms from hit to answer | A 77, 98, 101 ms | no: nothing beyond the noise |
| Up to 1.21.11, which bring no collector of their own: Minecraft's G1 settings | B 1.21.11 flying: 116 FPS, 1% low 29; 40 players 223 | 128 FPS, 31; 221 | yes |
| 26.x: 4 GB of memory instead of 3 where the computer has 16, with Java's ZGC | B flying: 92 FPS, 1% low 22, 17 frames over 33 ms | 103 FPS, 26, 9 frames; with players the same | yes |
| 26.x: G1 with Mojang's settings instead of ZGC, 3 GB | the same | 98 FPS, 21, 25 frames; pauses up to 46 ms with players instead of 22 | no |
| 26.4.1 with 2 GB, as on a computer with 8: G1 instead of ZGC | B flying: 97 FPS, 1% low 26, 14 frames over 33 ms | 96 FPS, 20, 24 frames | no |
| 26.4.1 without the flush of Lunar's built-in browser in every frame, which looked like 1.7 ms on a hidden desktop | B flying 102 FPS, 40 players 223 | 92, 216 | no. The wait only shows where the screen sets the pace |
| 1.8.9 on Linux with Intel graphics: Mesa's second OpenGL thread | B turning 141 FPS, 40 players 160 | 142, 159 | no |
| The same without OptiFine's Render Regions | the same | 135, 157 | no |

## Connecting

| Change | Kept |
|---|---|
| Servers whose address is typed as numbers: no question for the name behind it (1 to 5 s) | not tried: Minecraft compares that name with Mojang's list of blocked servers |
