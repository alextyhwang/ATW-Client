# Renderer and mod trials

## Field, December 24, 2026

First-party GitHub repositories and Modrinth project records, including older projects with relevant ideas. The date is the repository's last push or the project's last update, in UTC.
Numbers here come from the authors unless marked ATW. A dash means no useful comparable number found. X searches yielded no attributable benchmark for these builds.
Ranges give endpoints, with gaps. Use the [pins](../../scripts/versions/speedmods.json) for actual combinations.
W covers Windows, L Linux, M Apple silicon. A platform here is a possible target, not a successful launch.

| Candidate | Versions | Systems | Licence | Updated | Claimed result | Fit with Lunar and ATW |
|---|---|---|---|---|---|---|
| [cesium](https://github.com/BrandonHowe/cesium) | 1.8.9 | WL | MIT | 2026-12-24 | 168 → 620 FPS in a lobby on Forge | Most promising legacy source to study. Forge hooks need porting to Weave. Requires exact OptiFine M5 for integration, steps aside for packs. |
| [ichor](https://github.com/Anti-2k/ichor) | 1.8.9 | WL | MIT | 2026-12-23 | Forest 1426 → 1949, particles 1100 → 1053 | Requires Lich, disables itself with OptiFine. Linux untested by author. |
| [luka-vulkan](https://github.com/lukalul/luka-vulkan) | 1.8.9 | WL | AGPL-3.0 | 2026-12-23 | – | Astatine fork for a different client. No drop-in loader. |
| [bridge](https://github.com/stein-project/bridge) | 1.8.9 | WL | MPL-2.0 | 2026-12-19 | – | Java 25 and LWJGL 3 versus Lunar's Java 17 and LWJGL 2. |
| [mc189-dx11](https://github.com/idea64-dev/mc189-dx11) | 1.8.9 | W | unlisted | 2026-11-08 | – | Separate C++ client. No licence found. Exclude. |
| [metalgldrv](https://github.com/bomberfish/metalgldrv) | 1.20.2–26.3 | M | MIT | 2026-10-19 | – | Fabric GL replacement with MetalFX. Needs macOS 26. Test native first with Sodium and Iris. Check SDL separately. |
| [mercury](https://github.com/pparanoiidd/mercury) | 1.19–26.x | M | LGPL-3.0 | 2026-12-19 | M3 Pro 228 → 448, Complementary 84 → 139 | GL only. Candidate where Pure Metal is absent. Build from reviewed source. |
| [Slipstream](https://modrinth.com/mod/slipstream) | see releases | M | MIT | 2026-12-21 | Up to 3× when presentation limits | Check focus, resize and end-to-end delay. |
| [Pure Metal](https://modrinth.com/mod/pure-metal) | 26.3–26.4.1 | M | Apache-2.0 | 2026-12-24 | ATW 847/434 turning on 26.4.1 | Baseline. Stock conflicts with Iris. Render scale rests with shader packs in ATW's build. |
| [macos-metal-shaders](https://github.com/LaTruellePT/macos-metal-shaders) | 26.4 | M | Apache-2.0 | 2026-12-15 | ATW 63/56 with Complementary Medium | Iris part in ATW's build. Leave extra frame in flight out. |
| [mcopt-metal](https://github.com/thibaud360/mcopt-metal) | 26.2 | M | Apache-2.0 | 2026-12-15 | – | Separate from the earlier mcopt trial. Check Sodium and shader fork. |
| [Cadence](https://github.com/BattledGamerCF/Cadence) | 26.3 | M | Apache-2.0 | 2026-12-20 | – | Replaces Sodium and Iris, starts external programs. Exclude. |
| [Sodium](https://modrinth.com/mod/sodium) | 1.16.5–26.4.1 | WLM | Polyform-Shield-1.0.0 | 2026-12-08 | – | Baseline. Lunar patches it. Retest integrations at each branch change. |
| [Nvidium](https://modrinth.com/mod/nvidium) | 1.19.4–26.4.1 | WL | LGPL-3.0-only | 2026-12-23 | – | NVIDIA Turing or later for GL, requires matching Sodium. Check backend on 26.x and confirm it yields to active Iris packs. |
| [alphadium](https://github.com/R7CE4/alphadium) | 1.21.11 | WL | LGPL-3.0 | 2026-03-23 | – | Nvidium fork for Sodium 0.8.6. Our pin is 0.8.15. |
| [Acedium Sodiumized](https://modrinth.com/mod/acedium-sodiumized) | 1.21.1 | WL | GPL-3.0-only | 2026-09-07 | – | NeoForge only. |
| [Nvidium-vk](https://github.com/Svffer/Nvidium-vk) | 26.2 | WL | LGPL-3.0 | 2026-11-07 | – | NeoForge only. |
| [Radionium](https://github.com/Kasijo/Radionium) | 1.21.1 | WL | LGPL-3.0 | 2026-10-02 | – | AMD mesh shaders on VulkanMod. Replaces Sodium. |
| [Meshelium](https://github.com/ajz811/Meshelium) | 26.2–26.3 | WL | LGPL-3.0 | 2026-11-26 | 1621 → 2437 at 12 chunks against vanilla Vulkan | Requires mesh shaders. Sodium integration asks for 0.9.2, matching 26.2 only. Compare against Sodium itself. |
| [Polydium (VulkanMod+)](https://modrinth.com/mod/polydium) | 1.21.1–26.4.1 | WL | Polyform-Shield | 2026-12-22 | +40% with OneClient | Vulkan backport for 1.21.11–26.1.2. Verify exact loader and renderer, outline colors and shader fallback. |
| [VulkanMod](https://modrinth.com/mod/vulkanmod) | 1.18.2–26.1.2 | WL | LGPL-3.0-only | 2026-06-14 | – | Swapped team outline colors in ATW. Replaces Sodium, BBE and Iris. |
| [Not Enough Vulkan](https://modrinth.com/mod/not-enough-vulkan) | 1.21.1–26.1.2 | WL | LGPL-3.0-only | 2026-10-03 | – | Sodium fork. Verify mixin overlap with Lunar before testing. |
| [Embeddium](https://modrinth.com/mod/embeddium) | see releases | WL | LGPL-3.0-only | 2025-01-24 | – | Different Sodium fork. Check loader, no simple substitution. |
| [Canvas Renderer](https://modrinth.com/mod/canvas) | 1.17.1–1.19.x | WLM | LGPL-3.0-only | 2024-01-21 | – | Different terrain and shader API. Cannot carry the Iris baseline. |
| [voxy](https://modrinth.com/mod/voxy) | 1.20.4–26.3 | WL | All-Rights-Reserved | 2026-12-09 | – | LOD changes distant geometry. Separate distance experiment only. |
| [Distant Horizons](https://modrinth.com/mod/distanthorizons) | 1.16.5–26.4.1 | WLM | LGPL-3.0-only | 2026-12-24 | – | LOD adds distant ground and storage. Match distance and picture. |
| [RenderPulse](https://github.com/miki8461/RenderPulse) | 1.20.1, 1.21.1, 1.21.11 | WL | MIT | 2026-12-09 | 33.6 → 77.6 with 75% FSR on Forge | Inspect Fabric instancing and particle paths separately. Caching risks stale HUD. |
| [Mercurizer](https://modrinth.com/mod/mercurizer) | 1.21–26.4.1 | WL | ARR-ME | 2026-12-24 | +24–27% UHD 630 at 66% scale | Changes distant leaves and mesh. Exclude those shortcuts. |
| [GGTU](https://modrinth.com/mod/ggtu) | 1.16.5–26.4 | WL | All-Rights-Reserved | 2026-12-16 | – | Needs Sodium and Iris. Only consider upscaling with generation disabled. |
| [Purescale](https://modrinth.com/mod/purescale) | 1.16.5–26.4.1 | WL | Apache-2.0 | 2026-12-19 | – | No source link in project record. Exclude until reviewable. |
| [Particle Core](https://modrinth.com/mod/particle-core) | 1.20–26.4.1 | WLM | MIT | 2026-12-09 | Author's particle profile 41 → 16% CPU in world rendering | Keep all particles. Test together with Kotlin and Fzzy Config. |
| ["Faster" Particle Collisions](https://modrinth.com/mod/faster-particle-collisions) | 1.20–1.21.1 | WLM | Apache-2.0 | 2024-10-15 | – | Compare particle paths, limited version range. |
| [Exordium](https://modrinth.com/mod/exordium) | 1.18.2–26.1.2 | WLM | GPL-3.0-only | 2026-04-20 | – | Lower HUD refresh changes responsiveness. Exclude. |
| [ThreadTweak](https://modrinth.com/mod/threadtweak) | 1.20–1.21.11 | WLM | MIT | 2026-02-20 | – | Compare worker priority in flight without queueing input. |
| [Concurrent Chunk Management Engine (Fabric)](https://modrinth.com/mod/c2me-fabric) | 1.17.1–26.4.1 | WLM | LGPL-3.0-only | 2026-12-23 | – | Integrated server and chunk generation. Cannot infer multiplayer FPS. |
| [Noisium](https://modrinth.com/mod/noisium) | 1.20–1.21.6 | WLM | LGPL-3.0-only | 2025-06-24 | – | World generation, same caveat. |
| [Fastload](https://modrinth.com/mod/fastload) | 1.18.2–1.20.1 | WLM | LGPL-2.1-only | 2023-08-15 | – | World entry timing. Guard against showing incomplete terrain. |
| [FastQuit](https://modrinth.com/mod/fastquit) | 1.17.1–26.3 | WLM | MIT | 2026-07-30 | – | World exit, no steady-state benefit. |
| [Lithium](https://modrinth.com/mod/lithium) | 1.16.5–26.4.1 | WLM | LGPL-3.0-only | 2026-12-17 | – | Pinned where compatible. Simulation and data structures. |
| [ImmediatelyFast](https://modrinth.com/mod/immediatelyfast) | 1.18.2–26.4.1 | WLM | LGPL-3.0-or-later | 2026-12-24 | – | Pinned where compatible. Batching. Check invisible outline tint. |
| [Entity Culling](https://modrinth.com/mod/entityculling) | 1.16.5–26.4.1 | WLM | tr7zw-Protective-License | 2026-12-08 | – | Pinned where compatible. Check hidden players with outlines. |
| [More Culling](https://modrinth.com/mod/moreculling) | 1.18.2–26.4 | WLM | GPL-3.0-only | 2026-12-09 | – | Pinned where compatible. Exclude 1.20 for Sodium compatibility. |
| [FerriteCore](https://modrinth.com/mod/ferrite-core) | 1.16.5–26.4.1 | WLM | MIT | 2026-03-24 | – | Pinned where compatible. Memory. |
| [BadOptimizations](https://modrinth.com/mod/badoptimizations) | 1.19.2–26.4.1 | WLM | ISC | 2026-12-08 | – | Pinned where compatible. Client work. |
| [Krypton](https://modrinth.com/mod/krypton) | 1.16.5–26.4 | WLM | LGPL-3.0-only | 2026-12-10 | – | Pinned where compatible. Networking. No packet timing changes allowed. |
| [ModernFix](https://modrinth.com/mod/modernfix) | 1.16.5–26.1.2 | WLM | LGPL-3.0-only | 2026-12-24 | – | Pinned where compatible. Keep buffer leak fix disabled. |
| [ModernFix-mVUS](https://modrinth.com/mod/modernfix-mvus) | 1.21.5–26.4.1 | WLM | LGPL-3.0-only | 2026-12-24 | – | Pinned where compatible. Check exact fork and mixins. |
| [ScalableLux](https://modrinth.com/mod/scalablelux) | 1.21–26.4.1 | WLM | LGPL-3.0-only | 2026-12-17 | – | Pinned where compatible. Lighting. Exclusive with Starlight and Phosphor. |
| [Starlight (Fabric)](https://modrinth.com/mod/starlight) | 1.17.1–1.20.4 | WLM | LGPL-3.0-only | 2023-12-10 | – | Pinned where compatible. Lighting alternative. |
| [Phosphor](https://modrinth.com/mod/phosphor) | 1.16.5–1.19.4 | WLM | LGPL-3.0-only | 2022-06-14 | – | Pinned where compatible. Lighting alternative. |
| [LazyDFU](https://modrinth.com/mod/lazydfu) | 1.16.5–1.20.6 | WLM | MIT | 2022-06-08 | – | Pinned where compatible. Startup. |
| [Better Block Entities](https://modrinth.com/mod/better-block-entities) | 1.21–26.4.1 | WLM | LGPL-3.0-or-later | 2026-12-24 | – | Pinned where compatible. Block entities. Check signs. |
| [Iris Shaders](https://modrinth.com/mod/iris) | 1.16.5–26.4.1 | WLM | LGPL-3.0-only | 2026-12-17 | – | Pinned where compatible. Shader fallback. Excludes stock Pure Metal. |
| [Indium](https://modrinth.com/mod/indium) | 1.16.5–1.21.1 | WLM | Apache-2.0 | 2025-02-25 | – | Pinned where compatible. Older Sodium bridge. |
| [Continuity](https://modrinth.com/mod/continuity) | 1.17.1–26.4.1 | WLM | LGPL-3.0-only | 2026-09-16 | – | Pinned where compatible. Connected textures. |
| [[ETF] Entity Texture Features](https://modrinth.com/mod/entitytexturefeatures) | 1.16.5–26.4.1 | WLM | LGPL-3.0-only | 2026-12-20 | – | Pinned where compatible. Pack features. |

## Groups and expectations

These are test strata, not evidence that two versions perform alike. Check both sides of a boundary before carrying a choice across it. The full list is in
[versions.json](../../scripts/versions/versions.json). See [existing measurements](../archive/VERSIONS_MEASUREMENTS_2026-12.md) and [Metal](../METAL.md) for the controls.

* 1.8.9 uses Weave. Keep Zink on Windows and native GL on Linux as controls. Classic Mac work is separate.
* 1.16.5 and 1.17.1 have Sodium 0.2 and 0.3 respectively. 1.18.2 through 1.20 use 0.4. Expect the pinned sets to lead on GL.
* 1.20.1 through 1.20.6 use 0.5. Split after 1.20.1 for metalgldrv. Compare Mercury where supported on the Mac.
* 1.21 and 1.21.3 through 1.21.5 use 0.6. **1.21.1 uses 0.8** and needs its own check. 1.21.6 through 1.21.10 use 0.7, with HUD caching off on 1.21.6 and 1.21.7.
* 1.21.11 through 26.1.1 use 0.8. Split at 26.1 for Java, names and GC. 26.1.2 moves to 0.9. Check Polydium on Windows and Linux, Mercury and metalgldrv on the Mac.
* 26.2 has optional Vulkan, 26.3 moves to SDL and enables Pure Metal on the Mac, 26.4 and 26.4.1 default to Vulkan on Windows and Linux. Check both 26.4 builds for differing Iris support.
  Expect Pure Metal to lead on Apple silicon. Test Nvidium for NVIDIA terrain separately from the entity-heavy lobby.

## Parts by family

Each cell applies to Windows, Linux and Mac unless qualified W, L or M. A name means present where pinned, with gaps per
[speedmods.json](../../scripts/versions/speedmods.json). A question mark means missing or unmeasured. An em dash means unnecessary for that path.
The 1.8.9 Mac renderer belongs to [its own study](metal-1.8.9.md). Classic here covers W and L.
The newer columns split at Sodium 0.5, the graphics API changes and the native Vulkan default. Check the exceptions above.

| Work | 1.8.9 | 1.16.5–1.20 | 1.20.1–1.21.11 | 26.1–26.2 | 26.3 | 26.4–26.4.1 |
|---|---|---|---|---|---|---|
| Ground | Render Regions, W +62% in terrain trial | Sodium | Sodium, Nvidium? WL | Sodium, Meshelium? 26.2 WL | Sodium, Nvidium? WL | Sodium, Nvidium? WL |
| Crowd | GPU skins W, armor? | Entity Culling | Entity Culling | Entity Culling | Entity Culling | Entity Culling |
| Names | Render Boost and Overlay | batch? | batch? | batch? | batch? | batch? |
| HUD | Lunar, LevelHead | Lunar | Lunar except 1.21.6/7 | Lunar | Lunar | Lunar |
| Particles | light and vertex batches W | ImmediatelyFast where pinned | ImmediatelyFast, Particle Core? | same | same | same |
| Signs and chests | cache? | cache? | Better Block Entities from 1.21 | BBE | BBE | BBE |
| Visibility | OptiFine, earlier neighbor check? | Entity Culling | More Culling where pinned | Entity Culling | Entity Culling | Entity Culling |
| Chunk building | smaller buffers | Sodium | Sodium | Sodium | Sodium | Sodium |
| Light | OptiFine | Phosphor or Starlight | Starlight or ScalableLux | ScalableLux | ScalableLux | ScalableLux |
| Network | stock protocol | Krypton where pinned | Krypton where pinned | check pin | check pin | check pin |
| Memory | G1 | G1, FerriteCore | G1, FerriteCore | ZGC, FerriteCore | same | same |
| Start | Classic | class archive, LazyDFU | archive, ModernFix | archive, ModernFix | same | same |
| Upscaling | pack-safe path? | pack-safe path? | MetalFX? M, shader path? WL | same | Pure Metal M without Iris, WL? | same |
| Driver | Zink W, native GL L | GL | GL, Mercury? M | GL, Vulkan optional 26.2 | GL WL, Pure Metal M | Vulkan WL, Pure Metal M |

Gains belong to their [original scenes](../PERFORMANCE.md) and [tested versions](../archive/VERSIONS_MEASUREMENTS_2026-12.md). No cell implies a lobby win.

## Port priorities

Estimates for one developer, before qualification. No measured ATW gain yet. Rank again after profiling the lobby.

1. Reuse an existing player, armor or label draw across similar entities. Days per path on 1.8.9, weeks across modern pipelines. At most the measured cost of that path can be saved.
2. Bring the Iris adapter to adjacent Pure Metal builds. Several days per Iris generation. The nearest measured result is [26–38% higher shader averages](../research/shaders-everywhere.md) on 26.4.1.
3. Test the 1.8.9 Vulkan port in parts. Weeks for Forge hooks, fixed-function state and fallback, then separate OptiFine work. The published Forge result includes a much weaker baseline.
4. Port mesh terrain to older Sodium only if time in terrain dominates. Weeks per incompatible Sodium family. Mesh shaders cannot reduce player, label or shadow draw costs.
