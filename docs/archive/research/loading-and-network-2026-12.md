# Loading and network: what is left to win

December 24, 2026. Reading only: no game was started, nothing was built or measured anew, no Minecraft server was contacted. Local numbers come from start logs made
earlier the same day. What was tried since is in [SPEED_LOG.md](../../SPEED_LOG.md), how the existing parts work in [VERSIONS.md](../../VERSIONS.md).

**Trust**: *high* = in our own logs or the game's code, *middle* = a serious measurement of something similar, *low* = an estimate.
Computers A (fast Windows PC) and B (weak Linux laptop) are those of the speed log.

## Where the seconds go

### 1.8.9 on A: about 9.6 s

Four starts, two with loading ahead and two without. Seconds since the first line of the log, which comes about 0.6 s after the click.

| Step | Takes | What is in it |
|---|---|---|
| Lunar's boot and Weave, one thread | 2.9 to 3.1 | 0.31 to 0.33 before Lunar prints the hash of its files, 0.33 to 0.34 reading its 27 MB class cache, 0.9 Weave |
| The game's first objects | 0.6 to 0.7 | 0.41 to 0.47 of it before the `Minecraft` object is set |
| Window and OpenGL (Zink) | 1.0, once 0.5 | one call, no line in between |
| Textures, sounds, models, OptiFine | 1.3 to 1.6 | 0.32 to 0.40 for the block atlas; sounds load beside it |
| **Lunar's own start** | **2.3 to 2.6** | 0.48 between "Removed all accounts" and the next language line; 0.55 for cosmetics; 0.37 to 0.42 before its first part |
| The rest until the menu | 0.3 to 0.9 | full screen makes the window a second time |

- **Lunar looks for 1,302 cosmetics that are not there** (274 models, 1,028 files) and writes a line for each: 1,302 of the 1,767 lines of the log.
- **Loading ahead shows no clear gain on A**: 9.82 and 9.63 s with it, 9.80 and 9.52 s without; two runs each are few. It has to be measured on B.
- **These numbers are from another Java than most players have.** The test copy runs Oracle GraalVM 17.0.10, the small download brings Azul's 17.0.21.
  Every 1.8.9 experiment needs a baseline with Azul's first.

### 26.4.1 on B: about 16 s

`say.log` has whole seconds, no internet, a finished class cache and no Java archive yet.

| Step | Takes | What is in it |
|---|---|---|
| Java, Lunar's boot, mods' plugins | about 4.5 | ModernFix says 4.5 s; 0.58 of it for Mixin and the plugins |
| Minecraft's registries | about 2 | "Vanilla bootstrap" 1.6; the data fixers take 0.55 on another thread |
| Mods' first hooks, window, Vulkan | about 3 | |
| **Lunar's own start**, on the render thread | **3.8** | the resources load beside it on other threads |
| Atlases to the graphics card, sound, menu | 1 to 2 | begins the moment Lunar is done, so Lunar holds it up |

What does not hold up the start there: account, Realms and signaling requests run on threads of their own. The log was made offline, where they fail at once, so it cannot say
what a slow network does. That is number 8 below.

### From the click to the world

| Step | 1.8.9 | 26.4.1 |
|---|---|---|
| Name | SRV and address, on the connecting thread since our fix | the same; asked again although the server list just asked |
| Address typed as numbers | Java may also ask for its name, 1 to 5 s [1] | the same |
| Connection | TCP_NODELAY is on | on |
| Account check at Mojang | on the network thread | on a thread of its own |
| Registries, server's resource pack | pack only | both; the pack's screen stays at least 1.0 s, however fast the pack is |
| "Loading terrain" | closes with the first position | closes when the player's own chunk part is built, no fixed wait on servers |

Read in the games' own code. The 2 s wait of 1.18.2 to 1.19.2 was a bug that Mojang removed in 22w46a [2].

## The line on servers

