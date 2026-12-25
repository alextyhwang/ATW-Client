# The map's ground

How `map/TerrainCache`, `DioramaLighting` and `diorama.glsl` turn loaded blocks into the map: when places are looked at, what the two textures hold, light and shadow, and how to measure. This code serves
every Minecraft version ([The minimap](../../../docs/MAP.md) says what each version adds, and how caves and rooms work). 1.8.9 reads blocks in `render/LoadedGround` and draws in
`render/MinimapTerrainManager`.

## Two styles

- **Diorama** ("3D", the default) looks at the ground from an angle, by a shader. Buildings stand at their full height, also when a roof leaves the frame; markers never do.
- **Classic** ("Flat") looks straight down. If the shader fails, ground and markers go flat together. `projection=FLAT` in `/atwoverlay perf` shows it.
- `-Datwoverlay.mapStyle=classic` or `=diorama` overrides the choice in the file at the start.
- Ground, heads, fireballs and base rings all go through the same `MapProjection`. A mark with its own math floats beside its place.

## Looking at places

The small map holds a sample per 1.5 blocks, the big one per 2, each in a ring of 256 by 256 that wraps around. Moving only looks at the new edge.

- **Bounded per tick:** 0.5 ms and 768 places. A map in view that is far behind gets 2 ms and 8,192, so the big map looks whole within about a second of its first opening. While the player stands still
  it goes down to 64.
- When filling, every second place in both directions comes first and stands for its neighbors, from the player outwards.
- A chunk that arrives late goes before everything that waits, the nearest first.
- When the small map is whole, the big one gets a small share of the time, in Bed Wars already before.
- A sample takes the **highest column of all blocks it stands for**, not the middle one. Bed Wars bridges are one block wide and would have holes.
- Near the player an empty column is searched from the top as well: Minecraft's height map can be late for a block just placed over the void.
- The places are fixed to the sample grid, not to blocks. With 1.5 blocks a sample the picture would flicker at every second block otherwise.
- References to chunks live for one place only (`Ground.release`).

**Under a roof** with Caves and rooms off, or under a bridge, the map opens 10 blocks around the player and shows the floor there. With it off the Nether is cut open 12 blocks above the feet. From more
than 40 blocks above the ground the map stays on the ground below instead of sliding away.

## The two textures

| Texture | Red, green, blue | Alpha |
| --- | --- | --- |
| Surface, 256 x 256 | the color, but the lowest bit of blue is the lowest bit of the height | the upper eight bits of the height. 0 is void or not loaded |
| Under it, 512 x 256, first of two texels | red: how thick the top is. Green and blue: color of the floor below, RGB565 | the gap down to that floor, 0 for none |
| second texel | color of the side, taken below the cap | how thick the floor is |

- Height is the level above the world's floor plus one, 2 to 511, for worlds from -64 to 320.
- So the shader knows the two highest layers of a column and the air between them: bridges, balconies and floating islands end where they do. A third layer below is not shown.
- The side has its own color because one layer of snow or grass would otherwise paint a whole cliff.
- Thickness and gap end at 255 blocks.
- The shader walks from cell to cell, front to back, so a diagonal bridge one texel wide is not missed. 276 steps cover all 384 layers. `HeightRange` keeps the used heights, so rays skip empty sky.
- Rays are cut to the filled square before they read, because the ring repeats.
- The top is one read. Only a side more than a block down reads the second texture.

## The finished picture

On 1.8.9 the shader does not run in every frame (`render/MapPicture`). It draws into a picture of the map's size, and other frames lay that over.

- **When it draws:** something was sent to the textures or the opening changed: at once. The player only moved, turned or zoomed: after 16 ms, or 8 ms when a turn puts the highest thing more than
  0.75 pixels beside its place. Who stands still draws nothing.
- **In between** the picture moves along (`MapPose`). Seen from an angle without perspective, walking, jumping and zooming only shift and stretch it, exactly, at all heights. A turn is exact at the height of the feet.
  Eight pixels more on each side cover what comes into view.
- **Right before the world**, after the mouse has turned the camera (`AfterShaders.first`): the game's framebuffer is still empty, so on the Mac a pass of its own costs no store and load of the whole
  screen. During the HUD it would.
- Its pixels lie exactly on the screen's, so nothing is smoothed. During the change between surface and room, and when the picture does not reach far enough, the shader draws directly as before.
- `-Datw.map.picture=false` switches it off. The [test mod](../../atw-render-boost/README.md)'s step `same` compares both.

## Light

- It is fixed to the world and baked into the colors, so turning costs nothing. The sun stands in the west: shadows go east, west sides are bright.
- Each sample keeps the height its shadow reaches: the higher one of its western neighbor's surface and shadow, minus 14/16 block per block. One comparison gives shadows of any length. When a column
  changes, pass its shadow on to the east as long as it differs (`castFrom`).
- Shadows stop at void and at places not known, or thin bridges would turn dark.
- Changing the style colors the kept heights anew, a part per tick, in the order of the texture so that moving meanwhile skips nothing.

## Sending

- Only changed rectangles go to the graphics card. On 1.8.9 each piece can wait for a whole frame, and several add up to a hitch. So while a map fills, it sends every fourth tick, and more than
  4,096 changes as one picture.
- A new edge includes up to three neighbors in its rectangle, or every break in a shadow would be a piece of its own.

## Measure

`/atwoverlay perfreset`, walk the same way for each setup, `/atwoverlay perf`. The log gets a `[Minimap Perf]` line every ten seconds. `gpuAvgUs` comes from every 64th frame, needs OpenGL 3.3 and never
waits. Let a change of style finish first.

`-Datw.map.trace=true` logs how each map fills. `MinimapTerrainTest.compareSamplingCost` times both styles on made-up chunks and prints it in the test report. `map/TerrainCacheTest` covers
the rest on a made-up world.

The idea of the angled map is Dara Adedeji's [Diorama](https://github.com/SunkenInTime/diorama) (MIT), above all its light and the turn shared by everything on the map. No code was copied.
