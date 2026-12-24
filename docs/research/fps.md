# More frames per second: what to try next

Research of December 24, 2026. Only read: no game was started and nothing was measured for it. Computers A (fast Windows PC, NVIDIA), B (Linux laptop, Iris Xe,
16 GB) and C (MacBook Pro, M3 Pro) are those of the [speed log](../SPEED_LOG.md). Versions: 1.8.9, 1.21.11, 26.3, 26.4.1.

**Trust** says how far a source's number can be believed for us. *High*: measured here, or the maker's documentation of a fact. *Medium*: one careful measurement
by somebody else. *Low*: an author's own claim or one run. "Unknown" means that no source has a number, and nobody should invent one.

## What stands out

1. **26.x runs with Java's ZGC on 2 GB (8 GB computers) or 3 GB (16 GB).** Mojang raised its default to 4 GB in the same step in which it chose ZGC ([26.1 snapshot 2][mc261]).
   We took the collector from Lunar and kept our small heap (`recommendedHeapMb` in `src/util/systemmemory.h`).
2. **Our lab never saw that.** `tools/runb.py` in the scratch folder starts the newer versions with `-Xmx4g`. Tests of memory have to go through a package.
3. **1.21.11 gets no collector settings at all.** Java then takes G1 with a pause goal of 200 ms. Mojang's own line for it says 50 ms.
4. **OptiFine's Render Regions are on for everybody on 1.8.9.** The +62 % was measured on A only. Lunar says to turn them off on integrated graphics and Apple silicon ([guide][lunar]).
5. **Intel graphics on Linux do not get Mesa's second OpenGL thread.** AMD and Zink have it by default, Intel's driver does not. One environment variable turns it on.
6. **1.8.9 has two Javas on Windows.** The full package has GraalVM Enterprise 17, the small download has Azul's 17 (`small.py`). Nobody has compared their speed.
7. **Our speed mods are all the newest there are.** For 12 speed mods on 1.21.11, 26.3 and 26.4.1 Modrinth had nothing newer, apart from an alpha of ScalableLux for 1.21.11.

## The ten to try first

One at a time, in this order. Cheap and likely ones come first.

| # | Change | Where | Keep it when |
| --- | --- | --- | --- |
| 1 | 26.4.1: G1 with Mojang's settings instead of ZGC, heap as it is | B with 3072 MB; A with 2048 MB, which stands for an 8 GB computer | 1% low or the count of long frames is better in `fly` and `crowd`, average not worse |
| 2 | 26.4.1: ZGC with 4096 MB instead of 3072 | B, A | The same, and the laptop does not swap |
| 3 | 1.21.11: Mojang's G1 settings instead of none | B, A | The same |
| 4 | `mesa_glthread=true` for OpenGL on Intel | B: 1.8.9, then 1.21.11 | Average is better and an hour of play has no crash |
| 5 | 1.8.9: Render Regions off | B, C | Average or 1% low is better. Then off by default on that kind of graphics only |
| 6 | 26.4.1: Pure Metal's Render Scale at 50 to 75 % with MetalFX, in full screen | C | At least 20 % faster, and Alex likes the picture beside the full one |
| 7 | 1.21.11: Slipstream (another way to show frames on the Mac) | C | Average is better with our menus, Lunar's editor and a resize still fine |
| 8 | 1.8.9: Lunar's Lazy Chunk Loading "Medium" instead of "off (vanilla)" | B, then A | Fewer long frames in `fly`, and no holes in the ground |
| 9 | 1.8.9 on Windows: Azul's Java 17 against GraalVM | A | Whichever is faster goes into both packages |
| 10 | Particle Core, in a scene with many particles | B: 1.21.11 | More than the noise. It brings 11 MB with its libraries |

Mojang's G1 settings are `-XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M`
([Minecraft Help][mcgc]). 32 MB regions are large for a 2 GB heap: if 1 disappoints there, try once without that one flag.

## How to measure here

