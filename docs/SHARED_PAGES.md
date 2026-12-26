# Mods, Packs, Shaders and Skin

Four pages the launcher and the game both have, and what a mod's words are. The look of the launcher is in [UI_DESIGN.md](UI_DESIGN.md), that of the menus in the game in
[GAME_MENUS.md](GAME_MENUS.md).

## One engine for each

| | Engine | The launcher | The game |
| --- | --- | --- | --- |
| Mods | the words in `res/mod-texts.json`, the search ([below](#searching)) | `modspage`, `src/gui/mods`; words by `src/core/mods/modtexts` | `ModsPage`, `ModSections`, `ModCard`, `ModSide`; words by `ModAbout` |
| Packs | `src/core/packs` (`PackBook` has the rows and every word in them) | `packspage`, `packlist` | `PackLink` runs `atw-launch --packs` (`packservice.h` has the messages), `PacksPage` and `PackSide` draw |
| Shaders | `src/core/shaders` (`ShaderDesk` has the rows and every word in them) | `packspage`, `packlist` | `ShaderLink` runs `atw-launch --shaders` (`shaderservice.h`), `ShadersPage` draws, `GameShaders` loads |
| Skin | `com.atw.rebrand.look` in ATW Rebrand | `LookClient` runs `LookService` in the package's Java; `skinpage`, `playerview`, `looktiles` draw | `LookPage` draws |

- Change what a page knows, says or does in the engine, and how it looks in both drawing parts.
- Until an engine has answered, the page shows the [shapes](MOTION.md#while-something-loads) of what is coming, in both programs.
- An engine runs only while its page is in use. The game's ends about 20 seconds after the page was last drawn.
- While the game runs, packs and shaders can be changed only there. `config/skins/changed` tells the other program about a new skin or cape.
- The switches of mods differ on purpose: the launcher's decides whether a mod loads, the game's turns it on and off.

## Mods

**In the launcher** the tab is one list for the chosen version. A dot marks the mods no other client has. What the game needs, or only gets faster by, is behind one line "Performance", closed
until somebody opens it; it stays as it was left (`showSpeedMods`). "Add" is for 1.8.9 and takes Weave mods and Java agents. The ATW mods 1.8.9 needs say "Always on". A jar that is off is missing in the game's list too, so Level Head's
switch writes its own `atw-levelhead.json`, and Safe Walk, which starts off each time, says "Set in the game". In newer versions one jar has all
of ours, so they say "Set in the game". Which Weave mods can be switched: `src/core/mods/weavemods.cpp`.

**In the game** the page is one list in parts: HUD, Combat, Players, World, Performance, and Yours for Fabric mods the player added (not on 1.8.9). The bar marks the part at the top while
the page scrolls, and a click on a name goes there. All and Enabled choose which mods are listed; a search is one list with the best first. `res/mod-tabs.json` says where each of Lunar's mods is. One that is in no part, or in two, fails
`ModSectionsTest`.

A click opens the mod: `ModSide`, as wide as a card, has the picture and the words, the rest the settings. While the pointer is on a setting, that side explains the setting, if it has words.

Only mods that do something in the chosen version are listed. What the game does itself by now, such as raw input, is no card.

### What a mod does

Words and icons are built into three things: the launcher (`res.qrc`), `atw-rebrand` for 1.8.9 and `ATW-look.jar` for the newer versions (`modern/build.py`). After a change build all three.

`res/mod-texts.json` has the words, by id: ours (`atw`), Java agents (`agents`), the Fabric mods we ship (`fabric`) and Lunar's (`lunar`).

| Key | |
| --- | --- |
| `name`, `line` | The card. The line has no full stop and as few words as it needs, about 25 letters; the whole text is on the mod's page |
| `short` | A shorter name for the card, where the whole one has no room beside the switch |
| `group` | `atw`, `extra` (gives the player something to see or use) or `speed` (behind "Performance") |
| `tab` | The part of the game's page, for mods that are not Lunar's |
| `icon` | Another icon than the one named after the id |
| `only` | `1.8.9` or `newer`, for one of our mods that is not in the other |
| `see`, `keys`, `cost`, `not` | The few sentences below the picture: what it does, keys and commands, FPS, a note |
| `pictures` | A word from a setting's name and the picture for it, such as `"big map": "overlay-big"`. `""` is the mod's own; without it, the file named like the mod |
| `options` | What a setting does, by its name, for settings that have no words of their own |
| `1.8.9`, `newer` | What differs there. `more` is added to `see`, the others replace |

- Say what the player gets, in one or two sentences, and only what the code does. Leave out what is obvious ("it does not click for you"). Explain words a beginner does not know.
- A note is for what matters before switching it on: servers that forbid it, what it needs, where it works.
- FPS only with a measurement that is in `docs/`.
- A mod without words of ours shows the description from its own file, or Lunar's.
- A new mod also needs an icon named after its id: draw it in `scripts/generate_mod_icons.py`, whose output is `res/mod-icons`, and list the file in `res.qrc`.
- Pictures are 512 x 288 JPEG files of about 15 KB from the game's own screenshots, in `res/menu/mods` (not in Git) and `branding/mods` in the package. A mod without one shows its icon.
- `ModAboutTest` and `test_version_package.py` check that every shipped mod has words, group and icon, that each line fits its row and the words their place.

How a mod of ours hands over its settings: [MODULE_SETTINGS.md](../weave-mods/MODULE_SETTINGS.md).

## Searching

One search serves the Settings and Mods pages of both games, the settings of a mod, the launcher's Mods tab and the packs. `Search` in `weave-mods/atw-rebrand` is the game's, `src/core/search` the launcher's:
**change both**. They have to give the same answers to `scripts/tests/search/questions.json`.

`res/search-words.json` has the other words a thing is known by, such as "chams" for Player Outlines:

| Part | |
| --- | --- |
| `mods` | By the id in `mod-texts.json` |
| `settings` | By id: Minecraft's key (`options.fov`), `mod/setting` (`zoom/smoothZoom`), the setting alone for every mod that has it (`fireHeight`), or `sound_changer/*` for all of a mod |
| `terms` | By what is in a name or an id, in the singular: `background` serves every "Background color" |

- Write what players type: old names, names in other clients, everyday words, short forms. Two to six for each, English, small letters. Nothing that promises what the thing does not do.
- Order: the name begins with it, the name has it, another word, a term, the description, for a mod one of its settings. Headings and what is below a setting move along with it (`Search.sorted`).
- Every typed word has to fit. Spaces, signs, capitals and accents do not count. Only when nothing fits, one slip is forgiven in words of five letters or more, and never in a word the file knows:
  "chams" must not find "chats".
- The word that was meant stands quietly behind the name: `Columns.also` in a row, `ModCard.also` on a card, there in place of the line where the name leaves no room.
- **The Settings search finds mods too** (`FoundMods`), below the settings: first the mods, then single settings inside them, with the mod's name in the row. A click opens the page on the Mods tab. A setting
  whose name more than three mods have, such as "Scale", is left out, and one is only found by its name or its own words. The settings of all mods are read during the first search, a few a frame.
- `python scripts/tests/test_search_words.py` fails for a mod or setting without words and for words of nothing. `scripts/tests/search/settings.txt` lists the settings. After a new Lunar, Sodium or
  Minecraft let a test game write them (newer: driver steps `rows ask` until nothing is to come, then `list FILE`; 1.8.9: `RowTour.list` with the window open) and give the files to that test with `--read`.

## Packs

The list has every resource pack in the known launcher folders and Downloads, on the Mac without Downloads ([why](MAC_BUILD.md#what-macos-asks-about)). "Add" opens the system's file window and puts what
is chosen into the game's folder and in use; the launcher's list also takes packs that are dropped on it. In the game the service starts `atw-launch --choose-packs` for that window. Used packs are hard-linked into the package, else copied. In the game the chosen pack is always
shown on the left (`PackSide`), at first the top one in use. The launcher has only the list, on purpose: Alex wants the preview in the game alone. Formats and how versions differ: [PACKS.md](PACKS.md).

An empty launcher list says `No packs. Add or drop a pack.`. A search with no results says `No matching packs.`. A rejected file keeps the reason in the status strip while Add and drop stay available.

- The first look through the folders shows the packs together, in their order, once it is done, or after three seconds each as it is found (`PackBook::kTogetherMs`).
- **`PackKind` finds what a pack is for from its files, never from its name**: how much of Minecraft's textures it replaces, and what it adds for special cases (cit, ctm and sky of OptiFine and
  MCPatcher, conditions such as `nbt.ExtraAttributes.id`, folders of other mods). That gives its words ("Blocks and items", "Skyblock items", "Sky"), whether it is an overlay, and its best pictures.
- An overlay goes on top when it is used and stays there. "Works on top of another pack" stands in its row only where it is alone or below one.
- All of it is found while the pack is scanned, with one walk through its files and at most 40 of its rules, and kept in `data/cache/packs.bin`. **After a change to `packkind.cpp`, count
  `kCacheVersion` in `packscanner.cpp` up**, or old answers stay.
- Opening a pack reads only the chosen pictures (`PackReader::look`): items above blocks, up to 18 items of an overlay, a sky, or a page of the interface. `PackLooks` puts them
  together off the drawing thread, in the size they have on the screen.
- `packs_test --kinds GAME OUT` writes what every pack of this computer is taken for, with times and pictures.
- In the game the page takes the place of Minecraft's own, also when it is opened from elsewhere, and loads packs with the calls that screen makes. New choices load with Apply or on leaving the
  page, because loading stops the game for a moment. Without the engine a button opens Minecraft's screen. `-Datw.launcher=PATH` names another launcher for tests.

## Shaders

In the launcher a `SegmentSwitch` in Packs shows them in the same list: Off, our looks, the player's own packs, use or not. That is all the launcher does with them on purpose. Looking, trying and
their settings belong to the game: large cards with Off first (`ShadersPage`), a look over the whole window with a switch between places and a line to drag, without shaders on its left
(`ShaderPreview`), and "Try" over the open world with only a slim bar (`ShaderTry`): FPS now and before, Keep, Undo. Left and right change the place, up and down the look, Escape goes one step back.

In what a player reads they are "shaders", never "looks". Engines, which look is offered where, and what they cost: [SHADERS.md](SHADERS.md).

## Skin

Both pages show, try on and wear skins and capes. A click only previews; the one button at the top wears what is being tried on. The worn tile has an accent outline and a check, the one being looked at
a thin gray outline. An X on a tile, or Delete, takes a skin out of the list at once.

The engine, its rules for Minecraft's servers and a stand-in for them: [ATW Rebrand](../weave-mods/atw-rebrand/README.md#skin-engine).
