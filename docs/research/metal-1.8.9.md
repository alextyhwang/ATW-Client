# Real Metal for 1.8.9

**What came of it: way B, our own library, draws the whole game since December 25, 2026.** How it works is in [its guide](../../src/mac/atwgl/README.md). The rest of this page is how it was found and which ways were left.

A plan. 1.8.9 on the Mac draws with Apple's OpenGL 2.1, which macOS itself turns into Metal ("2.1 Metal" in F3). That is no Metal renderer: the game still speaks the OpenGL of 2006,
call by call, on one thread. The newer versions show what is possible: 26.4.1 reached 847 FPS with Metal and 438 with Apple's OpenGL ([Metal](../METAL.md#measure)).

## What it can bring

Since December 24, 2026 1.8.9 draws 210 FPS with 40 players in the sharp picture, where it had 80 ([how](../PERFORMANCE.md#189-on-the-mac)). The built-in screen shows 120. So Metal is no rescue any more. It is for full
lobbies and fights, where the slowest frames count (1% low 110 today), for less heat and battery, for the time from a click to the picture, and for the day Apple takes OpenGL away. The measurements also say where the
time goes: four times the pixels cost 2 %, so the graphics chip is nearly idle, and the game's thread is busy making calls. Metal helps as far as it makes those cheaper.

## What draws today

Counted in the finished classes of Minecraft, OptiFine and Lunar and in our mods: **225 OpenGL functions, called from 144 classes** (about 40 of Minecraft, 38 of Lunar, 25 of OptiFine, 23 of ours).

| Part | Functions | Classes | What it means for Metal |
| --- | --- | --- | --- |
| Fixed function: matrices, `glBegin`, light, fog, alpha test, two textures | 57 | 74 | Metal has none of it. One shader has to do it all, with a small set of variants |
| Display lists | 5 | 13 | Player models, items, sky, letters. Become vertex buffers made once |
| Buffers and arrays | 18 | 18 | Ground (28 bytes a corner), and everything the `Tessellator` draws. Goes over almost as it is |
| Shaders (GLSL 1.20) | 54 | 20 | Lunar's rounded shapes and blur, Minecraft's effects, shader packs, our player paths |
| Framebuffers | 23 | 5 | The game's own picture, outlines with a stencil, the map |
| Questions such as `glGetInteger` | 18 | 40 | Have to be answered from memory, never by waiting |
| Textures | 14 | 42 | As they are; Metal wants BGRA and its own mipmaps |
| Everything else: blending, depth, stencil, scissor | 36 | | One state object per combination |

Nobody but LWJGL talks to OpenGL. **So the place to cut is below LWJGL, not in the game:** whoever answers these 225 functions replaces OpenGL for Minecraft, OptiFine, Lunar and our mods at once, and no class of the
game changes. Changing the 144 classes instead would mean doing Lunar's again with each of its builds.

LWJGL 2 looks its functions up by name in Apple's OpenGL framework (`extgl_GetProcAddress`), and it makes its window with an `NSOpenGLContext`. These two places decide. Our library `src/mac/scroll.mm` already reaches
that window.

## What exists

| What | Licence | What is known | For us |
| --- | --- | --- | --- |
| [gl4es](https://github.com/ptitSeb/gl4es): OpenGL 2.1 with lists and fixed function on OpenGL ES 2 | MIT | Minecraft on phones runs on it, 1.8.9 too ([Amethyst](https://github.com/AngelAuraMC/Amethyst-iOS)). Joins small draws. Its own list of gaps: no reading of the stencil, crude conversion of shaders | The upper half |
| [ANGLE](https://github.com/google/angle): OpenGL ES 2 and 3 on Metal | BSD | "complete" on macOS; Chrome draws with it | The lower half |
| [Lazarus](https://lazarus.trq.lol/docs/core-renderer.html): Java that answers the old calls with OpenGL 4.1, for Forge 1.8.9 | LGPL-3.0 | Its own numbers on an M2 with OptiFine: 223 to 528 FPS, still with Apple's OpenGL. Needs LWJGL 3 | Proof that the calls themselves cost half of the time. A list of what is needed |
| Mesa: [Zink](https://docs.mesa3d.org/drivers/zink.html) on [KosmicKrisp](https://docs.mesa3d.org/drivers/kosmickrisp.html), Vulkan on Metal 4 | MIT | Needs macOS 26. Mesa calls Zink on macOS "experimental with very limited capabilities", windows need [changes to Mesa](https://gist.github.com/davidmueller13/0712df2419818eb41140c8e8e3508ee1). There: 70 FPS and wrong pictures. We measured 30 to 60 % of Apple's OpenGL on 1.21.11 | Not now. Three translations in a row |
| [WineMetalGL](https://github.com/metalsharp/WineMetalGL) 4.9.1: OpenGL 1.0 to 4.6 on Metal, with lists and fixed function | LGPL-3.0 | One translator instead of two. We built it and drew 2,000 lists with light, fog and GLSL 1.20 into memory: the same picture, but its calls took 4.8 ms where Apple's took 1.6 ([trial](shaders-everywhere.md#what-the-trials-showed)). No window part for LWJGL 2 | Instead of gl4es and ANGLE in way A, if its lists get cheaper |
| MoltenVK | Apache-2.0 | [Khronos no longer maintains it](https://www.vulkan.org/porting) | No |
| Pure Metal and the others for 26.x | several | Built on the renderer Minecraft has had since 26.x | Ideas only |

## Private Metal experiment

On macOS 26 and Apple silicon the first candidate is now [metalgldrv](https://github.com/bomberfish/metalgldrv/tree/d012bd06ea0965faeddf42e220e9a0a27b86a5a6) (MIT).
Its CGL and Cocoa hooks let LWJGL 2, OptiFine and Lunar keep their window and shader programs. [metal189](https://github.com/bomberfish/metal189/tree/745930f43b9c1fc1138a5bac6cac0f33dc8a34c5)
(Apache-2.0) replaces the Forge renderer and disables itself alongside OptiFine. Its terrain, batch and presentation code are candidates for native draws. Its FPS on other computers
does not measure this client.

Use an isolated offline test package and an empty private output directory outside the repository. With a local checkout of the pinned driver, CMake, Ninja, the macOS 26 SDK and JDK 17,
run `nice -n 19 python3 src/mac/metal189/build.py DRIVER OUT`. The [builder](../../src/mac/metal189/build.py) applies the [compatibility changes](../../src/mac/metal189/compat.patch)
in a disposable clone. Keep the [licence](../../src/mac/metal189/LICENSE.metalgldrv) with the driver. No build product is part of the launcher.

Add `-javaagent:OUT/bridge.jar` before Weave. Apple OpenGL is the default. For the Metal trial set `METALGLDRV_CONF=none` and use
`-Datw.gl=metal -Dmetalgldrv.version_string=2.1 -Dmetalgldrv.glsl_version_string=1.20` to stay on the legacy array path. A failed start leaves
`OUT/.metal-before-menu`. The next launch uses Apple until the tester removes that file. A completed title draw clears it.

For recording on either driver add `-Datw.gl.record=PRIVATE_PATH.gz`. This records the calls from process start and marks swaps. It slows the game.
Keep captures private, including shader sources, textures and buffers. Check the log for missing input and unresolved capture coverage. A lookup alone does not mean the game called the function.
The recorder handles the legacy path, including saved client arrays, with no guarantee for an arbitrary mod. Keep it out of FPS runs.

### Replaying a frame

Only use trusted captures from this build. On the Mac run the following from the private output directory. Each program creates a CGL context in memory.
The width and height are framebuffer pixels, and frame 0 ends with the first swap. With only the driver argument, replay runs a small display list test.

```sh
export METALGLDRV_CONF=none
nice -n 19 ./replay apple PRIVATE.gz FRAME WIDTH HEIGHT apple.ppm
nice -n 19 ./replay ./libmetalgldrv.dylib PRIVATE.gz FRAME WIDTH HEIGHT metal.ppm
```

Replay starts from the beginning, remaps names and uniform locations, and uses a color and depth/stencil framebuffer for the window.
It saves the first full-size game readback in the requested frame, otherwise the final bound framebuffer. Set `ATW_REPLAY_PICTURES=1` to save earlier full-size
readbacks alongside it. Use [compare.py](../../src/mac/metal189/compare.py) with Pillow, first on the game's PNG and Apple replay, then on the two replays.
Pass `--diff FILE.png` for a sixfold brighter picture of the difference. Inspect it for missing features even if the average error is small.

An optional final integer repeats the prepared frame after 24 warmups. Choose a stable frame without object allocation or deletion.
Each `calls` line gives nanoseconds to issue calls and total through `glFinish`. The separate `gpu` pass uses elapsed queries.
Each `profile` line gives a function, calls per frame and mean total nanoseconds per frame under instrumentation. These trials exclude
decompression, translation of object names, screenshot readbacks, presentation, Java and ticks. They cannot predict game FPS.

The compatibility driver updates model-view and projection on each draw. Other fixed uniforms come from texture matrices, lighting,
fog and related state. A byte comparison against the last inputs for that linked program skips rebuilding them when unchanged.
Re-linking or a different uniform version invalidates the cache. The [timings](../SPEED_LOG.md#legacy-metal-driver) still favor Apple.

### Finding the cost of a pass

With a repeat count, `ATW_REPLAY_STREAM=1` runs back to back with at most three unfinished frames and one final wait.
`stream` gives total wall nanoseconds divided by frame count. `issue` includes any waiting in the calls. GPU elapsed queries run separately and
can change scheduling. `ATW_REPLAY_HALF=1` halves both dimensions of screen-sized targets and viewport for diagnosis. Shader inputs stay unchanged.

`ATW_REPLAY_DUMP=1` lists one-based call numbers with pointer arguments hidden. Use these numbers only with that exact frame and build.
Set `ATW_REPLAY_CASES` to the path of a private text file, one trial per line. A label alone runs the whole frame. Follow the label with pairs of
inclusive first and last call numbers to omit complete sections. Keep matrix stacks balanced and restore necessary state. The special label
`merged` copies visible region vertices into one static buffer per layer in draw order, baking translations at preparation time.
`one` forces them into a single draw with the first layer's state, losing correct blending and alpha test. Both exclude rebuilding the buffers.
These are counterfactuals. Output pictures come from the original frame before timing. No game or shipping renderer uses these omissions.

### Native body test

Choose a stable frame with the 36-byte skinned body vertices, two directional lights and a common lightmap.
From the build directory, run

```sh
ATW_NATIVE_BODIES=body.metal nice -n 19 ./replay apple PRIVATE.gz FRAME WIDTH HEIGHT bodies.ppm 1000
python3 /path/to/compare.py bodies.ppm bodies.ppm.metal.ppm --diff bodies-diff.png
```

[The extractor](../../src/mac/metal189/crowd.inc) reads meshes, skins, lightmap, matrices, poses and depth bias
from the recorded game through Apple GL. It clears the target and draws just the original body calls for the control.
The second image comes from [Metal](../../src/mac/metal189/native.mm) with one indexed draw, a skin texture array,
the original two mesh variants and [pose evaluation on the GPU](../../src/mac/metal189/body.metal).
Use an unhurt crowd without fog. This path assumes the regular body shader, common blend state and no shader pack.

The timed loop alternates two shared pose buffers. `issue` includes copying poses, encoding and committing.
`gpu` is the command buffer's end time minus its start time. `stream` includes waiting for both frames to finish.
All three are in nanoseconds. Extraction, initial uploads, shader compilation and readback happen outside timing.
The [result](../SPEED_LOG.md#native-metal) excludes ground, gear, names, outlines, hand, HUD and presentation.

### Native terrain inside the driver

With the private Metal launch above, set `ATW_METAL_REGIONS=1` in the game environment. The same variable
works in driver replay. Look for `ATW native regions active` in the driver log. Without it the normal driver draws.
The [state check](../../src/mac/metal189/region_state.inc) accepts legacy GL quads over the original 28-byte
OptiFine region buffers, with two modulating textures, no fog or lighting, and no custom program.
[The encoder](../../src/mac/metal189/regions.inc) uses the driver's own textures, sampler views, VBO addresses,
current render encoder, attachments, scissor, viewport and dynamic state. It retains the original range order,
including translucent terrain. Resource use is marked against the driver's command serial.
Other draws still go through GL. The switch leaves the game's Java submissions unchanged.

The driver ordinarily presents with display sync even with vsync off in game. Its explicit
`METALGLDRV_SWAP_INTERVAL=0` override is for measurement only. The driver warns of tearing and out-of-order
presentation. See [the measurements](../SPEED_LOG.md#native-metal).

### Native crowd hand-off

Set `-Datw.crowd.backend=com.atw.metal.MetalBackend` for the private bridge build. The bridge exposes the direct
`ByteBuffer` header and record buffer to the driver through a small JNI predicate. A rejected batch returns before
the driver changes encoder state, so the mod continues with its OpenGL path in the same frame.

The current driver accepts only the BODIES layout. It copies the 76-byte records into upload memory and draws all
unit-cube faces as one instanced Metal draw. Body matrices, texture atlas, lightmap, lamps, fog and the alpha,
blend and depth state come from the hand-off. It uses the existing driver framebuffer, depth attachment and
render encoder. The driver's argument table is restored after the native draw. This is an experiment and does not
yet accept FILLS, EDGES, GLYPHS or LABELS.

The body shader applies byte 59 as the per-plane turn offset. It preserves the turn needed where armor parts share
a plane. It accepts the atlas's current GL texture and sampler views. A depth sample for hidden colors requires a
depth attachment usable as a shader read. If a framebuffer or texture lacks that usage, the batch is rejected before
drawing.

In a game the picture is wrong: torn bodies, holes in the ground. It is not mended, because [the numbers](../SPEED_LOG.md#one-metal-pass) say that a
hybrid inside this driver loses even if its crowd costs nothing.

### Native scene replay

Use the unhurt crowd recording with Render Regions, normal body and stencil shaders, ATW's angled map and
the stock trail and copy passes. From the build directory run

```sh
ATW_NATIVE_SCENE=scene.metal nice -n 19 ./replay apple PRIVATE.gz FRAME WIDTH HEIGHT apple.ppm 300
python3 /path/to/compare.py apple.ppm apple.ppm.metal.ppm --diff scene-diff.png
```

One repeat just saves the pair. `ATW_SCENE_END` stops after a one-based GL call number. Choose a point outside
a primitive with the intended framebuffer bound. Also compare before the trail pass. Its previous frame can
hide missing geometry. Use `ATW_REPLAY_DUMP` in a separate ordinary replay to locate that boundary.

During preparation [the adapter](../../src/mac/metal189/extract.inc) reads the original arrays while lists compile,
then records the matrices and render state at each call. It gathers 28-byte region vertices in draw order and adds
a 4-byte index into the frame's state array. It reads textures once, including the previous frame's feedback.
Textures already drawn in this frame come from Metal. The [scene](../../src/mac/metal189/scene.h) holds plain data.
[The encoder](../../src/mac/metal189/scene.mm) only uses Metal. It caches pipelines, depth/stencil and sampler states,
alternates two shared buffers for uniforms and poses, and keeps the original order for stencil masks, bodies, equipment,
labels, translucency and the hand. The build adapts [the shared map](../../weave-mods/optimal-zone/src/main/resources/atw-overlay/diorama.glsl)
for [the Metal shaders](../../src/mac/metal189/scene.metal). Compilation uses the system's runtime compiler.

The first Metal frame supplies the picture, before the warmups change feedback history. Timing uses the same
fields as the body test. The [trial](../SPEED_LOG.md#native-metal) covers drawing a prepared frame.
GL extraction, mesh building, buffer and texture updates from the game, Java, input and display are outside it.
The adapter supports the layouts and state combinations in this recording. It assumes a full viewport, a common
depth/stencil target per pass, no pack, ordinary two-light models and the simple trail and copy uniforms.
Treat other recordings as development inputs. Check each pass before trusting their numbers.

### One pass, and what it needs

Since nightly draws the crowd and the ground with few calls, a frame has 3,500 of them and Apple's driver takes 0.36 ms for all. The game waits for the graphics chip, not the other way round.
So Metal wins only by giving the chip less work for the same picture. `scenelab` finds out how much: it loads a scene kept by `ATW_SCENE_SAVE=FILE` during a native scene replay, draws it in
several ways in turns and prints the chip's own time stamps, vertices and pixels of each pass.

```sh
ATW_SCENE_SKY="480 779" ./scenelab FILE scene.metal 5 plain lean split+lean split+lean+late+one+private+nostore
```

`lean` compiles one shader per kind of draw. `split` draws solid quads with a shader that cannot discard, so that the chip skips what they hide. `late` draws the sky after the solid ground, at the far end of the
depth. `one` goes from the sky to the HUD in one pass, straight into the final picture: Lunar's motion blur mixes in the tile and keeps its history in a second attachment. `private` and `nostore` keep textures
and depth where only the chip needs them. Compare each saved picture with `plain`. `one` knows the order of passes of its recording (world, three of motion blur, HUD, copy) and the sky's
calls differ in each. A draw of the recording can hold layers with and without an alpha test, so the test is looked up for each quad.

This needs the whole frame. A driver that answers call by call cannot know that the ground will cover the sky, or that a picture is only copied. So a renderer that gains has to collect the frame's
draws and order them before it hands anything to the chip.

## Original alternatives

**A. gl4es on ANGLE.** Two finished parts, one window to make, two places in LWJGL to turn. It shows soon whether the picture is right and how much Metal brings. Its ceiling is lower: every call still goes
through two translators.

**B. Our own library, `atw-metal`.** The same 225 functions, answered in C++ and Metal, for exactly what this game does. Vertices go straight into memory the graphics chip reads too, equal states are joined, and
the work for the chip is prepared on a second thread. This is the real one, and far more work.

A first, because it answers for little work what B would otherwise find out late: does everything draw, and is the time really in the calls? Its window and its places in LWJGL are used again by B.

## Steps

Each ends with something to see or a number. What Apple's OpenGL has to be beaten at: 210 FPS, 1% low 110. Test scene and tool for all of them: [`classic_measure.py`](../../scripts/mac/classic_measure.py), which also compares the pictures pixel by pixel.

| | Step | Result | Go on when |
| --- | --- | --- | --- |
| 1 | Write down one frame: every call of the scene with 40 players, from a layer around LWJGL's functions | How many draws, how many different states, which functions are really used (surely fewer than 225) | The number of states is in the hundreds, not thousands |
| 2 | ANGLE and gl4es built for the Mac; a small program draws a cube with light, fog and a list into a Metal window | A picture beside Apple's | It is the same |
| 3 | LWJGL gets its functions from there and a `CAMetalLayer` in its window (`-Datw.gl=metal`) | Main menu, then a world | They look right without Lunar's effects |
| 4 | Lunar's shaders, blur, outlines, map, inventory, screenshots | Pictures of all pages against Apple's | Differences are explained |
| 5 | Measure A against Apple's OpenGL | FPS, slowest frames, time to the screen | A is faster: offer it. A is not: its frame record says why |
| 6 | B, ground first: buffers, one shader, fog, two textures; everything else goes through A into the same picture | FPS over ground | Faster than A |
| 7 | B, players, items, text, particles; then the rest, until gl4es and ANGLE are not called any more | The same table | |
| 8 | Presenting: two pictures in flight at most, shown at the screen's next turn, 120 Hz | Milliseconds from a click to the picture | Below Apple's |

Until step 5 nothing changes for anybody: it is a switch in a test package. Apple's OpenGL stays as the way back afterwards, taken by itself when a start with Metal does not reach the menu, as Minecraft does it
since 26.x ([Metal](../METAL.md#how-it-is-decided)).

## Risks

- **Apple's OpenGL is deprecated but works.** Without this port nothing breaks today.
- Shader packs of OptiFine are GLSL 1.20 with much old usage. They will be the last to work. Until then a pack means Apple's OpenGL for that start, as Iris does on 26.x.
- gl4es says itself that its conversion of shaders is crude, and it cannot read a stencil. Lunar has [20 classes with shaders](#what-draws-today) among its and Minecraft's.
- LWJGL's window belongs to macOS's main thread, drawing to the game's. Each change of size and each new window has to happen on the right one, or both wait for each other forever.
- Lunar's LWJGL is a build of its own. A new one can move the two places; the check has to stop with a message, not with a black window.
- Libraries that are loaded into Java on a Mac need a signature, an ad hoc one is enough. They add their size to the download: measure it at step 2.
- Two translators can be slower than one. That is why step 5 may end it, and step 1 comes first.
