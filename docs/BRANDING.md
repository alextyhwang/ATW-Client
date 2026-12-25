# Name, icons, and keeping Lunar's look away

How ATW's name and icons get into the programs and into Lunar, and why nobody ever sees a menu of Lunar's. How the wordmark and the menus look is in the
[design rules](UI_DESIGN.md#design-rules). Files for posters, posts and new designs are in the [brand kit](../branding/README.md).

## Icons

| | Source | Made by |
| --- | --- | --- |
| App icon in eight accents: the game's (colored tile) and the launcher's (the same tile in dark, letters in the accent), so that nobody mixes the two up | `res/branding/tile.svg` | `python scripts/generate_app_icons.py` (Pillow, Playwright; ImageMagick and Qt cannot draw its filters) |
| Lunar's logo textures, the bare letters without the tile | the letters in `Wordmark.java`, `res/ui/window/label-atw.svg` | `python scripts/generate_branding.py` (Pillow, ImageMagick) |

The results are in Git, so a build needs none of these tools. The running windows follow the accent; the icon inside the `.exe` files is always blue. `res/icon.ico` and `icon-config.ico` are the
launcher's, `icon-launch.ico` and `minecraft.ico` the game's.

Lunar's textures keep Lunar's exact sizes, or its menus lay out wrong. `generate_branding.py` lists them.

## Names of the programs

- **Windows**: the `.rc` files in `res` name the programs. The game runs in `ATW Client.exe`, a copy of Java's `javaw.exe` with only icon and version text replaced, so the taskbar and the volume mixer say
  ATW Client. `scripts/brand_windows_java.py` makes the one of 1.8.9 at build time, `JavaHost` (`src/util/javahost.*`) those of the other versions when they are installed. A Java the player chose is not touched.
- **Mac**: `JavaHost` makes a small `ATW Client.app` around Java's launcher, for the Dock, the menu bar and Game Mode. The launcher's bundle has `atw-launcher.icns`, `atw-launch` has `atw.icns`.
- **Window title**: "ATW Client", our version, and Minecraft's (`Version.TITLE`). Lunar sets its own again and again, so ours is set again too.

## Name and logo inside Lunar

Two programs do the same to Lunar's files, and `scripts/tests/test_setup.py` holds them together: `scripts/patch_lunar_branding.py` for 1.8.9 while CMake builds, and `Brand` in `modern/start` for the newer
versions at their install. **Change both.**

- They replace logo pictures and the words a player reads. Class and package names, translation keys, addresses, everything about accounts and protocols, and credits stay. What a server is told is in
  [What a server hears](#what-a-server-hears).
- Signed jars are refused. A logo of Lunar's in a place we do not know stops both with its name.
- Never commit a patched jar.
- A finished 1.8.9 package gets a new rule only when `patch_lunar_branding.py` runs over its `offline/multiver` again. That changes `lunar.jar`, so its class cache has to be recorded again
  ([FAST_START.md](FAST_START.md)).
- On 1.8.9 a player's resource pack may bring Lunar's logo textures, so ATW Rebrand adds ours after all packs at each reload.

Tests: `python -B -m unittest scripts.tests.test_branding scripts.tests.test_setup`, and the tests of [ATW Rebrand](../weave-mods/atw-rebrand/README.md). Then start the real package and look at the title, the icon in
the taskbar, the main menu and the settings, with a resource pack on: a build alone does not show which picture wins. If a picture of the window is blank, use Minecraft's own screenshot (F2).

## What a server hears

Servers get our own name and nothing that hides what runs. `DebugScreenHook` (1.8.9) and `ServerBrandMixin` change the one message; `ClientBrandRetriever` itself stays Lunar's, because Lunar's own parts read it.

| | 1.8.9 | 26.4.1 | Whose |
| --- | --- | --- | --- |
| Brand | `ATW Client` | `ATW Client,fabric` | ours. Before: `lunarclient:VERSION`, `lunarclient:VERSION,fabric` |
| Channels, as an answer to a server that names its own | `lunar:apollo apollo:json lunarclient:pm` | while connecting Fabric API's, `fabric:registry/sync` and others; in the world by Lunar's code also its own three and `badlion:timers` | Lunar's and Fabric's, stay: Apollo works with them |
| Mod list | none | `minecraft:mod_list`, empty | Minecraft's own |
| Handshake | the address alone | the same | nothing added |

- **What reads the brand.** Apollo, Lunar's features on servers, finds its players by the channels, so those go on working. Servers and plugins that look for `lunarclient` in the brand no longer count our players: a rank or
  message for Lunar players, a list of allowed clients, statistics.
- **Players on Lunar Client still see ours as Lunar.** Lunar's service says so, because our game signs in there. That goes with the sign-in and stays.
- Port 25620 of the [connect server](../scripts/tests/connect/README.md) writes down what a game says.

## Lunar's look never shows

Nothing of ours falls back to Lunar's menus, and Lunar cannot open them by itself. An error of ours costs one drawing, never the look.

| | 1.8.9 | Newer versions |
| --- | --- | --- |
| A drawing of ours fails | `skin/Safe`: that part is drawn plain for this frame, logged once, tried again with the next | `AtwScreen` with `menu/Safe`: the frame is a plain menu, and the page is tried again |
| A menu goes on failing | `SafeScreen`, a main and game menu of Minecraft's rectangles and letters | the same plain menu stays, and works |
| Lunar opens a screen | `ScreenGateHook` asks `skin/Gate` first: friends, cosmetics, skins, emotes, store, messages and bug reports stay closed | `Menus.instead` puts ours in its place before it is there. `Patch` cuts the routes in `Patch.SHUT` in Lunar's jar |
| A page of Lunar's we use | drawn by our skin | its screen draws nothing until `Menus` names the route in `atw.page`; `modern/ui/atw.js` keeps the web page invisible but for `USED` |
| Messages in the corner | never added | never added |
| A hook finds nothing after an update | `atw.unfamiliar` is set and `Gate` opens `SafeScreen` | `Patch` stops the packaging with the name of the place |

- **A setting for something that is shut is not offered.** `res/settings-shown.json` lists those by what is shut (`out`; `out-newer` for the versions after 1.8.9) and has our words for the ones whose
  own words name Lunar. `skin/Offered` reads it for lists, key binds and search in both games. Saved values stay. What hides or eases what other players wear, their emotes and sprays, has a use and stays.
  One setting names Lunar on purpose: `MarkRow`, where it is the client of other players ([Client marks](CLIENT_MARKS.md)). Words nobody has looked at yet say "client" for Lunar. `test_settings_shown.py` checks the list against `scripts/tests/search/lunar.txt`, which is renewed with the
  [search lists](SHARED_PAGES.md#searching); `RowTour.list` names those left in a running game.
- **`Menus.USED`, `USED` in `atw.js` and `Patch.SHUT` belong together.** Opening one can give settings in `res/settings-shown.json` a use again. To use another page of Lunar's, add its route to the first two and take it out of the third.
- **What Lunar asks comes in our window.** All its questions are one class, with its lines and what hears the answer: a server that wants to send the player on (its setting "Verify transfers", on by
  default), servers where leaving a game is punished, a crosshair code that replaces the player's. `skin/Question` knows that class by what it holds, in both games, and takes the words through
  `Offered.plain`; for a transfer it shows the address with Stay and Join. `Menus.instead` and `Gate` put `AskScreen` in its place. Escape refuses, Enter agrees to nothing, and a click in the first half
  second does not count, because a question can come up in a fight. Test: port 25618 of [the local server](../scripts/tests/connect/README.md) for 1.8.9, the driver's `sendon ADDRESS` in the others.
- **Leaving a world is never held back.** Lunar would ask in its own window, with its setting "Smart disconnect" on or with friends in the world. `Patch.unasked` and `LeaveHook` (1.8.9) take the question out,
  so a saved "on" does nothing, and the setting is not offered.
- Lunar ends the game when its main menu stays empty for some seconds ("main menu stayed blank"). `Patch` takes that check out; without it, hiding the menu would be a crash.
- Lunar's main menu, `/home`, opens unseen behind ours whenever the title screen is asked for, and Lunar's start waits for it. A page that is open gets every click and key, so `Patch.unheard` says
  no for that one; without it our buttons are dead after leaving a world. To test it: the driver's `open title`, then a real click.
- As long as that page is open it works for every frame, though nothing of it is seen: on the laptop 75 instead of 11 percent of the graphics chip, and 47 instead of 120 FPS in our menu. So `Menus.rest`
  shows our menu once more when Lunar has reported `/home`, which closes it. In the log `menu page at /home` has to be followed by `menu page at /`.
- Without an account Lunar puts its page in the place of the server list before `Menus.instead` sees the list. So our button says itself that the list was asked for (`Menus.openServers`), and
  the launcher's sign-in opens.
- To provoke errors in newer versions, use the driver's `fail MainMenu` (`PauseMenu`, `ModsWindow`, `Loading`, ...); `lunars btnLocker` presses one of Lunar's own buttons. On 1.8.9 start with
  `-Datw.fail=title,background` (`custom`, `layout`, `editor`, `window`, `loading`); `once` in front lets each fail one time.
