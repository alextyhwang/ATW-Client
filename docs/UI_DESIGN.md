# Launcher and config UI design

Application icons and in-game identity follow [BRANDING.md](BRANDING.md).

The Qt window shared by `atw-config` (and the legacy `atw-client`) and the
sign-in dialog that `atw-launch` also shows follow the Figma reference
**Frame 21, node 2427:642** (Game tab; Frame 23, node 2427:888, is a variant).
The Figma file belongs to the maintainer's account; ask for access rather than
re-deriving values. Its raw exports remain in `res/launchbutton/*.svg`,
`res/tabs/*.svg`, `res/toggle/*.svg`, `res/slider/*.svg` and `res/icon.svg` as
references; they are not compiled into the binaries.

## Frame geometry (572 x 749, radius 10)

| Element | Figma position | Code |
| --- | --- | --- |
| Header / body split | y 160 (`#252526` / `#343435`); the version's picture lies over both down to y 215 | `WindowFrame` |
| ATW tile and name, close tile | 34 px tiles at y 24, 22 px side margins; logs and close are raised like the account button (`plainSurface`), with signs on one 5 x 5 grid | `CustomTitleBar` |
| LAUNCH | 322 x 81 face at y 107, 6 px edge; ours starts at y 78 and is 28 px taller for the version strip | `LaunchButton` |
| Tab tray | 528 x 66 at y 210, 9 px padding/gaps | `CustomTabBar` in `QFrame#tray` |
| Content card | 528 x 434 at y 288, 18 px padding | `QFrame#card` + page stack |
| Card rows | 24 px label blocks, 21 px fields, 126 px JVM box, 14 px gaps | `GamePage`, `WidgetUtils` |

`AtwTheme::Metrics` holds these numbers and `AtwTheme::Color` the tokens:
`#252526` frame/cards, `#343435` body/inputs, `#2C2C2C` 3D edges, `#929292`
labels, `#BFBFBF` values, `#6C6C6C` input text, `#5C5C60` inactive tabs,
`#E7EDF9` active text, `#4779D8` accent.

## Accent color

Painters call `AtwTheme::tint()` (`src/gui/style/accent.*`) on the Figma blues, and
`tintStyleSheet()` does the same for stylesheets, so blue stays the reference and
the other seven presets derive from it. The choice is saved in `config/theme.json`
by `src/config/accentsetting.*` and shared with the game, so either side can
change it while the other is open. The Game tab has the picker. A package without
a saved accent opens the first start (`SetupView`, [ONBOARDING.md](ONBOARDING.md)).

## Rendering

- Raised surfaces (LAUNCH, tabs) are painted, not bitmaps: vertical gradient,
  Figma inner glow (`inset 0 0 7px 4px`, rendered as Gaussian rings) and a hard
  edge below the face. They stay sharp at any size and display scale.
- The slider thumb and toggle are drawn from the Figma pixel rectangles.
- UI text uses the bundled `res/fonts/Minecraft.ttf` (family "Minecraft",
  Medium/500). The stylesheet pins `font-weight: 500`: Figma's LAUNCH/ATW face,
  Minecraft Ten, registers as typographic family "Minecraft" at weight 400 on
  machines that have it installed. It is not bundled; LAUNCH, CLOSE and ATW
  use the outlined Figma paths in `res/ui/launch-button` and `res/ui/window`.
- Text uses grayscale antialiasing to match the Figma render.
- The loading screen has the main menu's letters: in the launcher (`LaunchShow::words`), in the game (`Loading.java`) and then in the menu
  (`Type.java`) the same sizes, each a multiple of 8 real pixels with every corner on a whole one. In between, strokes get uneven and it looks like
  another font. Text in a new scene takes these too, or 16 and 24 in the launcher's own windows.
- Windows paints a soft shadow in an 18 px transparent margin; macOS uses its
  native shadow, which follows the rounded alpha mask.

## Behaviour beyond the frame

These parts have no Figma frame and reuse the same components and tokens:

- Hover, pressed, keyboard-focus, disabled and busy states.
- Under the pointer our own buttons grow by up to 3.5 percent in 0.12 seconds, nothing else (`src/gui/widgets/hover.*`). The
  widget keeps a few pixels around the button free for that. Close also turns red.
- The account button in place of the ATW tile and name, and its list
  (`accountplate.*`), after the ones in the game. While the game runs, accounts are switched there.
- Mods, Packs and Skin tabs, list empty states, the status toast in the bottom
  margin and the sign-in dialog.
- The strip along the bottom of LAUNCH names the Minecraft version ([VERSIONS.md](VERSIONS.md)) and shows its download.
  It is a button of its own: it opens `VersionPanel` in place of the tabs and their card, so LAUNCH stays in reach. One
  tile for each big version, its smaller ones as chips below. A tile shows the picture of its version; while that is being
  downloaded the picture fills the tile from left to right. Tiles and chips are in the order the versions came
  out, oldest first. Versions that are not on this computer are gray with an arrow; LAUNCH downloads them and then starts the game by itself. A tile picks a version that is here before one that
  is not. The version decides what the Mods and Packs tabs show. Minecraft Path and JRE Path belong to 1.8.9 and are
  disabled for others.
- `res/version-icons` holds one 24 px picture for each big version, drawn by `scripts/generate_version_icons.py`. A new big
  version needs one, a line in `res.qrc` and its name in `src/core/versions/versiongroups.cpp`.
- LAUNCH in `atw-config` saves settings and starts the package's `atw-launch`
  (sign-in and launch stay there). While it runs, the button shows a busy state
  and the logs follow it. They open from the title bar, in place of LAUNCH and the tabs. "Hide Launcher While Playing" is on by
  default: the window hides once the game's menu is on the screen, and is back for the game's last picture, for the question after a
  crash, and in any case when `atw-launch` ends (`MainWindow::hideForGame`, `comeBack`). Starting the launcher again while it is hidden
  brings it back, and then it stays for that game. Until settings version 2 the launcher wrote the old default down without being
  asked, so a `false` from before counts as no choice (`readCloseOnLaunch`).
- Inputs stretch to the card's content width (Figma fixes them at 488 px, 4 px
  short of the toggle and value column).

## Mods, Packs and Skin

- Mods is one list for the chosen version (`src/gui/mods/modlist.*`), with rows of 38: ATW's own mods, Extra (others that give the player
  something to see or use), Added by you, and a line "Performance" with the number of mods that only make the game faster or that other mods
  need. That one is closed until somebody opens it, and stays as it was left (`showSpeedMods`). `group` in `res/mod-texts.json` puts a mod
  in its place; a shipped mod without one fails `test_version_package.py`.
- A switch is there where the launcher can switch: optional ATW mods of 1.8.9 (`src/core/mods/weavemods.cpp`), and every Fabric mod. The ATW
  mods the game needs say "Always on". In newer versions one jar has all of ours, so their switches are in the game.
- Manage, for 1.8.9, adds and removes Weave mods and has the Java agents.
- Packs lists every resource pack in the known launcher folders and Downloads.
  `src/core/packs` finds, reads and selects them; `packlist.*` paints the rows. Pack
  formats are named in `packversion.cpp`. Used packs are hard-linked into the package, else copied.
- A `SegmentSwitch` in Packs shows the shaders in the same list: Off, our looks, the player's own packs, use or not. That is all the
  launcher does with them on purpose. Looking at them, trying them out and their settings belong to the game's Shaders page:
  large cards with Off first (`ShadersPage`), a click opens a look over the whole window (`ShaderPreview`) with a switch between places
  and a line to drag, Minecraft without shaders on its left. "Try" loads it over the open world and leaves only
  a slim bar (`ShaderTry`): frames per second now and before, Keep, Undo, previous and next. Left and right change the place, up and
  down the look, Escape goes one step back.
