# The lobby

A made-up lobby with the load of a large server's, for 1.8.9. It is the scene for the goal of 1,000 frames a second without shaders: change something, play the lobby, compare. It runs on this computer only and never touches
another server.

## Measure

```powershell
python scripts/benchmarks/lobby.py PACKAGE
python scripts/benchmarks/lobby.py PACKAGE --a "set CLASS FIELD true" --b "set CLASS FIELD false"
python scripts/benchmarks/lobby.py PACKAGE --a jar:old/ATWOverlay-0.1.0.jar --b jar:new/ATWOverlay-0.1.0.jar
python scripts/benchmarks/lobby.py PACKAGE --profile
python scripts/benchmarks/lobby.py PACKAGE --allocations
```

- PACKAGE is a throwaway copy without an account. Its own mods are kept in `lobby-own-mods` in it; each start puts them back, so a variant's jars never stay.
- Build the test mod first: `scripts/build_mods.ps1 -Modules atw-render-boost -Tasks driverJar`.
- A variant is a list with `;`: `jar:FILE`, `jvm:-Dx=y`, `env:NAME=VALUE`, or steps of the test mod such as `set CLASS FIELD VALUE`, which changes any static field that is not final.
- **Give a new thing a switch that is read in every frame.** Then both variants run in one start and take turns every half second; the next round has them the other way round. The scene and other programs hit both alike.
  Eight rounds take under four minutes. With files or Java arguments each round is a start of its own, and only large differences can be seen: equal rounds lie up to 20 % apart on a computer in use.
- The answer is a difference with its reach, 19 times of 20: "B is faster", "B is slower", or "not decided", with the smallest difference that would have shown. The first tenth of a second after a change does not count.
  A cache that needs longer to fill looks slower than it is.
- `--a "burn 0" --b "burn 3"` makes B's frames 3 % longer on purpose: the test of the comparison itself. On December 25, 2026 it answered
  -3.0 % +- 1.6 to that, and -0.9 % +- 2.4, "not decided", to two equal variants while other programs compiled.
- `--rounds 4` without variants plays four rounds and gives their typical value: in each second of the scene the middle one of the four.
- Each round says how many cores other programs used, which ones, and what the graphics chip ran at. More than one core is called DISTURBED. Averages of such rounds are too low; comparisons in turns stay sound.
- The last words say it for the whole run: QUIET, and a number can stand alone, or DISTURBED with who and how much of the time, and then only a comparison in turns counts.
- On Windows the game gets a higher priority while it is measured.
- `--chip` says what the graphics chip does in a frame, at three window sizes; `--profile` the same for the game's thread; `--late 8` what frames over 8 ms were. The first two leave out moments in which another program had the chip.
- `--picture` saves one picture of each part. Look at them when something was changed that draws.
- On Windows `ATW_DESKTOP` names a program that keeps the game on a hidden desktop. Windows holds frames back there, so they are drawn but not shown, and at most two wait for the graphics chip. `--visible` shows them.

The round the game joins in and one more are played and not counted, because Java is still compiling. A round is 20 seconds, 18.8 of them measured. A start with one counted round takes about 80 seconds.

## What is in it

`lobby_server.py` works the scene out once and then only plays it back, tick by tick, so that it takes nothing from the game beside it. Names are made up. Skins, levels and marks, which come from the internet elsewhere, are
put in by the test mod (`Lobby.java`).

| | |
| --- | --- |
| Players | 100 with skins, half with slim arms, all second layers on; every second in armor, some of it enchanted. 70 walk, turn and jump. One leaves and one comes twice a second |
| Armor stands | 150, all with names: 60 figures in armor, a third of them turning, and 90 lines of text in the air |
| Ground | 441 pieces: a square, houses with glass, trees, water. Single blocks change four times a second, sixteen at once twice, a whole piece every two seconds |
| On the walls | 40 item frames, 24 of them with maps, 40 signs, 24 banners, 16 heads and chests |
| In the air | 10 springs of particles, 400 a second |
| On the screen | sidebar with 13 lines and a title that moves, player list, chat, the boss's bar, hotbar, levels, marks, our map and outlines |
| Network | about 1,860 packets a second, compressed as on a real server |

