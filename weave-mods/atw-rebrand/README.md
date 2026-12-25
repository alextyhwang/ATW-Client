# ATW Rebrand

The Weave mod that makes 1.8.9 look like ATW: logos, menus, and the engine behind the Skin page. `modern/build.py` also compiles its pages into the mod of the newer versions, so a change here can
change them too. How the menus should look and what their code is made of: [GAME_MENUS.md](../../docs/GAME_MENUS.md).

Build, test and install with `scripts/build_mods.ps1 -Modules atw-rebrand -Install` (PowerShell 7, Java 17). From Git Bash, redirect the build's input (`</dev/null`), or Gradle can hang.

These make the tests check the hooks on real classes; without them those tests are skipped:

| Variable | Points at |
| --- | --- |
| `ATW_LUNAR_JAR` | the pinned `lunar.jar` |
| `ATW_NAMED_JAR` | `.gradle/weave/client-mcp-named.jar`, for Minecraft's own classes |
| `ATW_OPTIFINE_JAR` | an mcp-named game with OptiFine in it, to compare its options with ours |

## Hooks

The list is in `build.gradle.kts`; a hook that is not in it does nothing. `LunarLogoResourceHook` and `MenuLogoOverlayHook` are old ones, not listed.

- `hook/LunarNames.java` holds the obfuscated names for the pinned `lunar.jar`. Each hook checks a class's structure first. An unfamiliar class is left alone and logged, and if it is one of the
  menus, the plain `SafeScreen` opens instead ([Lunar's look never shows](../../docs/BRANDING.md#lunars-look-never-shows)).
- `LunarMenuHook.escape` patches a class in Lunar's `legacy` jar, so check that jar too when Lunar changes.
- `BrandingResourcesHook` adds our logos after the player's resource packs, once per reload: a pack may replace Lunar's logo textures. It touches no other texture and no pack setting. The files come
  from `res/lunar-overrides`, under the prefix `atw-branding/`.
- `ConnectHook` with `connect/` lets the player leave "Connecting to the server" at any moment: [CONNECTING.md](../../docs/CONNECTING.md).
- `SoundHook` hands every sound to `Sounds.replace`, which changes none today: buttons keep Minecraft's click.
- `SessionLogRedactionHook` logs `<redacted by ATW>` instead of the access token in Minecraft's "(Session ID is ...)" line. The session is untouched.
- `RetinaHook` gives 1.8.9 all pixels of a Mac's screen: [Mac package](../../docs/MAC_BUILD.md#all-pixels-in-189).
- `ItemEntityLogHook` drops the "Item entity N has no item?!" error of `EntityItem.getEntityItem`, which Hypixel triggered 771 times in half an hour from the render path. The stone it returns is unchanged.

## Drawing over Lunar's menus

`LunarMenuHook`, `GuiButtonHook` and `GameScreenHook` draw our look over Lunar's and Minecraft's menus. Actions, options and saving stay Lunar's.

- `ModsWindow` replaces the drawing and input of Lunar's window and opens over any screen with `openMods`, `openPacks` or `openSettings(group, heading)`. `ModsPage`, `OptionsPage` and `ProfilesPage`
  read Lunar's own lists and press Lunar's own controls.
- `AtwMod` finds our own mods by the file `META-INF/atw-module` in their jars, and `AtwModPage` shows their settings. A mod describes itself ([MODULE_SETTINGS.md](../MODULE_SETTINGS.md)); nothing here names one.
- A new kind of Lunar option needs nothing: `OptionsPage` lets it draw itself in a row (`Kind.OWN`), and `inLunarUnits` gives it a grid that follows the window's size.
- Lunar's other screens draw through a few shared shape methods and one font class, redirected to `MenuShapes` and `MenuText`. Shapes change only between `menuStarts` and `menuEnds`, so HUD mods keep their look.
- `MenuShapes.Tone` maps only Lunar's own button colors. Match exact colors, not hues: a player's color settings are drawn with the same method.
- `GameActions` has what Minecraft's game menu is for. Minecraft's own screen does the leaving of a world, unseen, because Lunar has a part in it.
- `HudEditor` also opens from the four arrows on the Mods page and from a mod's "Move it", and leads back there.

## The Settings tab of 1.8.9

`SettingsPage` draws the groups of the shared `SettingsSide` and the rows of `GameRows`.

- `GameOptions.PARTS` puts every `GameSettings.Options` value in a group, and `LEFT_OUT` names the ones without a row and why. `GameOptionsTest` fails for a value in neither. An option of another OptiFine
  that nobody placed appears under Video, Other.
- OptiFine is not on the compile classpath: its options are known by name, and those that are no slider by their field (`FIELDS`). Changes go through `setOptionValue` and `setOptionFloatValue`, so chunks,
  textures and mipmaps load again as after a click in the original screens. OptiFine only knows "next": for any other value the field is put on the one before it, and then one step does it, with one reload.
- Sliders in `WAITS` load something again. They show the new value while held and set it when let go; all others work at once. A slider saves when it is let go, `setOptionValue` by itself.
- Lunar's options keep their Lunar objects. `GameRows.MOVED` sorts some of them by subject; the rest stays under Lunar's headings. Lunar's page passes keys only to one of its groups, so a click sets that group.
- A row that cannot be undone asks "Sure?" on its own button.

## Skin engine

`look/` knows nothing of the game. `ProfileApi` makes the calls, `Look` runs them on one thread and holds the state, `SkinImage` checks files, `Body` is the player's shape. `SkinList` is what there is to
pick from: the last 24 worn (`RecentSkins`, in `config/skins`), then the included ones. What the page looks like: [SHARED_PAGES.md](../../docs/SHARED_PAGES.md#skin).

- **The session token goes into one header, to `https://api.minecraftservices.com` only.** Errors carry a kind and a status code, never server text. Redirects are not followed.
- **A failed change is never repeated by itself**, and a 429 locks the buttons for the time Minecraft asks for: accounts that kept uploading have been suspended.
- Only `Look.wear` and `Look.wearCape` send a change.
- `Look.remove` leaves the account alone. `config/skins/removed` remembers an included skin by its name, so it stays away when an update brings another picture, and every skin by its picture, so the one being
  worn does not come back. Wearing it again puts it back.
- Capes can be worn or taken off if the account owns them. Minecraft has no upload for them.
- The included skins are Steve and Alex from Minecraft's own file and those of `scripts/versions/skins.json`, which `skins.py` puts into `branding/skins` of a package. Their pictures are not in the repository.

The launcher's Skin tab uses the same classes through `LookService`, a small Java program with one JSON object per line:

- In: `open {id, token}`, `again`, `file {path}`, `wear {skin, slim}`, `remove {skin, slim}`, `cape {cape}` (null for none).
- Out: `model` once (the shape), `picture` once per skin or cape, and `state` whenever something changed: what is worn, the skins, the capes, the message and whether a change can be sent.

To try it without Minecraft's servers, run `FakeMinecraft` from the tests: port, a file holding the mode (`ok`, `401`, `429`, `slow`...), and a folder for sample skins. Then start the launcher with
`ATW_LOOK_TEST=http://127.0.0.1:PORT`, or the game with `-Datw.look.test=http://127.0.0.1:PORT`. Both use a made-up token.
