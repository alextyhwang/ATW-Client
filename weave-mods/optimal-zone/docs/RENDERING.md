# Overlay rendering reference

Read the relevant section when modifying that renderer. Commands and build steps
are in [../README.md](../README.md); module constraints are in [../AGENTS.md](../AGENTS.md).
Exact constants and current behavior are defined by the renderer source.

## Entity Debugging

Use `/atwoverlay debugtarget` while looking at an entity to compare Hypixel NPCs
and real players. Chat gets a compact summary, and the full dump is written with
the `[ATW's Overlay]` prefix to:

```text
<package>/data/home/.lunarclient/offline/multiver/logs/latest.log
```

The dump includes entity class, id, UUID, names, display name formatting,
custom-name state, invisibility, position, living stats, `GameProfile`,
scoreboard team fields, the overlay real-player classifier result,
`NetworkPlayerInfo` presence/details, and NBT.

NPC filtering currently treats an `EntityPlayer` as real when either
`mc.getNetHandler().getPlayerInfo(player.getUniqueID())` or
`mc.getNetHandler().getPlayerInfo(player.getName())` is present. Hypixel NPCs
often spawn as `EntityOtherPlayerMP` with a skin/profile but are removed from
the tab/player-info list, so they report `missingNetworkPlayerInfo` and are
excluded from chams and the minimap. If `Minecraft` or the net handler is
temporarily unavailable, the classifier falls back to rendering the player so a
broken runtime state does not hide everyone.

## Occluded Player Renderer Design

The chams renderer is intentionally not a normal ESP box and does not invoke an
extra full `doRender` pass.

Behavior goals:

- If a player is normally visible, do not visibly change those fragments.
- If a player is behind world geometry, keep Minecraft's textured skin, armor,
  and held-item rendering visible and add a flat body-shaped team overlay.
- Do not render armor, nametags, held items, or player layers in the additional
  overlay pass. Those come from Minecraft's single normal render.
- Do not draw an ESP bounding box.
- Do not darken overlapping model faces.
- Use team/nametag color when available, useful for Bedwars teams.
- Include a subtle darker outline around the hidden silhouette.

Current implementation details:

- Subscribed on `RenderLivingEvent.Pre`.
- Skips self, dead, non-player entities, and player NPCs that fail
  `OverlayPlayerClassifier.shouldTreatAsRealPlayer(player)`. Visible players use
  the occluded-only chams pass; invisible players use the full-depth cyan invis
  pass when Invis Overlay is enabled.
- Captures hidden base-model fragments into stencil with `GL_GREATER` before
  Minecraft's normal player render.
- Wraps the one normal player render in the same large polygon offset used by
  Tryflle's WeaveChamsMod, revealing its skin, armor, and held-item layers.
- Applies the team-colored overlay from the saved stencil in
  `RenderLivingEvent.Post`, after the opaque textured pass, so it remains clear.
  For ordinary poses in the fixed-function path with fog disabled, cover
  the two stencil values with a closed triangle strip. Only pixels from the
  original hidden base-model mask can pass. Each pass zeros the matching
  sample immediately. Fog, active shader programs, sleeping, riding and
  death keep the model replay. Set `-Datwoverlay.resolveMask=false` for
  the original replay on every pose.
- Uses `RendererLivingEntity.getMainModel()` and `ModelBase.render(...)`
  directly. Avoid `event.getRenderer().doRender(...)` because that can render
  armor/layers/nametags and caused white or tinted armor in earlier tests.
