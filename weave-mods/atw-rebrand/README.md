# ATW Rebrand

Supplies ATW logos after user resource packs through a single hook on
`SimpleReloadableResourceManager.reloadResources`. The input pack list is
copied; one branding layer is appended, replacing only known Lunar logo assets.
The hook runs during resource reload, with no per-frame cost. The old
GuiScreen fallback hook is inactive.

Assets come from `res/lunar-overrides`, copied under the mod's unique
`atw-branding/` resource prefix at build time. Native packaging also brands the
early splash and display strings before Weave starts; see
[branding](../../docs/BRANDING.md).

`ConnectHook` and `connect/` let the player leave "Connecting to the server" at any moment; what was wrong and the rules are in
[VERSIONS.md](../../docs/VERSIONS.md#connecting-to-a-server). If a place is not found after an update of Lunar, it logs `Cancelling a connection`.

## Menu style

`LunarMenuHook`, `GuiButtonHook` and `GameScreenHook` draw the
[client's design](../../docs/CLIENT_IDENTITY_DESIGN.md) over Lunar's and Minecraft's
menus. Actions, options and saving stay Lunar's.

- `skin/Paint` works in real pixels; `Paint.x`, `Paint.y` and `Paint.s` turn positions
  on the 1440 x 810 design page into them. `Surface`, `Type`, `Icon`, `Sprites` and
  `Wordmark` are the building blocks.
- `skin/ModsWindow` opens over any screen with `openMods`, `openPacks` or `openSettings(group, heading)`, and its X and
  Escape lead back exactly one step. `GameActions` has what Minecraft's game menu is for: achievements, statistics,
  hosting, leaving a world. Minecraft's own screen does the leaving, unseen, because Lunar has a part in it.
- `skin/HudEditor` opens from the four arrows on the Mods page and from a mod's "Move it" button too, and leads back
  there. `LunarMenuHook.escape` patches the screen class in Lunar's `legacy` jar, so check that jar too when Lunar changes.
- `skin/ModsWindow` replaces the drawing and input of Lunar's window. `Page` registers a
  click area as it draws each control. `ModsPage`, `OptionsPage` and `ProfilesPage`
  read Lunar's own lists and press Lunar's own controls.
- `AtwMod` finds our own mods by the `META-INF/atw-module` file in their jars, and
  `AtwModPage` shows their settings with the pieces of `OptionsPage`. A mod describes
  itself; nothing here names one. See [MODULE_SETTINGS.md](../MODULE_SETTINGS.md).
- A new kind of Lunar option needs nothing: `OptionsPage` lets it draw itself in a
  row (`Kind.OWN`). `inLunarUnits` gives it a grid that follows the window's size.
- Other Lunar screens draw through a few shared shape methods and one font class,
  redirected to `skin/MenuShapes` and `skin/MenuText`. Shapes change only between
  `menuStarts` and `menuEnds`, so HUD mods keep their look.
- An error costs one drawing (`Safe`) and is logged once. A menu that goes on failing gives way to `SafeScreen`; Lunar's own
  never come back. `Gate` decides which of Lunar's screens may open.
- `hook/LunarNames.java` holds the obfuscated names for the pinned `lunar.jar`.
  Each hook checks a class's structure first; an unfamiliar class is left alone
  and logged, and if it is one of the menus, `SafeScreen` opens instead.
- `skin/Theme` shares `config/theme.json` with the launcher and rereads it at
  most twice a second while a menu is drawn. Its presets must match
  `src/gui/style/accent.cpp`; a test compares them.
- `MenuShapes.Tone` maps only Lunar's own button colors. Match exact colors, not
  hues: a player's color settings are drawn with the same method.
- `Loading`, `Reveal` and `Show` are the game's half of the launch animation; see
  [UI design](../../docs/UI_DESIGN.md#launch-animation). `Paint.alpha` and `Paint.lift`
  fade and move everything drawn while they are set.
- `Sounds` plays the names in `sounds.json`; the files come from `res/sounds`.
  `SoundHook` swaps `gui.button.press` for ours in `SoundHandler.playSound`.
- ATW's and Lunar's menus use `res/fonts/Minecraft.ttf`. `Type.size` only returns
  multiples of eight pixels, which keep every stem one whole width. Text the face
  cannot show, such as accented letters, stays in the original font. The loading
  screen (`Type.loading`) and the launcher take the main menu's small size.
- Minecraft's own buttons use the resource pack's font at the GUI scale (`GameText`).
  Their edge, glow and shadow follow the GUI scale too, not the window.
- `Paint.at(MainMenu.SIZE, ...)` draws the main and game menus a step smaller than the
  design page. `Paint.full()` is the scale without it, for the loading screen's motion.
- Text colors are the constants in `Surface`: `TEXT`, `ON_ACCENT`, `LIT`, `QUIET`, `OFF`.
- `res/mod-icons` comes from `scripts/generate_mod_icons.py`, one icon per Lunar mod id.

Set `ATW_LUNAR_JAR` to the pinned `lunar.jar` and `ATW_NAMED_JAR` to
`.gradle/weave/client-mcp-named.jar` to run the hook tests on the real classes, and `ATW_OPTIFINE_JAR` to an
mcp-named game with OptiFine in it to compare its options with ours.
From Git Bash, redirect the build's input (`</dev/null`), or Gradle can hang.

## Settings tab

`SettingsPage` draws the groups of the shared `SettingsSide` and the rows of `GameRows`, and searches all of them.

- `GameOptions.PARTS` puts every `GameSettings.Options` value in a group, and `LEFT_OUT` names the ones without a row and
  why. `GameOptionsTest` fails for a value in neither. An option of another OptiFine that nobody placed appears under
  Video, Other.
- OptiFine is not on the compile classpath: its options are known by name, and those that are no slider by their field
  (`FIELDS`). Changes go through `setOptionValue` and `setOptionFloatValue`, so chunks, textures and mipmaps load again as
  after a click in the original screens. OptiFine only knows "next": for any other value the field is put on the one
  before it, and then one step does it, with one reload.
- Sliders in `WAITS` load something again. They show the new value while held and set it when let go. All others work at
  once. Saving happens when a slider is let go; `setOptionValue` saves by itself.
- Lunar's options keep their Lunar objects and are drawn by `OptionsPage`. `GameRows.MOVED` sorts some of them by subject;
  the rest stays under Lunar's headings. Lunar's page passes keys only to one of its groups, so a click sets that group.
- A row that cannot be undone asks "Sure?" on its own button.

## Packs page

`skin/PacksPage` draws the rows that `atw-launch --packs` sends (`PackLink`; the messages are in
`src/core/packs/packservice.h`) and loads packs with the calls Minecraft's own screen makes. The
finder starts with the page and ends about 20 seconds after it was last drawn. Without it a
button opens Minecraft's screen. `-Datw.launcher=PATH` names another launcher for tests.

## Skin page

`look/` knows nothing of the game: `ProfileApi` makes the calls, `Look` runs them on one
thread and holds the state, `SkinImage` checks files, and `Body` is the player's shape. `SkinList` is what there is to
pick from: `RecentSkins`, the last 24 worn, in `config/skins`, then `IncludedSkins`. `skin/LookPage` draws the tab, `LookModel` the player, `LookPicker` opens the
system's file window and `LookInGame` shows a change on our own player.

The launcher's Skin tab uses the same classes through `LookService`, a small Java program that
reads and writes one JSON object per line:

- In: `open {id, token}`, `again`, `file {path}`, `wear {skin, slim}`, `remove {skin, slim}`, `cape {cape}` (null for none).
- Out: `model` once (the shape), `picture` once per skin or cape, and `state`
  whenever something changed: what is worn, the list of skins, capes, the message and whether a change can be sent.

- The included skins are Steve and Alex from Minecraft's own file and those of `scripts/versions/skins.json`, which `skins.py`
  puts into `branding/skins` of a package. Their pictures are not in the repository.
- `Look.remove` takes a skin out of the list and leaves the account alone. `config/skins/removed` remembers it: an included
  skin by its name, so it stays away when an update brings another picture, and every skin by its picture, so the one being worn does not come back.
  Wearing it again, from a file for example, puts it back.
- Clicking a skin or cape only previews it. Only `Look.wear` and `Look.wearCape` send a change.
- The game's session token goes into one header, to `https://api.minecraftservices.com` only.
  Errors carry a kind and a status code, never server text. Redirects are not followed.
- A failed change is never repeated by itself, and a 429 locks the buttons for the time Minecraft
  asks for: accounts that kept uploading have been suspended.
- Capes can be worn or taken off if the account owns them. Minecraft has no upload for them.
- `-Datw.look.test=http://127.0.0.1:PORT` uses a server on this computer instead, with a made-up
  token. `FakeMinecraft` in the tests is that server and can be run by itself: port, a file
  holding the mode (`ok`, `401`, `429`, `slow`...), and a folder for sample skins.

## Log hygiene

Two load-time hooks each remove one vanilla log statement:

- `SessionLogRedactionHook` logs `<redacted by ATW>` instead of the access
  token in Minecraft's "(Session ID is ...)" line. The session is untouched.
- `ItemEntityLogHook` drops `EntityItem.getEntityItem`'s "Item entity N has no
  item?!" ERROR, which Hypixel triggered 771 times in a 30-minute session from
  the render path. The stone placeholder it returns is unchanged.

If a pattern is not found (for example, a Lunar change), the hook leaves the
class alone. Set `ATW_NAMED_JAR` to Weave's mcp-named 1.8.9 cache jar to also
test both hooks against the real classes.

Build/test/install with
`scripts/build_mods.ps1 -Modules atw-rebrand -Install` (PowerShell 7, Java 17).
