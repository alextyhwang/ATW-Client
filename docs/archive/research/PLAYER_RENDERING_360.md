# Where 1.8.9 spends time drawing players

December 20–21, 2026 · Windows · Lunar 1.8.9 · OptiFine · Weave 1.4.1 · Java 17 · Mesa Zink · NVIDIA RTX 4070

**December 21 result.** The [installed defaults](#production-runs-at-1440p)
averaged **362.7 FPS** across three uncapped 30-second offline runs.
The regular NVIDIA profile still limits play to 237 FPS.

## Goal and decision

Average 360 FPS at 2560 × 1440 with 12 chunks, the ATW pack, all nine mods, 80 nearby players and 2,000 particles. Keep normal skins, armor, equipment, cosmetics, labels, the minimap and the exact through-wall silhouette. Preserve motion interpolation, depth order and callbacks. A frame has **2.778 ms**. The faster [uncapped front control](../VULKAN_MEASUREMENTS.md#360-fps-investigation) took 4.156 ms on average. That baseline needed to lose **1.38 ms**, roughly 17 µs per player if the whole gain comes from drawing 80 players. Report p99 and missed budgets separately from the mean.

**Initial approach.** Start with the mask that ATW builds for each player. Measure a second change inside the ordinary textured body draw. Keep the surrounding Lunar renderer. Removing chams altogether gets close to the budget in this test, but it loses a required feature. Making the mask cheaper will recover only part of the measured difference. The measurements below informed the [implementation and qualification](#implementation-and-qualification) at the end of this report.

## What the 1.8.9 code actually does

The mapped client used for inspection has SHA-256 `5AD2DBBB9B86929011A8F0BB30F892899C245919342C94976E9407E32B4FCEFF`. Reproduce the inspection locally using the JDK and the generated MCP bindings. Substitute the classes in the table below as needed.

```powershell
$game = 'weave-mods/optimal-zone/.gradle/weave/client-mcp-named.jar'
& runtime/java/bin/javap.exe -classpath $game -c -p net.minecraft.client.renderer.entity.RenderPlayer
```

| Work | Methods to inspect | Implication |
| --- | --- | --- |
| Terrain | `EntityRenderer.renderWorldPass`, `RenderGlobal.setupTerrain`, `renderBlockLayer`, `RenderChunk.rebuildChunk`, `VboRenderList.renderChunkLayer` | Chunk rebuilds generate meshes. An unchanged view reuses buffers for visible sections grouped by render layer. Thousands of blocks do not each need a Java renderer call. Changes, uploads, transparency and long view distances still cost time. |
| Player selection | `RenderGlobal.renderEntities`, `RenderManager.shouldRender`, `Render.shouldRender`, `renderEntitySimple`, `renderEntityStatic`, `doRenderEntity` | Distance and camera-frustum checks remove some work. A wall can hide pixels only after the CPU has already prepared a draw. The number of loaded players is a poor substitute for render activity. |
| Player body | `RenderPlayer.doRender`, `RendererLivingEntity.doRender`, `renderModel`, `ModelPlayer.render`, `ModelBiped.render`, `ModelRenderer.render` | Skin visibility, pose, held-item state and transforms are specific to each draw. The mapped adult path can visit six primary parts, headwear and five more outer parts. It replays compiled lists. `ModelBox` and `TexturedQuad` generation in `compileDisplayList` is largely setup work. |
| Extras | `RendererLivingEntity.renderLayers`, `Render.doRender`, `renderName`, `RenderManager.doRenderEntity` | Equipment, cape, head, arrows, labels, shadows and fire have different conditions. A bare synthetic player is a weak test of cosmetics and gear. |

Twelve enabled parts times 80 players is up to 960 base part list calls on that vanilla path. It is **not a measured Vulkan draw count**. October local post-transformation captures show Lunar render redirects, component-based labels, Weave pre/post events and OptiFine branches. The installed stack can replace or bypass vanilla methods. [Mesa Zink](https://docs.mesa3d.org/drivers/zink.html) emits Vulkan commands from the existing graphics stream. It has no knowledge of which skin, skeleton, team or event may legally be combined with the next one.

## What ATW adds

[Overlay registration](../../../weave-mods/optimal-zone/src/main/java/com/atw/optimalzone/OptimalZoneMod.java) keeps the minimap and the player render callbacks separate. [OccludedPlayerRenderer](../../../weave-mods/optimal-zone/src/main/java/com/atw/optimalzone/render/OccludedPlayerRenderer.java) does the following for an eligible ordinary player.

1. Before the normal draw, capture graphics state, clear stencil and test for fragments behind existing depth. Write a 1.07× outline and a 1.00× fill with color writes off.
2. Keep Lunar's single textured render, including layers, inside the polygon offset. It is important for through-wall appearance.
3. After the draw, resolve the two stencil values to team colors. The fast path uses two enclosing strips. Each successful stencil test zeros that sample. Fog, shaders and certain poses can require model replay. Clear stencil again and restore state.

[StencilBatch](../../../weave-mods/optimal-zone/src/main/java/com/atw/optimalzone/render/StencilBatch.java) already uploads 288 positions once for the two mask draws of an admitted player. With 80 admissions that is 276,480 bytes per frame, 80 streaming uploads and 160 mask draws. There can also be 160 regular stencil clears and 160 color strips in a fully eligible frame. These are structural counts. They do not imply full-screen memory writes or a measured stall for every driver call. Some players take the slower fallback. When Lunar initially hides the outer skin, a reference draw must demonstrate its transition within the current tick before batching is allowed. The [previous mask validation](../VULKAN_MEASUREMENTS.md#particle-and-crowd-stress-test) caught a real error here.

## New measurements

These are **offscreen client-frame intervals**. The global 237 FPS profile stayed in place. The [offline probe](../../../scripts/vulkan/lunar/Probe.java) was extended only in local scratch space for this research. No swap was performed during sampling. Commands were flushed and messages pumped each frame, with GPU completion at measurement boundaries. This includes CPU and driver effects and does not isolate GPU time. No account, server, multiplayer automation or production settings were used.

The disposable copy matched the nine pinned jars before instrumentation. It loaded the ATW pack, 12 chunks, 2560 × 1440, a five-second camera sweep, 80 default-skin player events and 2,000 particle draws in **every measured frame**. The runs warmed up for 15 seconds. Each condition ran for five seconds, with one second between blocks. Means pool elapsed time divided by frame count, with block ranges shown to expose variability. Each diagnostic comparison is within its own process. Avoid comparing the raw times to the earlier uncapped trials or adding deltas as if they were independent.

### First run — ordinary mod settings

Only the disposable instance's chams and minimap flags changed. Other features and mods were held fixed. Four blocks per combination, in order `ABCD DCBA BADC CDAB`.

| Mode | Chams | Minimap | Frames | Mean ms | Five-second means, ms |
| --- | --- | --- | ---: | ---: | ---: |
| A | On | On | 4,276 | 4.680 | 4.171–5.198 |
| B | Off | On | 6,845 | 2.924 | 2.661–3.412 |
| C | Off | Off | 7,661 | 2.612 | 2.493–2.745 |
| D | On | Off | 4,849 | 4.128 | 3.794–5.274 |

With the map enabled, removing chams saved **1.76 ms** on average. With it disabled the difference was **1.52 ms**. The ranges overlap more for the map. This supports prioritizing chams. It does not assign the whole difference to any individual GL operation. Changing depth and polygon offset can change how much of the normal model reaches the framebuffer.

### Second run — separating stages

A disposable diagnostic overlay and test hook temporarily omitted individual calls. These deliberately incomplete images cannot be used for play. The full control ran at the start, middle and end. Other conditions ran twice in reverse order. The minimap stayed on.

| Diagnostic | Mean ms | Five-second means, ms | Difference from full |
| --- | ---: | ---: | ---: |
| Full render | 4.154 | 3.914–4.558 | — |
| Omit final stencil color drawing, keep mask | 3.807 | 3.639–3.992 | 0.35 ms |
| Omit mask geometry after first clear and omit final color drawing | 2.994 | 2.801–3.215 | 1.16 ms |
| Disable chams | 2.630 | 2.596–2.665 | 1.52 ms |
| Omit ordinary `renderModel` call | 3.358 | 3.217–3.512 | 0.80 ms |
| Omit `renderLayers` call | 4.108 | 3.731–4.569 | 0.05 ms |

The model and layer tests each confirmed 80 omitted calls per frame. The label hook in this run intercepted zero calls and is excluded. The layer difference is smaller than the noise. The mask step alone accounts for about 0.81 ms between the two partial stencil modes. It includes setup, fallback work and downstream effects. Treat these numbers as prioritization evidence, not guaranteed savings.

### Third run — check the diagnosis

The same cadence used three full controls and two blocks for each other condition. For names, the probe counted and omitted 80 remote-player calls to base `Render.doRender` per frame. In the mapped jar it delegates to `renderName`. The previous Lunar capture places that call after model and layer rendering, before the Weave post event. The test includes anything Lunar adds at that entry point. It does **not** isolate text rasterization or disable the separate ATW LevelHead listener.

| Diagnostic | Mean ms | Five-second means, ms | Difference from full |
| --- | ---: | ---: | ---: |
| Full render | 3.992 | 3.940–4.025 | — |
| Omit just the first stencil clear | 3.952 | 3.894–4.011 | 0.04 ms |
| Compute the batched mask vertices but omit submission | 3.618 | 3.567–3.671 | 0.37 ms |
| Disable chams | 2.653 | 2.619–2.689 | 1.34 ms |
| Omit base label entry | 3.203 | 3.193–3.213 | 0.79 ms |
| Force batch admission past skin observation | 4.304 | 3.873–4.842 | −0.31 ms |
| Omit preparation and submission for admitted mask draws | 4.156 | 3.951–4.385 | −0.16 ms |

The last two tests are noisy and intentionally break correctness guarantees. Do not remove those guards. Omitting the first clear saved little relative to run variation. This weakens the case for starting with scissored clears. Omitting batch submission still leaves fallback model draws and changes subsequent stencil coverage. It does not measure upload time alone. These tests do not establish a CPU or GPU bottleneck in isolation.

The clearest repeated observation is the cost of the complete chams feature with the map on. The three within-run differences were **1.76, 1.52 and 1.34 ms**. Some of that comes from the changed depth behavior of the normal textured draw. The player body and label results suggest that even a perfect optimization of one of those stages alone would not supply the whole frame budget.

The diagnostic jars were restored in the lab after measurement and all nine regular jars hash-matched the pinned client. The production launcher, NVIDIA profile and mod settings were unchanged. All figures above are from local synthetic players, with no real cosmetics, network traffic, live scoreboard, or Hypixel player statistics. A live claim needs a separate session.

## What to borrow from existing renderers

| Reference | Useful approach for ATW | Integration limit |
| --- | --- | --- |
| [Patcher's 1.8.9 batch drawing](https://github.com/Sk1erLLC/Patcher/blob/4ce6e196e5ad1339f8a0ab96eb5680c2f6464583/src/main/java/club/sk1er/patcher/mixins/performance/ModelRendererMixin_BatchDrawing.java) | Combine quad emission during list compilation. | The existing geometry is cached. A compilation change may do little for the repeated warm-frame list calls. |
| [Sodium's cuboid renderer](https://github.com/CaffeineMC/sodium/blob/aa9d23a023b9d501198eae4eca17d676ad8d8e94/common/src/main/java/net/caffeinemc/mods/sodium/client/render/immediate/model/EntityRenderer.java) and [VulkanMod's ModelPart mixin](https://github.com/xCollateral/VulkanMod/blob/087ef24e58e5522dec5ccb44f279768786bfb6da/src/main/java/net/vulkanmod/mixin/render/entity/model/ModelPartM.java) | Transform the eight corners once per cuboid, reuse face normals where legal and pack a stream in draw order. | Modern vertex paths differ from Lunar 1.8.9. Preserve its UVs, mirrored boxes, inflated skin, normal transformation, alpha, lightmap and active texture. |
| [Flywheel instance uploads](https://github.com/Engine-Room/Flywheel/blob/0c7023679001b31e58bdda2a9cbd97b31b66b1cb/common/src/backend/java/dev/engine_room/flywheel/backend/engine/instancing/InstancedInstancer.java) and [vertex transforms](https://github.com/Engine-Room/Flywheel/blob/0c7023679001b31e58bdda2a9cbd97b31b66b1cb/common/src/lib/resources/assets/flywheel/flywheel/instance/transformed.vert) | Keep geometry static and send only changing transforms. | Scope a first prototype to one player's mask. Cross-player instancing adds texture, depth and event ordering problems. |
| [ImmediatelyFast's batching rules](https://github.com/RaphiMC/ImmediatelyFast/blob/9cb6e51b3df29b6f51c62feb829b6c35aeea0350/common/src/main/java/net/raphimc/immediatelyfast/feature/core/BatchableBufferSource.java) | Group compatible text draw state while respecting layer order and explicit flushes. | Keep the two depth passes, colors, text effects and Lunar component handling. Test label changes separately. |

These are algorithm references. No upstream implementation was copied. Check licenses and compatibility again before importing code. A full Vulkan renderer replacement would also have to reproduce Lunar's hooks, textures, framebuffers, resource reloads and cosmetics. The independent [Legacy Fabric build](../VULKAN_MEASUREMENTS.md#independent-legacy-fabric-experiment) does not satisfy those requirements.

## Recommended implementation order

1. **Split the measurement before optimizing.** Count admitted masks, fallbacks by reason, ordinary body and name calls. Time setup, pose, upload, draw submission and resolve separately on sampled frames, accounting for nesting. Use a small ring of GPU timer queries, checking [result availability](https://docs.gl/gl4/glGetQueryObject) in later frames. Discard a busy sample instead of waiting. Measure a control with profiling disabled. Include a forest control with the same 2,000 particles and no synthetic players.
2. **Prototype one player's mask first.** Keep one static, indexed mesh for each compatible geometry layout. Supply the final part transforms at draw time, for example by selecting a matrix per vertex using a part index. For 12 parts, 12 affine 3×4 matrices would be 576 bytes before alignment versus 3,456 bytes of transformed positions. That is a payload comparison only. Try one upload per pose and reuse it for both scales. Preserve the original depth comparison, per-player order, team color resolve, single normal textured draw and fallback for modified geometry, layers, external shaders or unsupported states. Compare with a simpler CPU version that reuses the eight corner transforms within each cuboid. Retain the faster correct version only if it improves whole-frame results.
3. **Attack the second large cost.** Within the ordinary body draw, batch compatible opaque and outer-skin parts in the current order, after Lunar sets pose and visibility. Keep bound skin, lighting and active layers intact. In parallel testing, isolate label component construction, width measurement and draw submission. Cache immutable prepared text and widths by effective formatted content, style, font and resource epoch. Keep position, visibility, team state, interpolation and the two text passes live. Invalidate on actual changes. [Prior label and HUD work](../NAME_PARSE_PERFORMANCE.md) does not prove that another cache will help.
4. **Keep location and model visibility independent.** The [minimap](../../../weave-mods/optimal-zone/src/main/java/com/atw/optimalzone/render/PlayerMinimapRenderer.java) consumes loaded entity snapshots. It can retain off-camera markers without rendering those players' models. In-frustum occlusion is different. A silhouette may be visible through a wall by design, along with the skin and gear. Do not turn off a player's entire render because a wall hides it. Nor can a visible head establish that the rest of the body is visible. Any later optimization that skips a hidden pass needs a conservative proof for the entire expanded pose against the correct depth at that point. Fall back on uncertainty.
5. **Check quality separately from speed.** Compare the final color image as well as stencil masks for ordinary and slim skins, outer layers, equipment, names, overlapping players, partially occluded limbs, sneaking, invisible players, riding, death, camera clipping, fog, resource reloads, cosmetics and shader fallback. Then use repeated counterbalanced, uncapped, presented runs with identical camera, resolution, particle counts and player draw counts. Check p50, p95, p99, worst frames and over-360 counts in a crowded lobby and moving match. Keep all options reversible.

A smaller first prototype is more defensible than a complete renderer replacement. If the isolated changes are insufficient, a larger renderer needs to explain how it preserves the ordering dependency between each player's pre-mask, ordinary textured render and color resolve. A global sort by skin texture can change which player is visible at overlaps.

## Implementation and qualification

The Windows Zink path keeps Lunar, OptiFine and Weave. The GPU stencil uses two static mesh slots populated from the actual face vertices. It submits 576 pose bytes per admitted player instead of 3,456 position bytes. Each draw still uses the previous admission rules, stencil references, scale, polygon offset and team-color pass. The normal textured draw, label passes, invisibility handling and minimap are independent of this optimization. The [rendering guide](../../../weave-mods/optimal-zone/docs/RENDERING.md) describes the fallbacks and switches.

The first comparison with the original model replay matched all 309,283 nonzero pixels across 32 masks. A second comparison with the experimental body hook active matched all 370,617 nonzero pixels across another 32 masks. The first pair of uncapped 30-second runs with presentation scored 243.6 FPS with CPU masks and 244.6 FPS with GPU masks. The p99 intervals were 6.512 and 6.873 ms respectively. This pair alone gives little evidence of a gain.

### Textured skin experiment

An isolated hook packs two compatible groups in the original order, after Lunar sets the pose. It keeps the fixed-function material and lightmap. A separate framebuffer compared the skin groups against the original draws. On the default skins, 16 body groups had small shading differences, at most 4/255 in two channels. The 16 outer groups were transparent. This does not qualify real cosmetic or voxel skin coverage.

A disposable singleplayer client alternated four configurations during one process. Each block lasted five seconds after one second of transition, with four blocks per configuration following a 15-second initial warm-up. All had the label width cache active. These trials presented frames with a temporary cap override confined to the marked lab executable. All blocks drew 80 synthetic players and 2,000 billboards per frame, with 12 chunks and the ATW pack at 2560 × 1440. FPS pools frame counts over measured elapsed time. Percentiles below are medians of block percentiles.

| Mask | Textured skin | Frames | FPS | p50 ms | p99 ms |
| --- | --- | ---: | ---: | ---: | ---: |
| CPU | Lunar | 4,230 | 211.4 | 4.297 | 9.092 |
| GPU | Lunar | 4,874 | 243.5 | 3.751 | 6.568 |
| CPU | Batched | 4,725 | 236.1 | 4.022 | 6.634 |
| GPU | Batched | 4,512 | 225.5 | 3.976 | 7.837 |

The additional textured stream lost to Lunar on the GPU path, so it remains optional. A repeat requesting 3D Skins off measured 240.3 FPS with GPU masks and normal Lunar draws. Lunar rewrote the setting and the disabled state could not be confirmed. The synthetic players also lacked downloaded skins. This is inconclusive and the user's 3D Skins setting remains unchanged.

A further comparison used generated patterned 64×64 textures with transparent and opaque outer texels, with slim and regular assignments. All 32 masks agreed with 379,669 nonzero pixels. In the isolated color check 691 body and 2,257 outer RGBA channel samples differed by more than three levels, with maximum differences of 95 and 92 out of 255. This is a second reason to keep the normal body replacement off. The test compares separate groups in a scratch framebuffer. It cannot certify the composited image.

### Nametag width experiment

The Lunar label renderer calls a component-based width function. The hook reuses equal immutable Adventure text components within one player tick for the same font object. It leaves the scoreboard, layout, badge and rank decisions, both text passes and depth state live. The hook checks the transformed method signature and requires exactly one width call. Font resource reload, Unicode and bidirectional mode changes clear the table.

With Lunar skin rendering and 3D Skins enabled, a separate process alternated the mask and width paths in 24 five-second blocks, six of each. This diagnostic kept the width hook present and forced misses without insertion in the off blocks. The sequence was 0321 2103 3012 1230 1302 2031, with modes numbered by row starting at zero. It used the same workload, one-second transitions and method of aggregation as above.

| Mask | Width reuse | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| CPU | Off | 6,760 | 225.2 | 4.023 | 6.204 | 7.587 |
| GPU | Off | 6,714 | 223.7 | 4.018 | 6.474 | 7.915 |
| CPU | On | 6,922 | 230.6 | 3.931 | 5.708 | 6.430 |
| GPU | On | 7,160 | 238.5 | 3.879 | 6.132 | 7.261 |

The combined path led on average, while CPU masks with width reuse had the best median block p99. The gain from GPU transforms alone varied in sign. These are local comparisons with substantial block variation. The new defaults apply only to Zink and both switches are independent.

A separate shadow comparison recomputed 30,000 cached widths through Lunar's original function with zero differences. A fourth 32-mask sample with patterned skins and normal Lunar rendering had one different stencil byte, with 318,321 nonzero pixels for the shader and 318,322 for the original model. The existing strict disposable check rejected that sample. The check and fallback threshold remain unchanged.

A follow-up disposable check drew each pose through all three paths, clearing and rereading stencil between draws. Over 128 comparisons, GPU and CPU masks agreed exactly with 1,000,598 nonzero pixels each. Both differed from model replay at the same single outline pixel (reference 1,000,597). This establishes parity with the previous batch for those poses. It does not establish pixel identity with model replay.

### Final jar pair

The tested Overlay jar has SHA-256 `1902F77228AE63AE4252177C394C5984CF6BBA4E0C3B731488D8D9B875277F5E`. The previous and new Overlay jars ran in fresh offline processes with the stock probe, no feature overrides and all eight other pinned jars unchanged. The new jar logged GPU mask drawing and label width hits. The textured hook stayed off. Each test presented frames for 30 seconds after warming up at 1440p, with 80 player draws and 2,000 billboards per frame. Both used the same temporary NVIDIA override on the marked Vulkan test executable. The override was removed and the global 237 FPS profile rechecked.

| Overlay | Frames | FPS | p50 ms | p95 ms | p99 ms | Max ms | Over 4.167 ms | Over 2.778 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Previous | 6,547 | 218.2 | 4.201 | 6.584 | 8.134 | 59.748 | 3,526 | 6,547 |
| New | 6,797 | 226.6 | 4.020 | 6.549 | 8.142 | 12.237 | 2,595 | 6,797 |

This pair averaged 3.8% higher FPS with essentially unchanged p99. No frame met the 360 FPS budget. At 4.41 ms per frame the client still needs to save about 1.64 ms. The old jar also reached 243.6 FPS in an earlier process, so treat these as observations in a variable workload. These runs do not establish a live multiplayer improvement. Profile label construction and both draw passes on real ranked players and equipped skins before pursuing another body rewrite.

## Joined player draws and label formatting, December 2026

The new Overlay defaults are specific to Lunar Vulkan through Zink. With compatible
adult player models, the two Weave hooks let the direct ModelPlayer → ModelBiped
call submit the entire 12-part mesh. Both methods must match, and the outer
method skips its wear draw only after successful submission. A failed join keeps
the separate groups. Rejected groups retain the original part calls. The pose
and outer-layer callbacks still run. The first stencil observation of each tick
also uses the group hooks, scoped to the exact model and entity.

The shader follows the transform order in [Mesa matrix math](https://github.com/chaotic-cx/mesa-mirror/blob/mesa-26.3.2/src/mesa/math/m_matrix.c)
and the accumulation order in [Mesa fixed-function vertex lowering](https://github.com/chaotic-cx/mesa-mirror/blob/mesa-26.3.2/src/mesa/state_tracker/st_nir_lower_position_invariant.c).
The texture combiner, lightmap, equipment and label ordering remain under Lunar.
The new label cache reuses formatted Adventure text, with a separate direct
background path for a recognized idle buffer. The through-wall color pass uses
opposite winding and two stencil references to combine the fill and outline.
See [switches and fallbacks](../../../weave-mods/optimal-zone/docs/RENDERING.md#faster-paths-on-zink).

### Correctness checks

Readbacks ran separately in the offline client. The skin and resolve probes
replayed the same pose or source attachments for each comparison. Runs can
sample different poses. They do not cover every live skin, lighting mode,
cosmetic, rank badge or external shader.

* On 32 joined patterned skin draws the earlier shader had 459 channels differing
  by more than 3/255, with a maximum difference of 48/255. The fused version had
  zero above 3/255 and a maximum difference of 2/255. There were still 334,761
  differing channels, so the shader is not pixel-identical.
* The fused observation shader matched 623,785 nonzero stencil pixels over 32
  comparisons. The built jar passed the full original-model stencil comparison
  on 318,239 nonzero pixels and then 333,051 in another 32 comparisons with
  synthetic equipment, head poses, limb swings and sneaking. That test compares
  the silhouette mask. It does not compare every pixel of the armor or sword.
* In 32 nonempty resolve comparisons, 300,618 fill and 48,394 outline samples
  yielded zero differing output pixels and zero residual stencil samples.

### Presented frame times

These runs used 2560 × 1440, 12 chunks, the ATW pack, a moving camera,
80 frontal remote-player render events and 2,000 particle billboards per frame.
All used the RTX 4070 with Zink 26.3.2. The timed interval was 30 seconds after
15 seconds of warm-up. The synthetic players in the timing runs used the stock
lab probe, without the equipment stress case. The private lab executable alone
had the temporary NVIDIA override. The user's profile retains its 237 FPS cap.

| Build or experiment | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Previously installed Overlay, earlier run | 6,797 | 226.6 | 4.020 | 6.549 | 8.142 |
| Separate groups with accelerated observation and optional terrain and particle changes | 7,931 | 264.3 | 3.471 | 5.483 | 6.948 |
| Joined groups before final arithmetic, same two options | 8,335 | 277.8 | 3.307 | 5.263 | 6.669 |
| Installed candidate with the other eight original jars, default switches | 7,839 | 261.3 | 3.531 | 5.470 | 6.782 |

The installed Overlay SHA-256 is `33F68092B8A6FB1F274C3FD57BE5BB58F407AEEEB1493B83B75BFFD514C04476`.
Its mean was 3.828 ms, including 0.187 ms in updateDisplay. 1,593 intervals
exceeded 4.167 ms, and all 7,839 exceeded 2.778 ms. The longest was 61.030 ms.
The 360 FPS target still requires about 1.05 ms less per frame. These launches
were separated in time. The old jar has also reached 243.6 FPS. Do not treat
the difference between two runs as a repeatable gain on a live server.

Within one process, 18 five-second diagnostic blocks rotated through six modes
with the earlier separate-group shader. Pooled FPS was 256.5 with all four
player changes, 237.6 without the GPU body, 239.5 without label changes,
264.4 without accelerated observation, 264.7 without the combined resolve
and 234.8 without all four. Observation and the combined resolve had mixed
results across tests. Observation reduced the median block p99 from 6.324
to 5.882 ms. The combined resolve saved one draw per eligible player, with
no clear isolated frame-time benefit. Each can be disabled independently.

The terrain precheck and wider particle writer remain opt-in. Neither has
an isolated speedup result. The installed Render Boost jar remains unchanged.
A diagnostic label color verification run reached 279.8 FPS. The intended
background list hook did not install in that run. Forcing list reuse and
bypassing the color read in another process yielded 264.7 FPS. Those changes
are excluded. In eight alternating blocks, using push/pop attribute state
for the post pass averaged 249.5 FPS against 268.4 with the existing state
guard. Keep the guard. An alternate Java 17 HotSpot runtime averaged 248.1
FPS and was removed from the active lab path. No scheduling, JVM, driver
or 3D Skins changes were applied to the user's client.

### December 21 • full-height minimap and overhangs

The disposable Zink client used the nine pinned mods from `0611673`, including
Overlay `501EE954DE6EAAA835E20D27ADB3EAA6DF58193F20E817CFABA9EF5E5D0D7816`.
Both fresh processes presented at 2560 × 1440 with 12 chunks, the ATW pack,
80 front player events and 2,000 billboards per frame. Each trial measured
30 seconds after a 15-second warmup.

| Run | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 2.778 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Pinned client | 7,778 | 259.3 | 3.518 | 5.680 | 7.195 | 7,778 |
| Optional terrain precheck and wide particle writer | 7,616 | 253.8 | 3.528 | 5.833 | 7.548 | 7,616 |

The first run averaged 3.857 ms per frame, including 0.184 ms in display
updates. Meeting the target requires saving about 1.08 ms. The last periodic
minimap report averaged 22 µs over 158 GPU samples, including warmup. This
forest does not establish the cost of high-rise lobbies. The second process
used the experimental Render Boost build. The log confirmed the terrain
hook and the wide writer. This comparison cannot isolate either change.

The next diagnostic alternated four modes across 16 five-second blocks,
four blocks per mode with one-second transitions. Each mode occupied each
position once in four groups of four. The probe checked player events,
particle calls and display updates in each block. Using pooled frames over
elapsed seconds, unchanged code reached 272.8 FPS, static reflective model
fields 265.9, exact angle caching 261.2, and both 267.0. The unmodified
blocks ranged from 3.421 to 4.144 ms. Neither change justified deployment.

Two later switches tested stencil clear frequency and indexed player
triangles. Another game started during these measurements. Discard both
comparisons for performance decisions. No experimental renderer changes
were installed.

#### Process priority and stage timings

The hidden desktop launched the Java game at Below Normal priority. Two
further scored runs used Normal on the disposable game PID, without
affinity changes. Both passed the stricter per-frame workload checks.

| Normal priority, 30 seconds | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 2.778 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Pinned mods | 8,920 | 297.3 | 3.199 | 4.544 | 5.185 | 8,920 |
| Pinned mods, requested `ZINK_DESCRIPTORS=db` | 8,936 | 297.8 | 3.089 | 4.790 | 6.275 | 8,936 |

The default Normal run averaged 3.363 ms per frame with 781 frames over
4.167 ms. The [Mesa descriptor option](https://docs.mesa3d.org/drivers/zink.html#environment-variables)
had a negligible average difference and worse tails. We did not verify
that Mesa selected a different underlying implementation. Keep automatic
selection. Neither the launcher nor the user's process priority was changed.

The opt-in stage probe collected 282 complete frames in another Normal
process. Mean wall times and intervals between GPU timestamps overlap.
They include submission and possible stalls. Do not sum them or interpret
the difference as pure CPU time.

| Scope | Wall ms | GPU span ms |
| --- | ---: | ---: |
| Camera and rendering | 2.9250 | 1.3316 |
| Entity rendering inside camera | 2.1188 | 0.8260 |
| Particle rendering inside camera | 0.2955 | 0.0022 |

Inside entity rendering, living names took 0.6169 ms per sampled frame,
models 0.2750 ms and layers 0.0973 ms across 82.39 calls each on average.
The living totals include other entities. The probe separately required
80 remote player events. The remaining 1.1296 ms includes renderer
dispatch, model setup, overlay callbacks and other work. It cannot all
be attributed to the overlay. This diagnostic averaged 300.9 FPS with
the extra instrumentation. An earlier Below Normal diagnostic reached
only 186.6 FPS amid variable background activity. These two launches alone
cannot establish a scheduling effect.

To isolate scheduling we then alternated the priority of the same lab
game PID in 18 five-second blocks. The controller verified the priority
before each block. All six orders of the three priorities occurred once,
with a one-second transition between blocks. The probe checked the
workload totals in every block. FPS pools frames over elapsed time.
Percentiles below are medians of the six block percentiles.

| Priority | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Below Normal | 8,933 | 297.6 | 3.170 | 4.474 | 4.935 |
| Normal | 9,119 | 303.8 | 3.135 | 4.421 | 4.746 |
| Above Normal | 9,244 | 308.0 | 3.134 | 4.409 | 4.691 |

The median five-second means for Normal and Above Normal differed by
only 0.0034 ms. One slow Normal block had a larger effect on the pooled
result. Priority alone cannot explain the spread between earlier processes.
No priority overrides persist after the disposable game exits.

Two final 30-second trials reversed the initial order. Both used Above
Normal priority with the stricter probe and presented every frame.

| Above Normal, 30 seconds | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 2.778 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Terrain precheck and wide particles | 8,850 | 295.0 | 3.112 | 4.927 | 6.401 | 8,850 |
| Pinned mods | 8,725 | 290.8 | 3.234 | 4.708 | 5.797 | 8,725 |

The combination reversed its earlier average result but again had a slower
p99. Keep both options off. No continuous trial reached the target. The
fastest scored process still needs about 0.58 ms less per frame. The next
useful breakdown is the time in pre/post player callbacks within the entity
interval and in the two name passes. The map took 21–31 µs of sampled GPU
time in these scored runs at Normal and Above Normal priority.
After the last process exited we verified that the temporary NVIDIA profile
was absent, the global 237 FPS limit and sync settings were intact, and the
nine non-probe jars matched the pinned client.

### Isolating player costs and repeating the controls

The next batch used Normal priority and the same presented 1440p workload
on the RTX 4070. No server or account was involved. An instrumented copy
of Overlay sampled 272 complete frames in a 290.8 FPS run. The following
wall times include any stalls. The rows overlap, so do not add them.

| Scope | Calls per sampled frame | Wall ms per sampled frame |
| --- | ---: | ---: |
| Entity rendering | 1 | 2.2856 |
| Living names | 86.34 | 0.6632 |
| First and second text bridge calls | 80 each | 0.1538 and 0.0957 |
| Living model and layers | 86.34 each | 0.3013 and 0.1295 |
| Overlay pre and post callbacks | 86.34 each | 0.4081 and 0.3046 |
| Writing the stencil mask | 80 | 0.3618 |
| GPU mask path, including preparation | 75 | 0.2225 |
| Mask preparation | 75 | 0.0585 |
| Skin mesh submission | 90 | 0.1429 |
| Team color resolve | 80 | 0.2632 |

The camera, entity and particle GPU timestamp spans were 1.3214, 0.8250
and 0.0019 ms. Wall times were 3.1005, 2.2856 and 0.2977 ms respectively.
The two text calls account for 0.2495 ms of the 0.6632 ms name interval.
Even eliminating the cost of submitting that text would leave a gap to
360 FPS. Preserve both passes and measure the surrounding work separately.

The first four disposable candidates alternated with the unchanged path
in eight five-second blocks per process. Each row has its own control.
FPS pools frames over elapsed time. Here p99 is the median of four block
p99s per mode. None improved the average.

| Single change | Control FPS | Candidate FPS | Control p99 ms | Candidate p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Wide particle stores | 293.90 | 292.60 | 5.476 | 5.635 |
| Move outline scaling to the vertex shader | 299.88 | 287.32 | 4.824 | 5.579 |
| Label identity and color reuse | 301.31 | 298.54 | 4.711 | 4.748 |
| Display list for team color geometry | 308.83 | 301.67 | 4.630 | 5.461 |

The label trial confirmed identity hits. Reuse for colored component
roots was unconfirmed. The next trials used the [paired probe](../VULKAN_MEASUREMENTS.md#360-fps-investigation)
and pooled individual intervals for percentiles within each mode.

| Terrain neighbor precheck | Control FPS | Enabled FPS | Control p99 ms | Enabled p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Control first | 300.97 | 308.57 | 5.402 | 4.760 |
| Enabled first | 300.33 | 302.73 | 5.504 | 5.134 |

Both terrain hooks installed. One control block in the first process
averaged 3.676 ms, versus 3.203–3.242 ms in the other three. The smaller
reverse-order gain did not survive a fresh launch with the ordinary jars.
All intervals in both paired runs exceeded 2.778 ms.

The following 30-second runs used the nine pinned jars plus the lab
probe, with a new process for each row. The two pairs reversed launch
order. Other experiments ran between the first two rows and before the
reverse pair. The [Mesa debug flag](https://docs.mesa3d.org/drivers/zink.html#debugging)
requests disabling EXT_shader_object. We did not verify whether automatic
selection used the extension.

| Launch | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Automatic | 8,603 | 286.8 | 3.250 | 4.832 | 5.910 |
| `ZINK_DEBUG=noshobj` | 8,971 | 299.0 | 3.167 | 4.537 | 5.301 |
| `ZINK_DEBUG=noshobj` repeat | 8,902 | 296.7 | 3.211 | 4.517 | 5.201 |
| Automatic repeat | 9,201 | 306.7 | 3.126 | 4.411 | 4.801 |
| Automatic with `ATW_FAST_TERRAIN=1` | 8,799 | 293.3 | 3.240 | 4.588 | 5.258 |

All five processes exceeded the 360 FPS budget on every interval. Keep
automatic Zink selection and leave the terrain precheck opt-in.

### One draw for both stencil scales

Each compatible player previously needed one outline draw and a second
fill draw. The new path emits two ordered instances in one indexed draw.
It repeats every triangle with reversed winding so a fragment shader can
select one face direction per instance without dropping the back of a
limb. This doubles the triangles submitted for the mask. It saves a draw
and avoids changing the model matrix between scales. The two stencil
references and subsequent team color resolve are unchanged.

The scratch candidate used the [paired probe](../VULKAN_MEASUREMENTS.md#360-fps-investigation), with both
paths sharing a mesh and the same shader arithmetic. Both activation
markers appeared in each process. The candidate had a lower mean frame
time in all eight adjacent control/candidate pairs. Percentiles below
pool all intervals for each mode in each run. These are short blocks.

| First path | Path measured | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Two draws | Two draws | 5,803 | 289.98 | 3.229 | 4.764 | 5.627 |
| Two draws | Instanced | 6,220 | 310.73 | 3.099 | 4.398 | 4.714 |
| Instanced | Two draws | 5,867 | 293.17 | 3.212 | 4.691 | 5.606 |
| Instanced | Instanced | 6,225 | 311.06 | 3.093 | 4.371 | 4.736 |

Independent stencil readbacks compared 32 masks per case with the
original model replay. The prototype matched 309,584 nonzero samples
in the ordinary case and 331,563 in the equipped case. The integrated
jar matched 309,828 and 330,643 respectively, with zero mismatches.
The equipped test varied head angles, limb swing, and sneaking, with
swords, helmets and some chestplates. The comparison covers the mask
only. It cannot certify every final skin, equipment, shader or cosmetic
pixel. The normal skin and layer passes still run once.

The integrated jar was then tested across four 30-second runs, each
in a new process. The controls set `ATW_INSTANCED_MASK=0`. The one-draw
tests used the integrated trial build's defaults. Log markers confirmed
the selected path. All 35,300 intervals exceeded 2.778 ms.

| Path in launch order | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 4.167 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Two draws | 8,870 | 295.7 | 3.212 | 4.570 | 5.297 | 805 |
| Instanced | 8,768 | 292.3 | 3.193 | 4.844 | 6.041 | 997 |
| Instanced | 8,845 | 294.8 | 3.137 | 4.843 | 5.843 | 1,065 |
| Two draws | 8,817 | 293.9 | 3.181 | 4.733 | 5.903 | 974 |

The two controls pooled roughly 294.8 FPS and the two instanced runs
293.5 FPS. Both one-draw runs had lower median frame times than their
adjacent controls, but they also had more intervals over 4.167 ms.
The original prototype shared a vertex array with an element buffer
attached even for the two-draw path. The ordinary two-draw renderer
does not bind that element buffer.

A separate comparison therefore gave each path independent GPU meshes,
vertex arrays, programs and pose buffers. It ran the integrated code in
one process, alternating in eight five-second blocks and then reversing
the order for eight more. The instanced mask won five of eight adjacent
pairs. The median paired saving was 0.046 ms. Both modes missed the
360 FPS budget on every interval.

| Separate buffers | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | ---: | ---: | ---: | ---: | ---: |
| Two draws | 11,787 | 294.52 | 3.162 | 4.734 | 5.962 |
| Instanced | 12,073 | 301.67 | 3.098 | 4.578 | 5.604 |

A separate eight-block comparison kept the instanced mask active and
tested indexed triangles for the ordinary GPU skin and stencil observation
draws. It used separate mesh slots for quads and triangles. Quads reached
281.86 FPS with p99 of 6.369 ms. Triangles reached 277.05 FPS with p99
of 6.912 ms. Block means varied from 3.264 to 4.498 ms. Keep the quads.

#### Sustained comparison and installation

The independent-mesh probe then ran four 30-second blocks per process,
first in order 1001 and then 0110. Each row pools one minute of presented
frames. Each process warmed both paths before scoring. The second run
reversed the order in the disposable probe source, now exposed as
`ATW_LAB_PAIRED=long-reverse`.

| First path | Path measured | Frames | FPS | p50 ms | p95 ms | p99 ms |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Instanced | Two draws | 16,866 | 281.08 | 3.256 | 5.144 | 6.620 |
| Instanced | Instanced | 17,228 | 287.12 | 3.163 | 4.944 | 6.293 |
| Two draws | Two draws | 16,896 | 281.56 | 3.275 | 5.080 | 6.586 |
| Two draws | Instanced | 17,254 | 287.52 | 3.194 | 5.001 | 6.407 |

The instanced path won three of four adjacent pairs. Its pooled FPS
was about 2.1% higher in each process. Both p95 and p99 improved in
each process. The separate-launch comparison was inconclusive. Use the
within-process estimate for this offline scene only. The instanced
path still missed 2.778 ms on all 34,482 intervals and needs about
0.70 ms less per frame on average. Live multiplayer remains unmeasured
for this change.

Based on the repeated within-process results and mask checks, Zink
now defaults to the instanced path for compatible draws. Restart with
`ATW_INSTANCED_MASK=0` for the two-draw path. The installed Overlay
SHA-256 is `1014C01F268EB4D538BC1B24DB27E594D803514AE6AA4DEBDA8CDBD553FB34E6`.
All nine regular jars matched between the restored lab and pinned client.
Only the lab had the probe. The temporary NVIDIA profile was absent
after testing, with the global 237 FPS limit and sync settings intact.

#### Driver checks with the installed jar

Five more 30-second launches used the installed nine jars and only the
lab probe in the disposable client. The driver override applied only to
the lab process. All rows used the instanced mask. Every interval took
longer than 2.778 ms.

| Zink option in launch order | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 4.167 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `noreorder` | 8,009 | 266.9 | 3.277 | 5.466 | 6.966 | 2,121 |
| Automatic | 8,845 | 294.8 | 3.125 | 4.867 | 6.175 | 1,114 |
| `gpl` | 9,119 | 304.0 | 2.998 | 4.826 | 6.205 | 1,091 |
| `gpl` repeat | 9,301 | 310.0 | 3.010 | 4.579 | 5.781 | 904 |
| Automatic repeat | 9,605 | 320.1 | 2.984 | 4.315 | 4.760 | 705 |

Leave driver selection automatic. The two automatic launches pooled
about 307.5 FPS and the two `gpl` launches about 307.0. The RTX 4070
reported both `extendedDynamicState2PatchControlPoints` and
`graphicsPipelineLibraryFastLinking` via vulkaninfo. With those values,
the two flag-dependent conditions in [Mesa 26.3.2's graphics pipeline
library check](https://github.com/chaotic-cx/mesa-mirror/blob/mesa-26.3.2/src/gallium/drivers/zink/zink_screen.c#L2831-L2840)
pass either way. This does not establish the actual pipeline selected
for each shader. The fastest process averaged 3.124 ms, still about
0.347 ms over budget. Its result cannot be attributed to a driver change.

### Color resolve, particles and display names

These trials continued on the same 80-player front scene with normal
priority, all nine mods, the ATW pack, 12 chunks, 2,000 billboards and
presentation at 2560 × 1440. The new baseline used instanced masks.
The first separate 30-second control averaged 283.7 FPS with p99
7.930 ms. To reduce launch noise the trials below used four five-second
blocks per path in the same JVM. Each row compares a single change with
its own control. The repeats reverse all eight blocks.

| Candidate | Control FPS | Trial FPS | Control p99 ms | Trial p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Vertex shader for the two stencil colors | 298.67 | 314.37 | 6.333 | 5.615 |
| Color shader repeat | 311.29 | 333.77 | 5.399 | 4.690 |
| Four particle vertices per writer call | 307.24 | 326.55 | 6.015 | 4.704 |
| Grouped writer repeat | 299.61 | 321.99 | 5.537 | 4.787 |
| Reuse component matcher result | 308.76 | 309.89 | 5.470 | 6.202 |
| Reuse first Adventure conversion within a tick | 314.54 | 314.88 | 4.923 | 5.315 |
| Skip redundant display component for empty check | 285.93 | 296.02 | 6.771 | 6.427 |
| Display component repeat | 289.88 | 311.95 | 5.910 | 4.917 |

The shader won seven of eight adjacent pairs, the grouped writer eight
and the display-name shortcut six. The matcher was dropped. The Adventure conversion alone
was inconclusive and was retested with the other changes below. A separate 30-second run of the two rendering
prototypes together produced 9,829 frames at 327.6 FPS, p50 2.890 ms,
p95 4.250 ms and p99 4.927 ms. Only 217 intervals met the 360 FPS budget.

Correctness checks ran outside scoring. The original and shader-based
team-color resolves matched across 318,965 affected pixels, then 352,393
with the particle prototype present. The integrated resolve matched
329,911 pixels across 32 nonempty comparisons with zero residual stencil
samples. The particle prototype compared 100,000 quads with the old
writer in the game. All bytes and vertex counts matched. The name
shortcut checked more than a million live calls against the original
display text without a mismatch in the synthetic scene.


### Scheduling and combined tests on the 7800X3D

In the same alternating test, reserving one physical core for the client
thread won all eight adjacent pairs. The tests used normal priority,
the new shader and grouped particles, with the original label conversions.

| Pass | Windows FPS | Reserved FPS | Windows p50 / p95 / p99 ms | Reserved p50 / p95 / p99 ms |
| --- | ---: | ---: | --- | --- |
| First | 308.11 | 335.38 | 2.999 / 4.656 / 5.567 | 2.889 / 4.141 / 4.448 |
| Reversed | 311.34 | 333.50 | 2.988 / 4.574 / 5.572 | 2.901 / 4.169 / 4.446 |

These tests checked the CPU model and topology at startup. The launcher
tried at 16 and 35 seconds to assign the client thread to CPU 6 and exclude
both siblings from unrestricted workers in that game. The [current
launcher](../../VULKAN.md#scheduling-on-windows) retries when a cold start
takes longer. Set `ATW_RENDER_CORE=0` to skip scheduling. There is no
priority change or per-frame polling.

With the display-name shortcut, the integrated renderer reached 332.3 FPS.
The prototype adding the Adventure cache reached 354.8 FPS. A diagnostic
flight recording attributed 198 of 751 particle stack samples to chunk
lookup. This motivated retesting the existing per-pass light cache.
The prototype with light reuse reached 368.3 FPS (11,049 frames).
These are separate launches and cannot isolate individual gains.

In a separate verification run, the production hooks compared at least
1,048,576 immutable label conversions and 101,178 particle light hits
against Lunar. No mismatches were logged. The verification paths return
the original results and are excluded from timing.

### Production runs at 1440p

Every launch used the same normal-priority Windows client, 15 seconds of
warmup and a 30-second measurement with the front camera moving. The lab
checks player draws, particle count and display updates every frame. Each
frame included 80 simulated players, 2,000 billboards, the ATW pack and
12 chunks. The client used all nine regular mods plus the disposable probe.
The temporary driver override applied only to the test executable. FPS
counts client frames with presentation enabled. It does not measure monitor
scanout, network activity or live Hypixel frame times.

| Light reuse in launch order | Frames | FPS | p50 ms | p95 ms | p99 ms | Over 2.778 ms | Over 4.167 ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Off | 11,127 | 370.9 | 2.585 | 3.965 | 4.421 | 1,017 | 253 |
| On | 10,742 | 358.1 | 2.674 | 4.167 | 4.593 | 1,476 | 538 |
| On | 10,953 | 365.1 | 2.630 | 4.076 | 4.468 | 1,128 | 425 |
| Off | 10,785 | 359.5 | 2.672 | 4.096 | 4.499 | 1,603 | 414 |
| On, confirmation | 10,945 | 364.8 | 2.628 | 4.045 | 4.429 | 1,187 | 312 |

The three unflagged runs of the installed configuration produced 32,640
frames in about 90 seconds, **362.7 FPS** overall. Of those intervals,
3,791 (11.6%) exceeded the 360 FPS budget and 1,275 (3.9%) exceeded the
240 FPS budget. The two longest stalls were 41.854 and 43.448 ms.
There was one frame above 25 ms in each of those runs.

The first two launches per path averaged 365.2 FPS without light reuse
and 361.6 with it. To check this against launch variance, a disposable
build alternated the light lookup and direct world call within a single
process. Both paths retained the light hook and pass bookkeeping. Each
used four five-second blocks. The reverse order repeated the comparison.

| Paired test | Direct FPS | Cache FPS | Direct p99 ms | Cache p99 ms |
| --- | ---: | ---: | ---: | ---: |
| Direct first | 353.09 | 362.15 | 4.734 | 4.569 |
| Cache first | 361.18 | 365.91 | 4.524 | 4.415 |

Light reuse won six of eight adjacent pairs and improved pooled p99 in
both orders. Keep it on for Zink. The gain is small compared to variation
across launches. Set `ATW_PARTICLE_LIGHT=0` for custom lighting that
changes during the particle pass. Other independent opt-outs are
`ATW_QUAD_PARTICLES=0`, `ATW_SHADER_RESOLVE=0`, `ATW_CACHE_LABEL_BRIDGE=0`,
`ATW_FAST_LABEL_ROOT=0` and `ATW_RENDER_CORE=0`.

These SHA-256 values identify the offline test build. The later
[live minimap correction](../VULKAN_MEASUREMENTS.md#uncapped-bed-wars-lobby-and-rejoin)
replaced only Overlay in the pinned Windows installation.

| Artifact | SHA-256 |
| --- | --- |
| Vulkan launcher | `BCFA6539C02E8F6035B1FCC69FD596364F8DA1A33454FAB7B8A68B5B0EB98853` |
| Overlay | `7E7EA26BE23B3AC62D42516A5227C18796B9E4DFC929710C0F41E3F5E6E9AA23` |
| Render Boost | `CAC25D979595F2715DAE63D2FFEBDBDBDBBAF4524ED09FFE368B77E669084654` |
