# ATW Vulkan for Minecraft 1.8.9

## Lunar and Weave on Windows

Use **Start ATW Lunar Vulkan.cmd** in the existing ATW package. The launcher
runs the same account gate, Lunar core, OptiFine, Weave 1.4.1, resource packs,
settings and saves. [Mesa Zink](https://docs.mesa3d.org/drivers/zink.html)
translates the existing desktop OpenGL calls into Vulkan. This keeps the
Lunar rendering hooks in place. No Fabric or additional gameplay mod is
needed. The normal shortcut still uses the original Java directory and driver.

This option targets Windows x64 with NVIDIA Vulkan. Build `atw-launch` first.
Setup uses Python 3.12 and 7-Zip, verifies the [Mesa Windows release](https://github.com/pal1000/mesa-dist-win/releases/tag/26.3.2)
and both extracted DLLs, and refuses to overwrite existing files.

```powershell
cmake --build cmake-build-weave141 --target atw-launch
python -B scripts/vulkan/lunar/test_prepare.py
python -B scripts/vulkan/lunar/prepare.py <private-package-directory>
```

Use `--mesa <directory>` to supply the verified x64 DLLs locally. Setup adds
`runtime/java-zink`, `atw-lunar-vulkan.exe` and the command file. It shares
unchanged Java files using hard links where supported, adding about 60 MiB
on NTFS. A filesystem without links needs another copy of Java. Do not edit
shared runtime files. Remove only those three additions with the game closed
to uninstall, or before refreshing the Java runtime. Keep the experiment out
of release archives. The original driver and system Java stay untouched.

Launch with `atw-lunar-vulkan.exe --lunar-vulkan` or the command file.
The NVIDIA loader filter applies for this launch only. Confirm OptiFine's
renderer line in `logs/launcher/renderer.log` contains both `zink Vulkan`
and the expected NVIDIA GPU. If it fails, use the ordinary shortcut.
The old `--vulkan` switch selects an independent game and cannot load Weave.

### RTX 4070 Lunar camera test

December 20, 2026, Windows x64, 1600 × 900, 12 chunks, ATW pack, VSync off.
Each offline run rotated through the same forest at 72 degrees per second
on a hidden desktop. The probe sampled client loop intervals for 30 seconds
after 15 seconds of warmup. Displayed frames were not measured. Lunar core,
OptiFine, Weave and the nine intended mod jars matched by SHA-256.

| Renderer | Frames | FPS | p50 ms | p95 ms | p99 ms | Map GPU mean |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| NVIDIA 596.49 | 6,793 | 226.4 | 4.177 | 5.201 | 8.046 | 20 µs, 138 samples |
| Zink 26.3.2 on NVIDIA Vulkan 1.4 | 6,919 | 230.6 | 4.230 | 4.876 | 6.167 | 23 µs, 140 samples |

Map queries include the warmup. Zink improved the tail in this pair, while
the median was slightly slower. Neither held 4.167 ms. One pair does not
establish a reliable win. Leave the usual launch path intact pending repeated
foreground and crowded multiplayer tests. Each mode also had one failed
Weave bootstrap before mod discovery with the previously observed
[`Long$LongCache` error](NAME_PARSE_PERFORMANCE.md). Both retries succeeded
unchanged. Offline startup and rendering do not qualify multiplayer features.

### Repeat the Lunar comparison

Use only an account-free disposable copy. Build Overlay, run
`scripts/vulkan/lunar/build_probe.ps1` in PowerShell 7, and place
`build/vk-lab/ATWLab.jar` in that copy's private Weave mods directory.
Provide a throwaway local save named `vulkanmod_test`. Set
`ATW_LAB_DISPOSABLE=1`, `ATW_LAB_ROTATE=1` and `ALSOFT_DRIVERS=null`
only in the child environment. Use `--offline` for both launches. Never
install the probe in a real profile. It changes camera, time and settings,
then exits. Copy the Windows options file byte-for-byte to preserve the
pack's section signs. Check `ATWpack=true`, resolution and chunk distance.
Exclude runs missing the pack or using different mods.

### Crowded Lunar scene

The disposable probe accepts `ATW_LAB_CROWD=80`. It adds 80 local
`EntityOtherPlayerMP` instances to the client world and its roster,
using synthetic profiles and default skins. `ATW_LAB_FRONT=1` arranges
them in rows in front of the camera and sweeps ±12° every five seconds.
Leave it unset for the spread-out scene. Confirm `players=81` and
`drawsPerFrame=80.00` for the front-facing runs. The count measures
Weave's player render events. There is no multiplayer login, remote roster,
real lobby map, cosmetic load, server scoreboard or network traffic to replay.

For a controlled distance set `ATW_LAB_CHUNKS` to 2–32 in the disposable
process. The probe sets it before loading the save and discards a run if
the observed value changes. Check the actual dimensions in the world-ready
line. The launcher can shrink a requested window to fit the desktop.
The frame report includes the worst interval and the number of intervals over
4.167 ms (240 Hz, evaluated at nanosecond precision) and 25 ms (40 Hz).
For real multiplayer runs, leave the probe out and use
[Render Boost's launch-only timing](../weave-mods/atw-render-boost/README.md#live-multiplayer-frame-timing).

December 20, 2026 on the RTX 4070. The camera-test settings and timing
above apply. All listed runs used 12 chunks, the ATW pack and 80 player
render events per frame. Map wall and GPU timings include warmup. The
initial profiled Vulkan run (158.9 FPS) was excluded from the comparison.

| Driver and change | FPS | Median ms | p95 ms | p99 ms | Map wall ms | Map GPU µs |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| NVIDIA before | 121.3 | 7.742 | 11.784 | 13.597 | 0.298 | 40 |
| NVIDIA with all changes | 171.0 | 5.566 | 7.924 | 9.499 | 0.057 | 20 |
| Zink before, repeat without profiling | 161.4 | 5.613 | 9.303 | 11.804 | 0.391 | 111 |
| Zink with stencil resolve | 192.4 | 4.790 | 7.411 | 9.063 | 0.374 | 111 |
| Plus head batching | 190.7 | 4.733 | 7.827 | 9.820 | 0.166 | 17 |
| Plus duplicate chunk suppression | 199.7 | 4.587 | 7.237 | 8.664 | 0.164 | 11 |
| Plus per-tick color reuse | 214.9 | 4.398 | 6.117 | 7.752 | 0.165 | 11 |
| Zink with all changes, repeat | 211.1 | 4.477 | 6.377 | 7.725 | 0.166 | 15 |

Individual stages are single runs and can vary with warmup, animals in the
scene, window composition and scheduling. Head batching reduced map costs
without a clear average FPS increase in isolation. An earlier trial requesting
threaded GL and immediate presentation together scored 168.0 FPS on the
original jars. Driver acceptance of those settings was unverified and they
were left out. Windows thread CPU counters varied and exclude driver worker
threads. They cannot establish a whole-process CPU reduction.

### Larger window and frame budget checks

On the same RTX 4070, the launcher fitted the requested 2560 × 1440 window
to 2296 × 1292. Each row below is a warmed 30-second offline camera sweep
with the ATW pack, Zink and 80 synthetic player draws per frame. All four
runs used the duplicate-center optimization. The last run also skipped
insertions overlapping a previously visited chunk square.

| Chunks | Frames | FPS | p99 ms | Worst ms | Over 240 Hz budget | Over 40 Hz budget |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 12 | 6,606 | 220.2 | 6.766 | 11.290 | 4,933 | 0 |
| 12, repeat | 6,445 | 214.8 | 7.565 | 45.906 | 4,796 | 1 |
| 8 | 6,495 | 216.5 | 7.906 | 15.428 | 4,313 | 0 |
| 12, overlap | 6,518 | 217.3 | 7.656 | 10.183 | 4,644 | 0 |

The repeat used 12 chunks in game despite 8 in the options file. The next
run set 8 before world load and verified it during sampling. The averages
overlap, so these runs give no clear reason to lower the default distance.
They also do not establish a sustained 240 FPS or a guaranteed 40 FPS floor.

In a separate Java 17 loop test, 80 centers across a 9 × 9 chunk area at
radius 12 required 36,875 attempted insertions with duplicate-center skipping
and 2,771 with overlap skipping. Both produced the same 1,089 chunks. Median
loop time fell from 235 to 70 µs across nine warmed batches. With all players
in one chunk, both took about 4 µs. These timings cover only a portion of
each game tick. No whole-frame improvement from this change is established.

### Live Hypixel lobby, December 20, 2026

The pinned 1.8.9 Lunar client joined Hypixel using Mesa 26.3.2 Zink on
the RTX 4070. It ran fullscreen at 2560 × 1440, 12 chunks, with Weave,
the ATW pack and all nine client mods. No offline probe was installed.
The camera stayed at the spawn view. The client logged focused frame-start
intervals in ten-second windows. A local JFR recording sampled execution and
allocation. Idle transfer and any frames after it are excluded.

With the original LevelHead jar and the updated Render Boost, the first
ten seconds averaged 151.1 FPS with a 262 ms maximum and 12 frames over
25 ms. The following 100 seconds at 65–77 loaded player entities averaged
183.7 FPS. Of 18,377 frames, 18,047 exceeded the 240 Hz budget, three took
over 16.67 ms and none took over 25 ms. The worst warmed frame took
20.546 ms. Individual window p99 values ranged from 7.872 to 11.113 ms.

In a 90-second section of that warmed interval, entity rendering appeared
in 50% of client execution samples and particle rendering in 29%. Spell,
redstone dust and cloud particles dominated the particle samples. The
waiting-room check accounted for an estimated 103 MB/s of 464 MB/s of
sampled client-thread allocations. Allocation estimates are weighted JFR
samples. The GPU averaged 54% utilization during the sampled subset, which
includes all applications. The minimap averaged 0.128 ms of HUD time and
17 µs of GPU time through the crowded interval. These results describe
a stationary lobby on this machine and do not cover a match or a camera sweep.

## Independent Legacy Fabric experiment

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
