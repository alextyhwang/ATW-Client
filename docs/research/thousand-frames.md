# A thousand frames in a lobby, 144 with shaders

How it can be done, December 25, 2026. From our measurements, other projects' code and talks; no game was started for it. **[us]** measured by us, **[others]** measured by the makers, **[est]** an estimate made here.
Code was read in parts, so read a file whole before taking it.

**In short**

- **1,000 on average in a full lobby is just possible on the fast PC by adding up estimates, and nobody has shown it. Today it is 183 [us].** Closest: [cesium](https://github.com/BrandonHowe/cesium) at 267 FPS in its copy of a hub with 150 players and 200 lines of text (RTX 2060); its 620 is a scene with 72 players. [Stein](https://github.com/stein-project/bridge) has 984 with 400 armored players standing still, without a server's load. [others]
- **The 1 % low is another job.** At 1,000 FPS, 20 frames a second hold a game tick. That is 2 %, so the slowest 1 % are always ticks. In our lobby a frame with a tick takes 3.6 ms more than one without [us]. With 0.85 ms of drawing that would be about 225; 1 ms more gives about 540 [est]. Stein's fight: 946 to 1,018 on average, 250 to 262 at 1 % [others].
- **144 as a 1 % low**: likely on the RTX 4070 at 1440p up to Medium. On the M3 Pro in all its pixels only Mellow; the heavier looks need half the resolution and shadows that are kept.

## 1. The millisecond

The lobby on a 7800X3D and RTX 4070 takes **5.46 ms** of the game's thread, 183 and 162 FPS in two starts, 1 % low 66 and 60 [us]. What of each part is needed every frame, once a tick or never stands in its guide, `docs/LOBBY.md` (branch
`lobby-scene-benchmark`, 8cf37129). Here is what each idea can bring:

| Part | Now, ms [us] | At best [est] | By |
| --- | --- | --- | --- |
| Names above 250 heads | 1.40 | 0.08 | finished text kept, one record each, one draw |
| Armor, items in hands | 1.14 | 0.12 | one draw a picture over all wearers, matrices from the chip |
| Outlines | 0.41 | 0.05 | in the same draw as the bodies |
| Bodies of players and stands | 0.47 | 0.09 | as armor; stands that stand still in one buffer |
| Item frames | 0.30 | 0.02 | one kept mesh |
| Other entities, shadows | 0.24 | 0.05 | one draw for all round shadows |
| Ground: drawing, search | 0.52 | 0.10 | one indirect draw a layer; search only on a change |
| Ticks | 0.28 | 0.06 | the same work over more frames |
| Map | 0.14 | 0.03 | one draw |
| The rest | 0.56 | 0.20 | HUD and signs kept |
| Together | 5.46 | 0.80 | |

