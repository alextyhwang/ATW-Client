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

- **The page is 1440 x 810** and scaled to the window. `Paint` works in real pixels; `Paint.x`, `Paint.y` and `Paint.s` turn places on the page into them. `Paint.alpha` and `Paint.lift` fade and move
  everything drawn while they are set. The main menu is a step smaller (`Paint.at(MainMenu.SIZE, ...)`), the loading screen is not, because the launcher draws the same picture.
- `Surface` has raised buttons (the pointer brightens the face, a press lowers it) and the text colors (`TEXT`, `ON_ACCENT`, `LIT`, `QUIET`, `OFF`). `Icon`, `Sprites` and `Wordmark` are the other shapes.
- `Page` has the controls. Drawing one also registers what a click on it does, so picture and click cannot drift apart.
- `Theme` shares `config/theme.json` with the launcher and reads it again at most twice a second while a menu is drawn.

### Letters

`Type` has few sizes: `NOTE` 17 for descriptions, hints and buttons in a list, `ROW` 20 for rows, their values and the window's tabs, `TITLE` 24, `HEAD` 28. `BAR` is as small as `NOTE`:
sections, search and the groups at the side lead to the rows, so they are never louder. `Type.of` takes whatever a page asks for to the nearest of them, and on the screen to the largest
multiple of 8 real pixels that is hardly larger than the design (`Type.over`: 7 % for small words, 10 % for rows, 12 % for titles), at least 16. In a small window rows and small words are
therefore equally large, and color tells them apart. Never round up: a window of 1200 x 780 has only 16 and 24, and 24 for a row is too loud. **Everything that belongs to the font is in
`Type.GRID` and `Type.LEAST`**; another font changes those, not the pages. `LaunchShow::typeSize` in the launcher has the same rule for the loading screen. Text the face cannot show, such as
accented letters, stays in the original font. Minecraft's own buttons use the resource pack's font at the GUI scale (`GameText`); their edge and glow follow the GUI scale too.

1.8.9 on a Mac draws all pixels of a Retina screen like the newer versions, two for each point ([how](MAC_BUILD.md#all-pixels-in-189)). Its window is the screen less 80 points, such as 1200 x 675, so on
an ordinary screen beside the Mac it is that small. **Test that size** too, not only the large picture. Below 1440 x 810 the window with the tabs also takes the margin around it (`Paint.scale`), since the letters do not get smaller with it.

### Rows

- **One line per row.** Text, icons, switches and labels in a row have their middle on the same line: `ModsWindow.MIDDLE` in the bar, `y + ROW / 2` in a setting. Place text with `Page.line`, or with
  `Page.top` where a y is asked for; both take the middle of the capitals. `Page.mark` draws the caret and the highlight from the same letters. Never type a y for text in a row by hand.
- **`Columns` lays out a row of settings**: name from the left, control up to the right edge, and the sign for resetting, a note or a value between them. A slider gets shorter for a long name, then the
  name is cut and told in full beside the pointer. Never type an x for a part of a row by hand.
- Everything begins 20 (`ModsWindow.INSET`) from the edge of its box. Headings begin where the names do; above cards they begin at the card's edge.
- The window is short of height, so a page has one bar (`ModsWindow.BAR`) and its list goes down to the end of the window, with no line below it.
- Cards are all the same: icon, name and switch in one row, one line below them, 16 to each edge.
- The bar of a mod has the columns of the page below: back, icon and name above `ModSide`, and from `ModAbout.SEARCH` on the search field and the controls above the settings. The short line of the card
  is not repeated there.

## Screens

- **Main menu**: Multiplayer, Singleplayer and one Settings button, which opens the Settings tab; the key in the corner opens Mods. The wordmark is as wide
  as the buttons. Accounts top left, Quit top right. No store, cosmetics or news.
- **One window** has the tabs Mods, Settings, Packs, Shaders, Skin and Profiles (`ModsWindow`). It never moves or resizes between them. X closes it to where it was opened from. Escape goes one step at a time: from the page of a mod to the list, then out.
- **ATW Options is the same in every version.** Esc and the menu key (Right Shift) in a world open one screen with the HUD around it to drag, and in the middle the order hands know from Minecraft: Back to
  Game in the accent, Mods and Settings, then Save and Quit to Title or Disconnect, and below that, small and quiet, Advancements, Statistics and Host World (`HudMenu`). Name and buttons together
  have their middle a touch above the window's, at every size (`PartsTest`). There is no game menu of its own. In 1.8.9 the screen
  is `HudEditor`, with Hide grid, Reset (asks once more, Ctrl+Z undoes it) and Done. In the newer versions it is Lunar's HUD editor, whose own middle `com.atw.start.Patch` takes out;
  `PauseMenu.drawInEditor` draws ours there, and `PauseMenu` alone has the same look when Lunar is not ready.
- **Settings** has every setting of Minecraft, OptiFine, Lunar and the speed mods in our rows, sorted by subject (`SettingsSide`), with one [search](SHARED_PAGES.md#searching) over all of them. What cannot be a row is a row with a
  button to Minecraft's own page.
- The pages of Lunar's that are left on 1.8.9, such as waypoints, keep Lunar's layout inside our style.

**A slider or choice says what its value means**: a percentage, a resolution, seconds. Never Minecraft's place in a list, and no jokes ("*yawn*"). `GameOptions` of each game has the exceptions.

**GUI scale**: our pages keep their size, so nothing on them moves when it changes. For two and a half seconds the game behind the window is clear and its hotbar shows the new size; on the main
menu an empty hotbar is drawn (`GuiScale`). The row offers Auto and the sizes this window has room for.

**Backgrounds**: every Minecraft update has a picture, taken in the game with shaders, and launcher, loading screen and main menu of a version show the same one. A version without one takes that of the
nearest earlier update (`src/core/look/scenes.*`). `scripts/generate_menu_backgrounds.py` says how to make them. They show Minecraft and other people's builds, so Git ignores them; without
them both programs use a plain dark background. Name each in `res/menu/CREDITS.txt`. The game gets its own with `-Datw.scene=.../branding/scenes/KEY`. A player's `config/background.png` replaces the main
menu's picture only. Inside a world the menus blur the game instead.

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

- `scripts/build_mods.ps1 -Modules atw-rebrand` runs the tests of the shared pages: `MenuSkinTest` (presets, letters, wordmark, contrast), `RowsTest` (rows of every kind in windows of many sizes, nothing may
  touch), `PartsTest`, `ScrollTest`, `TextLineTest`, `ModAboutTest`, `ModSectionsTest`, `SearchTest`, `FoundModsTest`.
- `RowTour` measures every real setting of a running game. Newer versions: driver step `rows ask`, later `rows`. In 1.8.9 put the test classes `RowTour` and `RowCheck` into the mod of a test package
  and call `RowTour.all`.
- `scripts/tests/menu_pictures.py` compares pictures of the pages with approved ones.
