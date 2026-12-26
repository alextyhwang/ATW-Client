# Shaders

The Shaders page in the game and its plain list in the launcher's Packs tab: which looks are offered, how they are loaded, and what happens when a pack fails.
OptiFine draws them on 1.8.9, Iris everywhere else, and the page is the same for both. Off is the default, and nothing is ever chosen by itself. How the pages look
is in [SHARED_PAGES.md](SHARED_PAGES.md#shaders).

| Part | What it does |
| --- | --- |
| `res/shader-looks.json` | the looks: name, one line, weight, the pack's own Low, Medium and High, files by hash, and on which version and renderer each was seen working |
| `src/core/shaders/shaderdesk.*` | which looks are offered, every word, downloads, questions; for the launcher's list and, through `atw-launch --shaders` (`shaderservice.h`), the game's page |
| `src/core/shaders/lookstore.*` | the packs of the looks, once for all versions, in `data/looks` |
| `src/core/shaders/shaderfiles.*` | what Iris and OptiFine read: the pack in use, a pack's settings, the renderer in `options.txt` |
| `Shaders`, `ShaderLink`, `ShadersPage`, `ShaderPreview`, `ShaderTry`, `ShaderPictures` in ATW Rebrand | loading a pack in the game, watching over it, the pages and their pictures; shared by all versions |
| `GameShaders`, one in ATW Rebrand and one in `modern/` | OptiFine and Iris behind the interface `ShaderEngine`, by reflection |

**Every way to choose shaders leads to our page**, with and without a look: Iris' key (I from 26.2, O before) and its entry on Sodium's page as well (`Menus.instead`). Iris' own screen, where each pack's
single settings are, opens only from our buttons: "Advanced" on the page and "Iris's own page" in the Settings tab (`Menus.openAsked`).

## Offer a look

**Three looks, no more**: Complementary Reimagined, the most used by far, BSL, the classic that works everywhere, and MakeUp, the most used light one, for weak computers. A new one takes the place of another. Each has
Low, Medium and High, the pack's own presets, and the page shows only these; every single setting is behind "Advanced". A pack that is no longer among them stays in use where somebody has it, under "Your own".

The launcher's list shows each look as a card with its picture (`NAME-card.jpg`), one line, and how heavy it is; the look in use has Low, Medium and High there as buttons (`PackList::levelRequested`, or the left and right arrow keys). Off and the three fit without scrolling. A package without the pictures has plain rows, and the levels only in the game.

**A look is offered only where it was seen**: in a world on that version and renderer, with outlines, minimap and world marks. After looking, write it down:

```powershell
python scripts/versions/shaderlooks.py files                                                    # the packs' newest files
python scripts/versions/shaderlooks.py seen 26.4.1 vulkan makeup reimagined bsl  # replaces what was written: name every look that works
```

- `light` means 60 FPS and more on Low on a laptop with Intel Iris Xe at 1920 x 1080, `heavy` less than that.
  [Measured](archive/VERSIONS_MEASUREMENTS_2026-12.md#what-the-shader-looks-cost-on-a-laptop) there on Low, with 150 to 240 FPS without a look: MakeUp 79 to 89,
  BSL 33 to 39, Complementary 24 to 33.
- Packs come from Modrinth to the player's own computer, checked by SHA-512. They are never in our package or on our server: most may not be passed on.
- The launcher gets them by itself (`LookStore`, about 2 MB): the ones offered on the versions that are here, 20 seconds after it opens and after a version arrived, without a
  word and never beside the download of a version. A click copies one into that version's `shaderpacks`, so it starts at once and works without internet. One the player
  deletes, there or in `data/looks`, stays away until its look is clicked. A newer file in the list replaces the older one. What is not there yet is downloaded with the click.
- Low, Medium and High are profiles of the packs. `ShaderFiles::setProfile` writes one into `<pack>.txt`, which Iris and OptiFine both read. The first click
  chooses one for this computer (`ShaderDesk::firstLevel`), after that only the player changes it. The look the page shows first, "Best here", is `ShaderDesk::best`:

| Computer | Best here | Complementary, BSL | MakeUp |
| --- | --- | --- | --- |
| Weak: less than 3 GB of graphics memory | MakeUp | Low | Low |
| Middle: less than 6 GB | Complementary | Low | High |
| Strong | Complementary | Medium, from 10 GB High | High |
| Mac, whose memory says little | Complementary | Low | Medium |
| Mac, 1.8.9 | MakeUp | Low | Low |

  On Windows a fast or large main screen lowers that, so that its rate holds, or 144 FPS on a faster one. What counts is the pixels a second (2560x1440 at 144 Hz: 531 million). By the time its chip takes for the slowest frames in a hundred, an RTX 4070 does about 600 million on High, 720 on Medium and
  1000 on Low with the heavy looks, and 720 on High with MakeUp; above 1000 MakeUp is "Best here". Only that card was measured. Others are reckoned from their memory: 0.35 of it below 6 GB, 0.55 below 10 GB, 1.5 from
  20 GB (`ShaderDesk::demand`). On Linux the screen is not asked. On a Mac the size of the world follows the screen's rate instead ([Metal](METAL.md#iris-on-pure-metal)).

- Below 50 FPS the page and one line in the chat offer something lighter: a lower step, then a lighter look, then Off. With less than 3 GB of graphics memory the
  page says "Too heavy here" for the heavy ones.

The pictures of the page show Minecraft, so they are not in the repository: `res/menu/shaders`, copied to `branding/shaders`, which the game gets as `-Datw.shaders`.
`<look>-<place>.jpg` (1920 x 1080; day, sunset, night, rain, water, cave, nether) and `<look>-card.jpg`, with `off` for Minecraft without shaders. One set serves all
versions; without them the pages show colors. `scripts/scenes/lookset.py SHOTS OUT` makes them from 4K shots of the [picture tools](../scripts/scenes/README.md).

## Which renderer

- 26.2 and later draw with OpenGL or Vulkan (`preferredGraphicsBackend`). The page offers "Use OpenGL" for the next start if looks were seen with OpenGL only, if one
  failed, or on an AMD card on Windows, where Iris itself recommends it.
- Iris for 26.2 ends the game while it starts with Vulkan. So while Iris is on, 26.2 starts with OpenGL and the page says so (`ShaderFiles::beforeStart`).
- Iris runs with Metal only on our own build of Pure Metal, on 26.4.1: [METAL.md](METAL.md#iris-on-pure-metal). `ShaderDesk::packsRun` asks for it, so looks seen with Metal are not offered without it.

## Below a pack

The packs stay as their makers give them out. What we change lies under them, on 26.4.1 with Iris so far.

**Where a frame goes**, Complementary Reimagined, Medium, 2560x1440, the chip's own times. On the M3 Pro each pass is then apart, which adds a little:

| | RTX 4070, Vulkan | M3 Pro, Metal |
| --- | --- | --- |
| Whole frame | 4.4 ms | 16.3 ms |
| Passes over the screen | 1.9 | 7.0 |
| Ground, players, water, sky | 1.6 | 6.1 |
| Shadows | 0.66 | 2.6 |

So on a Mac about four fifths grow with the number of pixels. There the world is drawn smaller when it has to be ([Metal](METAL.md#iris-on-pure-metal)). M3 Pro, average / 1% low, at 67 % the mean of two rounds:

| Complementary Reimagined | Full size | 67 % |
| --- | --- | --- |
| Low, 2560x1440 | 96 / 91 | 145 / 120 |
| Medium, 2560x1440 | 66 / 62 | 102 / 88 |
| Low, 3024x1842 | 71 / 65 | 110 / 93 |
| Medium, 3024x1842 | 50 / 43 | 79 / 70 |

At 67 % the picture was compared with full size by day, at night, over water and in the Nether: the same light and shapes, with the ripples on water a little stronger.

RTX 4070, Vulkan, 2560x1440, full size, High, with nothing else running:

| | Average / 1% low | Chip's time for a frame |
| --- | --- | --- |
| MakeUp | 230 / 193 | 4.4 ms |
| BSL | 227 / 145 | 4.4 ms |
| Complementary Reimagined | 203 / 175 | 4.9 ms |

So a screen with 144 Hz gets its frames there on High, and nothing has to be drawn smaller. On Medium: MakeUp 534 / 299, BSL 285 / 184, Reimagined 229 / 171. On
Low: BSL 353 / 120, Reimagined 302 / 187.

**Names, signs, floating words and outlines are drawn at the screen's own size**, after the pack has finished (`FullSize` in `modern/`, 26.4.1). So they stay sharp when the world is drawn smaller, and names are no longer
faint. Words take the depth of the pack's solid world and of the hand, so they stand behind walls, players and the hand, and can be read in water. Lunar puts its names into Minecraft's list itself, so they are caught at the
list. `-Datw.words.full=false` leaves words to the pack, and an error does too. Outlines get a target of the screen's size and are laid on after the world was scaled up; Lunar draws them against the world's depth, which is
brought to that size first.

The outline effect and the words' depth are worked out only in the part of the screen where outlined players and words are (`Spot`, `-Datw.spots=false` for the whole screen), with and without a pack. 1.21.11 has the names and signs (`FullWords`),
but no scaling, so outlines there are as always.

**The shadow map gets no sides of solid blocks that look away from the sun** (`SunSides`): behind them the map is dark already. Leaves and plants keep all sides. `-Datw.shadow.sides=false` sends them all.

Measure with `try_packs.py`: `cost` for every look and level with the chip's times, `scale` for sizes, `compare` for one switch, `words` for names, signs and outlines with films of small movements. On a Mac start with `-Dpuremetal.passTiming=true`.

## Known failures

- MakeUp has wrong colors on 1.16.5 and is white on 1.17.1.
- BSL works on 1.16.5 with NVIDIA, not with Mesa on Linux, where the page turns it off again.
- Mac: all three were seen on 26.4.1 (Metal and MoltenVK), 1.21.11 and 1.20.1 (Apple's OpenGL). On 1.16.5 none works ("Buffer blending is not supported on this platform"). The
  other versions were not looked at there, so they offer none.
- Mac, 26.3 and 26.4.1 with Apple's OpenGL: packs are drawn, but the game crashed in Apple's driver (`GLEngine`) as soon as another pack or level was chosen, on both. So no look is offered there.
- Mac, 1.8.9: Apple's OpenGL knows GLSL 1.20 only. Complementary (1.30) cannot work. BSL and MakeUp have single newer words, which `PackWords` in Render Boost
  changes on the way to the driver; without it players were black. `scripts/mac/shaders/apple_glsl.c` tells without a window whether a pack's finished shaders compile. On an M3 Pro
  in a window of 2400 x 1560: 175 FPS without, BSL 70 to 76 and MakeUp 67 on Low, 58 and 56 on High. Changing packs did not crash. In the Nether they were compiled, not looked at.
- Mesa refuses programs of BSL that name an extension in the middle of a shader. The launcher sets `allow_glsl_extension_directive_midshader=true`.
- 1.8.9: Fast Render, antialiasing and anisotropic filtering stop OptiFine's shaders, and its Render Quality above 1 draws the world at up to four times the pixels.
  They go off with a look and come back with Off.
- 1.8.9 on Windows and Linux, which Mesa draws: BSL's `gbuffers_basic` (lines, such as leads and the frame around a block) uses `flat`, a word that Mesa wants asked for. OptiFine said "Invalid program
  gbuffers_basic" in the chat and drew lines without the pack. `PackWords` asks for it.
- 1.8.9: OptiFine does not clear a pack's new pictures. MakeUp never clears the one with its brightness, and right after BSL the world was black for some seconds (Linux, every time). `FreshBuffers` clears each one once.
- 1.8.9: outlines, optimal zone and paths are drawn after the pack has finished its picture, against the pack's depth (`AfterShaders` in Overlay). Nothing of ours
  may touch the pack's framebuffers.

## When a pack takes the game down

A pack that only fails to load goes off again at once, with a sentence. For a crash there is the file `atw-shader-loading` in the version's game folder. The game
writes it when a pack new to it is about to be built. It removes it once the world was drawn with the pack for three seconds, when the pack turns out not to work,
and when the game is closed as usual.

**If the game has ended and the file is still there, the game died with that pack.** Its first line is the pack's file, its second a name to show. The next start
removes it, turns shaders off and says so on the page (`ShaderFiles::beforeStart`; the rules are in `shaderfiles.h`).

Tests: `shaders` in `scripts/tests/tests.cmake`, `ShaderLinkTest` in ATW Rebrand.