- The Windows Lunar Vulkan launcher uses a static player mesh and a vertex
  shader for the two stencil scales. Each compatible player sends twelve
  48-byte part poses. The shader reads the actual inflated and mirrored
  vertices and applies the same parent matrices at the two scales. Two
  model slots cover regular and slim skins. A changed position reference
  or a third layout uses the CPU stream. A shader failure clears any
  partial mask, replays the model and uses the CPU stream thereafter.
  Look for `GPU player stencil` or `Batched player stencil` in the log.
  `ATW_GPU_STENCIL=0` selects the CPU stream. `ATW_OVERLAY_BATCH=0`
  disables both. Non-Zink launches default to model replay. Override the
  batch with `ATW_OVERLAY_BATCH=1` or `-Datwoverlay.batch=true` and request
  the shader with `ATW_GPU_STENCIL=1`. Environment overrides take priority.
  Custom model classes, child geometry, multiple boxes, partial skin layers,
  spectators, invisible players, riding, sleeping, death, active shaders
  and contexts without OpenGL 3.0 use model replay. If all six outer skin
  parts initially have `showModel=false`, a reference draw must first
  demonstrate Lunar turning them on. That observation applies only to the
  same player object, model, tick, skin flags and sneak state.
  On Zink, `ATW_GPU_OBSERVE=0` restores the original part calls during
  observation and the earlier affine shader for admitted draws. With
  observation acceleration enabled, the two paths use the same ordered
  transform as the textured skin on OpenGL 4.0 compatibility contexts.
  In that configuration Zink submits the outline and fill as two instances
  of one indexed draw. The index buffer contains both windings of each
  triangle. The fragment shader keeps front faces for the enlarged outline
  and back faces for the fill, using separate stencil references. Both
  instances therefore cover both sides of the original mesh. Culling must
  stay disabled. The fill instance draws last. Look for
  `GPU player stencil, instanced outline and fill` in the log.
  Set `ATW_INSTANCED_MASK=0` to restore the two GPU draws on restart.
  The lab comparison always keeps the reference draw unmodified.
  Injected modifications to standard rendering methods need their own visual
  checks. Set the override to zero and restart to disable batching.
- To compare masks in a disposable singleplayer copy, enable batching,
  `ATW_LAB_DISPOSABLE=1` and `ATW_LAB_COMPARE_STENCIL=1` together.
  The first 32 batched stencils are read back, cleared and replaced with
  the original draw. The `Stencil comparison` log reports nonzero pixels
  and unequal stencil values across the sample. A mismatch, unreadable
  buffer or empty sample keeps the original path for that offline run.
  Use separate launches without readback for timing.
- Prepares a packed depth-stencil renderbuffer for Minecraft's framebuffer if
  no stencil bits are available.
- Uses a stencil mask so each screen pixel of the hidden silhouette is colored
  once. This prevents darker patches where 3D model faces overlap.
- Uses two stencil refs:
  - `FILL_STENCIL_REF`: normal flat fill.
  - `OUTLINE_STENCIL_REF`: slightly enlarged silhouette used only for the
    darker outline ring.
- Has a direct-render fallback for systems where stencil setup fails.
- Captures and restores GL state after the overlay pass so later nametag and
  entity rendering do not inherit texture, alpha, blend, stencil, depth, or
  color-mask state.

Color lookup order:

1. `ScorePlayerTeam.formatPlayerName(team, player.getName())`.
2. Scoreboard team prefix via `getColorPrefix()`.
3. Scoreboard team suffix via `getColorSuffix()`.
4. Scoreboard team `getChatFormat()`.
5. Player formatted display name.
6. Light gray fallback.

Cache just the resulting color by player identity between client ticks.
Clear before building the next tick's snapshots, including on disconnect.

Minecraft formatting color codes are resolved through
`Minecraft.fontRendererObj.colorCode`, then brightened slightly so dark team
colors remain visible through walls.

## Player skins and nametags

Zink defaults to `ATW_GPU_BODY=1`. For compatible remote adults, the vertex
shader transforms a static regular or slim mesh with the current pose and
evaluates Minecraft's two directional lights. The existing texture combiners,
lightmap, depth, fog and alpha tests remain active. The renderer checks mutable
UVs and position references before reuse. Modified geometry, per-part textures,
custom scales, model updaters, sprites and external programs fall back to the
original group. Armor, held items and Lunar layer callbacks stay in place.

`ATW_JOIN_SKIN=0` separates the seven body and five wear parts. Joining requires
both adult methods to match the expected transforms and callback order. Only
the direct super call can report a successful draw to the outer method.
`ATW_GPU_BODY=0` restores Lunar's textured draws. The older CPU stream remains
opt-in with `ATW_BODY_BATCH=1`. Non-Zink launches keep the original defaults.

