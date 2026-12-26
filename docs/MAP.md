# The minimap

The map of every Minecraft version: what is shared, how it is drawn, how it lives inside Lunar's minimap mod, and how it finds caves and rooms. Commands, keys and
the hook of 1.8.9 are in [the module's README](../weave-mods/optimal-zone/README.md).

The map itself is one code for all versions: `weave-mods/optimal-zone`, package `com.atw.optimalzone.map`. Nothing in there knows Minecraft, and `modern/build.py`
compiles it into the newer versions as it is. **After a change there build and look at both clients.**

| Shared by all | Each side has its own |
| --- | --- |
| `TerrainCache`: which places are looked at per tick, heights, light, shadows, cutout, what is uploaded | `Ground`, reading loaded blocks: `render/LoadedGround` on 1.8.9, `game/Land` on newer versions |
| `diorama.glsl`: the shader. `MapProjection`: tilt and scale | the lines around it: `map/DioramaShader` (OpenGL's fixed functions, 1.8.9 and 1.16.5), `modern/shaders/diorama.fsh` |
| `Inside`: whether the player is in a cave or a building. `Slice`: which columns belong to it. `MapChange`: how the map changes between the two | what fills a block: `Ground.matter` |
| `MapArt`: frame, markers, sizes, colors. `MapZoom`, `AutoZoom` | what draws it, behind the shared interfaces `MapSheet` (a texture sent in parts) and `MapPen` (plain shapes): `render/` on 1.8.9, `game/Sheet` and `feature/Minimap` on newer versions |

Settings: `map3d` and `mapRooms` in `atw-modern.json`; `diorama` and `rooms` in `atw-overlay.json` on 1.8.9. Without a choice in the file the map is 3D and Caves and
rooms is on.

## The 3D shader on newer versions

`modern/.../game/Diorama` hands the shader to the pipeline a version has, together with the game's own vertex shader for textured shapes:

- 1.16.5: an OpenGL program, as on 1.8.9.
- 1.17 to 1.21.1: a `ShaderInstance`. 1.21.2 to 1.21.4: a `CompiledShaderProgram`.
- 1.21.5: a `RenderPipeline` as a layer of the interface, so it goes wherever the interface goes.
- 1.21.6 and later: a `RenderPipeline` as one more shape of the interface. So OpenGL, Vulkan and mods for Metal need nothing extra.

Traps:

- Our shader is never on the game's own list of shaders. One that fails there takes the resource packs or the start along.
- `Diorama.ready` tries it once. When it fails, the log says so in one line and the map is drawn flat.
- From 1.21.5 on the numbers of a frame (turn, heights, opening) travel in a texture of 16 by 1, because shapes of the interface have no uniforms of their own. Before that they are uniforms.
- The interface can be set larger than on 1.8.9. `Minimap.unit` keeps the map at the size it has there.

## One minimap

Lunar's minimap mod keeps its card, its switch, its place and size in the HUD editor and its server rules. The map in it is ours. The module's README says [which of
Lunar's settings count](../weave-mods/optimal-zone/README.md). On newer versions Lunar's names change with every build, so nothing scrambled is written down:

- `com.atw.start.Patch` changes three classes in the package's `lunar.jar`: the mod (on in a profile that says nothing), its HUD item (asks a function under the
  system property `atw.map` in every frame, with its place and scale) and what collects its chunks (seven methods that end at once while that function is there). A
  Lunar in which one is not found stops the packaging.
- `link/LunarMap` leaves that function, reads Lunar's settings through `LunarParts`, and finds the waypoints by the list Lunar's own minimap draws them from. While
  our map is broken the function is gone and Lunar's own map is back. Without the patched jar (`atw.map.lunar` is not set) our map has a card and a corner of its
  own.
- Under F3 Lunar draws no HUD, unless its "Show HUD in F3" is on. Our map follows that at once (`LunarMap.shows`); elsewhere it bridges some frames without a word from Lunar.
- Always ask Lunar's objects anew: a server that switches the mod or an option does it there, and it has to hold for our map too.
- Lunar's units on the HUD are equally large in every window. Ours grow with it (`Minimap.usualPixels`), so the map does not cover a small window.
- `feature/MapScreen` is the pointer on the big map. New and changed waypoints open Lunar's own page for them.
- The page behind the card is put together in `OptionRows.minimap`: our settings by name, Lunar's by id.
- The big map is on B on newer versions, because M and N open Lunar's waypoints there. Enter frees the pointer on it.

One map costs as much as ours alone did. Both together cost 0.1 to 0.2 ms more a frame.

## Fresh in every frame

With HUD caching on, Lunar draws the HUD into a picture and shows that for 50 ms: 20 times a second. A map in it turns in steps while the world is smooth. So the map stays out of the
picture, and everything else stays in.

| | What Lunar keeps | Where our map is drawn |
| --- | --- | --- |
| 1.8.9 | single HUD items | as Lunar's minimap item, which `LunarMapHook` tells Lunar never to keep |
| 1.16.5 to 1.20.4 | all of `Gui.render` | after the vignette or the spyglass, or right before `Gui.render` when there is neither (`game/MapTurn`) |
| 1.20.5 and later | all of `Gui.render`, from 26.2 on `Hud.extractRenderState` | at the end of the camera overlays: vignette, spyglass, pumpkin (`HudMixin`) |

- Lunar draws the overlays itself in every frame, before it shows its picture. So one place serves with caching, without it, and on 1.21.6 and 1.21.7, where the launcher turns it off.
- Aim Point, Arrow Path and the tags of Level Head are drawn at the same place, right before the map, which covers them.
- **Everything else of the HUD lies over the map**: hotbar, chat, tab list, titles, F3 and Lunar's other mods, the same with caching and without. The game's crosshair stays away while the big map is shown.
- Never hook the map to the end of the HUD's drawing. That is inside the picture on every newer version, however early or late our mixin is applied. `Atw.hud` is there, for what may be 50 ms old.
- Up to 1.21.5 the interface is sorted by depth, and the map is moved far back (`Canvas.below`). Without it the picture of the HUD vanishes behind the map. What is still waiting to be drawn has
  to be sent before Lunar draws into its picture (`Canvas.flush`).
- **Old versions send every draw at once**, and each one costs a weak computer time in every frame. So few draws matter more there than few corners. Up to 1.21.4 the faces lie in one texture with a white
  place for plain colors (`game/Heads`), and all of the map over its ground is one draw. A skin's texture gets another picture while the player's own is loading, so each face is copied again now and then.
  Words go through `Canvas.together`, lines through `Batch.line`. `Corners` writes a whole batch at once, because one corner after the other through the game's calls takes longer than the draw.
- The patched Lunar item (`Patch.drawn`) is not kept either. It only tells the place.

Check it with the [test driver](../modern/README.md#test-it): `mapdraws 1000` has to say 1000 times for the map and for each mark, and in the pictures of `mapfilm NAME 24` the map has to differ from one to the next. Keep
a frame well below 50 ms, or even a kept picture is new each time.

What it costs: `kept on` and `kept off` in turns, each `bench` from the same `look`, on 26.4.1 with `offscreen on`. Without the same view the two halves see different land and the difference means nothing.

## Caves and rooms

With "Caves and rooms: Automatic" the map changes to the cave or building the player is in, and back, by itself. "Off" always shows the surface, with an opening of
10 blocks around a player under a roof.

**Fair play decides what is shown.** Only what is connected to the player is looked at. Any other cave, a room without a way in and solid rock are the same empty
dark. Walls have the color of the block one sees from the inside, and ores have the color of their stone.

- **When** (`Inside`): something solid is overhead (leaves and water do not count), and in at least 11 of 16 directions, at the height of the head, a wall comes
  before three columns under the sky. How far a direction is followed grows with the height of the ceiling, from 8 to 32 blocks. So a tree, a bridge and an overhang
  stay outside, and the Nether is always inside.
- **Waiting keeps it from flickering**: 8 ticks in a closed room, 16 in an open one, 10 to go back out, and 15 more for who turns round within 5 seconds, as in a
  doorway.
- **One change, not two.** The opening of 10 blocks in the map of the surface, for a cover without walls, is a state of its own. It waits while a room may still come,
  is gone after one, comes after 1.5 s under a cover, and stays 1.5 s without. Without these rules a house changed the map twice within a fifth of a second. It grows
  and closes by one sample a tick.
- **The new map is ready first**: `Inside.show` waits until everything the map can show is known and sent, for three seconds at most on a busy computer (after one, places nobody had looked at were holes): each place within 24 blocks, and every second
  one farther away, from which the others are filled. Before this, half of the new map was dark for almost a second. The slice looks at the player's own room first and at what lies under the sky
  after it, because through an open door it runs over the whole landscape. Until the room is shown a tick may take 1.5 ms for it.
  What an earlier visit found does not count (`Slice.renew`), and on the way out the height of the cut stays, or the open sky would lift it over the roof: a house entered again
  showed its roof for a second.
- **The change** (`MapChange`) takes 340 ms, slow at both ends (the menus' own curve is too quick in its middle, on a map it looks like a jump): the new map grows from the player outwards, with a soft edge, over the old one. Who turns round
  halfway sees it go back from where it is. The big map's zoom glides along; players, frame and compass are drawn once, over both, and never jump. With "less motion"
  (`-Datw.calm`) it is a plain fade of 120 ms. Only while it runs the ground is drawn twice. Where the shader does not work there is no change to see.
- **What** (`Slice`): a flood of open space from the player outwards, up to 122 blocks, with one floor for each column. It ends below the ceiling (3 to 12 blocks
  above the feet), so each floor of a house has its own map, and 32 blocks below. Every pass begins at the player again.
- Once the flood was under the sky it goes 6 blocks into another covered place, so the house next door stays closed. Doors count as a way, iron ones do not. Ground
  under the sky that is lower than the cut is a little darker. Trees it has not reached are whole if they end below the cut, as it will find them, and lose
  their leaves if they are higher: a forest below the house grew its trees back for seconds.
- **How**: the slice is a third `TerrainCache`, one sample a block, beside the small and the big map of the surface. It is made on joining a world (about 4 MB; made at
  the first door it was a long frame) and gets the time per tick the surface had. The surface keeps a small share, so it is ready at the door. The big map comes as close as 1 block per pixel.

## Test and measure

- `Inside`, `Slice` and `TerrainCache` on made-up worlds: the tests in `weave-mods/optimal-zone/src/test/java/com/atw/optimalzone/map`.
- `InsideTest.walksChangeTheMapSeldom` walks through a door, along trees, eaves, an overhang and an arcade, and limits how often the map may change.
- In a newer version with the [test driver](../modern/README.md#test-it): `map slow` (the change in eight seconds), `map 3d|flat|rooms|surface|round|square|north|turning|point|add|where|on|off`, `big`, and
  `mapcost` for the time of a tick. On 1.8.9 `/atwoverlay perf`.
- **When it looks at the ground** (`AfterTick`): not in the frame of the tick, which has the most to do, but in the two after it. First all that is in view, the room, the map and the change between them, because
  they belong together; then the big map, while it is only prepared. Never split one of them: between its parts the map would be drawn with places that are not there yet. Where the next tick comes first, it
  does what is left. 1.8.9 does it right before the map is drawn, the newer versions at the beginning of a frame, because Vulkan takes no new pictures in the middle of drawing. Making a look cheaper does not
  shorten a tick: it stops at half a millisecond and looks at more places. Switches: `-Datwoverlay.groundLater=false` in 1.8.9, `-Datw.groundLater=false` in the newer versions.
- A tick takes about 0.6 ms on the surface on a weak laptop, and 0.25 ms in a cave on a fast PC. In the first second of a new place it can take 2 ms. Frame
  differences below 0.05 ms are noise. [Measurements](archive/VERSIONS_MEASUREMENTS_2026-12.md#the-minimap).

## Where ideas came from

Xaero's Minimap (a roof of a certain size, a least time between changes) and JourneyMap (slices, glass and leaves), read in their public descriptions only, and the
source of [MapWriter](https://github.com/daveyliam/mapwriter) (MIT: only what is connected to the player) and [JustMap](https://github.com/Bulldog83/JustMap)
(LGPL-3.0: sky light). No code was copied.
