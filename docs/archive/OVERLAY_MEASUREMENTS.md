# Overlay: measurements and an experiment that is off

Moved word for word out of [the module's README](../../weave-mods/optimal-zone/README.md) and
[its rendering guide](../../weave-mods/optimal-zone/docs/RENDERING.md).

## What the one minimap costs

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

## Trajectory preparation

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
See [experiment evidence](PVP_TRAJECTORY_EXPERIMENT.md) for qualification limits.

## Where the ideas for the turning map came from

[MapWriter](https://github.com/daveyliam/mapwriter/blob/15cab7a02f6cd55e02f47eea10a1de85ffdba44f/src/main/java/mapwriter/map/MapRenderer.java#L60-L73)
uses a shared map rotation with a fixed player arrow.
[JustMap](https://github.com/Bulldog83/JustMap/blob/2495c511ef986310c97f0855d36404bf729ef187/src/main/java/ru/bulldog/justmap/client/render/FastMiniMapRenderer.java#L49-L74)
passes the draw's rotation to its icons. Overlay applies those ideas with
rotated texture coordinates and floating-point marker positions, keeping
the HUD frame fixed. No upstream code was copied.

## Filling the map

- A map in view with more than two ticks' worth of places waiting may spend up
  to 2 ms and 8192 samples per tick until it has caught up. Filling anew takes
  every second sample in both directions first, from the player outwards, and
  shows it for its three neighbors as well; the rest follows. Measured at the
  first opening of the big map with nothing prepared: it looks whole after
  0.65 s on 1.8.9 and 1.05 s on 26.4.1, and is exact after 1.65 s and 2.9 s.
  `-Datw.map.trace=true` logs it.
