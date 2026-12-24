# Prior art: block renderer, cinematic launch, pack preview (read 2026-12-23)

Read online only; nothing was downloaded, installed or run. **[?]** = not confirmed. **[inf]** = my inference, not a source's words.

**This repo** is GPL v3 (LICENSE; README line 200). No SPDX line found, so "only" vs "or later" is unstated.
- Code that can go in: MIT/Expat, BSD-2/3, Apache-2.0, MPL-2.0 (unless marked "Incompatible With Secondary Licenses"), LGPL 2.1/3, GPL-3.0. AGPL-3.0 modules can be combined (GPL s.13) but stay AGPL. Keep notices. https://www.fsf.org/licenses/license-list.en.html
- Ideas only: PolyForm Shield, DSMSL, "All Rights Reserved", paid licences. [inf]
- Porting Java/JS to C++ is still a derived work, so the same rules apply. [inf]

## A. Renderers outside the game

"Opened" = I read the licence file itself. "Label" = GitHub label or README only.

| Project | Licence | Lang | Assets | Light / AO | Reuse |
|---|---|---|---|---|---|
| BlueMap | MIT, opened [1] | Java | downloads client.jar, opt-in, SHA-1 checked [2][3] | world sky+block light; per-vertex AO [4] | code |
| prismarine-viewer | MIT, opened [5] | JS | build copies textures from `minecraft-assets` into its output [6] | AO only, no light levels in the mesher [7] | code, not its textures |
| deepslate | MIT, opened [8] | TS | caller supplies; demo fetches misode/mcmeta [9] | no AO/light in ChunkBuilder.ts or BlockModel.ts [10] | code |
| minecraft-web-client | MIT, opened [11] | TS | `mc-assets` npm package, textures bundled into build [12][13] | smooth sky+block light + AO [14] | code, not textures |
| Chunky | GPL-3.0, opened [15] | Java | local install jar, or `-download-mc <ver>` [16][17] | path tracer [18] | code |
| Mineways | BSD-2 (Minutor's), opened [19] | C/C++ | tile textures built into the program [20][21] | not studied [?] | code, not tiles |
| Amulet editor / core | **"A licence must be purchased"**, opened [22][23] | Py/C++ | not studied | not studied | **nothing** |
| Mapcrafter (old, 1.13 partial) | GPL-3.0, label [24] | C++ | user's textures [?] | not studied | code |
| block-model-renderer | MPL-2.0, label [25] | JS | user supplies; vanilla not bundled | "accurate lighting and tints" (claim) | code |
| asset-renderer | Apache-2.0, label [26] | [?] | client.jar via Piston API at run time, never shipped | not studied | code |
| schematic-mesher | AGPL-3.0-only, label [27] | Rust | user's pack | AO, greedy meshing | see above |
| mc-unpack (0 stars, new) | MIT or Apache-2.0, label [28] | Rust | user's own client.jar | [?] | code |
| MinecraftBlockRenderer (0 stars, new) | MIT, label [29] | Rust | tells users to get files from a third-party mirror | fixed face shade 1.0/0.8/0.6/0.5 | code |

Do not run binaries from the tiny new repos.

How they read packs: all the maintained ones follow blockstates -> model (parent chain, `#texture` variables, elements, faces, `cullface`, `tintindex`) -> atlas. Cleanest short references: deepslate `BlockModel.ts` [30] (parents, rotation+rescale, UV rotation, generated item layers) and BlueMap `ResourceModelRenderer` [4] (uvlock).

AO facts:
- Standard rule per vertex: `side1 && side2 ? 0 : 3-(side1+side2+corner)`; flip the quad diagonal when `a00+a11 > a01+a10`. [31]
- prismarine-viewer and minecraft-renderer use that rule. [7][14]
- BlueMap differs: up to 4 neighbours, -0.25 each, floor 0.25. [4]
- Vanilla-style smooth light = average of 4 samples per vertex, sky and block separately. [14]

## B. Sodium and greedy meshing

Current licence (`dev` branch) is **PolyForm Shield 1.0.0** [32]: "Any purpose is a permitted purpose, except for providing any product that competes with the software or any product the licensor or any of its affiliates provides using the software." Also "Goods and services compete even when provided free of charge." Not open source by the author's own statement; relicensed 2024-04-06, and earlier revisions stay LGPL-3.0 [33].

Published ideas (read the source, do not copy current code):
- Vertex = 20 bytes: position 2x u32 (20 bits per axis, range -8..24 blocks), colour RGBA8 with AO already multiplied in, UV 2x u16 (15 bits + 1 sign bit for a tiny inward bias against atlas bleeding), light u8 sky + u8 block, material byte, section byte. [34]
- Quads are bucketed by facing so whole face groups the camera cannot see are skipped. [35][36]
- Translucent geometry gets its own sort type per section (none, static, dynamic). [36]
- That Sodium does *not* greedy-mesh: I saw no merging, but found no statement. [?]

Greedy meshing:
- With per-vertex AO, only merge faces whose AO matches at the vertices; still apply the diagonal flip. [31]
- With an atlas, a merged quad cannot just repeat a sub-texture: needs `fract()` in the shader, per-tile mipmaps and a 4-tap trick against seams. Texture arrays remove the problem. [37]
- Per-vertex smooth light differs between cells too, so little merges in lit scenes. [inf]

## C. Animated loading screens and menus

| Project | Licence | How it draws |
|---|---|---|
| NeoForge/FML early window | LGPL-2.1 [38] | own window from the start, drawn on a second thread, then the window is handed to the game [39]; offscreen 854x480 frame, redraw every 50 ms [40, third-party summary] |
| Drippy Loading Screen | DSMSLv3 [41] | FancyMenu layers on the loading overlay; separate early-window module for NeoForge / Forge 1.20.1, capped at 60 fps [42] |
| FancyMenu | DSMSLv3.1 [43] | GIF/APNG/own format; MP4 via extra Watermedia mods, OpenGL only [44] |
| Panoramica | DSMSL, unmaintained [45] | only captures panorama cubes |
| Animated Loading Screen | Zlib [46] | animation that speeds up with loading progress |
| Seamless Loading Screen Continued | MIT [47] | last screenshot as join screen |
| Loading Backgrounds / Smooth Loading Screen / Living Menu | ARR [48][49][50] | images / world panorama / live world behind menu |
| Animated-Mojang (**Bedrock**) | CC0 (says README) [51] | closest to the idea: baked-light 3D cave, camera flight from loading image into menu |

Reported problems:
- FancyMenu: pre-loading big animations or sounds lengthens start; big frames cost RAM and lag. [52]
- FancyMenu: "Video support does NOT work in loading screens". [44]
- 1000 frames at 1080p can take "8GB+" of RAM (author). [53]
- Drippy fixed: screen froze while mods were set up after the early-window hand-off; missing-mod hard crash. Waiting for textures can freeze the loading screen. [42][54]
- NeoForge 26.1: hand-off crashed on Linux + Nvidia + Wayland; workaround `earlyWindowControl=false`, fixed in 26.1.0.3-beta. [55]
- FancyMenu on 26.3: loading-screen crashes and invisible elements, incl. with Vulkan. [56]
- Animated-Mojang: "Native UI loading can still stall the game. Animations cannot display new frames while the game stops rendering." Intro also has a 15 s timeout. [51]
- No measured start-time numbers found. [?]

## D. Rights

EULA https://www.minecraft.net/en-us/eula :
- "you must not distribute anything we've made unless we specifically agree to it" — including "give copies of our game software or content to anyone else" and "make commercial use of anything we've made".
- "the game" includes "...modified versions of a game, part of those things, merchandise, audio-visual content, or anything else we've made."
- "we need all game downloads and updates to come from a source that we authorize."
- "a single Minecraft block (including its textures and its “look and feel”) - we own that".

Usage Guidelines https://www.minecraft.net/en-us/usage-guidelines :
- "Our assets, we mean the code, software, graphics, textures, images, models, sounds and other audio from any of our games and any videos or screenshots taken from our games".
- "Do not redistribute our games or any alterations of our games or game files".
- "commercial use means any uses of our name, brand, or assets that you use and share with others (regardless of whether you receive payment or provide it for free)".
- "You are allowed to create, use, and share videos, streams, and screenshots of you playing or using Minecraft." Money via ads is allowed if "All videos (in their entirety) are free to view".
- "If something isn't covered by these guidelines and we haven't otherwise said it's okay, that probably means we don't want you to do it."
- Required notice, similar to: "NOT AN OFFICIAL MINECRAFT [PRODUCT/SERVICE/EVENT/etc.]. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT". Name "Minecraft" only as a secondary, descriptive part.

What this means [inf]:
- Do **not** ship textures, models or sounds, or atlases made from them, in the repo or the app.
- Screenshots/video inside an app are not named either way: "share" is allowed, bundling in a launcher is a grey area.
- Reading the player's installed files and rendering locally distributes nothing; lowest risk.
- Neither document mentions piston-meta or third-party launchers fetching client.jar. Common practice (BlueMap [2], asset-renderer [26]) is not written permission. [?] Manifest: https://piston-meta.mojang.com/mc/game/version_manifest_v2.json (latest listed: 26.4.1).

### Complementary Shaders
Licence text read: "Complementary License Agreement 1.8" from the Reimagined repo [57]. I did **not** open the LICENSE inside an Unbound r5.x zip [?] (CurseForge lists Unbound only as "Custom License" [58]).
- 1.1 "All Users are free to use This Pack for Normal Usage. This isn't limited to, but includes: a. Using The Pack for gameplay b. Using gameplay footage recorded while using The Pack to create other video content c. Streaming live gameplay footage".
- 0.2 Normal Usage is not "Redistributing (parts of) The Pack" or "Modifying code of The Pack".
- 2.1 "explicitly disallowed to use any code, material, or gameplay footage ... for the purpose of training artificial intelligence models".
- 2.2 "Any usage or redistribution of any part of This Pack that isn't explicitly covered in the \"Grants\" section ... should be treated as \"All Rights Reserved\"".
- Result [inf]: publishing videos is clearly allowed; screenshots are not named but fall under "most usage"; shipping footage inside an app is not named. Ask EminGT in writing before bundling; credit the pack. Never bundle the pack itself (modpacks only via Modrinth/CurseForge systems).

## E. Resource pack formats, 1.8.9 to 26.4

Format numbers [59]: 1 = 1.6.1–1.8.9, 2 = 1.9, 3 = 1.11, 4 = 1.13, 5 = 1.15, 6 = 1.16.2, 7 = 1.17, 8 = 1.18, 9 = 1.19, 12 = 1.19.3, 13 = 1.19.4, 15 = 1.20, 18 = 1.20.2, 22 = 1.20.3, 32 = 1.20.5, 34 = 1.21, 42 = 1.21.2, 46 = 1.21.4, 55 = 1.21.5, 63 = 1.21.6, 64 = 1.21.7, 69.0 = 1.21.9, 75.0 = 1.21.11, 84.0 = 26.1, 88.0 = 26.2, 97.1 = 26.3. 26.4 resource number not read [?].

| Feature | File | Since | Preview difficulty and why |
|---|---|---|---|
| Folder + file renames | `textures/blocks`,`items` -> `block`,`item` | 1.13 [60] | medium: folders easy, many file names need a mapping table |
| pack version | `pack.mcmeta`: `pack_format`; `min_format`/`max_format`, minor versions | 1.6.1; new fields 1.21.9 [59][61] | easy |
| Overlays | `overlays.entries` + subfolders | 1.20.2 (`formats`; min/max from 1.21.9) [61][62] | medium: version-range match, ordered file lookup |
| Variants | `blockstates/*.json` | 1.8 [63] | easy; weighted random lists need a seed |
| Multipart | same | 1.9 [59] | medium: AND/OR conditions, `a|b` values |
| uvlock, variant x/y/z | same | z from 1.21.11 [63] | medium: UV counter-rotation |
| Model parents, elements | `models/**.json` | 1.8 | medium: inheritance, texture variables, auto UVs, rescale [64] |
| Free / multi-axis element rotation | models | free angles 1.21.6, multi-axis 1.21.11 [59] | easy if done with matrices |
| Animation | `*.png.mcmeta`: `frametime`, `frames[{index,time}]`, `interpolate`, `width`,`height` | whole range [?] | medium: frame order, blend, atlas update [65] |
| Biome tint | `tintindex` + `textures/colormap/{grass,foliage}.png`, `dry_foliage` | newer versions add dry_foliage | medium: tint colours are hard-coded per block; birch, spruce, swamp differ [65] |
| Block entities (chest, bed, sign, banner) | `textures/entity/**` | beds, signs became block models in 26.2 [66] | hard: geometry is in game code |
| OptiFine CTM | `optifine/ctm/**/*.properties` | OptiFine only | hard: ~15 methods, neighbour rules [67][68] |
| Continuity (Fabric, LGPL-3.0 [69]) | reads the OptiFine format plus own extensions | mod | same as CTM |
| Emissive | `optifine/emissive.properties`, suffix `_e` | OptiFine / Continuity | easy: second full-bright layer [70] |
| Model light_emission | element field 0–15 | [?] version | easy [64] |
| Item overrides | `overrides` with predicates in item model | until 1.21.3; removed 1.21.4 [71] | medium: fixed predicate list per era |
| Item definitions | `assets/<ns>/items/*.json` | 1.21.4 [71][72] | hard in full (select, range, condition, composite, special); easy for plain `model` |
| Item atlas split | items no longer in blocks atlas | 1.21.11 [59] | easy |
| `mipmap_strategy`, `alpha_cutoff_bias` | `.mcmeta` `texture` | 1.21.11 [59] | easy to ignore; affects distant foliage |
| Texture entry object `{sprite, force_translucent}`; render pass from sprite alpha | models | 26.1 [73] | easy, but a string-only parser breaks |
| `shade` removed -> `shade_direction_override` | element | 26.3 snapshots [74] | easy: accept both |
| Core/post shaders | `shaders/**` | changes every few versions | out of scope for a preview [inf] |

Old packs: 1.19.3 removed the game's auto-fixers for format 3 and 4 packs [59], so support each era natively [inf].

## F. Video playback

- **dav1d**: BSD-2-Clause [75]. About 0.9 MB [76, third-party]; MSYS2 UCRT64 package 0.86 MB download, 4.98 MB installed with exe and static lib [77]. Decoder only: a container reader is still needed [inf].
- **OpenH264**: source is BSD. Cisco's patent cover applies only to Cisco's binary, and only if it "is separately downloaded to an end user’s device, and not integrated into or combined with third party software prior to being downloaded", the user can disable it, and the line "OpenH264 Video Codec provided by Cisco Systems, Inc." is shown [78]. Building it yourself gives no patent cover [inf].
- **Windows Media Foundation**: H.264 up to High profile level 5.1, Windows 7+ [79]. N editions lack media technologies until the Media Feature Pack is added [80]; Microsoft states MF itself is not included in Windows 8 N/KN [81]. Needs a fallback [inf].
- **VideoToolbox**: H.264 on all Apple Silicon; AV1 hardware decode only M3 and later [82]; use dav1d on M1/M2.
- **Linux**: no guaranteed system decoder; depends on installed GStreamer/FFmpeg plugins [inf].
- **Qt 6.2 backends**: GStreamer (Linux), WMF (Windows), AVFoundation (Mac); no FFmpeg backend [83][84].
- Newer Qt: FFmpeg backend is the default (LGPL 2.1+), deploy tools skip it on Linux/X11, WMF backend deprecated since 6.10 [85][86]. "H.264 ... may be covered by patents" and Qt licences do not cover fees [85].
- Sizes: Qt's own FFmpeg set not measured [?]. For scale, a third party reports 11.55 MiB for six playback-only FFmpeg DLLs vs about 89 MiB full [87].

## Links
1 https://raw.githubusercontent.com/BlueMap-Minecraft/BlueMap/master/LICENSE  |  2 https://bluemap.bluecolored.de/wiki/configs/Core.html
3 https://github.com/BlueMap-Minecraft/BlueMap/blob/f6304093/core/src/main/java/de/bluecolored/bluemap/core/resources/MinecraftVersion.java  |  4 https://github.com/BlueMap-Minecraft/BlueMap/blob/f6304093/core/src/main/java/de/bluecolored/bluemap/core/map/hires/block/ResourceModelRenderer.java
5 https://raw.githubusercontent.com/PrismarineJS/prismarine-viewer/master/LICENSE  |  6 https://raw.githubusercontent.com/PrismarineJS/prismarine-viewer/master/viewer/prerender.js (https://github.com/prismarinejs/minecraft-assets/ shows no licence)
7 https://raw.githubusercontent.com/PrismarineJS/prismarine-viewer/master/viewer/lib/models.js  |  8 https://raw.githubusercontent.com/misode/deepslate/main/LICENSE
9 https://raw.githubusercontent.com/misode/deepslate/main/demo/main.ts  |  10 https://raw.githubusercontent.com/misode/deepslate/main/src/render/ChunkBuilder.ts
11 https://raw.githubusercontent.com/zardoy/minecraft-web-client/next/LICENSE  |  12 https://github.com/zardoy/minecraft-web-client/blob/next/rsbuild.config.ts
13 https://www.npmjs.com/package/mc-assets (code MIT: https://raw.githubusercontent.com/zardoy/mc-assets/main/LICENSE)  |  14 https://cdn.jsdelivr.net/npm/minecraft-renderer@0.1.96/src/mesher-shared/models.ts
15 https://raw.githubusercontent.com/chunky-dev/chunky/master/LICENSE  |  16 https://chunky-dev.github.io/docs/support/troubleshooting/
17 https://chunky-dev.github.io/docs/reference/user_interface/chunky_launcher/headless/  |  18 https://github.com/chunky-dev/chunky
19 https://raw.githubusercontent.com/erich666/Mineways/master/license.txt  |  20 https://www.mineways.com/downloads.html
21 https://www.mineways.com/mineways.html  |  22 https://raw.githubusercontent.com/Amulet-Team/Amulet-Map-Editor/0.10/LICENSE
23 https://github.com/Amulet-Team/Amulet-Core/blob/2.0/LICENSE  |  24 https://github.com/mapcrafter/mapcrafter
25 https://github.com/ewanhowell5195/block-model-renderer/  |  26 https://github.com/minecraft-library/asset-renderer/blob/master/README.md
27 https://github.com/schem-at/schematic-mesher  |  28 https://github.com/patodois/mc-unpack
29 https://github.com/lechixy/MinecraftBlockRenderer  |  30 https://raw.githubusercontent.com/misode/deepslate/main/src/render/BlockModel.ts
31 https://0fps.net/2013/07/03/ambient-occlusion-for-minecraft-like-worlds/  |  32 https://raw.githubusercontent.com/CaffeineMC/sodium/dev/LICENSE.md
33 https://github.com/CaffeineMC/sodium/issues/2400  |  34 https://github.com/CaffeineMC/sodium/blob/61108fc4/common/src/main/java/net/caffeinemc/mods/sodium/client/render/chunk/vertex/format/impl/CompactChunkVertex.java
35 https://github.com/CaffeineMC/sodium/blob/ed6c1afe/common/src/main/java/net/caffeinemc/mods/sodium/client/render/chunk/compile/tasks/ChunkBuilderMeshingTask.java  |  36 https://github.com/CaffeineMC/sodium/blob/ed6c1afe/common/src/main/java/net/caffeinemc/mods/sodium/client/render/chunk/translucent_sorting/TranslucentGeometryCollector.java
37 https://0fps.net/2013/07/09/texture-atlases-wrapping-and-mip-mapping/  |  38 https://raw.githubusercontent.com/neoforged/FancyModLoader/main/LICENSE.txt
39 https://lexxie.dev/neoforge/26.1/net/neoforged/fml/earlydisplay/DisplayWindow.html  |  40 https://deepwiki.com/neoforged/FancyModLoader/6.1-early-display-system
41 https://github.com/Keksuccino/Drippy-Loading-Screen/  |  42 https://github.com/Keksuccino/Drippy-Loading-Screen/blob/main/changelog.txt
43 https://raw.githubusercontent.com/Keksuccino/FancyMenu/master/LICENSE.md  |  44 https://docs.fancymenu.net/docs/en-US/video
45 https://www.curseforge.com/minecraft/mc-mods/panoramica  |  46 https://modrinth.com/project/cGHt9WgV
47 https://modrinth.com/mod/seamless-loading-screen-continued  |  48 https://modrinth.com/mod/loading-backgrounds
49 https://modrinth.com/mod/smooth-loading-screen  |  50 https://www.curseforge.com/minecraft/mc-mods/living-menu
51 https://github.com/MRUIAW/Animated-Mojang  |  52 https://docs.fancymenu.net/docs/en-US/faq
53 https://github.com/Keksuccino/FancyMenu/issues/121  |  54 https://gist.github.com/Keksuccino/b5f8bdad204be04566a69b914ff1554d
55 https://github.com/neoforged/NeoForge/issues/3008  |  56 https://github.com/Keksuccino/FancyMenu/blob/master/changelog.txt
57 https://raw.githubusercontent.com/ComplementaryDevelopment/ComplementaryReimagined/main/License.txt  |  58 https://www.curseforge.com/minecraft/shaders/complementary-unbound/license
59 https://minecraft.wiki/w/Pack_format  |  60 https://minecraft.wiki/w/Java_Edition_1.13/Resource_pack_changes
61 https://minecraft.wiki/w/Pack.mcmeta  |  62 https://feedback.minecraft.net/hc/en-us/articles/19703470383757-Minecraft-Java-Edition-1-20-2
63 https://minecraft.wiki/w/Blockstates_definition  |  64 https://minecraft.wiki/w/Model
65 https://minecraft.wiki/w/Resource_pack  |  66 https://feedback.minecraft.net/hc/en-us/articles/46690753273997-Minecraft-Java-Edition-26-2
67 https://optifine.readthedocs.io/ctm.html  |  68 https://github.com/sp614x/optifine/blob/master/OptiFineDoc/doc/ctm.properties
69 https://github.com/PepperCode1/Continuity  |  70 https://optifine.readthedocs.io/emissive%5Ftextures.html
71 https://www.minecraft.net/en-us/article/minecraft-java-edition-1-21-4  |  72 https://minecraft.wiki/w/Items_model_definition
73 https://feedback.minecraft.net/hc/en-us/articles/44551668333837-Minecraft-Java-Edition-26-1  |  74 https://feedback.minecraft.net/hc/en-us/articles/47197422514061-Minecraft-Java-Edition-26-3-Snapshot-3
75 https://raw.githubusercontent.com/videolan/dav1d/master/COPYING  |  76 https://codecs.wiki/docs/utilities/dav1d
77 https://packages.msys2.org/packages/mingw-w64-ucrt-x86_64-dav1d  |  78 https://www.openh264.org/BINARY_LICENSE.txt
79 https://learn.microsoft.com/en-us/windows/win32/medfound/h-264-video-decoder  |  80 https://support.microsoft.com/en-us/windows/media-feature-pack-list-for-windows-n-editions-c1c6fffa-d052-8338-7a79-a4bb980a700a
81 https://learn.microsoft.com/en-us/windows/win32/medfound/about-the-media-foundation-sdk  |  82 https://kcenon.github.io/video_converter/reference/03-videotoolbox-hardware-acceleration/ (third-party; also https://github.com/moonlight-stream/moonlight-qt/issues/1125)
83 https://doc.qt.io/qt-6/whatsnew62.html  |  84 https://www.qt.io/blog/qt-multimedia-in-qt-6
85 https://doc.qt.io/qt-6/qtmultimedia-index.html  |  86 https://doc.qt.io/qt-6/qtmultimedia-attribution-ffmpeg.html
87 https://deckardplayer.com/ffmpeg/
