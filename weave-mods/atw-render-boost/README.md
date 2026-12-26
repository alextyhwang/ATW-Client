# ATW Render Boost

The mod that makes 1.8.9 draw faster and measures frames. This guide says what each hook does, when it steps aside, its switch, the traps and the tests.
What the tricks bring is in [Performance](../../docs/PERFORMANCE.md); building and installing in [MODS.md](../../MODS.md).

Every hook compares the code it wants to change with the code it knows. If anything differs, it leaves the method alone, says so in `latest.log`, and the game draws as before. Keep it so: a
new Lunar or OptiFine must cost speed at worst, never a picture.

## Hooks that are on

| Hook | What it does | Steps aside when | Switch |
| --- | --- | --- | --- |
| `NameParseHook` | Keeps the parsed form of a player's hover text, see [below](#the-name-parse-cache) | one of ten classes differs from the known build | `-Datwboost.names=false`, `/atwboost names off` |
| `ActiveChunkHook` | `World.setActivePlayerChunksAndCheckLight` skips chunks an earlier player already added. Same chunks, same order, same light checks | the two nested loops look different; past 64 players' places it runs the old loops | `-Datw.renderboost.uniqueChunks=false` |
| `ChunkBufferHook` | Chunk building starts with small buffers. Minecraft enlarges one when a chunk needs it | a size is not Minecraft's own; `BufferGrowHook` could not do its part | `-Datw.renderboost.leanChunkBuffers=false` |
| `BufferGrowHook` | The buffer grows for water and lava too. Minecraft enlarges it only for blocks, and the game ended in a piece with very much water, sooner with a shader pack, whose corners are twice as long | `WorldRenderer` is another one | none: it only prevents a crash |
| `TextureReadHook` | Reads the pixels of standard pictures directly for uploads, with every graphics driver | custom image classes, premultiplied alpha, parts of a picture: `getRGB` as before | `ATW_FAST_TEXTURE_READ=0` |
| `GroundHook`, regions | One draw for each of OptiFine's Render Regions and layer, see [below](#the-ground) | Render Regions off, a field or a place in the code it needs is missing | `-Datw.ground.regions=false` |
| `GroundHook`, sides | Leaves out the sides of blocks that look away from the camera | the same, and water. Off on a Mac, where it was slower | `-Datw.ground.sides=false`, on a Mac `=true` |
| `GroundHook`, no holes | Draws the top and the sides of grass, and whatever else in the layers with holes has none, without the test for holes, see [below](#sides-without-holes) | as for the sides above; a picture that moves, is smaller than 16 pixels or was never seen whole counts as having holes | `-Datw.ground.plain=false` |
| `PackedGroundHook` | With our Metal library only: the ground from 20 bytes a corner in place of 28 and with functions of its own, see [below](#packed-ground) | no library that takes draws in one call; another `VboRegion`; red and blue glasses. While the library refuses, OpenGL draws | `-Datw.ground.packed=false` |
| `GroundSearchHook` | Finds the ground in view without searching again whenever the camera turns, see [below](#the-ground-in-view) | a field or a place in the code it needs is missing; the camera above or below the world, a spectator, F3's switch for seeing through everything, the shadow of a shader pack | `-Datw.ground.search=false` |
| `RegionGapsHook` | Pieces of ground go into gaps in OptiFine's Render Regions and are never moved, see [below](#pieces-that-never-move) | OptiFine's class looks different; on a Mac | `-Datw.ground.gaps=false` |
| `RegionChoiceHook` | No Render Regions while a shader pack is on, where pieces would still be moved | OptiFine's option or the making of the pieces looks different; on a Mac | `-Datw.pack.regions=false`: never with a pack |
| `SkyHook`, sky | Draws the sky after the solid ground, see [below](#the-sky-after-the-ground) | a shader pack, clouds, the Nether and the End, red and blue glasses, another order of drawing. Off on a Mac, where nobody measured it | `-Datw.sky.later=false`, on a Mac `=true` |
| `SkyHook`, outlines | The picture into which glowing entities are drawn is not laid over the screen while it is empty (`OutlinePicture`) | Lunar does not note any more whether it is empty | `-Datw.outline.empty=false` |
| `LoadHook` | All of the map appears after a change of world, and sooner, see [below](#how-the-ground-appears) | a field or a place in the code it needs is missing: that part only, and the log says how many were found | `-Datw.ground.load=` with the parts that stay on: `place,again,search,air,pace,own,spare` |
| `LeavingHook` | Leaving a world of one's own cannot stand still any more (`Leaving`). Minecraft waits without end for a last task of its own server, which may have ended already. And an empty `usercache.json`, left by a computer that stopped while it was written, no longer keeps the game from starting | the place in the code looks different: that one stays as it is, and the log says UNAVAILABLE | none |
| `StillHook`, wood | The wood of item frames is kept on the graphics card, one mesh for each model (`FrameWood`). Minecraft sends each of its sides as a draw of its own | a shader pack, a wood whose picture moves, a texture for each sprite (antialiasing, anisotropic filter) | `-Datw.ground.frames=false`, already so on a Mac |
| `StillHook`, maps | The maps in item frames in one draw, from one texture for up to 64 of them (`FrameMaps`), and no throwaway entity for each. Behind the see-through part of a map the neighbor's wood now always shows; before, it depended on which frame came first | a shader pack, a map with marks on it, more maps in view than places | `-Datw.ground.maps=false` |
| `StillHook`, shadows | The round shadows below entities in one draw after the last entity (`Shadows`). The lowest 1/64 block of a foot in somebody else's shadow is now always dark; that too depended on the order | a shader pack; entities in menus | `-Datw.ground.shadows=false` |
| `MotionBlurHook` | Lunar's motion blur in one pass instead of three (`MotionBlur`). The game mixes this picture with the last into a spare one, copies that for the next frame, and copies it back. Here its own shader writes both pictures at once and the textures change places | a shader pack, another chain of effects, a shader that takes no second output | `-Datw.frame.blur=false`, `MotionBlur.on` |
| `AnimationHook` | Water, fire and other moving block pictures of a tick go to the graphics card over the frames of the next 25 ms, in the same order, in place of all in one frame. What still waits is dropped only when the block texture is made anew | red-and-blue 3D, pictures for shaders, another OptiFine: as before | `-Datw.renderboost.spreadAnimations=false` |
| `ListHook` | Heads, hearts and pings of the player list go out together, one draw for each picture they come from (`ListIcons`). With the list open Lunar draws all of it in one frame every 50 ms. Before something is drawn over a waiting one, they go out first | a call in the list is missing or there more often | `-Datw.renderboost.listIcons=false` |
| `ChatHook` | The chat is drawn into a picture 20 times a second, as Lunar's rest of the HUD, but never in the same frame as it, and at once when a line comes or goes; other frames lay it over (`ChatPicture`) | a line slides in or is scrambled, a screen is open, Lunar's own fields for it are missing; on a Mac, where it brings nothing | `-Datw.renderboost.chatPicture=false` |
| `StatHook` | Armor, hearts, food and air, some fifty pieces of one picture, in one draw (`StatIcons`) each time Lunar draws the HUD anew | something else is drawn or set between them | `-Datw.renderboost.statIcons=false` |
| `LessWorkHook`, letters | Lunar's own font makes its random letters for scrambled text when some is drawn, not a long string on every tick | the font's `tick` does anything else | `-Datw.renderboost.tick.letters=false` |
| `LessWorkHook`, lines | The font looks for lines nobody draws any more once a second. While there is a line with scrambled text it does so on every tick, or that text would stand still | the font's `tick` or the making of a line differs | `-Datw.renderboost.tick.lines=false` |
| `LessWorkHook`, clouds | A cloud first looks how far away each player is and only then whether they are a spectator. The same answer | the call is missing or there twice | `-Datw.renderboost.tick.clouds=false` |
| `LookUpHook`, data | An entity's data (`DataWatcher`) stand in an array beside the game's map, which takes a lock and two objects for each look. Data are only ever added, and each keeps its object | the method that looks them up differs | `-Datw.renderboost.tick.data=false` |
| `LookUpHook`, chunks | The chunk at a place, from an array instead of the hash map. Only for the game's own thread, which also loads and unloads them | loading or unloading changes the map in another way | `-Datw.renderboost.tick.chunks=false` |
| `LookUpHook`, walls | An armor stand does not look whether it is stuck in a wall. On the client being hurt does nothing to it | the stand's `attackEntityFrom` does not end at once on the client | `-Datw.renderboost.tick.walls=false` |
| `ActiveChunkHook`, bits | The chunks around all players, ten of which the game visits in each tick, as bits (`ActiveChunks`) and not as two sets of objects made anew each time | the client's tick visits them in another way; a view of more than 64 chunks | `-Datw.renderboost.tick.active=false` |
| `PictureHook` | Lunar asks each picture it ever loaded in each tick whether it is loading or moving. Now only those that are (`Pictures`), and all of them every five seconds. With more than 32 MB of pictures Lunar takes another way, which stays | the pictures' `update` asks for something else, or a field it asks could be changed from outside | `-Datw.renderboost.tick.pictures=false` |
| `UnbuiltHook` | A builder's buffer in which nothing was built is not sent: Minecraft sorts the water of a piece again that may have none any more, and then sends whatever is in there (`Unbuilt`). It was never seen, only sent | the upload looks different | `-Datw.ground.unbuilt=false` |
| `TileHook` | Signs, banners and closed chests from one buffer, a draw for each picture, see [below](#signs-banners-and-chests) | a shader pack; OptiFine's own models, random or shining textures; a sign somebody writes on, text that moves or is underlined, an open chest: those are drawn as before | `-Datw.ground.tiles=false` |

On a Mac also these, and the three of the next section ([why, and the numbers](../../docs/PERFORMANCE.md#189-on-the-mac)). `-Datw.mac.fast=false` switches them off (`MacOptions`):

| Hook | What it does | Steps aside when |
| --- | --- | --- |
| `ShaderPackHook` | Single words in shader packs that Apple's OpenGL or Mesa refuses, and new pictures of a pack that OptiFine does not clear ([why](../../docs/SHADERS.md#known-failures)). `-Datw.pack.words=false` and `-Datw.pack.fresh=false` switch them off | OptiFine's class hands its shaders over in another way |
| `RegionCopyHook` | OptiFine's Render Regions without `ARB_copy_buffer`: the few bytes that move are read back and written again. Where there are no regions, the option counts as off, so that OptiFine keeps its vertex buffers | OptiFine's class has another number of copies |
| `RegionGrowthHook` | OptiFine's Render Regions get larger without damage to the ground that is written next, see [below](#how-a-region-grows) | another OptiFine; on a Mac, where `RegionCopyHook` copies | `-Datw.ground.growth=false` |
| `MacFrameHook` | LWJGL tells OpenGL about the window for three seconds after it was made, when its size changed, and once a second | LWJGL's `update` begins otherwise |

Because of the motion blur the number of the main framebuffer's texture changes from frame to frame. Ask `framebufferTexture` each time and never keep it.

`gradlew driverJar` builds the measurement for `scripts/mac/classic_measure.py`, a mod of its own that never belongs into a package somebody plays with.
`same NAME FRAMES CLASS FIELD` paints our map twice in each frame, with a switch off and on, counts the pixels that differ and keeps the worst pair as a picture. With `-Datw.measure.calls=true`, `calls NAME FRAMES`
writes down who makes which OpenGL calls. With `-Datw.measure.skip=true` the fields of `Skip` leave out a part altogether (chat, sky, particles and so on), to see what a change to it could bring at most.
`factors NAME SECONDS CLASS.FIELD ...` throws many switches at random for every tick (`scripts/benchmarks/lobby_factors.py` works out what each costs), and `events NAME SECONDS`
notes for each frame whether it held a tick, a HUD redraw, a chat or a map picture (`lobby_events.py`: what the slowest frames consist of).
Its step `flip NAME SECONDS CLASS FIELD` throws a switch at random every eight frames and compares what the graphics chip needs, on Apple's OpenGL too. `blur NAME` takes four frames in a row, sends them through the game's three passes and through ours from the same beginning, compares every bit and saves both results.

**After a pass of ours OpenGL has to be as `GlStateManager` believes it is**, or the fault shows somewhere else or in no picture at all. `check on`, some seconds of the scene, `check off` compares the two at each of
Minecraft's sections (switches, texture unit and its texture, blending, depth, color mask), and once a frame the matrix stacks and OpenGL's errors. Each fault is told with the section in which it began. The matrix stack
of textures belongs to the active unit: a skipped call that would have changed the unit makes it grow until it overflows.

`FrameHook` and `HudHook` only tell the benchmark and the tests below where a frame and the HUD begin and end.

### Windows Lunar Vulkan

These three are on where the launcher chose Zink (`GALLIUM_DRIVER=zink`), and on a Mac. `0` switches one off and `1` forces it on with another driver. They are environment variables, read once at the start.

| Variable | What it does | Steps aside when |
| --- | --- | --- |
| `ATW_PACKED_PARTICLES` | Writes the four corners of an ordinary particle straight into Minecraft's buffer | another vertex format, a shifted or busy buffer, OptiFine's shaders on, special particles |
| `ATW_QUAD_PARTICLES` | Writes all four in one go and counts them once. Needs the one above | the buffer would have to grow: four single corners |
| `ATW_PARTICLE_LIGHT` | One light lookup per block and particle pass. Each particle still works out its own brightness and asks whether the block is loaded | a minimum light, nested passes, another world. The values end with the pass |

Each writes one line when it is first used: `Grouped particle quads active` (or `Packed particle vertices active`), `Particle light reuse active`, `Fast texture read active`. Only that line shows
that a trick ran; `ready` at the start says no more than that the code was recognized.

A mod that changes light during the particle pass would see old values: `ATW_PARTICLE_LIGHT=0`. In a throwaway copy `ATW_LAB_DISPOSABLE=1` with `ATW_LAB_CHECK_LIGHT=1` compares every hit with the
real value and reports after 100,000. Never time such a run.

## The ground

OptiFine draws the pieces in the order in which it found them and begins a new draw whenever the next one lies in another region, hundreds of times a frame. `Ground` puts the pieces of a region together. The regions go from
near to far by the number of cells between them and the camera, water from far to near. Along any line of sight that number only grows, so the order is a true one. Inside a region OptiFine's order stays.

`GroundSides` sorts the sides of a piece by where they look when it is built, on the building thread. While drawing, those that all look away are not sent: the graphics chip would throw them away one by one. Whatever does not lie flat
in one of the six directions is always drawn, and sides of one direction keep their order, because some lie on top of each other (grass on dirt).

- A piece that moved to another place keeps its buffer. So one buffer can hold pieces of several regions: group by buffer **and** corner, or whole landscapes vanish.
- Where the picture is taken from comes from `ActiveRenderInfo`, not from the player: third person and view bobbing move it.
- Both switches are static fields, so [the lobby](../../docs/LOBBY.md) can compare them within one start.

### Pieces that never move

OptiFine closes the gaps in a region by moving one piece after each draw, inside the same buffer: each lands where the one before it came from. With Mesa on Vulkan (Zink) that order is lost, though the copies don't overlap and
OpenGL reports no error. A piece then has corners of another: holes in the ground and long streaks, until it is built again. Shader packs showed it most, because every change of pack fills all regions anew. Without a pack about one in seven new worlds had such a piece.

So here nothing moves (`RegionGaps`). A piece that has grown goes into the smallest gap that is large enough, or to the end of the buffer. A gap rests for 0.2 s first, so that the graphics card has finished with it. That also
makes one draw a region possible with a shader pack, for the shadow map and for the picture (`Ground`).

- On a Mac OptiFine still moves pieces: `RegionCopyHook` reads each back and writes it again, in order.
- With `-Datw.ground.gaps=false` OptiFine places. Then, and with `-Datw.pack.regions=false`, each piece has a buffer of its own while a pack is on (`RegionChoice`): right as well, but a draw for each piece.
- The threads that build pieces ask OptiFine about regions too. So the answer changes only where OptiFine makes all pieces anew (`ViewFrustum`), when none of them builds.
- The test mod's `bytes` steps compare every piece on the graphics card with what was sent.

### A full region gets another beside it

With Mesa on Vulkan a growing region waits for the graphics card, 2 to 80 ms, and that is a late frame. So there, when neither a gap nor the end of a region has room, its area gets a further buffer (`RegionGaps`). Nothing is copied, so
nothing can get lost and nothing waits. A piece looks through all buffers of its area before one is added. A further one is as large as all before it together.

- Each buffer is one draw more in every frame: with three or four for an area about 0.03 of 0.36 ms on the RTX 4070. So an area begins with as much room as areas needed lately (`lately`), and with 262,144 corners before anything is known. That
  takes a third more of the card's memory than one buffer for each area (91 instead of 68 MB in a landscape at 12 chunks).
- Where nothing waits there is nothing to win: on the Intel laptop it cost 0.04 ms a frame. There, and on a Mac, a region grows in place. `-Datw.ground.further=true` or `false` decides otherwise.
- Only where `Ground` draws: it collects pieces by buffer, while OptiFine begins a draw at each change from one buffer to another.
- Water and stained glass have to be drawn from far to near. So there `Ground` goes back to a buffer in a new draw as soon as a piece of another one lay between. Otherwise colors behind glass are wrong; OptiFine's own draw (`Ground.on` off)
  shows how it has to look, on the same buffers.
- `RegionGapsHook` lets a piece move to another region and throws the further ones away with the first.

### Triangles under a shader pack

Vulkan has no quads. Mesa's Zink sends each through a geometry shader that makes two triangles, and with a pack everything it hands from corner to pixel goes through that shader too. So with a pack on Zink `Triangles` draws the ground from
one list of indices for all buffers (corners 0 1 3 and 1 2 3, as Zink cuts them), with the draws in a buffer the graphics card reads by itself. Packs that want everything drawn several times keep quads, and so does everything without a pack,
where it brought nothing. Switch: `-Datw.pack.triangles=false`.

### How a region grows

When a region is full, OptiFine lets the graphics card copy its buffer into one half as large again, all of it, and goes on writing at once. On an Intel laptop about half of the loadings then had one to three pieces
whose first corners were wrong until they were built again, and Mesa on Vulkan once lost four whole pieces. OpenGL reports no error.

Mesa writes a piece directly from the processor when it lies wholly where the buffer never held anything, and through the graphics card when it does not. The piece a region grows for began before the old end, so it went
through the card, and its neighbor directly. Both share 64 bytes at the seam, and the card wrote back what had stood there before.

- `RegionGrowth` copies only up to where pieces really lie, so everything new goes the direct way. With Mesa on Vulkan it also waits for the copy.
- New pieces begin at a multiple of 64 bytes, which is every 16 corners.
- A region grows to 32,768 corners at first, not in five small steps. That halves how often it happens.
- With Mesa on Vulkan each growth is a wait of 2 to 20 ms, so there an area gets [further buffers](#a-full-region-gets-another-beside-it). Where that is off, a region doubles and starts at 65,536 corners: 10 growths instead of 22 after a turn to new ground.
- Waiting *before* the copy does not help: it is what comes after it that gets lost.

### Sides without holes

1.8.9 puts all of a grass block into the layer with holes, because of the green edge over its sides. So nearly half of that layer's corners, and most of the picture, went through a test for holes that they do not have, and
as long as a pixel may still turn out to be a hole a graphics chip cannot leave out those behind it. `GroundSides` therefore sorts the sides without holes to the front of each piece. `Ground` draws them with the
test off, then the rest with it.

- `Holes` knows which pictures have none. It looks when Minecraft throws a picture's pixels away after it went into the block texture (`TextureAtlasSprite.clearFramesTextureData`), and begins anew with each new texture.
- The green edge lies exactly on the side below it. The side comes first in any case now, as it did before.

### Packed ground

On a Mac with [our Metal library](../../src/mac/atwgl/README.md) the graphics chip is the limit, and most of what the ground costs there is its corners. OptiFine's have 28 bytes. `PackedGround` keeps a second buffer beside each of
OptiFine's, with the same corners in the same places and 20 bytes for each: the place in 128ths of a block, light in two bytes, color and the texture's place as they were. It hands the library whole lists of draws.

- `PackedGroundHook` tells it when OptiFine sends ground, moves it within a buffer or drops the buffer. OptiFine makes its buffers larger without moving anything in them, so ours grows by itself.
- What does not lie on the grid, as flowers, is found while a piece is built. `GroundSides` puts it with the sides that look everywhere, and all of those come from OptiFine's own buffer.
- The Metal functions have to make the same sums as the library's own for old OpenGL, or depth and colors differ by a hair.
- 16 bytes, with the texture's place rounded too, brought 0.02 ms more and showed.

## The ground in view

OptiFine walks from piece to piece of the ground through openings, anew for each direction of the camera. `GroundSearch` ignores the direction, so its walk holds until the camera enters another piece of
16 blocks or an opening changes. Each frame only asks which of the found pieces are in the picture.

- OptiFine's `SetVisibility.getBit` shifts by more than 31, so four pairs of faces also say yes when others do, and it draws ground nobody can see. Ground takes the true answer. Entities keep the
  wider one: outlines show players behind walls.
- **Straight looks.** Caves are so connected that the walk finds a way to nearly all of them, and a fifth to a half of the solid ground that was drawn could not be seen. `StraightLooks` keeps, for each piece, which
  looks from the camera come through all openings before it, as the least and most slope between each two directions. An opening none of them goes through ends the way. A helper thread works this out beside the
  frame. Its answer holds for the camera anywhere within a block, and the next one is asked for after half a block. Pieces not built yet count as open there, so while ground arrives an answer never becomes too small.
  Without a valid one, after a way through finished ground opened or a leap, the walk's larger answer counts until it is there. So does it with the camera away from the eyes, as in third person. Entities always keep the larger one. Switch: `-Datw.ground.narrow=false`.
- **While ground arrives** a new walk for each finished piece made the frames longer, and pieces that nobody sees were built among the others: after a turn to new ground all was there in 1.7 s instead of 0.9 s
  on the laptop. So a piece is built only when it can be seen, and a walk because of a piece built for the first time waits until four times as long as the last walk has passed (`SHARE`). All other
  changes, such as a block that is broken, are walked in the same frame. `Loading.owed` asks for the search until the late walk is made.
- The grid follows the player in steps and can lie one piece to a side of the camera, so the walk goes one piece further than the view distance.
- `GroundSearch.check` lets OptiFine search too and counts in `missed` what the wider answer lacks. After a new OptiFine or Lunar it has to stay 0 while turning and flying.
- With a still camera Minecraft does not search at all. A comparison of two pictures with a switch of the search says nothing unless `setDisplayListEntitiesDirty` is called in every frame.
- Minecraft learns the ways through ground while the walk is under way. The walk therefore asks `Loading.reached` for each piece it comes to, and tells `Loading.met` how many are still to be built, as
  OptiFine's own search does. Without the first, ground stays missing after [a change of world](#how-the-ground-appears): test all five orders of `many` there after a change here.

## The sky after the ground

Minecraft paints the sky over the whole picture first, a pack's sky in several layers, and then covers most of it with ground. `SkyLater` leaves it out there and draws it after the ground's three solid layers. Between
the two places nothing else is drawn.

- The sky is a small dome close to the camera. Drawn later, it would cover the ground, so all of it is put at the greatest depth there is: it passes only where nothing stands.
- What is seen through, entities and rain still come after it and mix with it as before. Clouds below their height are drawn before the ground, so with clouds on everything stays in its old order.
- The sky leaves some settings behind that the ground counts on, such as no blending. They are set where the sky is left out.
- Its projection reaches further than the ground's. We note the four numbers when Minecraft sets it, because asking the driver for them could mean waiting for it.

## How the ground appears

After a change of world the server sends the chunks and says where the player is, in any order. Minecraft and OptiFine lose ground in some of these orders, and it stays lost until the player
moves far enough or presses F3 + A. `Loading` holds the parts, `LoadHook` the places in the code:

| Part | What goes wrong without it |
| --- | --- |
| `place` | The renderer's grid moves along with the player. A place in it that now stands for other ground is not marked to be built. Looked at too early, it stays empty and hides what lies behind |
| `again` | OptiFine remembers the chunk of a piece as long as that says it is loaded. A chunk that comes a second time, first empty and then with the map, leaves the old one "loaded", and the piece is built from the empty one. The old chunk is now told, and who stood in it moves over |
| `search` | The search for ground in view runs only when the player moves or a piece was built. When blocks come to a piece that was empty, or the camera still glides to the new place, nobody searches again |
| `air` | Only the ways through built pieces are known, so the search gets one piece further each time a builder is done. A piece without blocks needs no builder: it is what the builder would make of it at once |
| `pace` | OptiFine gives the builders one or two pieces a frame, so a map takes as long as the frames do. Until the first view is whole, 20 s at most, they now get what they can work off, and finished pieces go to the graphics card for up to 10 ms a frame. Afterwards as many a second as at 250 FPS, and OptiFine sends them as ever: a limit there would make a block that changes near the player wait behind them |
| `own` | A piece in which the player places or breaks a block has to show it in the frame of that tick, so OptiFine builds it in this frame, and everything waits. See [below](#the-players-own-blocks) |
| `spare` | With a limit or VSync there are few frames, and each gives the builders little and sends once. See [below](#with-a-limit-or-vsync) |

Nothing of this sends or holds back a packet. A shader pack changes nothing about it.

### The end of a frame

Minecraft calls `Thread.yield` after each picture, and LWJGL waits the last bit of an FPS limit with it. That tells the system to let others run first. Where every core has work, Windows then runs another program for 10 to 50 ms, and the picture stands
still. `Pace` leaves out the first and waits the last bit of a limit awake, as Minecraft's own limiter does in newer versions. The sleep before it is as long as it was, and ATW Feel still reads the mouse and the keys after it.
Switch: `-Datw.frame.pace=false`. `scripts/benchmarks/stalls.py` says for each stall what it was, and how old the input is when the card has finished a picture.

### With a limit or VSync

A limited frame is mostly waiting. So after a turn to new ground at 60 FPS it took 1.8 s until all was there, and without a limit 0.2 s on the same computer. `SpareTime` goes on with the ground while the game would wait: it sends
finished pieces, which gives the builders their memory back, and hands them the next. With a limit that is after the window is shown, with VSync before, because there the waiting is in showing it.

- It ends 1 ms before the next frame is due, with VSync a quarter of a frame, since the graphics card has to be done too. What a frame needs after its ground is known from the 32 before it.
- The builders share the processor with the game's ticks. All of them busy made a tick on the laptop twice as long, and that was the late frame. So only as many pieces are under way as the longest frames leave room for
  (`room`), and it gets fewer by itself when ticks get slower. At 144 FPS that is about half of the builders.
- A single piece can take longer than the time that is left: when its region has to grow, or the card is behind. That happens no more often per turn than it did before, only within a shorter time.
- With VSync the ground makes the window be handed over later within the same turn of the screen. Whoever measures between two such calls sees one longer frame at the beginning that nobody sees on the screen.
- Without a limit nothing changes, and until the first view after a change of world is whole `pace` decides.

### The player's own blocks

What others build goes to the helpers and costs the game's thread nothing. For the player's own blocks `OwnBlocks` has the helpers begin right after the clicks (`RenderGlobal.updateClouds`, the next thing in the tick that is ours to
reach) and beside the rest of the tick. Where OptiFine would build the piece, it is collected, or waited for if it is not finished. So the block shows in the same frame as ever, and all pieces of an edge are there before anything is drawn.

- No helper free, not begun yet, not finished after 4 ms of waiting, or changed once more since: the game's thread builds it as OptiFine does. A helper that another program pushed aside can take 10 ms and more.
- A block of the player's own that shows a frame later is no way to save time here: that is a rule.
- `OwnBlocks.on` can be switched while the game runs, `report()` counts which way the pieces went.

**The line in the log.** Once the ground is there, or after 60 s, `Arrival` writes `Ground after a change of world: ...`: how many chunks came in what time, the longest gap, when the first and all
of it was on the screen, and how often `place` (looked at too early) and `again` (empty at first) stepped in. A long time for the chunks is the line or the server; a long time after them is
us. It names no server, player or place.

`go`, `many`, `price` and `air` of the test driver of [`atw-feel`](../atw-feel/README.md) measure this: one change of world, how many of N stay incomplete, what playing costs with and without it, and
whether `air` leaves out anything in view.

## Signs, banners and chests

For each sign Minecraft sets two lamps with eight calls, several matrices and a texture, then draws the board and each line by itself. `StillTiles` keeps the corners of all of them in one buffer. They never turn, so what
the lamps make of each side is worked out once and is part of its color; colored words are darkened as before. The words are laid out by the same `Letters` as names. Only the cloth of a banner sways and is written for each frame.

- A few times a second, spread over the frames, each one still goes Minecraft's way up to the point where it would be drawn. There Lunar may hide it, and light, neighbors and pictures are looked at again. Words and a
  chest that opens are looked at in every frame.
- Cracks in a chest somebody breaks lie on top, so the buffer is drawn before them.
- Heads stay as they were: Lunar draws the second layer of players' heads by itself.
- Places count from a point near the camera that moves only after 1,024 blocks, or single numbers would get too coarse.

## The name parse cache

Lunar turns each player's hover text into Minecraft's data format and parses it back, for every name in every frame. The cache keeps the strings of a parse that worked and builds fresh objects from
them. Nothing that can change is shared: every getter, event, warning and the finished text are made anew.

- The key is the whole text. Only a flat text with `name`, `id` and maybe `type` gets in; anything nested, escaped or unusual goes to the original parser.
- At most 256 entries, 4,096 characters a key, 524,288 in all. A new world, a reload, or another thread empties it. An error inside it switches it off until the next start.
- It works only while all ten classes (`NameParseHook.TARGETS`) are exactly the known ones, one of them under Lunar's scrambled name. `name-parse-evidence.properties` and
  `name-parse-startup-order.properties` hold their fingerprints. The runtime then checks that those very classes are the loaded ones.

**After every change of Lunar's 1.8.9 build** run `/atwboost names status`: `namesHooks=10/10`, `namesActive=true` and rising `nameHits`. Otherwise the cache is silently gone and with it about a
tenth of the frames. On the Mac this was never checked. To find out what changed, start once with `-Datwboost.nameParseEvidenceOutput=<folder>`. It has to be this checkout's existing, empty
`upgrade-work/environment-20261005/name-parse-cache/hookstage`, as a full path. One report per class lists what differs; it holds no code. Compare the new code by hand before you write new
fingerprints, and never loosen the comparison: Weave renames conflicting methods while hooks run, which `NameParseHookStage` already undoes for the comparison only.

## Off, and why they are still here

Each was finished, guarded and measured without a gain. Commands and the menu page's Tests switch them until the game closes. How they work and what was measured is in
[the archive](../../docs/archive/RENDER_BOOST_EXPERIMENTS.md).

| Command `/atwboost ...` | What it would do | Result |
| --- | --- | --- |
| `on`, `off`, `toggle` | Ask OpenGL for errors four times a second instead of twice a frame, and keep letters as display lists | no gain and longer slow frames. Lunar's own text drawing makes the letter part step aside. One OpenGL error brings all checks back until the next start |
| `terrain on` | A vertex array for each piece of terrain. Only with OptiFine's Render Regions and shaders off | slower |
| `encoding on`, `forward on` | Keep the encoded text and the hover text of names | +0.6 % and +0.2 %, within the noise |
| `nameprep on` | Keep prefix, name and suffix of a team as one text | safe, no gain seen |
| `ATW_FAST_PARTICLES=1` (variable) | Wider writes per particle corner, in place of `ATW_QUAD_PARTICLES` | no gain |

`probe10 counters`, `timing`, `status` and `stop` count what name tags cost for ten seconds and write to `.weave/atw-render-boost/name-probes`. The times contain each other, so never add them up, and
a benchmark cannot run beside it.

## Commands

`/atwboost status` says what was asked for and what really runs: hooks seen, hits, the reason for stepping aside. `names`, `nameprep`, `encoding`, `forward` take `on|off|status|clear`, `terrain`
takes `on|off|status`. `/atwboost clear` empties the caches. Nothing is saved, neither from commands nor from the page in the menu (`BoostSettings`,
[format](../MODULE_SETTINGS.md)).

## Benchmark

`/atwboost bench [seconds=30] [warm-up=10] [stationary|moving]`, `/atwboost cancel`. Close the chat and it starts.

- `stationary` ends when the camera moves. `moving` lets you walk a route yourself; the mod never moves you.
- Losing focus, a menu, a resize, another world or a changed setting ends the run without a result. Other players, weather and time are yours to keep equal.
- It writes every interval as CSV and a summary to `data/home/.weave/atw-render-boost/benchmarks`. The word `off` or `on` in the file name is only about the error and letter test.
- The times are from frame start to frame start and include waiting for the screen or a frame limit. They are not times of the graphics card.
- Compare in the order off, on, on, off with the same build, place and route, and check in the summary that the trick was active (`...Active`, hits). Look at the picture too.

### Live multiplayer frame timing

`ATW_LOBBY_TIMING=1` before the start writes an `[ATW Lobby]` line to the log for every ten seconds of play without menus: frames per second, percentiles, frames over 360, 240, 237, 120, 60 and
40 Hz, loaded players and `drawsPerFrame`, the player models handed to the renderer per frame. It has no names, chat, addresses or places. A menu, resize or new world starts a new window.

## Tests

`./scripts/build_mods.ps1 -Modules atw-render-boost` runs what works without private files. Captured classes of the game may not be published, so tests on them are left out and the build says so.
With the captures in `upgrade-work` they run by themselves; force or forbid them with `-Tasks`:

```powershell
./scripts/build_mods.ps1 -Modules atw-render-boost -Offline -Tasks @('build','-PterrainCaptureTests=required')
```

| Property | Values | Needs |
| --- | --- | --- |
| `terrainCaptureTests` | `auto`, `required`, `public` | 30 files, see [their README](src/test/resources/terrain/README.md). Some of them missing stops the build |
| `terrainRestartCaptureTests` | `off`, `required` | the terrain files and four more |
| `nameCaptureTests`, `nameCodecCaptureTests`, `namePrepIncomingTests` | `auto`, `required`, `public` | captures under `name-render-probe` and `live/bytecode-startup` |
| `nameRestartCaptureTests`, `nameCodecStartupTests` | `off`, `required` | the same and startup reports |

- The module keeps to Java 8 class files, and its Gradle and Minecraft caches stay inside its folder. The build checks the second.
- `preInit` must not name a Minecraft class.
- The order of the hooks in `build.gradle.kts` matters: `NameEncodingHook` and `ForwardHoverHook` expect the code `NameParseHook` leaves behind.
- Weave moves ASM to another package when it loads a mod. A comparison that uses the class names of ASM's own types works in tests and fails in the game; `TerrainEvidence` has fixed names for them.