The stencil resolve draws the outline and fill with opposite windings and
independent stencil references. On Zink, a vertex shader generates both
rectangles as a single strip in eye space. The fixed-function fragment
stage still applies the lightmap, alpha test and blending. Look for
`GPU stencil color resolve` in the log. The shader requires OpenGL 4.0
compatibility, the default active texture unit, no display-list recording
and no bound program pipeline. Unsupported states use the original pair
of immediate-mode quads. A shader failure keeps that path for the current
context. Set `ATW_SHADER_RESOLVE=0` before launch to use the quads.
Clipped bounds or an unsupported camera use the original two separate
covers. Set `ATW_DUAL_RESOLVE=0` to force that fallback.

Zink enables width reuse at Lunar's Adventure label call. Override it with
`ATW_NAME_WIDTH=0` or `1` before starting the game.
Only immutable text components with equal content and style, the same
font object and the same client tick may hit. Font reloads, Unicode and
bidirectional mode changes clear the 512 slots. A missing or ambiguous
call site leaves Lunar in control. Label visibility, position, score,
color and both draw passes are still evaluated live.

The independent `ATW_FAST_LABELS` switch defaults on for Zink. It caches only
formatted text from equal immutable Adventure components and clears the table
on world unload. A direct background quad requires a recognized Lunar layout,
an idle untranslated buffer and no shader program. Unsupported cases keep
the corresponding original call.

Lunar asks for a second display component only to check if the player's
name is empty. On Zink, `ATW_FAST_LABEL_ROOT` checks the live team-formatted
name directly for standard remote players. The hook must recognize the
display method, both client subclasses and the exact use of the result.
Empty names, custom teams or incompatible code keep the original check.
The visible label, scoreboard and badge still use Lunar's live data.
Look for `Using live team text for Lunar label root` in the log.
Use `ATW_FAST_LABEL_ROOT=0` to turn off just this shortcut.

Zink also reuses Lunar's first conversion to an immutable Adventure text
component before label events. The 512-slot cache requires the same world,
local and remote ticks, player object, UUID, name, team-formatted text and
hover type. World unload releases the references. Unsupported display or
hover methods keep Lunar's conversion. Events and both text draws still run.
Look for `Reusing Lunar label bridge` or set `ATW_CACHE_LABEL_BRIDGE=0`
to disable reuse. With `ATW_LAB_DISPOSABLE=1` and `ATW_LAB_VERIFY_BRIDGE=1`,
the original conversion runs on every hit for comparison. A mismatch
disables the cache for the session.

See the [player rendering measurements](../../../docs/archive/research/PLAYER_RENDERING_360.md).

## Optional terrain experiment

`ATW_FAST_TERRAIN=1` allows an early rejection of an already visited
OptiFine chunk before computing neighbor distance. Both the frame marker
setter and the traversal bytecode must match. This stays off by default
pending an isolated timing comparison. Render distance is unchanged.

## Minimap Renderer Design

The minimap is a lightweight HUD overlay, not a persistent world map.
Terrain, light, projection, markers and the shader text are in `map/`, which
knows no Minecraft class and also serves the newer versions. `render/` reads
1.8.9's chunks (`LoadedGround`), keeps the textures and issues the GL calls.

Behavior goals:

- Wrap the unique 1.8.9 `EntityRenderer.updateCameraAndRender(FJ)V` call in
  `Minecraft.runGameLoop`. Suppress `RenderGameOverlayEvent.Post` for the
  map before the first cached HUD update. Draw the map once after the camera
  pass while the game framebuffer is bound, restoring the projection, modelview,
  viewport and attribute state. Retain the HUD event fallback when the hook
  is missing, ambiguous or disabled. The overlay skips menus except chat.
- Subscribe `PlayerMinimapRenderer.onTick` to `TickEvent.Post` for snapshots,
  adaptive zoom and terrain work. Skip drawing across world changes until the
  first snapshot for the new world is ready.
- Use a fixed top-left square, 128 by 128 pixels, with a 10 pixel screen margin.
- Press `M` during gameplay to toggle a centered circular expanded map up to 252
  HUD pixels wide. Keyboard events ignore repeats and are disabled while a GUI
  screen is open, so typing in chat does not toggle it. Keep `/atwoverlay
  bigmap` and `/togglebigmap` as fallbacks for Lunar key conflicts.
- Manual zoom uses the active map's own step between 0.5 and 1.5 blocks per
  pixel for the corner map or 0.5 and 2.0 for the expanded map. Keep the
  existing terrain caches and sampling budgets unchanged.