| Seconds | Camera |
| --- | --- |
| 0 to 4 | stands and looks around a little |
| 4 to 8 | turns once |
| 8 to 12 | walks through the crowd |
| 12 to 16 | a fight with six players |
| 16 to 20 | stands with the player list open |

## Where a frame goes

Blackbox (7800X3D, RTX 4070), 2296 x 1292, 12 chunks, build v6, December 25, 2026: **183 and 162 FPS in two starts, 1% low 66 and 60, 0.1% low 42 and 46**, 1.2 MB of garbage a frame, two or three collections in 19 s of 5 to 8 ms each.
Milliseconds of the game's thread in a frame of 5.46 ms; the goal for all of it is 1.0. The milliseconds are measured, the three columns after them are read from the code's names and stacks: check before you build on one.

| Part | ms | Every frame | Once a tick, or when it changes | Never |
| --- | --- | --- | --- | --- |
| Names above 250 heads, with levels | 1.40, half of it in OpenGL | place and turn of a finished text, and drawing all of them at once | the text itself: `getDisplayName`, its change into Lunar's own form (0.16), its width (0.06), the level's line | the form for hovering with a mouse (0.10), one draw for each line and its background, asking OpenGL for a color (0.06) |
| Armor and items in hands | 1.14, two thirds in OpenGL | limbs' angles, one draw for each picture used | which pieces somebody wears; an item's finished model | a display list for each limb and piece (0.37), an item's corners written anew (0.13), the light looked up for each layer (0.04) |
| Outlines through walls | 0.41 | mask, color | | asking OpenGL what is switched on (0.03); a second pass for everybody's limbs if the first one's can be used |
| Players' bodies | 0.33 | limbs' angles, a few draws | | |
| Item frames | 0.30 | seeing whether they are in view | their place in one buffer | 40 wooden frames written corner by corner (0.21) |
| Ground: drawing | 0.30 | the draws | | setting up pointers again for each region (0.05) |
| Ticks, without entities | 0.28 | | our map's look at the ground (0.05) | moving pictures of water and fire sent for sizes nobody sees (0.11 for all) |
| Other entities, finding them, shadows | 0.24 | what is in view | | a draw for each round shadow (0.09) |
| Ground: what is in view | 0.22 | | when the camera moves into another place or turns far | the same search with an unmoved camera |
| Armor stands' bodies | 0.14 | the turning ones | figures that stand still, in one buffer | |
| Our map | 0.14 | one draw | heads and ground | a draw for each head |
| The rest: HUD 0.09, signs and banners 0.08, the rest of the frame 0.07, sky and light 0.07, chat 0.05, entities' ticks 0.05, particles 0.05, player list 0.03, own hand 0.03, packets 0.02 | 0.56 | | most of the HUD, all signs | |

- **About three fifths of the frame is spent inside OpenGL calls**, so fewer calls count for more than faster Java.
- **A frame with a tick in it takes 8.7 ms, one without 5.1.** The 1% low is made of those: at 20 ticks a second and more than 160 FPS, every eighth or ninth frame has one.
- **The graphics chip is not the limit**: 1280 x 720 instead of 2296 x 1292, a third of the pixels, gave no more frames (144 FPS in one start). At what rate the chip would become the limit is not known.
- Turning at the edge of the crowd is the lightest part (307 FPS), standing, the fight and the list are the heaviest (125 to 136).
- Garbage comes almost only from the game's thread. The largest single reason, at least an eighth of all of it, is `Entity.getHoverEvent`: the text for hovering over a name, made for names again in every frame.
- The parts add up to more in some rounds than in others, by about a tenth between starts. Shares are steadier than milliseconds.

### Why the table can be believed

Another thread notes the whole stack of the game's thread, in Java and in native code. That slows the game: 146 FPS when it looks every 12 ms, 108 at 4 ms, 95 at 2 ms, against 162 to 183. The order did not change with it: names 24.6, 25.6 and
25.6 %, armor and items 23.8, 21.6 and 20.8 %, outlines 7.3, 6.8 and 7.5 %, item frames 6.3, 4.9 and 5.6 %. Plain clocks at Minecraft's own sections, with nobody looking, put the entities first as well (3.7 ms, the next section 0.9).
Inside a part, trust sizes, not single methods: a stack of Java code is only seen at the next safe place. Java's own recorder is of no use for this, because Lunar's stacks are deeper than it reads (95 looks of 1,700); for garbage it works.
