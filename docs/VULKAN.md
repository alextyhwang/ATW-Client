# ATW Vulkan for Minecraft 1.8.9

## Lunar and Weave on Windows

Windows x64 uses **atw-launch.exe** and the packaged Java 17 runtime.
Launch from **Start ATW.cmd**, the configuration window or the executable.
All three use the same sign-in, Lunar 1.8.9, OptiFine, Weave 1.4.1,
resource packs, settings and saves. For offline play use
`atw-launch.exe --offline`. No graphics switch is needed.

[Mesa Zink](https://docs.mesa3d.org/drivers/zink.html) translates the
OpenGL commands that Lunar and the mods already issue into Vulkan.
The game process gets `GALLIUM_DRIVER=zink` and
`MESA_LOADER_DRIVER_OVERRIDE=zink`. On PCs with an enumerated NVIDIA
adapter it also gets `VK_LOADER_DRIVERS_SELECT=nv*` to avoid the integrated
GPU. Other systems use the loader's device selection. Only the NVIDIA
RTX 4070 has been qualified here. Use a current Vulkan driver.

These variables apply only to bundled game Java. A user-selected external
JRE stays outside this setup. Qt, system Java, the macOS renderer and
global graphics settings are unchanged. The launcher never removes a
driver cap. The 360 FPS target describes the average during a benchmark.

### Scheduling on Windows

On the tested Ryzen 7 7800X3D with eight physical cores and 16 logical
processors, the launcher assigns the Java `Client thread` to logical
CPU 6. It moves unrestricted game workers off that physical core,
including the SMT sibling. It checks the OS topology, the child process
handle and the thread owner before changing affinity. Different CPUs,
unexpected layouts and restricted processes keep their scheduling.

The first pass runs 16 seconds after game startup. If the thread has
not appeared yet, the launcher retries every five seconds up to 20 times.
One final pass 19 seconds after the first success covers late workers.
The timer stops after that pass or when the child exits. Set
`ATW_RENDER_CORE=0` before launch to skip scheduling.

### Build, verify and upgrade

Windows builds use Python 3.12 and 7-Zip to fetch the
[Mesa 26.3.2 x64 MSVC release](https://github.com/pal1000/mesa-dist-win/releases/tag/26.3.2).
The build verifies the archive before extraction and SHA-256 of both
DLLs before installation. For offline builds set the CMake cache variable
`ATW_MESA_DIR` to a directory containing the two extracted files. The
same file checks apply. Rebuilding a complete runtime needs no download.

```powershell
python -B -m unittest discover -s scripts/vulkan/lunar -p "test*.py"
cmake --build cmake-build-weave141 --target atw-launch atw-config
```

Follow the [portable build instructions](PORTABLE.md#building-and-publishing)
to refresh the private seed. The only renderer binaries are
`runtime/java/bin/opengl32.dll` and `runtime/java/bin/libgallium_wgl.dll`.
Together they add about 59 MiB. A missing DLL blocks bundled play.
An unexpected hash blocks setup or release verification. Restore a known
good pair from a verified build. Never replace files in Windows System32.

When upgrading an older private installation, close ATW, back up the
launcher, runtime and shortcuts, and refresh the standard executable
and bundled driver pair together. Keep the existing private home,
configuration and account. Retarget shortcuts to `atw-launch.exe`
without a renderer flag. Retire the old `runtime/java-zink` directory,
`atw-lunar-vulkan.exe` and `Start ATW Lunar Vulkan.cmd` after checking the
new launch. Move the directory as a unit because it can contain hard
links to the main Java runtime. Restore the matching launcher, runtime
and shortcut together if reverting.

Check `logs/launcher/renderer.log` locally for `zink Vulkan` and the
expected GPU. Look for `[RenderCore]` in `logs/launcher/main.log` on a
matching CPU. The [performance summary](../ATW_RENDER_BOOST.md)
links the individual changes, opt-outs and measurements. See the
[live lobby comparison](#uncapped-bed-wars-lobby-and-rejoin) for the
difference between an initial join and a return from idle.

### What runs by default

| Area | Active behavior | Implementation history |
| --- | --- | --- |
| Player models and outlines | Compatible skins use a static GPU mesh. Instanced stencils preserve the through-wall outline. Unusual models still use Lunar's draw calls. | `6adb037`, `f76e996`, `1d95fbc`, `3b33a83` |
| Names and colors | Reuse sidebar checks, label widths and immutable text conversions. Resolve player colors on the GPU. | `81234cf`, `f76e996`, `419935c` |
| World and particles | Skip repeated chunk insertions, group billboard vertices, reuse light within a pass and accelerate texture reads. | `a4b7db9`, `d1b6a4c`, `6adb037`, `419935c` |
| Minimap | Draw outside the cached HUD. Show full-height buildings, an indoor cutaway and gaps beneath platforms. | `69f1f63`, `471584b`, `0611673`, `50750d3` |

The [Overlay notes](../weave-mods/optimal-zone/docs/RENDERING.md)
describe model eligibility and visual checks. [Render Boost](../weave-mods/atw-render-boost/README.md#windows-lunar-vulkan)
lists the diagnostic switches. The [lab probe](../scripts/vulkan/lunar/Probe.java)
checks the full workload each frame and stays out of the release.

### Shaders

OptiFine's shaders do not draw through Zink 26.3.2: Mesa answers every one of OptiFine's framebuffers with "Unsupported" (36061), and the world is
missing or black with each pack tried (December 2026). So while a shader pack is chosen in `optionsshaders.txt`, `atw-launch` leaves the Zink variables out and
sets `ATW_DRIVER_OPENGL=1`. ATW Rebrand then loads `System32\opengl32.dll` before Minecraft starts. Windows gives LWJGL the library that is already
loaded, so Mesa's files stay where they are and are not used. Overlay and Render Boost go by `GALLIUM_DRIVER` and take their ordinary
OpenGL paths. Without a pack the start is the same as before. See [the Shaders page](VERSIONS.md#shaders).

### Standard launcher verification

On December 21, 2026 a disposable copy of the full Windows package ran
`atw-launch.exe --offline` on a Ryzen 7 7800X3D and RTX 4070. The game
loaded both Mesa DLLs from `runtime/java/bin` and reported Zink on NVIDIA
Vulkan 1.4. Each run used normal priority, 2560 × 1440, 12 chunks, the ATW
pack and nine mods plus the probe. The [front workload](#particle-and-crowd-stress-test)
rendered 80 simulated players and 2,000 billboards per frame for 30 seconds
after 15 seconds of warmup. The temporary driver override applied only
to the test executable. The original global 237 FPS cap and sync settings
were verified after testing.

| Run | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 2.778 ms | Over 4.167 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Cold start before retry | 10,585 | 352.8 | 2.635 | 4.134 | 4.836 | 2,737 | 490 |
| Cold start with retry | 10,760 | 358.7 | 2.641 | 4.123 | 4.690 | 1,407 | 466 |
| Repeat | 10,166 | 338.8 | 2.684 | 4.471 | 5.765 | 3,309 | 783 |
| Repeat | 10,667 | 355.6 | 2.647 | 4.207 | 4.774 | 1,807 | 576 |

On the first cold start the client thread appeared after both scheduled
checks. With the retry, all three launches confirmed CPU 6. The three
runs pooled **31,593 frames at 351.0 FPS**, with 20.6% over the 360 FPS
budget and 5.8% over the 240 FPS budget. The earlier [362.7 FPS series](research/PLAYER_RENDERING_360.md#production-runs-at-1440p)
used a previous launcher. These independent launches show variability
and cannot isolate the scheduling change. They measure client loops.
Displayed frames and live multiplayer on this exact launcher remain untested.

## Measurement history

The following experiments used earlier launchers unless explicitly
marked otherwise. The native OpenGL and separate Zink launch commands
in historical results have been retired.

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
establish a reliable win. Later tests added the crowded multiplayer workload. Each mode also had one failed
Weave bootstrap before mod discovery with the previously observed
[`Long$LongCache` error](NAME_PARSE_PERFORMANCE.md). Both retries succeeded
unchanged. Offline startup and rendering do not qualify multiplayer features.

### Repeat the Lunar workload

Use only an account-free disposable copy. Build Overlay, run
`scripts/vulkan/lunar/build_probe.ps1` in PowerShell 7, and place
`build/vk-lab/ATWLab.jar` in that copy's private Weave mods directory.
Provide a throwaway local save named `vulkanmod_test`. Set
`ATW_LAB_DISPOSABLE=1`, `ATW_LAB_ROTATE=1` and `ALSOFT_DRIVERS=null`
only in the child environment. Start `atw-launch.exe --offline`. Never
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

With the original LevelHead jar and Render Boost before the particle and
texture changes, the first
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

### Live retest with the Zink defaults

The same pinned launcher rejoined Hypixel with the updated Render Boost,
Overlay and LevelHead jars. It retained the NVIDIA 237 FPS limit, 2560 × 1440
fullscreen, 12 chunks, ATW pack and all nine mods. The log confirmed packed
particle vertices, fast texture reads and batched player stencils. The
startup window averaged 190.7 FPS with a 121.877 ms worst frame and ten
intervals over 25 ms. The table excludes that first ten seconds and the
subsequent transfer to the idle room in both sessions.

| Stationary spawn view, 100 s | Loaded players | FPS | Range of 10 s p99s, ms | Over 8.33 ms | Over 16.67 ms | Worst ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Earlier session | 65–77 | 183.7 | 7.872–11.113 | 493 / 18,377 | 3 | 20.546 |
| Retest | 55–77 | 235.3 | 4.836–7.251 | 19 / 23,532 | 1 | 24.959 |

The observed average rose 28.1%. Crowds, cosmetics, particle activity and
cache warmth can vary between connections. During the first 70 warmed seconds
the retest had 65–77 players and averaged 234.7 FPS. Across the full retest
the ten-second averages ranged from 226.7 to 237.0 FPS and medians from
4.216 to 4.265 ms. Of 23,532 intervals, 11,884 exceeded 1/237 s and 15,496
exceeded 1/240 s. None exceeded 25 ms. The results measure client frame
starts on a private desktop. They do not establish a locked frame rate,
display timing, input latency or Bedwars match performance.

In the corresponding 90-second JFR sample, estimated client allocations
fell from 464 to 214 MB/s. Samples attributed to the waiting-room check
fell from 103 to 1.1 MB/s and those under above-head labels from 226 to
22 MB/s. These categories overlap. The new session loaded LevelTag and
sampled both WaitingRoomFrame.check and AboveHeadRenderer.drawText.
Particles appeared in 15% and entity rendering in 64% of 331 client
execution samples. GPU utilization across applications averaged 47% in
43 samples. Neither these percentages nor the live-session difference
is an isolated measurement of an individual change.

### Uncapped Bed Wars lobby and rejoin

On December 21, 2026, the pinned Windows launcher ran two Hypixel
sessions on the RTX 4070 with all nine mods, the ATW pack, fullscreen
2560 × 1440 and 12 chunks. Both used normal priority and the live
timing listener. Only the marked Vulkan executable had a temporary
driver override. After both exits the temporary profile was absent
and the global 237 FPS and sync settings were unchanged.

Each row excludes the first ten seconds, idle rooms, menus and profiler
runs. Players stayed visible. The main samples use seven consecutive
ten-second windows before screenshot capture. The first return was
shorter and included screenshot and hotbar input, so treat it as a
diagnostic only. FPS pools client intervals, and p99 ranges cover
the individual windows. Draws count remote player render submissions.

| Spawn view | Seconds | Loaded | Draws/frame | Frames | FPS | p99 range, ms | Over 4.167 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Prior map, direct join | 70 | 67–79 | 59.87 | 22,744 | 324.9 | 4.58–16.90 | 1,844 |
| Prior map, return from idle | 20 | 75–80 | 65.29 | 3,374 | 168.7 | 9.96–13.26 | 3,374 |
| Corrected map, direct join | 70 | 65–81 | 50.62 | 26,219 | 374.5 | 4.28–10.71 | 1,158 |
| Corrected map, return from idle | 70 | 69–79 | 54.14 | 13,481 | 192.5 | 7.61–9.63 | 13,481 |

The corrected map averaged 361.6 FPS over the first 80 seconds including
startup. In the 70 warmed seconds, 4,767 frames exceeded 2.778 ms and
the worst interval was 66.0 ms. Every warmed interval on return exceeded
4.167 ms. A separate ten-second F1 check on return reached 233.6 FPS.
F1 changes several rendering paths at once. The slowdown recurred with
both maps. Player counts, skins, cosmetics, particles, the hotbar and
the view differed between connections. These runs cannot attribute the
speed difference to the map or establish a match result.

Loading chunks and rebuilding the player roster could explain an initial
hitch. After discarding the first ten seconds, the next seven ten-second
windows on return averaged 189.2, 192.8, 194.4, 186.3, 194.2, 195.4 and
195.5 FPS. That slowdown lasted through the sample. The measurements
do not show whether chunk uploads or player loading were still active.

A separate 30-second diagnostic during a return with the prior map
captured 572 client-thread execution and native samples. Of these, 292
included entity rendering, 137 included name rendering, 71 included
particles and 12 included minimap code. Categories overlap. The recording
does not measure time blocked on the driver. Compare render and wait
times across a transfer in the same process before attributing the drop.

The corrected Overlay SHA-256 is
`9C7D64A5C58927DF0AADAFC9AFF99BBF696E22B130F9C655EDF620CEE2AC11AC`.
In the live spawn screenshots the snow-covered platform now ends above
the void. The long red, gray and white bands below it disappeared.
The two-span terrain format can still omit deeper stacked surfaces.

### Particle and crowd stress test

The offline probe accepts `ATW_LAB_PARTICLES=2000` to add 2,000 persistent
synthetic billboards. They use the standard EntityFX geometry and light
lookup with deterministic positions and no movement or respawn work. This
isolates rendering costs. A run is discarded if any synthetic billboard
does not render once per frame. Use `ATW_LAB_CROWD=80`, `ATW_LAB_FRONT=1`,
`ATW_LAB_CHUNKS=12` and `ATW_LAB_FULLSCREEN=1` for the large-screen test.
Verify `2560x1440`, `ATWpack=true`, `drawsPerFrame=80.00` and
`billboardsPerFrame=2000.00`. Run on the disposable copy only.

The Windows Vulkan launch now uses a packed vertex writer and fast texture
conversion when supported. Compare the same jars with both
`ATW_PACKED_PARTICLES=0` and `ATW_FAST_TEXTURE_READ=0` against the defaults.
Set `ATW_OVERLAY_BATCH=0` to isolate these changes. Verify activation
as described in [Render Boost](../weave-mods/atw-render-boost/README.md#windows-lunar-vulkan).
The particle writer reuses the existing GPU batch and avoids repeated format
dispatch on the CPU. Image conversion targets startup and texture uploads.

At 237 FPS the budget is 4.219 ms compared with 4.167 ms at 240 Hz. Keep
the NVIDIA profile unchanged. The probe and live diagnostics count
`over237` and `over240` separately and report `p999` in milliseconds.
Rounding and normal limiter jitter can cross either threshold. Use the
longer frame counts and percentiles alongside them. PresentMon captured
process submissions in a private desktop trial but returned no displayed
timestamps. All timings below are client loop measurements.

The third change batches the two stencil draws for each eligible player.
One streamed position buffer holds the transformed model faces. Lunar still
owns the normal textured draw, equipment, cosmetics and labels. See the
[model guards and fallback](../weave-mods/optimal-zone/docs/RENDERING.md).
These three switches were enabled on Zink for this comparison. LevelHead stayed at its original version in this test.

Each row covers a 30-second sweep after 15 seconds of warmup, at 2560 × 1440
on the RTX 4070. The last two rows reverse the order using identical jars.

| Configuration | FPS | p50 ms | p95 ms | p99 ms | Worst ms | Intervals over 8.33 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| All three off | 172.8 | 5.330 | 8.341 | 9.871 | 14.245 | 261 / 5,184 |
| Particle and texture only | 181.0 | 5.029 | 8.078 | 9.520 | 16.226 | 200 / 5,430 |
| Particle and texture, original Overlay jar | 183.9 | 5.058 | 7.634 | 9.105 | 13.296 | 127 / 5,516 |
| All three enabled explicitly | 220.6 | 4.219 | 6.397 | 7.914 | 48.363 | 46 / 6,619 |
| Final Zink defaults | 220.2 | 4.221 | 6.487 | 7.946 | 11.739 | 51 / 6,608 |
| Final jars, all three off | 184.0 | 4.963 | 8.036 | 9.526 | 49.099 | 202 / 5,521 |

The final pair gained 19.7% in throughput. The share of intervals longer
than 8.33 ms fell from 3.66% to 0.77%. On defaults, 3,315 of 6,608 frames
exceeded the strict 237 FPS interval and p99.9 was 10.456 ms. The median
was near the limiter, but the full run fell short of sustained 237 FPS.

In a separate run set `ATW_LAB_COMPARE_STENCIL=1` and check for a completed
comparison. Readback invalidates timing. An early prototype missed outer
skin layers that Lunar activates inside its model draw. Its timings were
discarded. The guarded implementation matched all 32 reference masks at
1440p, with 309,641 nonzero pixels in each set and zero pixel differences.
These synthetic players cannot validate every skin, animation or cosmetic.

### 360 FPS investigation

December 20, 2026 on Windows, RTX 4070 and Ryzen 7 7800X3D. The driver
had a global 237 FPS limit and forced vertical sync. A temporary NVIDIA
application profile matched only the marked ATW Vulkan test folder. It
removed the limiter and let the game select vertical sync. G-SYNC stayed
enabled. After testing we removed the profile and verified that the
global 237 FPS, V-Sync and G-SYNC settings matched the original values.
The live lobby result above was recorded with the original cap.

The same offline forest at 2560 × 1440, 12 chunks, ATW pack, nine mods,
15 seconds of warmup and 30 seconds per measurement was used throughout.
The crowd trials rendered all 2,000 test particles every frame. Front
trials placed all 80 synthetic players ahead and swept the camera ±12°.
Spread trials kept 80 loaded around the camera and rotated a full turn
every five seconds. These are different workloads. Each player's render
event is counted even when subsequent depth testing hides fragments.

The [December 21 runs](research/PLAYER_RENDERING_360.md#december-21--full-height-minimap-and-overhangs)
include the full-height map. The updated offline probe rejects a front
trial if player count, player events, billboard calls or display updates
drift on any measured frame. Use the default probe for scored runs.

For diagnostics, set `ATW_LAB_STAGES=1` in the disposable process only.
This samples every 32nd frame and skips unavailable GPU query results.
The camera interval contains the entity and particle intervals. GPU spans
can include idle gaps while the CPU submits work. The model, layer and
name measurements are wall times within entity rendering, summed across
calls per sampled frame. Check call counts before interpreting a zero.
Keep the diagnostic mod out of normal client and release folders.

For a single-process comparison, a scratch candidate can read
`lab.Probe.Run.mode` on the render thread. Use 0 for the unchanged path
and 1 for exactly one change. The ordinary mods ignore this field.
Set `ATW_LAB_PAIRED=1` with the full front workload, fullscreen, rotation
and normal presentation. Leave stage timing and stencil comparison off.
Check that the candidate actually ran in both modes before using its data.
The probe warms both paths for 7.5 seconds each, drains at the boundaries
of eight five-second sweeps in order 01101001, and gives each transition
one second to settle. Only the two final `pairedMode` lines represent a
complete trial. They pool the raw intervals within each mode. Inspect
individual blocks for outliers, repeat promising changes with
`ATW_LAB_PAIRED=reverse` and verify visual parity separately. Use
`ATW_LAB_PAIRED=long` for four 30-second blocks in order 1001 or
`ATW_LAB_PAIRED=long-reverse` for 0110. Check the ordinary integrated
jars in separate launches before changing a default. Keep separate VAOs
when comparing different index buffers.

| Uncapped scene | Player draws/frame | FPS | p50 ms | p99 ms | Over 2.778 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Forest without synthetic players or particles | 0 | 1,187.1 | 0.773 | 1.848 | 64 / 35,613 |
| Front, control | 80 | 233.8 | 4.053 | 6.598 | 7,013 / 7,013 |
| Front, light cache and upload comparison | 80 | 220.7 | 4.073 | 8.566 | 6,620 / 6,620 |
| Front, light cache alone | 80 | 224.1 | 4.088 | 7.921 | 6,722 / 6,722 |
| Front, threaded Mesa requested | 80 | 225.9 | 4.081 | 8.021 | 6,777 / 6,777 |
| Front, control repeat | 80 | 240.6 | 3.919 | 6.681 | 7,220 / 7,220 |
| Spread, control | 28.94 | 415.1 | 2.253 | 4.135 | 1,690 / 12,452 |
| Spread, repeat with render event logging enabled | 28.95 | 418.6 | 2.217 | 4.261 | 1,702 / 12,558 |

Both spread trials exceeded 360 FPS on average, with about 13.6% of
frames over budget. The front trials missed the budget on every frame.
The faster front control needed to shed about 1.38 ms per frame
to average 360 FPS. The [later combined tests](research/PLAYER_RENDERING_360.md#production-runs-at-1440p)
use the same front workload. For a live comparison, use the multiplayer logger's
`drawsPerFrame` alongside the loaded player count. The December live
session predates this counter. That run was capped. See the [later uncapped test](#uncapped-bed-wars-lobby-and-rejoin).

The controls retain the previously qualified Zink optimizations. The
new light cache matched the first 101,178 checked hits in a separate
comparison, but did not improve that early crowded run. Later paired
trials with grouped particles favored reuse. Zink now enables it by
default. Set `ATW_PARTICLE_LIGHT=0` to turn it off. Comparing whole stencil vertex buffers found
no identical uploads and was removed. Requesting `mesa_glthread=true`
did not show a gain, and driver acceptance was unverified. Small differences
between runs cannot establish an improvement. No change to defaults removes
the cap or guarantees the target in multiplayer.

The probe and live logger now count `over360` at nanosecond precision.
The probe also separates time inside `Minecraft.updateDisplay` from the
rest of the frame. This can include event processing. Other calls may wait
for the driver, so subtraction alone cannot estimate unlocked FPS.
For diagnostics in a disposable copy only, `ATW_LAB_NO_PRESENT=1` flushes
commands and pumps messages instead of swapping during the world sample.
It drains the GPU at both measurement boundaries. Its `offscreenFps` metric
does not measure playable FPS. The capped front test measured 219.6 FPS
and the separate no-present run 208.4 offscreen FPS. Neither supports
attributing the entire crowded-scene limit to display presentation.

## Independent Legacy Fabric experiment

The retired build used [VulkanMod-LWJGL3-1.8.9 at 6873050](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/tree/6873050bd0b3012780a268b908d04bc42abbcc04).

Original author: Héctor Octavio Piccone Pacheco

Keep the [HOP Noncommercial License](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/blob/6873050bd0b3012780a268b908d04bc42abbcc04/LICENSE)
and attribution with the build. The source archive, remapped Minecraft game,
ATW pack, assets and assembled packages stay private. Never upload them to the
public source remote.

The standalone Fabric prototype could not load Lunar or the Weave mods.
Its separate launcher, native account handoff, build scripts and duplicate
gameplay code have been retired. The prototype and original notices remain
in the [historical source tree](https://github.com/alextyhwang/ATW-Client/tree/50750d3/scripts/vulkan).
The measurements below concern that prototype only. The Apple silicon
Lunar package still uses its own existing macOS rendering path.

### Archived RTX 4070 singleplayer observations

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
single patch. Neither mode held the 240 Hz budget.
The [earlier GPU replay](benchmarks/RTX4070_VULKAN.md) measures a different workload.

To reproduce the archived prototype only, use a disposable copy with a dedicated `vulkan/saves/vulkanmod_test`
world. Prepend `-Dvulkanmod.autoworld=true` and `-Dvulkanmod.window=1600x900`
on separate lines of `vulkan/launch.args`. AutoWorld changes camera and time.
Use `-Datw.vulkan.present=immediate` for the alternate mode. Check the actual
device, extent, mode and summary in the Windows `vulkan/logs/startup.log`.
Use `-Dvulkanmod.profiler=true` only for separate diagnostics.
