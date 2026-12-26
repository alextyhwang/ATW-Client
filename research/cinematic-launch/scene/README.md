# Films for the start

The flight of a version is a film made from the game with shaders: two rooms and an ending that comes to rest on the main menu's picture. One room gives way to
the next in a passage that is the same blocks everywhere, so nobody sees it. Films, pictures and the game stay in the lab folder (`SCENES_LAB`), never in the repo.

The camera slides: one tilt, one lens like a real camera's, never a roll, slow turns, and it is never quite still before the end.

## A new version

1. **Places.** `NAME.py` says what the version brought and where the camera goes. `takes.py` has the way, the passage and the commands (`blocks`, `way`, `look`, `check`); `sets.py` has places that more than one
   version uses (passage, hall with columns, old forest, the way into a cave of `scripts/scenes`), and `wild.py` takes in land the game made (saved with the mod's `save` step; every take leaves a `-back.vox` that puts
   the land back). `sulfur.py` (26.2) is the example for built places, `autumn.py` (26.3) for land. **The ending comes to rest on exactly the camera of the menu picture the version had** (place, yaw, pitch and lens from `scripts/scenes/steps`), with the same animals in the same places: Alex likes those pictures. The flight's own lens is narrower (56 to 64 degrees) and opens during the ending.
2. **Look.** `NAME.py blocks`, `check` (nothing nearer than about 1.4 blocks, turns below 30 degrees a second), `look FOLDER 1`. `steps.py FOLDER` makes the picture game's steps out of `FOLDER/plan.json`: `open`, `base-TAKE`,
   `look-TAKE` (one small picture for each second) and `film-TAKE`. Judge the light of the whole way, not single good pictures: no second of plain dark wall.
3. **Film.** `NAME.py way FOLDER 60 4`, then the `film-` steps: 240 pictures for each second, about 18 a second on an RTX 4070. The caller holds the game place, and gives it back between takes when somebody waits.
4. **Encode.** `film.py FOLDER VERSION a.mkv:480:3120 b.mkv:480:3120 e.mkv:480:2640 --starts 4.6,8,...` makes the film, its `json`, the launcher's pictures and the menu's picture. STARTS are the seconds where it can begin,
   so that a fast start still sees a whole short flight: from each to the end about a quarter less than from the one before, and nothing of the last view in the picture yet.
5. **Menu.** The same place of the camera 640 times (20 a second), then `../loop/loop.py ... --group 4` for the [moving menu](../../../docs/MOTION.md#the-menu-in-motion). `clock SECONDS` waits for the shaders' time where it begins, `alive loop
   SECONDS LEAD` brings animals back to where they were. Look at the light of the whole round: one flicker comes back every time.

The film goes to `branding/film` in the package, the menu's picture to `branding/scenes/VERSION.jpg`, with its `-loading` and `-dim` from `scripts/generate_menu_backgrounds.py` and the `.loop`. They belong together.

## The older ones

- `flight.py`: the camera's way for `rooms.py` (26.4, ice) and `reef.py` (1.21.11, under the sea), whose rooms stand one behind the other. `rooms.py blocks` writes the voxel file, `rooms.py way FOLDER 60 4` the places,
  `roomcheck.py OUT.png reef` draws a map and compares what the camera sees in every gap. Their films are made with `film.py` too, a room and the next out of one take.
- `lobby.py` (1.8.9): the flight over a Bed Wars lobby, a world of its own in the lab, between floating islands with the same cave; `check` measures how near the way comes to blocks. Its film was made with `encode.sh` and
  `ending.sh` (`NIGHT=1`, `Q=30`), which also know its second ending at the server's spawn.
- `build.sh LAB`, `lab.py start | run STEPS | stop`: the picture game (see `scripts/scenes/README.md`). Its `film` step sends every picture to ffmpeg.

Traps: `LIGHTSHAFT_BEHAVIOUR=2` in the pack's options, or Complementary turns its light beams up within half a second whenever it finds the view fit for it; reload the shader pack (`pack`) before every `film`: a second one after another comes out black; the shaders' clock must never jump back; after a jump of the camera wait until all land is drawn (`settle`); an encode is only done when ffmpeg has ended.
