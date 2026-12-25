# Shared renderer code

Java 8 sources in [src/main/java/com/atw/fast](src/main/java/com/atw/fast) compile into Render Boost and every modern jar.
Use only Java types here. Weave and Fabric adapters read game objects on the render thread. Keep player and name code in
`crowd`, HUD in `hud`, terrain in `terrain` and particles in `particles`. The version and driver [matrix](../docs/research/renderer-field.md#parts-by-family) lists the controls.

**Two mods of 1.8.9 carry these classes**, Render Boost and Overlay, and the game takes them from whichever it loads first. So build and install both from the same source. Whoever adds a method catches
`LinkageError` where it is first used, and goes the old way.

## Straight to Metal

On the Mac our own library can draw 1.8.9 instead of Apple's OpenGL ([atwgl](../src/mac/atwgl/README.md)). [Handed](src/main/java/com/atw/fast/Handed.java) gives it a whole batch in one call beside
OpenGL: a list of draws and the records they read.

1. `make` once for each way of drawing: two functions of a Metal text and their state, with OpenGL's own numbers. The library builds them beside the game. Without it the number is 0.
2. Each frame `begin`, then the records (`put`, `room`, `parameters`) and the draws in their order. Buffers and textures go by their names in OpenGL.
3. `send`. On false nothing was drawn, so draw with OpenGL in the same frame. On true skip exactly that. Target, viewport, matrices, fog and lamps are what OpenGL has at that moment, and stay as they are.

The bytes of the list are a contract with `gl.mm`: [HandedTest](src/test/java/com/atw/fast/HandedTest.java) holds them. The library takes a list it cannot read for a fault, and the next start draws with Apple's OpenGL.
The crowd's functions are in [CrowdMetal](src/main/java/com/atw/fast/crowd/CrowdMetal.java). Whoever changes a shader of `BoxShader`, `ThingShader` or `LabelShader` changes them there too.
How somebody stands is worked out in three places that have to say the same: [Pose](src/main/java/com/atw/fast/crowd/Pose.java), `person` in `CrowdMetal` and `read` in `BoxShader`.