- BedWars incoming-base alerts should not write per-alert chat messages. Display
  them through title/subtitle UI, with the main title colored using the incoming
  player's resolved BedWars team color.
- Show only loaded `EntityPlayer` instances within 25 horizontal blocks.
- Show loaded `EntityFireball` projectiles on the minimap as small directional
  fireball markers. This is loaded-client-entity display only; do not predict
  unseen projectiles or request server data.
- Exclude self, dead players, player NPCs, and players outside the radius.
  Loaded invisible entities that pass the real-player classifier remain visible
  on the minimap and participate in adaptive zoom.
- Adaptive normal-map zoom uses loaded real players within 28 blocks: no nearby
  players keeps 1.5 blocks per pixel, one or two uses 1.0, and three or more
  uses 0.75. Zoom-out uses the wider 36-block boundary and a two-second delay.
- During a confirmed active BedWars game, same-team players remain visible but
  do not count toward adaptive zoom. Determine team identity from the formatting
  color at each player's name; unknown teams must still count.
- Use heading-up orientation: the local player's current yaw rotates the plotted
  player deltas so players in front appear toward the top of the square.
- Draw a center arrow in the middle of the map to indicate the local player.
- Draw player markers as skin-head squares with borders using the same team
  colors that previously filled the dots.
- Keep the team border tight around the head, with a thin black outline.
  Use interpolated feet Y for the height arrow on both maps. Anchor it
  directly to the head. Leave out numeric labels.
  Vertical distance must not remove a player from the minimap;
  player range checks are horizontal X/Z only. If a marker player's interpolated
  Y position is below 0, keep the marker visible but draw its border and height
  arrow in neutral gray to signal that player is voiding.
- Draw a projected terrain sample under the markers using already-loaded
  block states only, with zoom controlled by the normal/adaptive/expanded map settings below.
- Use `OverlayColorResolver.colorFor(player)` so Bedwars/team colors match the
  chams overlay.
- Do not request, infer, or display players that are not already loaded by the
  client.

Rendering details:

- Use HUD-space 2D primitives only; do not use world render state or terrain
  rendering.
- Read `Minecraft.timer.renderPartialTicks` once per HUD draw, with the Weave
  event fraction as a fallback. Use it for all positions and match the live
  render-view entity yaw calculation in 1.8.9's `EntityRenderer.orientCamera`.
  `Entity.setAngles` applies mouse motion to both yaw endpoints before world
  rendering, including when RawInput supplies the deltas. A minimap tick
  predictor or low-pass filter would introduce a second, delayed heading.
- Share one sine/cosine pair across terrain UVs, base zones, markers and
  projectile directions. The front-facing third-person view adds 180 degrees.
  All expanded circles reuse the same closed unit ring.
- Use float-coordinate GL primitives for minimap markers and the center arrow.
  Avoid `Gui.drawRect` for moving markers because it rounds to integer pixels
  and makes interpolated player movement look tick-snapped.
- Build minimap player marker snapshots from loaded entities on client ticks.
  Cache the real-player filter result, team color, invisibility state, and skin
  texture id there; the HUD render path should only interpolate and draw those
  snapshots.
- Build fireball projectile snapshots on client ticks from `loadedEntityList`
  `EntityFireball` instances. Keep rendering texture-free HUD geometry and
  reuse the minimap marker radius check so projectile work stays bounded.
- Draw player heads by binding the `NetworkPlayerInfo` skin texture and sampling
  the vanilla 8 by 8 face and hat-layer regions. Fall back to a team-colored
  square if no skin texture is available.
  For 8–255 markers on GL 3.0+, copy changed 64×64 skins' two regions into
  a 128 KiB atlas. Copy at most eight slots per draw and restore the original
  read framebuffer. Keep the direct path until ready, for other skin sizes
  and for incompatible drivers. Reset slots on world or resource changes.
  Emit heads, hats, borders, arrows and glows in marker order in one batch.
  Set `-Datwoverlay.headAtlas=false` to force direct draws.
