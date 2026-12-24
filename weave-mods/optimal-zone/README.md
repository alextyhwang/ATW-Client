# ATW's Overlay

Canonical Weave 1.4.1 module for Lunar Client Minecraft 1.8.9 only, using MCP named
mappings. See `MIGRATION.md` for compatibility decisions and verification.

ATW's Overlay combines several client-side visual training overlays:

- Optimal Zone renders a small green camera-facing marker on the selected enemy
  player's hitbox at the closest point from your eye position. This is intended
  as a visual training aid for understanding which part of a player hitbox is
  closest when fighting at different elevations.
- If a player is damaged shortly after your crosshair is inside the marker, the
  mod plays a local confirmation sound.
- Projectiles renders a client-side bow and ender pearl trajectory
  overlay from Weave's world-render event. This overlay only predicts and draws
  the path locally; it does not rotate the player, select targets, or send
  packets. Loaded real-player hitboxes are included in the prediction so the
  line stops and highlights when the projectile would hit a player. The line
  uses a distance gradient from cool near segments through yellow to warm far
  segments so range along the arc is easier to read.
- Chams reveals Minecraft's normal player skin, armor, and held-item rendering
  through walls, then adds a team-colored hidden-player overlay and subtle
  darker outline only where the player is behind world geometry. Normally
  visible fragments are left unchanged, and player-shaped NPCs are skipped when
  they are missing real network player info.