- Skin shows, tries on and wears skins and capes. A `SegmentSwitch` picks Skins or Capes, one
  under the player picks the arms, and the single button at the top wears what is being tried
  on, first in the open list, then in the other. The worn tile has an accent outline and a
  check; the one being looked at has a lighter card and a thin gray outline. The included skins have their names, which get smaller before they are cut.
  A skin under the pointer has a small X that takes it out of the list at once, in place of the check; so does Delete. The player turns by dragging. Tiles fill the
  height in whole rows, and a notch of the wheel goes to the next row. Messages lie over the end of the list and
  show only while there is something to say.

### Scrolling and typing

- Fingers on a trackpad move a list exactly as far as the system says, at once, with the system's own momentum and nothing of ours on top. A notch of a
  wheel eases for a moment. `Wheel` tells the two apart, `Scroll` moves, and lists stand on whole real pixels, or their text shimmers. While a list moves, a menu
  without a world gets the screen's frame rate instead of the game's 30 or 60 (`Wheel.frames`).
- Where a turn comes from: `Turns` in both games. 1.8.9 hands the wheel out twenty times a second, so `Turns` reads it once a frame. On the Mac the system itself is asked:
  `MacEvent` through LWJGL 3, `MacScroll` through `src/mac/scroll.mm` for 1.8.9, because LWJGL 2 does not pass the kind on. In the launcher `SmoothScroll` does
  all of it for every scroll area.
- Every field in the game is a `TextBox`: `TextLine` edits, `TextKeys` knows the keys of each game and system. Lunar's own search fields on 1.8.9 only keep the text for
  their page; the typing happens in ours. Tests: `TextLineTest`, `ScrollTest`, `scripts/tests/scroll_test.cpp`.

### What a mod does

`res/mod-texts.json` has the words for every mod: ours (`atw`), the Fabric mods we ship (`fabric`) and Lunar's (`lunar`), by id. The launcher reads it
with `src/core/mods/modtexts`, both games with `ModAbout`; the headings and their order are written in those two places.

| Key | |
| --- | --- |
| `name`, `line` | The card. The line has no full stop and has to fit one row, which is about 32 letters |
| `group` | Where the launcher's Mods tab lists it: `atw`, `extra` or `speed` |
| `only` | `1.8.9` or `newer`, for one of our mods that is not in the other |
| `see`, `keys`, `cost`, `not` | The few sentences under the picture: what it does, keys and commands, FPS, a note |
| `pictures` | A word from a setting's name and the picture for it, such as `"big map": "overlay-big"`. `""` is the mod's own; without it, the file named like the mod |
| `options` | What a setting does, by its name, for settings that have no words of their own |
| `1.8.9`, `newer` | What differs there. `more` is added to `see`, the others replace |

- Write only what the code does. FPS only with a measurement that is in `docs/`. Explain words a beginner does not know.
- A mod without words of ours shows the description from its own file, or Lunar's.
- `ModAboutTest` and `test_version_package.py` check that every shipped mod has both, that each line fits one row, and that the words have room under the picture.
- The game's Mods page is one list in the parts its bar names: ATW, Yours (Fabric mods), HUD, Combat, Players, World. The bar marks the part at the top while
  the page scrolls, and a click on a name goes there. `res/mod-tabs.json` says where each of Lunar's mods is; one that is in no part, or in two, fails
  `ModSectionsTest`. All and Enabled choose which mods are listed; a search is one list with the best first. `ModSections` does this for both games.
- Every card is the same: icon, name and switch in one row, the line below them, 16 to each edge.
- A click opens the mod: a third of the page (`ModSide`, as wide as a card) has the picture and the words, the rest the settings. While the mouse is on a
  setting, that side tells what the setting does and shows its picture; a setting without words leaves the mod's own there.
- Keep the words short. The pictures are 512 x 288 JPEG files of about 15 KB from the game's own screenshots, in `res/menu/mods` (not in Git) and
  `branding/mods` in the package. A mod without one shows its icon.

