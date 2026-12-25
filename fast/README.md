# Shared renderer code

Java 8 sources in [src/main/java/com/atw/fast](src/main/java/com/atw/fast) compile into Render Boost and every modern jar.
Use only Java types here. Weave and Fabric adapters read game objects on the render thread. Keep player and name code in
`crowd`, HUD in `hud`, terrain in `terrain` and particles in `particles`. The version and driver [matrix](../docs/research/renderer-field.md#parts-by-family) lists the controls.

**Two mods of 1.8.9 carry these classes**, Render Boost and Overlay, and the game takes them from whichever it loads first. So build and install both from the same source. Whoever adds a method catches
`LinkageError` where it is first used, and goes the old way.

## Contract

1. Prepare a reusable [Batch](src/main/java/com/atw/fast/Batch.java) in pass order. Reset between uses. Choose a versioned layout with a documented stride.
   Supply a direct native-order buffer. Offset and length are bytes from index zero, count is vertices or instances as the layout specifies.
   The producer owns storage through the return of the call. Matrices are column-major, camera-relative, with GL clip conventions.
2. Call `batch.submit(backend, enabled, shaderPack)` immediately before the original draw. Each part owns its switch.
   On false, issue the original draw unchanged. On true, skip exactly that draw. Packs use the existing path.
3. [RenderBackend](src/main/java/com/atw/fast/RenderBackend.java) owns the current draw framebuffer (including Lunar's offscreen HUD), shared depth, viewport and scissor.
   Reject unrecognized state before any side effect. Restore state before returning. Never keep a pointer into a batch or queue an extra frame.
   A partial draw followed by failure must fail the trial. Replaying it would blend twice.
4. ID zero is transient. For a cached mesh or glyph assign a unique nonzero id per device. Change its revision when content changes.
   Call `release(id)` when the resource dies. Texture names may be reused, so track generations independently for the atlas and lightmap.
   Release everything on device loss. Never pass GL names directly to Metal or Vulkan without a resource mapping.

`HUD_QUADS_V1` uses four 20-byte corners per quad. Each has float x,y in interface pixels, float u,v, then four RGBA bytes.
The atlas is RGBA8 with nearest filtering. No fog, lighting, culling or depth. Alpha must exceed 0.1. Default separate blend factors are
770/771/1/0. Crosshair blending requires explicit driver support for 775/769. The map ground keeps its two-texture shader.

The interface is inert until an adapter supplies a backend. Check the contract with Java assertions enabled in
[BatchTest](src/test/java/com/atw/fast/BatchTest.java).
