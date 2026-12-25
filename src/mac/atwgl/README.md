# Our OpenGL on Metal, for 1.8.9 on the Mac

`libatwgl.dylib` answers the OpenGL 2.1 that Minecraft 1.8.9, OptiFine, Lunar and our mods use, and draws with Metal. No class of the game changes. It is off by default; the player switches it on.
The numbers are in the [speed log](../../../docs/SPEED_LOG.md#our-own-opengl-on-metal), how it came to this in the [research](../../../docs/research/metal-1.8.9.md).

Why it is faster: the Mac waits for its graphics chip. Apple's OpenGL gives it the calls one by one. This library keeps a whole frame, then leaves out what nobody sees.

## The parts

| File | What it does |
| --- | --- |
| `Gl.java` | Java agent before Weave. LWJGL 2 gets its functions from the library (`GLContext.getFunctionAddress`) and ends its frames there (`swapBuffers`). Decides whether this start may use it |
| `gl.mm` | The functions and all they remember. Turns each draw into one record |
| `glsl.cpp` | GLSL 1.10 and 1.20 into Metal's language. A shader becomes a struct whose members are its globals, so its functions stay as they are |
| `frame.mm` | The frame: passes, draws, copies. Knows nothing of OpenGL. Leaves out needless clears and the last copy, lets go of depth nobody reads again. A thread of its own writes the finished frame down for the chip (`write`) |
| `window.mm` | A Metal layer over LWJGL's view. The game never waits for the display: a thread shows the newest finished picture |

## Rules and traps

- **Nothing is guessed.** What the library does not know goes through `doubt`: it is written into the file `apple` beside the library, and the next start takes Apple's OpenGL. Never answer such a call with silence.
- `build.py` gives every function of OpenGL without an answer a stand-in that calls `doubt`. LWJGL needs an address for all of them.
- Numbers of textures, buffers and lists are given again, the lowest free one first, as other drivers do. Lunar keeps text past the end of its texture and counts on it.
- Rows count from below in all pictures. Only the way to the screen turns them round.
- A texture without alpha reads 1 there, whatever a copy from the framebuffer left in it. Lines are at most 16 pixels wide, as with Apple's OpenGL.
- Textures and buffers change through copies in the order of the draws, never directly: frames on their way still read the old bytes.
- **World, motion blur and HUD are one pass** (`Frame::join`). The blur reads the world only at its own pixel, so the world need never leave the chip's tiles. `glsl::link` proves that from the text of the shader, `screenWide` from its
  corners. A picture that stayed in the tiles and is asked for after all goes through `gone` and gets what the blur wrote beside it. Whatever remembers a picture by its address has to hear of its end (`ends`): the next picture may get
  the same address, and the game deletes the blur's pictures whenever a world is left.
- A pass that begins because of a copy in the middle, as for the outlines' depth, costs a store and a load of everything. Without outlines a frame takes 1.10 instead of 1.59 ms.
- The game's own picture goes straight to the window. Who reads it between two frames, as a screenshot does, goes through `back`.
- **A texture gets its place on the chip when somebody first draws or reads it** (`real`), depth when a draw first uses it. Until then the pixels wait packed. So ask `w`, not `t`, whether a texture exists: the game ends itself when
  a framebuffer that is there is called incomplete, and only the replay's check of that answer shows it before a game does.
- **The writer is one frame behind the game.** `send` plans the frame and hands its lists over; the writer still reads them while the next frame begins. So whatever a draw used must outlive its deletion: everything
  that is replaced or deleted goes into `frame.keep`, also the corners of lists. Reading pixels waits for the writer.
- **LWJGL makes a new view for full screen and back.** `openWindow` asks for the view in every frame and takes the layer along. Before, full screen showed nothing of ours, and every number there was too good.
- **The sky goes behind the solid ground** (`skyLast`): draws at the start of a cleared pass that write no depth come after the solid ones that follow them, with depth range 1 to 1. So a mod must not do the same again
  (`atw.sky.later` stays off here).
- **A mostly empty picture over the whole screen**, as Lunar's HUD, is drawn only in the squares of 32 pixels that hold something (`sparse`). A small step on the chip looks for them once after each change.
- Squares that follow each other with the same state become one draw, in lists and in the frame (`listed`, `goesOn`).
- **Ground and crowd can hand over many draws in one call**: `atw.gl.make` and `atw.gl.hand` in Java's properties, `struct Entry` in `gl.mm` for the bytes. It draws all or nothing and answers 0 when it did nothing; then the
  caller goes through OpenGL. Its Metal functions stand behind `HEAD` and have to compute the position as `fixedVertex` does, or depth does not match.
- **Compiling a shader takes up to 0.4 s.** `looks` beside the library lists every pipeline a game needed, without any text. They are built on other threads while the next game loads: those of ours at once, those of the game's and
  Lunar's shaders as soon as the game links them. `shaders/`, which the library writes for pipelines that were not in the list, holds texts made from those shaders: never into a package or this repository.

## The way back

`Gl.trust` decides at each start. Apple's OpenGL draws when there is a file `apple`, when the last game did not reach 600 frames, or when two games in a row did not end by themselves. The reason stands in the
game's log, `This start takes Apple's OpenGL`. Another library gets a new chance: `library` holds the size and checksum of the last one. Not the date, as an update gives its files the date they were made.

No frame for 8 seconds: a watch (`watchOver`) has Java write down where every thread stands, in the launcher's `main.log`. When the game waits for something of ours all that time, that is written into `apple` too.

## Build and test

`python3 build.py ENTRIES OUT` on a Mac with the command line tools and a JDK 17. ENTRIES is `entries.inc` from [generate.py](../metal189/generate.py). In a test package OUT's `atwgl.jar` becomes an agent before Weave, with `-Datw.gl=metal`.

[The replay](../metal189/replay.mm) draws a recorded frame without a window: `replay OUT/libatwgl.dylib RECORDING FRAME WIDTH HEIGHT PICTURE`, and the same with `apple`. Compare both after each change, frames of the menu and of the world.

| Variable | For |
| --- | --- |
| `ATW_GL_TRIAL=1` | does not write `apple` |
| `ATW_GL_PASSES=N` | lists the passes of every Nth frame |
| `ATW_GL_WINDOW=1`, `ATW_REPLAY_AFTER=1` | treats the last picture of a replay as the window, and looks at it after the end of the frame |
| `ATW_GL_OFF=N` | leaves improvements out, the sum of: 1 sky last, 2 one pass, 4 half precision, 8 empty squares |
| `ATW_GL_COMPARE=N` | the improvements of N, the same sum, on and off at random in a running game, with the chip's time and the frame's |
| `ATW_GL_TIMES=1` | every five seconds: the game's thread, the writer, all waits, the chip by pass |
| `ATW_GL_OMIT=1` | leaves out one kind of draw at a time, at random, and says what the frame saves. Naming the draws slows the game's thread, so take only the chip's numbers. In a scene that changes, as the lobby, they scatter by 0.1 ms |
| `ATW_GL_WRITER=0` | without the second thread |
| `ATW_GL_WATCH=1` | every 30 seconds: numbers of textures, buffers, lists, and Metal's memory |
| `ATW_GL_FOLDER=DIR` | another place for `apple`, `looks` and `shaders` |

## Not there yet

With ours the game's graphics hold about 0.3 GB more than with Apple's OpenGL ([numbers](../../../docs/SPEED_LOG.md#our-own-opengl-on-metal)).

Shader packs of OptiFine, multisampling, textures of one and three dimensions, a picture on two graphics chips. Not tried: another screen while the game runs.

## The switch

Off by default. It shows only in 1.8.9 on a Mac whose package brings the library.

| Where | What |
| --- | --- |
| Setting | `metal` in `config/theme.json`, the file launcher and game share (`AccentSetting::metal`, `Theme.metal`). Not in `settings.json`: the launcher writes that whole file from memory and would undo a choice made in the game |
| Launcher | "Metal for 1.8.9 (new)" on the Game page |
| Game | Settings, Performance: "Metal (new)", with "Next start" beside it while the choice does not count yet |
| Start | `offlinelauncher.cpp`, before Weave: the agent and `-Datw.gl=metal`. `-Datw.metal.offered=true` tells the game that there is a switch, `atw.gl.on` that the library really draws |
| Shader packs | A chosen pack wins: that start takes Apple's OpenGL. A pack picked while Metal draws is only written down and counts from the next start (`GameShaders.later`) |
| Package | `create_mac_package.py --metal FOLDER` puts `atwgl.jar`, `libatwgl.dylib` and `looks` into `runtime/metal189`, never `shaders/`: those texts are made from the game's own, and `looks` is enough to build all while the game loads. FOLDER is OUT of `build.py` after a test game ran with it, or the list is missing. The folder has to be writable, or the way back has no memory |

The launcher's switch, its flight and the way back by itself were played on December 25; another resolution of the screen was not.