**One line per row.** Text, icons, switches and button labels in a row have their middle on the same line: `ModsWindow.MIDDLE` in the bar, `y + ROW / 2` in a
setting. Place text there with `Page.line`, or with `Page.top` where a y is asked for; both take the middle of the capitals, which are three quarters of the size
tall. Never type a y for text in a row by hand. `Page.mark` draws the caret and the highlight from the same letters. Everything begins 20 (`ModsWindow.INSET`)
from the edge of its box, and the switches end 20 from the other edge.

The bar of a mod has the columns of the page below: back, icon and name above `ModSide`, and from `ModAbout.SEARCH` on the search field and the controls above
the settings. The short line of the card is not repeated there.

Only mods that do something in the chosen version are listed, in the game and in the launcher. What the game does itself by now, such as raw input, is no card.

Since 26.3 Minecraft counts the mouse buttons 1 left, 2 middle, 3 right. `Keys.mouseFromGame` turns that into ours (0 left, 1 right) where clicks arrive;
test with `mouse X Y down` in the test driver, which takes the game's own way, not with `tap` alone. Letters also arrive only after a field asks for them
(`Mc.typing`), as `TextBox` and `ModsWindow` do; the driver's `type` step reports an error when that is missing.

**ATW Options, the same in every version** (Alex, 2026-12-23). Esc and Right Shift in a world open one screen: the title, Back to Game on
top, then Mods and Settings, icons for Advancements, Statistics and Host World, and Save and Quit to Title at the bottom, the order hands know from Minecraft (`HudMenu`), and around it the HUD to drag. There is no game menu of its own. Mods and Settings open the window with
the tabs; closing it goes back one step. In 1.8.9 the screen is `HudEditor`. In the newer versions it is Lunar's HUD editor, whose own middle
`com.atw.start.Patch` takes out; `PauseMenu.drawInEditor` draws ours there, and `PauseMenu` alone has the same look when Lunar is not ready. The Settings tab has every setting
of Minecraft, Lunar and the speed mods in our rows, sorted by subject in `SettingsSide`, with one search over all of them. What cannot be a row is a row with a button to
Minecraft's own page.

**A text may exist only when the player would otherwise do the wrong thing or see an empty page**: an error and what to do, a warning before something is lost, a
choice whose effect its name does not tell, the status of something that takes time, two or three words for an empty list. No intro lines, no hints that repeat a
name, nothing that sells or reassures. When a line goes, its space goes too. Shader presets are "shaders", never "looks".

**The main menu** has Multiplayer, Singleplayer and one Settings button, which opens the Settings tab. Mods is the tab beside it, and the key in the corner goes there
directly.

**GUI scale**: our pages keep the design's size, so nothing on them moves when it changes. For two and a half seconds the game behind the window is clear, and
its hotbar shows the new size; on the main menu an empty hotbar is drawn (`GuiScale`). The row offers Auto and the sizes this window has room for. From 26.3 on Minecraft has a second
option with the same name, for the F3 screen: `GameOptions.all` keeps them apart. An option that is missing or does something else is often such a double.

**A slider or choice says what its value means**: a percentage, a resolution, seconds. Never Minecraft's place in a list, and no jokes ("*yawn*"). `GameOptions` of each game has
the exceptions. Screen resolutions count in fullscreen only, and a Mac does not get them. In 1.8.9 the system is asked
first (`WindowMode.resolution`): LWJGL throws the window away before it tries, and a refusal ended the game.

**Words of a mod**: say what the player gets, in one or two sentences. Leave out what is obvious ("it does not click for you"). A note is only for what matters
before switching it on: servers that forbid it, what it needs, where it works.

The window is short of height, so a page has one bar of 48 (`ModsWindow.BAR`) and its list goes down to the end of the window; there is no line below it.
Setting rows are 57 high.

