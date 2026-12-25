# The launcher's look

How the launcher's windows look and behave, and the design rules for everything a player sees. Movement and sounds are in [MOTION.md](MOTION.md), the menus in the
game in [GAME_MENUS.md](GAME_MENUS.md), the pages Mods, Packs and Skin in [SHARED_PAGES.md](SHARED_PAGES.md), icons and names in [BRANDING.md](BRANDING.md).

## Design rules

Alex decided these. They hold for the launcher and the game.

- **One font for everything**: ATW Pixel (`res/fonts/ATW-Pixel.ttf`), drawn by us with large square pixels ([its guide](../scripts/fonts/README.md)). A pixel of the font is one GUI pixel: a whole
  number of real ones, never blurred or uneven. The game's pages have one size, and twice
  that for the name on a large picture; everything else is told apart by its color. Text takes `Type` in the game, `LaunchShow::words` in the launcher's scenes and `AtwTheme::font()` in its windows.
- **Bold is the name of a thing in a list or on a card**, in launcher and game alike: a mod, a pack, a shader, a version, a skin, a profile, and the same name above its own page. Headings, tabs,
  buttons, settings and their values, and every line below a name are normal. Bold makes each stroke half a pixel of the font stronger, in whole real pixels, and no word longer, so nothing has to be
  measured twice. `Page.name` draws it in the game, `AtwTheme::font(size, true)` in the launcher. Its hard shadow is half a pixel of the font deeper than that of other words and starts right below the letters, also in whole real pixels (`Type.java`, `AtwTheme::shadowed`).
- **The game's pages come in a few fixed sizes**, not one for every window: a GUI pixel is 2, 3, 4 or more real ones and everything is made of them. The usual screens show the same
  picture, with three mods in a row. [How](GAME_MENUS.md#sizes). The launcher's own window has one size and follows the system's scale.
- **One wordmark**: ATW CLIENT on one line in raised pixel letters with a deep edge and a dark outline, ATW in the accent, CLIENT in white. Between letters 4/3 of a letter
  square, between words 14/3, at every size. It is scaled as a whole, by whole GUI pixels for a square (on the main menu and above the Esc menu whole real ones), and never pulled apart to fill a width.
- **Raised buttons**: gradient face, soft inner glow, hard lower edge, no outline. Buttons that stand together have one size and lettering; the main one differs only in color.
- **One accent** for the main action, the selected tab and what is switched on. Everything else is gray, also Quit, Disconnect and "off". Chat, team colors, the
  scoreboard, HUD mods and colors a player chose never take it.
- **Few words.** A text exists only when the player would otherwise do the wrong thing or see an empty page: an error and what to do, a warning before something is lost, a
  choice whose effect its name does not tell, the status of something that takes time, two or three words for an empty list. No small line above a heading, no helper
  line below one, nothing that repeats a name, sells or reassures. When a line goes, its space goes too.
- **Sentence case**, never all capitals but for acronyms and the wordmark. The Game tab's labels and Minecraft's own button names ("Save and Quit to Title") keep their capitals.
- **No pictures made by AI.** Pictures are real screenshots.
- **The boxed ATW tile** is the app icon: launcher, taskbar, Dock. It never appears in the game.
- What the launcher offers the game offers too, from one engine ([SHARED_PAGES.md](SHARED_PAGES.md)). Removing something important, such as an account, asks first, in the same row.

## Where things are

The launcher's window (`atw-config`) and the sign-in dialog, which `atw-launch` shows too, follow the Figma **Frame 21, node 2427:642** (Game tab; Frame 23, node 2427:888,
is a variant). The file belongs to the maintainer's account: ask for access instead of guessing values. Raw exports lie in `res/launchbutton`, `res/tabs`, `res/toggle`,
`res/slider` and `res/icon.svg` for reference and are not compiled in.

`AtwTheme` (`src/gui/style/atwtheme.*`) has the colors (`Color`), positions and sizes (`Metrics`), the stylesheet and the painting. The window differs from the frame on purpose:

- LAUNCH starts at y 78 instead of 107 and is 28 px taller, for the strip with the Minecraft version.
- The version's picture lies over header and body down to y 215 (`WindowFrame`).
- The account button and its list (`accountplate.*`) are in place of the ATW tile. While the game runs, accounts are switched there.
- Inputs are as wide as the card's content; in Figma they end 4 px before the column of the switches.

The rest of the window, such as Mods, Packs, Skin, the logs, dialogs and the status line, has no frame in Figma. It is made of the same parts and colors.

## Accent color

Painters call `AtwTheme::tint()` (`src/gui/style/accent.*`) on the Figma blues, and `tintStyleSheet()` does the same for stylesheets. Blue is the artwork unchanged; the
other seven presets come from it. So write a new color as its blue and tint it.

The presets are in three places: `accent.cpp`, the mod's `Theme.java` (`MenuSkinTest` compares the two) and `ICON_EDGE` in `scripts/generate_app_icons.py`, the icon's own edge.

