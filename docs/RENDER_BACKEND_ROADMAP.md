# ATW at 240 Hz

## What still takes too long

A refresh lasts 4.167 ms. Recounting 227,082 saved frame intervals from the
[October comparison](RENDER_REGIONS_QUALIFICATION.md) shows that batching helped
typical frames and p99. The frequency of intervals longer than one refresh
barely moved. A high uncapped FPS can hide that.

| Scene | Render Regions | Samples | FPS | p99 ms | >4.17 ms per second | >8.33 ms per second | >16.67 ms total |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Terrain | Off | 75,095 | 626 | 3.051 | 5.52 | 0.39 | 1 |
| Terrain | On | 61,001 | 1,017 | 2.011 | 5.58 | 0.30 | 0 |
| Lobby | Off | 49,599 | 551 | 3.405 | 5.17 | 0.33 | 1 |
| Lobby | On | 41,387 | 690 | 2.259 | 5.18 | 0.20 | 1 |

Use the six primary terrain captures (blocks 2 and 3) and the five lobby
captures from the linked report. The lobby crowd varied. The ON/OFF labels
come from the recorded OptiFine settings, independent of the CSV filename.
Count each positive frameTimeNs strictly above 1e9 divided by 240, 120 and
60, then divide counts by total elapsed seconds within each group for rates.
Raw counts in table order were 662/47/1, 335/18/0, 465/30/1 and 311/12/1.
These are CPU frame-start intervals that include limiter and driver waits.
They cannot establish dropped presents, GPU time or the cause of a spike.
This is a reanalysis of prior runs. The unified build needs fresh captures.

## Work in priority order

1. **Measure the slow frames.** The existing bounded Render Boost benchmark
   now counts all three thresholds in the summary pass. No new clock calls,
   allocations or logging in the normal frame loop. Use
   `/atwboost bench 30 10 moving` on a repeatable terrain route and a crowded
   lobby, and stationary mode for a quiet control. Preserve the
   [retained Windows profile](../ATW_RENDER_BOOST.md), including Render
   Regions, guarded name parsing and lean chunk buffers. Verify actual
   activation. Lean buffers cut measured menu direct memory from 977 to
   256 MB. Their FPS effect remains unknown.
2. **Separate CPU, GPU and presentation.** Compare equal-duration uncapped
   captures, then test 240 Hz pacing independently at fixed physical size,
   distance, driver, VSync and visible features. Use a separate Windows
   [PresentMon](https://github.com/GameTechDev/PresentMon) capture and check
   that the game process produces usable present records. Correlate a
   diagnostic JVM recording with GC pauses, chunk uploads and long HUD
   frames. Keep profilers out of the final timing trials. Check actual
   display cadence and input queue age before choosing a cap.
3. **Optimize the measured bottleneck.** For chunk stalls, track queue age,
   upload bytes and stale results, then budget uploads while prioritizing
   visible sections. For HUD spikes, measure player classification, label
   work and minimap dirty uploads independently. Reuse tick data only with
   world, team, resource and visibility invalidation. Keep camera yaw and
   marker interpolation per frame. Preserve the retained LevelHead binary.
4. **Compare one change at a time.** Establish same-build noise first. Run
   alternating OFF/ON pairs in both orders. Report per-run p99, p99.9,
   spikes per second, memory, startup and input responsiveness. Reject
   visual changes and regressions larger than the baseline variation.
   Recheck after reload, reconnect, resize and fullscreen. Keep new
   experiments opt-in. A Hypixel result needs its own test.
5. **Protect the small install.** The [full Windows export](PORTABLE.md)
   includes music, the optimized ATW pack and Java 17, and sizes memory on
   the target PC. Measure cold starts separately for NTFS compression.
   Keep graphics research dependencies out of the portable runtime.

## How to try Vulkan and Metal

Keep Lunar 1.8.9, OptiFine and Weave together. The [Windows Zink path](VULKAN.md#lunar-and-weave-on-windows)
uses the standard launcher flow and leaves the profile in place. The independent
Legacy Fabric experiment cannot satisfy Lunar compatibility. For the next
comparison, repeat the same route and camera turns in a busy lobby, controlling
visible player count, cosmetics, display mode, pack, and HUD caching. Collect
client p95/p99 and presented frames separately. Check tab, nametags, mouse
input, hit delay, ledges, expanded map and reloads before changing defaults.
Mac needs its own Lunar-compatible driver path and hardware validation.

The [RTX 4070 terrain replay](benchmarks/RTX4070_VULKAN.md) measured both
backends on the same two views. The 432-draw Vulkan pass saved about
0.016 ms at 1440p. The highest-value remaining question is how much time
Lunar spends preparing and submitting each frame on the CPU.

The shipping game uses [LWJGL 2 desktop OpenGL](research/WEAVE_RENDER_CONSTRAINTS.md).
Lunar and OptiFine use legacy state, display lists and custom transformations.
ATW's hidden-player pass reads populated world depth, preserves a stencil mask
through the normal player draw and consumes it once. Blending a native terrain
image with OpenGL entities loses that information. Keep the full OpenGL path
available at startup and use one presenter.

| Approach | Next decision |
| --- | --- |
| Windows OpenGL | Keep shipping it. Use the current client as the visual and timing control. |
| [Mesa Zink](https://docs.mesa3d.org/drivers/zink.html) | Verified Windows context creation, NVIDIA Vulkan selection, live map shader and local world via Lunar. Measure first-use stalls, driver updates and multiplayer frame pacing. |
| Native Vulkan or D3D12 | Test a recorded opaque terrain workload with identical geometry, fog, lighting, upload traffic and draw order. Compare CPU submission and GPU timestamps. A full replacement must also cover translucent geometry, entities, cosmetics, particles, hand, fonts, HUD and window lifecycle. |
| [Metal](https://developer.apple.com/documentation/metal/migrating-opengl-code-to-metal) | Apple recommends migrating from deprecated OpenGL. Run the same test on Apple silicon, then validate Retina sizing, drawable lifetime, depth/stencil and sustained thermal performance against the [Mac integration map](MAC_RENDER_INTEGRATION.md). |
| Vulkan over Metal | [Khronos recommends KosmicKrisp](https://www.khronos.org/blog/from-portability-to-conformance-a-new-chapter-for-layered-vulkan-on-apple) for supported Apple silicon. It takes Vulkan input, so the existing GL calls still need a frontend. |
| [ANGLE](https://github.com/google/angle) | Its OpenGL ES frontend cannot directly consume the game's desktop compatibility calls. |

## Offscreen test on 2026-12-20

[The standalone probe](../scripts/probe_render_backend.py) uses
[wgpu-py](https://wgpu-py.readthedocs.io/en/stable/guide.html) to exercise
multiple hardware backends with one shader and an exact CPU reference.
In a disposable development virtual environment install `wgpu==0.33.0`,
then run `python scripts/probe_render_backend.py Vulkan`. Other choices are
`D3D12`, `OpenGL` and `Metal`. The probe checks the selected backend and
rejects CPU adapters.

All 4,096 pixels matched on Vulkan and D3D12 on the RTX 4070 and AMD Radeon
integrated GPU, and on OpenGL on the RTX 4070. The test covers occlusion,
color-write suppression, stencil persistence across the visible draw and
one-time mask consumption. Metal remains untested. This synthetic geometry
uses a single native API per run. It establishes no Lunar integration,
cross-API sharing, presentation timing or speedup.

A Rust renderer could use the same kind of backend abstraction for whole
batches. Keep Java in charge of game objects and lifecycle until profiling
identifies work worth transferring. A native boundary per block or draw would
add calls, copies and synchronization to the very path being optimized.
