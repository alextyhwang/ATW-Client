# Shaders on every version and renderer

A plan, December 2026. Its main step is done: on 26.4.1 Iris runs with Metal, and all five looks were seen there ([Metal](../METAL.md#iris-on-pure-metal)). Statements about other projects on Metal are marked **read** (source,
or what the makers report), **translated** (Apple's compiler accepted it) or **seen**.

## Recommendation

**Main look: Complementary Reimagined, unchanged, on all three renderers.** OpenGL and Vulkan have it. On Metal it is drawn by
the Iris part of [macos-metal-shaders](https://github.com/LaTruellePT/macos-metal-shaders), a copy of the Pure Metal we ship, in a build of our own.

Open, in this order:

1. **26.3 and later versions on Metal.** The build is for 26.4.1. 26.3 has another Pure Metal (1.1.1) and an older Iris.
2. **Older versions on the Mac**: look at the packs with Apple's OpenGL. Only if they are too slow, [Mercury](https://github.com/pparanoiidd/mercury).
3. **Pure Metal's own looks**, `shaders=low` in `config/puremetal.properties`, for versions without Iris on Metal: no download, but not Complementary. Medium drew 123 FPS where Complementary's Medium drew 63.

## What we have

The first four columns come from `python scripts/versions/shadertable.py`. Re, Un: Complementary Reimagined, Unbound. Ma: MakeUp. Me: Mellow.

| Versions | OpenGL (Windows, Linux) | Vulkan (Windows, Linux) | OpenGL (Mac) | Complementary on Metal |
| --- | --- | --- | --- | --- |
| 1.8.9 (OptiFine) | all 5 | all 5 (Zink) | BSL, MakeUp | no Iris; only with OpenGL on Metal, and slower ([trial](#what-the-trials-showed)) |
| 1.16.5 | Re Un BSL, broken: Me Ma | the game has none | broken: all | not possible: Mercury starts at 1.19 |
| 1.17.1, 1.18.2 | 1.17.1: Re Un BSL, broken: Me Ma; 1.18.2: all 5 | the game has none | not looked at | not possible, as above |
| 1.19.2 to 26.1.2 | all 5 | the game has none | 1.20.1 and 1.21.11: all 5; others not looked at | Mercury (read) |
| 26.2 | all 5 | Iris ends the game | not looked at | Mercury (read) |
| 26.3 | all 5 | all 5 | crashes when the pack is changed | Mercury (read) |
| 26.4 | all 5 | all 5 | not looked at | not tried: our build is for 26.4.1 |
| 26.4.1 | all 5 | all 5 | crashes when the pack is changed | all 5 (seen) |

"Not looked at" is only untested. Complementary and BSL work on all 32 versions, so no other pack is needed to fill a hole.

## What runs packs on Metal

We found no plan for it in Iris, which [calls](https://github.com/IrisShaders/Iris/blob/26.3-new/docs/usage/drivers.md) Macs with Apple's chips unsupported. Pure Metal excludes Iris. These do it (read, December 24); nearly
all are weeks old, by one or two people, and made with AI:

| Project | Last change, licence | Minecraft | What is claimed |
| --- | --- | --- | --- |
| **macos-metal-shaders** | Dec 15, Apache-2.0 | 26.4 | The real Iris and Sodium on Pure Metal, 5,400 lines more. No numbers, no reports |
| **Mercury** with [WineMetalGL](https://github.com/metalsharp/WineMetalGL) | Dec 19, LGPL-3.0 | 1.19 to 26.x | Replaces Apple's OpenGL below the game. 26 packs, all of ours. Complementary 139 FPS against 84, M3 Pro |
| [Cadence](https://github.com/BattledGamerCF/Cadence) | Dec 20, Apache-2.0 | 26.3 | Replaces Sodium and Iris. 23 of 25 packs. Sky and moon were reported wrong, since closed |
| [Nativium](https://github.com/Crash09N/nativium) | Oct 24, Apache-2.0 | 26.3 | Iris through an adapter. Complementary 98 FPS against 80, M3 Max |
| [MineMetal](https://github.com/ZioXel/MineMetal) and its Iris | Oct 18, LGPL-3.0 | 26.3 | Five packs. Open report: Unbound without sun and moon |
| [Leadlight](https://github.com/ohjey/leadlight), [Luxium](https://github.com/hecbatista/luxium) | Oct 23, Nov 25, LGPL-3.0 | 26.2, 26.3 | Beside Metallum, "vibecoded as hell" in its own words. Luxium: Unbound 90 FPS against 81, M1 Max |
| [Quicksilver](https://github.com/momoshamiko/quicksilver) | Dec 24, Apache-2.0 | 26.4 | An engine of its own; excludes Iris |

## What the trials showed

- **Vulkan (seen)**: all five on 26.4.1 on Windows, with our map. OpenGL was seen before.
- **Metal (translated)**: what Iris made of the packs for Vulkan on 26.4.1 went through the translator of macos-metal-shaders and Apple's compiler on an M3 Pro. All 2,032 shaders
  were built and all 1,016 pairs linked: the five packs in the Overworld, Complementary Reimagined also in the Nether and the End.
- **Metal (seen)**: the picture is the one of Vulkan and OpenGL, 26 to 38 % faster than with Apple's OpenGL ([numbers](../METAL.md#iris-on-pure-metal)).
- **1.8.9 (seen, without the game)**: WineMetalGL drew 2,000 display lists with light, fog and GLSL 1.20 into memory like Apple's OpenGL (0.008 % of the values differ visibly), but its calls took 4.8 ms instead of 1.6.

The tools are in `scripts/mac/shaders`.

## The ways

| | Looks | Frames | Effort | Risk |
| --- | --- | --- | --- | --- |
| **A. Iris on Pure Metal** | Complementary as everywhere | 26 to 38 % more than with Apple's OpenGL | Middle, and again with each Iris, Pure Metal and Minecraft | One author; hooks into the inside of Iris |
| **B. Mercury** | The same, on more versions | Its makers: 1.4 to 1.7 times Apple's OpenGL | Small: one mod, 6 MB. It built from source here; the sources we use open no connection | Two weeks old, and everything is drawn through it |
| **C. Pure Metal's own looks** | Good, not Complementary | Not measured by us | Small | 26.3 and later on the Mac only |
| **D. Looks of our own** | Clearly behind Complementary | Cheap | Large | Ours to keep alive on 32 versions |

**About D** (read, not tried, because A did not fail). From 1.21.5 the game's own post effects can read color and depth. That gives color, bloom, sun rays, fog and soft shade in corners. Moving plants, water and real shadows need
the world drawn again and other programs for the ground inside Sodium, which is what Iris is. Older versions need the same in their own OpenGL. Beside Complementary it looks like a filter, and for weak computers there are MakeUp and Mellow.

## Which pack

| Pack | Our versions | Low, Iris Xe | Last change | Pass on or change? |
| --- | --- | --- | --- | --- |
| **Complementary**, both | all | 24 to 33 FPS | Dec 3 | [Own licence](https://github.com/ComplementaryDevelopment/ComplementaryReimagined/blob/main/License.txt): unchanged only through Modrinth or CurseForge; changed only with another name, another look and much code by people |
| BSL | all | 33 to 39 | Dec 20 | No; changing for oneself is allowed |
| MakeUp | not 1.16.5, 1.17.1 | 79 to 89 | Nov 28 | Yes, LGPL-3.0 |
| Mellow | not 1.16.5, 1.17.1 | 85 to 121 | Dec 11 | Yes, MIT |
| Photon | names 1.16.5 to 26.3 | - | Oct 19 | Yes, but not on sites that pay makers |

Complementary keeps the look of Minecraft, works everywhere and is kept up to date. Photon, the best of the others, names neither 1.8.9 nor 26.4.

**The licence fits A and B**: the player downloads the original, and a translator reads it while the game runs, as Iris does. Changing the pack's own text on the player's computer is not among what the licence allows, so that would
need its makers' yes. We do not need it.

**The default set** (off until somebody clicks):

| Computer | First | Also |
| --- | --- | --- |
| Weak: built-in graphics, under 3 GB | MakeUp, Low | Mellow, Low |
| Middle | Complementary, Low | MakeUp, High |
| Strong, from about 6 GB | Complementary, Medium or High | Unbound, BSL |
| Mac, 26.4.1 | Complementary, Low | MakeUp or Mellow, Medium |
| 1.16.5, 1.17.1 | Complementary, Low | BSL |

## To try on a Mac

When games may start there again, with [the script](../METAL.md#iris-on-pure-metal):

1. Done: BSL and MakeUp work with Apple's OpenGL on 1.8.9 ([why only these](../SHADERS.md#known-failures)).
2. Our build on a Mac with 8 GB: the game takes 7 to 8 GB with a pack.
3. Mercury on 1.21.11 against Apple's OpenGL.