Hypixel's published rules, read in a search engine's copy, allow what improves the client's speed and forbid whatever changes "the way in which your Minecraft client interacts
with and communicates with our server", even if it is a speed mod otherwise.

| | |
|---|---|
| **Fine** | Doing the same work faster: names, decompressing, building chunks, drawing the tab list. The answers go out sooner only because the work is done sooner |
| **Not fine** | Leaving out a wait the server can see; answering before the work is done; other content, order or grouping of packets; reporting another chunk speed than the real one; holding back or answering keep-alives differently; anything about movement or hits |
| **So we leave** | Closing "Loading terrain" early (the client then tells the server "loaded") and ending the pack screen's 1.0 s on servers (its "loaded" goes out at the end). Both save time and both move a packet |

Mods that cross it, and so stay out: "Force Close World Loading Screen" (MIT, 8.5 million downloads) [3], whose own page warns of a short difference in position.

## Candidates, best first

"Effort": S = hours, M = a day or two, L = more. `T` is `%TEMP%\atw-mv`.

| # | Idea | Versions, systems | Expected gain, source, trust | Effort, risk | How to measure | Here already |
|---|---|---|---|---|---|---|
| 1 | Music and languages arrive after the game can be played | 26.4.1 and the like, all | 389 of about 1,000 MB: music 295, languages 94. **About 31 s less on 100 Mbit**, counted from Mojang's list. High | M. The mark "ready" and removing have to know about late files; the player's language must come first | `atw-launch --install` into an empty copy, line limited to 100 Mbit | 8 connections, HTTP/2; 1.8.9 leaves its music out |
| 2 | Make the window full screen from the start | 1.8.9, Windows first | Part of the last 0.3 to 0.9 s. The code opens a window and changes it at the very end, unless it was told `--fullscreen`. Middle | S. Ours is borderless, `--fullscreen` alone is not; the opening animation looks for the window | `T/startwork/fine.sh`, 3 runs each | `FullScreenHook` already saves one of three windows |
| 3 | Don't look for cosmetics that are not in the package | 1.8.9 | **Up to 0.55 s**, same in four runs. High for the time, middle for how much goes | S to M. A player's own cosmetics must still load; Lunar's names change | `fine.sh`, lines of the log | |
| 4 | Read Lunar's class cache on several threads, while its files are hashed | 1.8.9 | 0.3 to 0.5 of 0.66 s. High for the time, middle for the share | S. `ClassCache.unpack` does it for the newer versions | `fine.sh` | newer versions only |
| 5 | Take Lunar's start apart, one wait after the other; first the 0.48 s after "Removed all accounts" | all | 2.3 to 2.6 s on A, 3.8 s on B are in there. 0.5 to 1 s. Low until it is known what they are | M. Scrambled names, found by what they do, as `Patch` does | `T/startwork/dumps.sh`, then `fine.sh` | emotes are read ahead |
| 6 | ModernFix: models and entity shapes only when needed (`dynamic_resources`, `dynamic_entity_renderers`) | 1.16.5 to 26.4.1 | 0 to 1 s and less memory. Its author names 8 s in a very large pack [4], which we are not. Low | S to try, two lines of config. Off by default because mods break: test Continuity, custom item textures, Better Block Entities | `T/startwork/time.sh`, `scripts/tests/menu_pictures.py` | ModernFix with its defaults |
| 7 | Don't ask for the name of a numeric address | all | 1 to 5 s, only for addresses typed as numbers, says its author [1]. Middle | S. Fast IP Ping (LGPL-3.0, 1.14.4 to 26.4) or a few lines of ours, also for 1.8.9 | `scripts/tests/connect`, `SlowNames.java` | |
| 8 | Start with a network that never answers | all | Nothing on a good line, seconds on a bad one if anything waits. Unknown | S | hosts of Mojang and Lunar to 10.255.255.1, then `time.sh` | connecting screen only |
| 9 | Keep the address the server list found | all | One question to the name server, usually 10 to 100 ms, more when it is slow. Low | S. Forget it after a minute and when connecting fails | `scripts/tests/connect` with slow names | |
| 10 | G1 in place of ZGC on weak computers | 26.4.1 | 4 to 7 % of a Spring start on Java 25 was the collector [5]. With ZGC, Java 25 also leaves cached objects unused. Low | S to try. ZGC is Lunar's choice against stutter, so 1% lows decide | `time.sh` and `scripts/benchmarks/rounds.py` on B | ZGC |
| 11 | Open the connection to Mojang's account server when the click comes | all | Two or three round trips, 50 to 200 ms. Low | M. The same request, only sooner ready | `connect/server.py` way "key", with a local stand-in for Mojang | |
| 12 | Java archive for 1.8.9 | 1.8.9 | About 62 µs per class on Java 25 [5]; for 3,000 classes 0.2 s. Low | M. Java 17 makes no archive with agents running, but may use one; Weave's changed classes are never in it | `fine.sh` with Azul's Java | newer versions |
| 13 | Data fixers wait until the menu is up | 26.x | 0.55 s of one core on B while classes load, so 0 to 0.3 s. Low | S. A world opened at once waits for them | `time.sh` on B | LazyDFU on 1.16.5 |
| 14 | Krypton on 26.4.1 | Linux, Mac | Unpacking 10 MB: about 12 instead of 32 ms [6]. Not noticeable. Middle | S. 0.3.3 of December 10 is marked for 26.4 only. **Its fast parts exist for Linux and Mac, not for Windows** | local server, frame times while joining | on 1.21.11 and 1.16.5 |
| 15 | Less in the log | 1.8.9 | Below 0.1 s beyond number 3. Low | S | `fine.sh` | |
| 16 | Half a second less when a world of one's own opens | 26.x | 0.5 s in one case; the game's code has the number, which case it is was only inferred. Middle | S. Singleplayer only, no server involved | driver, `settle` | |
| 17 | Players leaving a team they are not in | 1.20 and later | Frame drops on some servers; the makers of the TAB plugin saw it and avoid it since 2024 [7]. Low | S. Same result, without the costly error | local server that sends it | |
| 18 | Java's AOT cache in place of our archive | 26.x | See below | L | | our archive |
| 19 | Server packs load behind the game | 1.16.5 to 26.4.1 | Nothing faster, only less waiting. RRLS (OSL-3.0) has open crashes with other mods | M | local server with a pack | |

