# The lobby

A made-up lobby with the load of a large server's, for 1.8.9 and, [with some limits](#in-2641), 26.4.1. It is the scene for the goal of 1,000 frames a second without shaders: change something, play the lobby, compare. It runs on this computer only and never touches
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
- Seconds in which the whole computer was slow, under half the FPS of the middle second, are left out on both sides, and it says how many. More than a third of them, or more than a third of all seconds twice as long as in the best round, and it says THIS RUN DOES NOT COUNT.
  A MacBook on a 30 W charger does that: the game needs about 53 W, and the Mac falls from 270 to 48 FPS for up to a minute.
- On Linux with an Intel chip it also says how fast the fastest core ran, and how much of the time the chip was braked by its power limit or by heat. Cores and chip of a laptop share that power, so what one of them saves
  can make the other faster.
- The last words say it for the whole run: QUIET, and a number can stand alone, or DISTURBED with who and how much, and then only a comparison in turns counts. One disturbed round is enough, and so is half a core
  for others on average.
- On Windows the game gets a higher priority while it is measured.
- `--chip` says what the graphics chip does in a frame, at three window sizes; `--profile` the same for the game's thread; `--late 8` what frames over 8 ms were, and what the slowest hundredth is made of. Start twice after new jars: the first start still loads classes that a player's package has prepared. The first two leave out moments in which another program had the chip.
- `--picture` saves one picture of each part. Look at them when something was changed that draws.
- On Windows `ATW_DESKTOP` has to name a program that keeps the game on a hidden desktop; without it nothing starts. Windows holds frames back there, so they are drawn but not shown, and at most two wait for the graphics chip. Only `--visible` opens the game on the screen, whose rate then limits it.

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

## In 26.4.1

```powershell
python modern/build.py --test --cache CACHE --out MODS --java JAVA25/bin/java.exe 26.4.1
python scripts/benchmarks/lobby.py PACKAGE --game 26.4.1 --driver MODS/ATW-26.4.1.jar --world WORLD
```

PACKAGE needs 26.4.1 installed (`atw-launch --install 26.4.1`), WORLD is any saved world of that version. `--a`, `--b`, `--rounds`, `--picture` and the last words are the same; a variant is `set CLASS FIELD VALUE`, `outlines on`, `outlines off`,
`jvm:-D...` or `env:`. `--profile` plays one more round with Java's recorder and leaves `lobby.jfr`; `--ticks` works as in 1.8.9, and there
`Minecraft.tick` is the tick, while `runTick` is a whole frame. `--chip`, `--late` and `--allocations` are for 1.8.9 only.

`lobby_scene.py` writes the scene down as text, from the same list of events that 1.8.9's packets are made of. `Lobby.java` in the driver sets the blocks through the game's own server, 128 blocks higher, and plays
the rest. **Do not set these numbers beside those of 1.8.9:** the players exist in this client only, so no network is in it; the world's own server runs in the same program; levels and marks beside names are missing.
On a hidden desktop Windows shows 128 frames a second there. So the test mod draws them without asking for the window's picture (`lobby show off`), as `show off` does in 1.8.9.

v11 on Blackbox at 2560 x 1440, Vulkan, 12 chunks, four quiet rounds: **315 to 358 FPS, 1% low 117 to 153, 0.1% low 99 to 116**, 182 draws and 1.7 MB of garbage a frame. The graphics chip is only a third busy and runs at a
low clock, so the game's thread is the limit. The outlines through walls cost 29 % of the frames.

## Where a frame goes

Blackbox (7800X3D, RTX 4070), 2296 x 1292, 12 chunks, `nightly` of December 25, 2026, 06:00. Three rounds: **534 to 573 FPS, 1% low 197 to 237, 0.1% low 126 to 170**, 330 KB of garbage a frame. Build v6 had
162 to 183 FPS, 1% low 60 to 66 and 1.2 MB in the same lobby.

### The game's thread: 1.81 ms a frame, 1.77 without a tick, 2.87 with one

| Part | ms | in OpenGL |
| --- | --- | --- |
| Bodies, armor, things in hands, outlines | 0.44 | 0.22 |
| Names above 250 heads | 0.41 | 0.28 |
| Our map (`MapBatch` was still off) | 0.21 | 0.21 |
| Ground: what is in view | 0.16 | 0 |
| Signs, banners, chests, heads | 0.09 | 0.06 |
| Ground: drawing | 0.08 | 0.03 |
| Particles | 0.07 | 0.01 |
| Sky, fog, light, camera | 0.05 | 0.03 |
| Ticks, spread over all frames; in a frame with a tick 1.4 | 0.05 | 0.02 |
| Other entities, and finding them | 0.05 | 0.01 |
| HUD 0.04, chat 0.04, shadows 0.03, own hand 0.02, player list 0.01, the rest 0.06 | 0.20 | 0.12 |

### The graphics chip: about 1.27 ms a frame

It is 69 to 72 % busy at 550 FPS. The parts are measured with time stamps, which cost time themselves, most in groups of many small draws. So read the shares.

| Group | Share | At a quarter of the pixels |
| --- | --- | --- |
| Names that are still drawn one by one, 400 display lists | 40 %, at most | the same |
| Items one by one | 11 % | the same |
| Ground, all three layers | 10 % | the same |
| Bodies and armor | 9 % | three quarters |
| Signs, banners, chests, heads | 7 % | the same |
| Copy of the depth for the outlines | 5 % | two thirds |
| Motion blur | 4 % | a third |
| Sky | 4 % | half |
| HUD, map, two copies of the whole picture, outlines, all names in the batch, the rest | 10 % | |

- **Many small draws cost the chip most, not pixels.** A quarter of the pixels saves 11 %. On the Mac it is the other way round.
- **The 1% low is made of ticks.** 60 to 90 % of the slowest hundredth are frames with a tick. Two things in it can wait: the moving pictures of water and fire (`Animations.spread`) and the map's look at the ground
  (`PlayerMinimapRenderer.groundLater`), see the [speed log](SPEED_LOG.md).
- **Frames over 8 ms are rare**: 7 of 52,148 on a quiet computer. In four Java stood still for its collector, in two the thread was pushed aside or waited, in one it worked. With other programs beside it they came nine times as often.

### Why the tables can be believed

Another thread notes the whole stack of the game's thread every 12 ms, in Java and in native code. Looking more often slows the game but did not change the order. Inside a part trust sizes, not single methods: a stack of Java code is only
seen at the next safe place. Java's own recorder is of no use for this, because Lunar's stacks are deeper than it reads; for garbage it works.
