# Speed log

What was tried to make ATW Client start and run faster, what it brought, and what was dropped. One change at a time: measure, change, measure again,
keep it only when it helps and nothing gets worse. Newest first. How the kept parts work is in [VERSIONS.md](VERSIONS.md) and
[ATW_RENDER_BOOST.md](../ATW_RENDER_BOOST.md).

Times of the newer versions until the entry about "until the menu can be seen" stop at Lunar's own "started", one to two seconds before that.

Computers: **A** is a fast Windows PC with an NVIDIA card. **B** is a weak Linux laptop (i5-1135G7, Iris Xe, 16 GB), the one that counts most.
**C** is a MacBook Pro (M3 Pro). Tests are in singleplayer or against a server on the same computer, never on somebody else's server.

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
