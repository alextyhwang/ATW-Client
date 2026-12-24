# Cinematic launch and quick pack preview: research

December 23, 2026, branch `research/cinematic-launch`. Not part of 1.0.0. Prototypes: `research/cinematic-launch/`. No Minecraft files, pictures or
films are in the repo; they stay in the lab folder.

**Decided by Alex on December 24:** the film for the start, for the version after 1.0.0; slower, without showing the end first and with less repetition; packs as one
still picture, only in the game. Built on this branch; how it works now is in [UI_DESIGN.md](../UI_DESIGN.md) ("The flight", "Mods, Packs and Skin"). The rest of
this page is the research before that; its film (4 seconds, one room) and the moving pack preview are replaced.

**Short answer.** Useful and doable, but as two different things:

1. **The start: a film** made from our own shader scenes, with a part that repeats and an ending on the menu's picture, played by the launcher's window. It is the
   best-looking way and, decoded by the graphics chip, about the cheapest. Begin with the ice cave of 26.4 alone.
2. **The own block renderer: for the resource pack preview.** It changes packs in 10 to 45 ms. For the start it is the reserve: close in look, but on a weak laptop at
   full quality it delayed Minecraft by 14 seconds.

Before more scenes are made, one check is needed: the film inside the real launcher window on the weak laptop (section 4, "Not known").

## 1. The video

19 seconds, watched frame by frame. A short from January 2026 (a concept, not a working loading screen).

| Seconds | What happens |
|---|---|
| 0 to 6 | Dark. A green Creeper face glows up, a small Creeper walks in front of it and explodes in white |
| 6 to 11 | Red. White pieces fly together into MOJANG STUDIOS |
| 11 to 13 | **The part that matters.** The camera pulls backwards out of the logo, through a green cave and a narrow gap into a big lava cave. The logo stays in the gap as a small red window |
| 13 to 15 | The camera comes to rest on the menu's picture. The MINECRAFT letters fall in one by one |
| 15 to 19 | Buttons fade in, a bat flies past, the panorama lives |

What makes it work, in order of effect:
1. One movement without a cut: logo, passage and menu are one place.
2. Two narrow gaps. Near walls rush past the edges, so one feels the speed, and each gap hides the change to the next room.
3. It starts fast and ends softly, exactly on the menu's picture.
4. Strong blur while moving, a slight roll, and lamps in one warm colour against dark.

None of it needs live 3D. It is a finished film. It also has a fixed length, which a loading game has not; that is what our repeating passage adds.

## 2. The scene used for every prototype

`scene/passage.py` builds an ice passage in front of the ice cave of the 26.4 picture. It repeats every 64 blocks, and its bends are wider than the
passage, so nobody sees how far it goes. After 64 blocks the camera sees the same picture again: that is the loop, 4 seconds long. The ending takes 3.6
seconds and stops on the camera of today's menu picture.

`scene/mod` is the picture mod of `scripts/scenes` with three more steps: a camera with roll, `film` (every line of a file is one picture, sent to
ffmpeg) and a steady clock for the shaders. 1,824 pictures at 2560 x 1440 took 84 seconds to make. Four are drawn for each 1/60 second and two of them
mixed, which gives the blur.

**Leaving the loop without a jump.** The end of the loop and the start of the ending are the same place in the repeating passage, so there is no cut.
The camera's place is only a number along a line:
- The bar already tells how far the game is (`at` in `data/tmp/launch-show`). The ending starts when the time left is about its own length, so it plays while
  the game loads and adds nothing.
- A film can only leave at the end of a round. A live flight can also fly a little slower or faster, so it arrives on time.
- If the game is done early, the ending plays faster; after `drawn` it may take 1 second at most. The game shows the same last picture below, as today.
- The last picture of the flight must be the menu's picture. So the menu's picture is taken from the end of the same flight.
- The start can use the same way backwards: the launcher's header already shows the final picture, and the camera shoots back from it into the passage.

## 3. The ways compared

Numbers: this PC (RTX 4070) and the weak laptop (i5-1135G7, Iris Xe, 16 GB, on mains power), all at 1920 x 1080.

| | Film | Pictures laid over blocks | Own renderer, baked light | One picture with depth | The game draws it |
|---|---|---|---|---|---|
| Look | The shader look itself | Nearly the same; small smears at the edges | Close: same light and mood, simpler water and shadows | Same picture, only a small movement; leaves tear | The shader look, but shaders are not loaded yet |
| Endless loop | yes | yes | yes | no, a slow drift | yes |
| Can stop at any time | end of a round | yes | yes | yes | yes |
| Download per version | 4.4 MB (AV1), 9.5 MB (H.264), 7.2 MB (AV1 1440p) | 5.6 MB of pictures + the blocks | 0.17 MB blocks + 3.4 MB light | 0.15 to 0.35 MB more than today | none |
| First picture after | not measured | 0.55 s on the laptop | 0.43 s on the laptop, 0.57 s here | 0.06 to 0.09 s after the window | 28 of 40 s |
| Graphics card, each picture | none to little | 6.5 ms laptop, 0.36 ms here | 6.1 ms laptop, 0.37 ms here | 0.5 ms here | |
| Processor at 60 a second | a third of a laptop core, or almost none with the chip's decoder | 2 % of a core | 2 % of a core | not measured | |
| Memory | about 90 MB with one thread | 465 MB (pictures unpacked; can be streamed) | 105 MB laptop | about 100 MB | |
| New parts to ship | dav1d, about 1 MB, or the system's decoder | none (OpenGL through Qt) | none | none | |
| Works on | everywhere with dav1d | OpenGL 3.3, Mac 4.1 | OpenGL 3.3, Mac 4.1 | OpenGL 3.3 | each version apart |
| Work for a new version | one scene, one passage, one film | the same + pictures | the same scene, no game needed | one depth picture | large |
| Resolution | fixed | fixed | any | fixed | any |