**Letters have few sizes** (`Type`): `NOTE` 17 for descriptions, hints and small buttons, `ROW` 20 for rows and their values, `BAR` 21 for the search, the words
beside it and the tabs (as large as a row, or a step smaller where they would crowd each other), `TITLE` 24, `HEAD` 28.
Whatever size a page asks for goes to the nearest of them. On the screen they grow by 8 real pixels at a time, because the face has eight steps, and are never
smaller than 16. 1.8.9 on a Mac draws one pixel for each point, and its window is the screen less 80 points, such as 1200 x 675: that is the size to test, not only the
large picture of the newer versions (two pixels for a point). Below 1440 x 810 the window with the tabs also takes the margin around it (`Paint.scale`),
since the letters do not get smaller with it.

**A row of settings is laid out by `Columns`**, in both games: name 20 from the left, control up to 1227, and the sign for resetting, a note or a value between them.
A slider gets shorter for a long name, then the name is cut and told in full beside the pointer. Never type an x for a part of a row by hand. Headings begin
where the names do; above cards they begin at the card's edge. `RowsTest` draws rows of every kind in 18 windows and measures that nothing touches.
`RowTour` does the same with every real setting of a running game: driver step `rows ask`, later `rows`; in 1.8.9 put the test classes `RowTour` and `RowCheck` into the
mod of a test package and call `RowTour.all`.

**There is one ATW CLIENT** (`Wordmark`): 4/3 of a letter square between letters and 14/3 between words, at every size and place. It is scaled as a whole, by whole pixels
for a square, and never pulled apart to fill a width. `launchshow.cpp`, `generate_branding.py` and `build_kit.py` have the same numbers, and `MenuSkinTest` compares them.

Packs, Shaders and Skin are also pages in the game, and each has one engine that both programs use:

| | Engine | The launcher | The game |
|---|---|---|---|
| Packs | `src/core/packs` (`PackBook` has the rows and every word in them) | `packspage`, `packlist` | `PackLink` runs `atw-launch --packs` (`packservice.h`), `PacksPage` draws |
| Shaders | `src/core/shaders` (`ShaderDesk` has the rows and every word in them) | `packspage`, `packlist` | `ShaderLink` runs `atw-launch --shaders` (`shaderservice.h`), `ShadersPage` draws, `GameShaders` loads |
| Skin | `com.atw.rebrand.look` in ATW Rebrand | `LookClient` runs `LookService` in the package's Java, `skinpage`, `playerview`, `looktiles` draw | `LookPage` draws |