- Minimap is Lunar's minimap mod with our map in it: nearby loaded players as skin
  heads with team-colored borders, terrain from already-loaded blocks, and Lunar's
  waypoints. See [One minimap](#one-minimap).
- Invis Overlay draws a cyan body-shaped silhouette through blocks for loaded
  invisible players.

The mod is client-side only. It subscribes to the local render event and does
not send any packets to the server.

## Settings

The Mods page lists the parts as mods of their own, each with a switch: Player
Outlines, Aim Point, Arrow Path and Base Alerts, and the page behind Lunar's
Minimap card. All of it is one jar; `OverlaySettings` describes them in the format
of [MODULE_SETTINGS.md](../MODULE_SETTINGS.md). Commands, keys and the pages change
the same values, kept in `<package>/data/home/.weave/atw-overlay.json`. The launcher
switches the same five in that file (`src/core/mods/weavemods.cpp`). Zoom keys, the
open big map and `trajectoryprep` last for the session only.

`/atwoverlay toggle` switches everything off, and what was on back on. A file from
when Overlay had one switch (`enabled`) is read like that too.

## One minimap

Lunar's minimap mod keeps its card, switch, place and size in the HUD editor, server
rules, and these settings: shape, turning, compass, coordinates, border, far waypoints
and mobs. Everything on the map is ours. The rest of Lunar's settings only served its
own drawing, so the page leaves them out.

- `hook/LunarMapHook` changes two classes of the pinned Lunar. Its map asks
  `lunar/LunarMap` first and draws nothing while ours works; the six methods that
  collect chunks, send textures and write the map to disk end at their first line. When
  our map fails (`OverlayPart.MAP`) Lunar's comes back by itself. On another Lunar the
  hook changes nothing, and our map keeps a corner of its own.
- `lunar/LunarMap` asks Lunar's own objects. A server that switches the mod or sets one
  of these options does it on those objects, so it holds for our map too: the switch in
  the same frame, because Lunar then stops calling us, an option within five ticks.
  Do not keep a value longer and do not write a server's value back.
- Lunar draws animals and monsters on its map only without a server. Ours does the same.
- `lunar/TwoMaps` carries the choices over once (`joined` in the settings file). The map
  that was switched on keeps place, size and look; with both on that is ours.
- **M** opens the big map to walk with. **Enter** frees the pointer on it
  (`render/MapScreen`): a click opens Lunar's window for a new waypoint at that place or
  for the one under the pointer, a drag moves the map, the wheel zooms. Lunar's own key
  for hiding waypoints was M too; it is cleared once if nobody had changed it.
- Waypoints come from Lunar's store, four times a second, filtered by Lunar for world,
  dimension and server. Those beyond the map stay at its edge and point the way.

What it costs on the game's thread, per second at 237 FPS with 12 players near (December
2026, two sessions of each, `/atwoverlay perf`, Lunar's map timed around its own methods):

| | Standing | Flying over new land |
| --- | --- | --- |
| Our map before | 21 ms | 20 ms |
| Lunar's map | 43 ms | 37 ms |
| Both, as they were | 64 ms | 57 ms |
| The one map | 21 ms | 22 ms |

The one map also has the compass, the coordinates and animals in it. Shapes that never
change are recorded once (`MapPen.stamp`), and so are the coordinates until they change;
drawn anew in every frame they took the map from 0.044 to 0.071 ms.


## Build and install

From the repository root in PowerShell 7 with a Java 17 JDK:

```powershell
./scripts/build_mods.ps1 -Modules optimal-zone
./scripts/build_mods.ps1 -Modules optimal-zone -Install
```

The jar is `build/libs/ATWOverlay-0.1.0.jar` beneath this module.
Installation refreshes both package runtime copies and preserves disabled states;
restart Minecraft afterward. See [../../MODS.md](../../MODS.md).

## Command

- `/atwoverlay status`
- `/atwoverlay toggle`
- `/atwoverlay optimalzone`
- `/atwoverlay projectiles`
- `/atwoverlay trajectoryprep on|off|status|clear`
- `/atwoverlay chams`
- `/atwoverlay minimap`
- `/atwoverlay bigmap`
- `/atwoverlay terrain`
- `/atwoverlay mapstyle [classic|diorama]`
- `/atwoverlay perf`
- `/atwoverlay perfreset`
- `/atwoverlay invis`
- `/atwoverlay map`
- `/atwoverlay radar`
- `/atwoverlay debugtarget`
- `/toggleoptimalzone`
- `/togglechams`
- `/toggleminimap`
- `/togglebigmap`
- `/toggleinvisoverlay`

`/atwoverlay debugtarget` dumps the entity under your crosshair to chat and
`latest.log`. It includes the shared real-player classifier result so Hypixel
NPC/player filtering can be checked in game.

`trajectoryprep` is an independent, default-OFF source experiment for projectile
hitbox allocations. It keeps every segment's live player filtering, getters,
network-info checks, interpolation, and collision order. Within one trajectory
computation it may reuse an immutable derived box only for the same target,
exact vanilla AABB identity/bounds, and exact offset arguments. Subclasses,
nonfinite geometry, scenes above 256 loaded entries, unknown player-list classes,
world changes, reentrancy, and non-client-thread calls use original preparation.
Scratch references are cleared in `finally`; on/off/clear and world unload also
invalidate them. World unload resets the request OFF; `clear` resets counters
and scratch while retaining the request. Feature switches keep their existing
defaults and remain independent.

Status separates request, source availability, current computation activity,
fallback reason, render-callback/compute counters, reuse/misses, and original
preparations. Counters saturate; callbacks are not labelled frames. Exact class
checks do not qualify Lunar-transformed `offset`/`expand` methods. Status therefore
always says `liveQualified=false`. No FPS, ping, or hit benefit has been measured.
See [experiment evidence](../../docs/archive/PVP_TRAJECTORY_EXPERIMENT.md) for qualification limits.

## Minimap motion

Leave Lunar HUD Caching on. Lunar draws the map with its HUD in every frame: the hook
tells it never to keep a picture of this one. It hides during menus other than chat.

These keys can be changed on the menu page. Press **M** to switch between the corner and expanded maps. **=** or keypad
**+** zooms in and **-** zooms out on the current map. **Backslash** resets
both maps and restores adaptive zoom. The same commands are
`/atwoverlay zoom in`, `/atwoverlay zoom out` and `/atwoverlay zoom auto`.
Manual scales last until reset or exit. The mouse wheel still selects items.

On both maps, the outlined cyan pointer marks your position. Team-colored
arrows above or below heads show relative height. They move with the head
and disappear near your elevation. Neither view draws numeric labels.

Each HUD draw uses the world renderer's partial tick and live camera yaw. The
same heading turns terrain, base zones, players and fireball directions. Only
adaptive zoom eases between values. Player metadata and terrain stay on ticks.

[MapWriter](https://github.com/daveyliam/mapwriter/blob/15cab7a02f6cd55e02f47eea10a1de85ffdba44f/src/main/java/mapwriter/map/MapRenderer.java#L60-L73)
uses a shared map rotation with a fixed player arrow.
[JustMap](https://github.com/Bulldog83/JustMap/blob/2495c511ef986310c97f0855d36404bf729ef187/src/main/java/ru/bulldog/justmap/client/render/FastMiniMapRenderer.java#L49-L74)
passes the draw's rotation to its icons. Overlay applies those ideas with
rotated texture coordinates and floating-point marker positions, keeping
the HUD frame fixed. No upstream code was copied.

## Minimap terrain

Use `/atwoverlay mapstyle` to switch styles, or name a style explicitly.
`/atwoverlay terrain` still toggles terrain visibility independently.
Both `status` and `perf` show the selected style. The choice is saved. The JVM
option `-Datwoverlay.mapStyle=classic` or `=diorama` overrides it at startup.

**Diorama** is the default. It tilts both maps about 37 degrees from overhead.
Towers rise above the ground and the visible faces change as you turn.
The inspiration was
[Dara Adedeji's Diorama](https://github.com/SunkenInTime/diorama) (MIT),
especially its [lighting](https://github.com/SunkenInTime/diorama/blob/bcd44d0819c0802c3207b8a5d603dbb15b374ae7/src/main/java/dev/diorama/bake/Lighting.java)
and [shared minimap turn](https://github.com/SunkenInTime/diorama/blob/bcd44d0819c0802c3207b8a5d603dbb15b374ae7/src/main/java/dev/diorama/MinimapHud.java#L249-L317).
The newer Minecraft versions of the client draw the same map with the same code.
The sun stands in the west: towers, trees and hills throw soft shadows east,
and their west sides are bright. Snow layers and carpets color the ground.
Outdoors, buildings rise at full scale across all block layers. Very tall
roofs can extend past the edge of the map. Markers stay inside the frame.
Bridges, balconies and roof edges can show open air and the ground below.
The angled view tracks the top and bottom of the two highest solid spans
per sample, including thick floating islands. Snow and grass on top no
longer color an entire cliff. More deeply stacked surfaces can be omitted.

In a cave or a building both maps change to that place: floors, walls, stairs,
water, lava and chests of what is connected to you, and nothing of what is not.
This is the setting Caves and rooms, `rooms` in the settings file, and works in
both styles. [VERSIONS.md](../../docs/VERSIONS.md#caves-and-rooms) says how.

Under a bridge or an overhang, and with Caves and rooms off whenever a block covers
your position overhead, the map opens a cutout about
10 blocks in radius around you. It shows the floor and low walls nearby
while surrounding buildings keep their height. The opening follows you
and closes when you walk back under open sky.

With Caves and rooms off, in the Nether the world is cut open 12 blocks above you. Hollows below the cut
show their floor and solid rock is dark. The cut follows when you climb or drop.
From more than 40 blocks above the ground the map stays centered on the ground
below you instead of sliding out of view. Over the void nothing changes.

**Classic** stays top-down with the original two-neighbor relief. Switching
changes projection immediately and recolors each cache progressively on ticks.
In the Mods page the setting is called Map style, with 3D, Flat and No blocks.
If the shader cannot compile, the map and markers fall back to flat together.
Check the last draw in `/atwoverlay perf` for `projection=CORNER` or
`projection=EXPANDED` when angled, or `projection=FLAT` for the flat path.

On OpenGL 3.3 drivers the map samples GPU timestamps every 64 draws.
`gpuAvgUs` reports microseconds across `gpuSamples` completed pairs.
An unavailable result is skipped without waiting. This measures map draw
time separately from CPU terrain work and total GPU utilization.

`MinimapTerrainTest.compareSamplingCost` measures the sampler on synthetic
stone and sand chunks with the mapped 1.8.9 storage classes. The test report
prints the median of nine runs per style after warmup, alternating the run
order. Each phase averages 45 ticks of 768 samples. Movement exposes one
185-pixel column per tick. Uploads and HUD rendering are left out.
`map/TerrainCacheTest` covers the map itself on a made-up world. For a live comparison, let recoloring
finish, run `/atwoverlay perfreset`, repeat the same route for each style
and compare `/atwoverlay perf`.

## Rendering reference

Before changing chams, entity classification, minimap sampling/interpolation or
GL state, read the relevant section of [docs/RENDERING.md](docs/RENDERING.md).
Preserve the constraints in [AGENTS.md](AGENTS.md).
