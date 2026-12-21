# ATW performance status

Updated 2026-12-20 for the independent Performance checkout.
Runtime: Lunar Minecraft 1.8.9, Java 17, Weave 1.4.1. This summary records
deployment and evidence; it is not an instruction to enable experiments.

## Retained behavior

See the [240 Hz analysis and backend probe](docs/RENDER_BACKEND_ROADMAP.md)
for the frame budget counts, current Vulkan evidence and Metal test path.

- Guarded name parse cache: installed, independently ON by default. Moving
  Bedwars Practice tests observed 473 to 532 FPS (+12.6%) at windowed 2560x1421;
  crowds varied. [Evidence and limits](docs/NAME_PARSE_PERFORMANCE.md).
- OptiFine Render Regions: retained ON for the tested main profile. Two warmed
  terrain blocks observed 626 to 1,017 FPS (+62.5%), with p99 3.05 to 2.01 ms.
  This is a separate comparison, not additive to the name-cache gain or universal.
  [Qualification](docs/RENDER_REGIONS_QUALIFICATION.md).
- Lean chunk buffers (2026-12-20): Lunar keeps about 30% of the heap as
  preallocated chunk-build buffers (93 builders of ~10 MB with a 3 GB heap).
  `ChunkBufferHook` starts each buffer smaller; vanilla growth enlarges it on
  demand. Same-timing A/B at the menu: direct memory 977 to 256 MB, process
  private memory ~5,420 to ~4,690 MB. A new singleplayer world rendered fully
  with 275 MB direct, no buffer growth and no exceptions. FPS effect not
  measured. Turn off with `-Datw.renderboost.leanChunkBuffers=false`.
- RawInput atomic handoff/vanilla fallback/epoch recovery and minimap UUID
  bookkeeping: installed and tested; no additional FPS, ping or physical
  input-latency gain established. [Multiplayer](docs/MULTIPLAYER_QUALIFICATION.md)
  and [PvP qualification](docs/PVP_RESULTS.md).
- [Crowded scene](docs/VULKAN.md#crowded-lunar-scene) with 80 local players:
  reuse the hidden-player stencil mask, batch map heads, resolve player colors
  once per client tick and skip redundant active chunk squares. A real lobby,
  multiplayer cosmetics and Apple silicon remain unqualified.
- LevelHead label caching: source exists, but the original runtime jar is
  retained pending Hypixel coverage. A rebuild is not approval to install it.

## Experiments remain OFF

Terrain VAO, glyph geometry, GL error polling, reverse encoding, forward hover,
name preparation, synchronous dispatch and trajectory preparation are optional
experiments. Local screens did not establish additional gains. Nameprep and
dispatch passed limited live admission; active bow/pearl trajectory coverage
remains pending. Use [testing controls](docs/PVP_EXPERIMENT_TESTING.md) and the
linked reports before touching these paths. The [Lunar Vulkan option](docs/VULKAN.md)
uses the same profile and Weave jars through a private Mesa Zink runtime.

## Latest package checks

Microsoft sign-in, Lunar account retention and Bedwars Practice joins passed
on BLACKBOX with both normal and fresh Minecraft settings. A later Hypixel
session succeeded with the November package on December 20. The unified
package and different-network coverage remain open.
The fresh-settings FPS sample was VSync-capped, not an optimization comparison.
See [2026-11-02 test](docs/PORTABLE_SMOKE_TEST_20261102.md) and
[portability status](PORTABILITY_TODO.md).

Installed Render Boost SHA-256 at that test:
`bea54349ccfa84bbdcff282788835fd17f16b621e933d34f3a70d3b857c3c975`.
Recheck actual jar hashes after any install; historical counts/hashes live in
the linked qualification reports.