Not built: **gaussian splats and light fields**. A splat scene of this kind is tens of megabytes, needs sorting on every picture and blurs exactly the sharp
block edges Minecraft lives from. Laying shader pictures over the real blocks gives the same effect with the geometry we know anyway, so this is our version of (d).

**The game itself.** On the laptop the window of 26.4.1 opens 28 seconds into a start of 40, then textures load for 10 more. Before that nothing can be
drawn, and during the loading the drawing thread is the one that uploads textures, so it stutters. Mods that animate there report the same (section 7). The
launcher's window stays the right place.

## 4. What it costs while Java starts

Time from starting Java to the main menu of 26.4.1, with the 12 speed mods the launcher installs, warm.

| Weak laptop (i5-1135G7, Iris Xe) | Starts | Seconds | More than alone |
|---|---|---|---|
| Alone | 8 | 40.5 (38.2 to 42.1) | |
| Film decoded by the graphics chip | 3 | 41.2 | 0.7, inside the scatter |
| Own renderer, 960 x 540, 24 a second, no fog, glow or blur | 3 | 41.3 | 0.8, inside the scatter |
| Own renderer only for 5 s at the start and 5 s later, 1280 x 720 | 3 | 42.1 | 1.6 |
| Own renderer, 1280 x 720, 30 a second, plainer | 3 | 44.3 | 3.8 |
| Film decoded by the processor (two threads) | 3 | 47.3 | 6.7 |
| Own renderer, 1920 x 1080, 60 a second, everything on | 3 | 54.9 | 14.4 |

| This PC (Ryzen with 16 threads, RTX 4070) | Starts | Seconds |
|---|---|---|
| Alone | 3 | 22.1, 25.8, 22.7 |
| Own renderer, 1920 x 1080, 60 a second, in a window | 3 | 21.3, 23.2, 21.3 |
| Film decoded by the processor | 3 | 24.7, 23.8, 22.4 |

So a strong PC does not notice a flight. On the laptop the processor and the graphics chip share one power budget: the own renderer uses only 2 % of a core, but its work on
the graphics chip slows Java. "Efficient" therefore means little work on the chip, not only on the processor.

**Not known.** On the laptop the flights and films were calculated but not shown on the screen. Two rounds with a film shown by mpv started 6 to 8 seconds slower, but in the one
undisturbed round with a control, a window with a picture that stands still cost as much (50.9 against 51.5 seconds; alone 38.8). That points at the test display, not at the film, and one round
proves nothing. Today's animation has a window too, so the fair test is the real launcher with today's animation against the same launcher with the film.

Thrown out: a first series on this PC (a mod that cannot run with Lunar ended every start), and the laptop rounds while other programs ran there.

Falls back, in this order:
1. Reduced motion in the system, or no graphics driver, or the first picture not there after 1 second: today's animation, unchanged.
2. No video unit for the film (H.264 has one on nearly every computer; Windows N has no system decoder): today's animation, not decoding on a weak processor.
3. A last start that was slower with the film: today's animation again.

`seconds-VERSION` already keeps how long each start took. Two more numbers there (with and without flight) let the launcher find out by itself.

## 5. The renderer

`renderer/`, about 1,500 lines of C++17, builds with the launcher's own compiler and Qt 6.2.1 in 5 seconds; the program is 0.45 MB. It needs `Qt6OpenGL`
(0.6 MB), which can be avoided.

- `assets.h` reads blockstates, model parents, multipart, turned elements, uvlock and animated pictures out of `client.jar` and out of packs laid over it,
  for 1.8.9 and 26.4.1. Only the wanted entries of a zip are unpacked. Written from the public description of the formats, no foreign code.
- `world.h` bakes the light: for every open block beside something, what arrives from six directions (sky, lamps, three bounces). 5 to 9 seconds with 14 threads,
  once, on our side. The light does not know textures, so any pack fits. The sun is a shadow picture drawn once at the start.
- `draw.h` draws: blocks, a mirrored half-size picture for the lake, water, light in the air from a small 3D texture, glow, and blur along the movement.
- 212,514 faces in 23.8 MB. Greedy meshing was not needed: faces with different baked light cannot be merged anyway, and the card is not limited by their number.

Traps found: Minecraft's camera roll runs the other way than OpenGL's; tints must be made linear before they are multiplied; the shaders' clock must
never jump back, or Complementary turns black for good.

