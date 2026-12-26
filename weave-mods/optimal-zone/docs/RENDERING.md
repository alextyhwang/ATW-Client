# Drawing players, name tags and the map's frame

How Overlay draws in 1.8.9: outlines and skins, name tags, the way of the map onto the screen, and OpenGL's state. For the map's content see [MAP_TERRAIN.md](MAP_TERRAIN.md).
Measurements and correctness checks: [player rendering](../../../docs/archive/research/PLAYER_RENDERING_360.md).

## Outlines (`OccludedPlayerRenderer`)

1. Before Minecraft draws a player, the plain body is drawn into the stencil buffer only, where it lies behind the world (`GL_GREATER`): once a little larger for the edge, once at its size.
2. Minecraft draws the player once, pulled forward by a polygon offset, so skin, armor and item show through walls. Parts in view look as always.
3. After that the marked pixels get the team color and the darker edge.

Why it is made like this:

- The stencil lets each pixel be colored once. Without it overlapping limbs give dark patches.
- The color comes last, so the skin does not cover it.
- The body is drawn with `getMainModel()` and `ModelBase.render`. `doRender` once gave white and tinted armor.
- The fill covers the marks with a simple box shape instead of the model. Fog, a running shader program, sleeping, riding and dying need the model's own depth, so they draw it again.
  `-Datwoverlay.resolveMask=false` always does.
- Minecraft's framebuffer has no stencil at first. `prepareStencilBuffer` replaces its depth buffer. Where that fails, the shape is drawn without marks.
- **OptiFine's shaders:** a pack draws the world into its own framebuffers, and touching those turned the world black. So all our marks in the world wait in `AfterShaders` until the pack is done. By then
  the player is already in the picture, so the shape is scaled towards the eye to lie in front of it. The skin is
  drawn once more there, where the mask says that the player is hidden; armor and items are not.
- Team color: `OverlayColorResolver` takes the name's color as the scoreboard formats it, then prefix, suffix, the team's own, the display name, light gray. It is kept for one tick per player.

## Faster paths on Zink

They are on where the launcher chose Zink and [on a Mac](../../../docs/PERFORMANCE.md#189-on-the-mac), and off with other drivers, where they gained nothing. `0` or `1` in the environment before the start decides otherwise (`RenderOptions`,
read once). Each writes its line to the log when it is first used.

| Variable | What it does | Log line |
| --- | --- | --- |
| `ATW_OVERLAY_BATCH` | Marks for the stencil from one stream of corners. Also `-Datwoverlay.batch=true` | `Batched player stencil` |
| `ATW_GPU_STENCIL` | The same from a mesh on the graphics card and twelve poses. Needs the one above | `GPU player stencil` |
| `ATW_INSTANCED_MASK` | Edge and fill in one draw | `GPU player stencil, instanced outline and fill` |
| `ATW_DUAL_RESOLVE` | Both colors in one pass | `Resolving both stencil colors in one draw` |
| `ATW_SHADER_RESOLVE` | The same by a shader. Needs OpenGL 4.0 | `GPU stencil color resolve` |
| `ATW_GPU_BODY` | Skins from a mesh, posed and lit in a vertex shader | `GPU textured skin parts` |
| `ATW_JOIN_SKIN` | Body and outer layer in one draw | `Joined GPU textured skin` |
| `ATW_GPU_OBSERVE` | The mesh also for the reference draw of a tick | `GPU stencil observation` |
| `ATW_NAME_WIDTH` | Widths of labels kept for a tick | `Reusing Lunar label widths` |
| `ATW_FAST_LABELS` | Formatted label text kept, background drawn directly | `Reusing Lunar formatted label text` |
| `ATW_FAST_LABEL_ROOT` | Asks for an empty name without building a second text | `Using live team text for Lunar label root` |
| `ATW_CACHE_LABEL_BRIDGE` | Lunar's first conversion of the name kept for a tick | `Reusing Lunar label bridge` |

**With Apple's OpenGL 2.1** there are no vertex array objects, no `gl_VertexID` and no GLSL above 1.20. So `PlainArrays` sets the corners for each draw, each corner carries the number of its part, and the shaders
are the `PLAIN_` ones in `GpuSkin`. `ATW_INSTANCED_MASK` and `ATW_SHADER_RESOLVE` step aside by themselves. Mesa held to 2.1 (`MESA_GL_VERSION_OVERRIDE`) takes the same path. Only on the Mac is
`ATW_STENCIL_AREA`: a player's marks are cleared around that player, not on the whole screen (`StencilArea`).

