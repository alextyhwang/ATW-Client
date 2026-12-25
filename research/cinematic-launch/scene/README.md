# Films for the start

The flight of a version is a film made from the game with shaders: two rooms, joined by gaps that all look the same, and an ending that comes to rest
on the main menu's picture. Films, pictures and the game stay in the lab folder (`SCENES_LAB`), never in the repo.

- `flight.py`: the camera's way, the same for every film. `rooms.py` (26.4, ice) and `reef.py` (1.21.11, under the sea) build the blocks.
- `rooms.py blocks` writes the voxel file, `roomcheck.py OUT.png reef` draws a map, looks for blocks in the way and compares what the camera sees in every gap.
- `rooms.py way FOLDER 60 4` writes the camera's places, four for each picture of the film.
- `build.sh LAB`, `lab.py start | run STEPS | stop`: the picture game (see `scripts/scenes/README.md`). Its `film` step sends every picture to ffmpeg. The caller
  holds the game place.
- `lobby.py` (1.8.9): the flight over a Bed Wars lobby, a world of its own in the lab. Its parts are far apart, so each is filmed for itself in a fresh copy of
  the world, between floating islands with the same cave; `check` measures how near the way comes to blocks. The lens is a normal camera's (50 degrees).
- `encode.sh NAME VERSION STARTS [LUT]`: the film in 1440 lines (H.265, `pack.py` makes the launcher's `.film` of it), its `json`, the launcher's picture at each of STARTS and the menu's picture. STARTS are the seconds where it can begin, such as `7,28,32,35`: from each to the end about a third less than from the one before, and nothing of the last view in the picture yet. `NIGHT=1` for 1.8.9, `Q=30` keeps its longer film small. Do not change the script while it runs: bash reads it as it goes. The endings come from the same takes with all their 240 pictures: `ending.sh` (x265 with `temporal-layers=3`; the last seconds, in which the camera hardly moves, are tightened), and `pack.py` joins rooms and endings.

They go to `branding/film` in the package, the menu's picture to `branding/scenes/VERSION.jpg` (with its `-loading` and `-dim` from
`scripts/generate_menu_backgrounds.py`).

The [moving menu](../../../docs/MOTION.md#the-menu-in-motion) is filmed here too: 480 times the same place of the camera, `clock SECONDS` for the shaders' time where it begins and `alive loop SECONDS LEAD`
for animals that come back to where they were. `../loop/loop.py` makes the menu's file of it.

Traps: reload the shader pack (`pack`) before every `film`: a second one after another comes out black; the shaders' clock must never jump back; after a jump of the camera wait until all land is drawn (`settle`); an encode is only done when ffmpeg has ended.
