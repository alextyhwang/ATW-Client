# ATW performance status

Updated 2026-12-21 for the independent Performance checkout.
Runtime: Lunar Minecraft 1.8.9, Java 17, Weave 1.4.1. This summary records
deployment and evidence; it is not an instruction to enable experiments.

## Retained behavior

See the [240 Hz analysis and backend probe](docs/archive/RENDER_BACKEND_ROADMAP.md)
for the frame budget counts, current Vulkan evidence and Metal test path.

- Guarded name parse cache: installed, independently ON by default. Moving
  Bedwars Practice tests observed 473 to 532 FPS (+12.6%) at windowed 2560x1421;
  crowds varied. [Evidence and limits](docs/archive/NAME_PARSE_PERFORMANCE.md).
- OptiFine Render Regions: retained ON for the tested main profile. Two warmed
  terrain blocks observed 626 to 1,017 FPS (+62.5%), with p99 3.05 to 2.01 ms.
  This is a separate comparison, not additive to the name-cache gain or universal.
  [Qualification](docs/archive/RENDER_REGIONS_QUALIFICATION.md).
- Lean chunk buffers (2026-12-20): Lunar keeps about 30% of the heap as
  preallocated chunk-build buffers (93 builders of ~10 MB with a 3 GB heap).
  `ChunkBufferHook` starts each buffer smaller; vanilla growth enlarges it on
  demand. Same-timing A/B at the menu: direct memory 977 to 256 MB, process
  private memory ~5,420 to ~4,690 MB. A new singleplayer world rendered fully
  with 275 MB direct, no buffer growth and no exceptions. FPS effect not
  measured. Turn off with `-Datw.renderboost.leanChunkBuffers=false`.
- RawInput atomic handoff/vanilla fallback/epoch recovery and minimap UUID
  bookkeeping: installed and tested; no additional FPS, ping or physical
  input-latency gain established. [Multiplayer](docs/archive/MULTIPLAYER_QUALIFICATION.md)
  and [PvP qualification](docs/archive/PVP_RESULTS.md).
- [Crowded scene](docs/VULKAN.md#crowded-lunar-scene) with 80 local players:
  reuse the hidden-player stencil mask, batch map heads, resolve player colors
  once per client tick and skip redundant active chunk squares.
- The Windows launcher uses Mesa Zink by default. It batches player stencil
  geometry, packs standard particle vertices and accelerates texture reads.
  [Offline 1440p stress test](docs/VULKAN.md#particle-and-crowd-stress-test)
  with 80 players and 2,000 particles measured 184.0 to 220.2 FPS with the
  earlier jars. The later combined tests below include additional changes.
- LevelHead caches label text and reuses the sidebar check within a frame.
  The combined [Hypixel retest](docs/VULKAN.md#live-retest-with-the-zink-defaults)
  measured 235.3 FPS over 100 warmed seconds at 1440p with a 237 FPS cap.
  The earlier session measured 183.7 FPS. Player populations varied. A
  match, full cosmetic coverage and Apple silicon remain unverified.
- [Player rendering](docs/archive/research/PLAYER_RENDERING_360.md#implementation-and-qualification)
  uses static GPU meshes, joined compatible skin draws and cached Lunar
  nametag widths on Zink. [Instanced player masks](docs/archive/research/PLAYER_RENDERING_360.md#sustained-comparison-and-installation)
  gained about 2.1% in two sustained comparisons within the same process.
  Separate launches were inconclusive.
- The [combined Zink tests](docs/archive/research/PLAYER_RENDERING_360.md#production-runs-at-1440p)
  use grouped particle vertices, per-pass light reuse, a shader for team
  colors and two shortcuts for Lunar nametags. On the measured Windows
  Ryzen 7 7800X3D, the Vulkan launcher also moves game workers off the
  client thread's core. Other CPU models keep their prior scheduling.
  The earlier offline test averaged **362.7 FPS** with 80 simulated players
  and 2,000 particles per frame at 1440p. [Three runs with the standard
  launcher](docs/VULKAN.md#standard-launcher-verification) averaged **351.0 FPS**.
  In the latter series 20.6% of frames exceeded 2.778 ms.
  The [live Bed Wars test](docs/VULKAN.md#uncapped-bed-wars-lobby-and-rejoin)
  with the corrected map averaged 374.5 FPS on direct join and 192.5 FPS
  after returning from the idle room. Both samples lasted 70 warmed seconds
  with players visible. The regular 237 FPS limit remains intact.

## Other experiments and historical controls

The [360 FPS investigation](docs/VULKAN.md#360-fps-investigation) measured
the same 80 loaded players at different camera angles with a temporary
driver override. The spread scene averaged over 360 FPS, while drawing all
80 in front averaged 233.8–240.6 FPS. The multiplayer logger
records player render events per frame
and intervals over 1/360 second separately from loaded population.

Terrain VAO, glyph geometry, GL error polling, reverse encoding, forward hover,
name preparation, synchronous dispatch and trajectory preparation are optional
experiments. Local screens did not establish additional gains. Nameprep and
dispatch passed limited live admission; active bow/pearl trajectory coverage
remains pending. Use [testing controls](docs/archive/PVP_EXPERIMENT_TESTING.md) and the
linked reports before touching these paths. The [Windows Vulkan runtime](docs/VULKAN.md)
uses the same profile and Weave jars through a private Mesa Zink runtime.

## Latest package checks

Microsoft sign-in, Lunar account retention and Bedwars Practice joins passed
on BLACKBOX with both normal and fresh Minecraft settings. A later Hypixel
session succeeded with the November package on December 20. The standard
Windows package passed full release verification and offline world tests.
Live play with this exact launcher and different-network coverage remain open.
The fresh-settings FPS sample was VSync-capped, not an optimization comparison.
See [2026-11-02 test](docs/archive/PORTABLE_SMOKE_TEST_20261102.md) and
[portability status](docs/archive/PORTABILITY_TODO.md).

Installed Render Boost SHA-256 at that test:
`bea54349ccfa84bbdcff282788835fd17f16b621e933d34f3a70d3b857c3c975`.
Recheck actual jar hashes after any install; historical counts/hashes live in
the linked qualification reports.