`ATW_BODY_BATCH=1` (skins from the processor) and `ATW_FAST_TERRAIN=1` (skips visited chunks in OptiFine's search) stay off: slower, and not settled ([Performance](../../../docs/PERFORMANCE.md)).

**When a player gets the ordinary draw instead:** another model class, parts with children or several boxes, some but not all outer layers, a changed texture layout, model updaters or sprites, own
scales; children, spectators, invisible, riding, sleeping or dying players; a running shader program, a display list being recorded, OpenGL 3.0 to 3.3 or below 2.0. An error in a fast path clears what it had
drawn, draws the ordinary way and leaves that path off.

Traps:

- Lunar switches the six outer skin layers on inside its own draw. If they are off before it, one ordinary draw per player, model, tick, layer choice and sneaking has to show that first
  (`StencilBatch.admit`). An early version that skipped this lost those layers.
- The mesh is checked against the model's real corners and texture places before it is used, because other code can change them.
- One draw for edge and fill keeps front faces for one and back faces for the other, with every triangle in both directions. Culling must be off, and the fill comes last.
- `GpuSkin` repeats the order of Mesa's own arithmetic. Another order picks neighboring texels at the edges of a skin.
- `PlayerDrawHook` replaces only the direct call from `ModelPlayer` to `ModelBiped`. The outer layer is left out only after the joint draw has worked.
- Armor, items and Lunar's own layers are always drawn by Lunar.

To compare masks with the original draw, use a throwaway singleplayer copy with `ATW_LAB_DISPOSABLE=1` and `ATW_LAB_COMPARE_STENCIL=1`. The first 32 are read back; one difference keeps the ordinary
draw for that run. The shape is all it compares: look at skins, armor and cosmetics yourself. Never time such a run.

## A crowd in a handful of draws (`crowd/Bodies`)

Players and armor stands with armor, shine, things in hands and outlines, on every driver that can: OpenGL 3.3, or 2.1 with instances (Apple). `GlBoxes.possible` asks OpenGL itself, never the driver's name, and a shader that cannot be made
switches back to the game's way. Switches: `ATW_CROWD_BODIES`, `ATW_CROWD_OUTLINES`, `ATW_CROWD_HEADS` (worn heads and
shining things), `ATW_CROWD_CALM` (rare asking); `0` before the start, or `Bodies.on`, `outlines`, `heads` and `calm` while the game runs. Without outlines in the new way, only those who show one are drawn in the old way.

- **When something about them changes, and after one to four seconds in any case, somebody is "written down":** the game's own code draws them while `CrowdHook` catches the last step of each method. We keep which boxes there are, on which part of the body they hang,
  their texture and color. A few people in each frame. The signs of a change: sneaking, burning, things, skin and using something are looked at in each frame;
  cloak, arrows, team and Lunar's own table ten times a second. What Lunar, a server or a pack changes about them is in it by itself.
- **Each frame** the game's model still says how they stand (`setRotationAngles`). The graphics chip does the rest (`fast/`, `People`): the boxes somebody consists of stay in a buffer until they change, and a frame only brings one record for
  each person, the place and turn of their parts, and a list of which box belongs to whom. Skins and armor lie in one texture (`Atlas`).
- **A record for each box** (`Boxes`, 80 bytes, with a matrix worked out here) is still how these are drawn: the invisible, whoever wears a head, whole players behind walls, everybody with a shader pack, below OpenGL 3.3, and all of them in a frame
  or on a driver where the new way says no. `BoxShader` and `CrowdMetal` draw both with the same code. `ATW_CROWD_PEOPLE=0`, or `Direct.people` while the game runs, for comparisons.
- **Things in hands and blocks on the heads of stands** are caught with the arm or head at zero (`Things`): equal ones are one model and one draw. What shines is drawn over itself
  once more for each moving picture: the game has two, Lunar one that moves the other way. Any other way of shining stays with the game.
- **Worn heads** (`skull`) are boxes like all others, with a matrix of their own from the wearer's head. Their skin can come late, so whoever wears one is written down every second.
- **Outlines** are the same boxes again, first at their size, then larger, each pixel taking one color only. Shapes and edges behind walls come
  before the bodies, on the bare world with the depth test turned round: they show behind its surface, and whoever stands before it covers them later. The invisible come after the bodies, over everything, and what they hold and wear once more over that. Whole players behind walls, or
  `Bodies.early` off (`ATW_CROWD_EARLY=0`), take a copy of the world's depth instead, which costs the chip more than all bodies.
- **Behind walls** (`OverlayConfig.behindWalls`, the setting of that name): a flat shape in the team's color (1, as it comes), only its edge (2), or the whole player as before (0). The shape lies on the wall's own surface, so each pixel decides:
  whole where in view, flat behind blocks, and nothing over somebody who stands before the wall. Whoever is wholly hidden (`Sight`: rays through full blocks, asked again when somebody moved) is only the shape, without armor, things and
  layers; where a gap was missed, the shape shows in it. With whole players, outlines behind other players always show; the old way did that only for whoever happened to be drawn later.
