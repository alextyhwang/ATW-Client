# ATW Client visual identity

## Rules

- The boxed ATW tile is the app icon: launcher, taskbar and Dock. It never
  appears inside the game.
- In the game the mark is ATW CLIENT on one line: raised pixel letters with a deep
  solid edge and a dark outline, ATW in the accent and CLIENT in white. On the main
  menu it is as wide as the buttons. `Wordmark.java` draws it on whole pixels.
- Buttons are the launcher's raised surface: gradient face, soft inset glow and a
  hard lower edge, with no outline. Hover brightens the face; pressing lowers it.
- Labels are sentence case; keep acronyms. ATW's and Lunar's menus use the Minecraft face
  at whole-pixel sizes; Minecraft's own buttons use the resource pack's font at the GUI scale.
- The main and game menus are drawn at 90% of the design page (`MainMenu.SIZE`); the
  loading screen is not, because the launcher draws the same picture.
- Buttons in one stack share size and lettering; the main one differs only in color.
- One accent marks the main action, the selected tab and anything switched on.
  Everything else is neutral, including Quit, Disconnect and Disabled.
- Chat, team colors, the scoreboard, HUD mods and a player's own color settings
  never take the accent.

## Accent presets

Blue is the supplied artwork unchanged. The other presets change only its colors.
Defined in `src/gui/style/accent.cpp`, `scripts/generate_app_icons.py` (icon edge)
and the mod's `Theme.java`.

| Name | Top | Middle | Base | Icon edge | Button edge |
| --- | --- | --- | --- | --- | --- |
| Blue | `#76A5FF` | `#4779D8` | `#2F4876` | `#2B426C` | `#202F4A` |
| Cyan | `#5FCBDD` | `#1D8AA3` | `#23545F` | `#214D57` | `#17363D` |
| Green | `#6FD488` | `#2C914B` | `#28563A` | `#254E35` | `#193625` |
| Gold | `#EBC255` | `#A87710` | `#63491A` | `#594218` | `#3E2E11` |
| Orange | `#FFA468` | `#C8601F` | `#703F20` | `#65391D` | `#472814` |
| Red | `#FF7676` | `#D84747` | `#762F2F` | `#6C2B2B` | `#4A2020` |
| Pink | `#FF90C8` | `#CC4A8B` | `#712F52` | `#672B4B` | `#481E34` |
| Purple | `#B690FF` | `#8256D4` | `#493078` | `#422C6D` | `#2E1F4C` |

## Screens

Every screen is laid out on a 1440 x 810 page and scaled to the window.

- The main menu and the game menu are the same stack of buttons in the same place.
  Resource packs, accent color and Quit are in the top right corner.
- Mods, Settings, Packs, Skin and Profiles share one window that never moves or resizes.
- Packs takes the place of Minecraft's resource pack screen, also from Minecraft Options. New
  choices load with Apply or on leaving the page, because loading stops the game for a moment.
- Removing an account in the account list asks first, in the same row.
- Our own mods are cards in the Mods page like Lunar's, in an ATW section
  ([how a mod adds its settings](../weave-mods/MODULE_SETTINGS.md)).
- Settings holds every Lunar setting. Waypoints is a filter there, and so is Staff
  when the server grants it. The compact mod list sits next to the sorting order.
- The HUD editor has a grid, dashed outlines and one bar: Hide grid, Reset, Done.
  Reset asks once more, and Ctrl+Z brings the old layout back.
- ATW Options, or the key set as Mod menu, opens the HUD editor with Mods and Settings in
  the middle. Escape goes back one step.

## Closing

Quit, Alt+F4 and the window's X all look the same, from any screen: the game's last picture
gets 5% smaller and fades out in 0.3 seconds, with the launcher or the desktop behind it.
`atw-launch` draws it (`src/launch/closefade.*`) from a photo of the game's window, so nothing
in the menus has to match. With Windows' animations off it only fades. If the photo fails, the
game closes plainly.

## Background

Every Minecraft update has a picture, taken in the game with shaders: the launcher, the opening, the loading screen and the
main menu of a version show the same one. 1.8.9 has the Hypixel Bed Wars lobby.

- `scripts/generate_menu_backgrounds.py FOLDER` makes them from one 16:9 picture each, named after the first version of its
  update (`1.21.4.jpg`), into `res/menu/scenes`; `KEY-tall.jpg` is a portrait picture for the launcher where the middle
  of the wide one is weak. The build copies them to `branding/scenes`, about 0.7 MB each, also for versions that are not
  downloaded. A version without a picture shows the one of the nearest earlier update (`src/core/look/scenes.*`).
- The launcher shows the picture sharp, with its panels as dark frosted glass (`WindowFrame::addGlass`), and fades over in 0.4
  seconds when another version is picked.
- The opening lets the panels fall away, grows the picture with the window and only then dims it into the loading screen, on
  which it arrives again square by square. The game gets its files with `-Datw.scene=.../branding/scenes/KEY` and draws the
  same squares, so nothing jumps when it takes over.
- 1.8.9's picture is a screenshot Prairiechicken shared on the Hypixel Forums for use as a wallpaper; see
  `res/menu/CREDITS.txt`. It has no formal license, and the others show Minecraft, so git ignores them all. Without them
  both programs build and use a plain dark background.
- A `config/background.png` in the package replaces the main menu's picture only. Inside a world the menus blur the game instead.

## Known limits

- The icon inside the `.exe` files is always blue. The running windows follow the accent.
- The pause menu leaves out Achievements, Statistics and Open to LAN.
- Lunar's New, Server and Mechanic mod filters are replaced by Combat, Players and World.
  The lists are in `ModsPage.java`; a mod in none of them is filed under HUD.
- The small mark in the corner of Minecraft's options screens is still flat white.
- Sign-in, waypoint and staff pages keep Lunar's layout inside the new style.