`src/config/accentsetting.*` keeps the choice in `config/theme.json`, which the game shares, so either side can change it while the other is open. It is not in `settings.json`,
because saving that writes the whole file from memory and would undo a choice made in the game. Without a saved accent the first start opens ([ONBOARDING.md](ONBOARDING.md)).

## Painting

- Raised surfaces, the slider and the switches are painted, not bitmaps, so they stay sharp at every display scale.
- The launcher's windows have 16 px for text, 24 for the tabs, headings and version numbers, and 32 for a name or a code that stands alone (`AtwTheme::kTextSize`, `kHeadSize`, `kTitleSize`). `AtwTheme::typeSize` takes them to a size with whole real pixels: at 125 % the
  letters are those of 100 %, at 150 % one real pixel more for each of theirs. So never write a size into the stylesheet or a painter. Lines are 20 px apart. A row of two lines is 44 px high.
- LAUNCH, CLOSE and ATW are outlined paths in `res/ui/launch-button` and `res/ui/window`, not letters of the font.
- Text has grayscale antialiasing. ClearType colors the pixel letters on the translucent window.
- Windows and Linux get a painted shadow in a clear margin of 18 px. macOS has its own, which follows the rounded shape.

## Behavior

- Under the pointer our own buttons grow by up to 3.5 percent, nothing else (`hover.*`); the widget keeps a few pixels free around the button for that. Close also turns red.
- LAUNCH saves the settings and starts the package's `atw-launch`; sign-in and start happen there. The logs open from the title bar in place of LAUNCH and the tabs.
- **Hide Launcher While Playing** is on by default. The window hides once the game's menu is on the screen and is back for the game's last picture, for the question after a crash,
  and whenever `atw-launch` ends (`MainWindow::hideForGame`, `comeBack`). Starting the launcher while it is hidden brings it back, and then it stays for that game. Before settings version 2
  the launcher wrote the old default down without being asked, so a `false` from then counts as no choice (`readCloseOnLaunch`).
  While it is hidden it has no button in the taskbar and no place in the Dock. On the Mac only a click in the Dock or another start counts as "show it again" (`MacDesktop::whenOpenedAgain`):
  macOS makes programs active by itself too, also while the game's window opens, so never take `applicationStateChanged` for the player's wish.
- The window can be resized from every edge. Tabs share the width, LAUNCH stays in the middle, the box for the JVM arguments takes additional height, and pages scroll when the
  window is lower than the frame. Ctrl+1 to Ctrl+4 choose the tabs (Cmd on the Mac).

### Choosing the version

The strip along the bottom of LAUNCH names the Minecraft version and shows its download. It is a button of its own: it opens `VersionPanel` in place of the tabs and their card, so LAUNCH stays in reach.

- One tile for each big version, its smaller ones as chips below, in the order they came out, oldest first.
- A tile shows the picture of its version. During the download the picture fills it from left to right.
- What is not on this computer is gray with an arrow (`FetchButton`). The arrow downloads it at once: on a tile, on a chip and in the strip, where it gets the chosen version. Nothing else changes,
  neither the chosen version nor what is open. Several clicks queue up. While a version comes or waits, a cross in the same place ends that. The rest of the tile only picks.
- The arrow's part of the button is at least 32 px in both directions, lights up under the pointer and is reached with Tab after its tile. Two quick clicks count as one.
- LAUNCH downloads a missing version too, and then starts the game by itself. A tile picks a version that is here before one that is not.
- The version decides what Mods and Packs show. Minecraft Path and JRE Path belong to 1.8.9 and are disabled for others.
- A new big version needs a 24 px picture in `res/version-icons` (`scripts/generate_version_icons.py`), its line in `res.qrc` and its name in `src/core/versions/versiongroups.cpp`.

## Dialogs

Build a new dialog on `SetupDialog` (`src/gui/widgets/setupdialog.*`), never on a plain `QDialog`: password, sign-in, crash help and the first start share one look. `setupheader.*`, with
the ATW tile, a heading and up to two lines, is the only place with a logo, at the same place and size everywhere.

The master password is one panel (`PasswordPanel` in `src/auth/passworddialog.*`), in the dialog and on the setup's page: one field with Show, one line below it for a wrong password,
Caps Lock or a hint, then "Remember on this PC". The line always has its room, so nothing moves. A new password is typed once and shows as letters.

## Checking changes

- Build `atw-config` and `atw-launch`, and compare the Game tab with Frame 21 at 100 % scale. Use a scratch package without account files. The look needs no game.
- `scripts/tests/launcher_pictures/run.py` takes pictures of the pages without a window, and `scripts/tests/menu_pictures.py` compares them with approved ones.
- `setup_test` (built with `-DATW_TESTS=ON`) clicks through the real window without a screen; its parts are in `scripts/tests/tests.cmake`.
- Hiding for the game depends on the system's windows. `setup_test hide`, `crash` and `open` run on a real screen as well, without Minecraft and without an account: set `QT_QPA_PLATFORM` to
  `windows`, `xcb`, `wayland` or `cocoa`. A small window plays the game, and the launcher has to be gone while it is there.
