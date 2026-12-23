# Plan: crash help, shaders, parts that switch themselves off, better tests

December 23, 2026. Plan only, nothing of it is built. The ideas come from reading Marrow (MIT); no code is taken from it.

## What the player gets

1. **Crash help.** The game stops, and a window says in plain words what happened, names the mod that probably did it and
   offers to start again without it.
2. **Shaders page.** A page of its own in the game: large pictures of a few looks, a full-screen preview in different places and
   weather, one click to try a look in the world that is open, Off always on top. In the launcher only a small list inside Packs.
   Works on 1.8.9 and all 31 newer versions, whatever draws the picture.
3. **Broken parts switch themselves off.** A failing minimap goes away with one message; the rest keeps running.
4. **Better tests for us.** Menu pictures are compared by a program, and speed is measured by firmer rules.

## Shaders: one page, two engines, and it adapts

We write no shader engine. Two good ones are in the client already; what is missing is one simple page on top that knows which
one is there, what draws the picture and what this computer can take.

### What runs where

| Version | Engine | What draws on Windows | What would draw on a Mac |
| --- | --- | --- | --- |
| 1.8.9 | OptiFine, inside Lunar | OpenGL, turned into Vulkan by Zink | Apple's OpenGL |
| 1.16.5 to 26.1.2 | Iris | OpenGL | Apple's OpenGL 4.1; packs that need more are not offered |
| 26.2, 26.3 | Iris | OpenGL by default, Vulkan by choice (shaders on Vulkan from Iris 1.12, so from 26.3) | the same, Vulkan becomes Metal |
| 26.4, 26.4.1 | Iris 1.12 | Vulkan by default, OpenGL if it cannot | Vulkan, which Minecraft turns into **Metal** with MoltenVK |

So Metal needs no engine of its own: Minecraft and Iris speak Vulkan there. Our newer versions are packaged for Windows only today,
so the Mac column is what the parts promise, not something we have seen. The page is built so that it needs no change for a Mac package.

Known, and from where:

- Iris 1.12.5 drew Complementary Unbound on Vulkan in 26.4.1 on this PC (NVIDIA) while the update pictures were taken.
- Iris itself recommends OpenGL for AMD cards on Windows, and calls Vulkan support experimental (December 10, 2026).
- Iris's classes for choosing a pack have the same methods in 1.16.5, 1.21.11 and 26.4.1; only the package name changed
  (`net.coderbot.iris`, later `net.irisshaders.iris`). One small adapter by reflection covers all of them.
- Iris is missing from our set on 1.21.3, 26.1.2 and 26.2, but exists for all three. It wants one exact Sodium, and
  `speedmods.py` takes the newest. Letting it take the Sodium that Iris names closes the gap: 31 of 31.
- On 1.8.9 OptiFine keeps its choice in `optionsshaders.txt`, and Render Boost already steps aside while shaders are on.
  **Not known:** whether OptiFine's shaders draw correctly through Zink. That is the first thing to try.

### How it adapts

`modern/.../link/Shaders` (Iris) and a counterpart in ATW Rebrand (OptiFine) answer the same questions: which engine, which
renderer, which graphics card, which pack is on, did it load. The page and the list of looks are shared (`SHARED` in
`modern/build.py`), as Packs and Skin are.

- **What is offered.** `res/shader-looks.json` lists the looks: name, one plain line, picture, Modrinth file by hash per version,
  which engines and renderers it was seen on, how heavy it is. A look that was not seen on this version and renderer is not offered.
- **What is recommended.** From the graphics card's memory and a short measurement after switching on: below a comfortable frame
  rate the page offers the lighter profile of the same pack (Low, Medium, High come from the packs) or Off. It asks; it does
  not switch by itself.
- **When it goes wrong.** Iris reports an error or draws nothing: back to Off with a sentence. On Vulkan it also offers "Use OpenGL for
  this version", which needs a restart; on AMD under Windows the page says so before the first pack. The game dies while a pack loads: a
  marker file is still there at the next start, shaders are off, and crash help says why.
- **Off is Off.** The same speed as before the first pack, measured. Shaders are never on by default.

### The page in the game

- **Overview.** Off, then the looks as large picture cards: name, one plain line, how heavy, what is on.
- **Full-screen preview.** One look fills the window. Day, sunset, night, rain, water, cave and Nether to switch between, always the same
  place for every look, and a line to drag across: without shaders on the left, with them on the right.
- **Try it here.** The look comes over the player's own world, our window goes and a slim bar stays: FPS now and before, Keep, Undo, next look.
- The preview pictures are taken in the game by us, stay out of the repository and come with the package (`branding/shaders`, up to 12 MB).
- The launcher has a switch inside Packs with a plain list: Off, the looks, own packs, open folder. Nothing more: people look at shaders
  where they see them.

### First looks

| Look | Weight | Listed on Modrinth for |
| --- | --- | --- |
| Complementary Reimagined: Minecraft, only prettier | medium | all 32 versions |
| Complementary Unbound: realistic light and water | heavy | all 32 versions |
| BSL: soft and warm | medium | all 32 versions |
| MakeUp Ultra Fast: for slower computers | light | 1.16.5 to 26.3 |

