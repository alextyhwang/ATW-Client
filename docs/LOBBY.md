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
- A variant is a list with `;`: `jar:FILE`, `jvm:-Dx=y`, `env:NAME=VALUE`, or steps of the test mod. When only steps differ, A B B A is played within one start, which is quicker and quieter. A switch that a mod reads in
  every frame is therefore worth having: `set CLASS FIELD VALUE` changes any static field that is not final.
- `--picture` saves one picture of each part. Look at them when something was changed that draws.
- On Windows `ATW_DESKTOP` names a program that keeps the game on a hidden desktop. Windows holds frames back there, so they are drawn but not shown, and at most two wait for the graphics chip. `--visible` shows them.

The first round after a start is played and not counted, because Java is still compiling. A round is 20 seconds, 18.8 of them measured.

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