| What | Tool | Watch out |
| --- | --- | --- |
| Newer versions, frame times | The driver's `bench NAME SECONDS spin\|sweep\|fly\|still`, after `settle` and `unlimit`; `crowd 40` for players. Prints average, 1% low, p50, p99, longest frame | Needs a package with the test mod (`modern/build.py --test`) |
| Is it real | `scripts/benchmarks/rounds.py`, three runs each in turns | It reads only `fps` and `low1`. For collectors also compare `p99` and `max` |
| 1.8.9 on B | `atw-mv/linux/tools/bench189.sh [NAME=VALUE...]` | Looking around and 40 players. It takes environment variables, so number 4 works as it is |
| 1.8.9 on A, crowd and particles | `scripts/vulkan/lunar/Probe.java` with `ATW_LAB_CROWD=80 ATW_LAB_PARTICLES=2000` ([VULKAN.md](../VULKAN.md#particle-and-crowd-stress-test)) | Only in a copy without an account |
| 1.8.9 terrain | `/atwboost bench 30 10 moving` | The world has to be loaded first |
| Java flags, newer versions | Change `jvm` of the version in `versions/catalog.json` of a test package | Settings do not work: `portableArgs` in `modernlaunch.cpp` drops everything but `-D` |
| Heap | `maxMemory` in `config/settings.json`, or `--xmx` | Not with the lab's `runb.py`, see above |
| Pauses of the collector | `-Xlog:gc*:file=...` in the same places. For ZGC look for "Allocation Stall" | Off again for the runs that count |

- **Another collector, another class archive.** `cache/atw-jvm/<version>` was made with the old flags. Start twice before measuring.
- **One thing is missing in `Bench`:** how many frames took longer than 16.7 and 33 ms. One long pause in 15 seconds hardly moves the 1% low. Add these two numbers before number 1.
- Hidden desktops cap the frame rate (64 on 1.8.9, 128 on 26.4.1 with Vulkan). On the Mac the game has to be the active program.
- The 1% lows of 1.8.9 on B lay between 15 and 61 for the same setup. Decide there by average and by the count of long frames, or use longer runs.

## All candidates, ranked

Effort: S is a setting or a flag, M some days, L weeks.

| Idea | Versions, systems | Expected gain, by whom | Trust | Effort | Risk | What exists here |
| --- | --- | --- | --- | --- | --- | --- |
| G1 instead of ZGC where memory or cores are few | 26.x, B and 8 GB computers | With a 2 GB heap, 2 to 4 frames over 25 ms with G1 and 41 to 49 with ZGC, which stalled the render thread ([measurement][remix]). FTB found that ZGC needs about 3 GB where G1 needs 2, and 2 to 3 more busy threads ([FTB][ftb]) | Medium: another mod, 32 chunks, own world | S | Low. G1 has pauses that ZGC does not have | Lunar's flags: ZGC for everyone |
| 4 GB for 26.x from 16 GB on | 26.x, all | Mojang: "smoother and reduce stutters", no number ([snapshot][mc261]). Lunar also says 4 GB at 16 GB ([guide][lunar]) | Medium | S | Less room for other programs | 3072 MB at most, for every version |
| Mojang's G1 settings | 1.21.11 | Unknown for us. The pause goal goes from 200 to 50 ms | Medium that it helps the slowest frames | S | Collects more often | No flags |
| Mesa's second OpenGL thread on Intel | 1.8.9 and 1.21.11, Linux | +30 % for Minecraft on AMD ([Phoronix][phoronix]). One player on AMD: 450 to 650 FPS with OptiFine, nothing with Sodium ([forum][lor]) | Medium for 1.8.9, low with Sodium | S | It crashed with Sodium until Mesa 22.0 ([issue 1029][s1029]). Set it from 22 on only | Nothing. In Mesa 26.3.2 `driinfo_zink.h` turns it on and `driinfo_iris.h` does not |
| Render Regions off on integrated and Apple graphics | 1.8.9, B, C | Lunar's advice, no number | Medium | S | A loses up to 62 % if it is wrongly recognized | On everywhere (`ofRenderRegions:true` in all three packages) |
| Fewer pixels on Retina | 26.x, C | 160 to 400 FPS on an M4 Max at 3200 x 2000 ([PixelBudget][pixel]) | Low: the author's own number. The direction is certain, 3024 x 1964 is 5.9 million pixels and half of each side is a quarter | S on 26.x, M on 1.21.11 | Looks. Alex has to see it | Pure Metal has it and leaves it off: 50 to 100 %, HUD stays sharp ([README][pm]) |
| Slipstream | 1.21.11 on C; 1.8.9 needs our own version for Weave | "Sometimes up to tripling" when showing frames is the limit ([page][slip]) | Low, one author, ten weeks old | S on 1.21.11, M on 1.8.9 | Full screen, resizing, Lunar's page. MIT | Nothing. On 1.21.11 C gets 646 FPS turning and 400 with 40 players |
| Lazy Chunk Loading "Medium" | 1.8.9, all | Lunar: "biggest FPS boost", no number ([guide][lunar]) | Medium | S | Ground appears later, which matters when bridging | `offVanilla` in our profile |
| Lunar's entity and block entity distance one step lower | 1.8.9, B | Lunar: "a big win on crowded servers" | Medium | S | People appear later, a disadvantage in PvP. Only block entities by default | Both `high` |
| GraalVM or Azul's Java | 1.8.9, Windows | Unknown | Open | S | GraalVM Enterprise may not be passed on, by an [earlier reading](../archive/research/potato-performance-2026-12.md) of its licence | One in each package |
| Particle Core | 1.21.11, 26.x | About 5 % of processor time on top of Sodium ([page][pc]) | Low | S | MIT. Needs Fabric Kotlin and Fzzy Config | Works, left out because it was never measured |
| Ixeris: mouse and keys on their own thread | 1.21.11, 26.x, Windows | With a mouse at 500 Hz 134 to 151 FPS, at 2000 Hz 76 to 135 ([page][ixeris]) | Medium. Measured in an empty flat world | S to try | Lunar and our menus call the same functions from other threads. LGPL-3 | Nothing. Our scenes never move the mouse, and a hidden desktop has no real one, so somebody has to play for this test |
| More Culling | 26.4.1 | Unknown | Open | S | GPL-3. Its build is a beta and says 26.4, not 26.4.1 | On 26.3 and 1.21.11. `speedmods.py` takes exact versions only |
| String deduplication off | All | Unknown. It saves about 10 % of the heap on average and costs a thread ([JEP 192][jep192]) | Fact high, use for us open | S | More memory | On in every version |
| Large pages without special rights | 1.8.9 and 1.21.11 on Linux | Unknown. `-XX:+UseTransparentHugePages`, no administrator where the kernel says `madvise` | Low | S | More memory in use | Nothing. On Windows it needs a right no player has, so leave it |
| Pinning to one core | 1.8.9 on A | Never measured alone. Microsoft advises against one fixed core and for 3 to 4 allowed ones ([Microsoft][hybrid]) | Medium | S | None, a switch exists | `RenderCore`, for the 7800X3D only. Compare with `ATW_RENDER_CORE=0` |
| Real full screen on the Mac for Game Mode | All on C | Unknown. Game Mode gives the game priority and starts only in macOS's own full screen ([Apple][gamemode]) | Fact high | S to check | Our window covers the screen without being in full screen | The bundle allows it (`LSSupportsGameMode`) |
| GameMode on Linux | All on B | Unknown. Made mainly for processors kept slow by the power setting ([README][gm]) | Medium | S | None if it is not installed | Nothing. Start through `gamemoderun` where it exists |
| Shaders of 1.8.9 made ready while loading | 1.8.9, Windows | Fewer hitches in the first minutes. Mesa has no shader cache on Windows ("TODO", `disk_cache_os.c`, 26.3.2) | Fact high, size open | M | Low | NVIDIA's own cache is kept in `data/home`. Count first: first and second visit to the same place |
| Java's new cache with method profiles (`-XX:AOTCache`) | 26.x | Faster first minutes. 19 % in a tiny program ([JEP 515][jep515]) | Low for us | M | Classes of other loaders are kept since Java 25 ([JDK-8351319][unreg]); whether their profiles are is not known. Objects with ZGC only from Java 26 ([JEP 516][jep516]) | Our class archive does the first half |
| Batch what a player model draws | 1.8.9, all | Open. The model step was 0.8 ms of 4.2 with 80 players ([measured](../archive/research/PLAYER_RENDERING_360.md)) | High for the share | L | Looks | Done on Zink. Mac and Linux use the plain path |
| Cache names, sidebar and chat as finished text | 1.8.9 on servers | Open. Names were most of the memory traffic in crowds | Medium | M | Old text for a moment | Name parsing is cached (+12.6 %), LevelHead too. Sidebar and chat are not |
| Entities behind walls are not drawn | 1.8.9 | Large only behind walls | Medium | M | Our outlines need exactly these players. Block entities only | Entity Culling on newer versions |
| A new terrain engine for 1.8.9 (Celeritas, LGPL-3) | 1.8.9 | "2 to 5 times vanilla or OptiFine", by users of Argentum, which is built on it ([page][arg]) | Low | L, months | Replaces OptiFine: packs, shaders, Lunar. Argentum itself may not be copied | Nothing |

## The speed mods

| | 1.21.11 | 26.3 | 26.4.1 |
| --- | --- | --- | --- |
| We lack | Particle Core, Ixeris, Slipstream (Mac) | The same | The same, and More Culling |
| No build for it | | | Krypton |
| Only an alpha | | ScalableLux | ScalableLux |

- **We found none of ours that cancel each other out,** going by their pages and our own runs. Entity Culling goes further than Sodium's own check, its author says. ScalableLux and Phosphor exclude each other, and the list knows that.
- **Never measured alone here:** More Culling, ScalableLux, Better Block Entities, BadOptimizations, Krypton. The default set won as a whole. Removing one at a time on B could make it smaller.
- **Leave out.** RenderScale: its page says it breaks on Lunar. Gnetum: Lunar's HUD caching does the same job. Dynamic FPS: Lunar already slows a game in the background.
  C2ME, VMP and most of Lithium speed up the server side, so they help in singleplayer only. AsyncParticles is a beta without a build for 26.4.1. Sodium Extra adds switches, not speed.
- Licences: Sodium is under Polyform Shield, and Entity Culling's author forbids passing its file on. Modrinth delivers them to the player, and it should stay so.
- **1.8.9** cannot load any of today's mods. [PolyPatcher][poly] is still the best list of ideas (CC BY-NC-SA, so rebuild, never copy). Of it we lack: special block entities drawn once instead of twice,
  fewer throwaway objects for block sides, batched model parts, fewer random block effects (1000 to 500 per tick). OptiFine or Lunar may already do some; look at the loaded code first.

## Java

| Flag or topic | Today | Verdict |
| --- | --- | --- |
| Collector on 26.x (Java 25) | ZGC for all | Right with 4 GB and many cores, doubtful below. Numbers 1 and 2 |
| Collector on 1.21.11 (Java 21) | Not chosen, so G1 with 200 ms | Missing. Number 3. ZGC would need `-XX:+ZGenerational` there and more memory |
| Collector on 1.8.9 (Java 17) | G1, 50 ms | Fine. Pauses were 4 to 11 ms every 25 to 40 s. Java 17 has only the old ZGC |
| Heap | 1.5, 2, 2.5 or 3 GB for up to 4, 8, 12 and more GB | Right for 1.8.9. For 26.x try 4 GB from 16 GB on. 32 GB needs no more than that; Lunar says 6 |
| `-Xms` equal to `-Xmx` on 1.8.9 | Yes | Fine from 16 GB on. On 8 GB a smaller start leaves memory to others |
| Compact object headers | On, 26.x | Right: 22 % less heap and 8 % less processor time in one benchmark ([JEP 519][jep519]), default from Java 27. Not in Java 17 and 21 |
| `-Xverify:none -Xmn1G` in `config.cpp` | Windows and Linux use them for 1.8.9 when the field for Java arguments is empty, and the filter lets them through | Harmful: a fixed young part switches G1's pause goal off. Remove |
| `AlwaysPreTouch`, `UseLargePages`, `UseFastStosb`, `EliminateLocks`, the JVMCI flags there | The filter drops them | Dead text. Remove |
| `ZGenerational` in the "low-pause" profile | Never reached | Ignored since Java 24. Remove with the profile |
| Performance and efficiency cores | Nothing | Windows treats the game in front as "High" by itself ([Microsoft][qos]). No change without a measurement on such a processor, and we have none |

## Where the slowest frames come from

| Cause | What we know | Next step |
| --- | --- | --- |
| Garbage collection | See above | Numbers 1 to 3 |
| Building chunks | OptiFine builds one per frame, Sodium defers. Both are the calm choice | Number 8 |
| Sending pictures to the graphics card | The minimap sends in small parts. 1.8.9 sends chunks on the drawing thread | Count long frames in `fly` |
| Moving pictures of packs | 1.8.9: OptiFine's Smart Animations are on. Sodium only moves what is seen | Nothing |
| First use of a shader | Mesa keeps none on Windows | Count first and second visit |
| Saving the world | Only in singleplayer. 1.8.9 saves every 4000 ticks | Nothing |
| Sounds | Pure Metal raises the sound thread on the Mac. No source with numbers elsewhere | Nothing |

## Not settled

- Whether 1.8.9 on the Mac draws all Retina pixels. LWJGL 2 does so only in its own full screen ([source][lwjgl2]), and Lunar's build for the Mac may differ. Read the size from F3.
- Vsync and 120 Hz on the Mac, and Wayland against X11 for the game: no measurement by anyone worth quoting. C and B can answer both in one run each.
- Java's thread priorities were not looked into beyond Microsoft's page.
- An [LWJGL fault with Java 25][ffm] made 26.1 slow at random, most of all on GraalVM. Mojang marks it fixed in 26.2. So keep GraalVM away from 26.x.

[mc261]: https://www.minecraft.net/en-us/article/minecraft-26-1-snapshot-2
[mcgc]: https://help.minecraft.net/hc/en-us/articles/41950300066573-Change-the-Garbage-Collector-for-Minecraft-Java-Edition
[lunar]: https://support.lunarclient.com/solutions/how-to-fix-fps-issues-in-lunar-client
[remix]: https://github.com/NVIDIAGameWorks/rtx-remix-minecraft/issues/148
[ftb]: https://github.com/FTBTeam/FTB-App/issues/1334
[phoronix]: https://www.phoronix.com/news/Minecraft-RadeonSI-Thread
[lor]: https://www.linux.org.ru/forum/games/16218916
[s1029]: https://github.com/CaffeineMC/sodium/issues/1029
[pixel]: https://www.curseforge.com/minecraft/mc-mods/pixelbudget
[pm]: https://github.com/imCinq/pure-metal
[slip]: https://modrinth.com/mod/slipstream
[pc]: https://modrinth.com/mod/particle-core
[ixeris]: https://modrinth.com/mod/ixeris
[arg]: https://modrinth.com/mod/argentum
[poly]: https://github.com/Polyfrost/PolyPatcher
[jep192]: https://openjdk.org/jeps/192
[jep515]: https://openjdk.org/jeps/515
[jep516]: https://openjdk.org/jeps/516
[jep519]: https://openjdk.org/jeps/519
[unreg]: https://bugs.openjdk.org/browse/JDK-8351319
[hybrid]: https://learn.microsoft.com/en-us/gaming/gdk/docs/gdk-dev/pc-dev/overviews/game-performance-hybrid-cpu-environments
[qos]: https://learn.microsoft.com/en-us/windows/win32/procthread/quality-of-service
[gamemode]: https://support.apple.com/en-us/105118
[gm]: https://github.com/FeralInteractive/gamemode
[lwjgl2]: https://github.com/LWJGL/lwjgl/blob/master/src/java/org/lwjgl/opengl/MacOSXDisplay.java
[ffm]: https://github.com/LWJGL/lwjgl3/issues/1111