- **Nothing of a shape lies below the ground somebody stands on** (`Underfoot`). Soles lie a little in it and a grown edge ten centimeters, 24 when they sneak, and all of that would show through it as a light slab. The shaders lift lower corners up to
  the ground, and the shape ends as much higher as the edge is wide, so that behind a wall the edge still runs all around. What counts is how high the ground looks: soul sand and snow look higher than one stands on them. In the one-by-one way a
  piece of ground takes these places out of the mask. The invisible are drawn over everything and keep their whole edge.
- **Layers the game still draws itself,** once the bodies stand: capes, arrows, blocks on the heads of players, built-in things in hands (chests, heads), bows being drawn, Lunar's cosmetics and its raised skins.
- **What the pictures say** (`Cover`, once for each texture, where the game sends it): a box that shows nothing, such as a second layer nobody painted, is left out everywhere. On our Metal library a box without a hole is drawn without
  mixing and only with the three sides toward the eye; not within three blocks, where the eye could be inside. Of every other box the sides without a hole go the same cheap way, those with one are mixed, and empty ones are left out
  (`Direct.sides`): one open side, such as a helmet's bottom, need not make the whole helmet dear. A texture that came another way counts as unknown and is drawn whole.
- **Drawn in the old way as a whole:** riding, sleeping, dying, spectators, children, somebody upside down, an emote, other model classes or boxes that do not follow Minecraft's rule for textures. Everybody: with OptiFine's own
  entity models or glowing textures. An error switches it off.
- **With a shader pack** (`Packed`, `PackCrowd`) the pack draws everybody with programs of its own, into its shadow map and into the picture. Each person is worked out once a frame, in the first of the two that sees them, from the same
  records. The graphics card turns these into finished corners as OptiFine lays them out (`CornerShader`, transform feedback, OpenGL 3.1), in one buffer that both draw. What a pack asks for one by one, the number of the kind and the red
  of a hit, is a piece of its own. Names and the shapes behind walls wait until the pack has finished (`AfterShaders`) and are drawn from the same buffers as without one; whole people behind walls (setting 0) one by one. Everybody goes the old way without OpenGL 3.1, as on the Mac, or when a resource pack brings pictures of height or gloss for armor.
  Switch: `ATW_CROWD_PACKS=0`, or `Bodies.packs` while the game runs.

Traps:

- The first use of a model's part builds its display list. Whatever is caught at that moment is missing in the list for good, so a list that is being built is never caught.
- Lunar hides the outer layer of a skin and shows it again inside its own events (3D Skins). What counts is how it stands at the moment the body is drawn, not before and not after.
- After an item in a frame, `GlStateManager` believes that both lights and the color material are off, and OpenGL has them on: Minecraft's `RenderItemFrame` puts OpenGL back with `popAttrib`, past that memory. It has always been so and nothing
  looks wrong, because `GL_LIGHTING` itself is right. Ask OpenGL, not the memory, when it matters.
- What somebody consists of is only sent again when `write` found something new. Whatever a box shows has to be in `Bodies.same` or in the comparison beside it, or the old one stays.
- Parts that touch lie in one plane. `turn` in the record keeps the game's order there; without it armor has stripes between the legs.
- With a shader pack no shape comes over a person who stands in front. `AfterShaders.people` copies the pack's depth right before and right after the crowd is drawn; where the two differ is a person, and there our copy of the depth
  is as far away as can be. Drawing people once more to find them left bright lines at night: many packs shift each picture by part of a pixel.
