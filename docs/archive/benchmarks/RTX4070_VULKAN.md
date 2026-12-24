# Vulkan on the RTX 4070

December 20, 2026. The shipping client still uses Lunar, Weave 1.4.1 and
LWJGL 2 OpenGL. This test ran separately and added zero bytes to the client.
The Windows driver was 596.49. Both devices selected for rendering reported
NVIDIA GeForce RTX 4070. There was no integrated GPU workload.

## Results

The GPU drew a static terrain surface at 2560 × 1440. Each cell is based
on 4,096 measured passes. Lower times are better.

| Scene and draws | OpenGL median | Vulkan median | Reduction | OpenGL p99 | Vulkan p99 |
| --- | ---: | ---: | ---: | ---: | ---: |
| Forest, 432 | 0.23552 ms | 0.22016 ms | 6.52% | 0.23859 ms | 0.22221 ms |
| Coast, 432 | 0.16486 ms | 0.14848 ms | 9.94% | 0.16901 ms | 0.15053 ms |
| Forest, 1 | 0.23552 ms | 0.22006 ms | 6.56% | 0.23962 ms | 0.22221 ms |
| Coast, 1 | 0.16589 ms | 0.14848 ms | 10.49% | 0.16998 ms | 0.15053 ms |

Vulkan had the lower median in all eight rounds for each comparison.
For the 432-draw run, the median batch submission-to-completion time per
pass also fell from 0.24759 to 0.22892 ms in the forest and from 0.17452
to 0.15905 ms on the coast. The GPU savings of 0.01536 and 0.01638 ms
are 0.37% and 0.39% of a 4.167 ms frame budget. This comparison cannot
predict a whole-game FPS gain. The timings are quantized and consecutive
passes are correlated.

## Reproduce the experiment

Use Python 3.12 in a disposable virtual environment with
`wgpu==0.33.0`, `nbtlib==2.0.4`, `numpy==2.5.5` and `Pillow==13.0.0`.
Pass a local copy of the 1.8.9 coastal test world's r.0.0.mca and the
16x ATW pack ZIP. The captures and inputs stay outside the source tree.
Choose fresh output paths under the ignored build directory.

```powershell
python scripts/benchmarks/rtx_terrain.py $region $pack build/forest --scene forest
python scripts/benchmarks/rtx_terrain.py $region $pack build/coast --scene coast
```

The [test script](../../../scripts/benchmarks/rtx_terrain.py) writes the two
backend images and raw sample groups. It requires 432 populated chunks
(x 0–23, z 2–19). It generated 264,425 surface quads at 28 bytes per vertex
with nine terrain textures from the pack. Camera coordinates were
(182.5, 100, 310.5) and (119.5, 100, 224.5). The second view includes the
edge of the sampled region. Water is opaque. Trees, caves, block faces,
lighting and fog use a simplified surface model.

Both wgpu backends receive the same vertex data, texture array, WGSL shader,
depth state and draw order. The harness checks the returned pixels before
timing. In the forest 305 of 3,686,400 pixels differed by more than two
channel levels between APIs. On the coast 132 did. Changing the draw count
left the same mismatch rates. After initial warmup, each round alternates
API order in an ABBA sequence, reversing the starting API and draw mode on
successive rounds. Each visit discards 64 warmup passes before four batches
of 64 measured passes. A timestamp pair brackets each GPU render pass.
Wall time starts after command recording and ends at batch completion.

This isolates a particular GPU workload. Pre-recorded commands bypass
most per-frame CPU submission costs. These results omit Lunar's GL driver
interactions, live chunk updates, entities, Weave overlays, tick work,
presentation and GC. The wgpu OpenGL backend differs from the legacy
LWJGL 2 pipeline. The first in-game test should capture actual render-thread
and present times on a fixed route and in a crowded lobby. Compare the
same resolution, player workload, resources, frame cap and visible effects.
If legacy submission is expensive, compare batching changes with a separate
desktop-GL-to-Vulkan [Zink](https://docs.mesa3d.org/drivers/zink.html) experiment.
Require correct shadows, depth/stencil, nameplates and HUD before timing it.

## Prior work

- [VulkanMod LWJGL3 for 1.8.9](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9)
  shows [181 FPS on Lunar](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/blob/main/lunar.png)
  and [295 FPS on its Vulkan client](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/blob/main/vulkanmod.png).
  The two screenshots differ in dimensions and HUD. The [mod list](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/blob/main/src/main/resources/vulkanmod.mixins.json)
  includes entity, shadow, chunk and input changes. The [loader metadata](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/blob/main/src/main/resources/fabric.mod.json)
  requires Fabric. The [release notes](https://github.com/hopccne/VulkanMod-LWJGL3-1.8.9/releases)
  warn about lazy chunk loading.
- [Stein](https://stein-project.github.io/changelog/) supports Vulkan and OpenGL
  on its 1.8.9 engine and restricts direct GL calls in mods. Its earlier
  [OpenGL results](https://stein-project.github.io/news/stein-gfx-results/)
  show why batching player and armor work deserves an independent test.
- [RustCraft](https://github.com/RustCraftMC/RustCraft-Public) is a separate Rust
  client for the 1.8.9 protocol. Its Vulkan architecture is useful for study.
- [Vulkan Anchor](https://www.curseforge.com/minecraft/mc-mods/vulkan-anchor)
  documents Claude Code work on newer mod compatibility. [Panlith](https://github.com/PlazasCristofher/Panlith-Launcher)
  documents AI assistance and testing 1.8.9 over Zink on Android. Neither
  establishes Lunar/Weave Windows support.