A pack is always shown next to the list: on the left in the game (`PackSide`, in the columns of a mod's page), above the list in the launcher
(`PackPreview`). Without a choice it is the top one in use. `PackKind` finds what a pack is for from its files, never from its name: how much of
Minecraft's textures it replaces, and what it adds for special cases (cit, ctm and sky of OptiFine and MCPatcher, conditions such as
`nbt.ExtraAttributes.id`, folders of other mods). That gives its words ("Blocks and items", "Skyblock items", "Sky"), whether it is an overlay,
and the pictures that show it best. An overlay goes on top when it is used and stays there; "Works on top of another pack" stands in its
row only where it is alone or below one. All of it is found while the pack is scanned, from one walk through its files and at most 40 of its
rules, and is kept in `data/cache/packs.bin`; count `kCacheVersion` up after a change to `packkind.cpp`. Opening a pack reads only the chosen
pictures (`PackReader::look`): items above blocks, up to 18 items of an overlay, a sky, or a page of the interface. `PackLooks` and
`PackPreview` put them together off the drawing thread in the size they have on the screen. A pack without any of these shows its icon there.
`packs_test --kinds GAME OUT` prints what every pack of this computer is taken for, with times and pictures.
Change what a page knows, says or does in the engine, and how it looks in both drawing parts.
Each engine runs only while its page is in use, and packs can be changed only in the game
while the game runs. `config/skins/changed` tells the other program about a new skin or cape.
Set `ATW_LOOK_TEST=http://127.0.0.1:PORT` to try the Skin tab against `FakeMinecraft`
([ATW Rebrand](../weave-mods/atw-rebrand/README.md#skin-page)).

## Dialogs

Master password, Microsoft sign-in and first-run setup share one look:
`src/gui/widgets/setupdialog.*` (frame, header, card, footer buttons). The header with the ATW tile, a heading and up to two
lines (`setupheader.*`) is the only place with a logo, at the same place and size on every setup page and dialog.
Build new launcher dialogs on it rather than on a plain `QDialog`.

The master password is one panel (`PasswordPanel` in `src/auth/passworddialog.*`), in the dialog and on the setup's sign-in page: head and name, one field with
Show, one line below it for a wrong password, Caps Lock or a hint, then "Remember on this PC". The line always has its room, so nothing moves. A new password is
typed once and shows as letters.

`crashdialog.*` ("Minecraft stopped") is one of them: one sentence, the mod with its 48 px picture, name and file, one line
of what to do. The way on is the blue button at the right; Copy report is quiet at the left. "Start with ATW's mods only" is too long for
the footer and has a row of its own below the line that recommends it. Words and causes: [CRASH_HELP.md](CRASH_HELP.md).

## Motion

Everything that moves in the setup and in the shared widgets moves with `Motion` (`src/gui/style/motion.*`): one number on its way to another, on
one clock that runs only while something moves. Rules:

- `kQuick` 120 ms for an answer to the hand, `kShort` 180 for a change of state, `kPage` 240 for another page, and never more than
  `kLong` 280. Eased, no bouncing.
- `to()` starts from where the number is now, so a second click turns a movement around. Nothing waits for a movement, and no click is lost to one.
- With the system's switch for less motion everything is there at once.
- A frame that comes late makes a movement later and takes nothing out of it, because downloads keep the processor busy.
- Only pictures move. `Passage` takes one of how an area was and one of how it is and lays them over the real thing, which already works; clicks go
  through. `ChoiceCard` paints itself once for each state. No layout in a frame, no `setFixedHeight` on the way, and no repaint of the window for something
  small: what lies on a card lies on a `CardSurface`, which is opaque.
- At rest nothing is painted.

`setup_motion` measures it in the real window without a screen, and saves pictures of the frames if it gets a folder. Run it alone, with Qt's `bin`
in `PATH`, `QT_QPA_PLATFORM=offscreen` and, for a screen at 200 %, `QT_SCALE_FACTOR=2`:

    setup_motion-package/setup_motion 1920x1040 12            # all; the slowest hundredth has to stay below 4 ms of processor time
    ATW_BUSY=8 setup_motion-package/setup_motion 1920x1040 6  # while eight threads work as an install does: are frames late?
    setup_motion-package/setup_motion 608x785 2 "+page" OUT   # one of them, with what paints how long, and its frames

## Launch animation

`src/launch/launchshow.*` turns the launcher into the game (Windows only). It is an
opaque window over the screen: the launcher's rows fade, the window grows, the LAUNCH
letters break into squares and become the title, and the button becomes the loading bar.
`atw-config` plays it itself; a start from the desktop runs it as `atw-launch --show`,
because `atw-launch` is busy starting Java.

- Minecraft loads in a small window and fills the screen only when its menu opens, so
  the animation stays up until then. The mod (`Show`, `Loading`, `Reveal`) draws the
  same picture underneath and continues it as the main menu.
- Both sides talk through small files in `data/tmp/launch-show`, listed in
  `launchshow.h`. `seconds` keeps how long the last start took, for the bar's pace.
- Its window appears once, at its final place, and answers all the time: files, and the Mac's list of windows, are read by a thread beside it (`Desk`),
  and nothing waits for the pictures. It gives way to a game window of another size only after that size has stayed for 0.7 s. macOS lets every
  window grow into its place; ours and the game's do not (`MacDesktop::coverEverything`, `openGamesStill`).
- One short line says what happens now. `StartWords` has it until the game's window is there, from what Java writes into its log, and `Steps` (newer
  versions) or Lunar's own list (1.8.9) after that. A server that has not answered for 2 s is named, after 8 s it is the internet that is slow. The same
  step for 7 s gets other words ("Still loading mods"). The bar never goes back, and creeps on a little while there is no news.
- Title, bar and background squares use the same formulas in C++ and Java. Change both;
  `MenuSkinTest` compares the order of the squares.
- A sign-in or password window comes first: `AccountGate::asking` ends the animation,
  and it plays after the answer. Esc, an ended game or 150 seconds also end it.
- Full screen is read from Lunar's `optionsLC.txt`, which wins over `options.txt`.
- Windows' "Animation effects" switch turns movement into fades.
- `ATW_LAUNCH_SHOW=0` in the environment starts the game without it.

**The flight** (Windows; `film.*`, versions with a film in `branding/film`). Instead of the squares the camera flies slowly through rooms while the
game loads and comes to rest on the main menu's picture.

- The launcher shows the picture where the flight begins (`Scenes::Kind::Cover`), never its end. After LAUNCH that picture fills the window, and
  once the letters have landed it begins to move.
- `FilmPace` decides the speed and, in the gap after each room, where to go on: next room or ending. All gaps look the same, so
  nobody sees the change. It aims at how long the last start took (`whole-VERSION`), goes no further into the ending than that time says
  and never into its last 4.5 seconds until the game reports its own progress, and never stands still. Once the menu is drawn it is there within half a second or fades.
- The flight has any speed and the monitor any rate, so every picture on screen is blended from the two of the film around it, in whole steps of the
  monitor's refresh. Showing the nearest one stutters. Each place in the file has a reading thread of its own, and where the film may go on next is
  always read ahead, so a change of scene never waits for the disk. 0.4 seconds of decoded pictures wait.
- The films are H.265, 1440 lines, one file a version (`VERSION-1440.film`). Windows often has no decoder for it, but nearly every graphics card since
  about 2015 does. `pack.py` writes down what the card has to know about each picture, and the launcher hands that to it with Direct3D 11. Decoding is exact,
  so one picture is compared with its fingerprint before the film is shown: a driver that gets it wrong, or a card slower than 1.5 times the film's
  pace, gives the squares. The card also makes it smaller for the window; title and bar are laid on top.
- No film, no decoder, a player's own menu picture, or less motion in Windows' settings: the squares as before. `data/tmp/launch-show/film` says why.
- In the small download a film comes with its version and only on Windows (`scripts/versions/small.py`); another film asks for the version again.
- The menu's picture of such a version is the film's last picture. A film has two rooms of 11 seconds and an ending of 9, so a
  usual start sees each room once. Making one: `research/cinematic-launch/scene/README.md`.

**Straight into Hypixel** (1.8.9). One line below the bar offers it, and Space turns it on or off, whichever window has the keyboard. The last choice
stays for the next starts (`joinHypixel` in `config/theme.json`, off at first), so when it is on the line says that and how to cancel. It is not there when the
start is offline, nobody is signed in or a server was chosen in the settings.

- `atw-launch` says with `online` that somebody is signed in, the launcher writes `join`. The game reads it once, at the moment its menu would be drawn, writes
  `joining` and connects as a click on Hypixel in the server list does (`Join.java`): once, nothing is asked from the list's other servers, no command is sent.
- The window stays over the connecting screens. `ready` is now the moment the game writes `world` into `drawn`: the player has a place, and every part of the
  world in view within 100 blocks is drawn (`Arrival.java`). The bar keeps room for that way, and `joined-VERSION` remembers how long it took.
  The film flies to its second ending (`Film::finale`), and fades into the game for 400 ms, because the film has shaders and the game mostly has none.
- Anything else uncovers the game at once with whatever screen it has: a refusal, an old sign-in, a question about a resource pack, an empty world, a game that ended,
  or 20 seconds. Both sides count those, so neither depends on the other. Esc while the game still loads leads to the menu, this once.
- `show_test` plays all of it without a game. `scripts/tests/connect` has a server for real starts: `-Datw.join.test=127.0.0.1:PORT` replaces the
  address, and only an address on this computer is taken. `ATW_TEST_ONLINE` stands in for the sign-in in a build with `-DATW_TESTS=ON`, nowhere else.

Curves: `cubic-bezier(.23,1,.32,1)` for things arriving or leaving,
`cubic-bezier(.77,0,.175,1)` for things moving or growing.

## Update scene

`src/gui/widgets/updatescene.*`, over the whole window, and `updatesign.*`, the button at the top that leads there. What it shows is in [UPDATES.md](UPDATES.md); this is how.

- Everything is worked out from one clock (`Motion`, in seconds) and the numbers of the work. No picture depends on the one before it but for when a square left the ring, so
  `advance()` can play the scene at any pace: `update_scene OUT` saves its stages without a screen, `film` gives raw frames for ffmpeg, `time` measures the painting.
- The squares of the new number leave the ring as fast as the work goes on, and never in less than a second and a half together. The percentage beside the words is the share of them that left.
- Letters and numbers come from `LaunchShow::lay`, colors from `LaunchShow::ink`, so they are those of the launch animation. The numbers have no counterpart in Java.
- The old launcher's last picture and the new one's first are the same: the logo in the middle of the same rectangle. Change `paintCard` only so that a launcher of the version before
  still matches it, or the logo jumps once.
- It scales with the window from 0.5 to 1.5 and keeps whole pixels for the squares. Under it nothing of the launcher is painted (`frame` is hidden).
- With less motion there is no ring, no light and no folding: the number fills up in its place.

## Interface sounds

Run `python scripts/generate_sounds.py` with NumPy, SciPy and ffmpeg (libvorbis)
to rebuild the 13 stereo 48 kHz Vorbis files in `res/sounds`. The generator
synthesizes the instruments, filtered air and stereo room responses from scratch.
Short felt knocks mark contact. Larger actions add a ceramic ring whose upper
tones fade first. `LEVEL` sets the peaks before mixing. Leave room for overlap.

- `src/util/uisounds.*` decodes with `third_party/stb_vorbis.c`, adds the
  launcher voices and applies `tanh`. In the LAUNCH sequence, `grow` starts
  170 ms after the press and swells for about 460 ms. The nine `letters`
  leave 46 ms apart and land 505 ms later. `close` is two
  quiet notes and a soft knock as the game fades out.
- `loading` overlaps four D major pentatonic voicings across a 16 s loop.
  The final chord and room tail wrap into the first chord. Check the join
  after encoding. `playSquare` pans groups of tiles and transposes `square`
  from A5 by -7 to +9 semitones, keeping the notes between D5 and F#6.
- The game plays `ready` and `click` itself (`Sounds`, `sounds.json`).
  Keep the three contacts in `ready` at 330, 385 and 440 ms in sync with
  the menu in `Reveal`: Singleplayer, Settings, and the name on Multiplayer.
- Both programs follow the Interface Sounds switch, `sounds` in
  `config/theme.json`. Turning it off restores Minecraft's own button click.

## Responsive behaviour

The window opens at the frame size, centred and clamped to the screen's work
area. It can be resized from any edge (native resize on Windows; manual
fallback on macOS): tabs share the tray width, LAUNCH stays centred, the JVM
box absorbs extra height, and pages scroll when the window is shorter than the
frame. Ctrl+1 to Ctrl+4 (Cmd on macOS) select tabs; Ctrl+W/Cmd+W closes.

## Checking changes

Build `atw-config` and `atw-launch`, then compare the Game tab against Frame 21
at 100% scale: surface edges should land on the y positions above. Exercise
tabs, the slider, toggles, both path pickers (cancel), the account list and Add account
(cancel the sign-in dialog), the Mods switches, choosing and ordering packs, trying on a skin and LAUNCH in a
scratch package without account files. UI changes do not need game launches.