- With a shader pack somebody is only read while the picture is drawn: OptiFine leaves out in the shadow map what shines. Whoever has just changed goes the old way into the shadow map for one frame.
- The shine on armor is drawn where the depth is the same to the last bit. So its corners come out of the same program as the armor's, with a switch, and not out of one of its own.
- While a shader pack draws, its own framebuffers are bound. `StencilSetup.ready` adds a stencil to whatever is bound, and then the pack draws nothing but black. Ask it only after the pack.
- With a shader pack the game's corners of an item are 56 bytes instead of 28, and the normal comes after the light (`Bodies.drawn`).
- `-Datw.crowd.clock=log` writes every ten seconds where the time of a crowd goes, and what went the old way and why. Look there first: a level line drawn alone cost more than all names together, and nothing said so.
- Where our Metal library draws, `Direct` gives it the same records in one call for bodies, things and shapes and one for names ([how](../../../fast/README.md#straight-to-metal)). When it says no, and for whole bodies behind walls and
  everything in front, OpenGL draws in the same frame. `ATW_CROWD_DIRECT=0`, or `Direct.on` while the game runs, for comparisons.

## Name tags

Lunar's own code decides which label shows, where, with which score and color, and draws both passes. We only keep what cannot change:

- Only finished texts with equal content and style count as the same, for the same font and tick. A new font, Unicode or right-to-left mode empties the widths; leaving the world empties the rest.
- The label root shortcut is only for ordinary players of other people, and only answers whether the name is empty. An empty name or a custom team goes Lunar's way.
- A call that is missing or there twice leaves Lunar's code alone.
- `ATW_LAB_DISPOSABLE=1` with `ATW_LAB_VERIFY_BRIDGE=1` does each conversion again and compares; a difference switches the cache off.

### All names in one buffer (`crowd/Names`, and `fast/` for every version)

A name costs Lunar about 60 calls to OpenGL. With `ATW_CROWD_NAMES` (on wherever OpenGL 2.0 reads a texture in the vertex shader; `ATW_CROWD=0` takes away its hooks too) all names of a frame are two draws per picture of letters.

- Lunar's code still says what stands there. A name is "written down": Lunar draws it as always, but the last step of each method (`CrowdHook`) hands us the plate and the texts instead of drawing. That happens
  within 50 ms after something it is made of changed (team, own name, score below, distance step, invisible, somebody on top), else twice a second. A name that changed without such a sign is asked every 50 ms for five seconds
  (moving colors). `Names.calm` off: all every 50 ms. A few names in each frame, so that the frame of a tick is not longer than the others. In between only the place and the light are new.
- `Letters` lays the text out as Lunar's font does, `LabelBank` keeps all letters in one buffer and sends only the label that changed, `LabelShader` turns them to the eye. The first pass goes through walls with
  the plate, the second only where the name is in view. Lunar lifts letters
  a little over their shadow; how far is read from the matrix while a name is written down.
- LevelHead's line over a name goes into the same buffer (`Names.level`, asked by name, because it is another jar: a failed call says so once in the log). Whether a player has a level is asked once in 50 ms, for each at a moment of their own.
- **The old way for one name:** sneaking, magic letters (`§k`), Lunar's own icon, another font, other passes than these two. For all: a running shader program. With a shader pack the names wait until it has finished. An error switches it off.
- Plates lie in a buffer of their own (`Quads.PLATES`) and come before all letters. A letter's square is as tight as its picture, because the graphics card works on empty points like on others; the font's picture is read once.
  On our Metal library a faint letter is only drawn where something hides it. Elsewhere the solid one, at the same depth, covers it.
- The names now come after all living things of a frame and not each after its own, so the plate of one no longer darkens the letters of another in front of it.

## The map on the screen (`PlayerMinimapRenderer`)

- Lunar calls `paint` in every frame at the place and size of its HUD item. The HUD event draws only where Lunar's minimap is not the one we know. Menus other than the chat hide it.
- Players, fireballs, mobs and waypoints are collected on ticks, frames move them between two ticks. After a change of world nothing is drawn until the first new collection.
- When the map looks at the ground, and why not in the tick: [the map's guide](../../../docs/MAP.md).
- **The heading is the live camera's**, the same formula as `EntityRenderer.orientCamera`: Minecraft writes mouse movement into both ends of the tick before it draws. Smoothing or predicting on ticks would add
  a second, late heading. Only automatic zoom may ease.
- Moving marks use decimal places. `Gui.drawRect` rounds to whole pixels, and players would jump from tick to tick.
- The frame stays straight and the ground turns inside, through its texture places. Turning the shape itself would show its corners.
- Range counts across the ground only: height never removes a player. Whoever is below 0 falls into the void and turns gray. Invisible players that are loaded stay on the map.
- Automatic zoom comes closer for players nearby, and waits before it goes back (`AutoZoom`). In a Bed Wars game your own team does not count, but players without a known team do.
- **Three draws, whatever is on the map**, and one more while it [changes between surface and room](../../../docs/MAP.md#caves-and-rooms) (`MapBatch`): what lies behind the ground, the ground with its shader, and everything above it. Shapes and faces go into one list of corners. Plain colors come from
  a white texel in the faces' picture, so nothing has to change between them. Shapes that never change (`MapPen.stamp`) are kept as corners and only moved. `-Datwoverlay.mapArrays=false` sends the same list
  corner by corner, OpenGL's oldest way, which is slower.
- On OpenGL 3.0 the faces are copied from 64 by 64 skins into that picture (`HeadAtlas`), at most eight per frame so that many joins at once do not make a long frame. A skin keeps its place while others come
  and go; in a lobby somebody does every second. Faces that are not there yet and skins of other sizes are drawn from the skin itself, each with a draw of its own, and so are all where the picture cannot be used.
  `-Datwoverlay.headAtlas=false` always does.
- A skin is known by its texture object and number together: OpenGL gives the numbers of deleted textures out again, and a player would get somebody else's face.
- `HUD_STATE_MASK` and the two matrix stacks guard OpenGL's state around all of it. Use plain GL calls inside.