- **No part alone gets there.** All six rows of entities and names at their best: 1.9 ms, about 520 FPS. The ground too: 1.5 ms, 670. Only with map, ticks and the rest it is 0.8.
- **Ideas for terrain pay least.** Mesh shaders, hiding by depth and visibility buffers touch 0.30 ms: drawing the ground for nothing would give about 194 instead of 183 FPS. Text and small models are half of the frame.
- **Three fifths of the time is inside OpenGL calls** [us]. Fewer calls first, a second thread for what is left. Mesa's own second thread brought nothing [us].
- **Frames with a tick take 8.7 ms, others 5.1** [us]. An earlier profile found the difference half in the tick (block pictures, our map's look at the ground) and half in drawing, above all names: Overlay's caches for them all end with the same tick. Give
  each player their own moment, or let entries end when their content changes.
- **The longest frames are something else:** single ones of 78 and 322 ms, in rounds where the collector took 12 to 13 ms in all [us]. Their cause is open. Garbage is 1.2 MB a frame, so 1.2 GB a second at 1,000 FPS if it stays.

**On the Mac calls decide.** One frame with 40 players makes 19,602: players 11,868, ground 5,203, map 1,434, HUD 335 [us]. At 210 FPS that is at most 0.24 µs a call with all other work counted in. If calls may take 0.4 ms, about 1,600 are allowed. So no driver alone gets there, however good.

**Other cores** can take: turning a finished list of draws into the chip's commands; the search for what is in view, on copied numbers; poses and particles from copied numbers; building chunks (they do already). **The game's thread keeps** everything that reads the world or an entity, and every event of Lunar and Weave. At most one frame may wait, or input gets later.
**The chip** does matrices of all parts, letters, particle corners, outline colors.

## 2. Crowds

**Fastest known:** copy a few numbers per player, let a compute shader make all matrices, draw each part once for all players, skins in one texture array. Stein does it with the game's own sine table: 99.5 % of the matrices equal to the last bit. At most 2.5 µs a player, the whole frame counted in (Ryzen 8600G, RX 7600, 1080p) [others]; ours take about 29 [us].
cesium keeps meshes but poses each player in the game's code: that is the gap between 267 and 984.

- **Cost** [est]: about 1,600 corners a player with armor, glint and outline, so 160,000 for 100. Chip: 0.1 to 0.2 ms on an M3 Pro, below 0.1 on an RTX 4070. Game's thread: about 0.3 ms with 150 stands. The chip was never the problem.
- **Names:** one record each over letters that stay on the chip, both passes from the same record.
- **Outlines:** nobody has ours. Idea: a player's number in the stencil in the same draw, then one pass over the screen for all colors. Overlapping players are the hard case.
- Only opaque parts may be regrouped. Glint and labels keep their order.

## 3. Ground

| Who, where [others] | 12 or 16 chunks | 32 chunks |
| --- | --- | --- |
| [Meshelium](https://github.com/ajz811/Meshelium), mesh shaders, 26.x, RX 9070 XT, 1080p, against the game's Vulkan | 1,621 to 2,437 (12) | 393 to 1,206 |
| [Nvidium-vk](https://github.com/Svffer/Nvidium-vk), RTX 3070 laptop, against Sodium on Vulkan | 1,444 to **1,380** (16) | 752 to 926 |
| cesium, 1.8.9, RTX 2060, 1080p, against OptiFine M5 | 575 to 1,358 (16) | – |
| [metal189](https://github.com/bomberfish/metal189), 1.8.9, M4 Pro, 1440p | 865 to 1,073 (16) | – |

- **12 to 16 chunks:** one indirect draw a layer, whole face groups turned away left out, the search without garbage and only when something changed. No hiding by depth: it costs 0.09 ms and pays only above about 0.65 ms of ground on the chip [others, Meshelium].
- **24 to 32:** add [two-phase hiding](https://advances.realtimerendering.com/s2015/aaltonenhaar_siggraph2015_combined_final_footer_220dpi.pdf): draw what was visible, test the rest against that depth. On an Xbox One 250,000 objects took 2.3 ms of the chip and 0.2 of the processor [others].
- **Changing chunks** make the longest frames: 19 uploads at once took Stein 10.4 ms [others]. Limit uploads by time, about 0.3 ms a frame; a block the player changed goes first, always at once.

## 4. 144 with any shader

**Where a frame goes.** Complementary Reimagined, RX 9070 XT, 1080p: 3.92 ms, of it ground 1.80, shadow and its light volume 1.24, all passes over the screen about 0.7 [others, [per pass](https://github.com/horizon-rust/horizon/issues/15213)]. In Vitrail, Unbound took 7.05 ms and without shadows 1.96 [others, [source](https://github.com/avpbynf/vitrail-shaders)]. So shadows are a third to two thirds, before anything else.

**What can be saved below an unchanged pack**, best first:

1. **Keep the shadow of the ground, draw what moves into it every frame.** The shadow camera moves in steps, and the pack is told the matrix the map was made with, so it stays right. Not with packs or levels that write colored light into the shadow pass. *Every other frame* helps the average only: the full frames are then the slowest 1 %.
2. **Only what can throw a shadow into the picture.** Iris does it; OptiFine for 1.8.9 has to be checked.
3. **Fewer pixels.** MetalFX's simple scaler took 1.1 ms for 3024x1964 on an M2 Pro [others]. The better one needs motion vectors and jitter, which packs do not hand out.
4. **On Apple's chips, no needless loading and storing.** One 16-bit target of this screen is 47 MB; loaded and stored 144 times a second that is 14 of 150 GB/s [est].
5. Half-rate passes and variable rate change the picture or need the pack's help. Leave them.

M3 Pro: measured on 26.4.1 with Metal at 2560x1440, the rest by a model [est]: shadows 35 % of the frame, of which 80 % can be kept; 60 % grows with the pixels; the 1 % low is 0.82 of the average, as measured on Low. So a 1 % low of 144 needs 176 on average, 5.7 ms.

| Look | 1440p [us] | 3024x1964 | The same, half of each side, scaled up, shadows kept | RTX 4070, 1440p, three times the M3 Pro |
| --- | --- | --- | --- | --- |
| Mellow, Medium | 252 | about 180: just | holds | holds |
| MakeUp, Medium | 159 | 116: no | holds | holds |
| Complementary Reimagined, Low | 92 | 67: no | about 190: likely, 1 % low near 159 | 274: holds |
| The same, Medium | 63 | 46: no | 144: no | 187: just, 1 % low near 154 |
| BSL, Medium | 73 | 53: no | 162: close, 1 % low near 133 | 217: holds |
| Complementary Unbound, Medium | 56 | 41: no | 130: no | 166: not quite; about 230 with shadows kept |

"Three times" is [3DMark Steel Nomad Light](https://www.notebookcheck.net/Apple-M3-Pro-18-Core-GPU-Benchmarks-and-Specs.782445.0.html), 18,260 to 6,126 for 18 cores. High levels hold nowhere on the Mac. Over water Reimagined falls from 63 to 52, so "stable" needs a reserve. The processor has to stay below 5.7 ms too, shadow pass included. 1.8.9 with packs is not measured.

## 5. What metal189 left on the table

1. **Crowds:** a list, a matrix and a draw for each part. 228 FPS with 300 mobs at 1080p on an M4 Pro [others].
2. **It makes the chip's commands on the game's thread**, though its frame is one finished list that a second thread could take.
3. **State and text:** each change of state or matrix ends a batch; letters are 56 bytes a corner and never kept.
4. **The game's own work** is as it was: tick, entity walk, names, particles.
5. **Ground and depth:** nothing hidden is left out, and depth is stored each frame, up to 30 GB/s at 1,000 FPS on this screen.

It rests beside OptiFine, so it cannot be our client. Its list executor, ground on the chip, search and way of showing frames can be taken (Apache-2.0, with notice). For the hand-over cesium is the better model (MIT): state and matrices in Java, a ring of commands, a second thread, all beside OptiFine HD U M5.

## 6. Order of building

For 1.8.9 on the Mac. Its lobby is not measured yet, so gains are [est] for the 5.46 ms of the PC. Steps 1 to 7 leave about 1.2 ms, 830 FPS; the last part has to come from the second thread and from "the rest". On the Mac the ground weighs more: 27 % of the calls. Prove each in the [lobby](../PERFORMANCE.md#measure), A B B A, frames with and without a tick apart, pictures compared.

| | Step | Take from | Gain, ms | Effort | Risk | Also proven by |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Names, item frames, signs, heads as kept meshes | cesium | 1.6 | 1 to 2 weeks | old text | calls for names on the Mac: 2,200 to under 10 |
| 2 | Armor and items, then bodies, stands, shadows in one buffer | Stein, cesium | 1.6 | 2 to 3 weeks | cosmetics, capes, other models: keep the old way | calls per player: 297 to under 5 |
| 3 | Outlines in the same draw | ours | 0.35 | 1 week | overlapping players | masks equal |
| 4 | Ground: one indirect draw a layer | metal189 | 0.25 | 2 weeks | OptiFine's own textures | calls: 5,203 to 4 |
| 5 | Map and HUD as kept pictures | ours | 0.2 | 1 week | late numbers | picture right after each change |
| 6 | Search without garbage, only on a change | metal189, cesium | 0.15 | 1 week | holes in the ground | same list as the game's |
| 7 | State and matrices answered from memory | cesium | 0.1, more on the Mac | days | a mod that changes state behind our back | 1,647 questions become 0 |
| 8 | Commands made on a second thread | cesium's recorder | part of what is left in calls | 2 weeks | order, later input | click to picture no later |
| 9 | The tick: caches that do not all end at once, moving pictures and the map's ground spread out; then entities, particles, active chunks | ours; then cesium's `TickOpt` | 1 % low | 2 weeks | game rules: nothing a server sees | longest frame with a tick |
| 10 | Packs: shadows of the ground kept, then scaling | Vitrail's idea | shaders only | 3 weeks | wrong shadows while walking | walking films, 1 % low |

Steps 2, 4 and 8 need the Metal way out: Apple's OpenGL 2.1 has no compute shader and no indirect draws. 1, 5, 6, 7 and 9 help with it as well and can ship first.

**What carries over**

| Part | 1.8.9, Windows and Linux | Newer versions |
| --- | --- | --- |
| Instance buffer, pose shader | as it is, with OpenGL 4.3 or Zink | the buffer up to 26.x; angles come from the game, which has more poses |
| Names, letters on the chip | as it is | as it is |
| State from memory, commands on a second thread | large on Zink [est] | probably small: the game describes its draws itself there. Not checked |
| Ground, search | same data, another way out | no: Sodium is there. Hiding by depth from 24 chunks on |
| Outlines, map, HUD pictures | as it is | shared already in part |
| The tick | the same classes | other code; measure first |
| Shadows kept | OptiFine | Iris; one idea, two adapters |

**Not reachable as asked:** a 1 % low of 1,000 in a lobby, because the tick alone would have to fit beside the drawing in one millisecond; and Complementary, BSL or MakeUp with 144 in all pixels of the MacBook.

**Not known:** where the longest frames come from, OptiFine's shadow culling, the exact shares of each pack on the M3 Pro, the lobby on the Mac.