- Draw terrain from separate normal and expanded world-oriented ring textures.
  Terrain discovery runs from `TickEvent.Post` under a 0.5 ms sampling budget;
  only the active map mode gets the full sample/upload path on each tick, and
  the HUD render path only rotates/draws the cached texture. During BedWars,
  once base/game state is known, the inactive expanded terrain cache may receive
  a small opportunistic background prewarm slice while the normal map is active.
  Air columns render as void, unloaded columns use a dark placeholder, and
  water/foliage/grass use biome color multipliers.
- Let active terrain caches adapt their sampling cap when idle. They should
  sample at full speed while the player moves, terrain samples change, uploads
  are pending, or queued refresh work remains; after quiet ticks they may back
  off to smaller maintenance passes and expose that state in the perf counters.
- A map in view with more than two ticks' worth of places waiting may spend up
  to 2 ms and 8192 samples per tick until it has caught up. Filling anew takes
  every second sample in both directions first, from the player outwards, and
  shows it for its three neighbors as well; the rest follows. Measured at the
  first opening of the big map with nothing prepared: it looks whole after
  0.65 s on 1.8.9 and 1.05 s on 26.4.1, and is exact after 1.65 s and 2.9 s.
  `-Datw.map.trace=true` logs it.
- While it catches up, send only every fourth tick, and more than 4096 changes
  as one whole picture. On 1.8.9 each piece sent can wait for the graphics
  card for the length of a frame, and many pieces add up to a hitch.
- Chunks that arrive late go before everything that waits, the nearest first.
- Once the small map is whole, prewarm the big one, in every game.
  Keep expanded-map prewarm strictly bounded and opportunistic: it should run
  only when the active terrain tick has headroom, use a much smaller sample cap
  and time budget than the visible map, and expose `prewarm*`/`expandedWarm`
  counters for A/B testing.
- Classic terrain uses the original east/south relief. Diorama reads one
  cached sample north and west for corners. Shadows run from west to east:
  each sample keeps the height its shadow reaches, which is its western
  neighbor's surface or shadow, whichever is higher, minus 14/16 block per
  block. One comparison per sample gives shadows of any length. They stop at
  void, unloaded or invalid neighbors to keep thin bridges clear. When a
  caster changes, pass the shadow on east for as long as it differs.
  This lighting stays fixed in world space as the terrain texture turns.
- Store the surface's level (its height above the world's floor plus one, 2
  to 511) in both ring textures: the upper eight bits in alpha, the lowest in
  blue, which covers worlds from -64 to 320. Alpha zero indicates void or
  unloaded terrain. Classic restores constant opacity with the
  texture combiner. Diorama clips each ray to the populated cache square
  before sampling the repeating texture. Its 276-cell traversal bound covers
  the full diagonal height span at the finest terrain resolution. Shade
  the nearest visible wall. Restore the
  previous program explicitly. No additional terrain draws or uploads are
  required for a turn. Height-only changes now dirty the affected texel.
- Diorama tracks the first two runs of non-air blocks in the winning
  column of each footprint. Find each bottom in the loaded 1.8.9 section
  arrays and skip empty sections while looking for the lower surface.
  Rays below either run keep moving through open air. A third surface
  below the second gap is outside this representation. Track the lowest
  nonzero bottom in the ray bounds. Buildings keep their full height.
- Use adjacent texels in a 512 by 256 underside texture. The first stores
  the deck's thickness in red, the gap to the floor in alpha (zero for void)
  and floor color in green and blue as RGB565. The second stores the floor's
  thickness in alpha and a wall color sampled up to two blocks beneath the
  cap in RGB. All three end at 255 blocks.
  Side hits more than one block down read both texels and darken with
  depth. Top faces still read only the main texture. Dirty rectangles
  cover both halves of changed pairs in one upload. The draw uses the
  same two texture units and one pass. The HUD guard restores unit 1.
- Use the same MapProjection for terrain, heads, fireballs and base rings.
  Project every block at the same vertical scale relative to interpolated
  player feet, even when a roof extends beyond the HUD frame.
  Track occupied heights per ring as texels change so rays skip empty sky.
  Keep horizontal detection ranges and pin projected edge markers to the
  frame. On shader failure both terrain and markers must stay flat.
- Changing `mapstyle` schedules both texture caches for recoloring in physical
  ring order. Each pass uses at most twice the sample cap in cached pixels
  and checks a quarter of the remaining sampling budget every 32 pixels.
  Let pending recoloring prevent idle backoff. Clear the cursor when
  initializing a new world.
