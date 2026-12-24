# Speed log

What was tried to make ATW Client start and run faster, what it brought, and what was dropped. Read it before you try something. How the kept parts work is in
[FAST_START.md](FAST_START.md) and [PERFORMANCE.md](PERFORMANCE.md), which also say how to measure.

**Add yours**: one change at a time, measured in turns with the old way, one row at the top of its table, with the date. Keep a change only when it helps and nothing
gets worse. A row that says "no" is worth as much as one that says "yes".

Computers: **A** is a fast Windows PC with an NVIDIA card. **B** is a weak Linux laptop (i5-1135G7, Iris Xe, 16 GB), the one that counts most. **C** is a MacBook Pro
(M3 Pro). Tests are in singleplayer or against a server on the same computer, never on somebody else's server. Rows without a date are from December 24, 2026; single
runs are in [the archive](archive/SPEED_LOG_2026-12-24.md). Seconds are medians from the click, until the menu can be seen unless a row says "started", Lunar's own
word one to two seconds earlier.

| Date | Change | Before | After | Kept |
|---|---|---|---|---|
| Dec 24 | 1.8.9, `atw-feel`: sure hits turn red at once. From the click to the red, middle of about 35 hits, made-up player on a server on this computer with added ping. One of 171 hits called sure in the last runs was wrong | A 60 ms ping 139 ms, 100 ms ping 203 to 230 ms | A 29 ms and 57 ms; 45 ms with 75 ms ping | yes |
| Dec 24 | 1.8.9, `atw-feel`: with an FPS limit the mouse is read again after its sleep. From the click to the swing, 56 to 90 clicks each | A 60 FPS 40.9 ms, 30 FPS 60.7 ms (no limit 27 ms) | A 27.2 ms and 31.3 ms | yes |
| Dec 24 | 1.8.9, `atw-feel`: a click counts for the player it was made on. 30 clicks on a player 2.5 blocks away while the crosshair runs over them at 250 degrees a second | A 17 of 30 sent as a hit | A 30 of 30 | yes |
| Dec 24 | 1.8.9: our ticks moved in steps of 12 ms, to arrive just before the server's. 15 hits each | A 85 ms from hit to answer | A 77, 98, 101 ms | no: nothing beyond the noise |
| Dec 24 | The loading picture opens at its place, answers all the time and stays until the menu (`LaunchShow`, `StartWords`, `Steps`; 1.8.9: `Answers`). For smoothness; this only checks that nothing got slower. One or two starts each, 26.4.1 from its cache | MacBook (M3 Pro) 26.4.1 11.1 and 8.5 s, 1.8.9 12.4 and 9.5 s | MacBook 26.4.1 8.5 s, 1.8.9 14.9 s with a new mod jar, then 11.8 s | yes |
| Dec 24 | 1.8.9, first start of a full copy on the Mac and Linux: the recorded class cache of the same system instead of the one from Windows, which is never looked at there. One start each | MacBook (M3 Pro) 27.5 s, B 50.9 s | MacBook 11.8 s, B 26.6 s | yes, for full copies; the small download makes its cache on the player's computer |
| Dec 24 | Newer versions, until the menu can be seen: the first picture of the loading screen is begun when the window opens, so the game no longer waits for it; Lunar's title screen, which opens under ours, does without the small world and player it makes for its own pictures until somebody opens it (`Patch.later`, `Patch.ageless`). Five starts each, in turns | A 1.21.11 median 12.9 s, 26.4.1 7.3 s | A 11.0 s and 6.7 s | yes |
| Dec 24 | Newer versions: Lunar's check of its own lists of items and enchantments is left out (`Patch.unchecked`). It sets up all of world generation for it, and ends the start if something is missing, so where the game starts it finds nothing. Measured in samples of one start, not in turns | the game's own thread on A: 1.21.11 0.21 s, 26.4.1 0.38 s | 0.01 s and 0.05 s | yes |
| Dec 24 | 26.4.1: Lunar's built-in browser is flushed once in every frame, which looked like 1.7 ms of each frame on a hidden test desktop. Left out for a test, three rounds in turns | B flying 102, 97, 105 FPS, 40 players 226, 223, 207 | 84, 92, 105 FPS and 216, 200, 223 | no: no gain. The wait only shows where the screen itself sets the pace |
| Dec 24 | Servers whose address is typed as numbers: no question for the name behind it (1 to 5 s) | | | not tried: Minecraft compares that name with Mojang's list of blocked servers |
| Dec 24 | 26.4.1: our loading screen is painted by a thread of its own instead of the game's (`FirstFrames`) | menu on A 7.5, 8.8, 8.9, 7.8 s (median 8.3) | A 7.5, 8.6, 7.2, 7.6, 7.3 s (median 7.5) | yes |
| Dec 24 | 1.8.9 on Linux with Intel graphics: Mesa's second OpenGL thread; without OptiFine's Render Regions; both. Three rounds in turns | B turning 132, 141, 143 FPS, with 40 players 164, 152, 160 | second thread 138, 142, 145 and 161, 159, 159; no regions 135, 135, 126 and 159, 155, 157 | no: the same within the noise |
| Dec 24 | 26.4.1, until the menu can be seen: Minecraft's test crash report on another thread, no clearing of all memory for a 10 MB reserve, and the window's surface is not made twice (`Early`, `-Datw.early=false` switches it off). Four starts each, in turns | A 10.0, 10.9, 9.4, 10.2 s (median 10.1) | A 8.4, 8.2, 8.6, 9.5 s (median 8.5) | yes |
| Dec 24 | 26.4.1: 150 classes of the menu that the list of a start did not have. The first class the cache lacks makes Lunar set up its whole renaming | from Lunar's "started" to the visible menu: A 1.6, 1.4, 1.6, 2.0 s | A 0.6, 0.6, 0.8, 0.7 s | yes |
| Dec 24 | Versions without a collector of their own (up to 1.21.11): Minecraft's G1 settings. Three rounds in turns | 1.21.11 flying on B: 118, 116, 114 FPS, 1% low 29, 99 of 100 frames under 24.5 ms; 40 players 223 FPS | 132, 128, 120 FPS, 1% low 31, under 22.5 ms; 221 FPS | yes |
| Dec 24 | 26.4.1 on 2 GB, as on a computer with 8: G1 instead of ZGC | flying on B: 97 FPS, 1% low 26, 14 frames over 33 ms | 96 FPS, 1% low 20, 24 frames | no |
| Dec 24 | 1.8.9: another thread draws letters and our title early, so that both are quicker | A 8.4 s | A 11.0 s: Java's own window system starts before the game's. The title alone: 8.5 s | no |
| Dec 24 | 1.8.9: LWJGL waits 60 ms instead of 500 for Windows to ask for the window's icon, twice per start (`IconHook`); emotes and every class of our mods are stored by the preparation. On a hidden test desktop nobody ever asks, so on a real one the icon may gain less | A 11.1, 12.0, 10.2, 9.9 s (median 10.6) | A 9.1, 9.3, 8.8, 9.0 s (median 9.1) | yes |
| Dec 24 | 1.8.9: its class cache is unpacked on several threads, its files are summed up by their lists, (the search for 1,302 cosmetics that are not in the package was not off yet in this test). Four starts each, in turns | A 11.7, 10.2, 10.6, 11.3 s (median 10.9) | A 9.8, 10.5, 10.3, 9.8 s (median 10.0) | yes |
| Dec 24 | 26.x: 4 GB of memory instead of 3 where the computer has 16, Java's ZGC as before. Three rounds in turns, flying through new land and 40 players (`scripts/benchmarks`, `Bench`) | flying on B: 92 FPS, 1% low 22, 17 frames over 33 ms | 103 FPS, 1% low 26, 9 frames; with players the same | yes |
| Dec 24 | 26.x: G1 with Mojang's settings instead of ZGC, 3 GB | as above | 98 FPS, 1% low 21, 25 frames over 33 ms; pauses up to 46 ms with players instead of 22 | no |
| Dec 24 | 1.8.9 on Azul's Java 17 (small download) against GraalVM (full package), start only | GraalVM: A 13.4, 10.9, 12.0 s | Azul: A 12.1, 13.4, 12.6 s | no change: the same within the noise. Azul uses half the processor time |
| Dec 24 | 1.8.9: helper threads load the classes of the last start ahead | later starts A 9.8, 9.5 s | A 9.8, 9.6 s | no: no gain, and started before Weave was ready it left our changes out |
| Dec 24 | 1.8.9: its caches are made after the download too; the preparation waits until Lunar has written its own | first start A 22.9 s (nothing prepared, right jar order) | A 13.9 s | yes |
| Dec 24 | 26.4.1: the class cache is made right after the download, before the first start | first start A 30 to 50 s, B 50 s | A 12.3 s, B 16 s | yes |
| Dec 24 | The same with all cores loading classes | B 44 s for the preparation | B 49 s with one thread | one thread: with several, one of four runs locked itself up |
| Dec 24 | 1.8.9's jars in the order its shipped cache was made with (wrong in 1.0.0) | first start A 26 s | A 12.7 s | yes |
## Open

| Change | What is known |
|---|---|
| 1.8.9: skip neighbors already visited in the search for the ground in view (`ATW_FAST_TERRAIN=1`, off). That search is 24 to 40 % of the game's thread | one pair on B, flying 160 to 119 FPS, 40 players 89 to 52, but other programs ran. Not valid |
| Java on Linux: compiler threads at a lower priority (`-XX:ThreadPriorityPolicy=1 -XX:CompilerThreadPriority=6`), transparent huge pages (`-XX:+UseTransparentHugePages`). Both work without root in Java 17, 21 and 25 | not measured. In 26.4.1 the three compiler threads take three times as much as the one that draws, while new land comes |
| Versions other than 26.4.1: lists for preparations with the classes that come after the menu (below) | not measured. All lists have to be made again for each release |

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