### Java: archive, AOT cache, Leyden, GraalVM

- **Stay with our archive on Java 25.** The AOT cache keeps classes of a program's own loaders, but does not link them ahead [8], and all of Lunar runs in such a loader. Its heap objects
  do not work with ZGC before Java 26 [9].
- What servers gain does not carry over. Paper went from 13.2 to 7.8 s with Java 25 and to 4.4 to 5.0 s with Java 26, but only after its own class loader was taken out [10].
  Paper's own starter asks for Java 26 because 24 and 25 recorded badly [11].
- **Method profiles** (Java 25 [12]) are the one new thing for us: an example ran 19 % shorter. Whether they work for classes of Lunar's loader I could not settle from Java's source. It
  takes a recording of a real start, not of our `Archive` program.
- **Look again when** support for `URLClassLoader` lands (open since September [13]; so far only for that exact class, and Lunar's is its own) or Lunar moves to Java 28, which brings compiled code in the cache [14].
- **GraalVM** cannot turn Lunar into a native program, since mods and mixins change classes while it starts. As a compiler it warms up on processor time the start needs, another reason to measure 1.8.9 with Azul's.

### While playing

Little is left for a client that changes nothing the server sees.

| | |
|---|---|
| TCP_NODELAY | On in 1.8.9 and 26.4.1, read in their code. Nothing to add |
| epoll, kqueue, io_uring | The game uses epoll on Linux (both) and kqueue on the Mac (26.4.1) when its option for it is on. Netty's gain for io_uring was measured with 500 connections, and another tester saw it slower [15]. We have one |
| Decompression | libdeflate 820 MB/s, zlib 314 MB/s on one core [6]. A join of 10 MB: 20 ms on the network thread, not on the one that draws |
| Chunks | Since 1.20.2 the client reports how many it can take per tick from the time they really needed. Faster building gets more chunks honestly |
| Ping | The number comes from the server. Drawing it otherwise makes nothing faster |
| Tab list, scoreboard | No measurement found that applies. Take a profile in a made-up lobby first |

### Download and Windows

- **The line is the limit, not the number of connections**: 1.0 GB in 16 s on a fast line. So only fewer bytes help, which is number 1.
- HTTP/3: Qt's pages for 6.12 name no support, and nothing suggests a gain on one good connection.
- Unpacking and checking already run while the rest arrives, on up to 16 threads.
- **Defender checks a file when it is opened, before the program gets it** [16]. The way that waits less exists only on a Dev Drive. Never add an exclusion for the player; fewer and larger files are the
  way, and the class caches already are that. To see what is left: Microsoft's Performance Analyzer during one install and one start.

## The ten to try first

In this order, each alone. Before the first: **1.8.9 three times with Azul's Java on A and on B**, with and without loading ahead.

1. **Music and other languages after the rest** (#1). Largest gain for a new player.
2. **Cosmetics that are not there** (#3). 0.55 s, the surest number.
3. **Lunar's class cache on several threads** (#4). The code exists.
4. **Full screen from the start** (#2).
5. **The 0.48 s after "Removed all accounts"** (#5), then the next largest wait in Lunar's start.
6. **Start with a dead network** (#8). A test first; a change only if something waits.
7. **ModernFix's two switches** (#6). Two lines, on B, with pictures of the pack.
8. **Numeric addresses** (#7).
9. **Keep the found address** (#9).
10. **G1 against ZGC on B** (#10), start and 1% lows together.

Keep a change if all its runs beat all runs without it, as `rounds.py` judges, on A and B.

## Sources

1. [Fast IP Ping](https://github.com/Fallen-Breath/fast-ip-ping)
2. [MC-249059](https://bugs.mojang.com/browse/MC-249059)
3. [Force Close World Loading Screen](https://modrinth.com/mod/forcecloseworldloadingscreen)
4. ModernFix: [changelog](https://github.com/embeddedt/ModernFix/blob/stonecutter/CHANGELOG.md) (5.22.0), [dynamic resources](https://github-wiki-see.page/m/embeddedt/ModernFix/wiki/Dynamic-Resources-FAQ). Defaults read in the jar we ship
5. [AppCDS on JDK 25](https://platformnotes.dev/posts/appcds/), one person's paired runs
6. [lzbench](https://github.com/inikep/lzbench/blob/master/README.md), one core of a server processor; Krypton's [releases](https://github.com/astei/krypton/releases) (LGPL-3.0), native files read in the jar of 0.2.10
7. [TAB #1193](https://github.com/NEZNAMY/TAB/issues/1193)
8. [JDK-8351319](https://github.com/openjdk/jdk/pull/23926), and `aotClassLinker.cpp` in the source of JDK 25
9. [JEP 516](https://openjdk.org/jeps/516), `cdsConfig.cpp` in the source of JDK 25
10. [Blink](https://github.com/kylianxdev/blinkmc), its author's own measurement
11. [Tack](https://github.com/PaperMC/tack)
12. [JEP 515](https://openjdk.org/jeps/515)
13. [Leyden #135](https://github.com/openjdk/leyden/pull/135)
14. [JEP 544](https://openjdk.org/jeps/544)
15. [Netty #10622](https://github.com/netty/netty/issues/10622)
16. [Defender's performance mode](https://learn.microsoft.com/en-us/defender-endpoint/microsoft-defender-endpoint-antivirus-performance-mode)