A light look for 1.8.9 and 26.4 is still to be found; until then the light profile of Complementary. Packs come from Modrinth to the player's
own PC when a look is picked (0.4 to 1.2 MB each), checked by hash, never from us: some may not be passed on. Packs the player adds stay
visible under "Your own", and "All settings" opens Iris's or OptiFine's own page.

### Fair play

Looks only. No option that lights up dark places, and no outlines of ours that a pack would show through walls more than today.

### Risks

- Our outlines, minimap and world marks have to be right with a pack on: Iris moves drawing around. Tested per engine and renderer, and a
  part that cannot be right goes off with a word.
- Iris's Vulkan part is three weeks old. OpenGL stays as the way out until Mojang removes it.
- Players will compare FPS. The page says before the click what a look costs.

### If a real pack is too heavy or not possible

Minecraft has carried a small effect system of its own since 1.8 and draws it with whatever renderer it uses. "Light looks" on it
(warmer colors, a soft glow, a vignette, no shadows) would work even where Iris cannot, but its file format changed
several times between 1.8.9 and 26.4. Decide after step 6, with numbers from slow computers; not part of the first version.

## Crash help

`src/launch/crashreport.*` finds out what happened, a dialog in `src/gui/widgets` on the base of `SetupDialog` shows it.

- **When.** The game ended without `quit` (Quit, Alt+F4, X), with an error code or a fresh crash file, and the automatic second tries
  (Weave's startup, the class cache) are used up. Ending it in Task Manager stays silent where that can be told apart.
- **Where it looks,** in this order: Fabric's own message about a missing or conflicting mod, `crash-reports/`, `hs_err_pid*.log`, a shader
  marker, the end of the log. Class names and mixin names lead to the jar in the version's mods folder.
- **What it says.** One sentence, always with "probably": "Minecraft stopped. It was probably *Some Mod*." Known causes get their own
  sentence: out of memory, graphics driver, shader pack, a mod for another version, a capture program. Otherwise "We don't know why".
- **Buttons.** *Start without it* (keeps that mod off; the Mods page turns it on again), *Try again*, *Copy report*. If nothing is known:
  *Start with ATW's mods only*, for this one start. A mod of ours or a library is never offered for switching off alone.
- **1.8.9** gets the window, the sentence and the report; its mods are ours.
- **The report** stays on the PC until it is copied. Before that tokens, user names, folders with the user name, e-mail addresses, server
  addresses and the JVM's command line are removed. `redactSessionTokens` covers one line only, so this cleaner is new and has its own tests.

## Broken parts switch themselves off

`Atw.guard` already catches errors of each part, but tries again every frame. It gets a counter: after 5 errors within 10 seconds the part is
off until the next start, one message in the game says so ("The minimap stopped working and is off for now"), and the Mods page shows it with a
button to try again. "World marks" is split into paths, aim zone and stats, so that one does not take the others along. Menus, the link
to Lunar and leaving are never switched off. A part that fails in three starts in a row stays off until the player turns it on.
1.8.9's Weave mods get the same counter where they already catch their errors; Render Boost already falls back by itself.

## Better tests

- **Pictures.** `scripts/tests/menu_pictures.py` takes the pages of each version with the test driver, cuts moving parts out and compares with
  the last approved pictures, which stay outside the repository. It prints a sheet of what changed. The launcher gets the same with an
  offscreen program and a made-up version store, as used for the version panel.
- **Speed.** Three runs per setup in turns (A B, A B, A B), start only when all chunks are built, stop when another program uses the processor
  or a second game runs, and report the spread. A difference smaller than the same setup against itself counts as none.
- **Crashes on purpose.** Small test mods that throw at start, miss a library, throw every tick or stop Java hard. Crash help has to name them.

## Order of work

Each step works and can be tried without the next.

| Step | What | Needs first | Size |
| --- | --- | --- | --- |
| 0 | Merge fast starts, version downloads and the update pictures | the running threads | |
| 1 | Try OptiFine's shaders on 1.8.9 through Zink, and Iris on OpenGL and Vulkan with our outlines on 1.16.5, 1.21.11, 26.3, 26.4.1. Iris on the three missing versions | 0 | small |
| 2 | Parts switch themselves off | 0 | small |
| 3 | Speed rules and crash test mods | 0 | small |
| 4 | Crash help: finding the cause, the cleaner, the window, start without the mod | 0, 3 | medium |
| 5 | Shaders page: looks, download, Off, own packs, errors, marker | 1, 4 | large |
| 6 | Shaders page: weight, profiles, recommendation, OpenGL switch, our own pictures of each look | 3, 5 | medium |
| 7 | Picture tests for menus and launcher | 5, so that the new page is in them | medium |

If step 1 shows that shaders on 1.8.9 fail through Zink, 1.8.9 gets a switch that starts it with the graphics driver's own OpenGL while a
look is on. Zink stays the default without shaders.

## How we know it is done

- Every look in the list was seen in a world on every version and renderer it is offered for, with outlines, minimap, menus and a second look
  after a restart. Pictures of all of them in one sheet.
- FPS before, with each look and after Off, by the new rules, on 1.8.9, 1.16.5, 1.21.11 and 26.4.1.
- All crash test mods are named rightly, a normal quit stays silent 20 times out of 20, and a report with planted tokens, names and
  folders comes out clean.
- A test part that fails every tick: one message, the part off, everything else running.
- AMD, Intel and Macs cannot be tested on this PC. They need a friend, and the page treats them as "not seen yet" until then.
