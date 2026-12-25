# The menus in the game

How our menus look in every Minecraft version, and the code that draws them. **Read the [design rules](UI_DESIGN.md#design-rules) first**; they hold here too. What the pages Mods, Packs,
Shaders and Skin know is in [SHARED_PAGES.md](SHARED_PAGES.md), loading and closing in [MOTION.md](MOTION.md).

## Where the code is

`weave-mods/atw-rebrand/src/main/java/com/atw/rebrand/skin` draws the menus of 1.8.9. `modern/build.py` compiles the files listed in `SHARED` into the mod of the newer versions as they are,
against the stand-ins in `modern/src/main/java/com/atw/modern/old`. **A change to a shared file changes both clients**, so it may use only what the stand-ins have. What each game does its own way
(`Paint`, `Backdrop`, `MainMenu`, `ModsWindow`, `SettingsPage`, ...) is there twice under the same name, the second in `modern/src/main/java/com/atw/rebrand/skin`. Change both.

How our drawing gets into the game: [ATW Rebrand](../weave-mods/atw-rebrand/README.md) for 1.8.9, [modern/README.md](../modern/README.md) for the others. What happens when a drawing fails, and
which of Lunar's screens may open: [BRANDING.md](BRANDING.md#lunars-look-never-shows).

## Building blocks

- **A few fixed sizes, nothing between them.** Every page is made of GUI pixels, squares of 2 real pixels and more, and a window only decides how many (`Room.cell`). Letters, rows, gaps, edges, icons and
  panels all count in them, so a page is the same picture at every size and nothing in it is ever rounded alone. The space around a page takes the rest.
- **`Room` decides alone**: how large a GUI pixel is, and the page's room. The numbers in the pages are design pixels, two for each GUI pixel, counted from the middle at 720, 405. So write even
  sizes, even x and odd y, or something stands between two pixels; `RoomTest` finds it. `Paint` turns them into real pixels: `Paint.x`, `Paint.y`, `Paint.s`, and `Paint.loose` for what moves.
  `Paint.alpha` and `Paint.lift` fade and move everything drawn while they are set.
- `Surface` has raised buttons (the pointer brightens the face, a press lowers it) and the text colors (`TEXT`, `ON_ACCENT`, `LIT`, `QUIET`, `OFF`). `Icon`, `Sprites` and `Wordmark` are the other shapes.
- `Page` has the controls. Drawing one also registers what a click on it does, so picture and click cannot drift apart.
- `Theme` shares `config/theme.json` with the launcher and reads it again at most twice a second while a menu is drawn.

### Sizes

| Window, real pixels | One GUI pixel | Letters | On large buttons |
| --- | --- | --- | --- |
| 1280 x 720, and all below 1800 x 999 | 2 | 16 | 22 |
| 1920 x 1080 | 3 | 24 | 30 |
| 2560 x 1440, 3440 x 1440 | 4 | 32 | 38 |
| 3840 x 2160 | 6 | 48 | 60 |

- **The usual screens show the same picture**: each has 640 x 360 GUI pixels, just what a page with three cards needs (`Room.ACROSS`, `DOWN`). `DOWN` is a little less, so that a window with a title bar
  and a taskbar keeps the size of its full screen.
- **Three mods in a row, always.** Two only where three have no room. A window between two sizes gets wider cards, up to four fifths of it, and longer lists.
- **On a screen with more pixels for a point, such as a MacBook's, a GUI pixel has two points** where that leaves 540 x 320 of them: 4 real pixels in a window of 2400 x 1560 and also of 2400 x 1350.
  With 3 a capital is 9 points tall, which is hard to read. The page takes less room before its letters get smaller. `Paint.screen` asks the game; `-Datw.pointScale=2` pretends in a test.
- Less room takes away: two cards in a row, tabs without the mark beside them, no picture above a
  mod's words, no hint in the Esc menu, no choice between all and enabled mods. Never make letters smaller.
- While somebody drags the window's edge, the next larger size waits for 24 more pixels, so it cannot flicker between two.
- **`Paint.s` is asked for in `Paint.open`, never kept.** Buttons on Minecraft's own screens borrow it for their GUI scale; `Paint.close` gives it back. What is laid out before anything is
  drawn, such as Lunar's main menu, calls `Paint.measure` first (`MainMenu.arrange`), or it takes the size of the screen before. `RoomTest` goes there and back.
- World pictures, the minimap and Lunar's HUD have their own scale, and Minecraft's GUI scale stays the player's.

### Letters

`Type`: a cell of the font is one GUI pixel in everything a page says, and two in the name on a large picture (`HEAD`). `ROW`, `BAR` and `NOTE` are equally large and say what a word is for; color tells
them apart. Lines are eleven cells apart (`Type.LINE`), with one free above the capitals. Words are measured in half cells, so they take the same share of a page at every size. How tall a capital is comes from the file (`Type.CAPITALS`),
and pages place words with `Page.line`, `Page.top` or `Type.inside`, never with a share of the size. **Another font changes the file, `Type.GRID` and `Type.LINE`**, and the launcher's numbers; not the
pages. Text the face cannot show, such as Cyrillic or emoji, stays in the original font. Minecraft's own buttons use the resource
pack's font at the GUI scale (`GameText`); their edge and glow follow the GUI scale too.

**The launcher's loading window is the game's loading screen**: `LaunchShow::cell` and the numbers above it are those of `Room`, and `RoomTest` compares them. Change both.

**Large buttons have larger words** (`Type.BUTTON`): the main menu, the Esc menu and the question before quitting. A row's letters look thin on a face that wide. Theirs are a third larger, to the
nearest whole real pixel for a cell, and then about 7 % smaller: `Type.across` and `up` take a pixel from the rows and columns between the strokes, which stay sharp and equally thick. Their shadow is one cell and darker than others. They, the name on the main menu and above the Esc menu (`Wordmark.above`) and the mods' icons are the only things not on whole GUI pixels; they are put in the middle by real ones. The face is `MainMenu.HIGH` and
its edge `MainMenu.EDGE`. They are normal, not bold: only [names](UI_DESIGN.md#design-rules) are.

### Rows

- **One line per row.** Text, icons, switches and labels in a row have their middle on the same line: `Room.middle` in the bar, `y + ROW / 2` in a setting. Place text with `Page.line`, or with
  `Page.top` where a y is asked for; both take the middle of the capitals. `Page.mark` draws the caret and the highlight from the same letters. Never type a y for text in a row by hand.
- **`Columns` lays out a row of settings**: name from the left, control up to the right edge, and the sign for resetting, a note or a value between them. A slider gets shorter for a long name, then the
  name is cut and told in full beside the pointer. Never type an x for a part of a row by hand.
- **A switch of two or three words** (`Page.segments`) has 4 of dark around its raised part, that part's edge included, as `SegmentSwitch` in the launcher. In the bar it is as high as the marked name, and further from the names than they are from each other.
- Everything begins 20 (`Room.INSET`) from the edge of its box. Headings begin where the names do; above cards they begin at the card's edge.
- The window is short of height, so a page has one bar (`Room.BAR`) and its list goes down to the end of the window, with no line below it.
- Cards are all the same: the icon at 24 x 24 pixels a little smaller than the GUI's (`ModCard.icon`), or it would outweigh the name, name and switch in one row, one line below them over the whole card, 12 to the sides. Above and below there is the same room for the eye; most icons have two empty rows, which count. Nothing on them is cut: `ModAboutTest`.
- The bar of a mod has the columns of the page below: back and name above `ModSide`, and from `ModAbout.search` on the search field and the controls above the settings. The short line of the card
  is not repeated there.

## Screens

- **Main menu**: Multiplayer, Singleplayer and one Settings button, which opens the Settings tab; the key in the corner opens Mods. The wordmark is a little narrower
  than the buttons, and gets there from the larger one of the loading screen. Accounts top left, Quit top right. No store, cosmetics or news.
- **One window** has the tabs Mods, Settings, Packs, Shaders, Skin and Profiles (`ModsWindow`). It never moves or resizes between them. X closes it to where it was opened from. Escape goes one step at a time: from the page of a mod to the list, then out.
- **ATW Options is the same in every version.** Esc and the menu key (Right Shift) in a world open one screen with the HUD around it to drag, and in the middle the order hands know from Minecraft: Back to
  Game in the accent, Mods and Settings, then Save and Quit to Title or Disconnect, and at the bottom, as icons that say their name under the pointer, Advancements, Statistics and Host World (`HudMenu`). Name and buttons together
  have their middle a touch above the window's, at every size (`PartsTest`). There is no game menu of its own. In 1.8.9 the screen
  is `HudEditor`, with Hide grid, Reset (asks once more, Ctrl+Z undoes it) and Done. In the newer versions it is Lunar's HUD editor, whose own middle `com.atw.start.Patch` takes out;
  `PauseMenu.drawInEditor` draws ours there, and `PauseMenu` alone has the same look when Lunar is not ready.
- **Settings** has every setting of Minecraft, OptiFine, Lunar and the speed mods in our rows, sorted by subject (`SettingsSide`), with one [search](SHARED_PAGES.md#searching) over all of them. What cannot be a row is a row with a
  button to Minecraft's own page.
- The pages of Lunar's that are left on 1.8.9, such as waypoints, keep Lunar's layout inside our style.

**A slider or choice says what its value means**: a percentage, a resolution, seconds. Never Minecraft's place in a list, and no jokes ("*yawn*"). `GameOptions` of each game has the exceptions.

**The value of a slider can be typed** (`NumberBox`, one for all rows of both games): a click selects the number, Enter or a click elsewhere takes it, Escape and nonsense leave the old one. While it is open every
key belongs to it, also the menu's own. `Numbers` reads what was typed (a comma, a percent sign and a unit are fine) and finds the value whose words come closest; one between two steps is taken as it is
where the game keeps it. A setting has a field if it says `digits`: in 1.8.9 `GameOptions.NUMBERS` knows how a value becomes its number, and the newer versions ask the game's own words. No field: names
such as "Bilinear", full screen resolutions, and most of Minecraft's sliders before 1.19. The launcher's memory has the same (`ValueField`).

**GUI scale**: our pages keep their size, so nothing on them moves when it changes. For two and a half seconds the game behind the window is clear and its hotbar shows the new size; on the main
menu an empty hotbar is drawn (`GuiScale`). The row offers Auto and the sizes this window has room for.

**Backgrounds**: every Minecraft update has a picture, taken in the game with shaders, and launcher, loading screen and main menu of a version show the same one. A version without one takes that of the
nearest earlier update (`src/core/look/scenes.*`). `scripts/generate_menu_backgrounds.py` says how to make them. They show Minecraft and other people's builds, so Git ignores them; without
them both programs use a plain dark background. Name each in `res/menu/CREDITS.txt`. The game gets its own with `-Datw.scene=.../branding/scenes/KEY`. A player's `config/background.png` replaces the main
menu's picture only. Some versions' main menus [move](MOTION.md#the-menu-in-motion). Inside a world the menus blur the game instead.

## Scrolling and typing

- Fingers on a trackpad move a list exactly as far as the system says, at once, with the system's own momentum and nothing of ours on top. A notch of a wheel eases for a moment. `Wheel` tells the
  two apart, `Scroll` moves. Lists stand on whole real pixels, or their text shimmers. While a list moves, a menu without a world gets the screen's frame rate instead of the game's 30 or 60.
- Where a turn comes from: `Turns` in both games. 1.8.9 hands the wheel out twenty times a second, so `Turns` reads it once a frame. On the Mac the system itself is asked: `MacEvent` through LWJGL 3,
  `MacScroll` through `src/mac/scroll.mm` for 1.8.9, because LWJGL 2 does not pass the kind on. In the launcher `SmoothScroll` does all of it.
- Every field is a `TextBox`: `TextLine` edits, `TextKeys` knows the keys of each game and system. Lunar's own search fields on 1.8.9 only keep the text for their page; the typing happens in ours.

## Traps

- **Since 26.3 Minecraft counts the mouse buttons 1 left, 2 middle, 3 right.** `Keys.mouseFromGame` turns that into ours (0 left, 1 right) where clicks arrive. Test with the driver's `mouse X Y down`,
  which takes the game's own way, not with `tap` alone.
- Since 26.3 letters arrive only after a field asks for them (`Mc.typing`), as `TextBox` and `ModsWindow` do. The driver's `type` reports an error when that is missing.
- From 26.3 on Minecraft has a second option named like the GUI scale, for the F3 screen; `GameOptions.all` keeps them apart. An option that is missing or does something else is often such a double.
- The GUI scale counts in points: 2 is as large on a Retina screen as on any other, and Auto gives the same menus and HUD as without the additional pixels (`Retina.gui`).
- Screen resolutions count in full screen only, and a Mac does not get them. In 1.8.9 the system is asked first (`WindowMode.resolution`): LWJGL throws the window away before it tries, and a refusal
  ended the game.

## Tests

- `scripts/build_mods.ps1 -Modules atw-rebrand` runs the tests of the shared pages: `RoomTest` (which window has which size, every edge on a whole GUI pixel, the launcher's numbers), `MenuSkinTest` (presets, letters, wordmark, contrast), `RowsTest` (rows of every kind in windows of many sizes, nothing may
  touch), `PartsTest`, `ScrollTest`, `TextLineTest`, `ModAboutTest`, `ModSectionsTest`, `SearchTest`, `FoundModsTest`.
- `RowTour` measures every real setting of a running game. Newer versions: driver step `rows ask`, later `rows`. In 1.8.9 put the test classes `RowTour` and `RowCheck` into the mod of a test package
  and call `RowTour.all`.
- `scripts/tests/menu_pictures.py` compares pictures of the pages with approved ones.