## 6. Resource packs in the same renderer

Shown: a scene of 25 x 14 x 19 blocks (house, tree, ores, wool, end stone, TNT, water, lava, plants), hotbar, hearts, food and nine items, from 1.8.9 or 26.4.1.
Tried with ATW's Pack, Faithful 32x, Bare Bones, FurfSky Reborn and a 128x pack.

| Changing the pack, this PC | |
|---|---|
| 16x and 32x packs, from click to picture | 10 to 27 ms |
| 128x pack | 45 ms, with a second copy of the program running |
| of which reading models and pictures | 5 to 10 ms |
| First picture of the program | about 0.6 s, most of it the graphics driver |
| Memory | 125 to 175 MB |

So moving over the list can show each pack at once. The game reloads everything for a new pack; that time was not measured here.

| | Preview |
|---|---|
| Right | block pictures, models, blockstates, animated pictures, grass and leaf colours of the pack, hotbar and hearts, items as flat pictures |
| Handled in the code, not tested with a pack that has it | animated pictures that move, other models from a pack |
| Missing, worth adding | overlays of a pack for certain versions (1.20.2), glowing layers (`_e`), connected textures of the plain kinds, a sword in the hand |
| Missing, hard | all rules of connected textures, chests, beds, signs and banners (their shape is in the game's code), full item definitions since 1.21.4 |
| Different by nature | light is ours, not the game's; biomes are always plains; sky, fonts, menus and shaders of a pack are not shown |
| Packs for another version | must be shown with the files of their own version. 1.8.9 packs need the 1.8.9 `client.jar`; renamed files (1.13) need a list of names |

The colours were not compared with a screenshot of the game yet. That is the first thing to do before building it in.

In the game's Packs tab the launcher can draw the picture and hand it over as a file, as `atw-launch --packs` already hands over the list. A turning scene there
would need drawing in Java; a still picture is enough to start with.

## 7. Prior art

Full notes with links: [cinematic-launch-prior-art.md](cinematic-launch-prior-art.md).

- Code that fits our GPL v3: BlueMap, prismarine-viewer, deepslate and minecraft-web-client (all MIT), Chunky (GPL v3), Mineways (BSD). Not their pictures: several carry
  Mojang's textures in their builds. Nothing was copied for the prototypes.
- Sodium is under PolyForm Shield since April 2024, which forbids competing products. Ideas only.
- Loading screen mods report slower starts with big animations, gigabytes of memory for picture sequences, stutter while textures load, and crashes when the early
  window is handed over. FancyMenu cannot play video on loading screens. All reasons to keep this in the launcher's own window.

## 8. Rights

- Minecraft's textures, models and sounds must not be shipped. Mojang's rules: "Do not redistribute our games or any alterations of our games or game files". The
  renderer therefore reads the player's own files. A baked light file and a list of blocks hold nothing of Minecraft's art.
- Pictures and films of the game may be shared: "You are allowed to create, use, and share videos, streams, and screenshots of you playing or using Minecraft."
  Whether that covers putting them into a program is not said. We do it already with the version pictures; a film is the same case, not a new one.
- Complementary Unbound (licence 1.8, read from the pack itself) allows "gameplay footage recorded while using The Pack to create other video content". Shipping
  such a film inside a program is not named. **Ask EminGT before a release**, for today's pictures as well.
- H.264 is covered by patents: use the system's decoder, never ship one. AV1 with dav1d (BSD) is free of that.
- No AI-generated pictures were used.

This is a reading of the rules, not legal advice.

## 9. What else the renderer would give

| | Worth it |
|---|---|
| Pack preview, launcher and game | **Yes.** Fast, and useful in the launcher and in the game |
| Live background in the launcher and the main menu | Maybe, as one picture with depth that follows the mouse. In the menu the game has the card for itself |
| Version picker with a small moving scene | Later; it comes for free with the scenes |
| Skin and cape preview | No. `playerview` does it already |
| Map | No. The 3D map has its own cheap renderer inside the game |
| Shader preview | No. Shaders need the game. The screenshots stay |

## 10. Files

| | |
|---|---|
| `scene/passage.py` | the passage, the camera's way (`blocks`, `way FOLDER RATE SUB`) |
| `scene/check.py` | a map of it, and whether the way is free |
| `scene/lab.py`, `build.sh`, `open.txt`, `mod/` | the picture game; the caller holds the game place |
| `scene/keys.py`, `relief.py`, `depthpack/` | pictures and distances out of the film and the game |
| `renderer/build.sh`, `run.sh`, `packs.sh` | the C++ prototype: `--film`, `--bench`, `--shots`, `--keys`, `--relief`, `--packs`, `--bake` |
| `demo/compose.py` | the clips |

The clips are a mock-up: flight, title, bar and menu are laid over each other. Nothing runs in the launcher yet.

**Not tested:** the flight inside the real launcher window with its hand-over; Windows with an Intel or AMD graphics chip; the Mac; old computers without OpenGL 3.3;
1.8.9 starts beside a flight; battery power; H.264 decoded by the chip beside a start (AV1 was); the preview on the weak laptop; a pack preview against the real game.
