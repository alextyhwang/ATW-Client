# Pictures for each Minecraft update

The backgrounds of the launcher, the loading screen and the main menu are screenshots from the game with a shader pack. These scripts
make them again. Pictures, the game, mods and shader packs stay outside the repo, in a lab folder.

- `mod/`: a small Fabric mod for 26.4.1. It reads steps from a file: camera, picture size, shader options, commands, `stamp` for built
  scenes, `peaks`, `rooms`, `heights`, `find` and `blocks` to look for places, and `shot` for a picture of any size.
- `build.sh LAB`: compiles it. `lab.py start | run STEPS | stop`: the game on a hidden desktop, silent, without network.
- `build.py SCENE...`: the built scenes (ice cave, sulfur cave, geode, trial hall, temple, reef, ...) as voxel files.
- `place.py`: puts mobs on the floor of a built scene. `look.py`: a picture as the menu shows it and as the launcher's band.
- `final.py KEY SHOT`: a 3840 x 2160 shot scaled to the 2560 x 1440 master.
- `lookset.py SHOTS OUT`: the pictures of the Shaders page ([docs/SHADERS.md](../../docs/SHADERS.md)) out of 4K shots.
- `retouch.py`: covers a small flaw in a shot. `sheet.py`: the contact sheet of all finished pictures.
- `steps/`: the steps behind every finished picture. Some have parts from several tries: later parts move the camera or replace mobs.
  `LAB` stands for the lab folder. `scout.txt`: steps that look for biomes and structures in the world.
- `env.sh`: short names for all of it (`source scripts/scenes/env.sh`).

Needed in the lab: Minecraft 26.4.1 with Fabric Loader, Sodium, Iris, Fabric API and the shader pack Complementary Unbound.
The natural places are in a world with the seed 20261223.

The game has one turn for the whole computer: `lab.py start` takes `lab/TURN` and `stop` gives it back.
The game rule `advance_time` is off, mobs do not spawn, and `max_block_modifications` is 9000000 in that world.
