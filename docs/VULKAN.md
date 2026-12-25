# 1.8.9 on Vulkan through Mesa Zink (Windows)

How Lunar 1.8.9 runs on Vulkan on Windows, how to build and check that, how to move to a newer Mesa, what is on by default and the traps. The numbers
behind it are in [the measurements](archive/VULKAN_MEASUREMENTS.md). What each speed trick brings is in [Performance](PERFORMANCE.md).

## How it works

[Mesa Zink](https://docs.mesa3d.org/drivers/zink.html) turns the OpenGL calls of Lunar, OptiFine and our mods into Vulkan. The game and the mods stay the
same; there is no second renderer and no switch in the launcher. Two files do it: `opengl32.dll` and `libgallium_wgl.dll` in `runtime/java/bin`, which
Windows finds beside the game's Java before its own.

`src/launch/offlinelauncher.cpp` gives the game process, and only that:

| Variable | Why |
| --- | --- |
| `GALLIUM_DRIVER=zink`, `MESA_LOADER_DRIVER_OVERRIDE=zink` | Choose Zink. Our mods also read the first one and turn their Zink tricks on. The crowd's buffers do not need it |
| `VK_LOADER_DRIVERS_SELECT=nv*`, only where Windows lists an NVIDIA card | Otherwise the integrated graphics may be taken on a computer with two |
| `allow_glsl_extension_directive_midshader=true` | Without it Mesa refuses two programs of the BSL shader pack, and the look has no shadows |

- This holds for the package's own Java. A Java the player chose, the launcher's windows, system Java and global graphics settings are never touched.
- Only an NVIDIA RTX 4070 was tested on Windows. AMD and Intel take the loader's own choice of card and need a current Vulkan driver.
- Zink is for 1.8.9 on Windows only. On Linux it reached half the frames of the driver's OpenGL ([Linux build](LINUX_BUILD.md)). Newer versions on Windows
  gain nothing from it, and from about 1.21.5 on it waits 126 ms at every second frame ([versions](VERSIONS.md)).
- The launcher leaves a frame limit of the graphics driver alone. Measure with that in mind.

### Scheduling on Windows

On a Ryzen 7 7800X3D the launcher puts Java's `Client thread` on logical processor 6 and moves the game's other threads off that core
(`src/launch/rendercore_win.h`). In turns within one process this gave 334 instead of 310 FPS. Any other processor, an unexpected layout or a process that is
already restricted keeps Windows' own scheduling, because nothing else was measured.

The first try comes 16 seconds after the start, then every 5 seconds, up to 20 times, until the thread exists: a cold start can take longer than 35 seconds.
One more pass 19 seconds after the first success catches late threads. `ATW_RENDER_CORE=0` before the start switches it off.

## Build and check

CMake fetches [Mesa for Windows](https://github.com/pal1000/mesa-dist-win) through `scripts/vulkan/lunar/prepare.py` (needs Python 3.12 and 7-Zip) and checks
the hash of the archive and of both files. Without internet set the CMake variable `ATW_MESA_DIR` to a folder with the two files. A build tree that already
has them downloads nothing.

```powershell
python -B -m unittest discover -s scripts/vulkan/lunar -p "test*.py"
cmake --build cmake-build-weave141 --target atw-launch atw-config
```

The [portable guide](PORTABLE.md#building-and-publishing) puts the pair into the package. If a file is missing, the game does not start; if its hash is another one,
the build and `scripts/verify_portable_bundle.ps1` stop. Take a good pair from a verified build then, and never replace files in Windows' System32.

After a start check in the package:

- `logs/launcher/renderer.log` names `zink Vulkan` and the graphics card you expect.
- `logs/launcher/main.log` has a `[RenderCore]` line on a 7800X3D.
- Each trick of our mods writes one line when it is first used ([Render Boost](../weave-mods/atw-render-boost/README.md#windows-lunar-vulkan),
  [Overlay](../weave-mods/optimal-zone/docs/RENDERING.md)). A missing line means it stepped aside.

## Move to a newer Mesa

1. Set `VERSION`, `ARCHIVE` and the two hashes in `scripts/vulkan/lunar/prepare.py`, and the same two hashes in `scripts/verify_portable_bundle.ps1`.
2. Delete the old pair from the build tree, or `prepare.py` stops at the unknown hash. Build, and run the tests above.
3. Compare the player shaders. `GpuSkin` repeats Mesa's own order of arithmetic for the fixed-function pipeline, so a change there shows as wrong texels.
   Run the stencil comparison below and look at skins, name tags, outlines and particles.
4. Start one shader pack from the [Shaders page](SHADERS.md), then measure old against new.

To go back, restore launcher, both files and shortcuts together.

An installation from before Zink was the standard has `runtime/java-zink`, `atw-lunar-vulkan.exe` and `Start ATW Lunar Vulkan.cmd`. The release check refuses
packages with them. Move `runtime/java-zink` away as one folder: it can hold hard links into the main Java.

## What our mods add on Zink

All of it is on by default under Zink, and off or unchanged elsewhere. Switches, conditions and log lines are in the two module guides.

| Area | What happens |
| --- | --- |
| Players and outlines | Usual skins are drawn from a mesh on the graphics card, outline and fill in one draw. Unusual models keep Lunar's calls |
| Names | Label widths and unchanging text are kept, team colors are resolved in a shader |
| Particles | Four corners are written at once, light is looked up once per block and pass |

## Traps

- **Shader packs draw the world into framebuffers of their own.** Nothing of ours may touch those: Overlay's stencil buffer once left all of them "Unsupported" (36061)
  and the world black. Our marks in the world therefore wait until the pack has finished (`AfterShaders`).
- The first ten seconds in a lobby are slower than what follows, and coming back from Hypixel's idle room was slower for as long as it was measured
  (192 instead of 374 FPS), with the map before and after. The cause is not known. Compare only the same way of arriving.
- Mesa has no shader cache on Windows, so the first use of an effect can hitch.
- Leave Zink's own options alone. `ZINK_DESCRIPTORS=db`, `ZINK_DEBUG` with `noshobj`, `gpl` or `noreorder`, and `mesa_glthread=true` brought nothing or were slower.
- The earlier prototype with VulkanMod on Legacy Fabric could load neither Lunar nor Weave mods and is gone. Its measurements and license notes are
  [in the archive](archive/VULKAN_MEASUREMENTS.md#independent-legacy-fabric-experiment).

## Measure with the lab probe

`scripts/vulkan/lunar/Probe.java` is a Weave mod for one job: the same scene every time, 30 seconds after 15 of warm-up. It changes camera, time and settings and
closes the game. **Only in a copy of the package without an account, never in a package somebody plays with or in a release.**

1. Build Overlay, then `scripts/vulkan/lunar/build_probe.ps1` (PowerShell 7). Put `build/vk-lab/ATWLab.jar` into the copy's `data/home/.weave/mods`.
2. Give the copy a world named `vulkanmod_test` and switch the ATW pack on. Copy its options file byte for byte: the pack's name has section signs in it.
3. Set the variables for that process only, with `ATW_LAB_DISPOSABLE=1` and `ALSOFT_DRIVERS=null`, and start `atw-launch.exe --offline`.
4. Read the `[ATW Lab]` lines. Throw a run away if resolution, chunks, pack or mods differ, or if the probe says it discarded it.

The probe ends at once on any graphics card but an RTX 4070; that check is in `frame()`.

| Variable | Meaning |
| --- | --- |
| `ATW_LAB_CROWD=80` | That many made-up players. No cosmetics, ranks or network |
| `ATW_LAB_FRONT=1` | All of them in front, camera swings by 12 degrees. Without it they stand around and `ATW_LAB_ROTATE=1` turns the camera |
| `ATW_LAB_PARTICLES=2000` | Particles that never move or end |
| `ATW_LAB_CHUNKS=12`, `ATW_LAB_FULLSCREEN=1` | Render distance and window |
| `ATW_LAB_PAIRED=1`, `reverse`, `long`, `long-reverse` | Two paths in turns within one start, for a candidate that reads `lab.Probe.Run.mode`. Needs crowd 80 in front, 2,000 particles, 12 chunks, full screen at 2560 x 1440 and `ATW_LAB_ROTATE=1` |
| `ATW_LAB_COMPARE_STENCIL=1` | Compares 32 outline masks with the original draw. Needs `ATW_OVERLAY_BATCH` on. Reading back ruins the timing |
| `ATW_LAB_STAGES=1` | Time per stage. The spans overlap, never add them up |
| `ATW_LAB_NO_PRESENT=1` | Without showing frames. Its `offscreenFps` is not a playable number |

Two starts of the same package differ by about 10 percent. Believe a small gain only from paired runs in both orders, then check the finished jars in starts of
their own. For a real server leave the probe out and use [Render Boost's timing](../weave-mods/atw-render-boost/README.md#live-multiplayer-frame-timing).
