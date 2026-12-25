# ATW's Overlay

Everything our 1.8.9 client draws over the world, in one jar and shown as five mods: Player Outlines, Aim Point, Arrow Path, Base Alerts and the map inside Lunar's Minimap. This guide has the parts,
the settings, the link to Lunar's minimap and the commands. `optimal-zone` is the folder's old name.

- Rules for changes: [AGENTS.md](AGENTS.md). Building and installing: [MODS.md](../../MODS.md).
- Players, outlines and name tags, and how the map gets onto the screen: [docs/RENDERING.md](docs/RENDERING.md).
- What the map shows: [docs/MAP_TERRAIN.md](docs/MAP_TERRAIN.md), and [The minimap](../../docs/MAP.md) for what all Minecraft versions share.

## The parts

| Part | What it does |
| --- | --- |
| Player Outlines | Players behind blocks keep their skin, armor and item, with a layer in their team's color and a darker edge. Invisible players get a cyan shape |
| Aim Point | While you fight, a green mark on the hitbox where it is closest to your eyes, and a sound when a player you aimed at there is hurt |
| Arrow Path | Where a drawn bow or a held pearl would land, blue near and red far, ending at the first player in the way |
| Base Alerts | A title, never a chat message, when someone looks at your Bed Wars base and comes closer, in the color of their team |
| Map | Lunar's minimap mod with our map in it |

All of it is local: nothing turns the player, picks a target or sends a packet. It shows only players the client has loaded. Player-shaped NPCs are left out (`OverlayPlayerClassifier`): whoever
is in neither the player list by id nor by name is an NPC. `/atwoverlay debugtarget` writes all that is known about the entity under the crosshair to the chat and the log, for looking into a
wrong guess.

A part that throws five errors within ten seconds switches itself off until the next start or the next change of a setting (`OverlayPart`). Each part is subscribed through its `guard`; do the same
for a new one, or its error ends the game.

## Settings

`OverlaySettings` describes the five to the menu ([format](../MODULE_SETTINGS.md)). Menu, commands and keys all change one `OverlayConfig`, kept in `data/home/.weave/atw-overlay.json`; call
`mod.changed()` after a change. The launcher switches the same five in that file (`src/core/mods/weavemods.cpp`), so a new switch belongs there too. Zoom by key, the open big map and
`trajectoryprep` last for the session. Files from when Overlay was one mod are still read.

## One minimap

Lunar's minimap mod keeps its card, switch, place and size in the HUD editor, server rules, and these settings: shape, turning, compass, coordinates, border, far waypoints and mobs. Everything on
the map is ours. The rest of Lunar's settings only served its own drawing, so the page leaves them out.

- `hook/LunarMapHook` changes two classes of the pinned Lunar. Its map asks `lunar/LunarMap` first and draws nothing while ours works; the six methods that collect chunks, send textures and write
  the map to disk end at their first line. When our map fails, Lunar's comes back by itself. On another Lunar the hook changes nothing, and our map keeps a corner of its own.
- The scrambled names are all in `lunar/LunarNames`. **A new 1.8.9 build of Lunar needs them found again.** Point `ATW_LUNAR_JAR` at its `lunar.jar` and run the module's tests: `LunarMapHookTest`
  checks the hook on the real classes, and only then.
- `lunar/LunarMap` asks Lunar's own objects each time. A server that switches the mod or sets an option does it there, so it holds for our map too: the switch in the same frame, an option within
  five ticks. Do not keep a value longer, and do not write a server's value back.
- Lunar shows animals and monsters only without a server. So does ours.
- `lunar/TwoMaps` carries the choices of the two old maps over once (`joined` in the settings file). The map that was on keeps place, size and look; with both on that is ours.
- Lunar's key for hiding waypoints was M, like our big map. It is cleared once if nobody had changed it.
- Waypoints come from Lunar's store, four times a second, already filtered for world, dimension and server.
- The hook tells Lunar never to keep a picture of this item, so it moves in every frame while Lunar's HUD caching stays on.

The one map costs what ours alone did, 21 ms of a second at 237 FPS, where both had cost 64 ([numbers](../../docs/archive/OVERLAY_MEASUREMENTS.md)). Shapes that never change are kept
(`MapPen.stamp`), and so are the coordinates until they change. How it is drawn: [RENDERING.md](docs/RENDERING.md#the-map-on-the-screen-playerminimaprenderer).

## Armor Status

Our packages up to v14 brought a layout in which leggings and boots were counted from the right edge of the screen and slid over the hotbar at most window sizes. `ArmorPlaces` mirrors
helmet and chestplate for them, whenever Lunar reads a profile in which all four are still exactly where that layout had them. Whoever moved one keeps all of them. No file is changed by us; Lunar
writes the new places down the next time it saves.

## Keys and commands

| Key (can be changed on the page) | What it does |
| --- | --- |
| **M** | the big map |
| **Enter** on the big map | frees the pointer (`render/MapScreen`): click for a waypoint, drag, wheel |
| **=**, **-**, **\\** | closer, farther, both maps back to usual. The steps are in `MapZoom` |

`/atwoverlay` with one of these; most have aliases in `OverlayCommand`:

- `status`, `toggle` (all off, then back what was on)
- `optimalzone`, `projectiles`, `chams`, `invis`, `minimap`, `bigmap`, each also as `/toggle...` (`/toggleinvisoverlay`) except `projectiles`
- `zoom in|out|auto`, `terrain`, `mapstyle [classic|diorama]`
- `perf` and `perfreset`, the map's cost, see [Measure](docs/MAP_TERRAIN.md#measure)
- `debugtarget`
- `trajectoryprep on|off|status|clear`: keeps hit boxes between steps of one arrow path. Off, because no gain was ever measured and Lunar's own changes to those methods were never checked
  ([numbers](../../docs/archive/OVERLAY_MEASUREMENTS.md#trajectory-preparation), [evidence](../../docs/archive/PVP_TRAJECTORY_EXPERIMENT.md))
