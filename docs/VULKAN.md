# ATW Vulkan for Minecraft 1.8.9

This experimental build uses [VulkanMod-LWJGL3-1.8.9 at 6873050](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/tree/6873050bd0b3012780a268b908d04bc42abbcc04).

Original author: Héctor Octavio Piccone Pacheco

Keep the [HOP Noncommercial License](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/blob/6873050bd0b3012780a268b908d04bc42abbcc04/LICENSE)
and attribution with the build. The source archive, remapped Minecraft game,
ATW pack, assets and assembled packages stay private. Never upload them to the
public source remote.

## Scope

Legacy Fabric runs the named 1.8.9 game and LWJGL 3 renderer. Vulkan owns
presentation. Upstream creates a hidden compatibility context for remaining
GL calls. Windows selects the exact RTX 4070 in the generated argument file.
Apple silicon uses MoltenVK and the same Java sources. The Mac launch script
needs an arm64 Java 17 installation. Only staging has been checked on Windows.

Right Shift opens settings. The minimap rotates a cached terrain texture
each frame. M hides or shows it. K toggles Safe Walk, initially off.
No Hit Delay changes the two miss penalties. FPS and ping share the upper
right, with CPS centered. Singleplayer shows two dashes for ping.

Weave jars cannot load directly. The map has a fixed scale and a limit of
32 nearby player markers. Expanded view, Bedwars alerts, LevelHead, chams,
trajectories and other Lunar features still need ports. Verify movement on
edges, multiplayer markers and attack behavior before relying on them.
The upstream AI, simulation and collision shortcuts are excluded.

## Build from a clean private Windows seed

Use Python 3.12, the repository JDK 17 and the configured Windows CMake tree.
Use new output directories. The build checks its downloaded artifacts against
the SHA-256 lock, compiles patched source in a temporary directory, checks
the staging layout and optionally creates and CRC-checks each ZIP.

```powershell
cmake --build cmake-build-weave141 --target atw-launch
$seed = 'releases/ATW-Portable-20261220-unified'
python -B scripts/vulkan/build.py --seed $seed --target windows --out build/vk-lab/windows --zip
python -B scripts/vulkan/build.py --seed $seed --target macos-arm64 --out build/vk-lab/mac --zip
python -B scripts/vulkan/verify.py build/vk-lab/windows build/vk-lab/mac
```

Extract separately. On Windows run `Start ATW Vulkan.cmd` or use
`atw-launch.exe --vulkan --offline`. The standard account gate passes the
session token through a private pipe for online launches. Online play has
not been tested. On the Mac run `Start ATW Vulkan.command` for offline play.
Keep normal startup free of profiling and automated world loading.

## RTX 4070 singleplayer observations

Windows, December 20, 2026. The test used a hidden desktop, the same saved
forest scene at 1600 × 900, eight chunks, ATW.zip, unlimited FPS, VSync
off and a null audio device. Each sample covers about 30 seconds after a
15-second warmup. Times are intervals between client loop returns. They
include waiting for presentation. They do not count displayed frames.

| Revision and present mode | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 4.167 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Initial Mailbox | 5,767 | 192.2 | 4.224 | 7.598 | 7.695 | 5,658 |
| Initial Immediate | 5,768 | 192.3 | 4.226 | 7.589 | 7.687 | 5,668 |
| Initial Mailbox without capture | 5,766 | 192.2 | 4.224 | 7.595 | 7.689 | 5,665 |
| Map, four requested images, Mailbox | 5,765 | 192.2 | 4.226 | 7.593 | 7.696 | 5,662 |
| Revised map and synchronization, Mailbox | 7,106 | 236.8 | 4.219 | 4.252 | 4.328 | 6,945 |
| Revised map and synchronization, Immediate | 7,111 | 237.0 | 4.219 | 4.252 | 4.322 | 6,937 |

The final runs followed a desktop focus change and several changes together,
including indexing render-finished semaphores per swapchain image and
uploading changed map strips. The improvement cannot be attributed to a
single patch. Keep three requested images and Mailbox with Immediate and
FIFO fallbacks. Neither mode held the 240 Hz budget. A matched Lunar
comparison, foreground motion and crowded server tests remain outstanding.
The [earlier GPU replay](benchmarks/RTX4070_VULKAN.md) measures a different workload.

To repeat, use a disposable copy with a dedicated `vulkan/saves/vulkanmod_test`
world. Prepend `-Dvulkanmod.autoworld=true` and `-Dvulkanmod.window=1600x900`
on separate lines of `vulkan/launch.args`. AutoWorld changes camera and time.
Use `-Datw.vulkan.present=immediate` for the alternate mode. Check the actual
device, extent, mode and summary in the Windows `vulkan/logs/startup.log`.
Use `-Dvulkanmod.profiler=true` only for separate diagnostics.