- Keep terrain generation block/sample-aligned so it behaves like a vanilla map
  pixel raster. Rotation is applied through texture coordinates over the cached
  world texture, while the HUD quad stays axis-aligned.
- The default terrain zoom is moderately pulled back: one minimap pixel samples
  1.5 world blocks, preserving crisp nearest-neighbor pixels while showing more
  surrounding terrain. Because narrow BedWars bridges can be only one block
  wide, each terrain pixel samples the small world-block footprint it represents
  and chooses the highest visible loaded block in that footprint instead of
  sampling only the center column.
- Expanded mode uses 2.0 world blocks per HUD pixel and a circular terrain
  viewport so the existing 256 by 256 backing texture can cover a much wider
  area without exposing square texture corners during rotation. Switching modes
  wakes that mode's terrain cache so it can catch up under the normal sampling
  budget; BedWars prewarm may already have that cache mostly ready before the
  user presses `M`. Camera rotation changes UVs and the viewing direction.
- Anchor the terrain texture to minimap sample coordinates, not whole Minecraft
  block coordinates. With non-integer zoom, block-centered anchoring causes the
  raster phase to alternate as the player crosses block boundaries.
- Use chunk heightmaps and direct `ExtendedBlockStorage` access. Classic
  and outdoor Diorama use the highest surface regardless of player elevation.
  Once per Diorama tick, check the loaded column above the player's head
  for any non-air block. Under cover, sample up to floor(feet) + 1 within
  roughly 10 blocks and keep foreground walls from obscuring the opening.
  Refresh affected cells in each cache within its usual sampling budget.
  Restore the previous footprint as the player moves or returns to open sky.
- Keep terrain in repeat-wrapped 256 by 256 circular buffers. Movement reuses
  overlapping pixels and samples only newly exposed rows/columns. Upload only
  dirty rectangles with `TextureUtil.uploadTextureSub`; do not shift CPU buffers
  or upload the full texture during normal play.
- Include up to three adjacent cached pixels in a new strip's dirty rectangle
  so breaks in a shadow don't each require an upload. For edits to an existing
  sample and style changes, mark only pixels whose color changed.
- Log a `[Minimap Perf]` summary roughly every 10 seconds while the minimap is
  visible. Keep this aggregation low-overhead and use it to catch regressions in
  average or worst-case HUD/terrain update time.
- `/atwoverlay perf` prints both render-side and terrain-side profiler lines.
  Use `/atwoverlay perfreset` before comparing minimap on/off or terrain
  on/off runs so frame gaps, player-list churn, marker range entries/exits,
  marker cost, fireball/projectile scans, GC/memory movement, terrain ticks,
  upload rectangles, and full uploads are measured over the same kind of
  movement. Terrain perf should also expose changed sample count,
  current/average sample cap, idle tier, expanded prewarm cost, and whether the
  expanded cache is warm so standstill backoff and `M`-map readiness are visible
  during testing.
- Surface detection checks the normal heightmap first. Near-player columns that
  still look empty may do a Y-independent top-section repair scan, which catches
  fresh player-placed bridge blocks over void even if the client heightmap has
  not immediately promoted that column.
- Keep the minimap frame axis-aligned. Do not rotate the terrain quad itself;
  rotate the texture coordinates over a larger backing texture so the terrain
  rotates inside the square without exposing a rotated square edge.
- Keep time-based smoothing confined to adaptive zoom.
- Do not add delayed low-pass smoothing for markers by default. It can hide
  pixel-snapping but makes markers feel like they update below the game's frame
  rate.
- Guard texture, depth, alpha, blend, depth-mask, matrix, and color state with
  raw OpenGL attribute/matrix stacks so the minimap does not affect later HUD
  rendering. Keep all HUD state mutations inside that guard as raw OpenGL calls;
  mixing them with `GlStateManager` would desynchronize Minecraft's cached
  state.
- Reuse chunk loaded checks and references within each terrain pixel's small
  footprint. Resolve color only for the highest column, keeping the first
  column on ties. Do not retain chunk references across pixels, ticks, or worlds.
- Keep terrain sampling local to blocks the client already has loaded. Do not
  request, infer, or cache hidden world data.
