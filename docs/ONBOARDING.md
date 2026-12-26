# The first start

What a new player sees, what comes over from Minecraft, Lunar and other launchers, and what "Import from Minecraft or Lunar" in the Game tab does later. The pages are `src/gui/widgets/setupview.*`, with
parts in `setupcards.*` and `setupheader.*`. The work behind them is in `src/core/onboard`, which knows nothing about windows.

## The pages

| Page | Shown | |
| --- | --- | --- |
| Color | always | |
| Found on this computer | when a game or Lunar profiles are found | logos, one line of what comes over, one button; "Choose" has the switches |
| Versions | when the package has more than 1.8.9 | the version played last is checked, for a new player 1.8.9 and the newest |
| Sign in | while nobody is signed in, or the saved sign-in does not open here | see [below](#sign-in) |
| Skin | after a sign-in | the launcher's own `SkinPage`, wear button and all |
| Packs | when there are own ones, or Modrinth answers | what is in use is checked |

- Header, card and buttons are the same objects on all pages, so nothing jumps. Only what is in the card changes ([MOTION.md](MOTION.md#rules)).
- Back works everywhere, Enter presses the blue button, Escape goes back.
- The view stays alive behind the launcher until packs and worlds have arrived (`SetupView::working`), and LAUNCH waits for what the game needs (`settling`).

### What is downloaded when

Nobody waits on a page: every page works without the downloads, and somebody who is quick gets the launcher, where LAUNCH shows the rest and starts by itself. `SetupView::fetch` asks `VersionStore` for
what is certain by then, with every page again, so a download that failed is tried once more.

| When | What |
| --- | --- |
| The window opens | 1.8.9, which is always part of ATW (a full package has it already) |
| The search is done, about a second later | the version played last, when there is one |
| The versions page is left | what is checked there. What was taken back is cancelled, 1.8.9 never |

**That is why versions come before the sign-in**: the trip to the browser, the longest errand, falls into the waiting. Skin and packs follow, because they need no download and take as long as somebody likes.
The line at the top of the card shows the version that is loading and what comes after it. It comes and goes only together with a page, so nothing moves away under the pointer.

The skin page needs Java and ATW Rebrand, which a small download gets with 1.8.9. Until those files are here the page says so and looks for them again and again.

## Sign-in

`SignInPanel` (`src/auth/signinpanel.*`), the same as in the launcher's sign-in window, goes Idle, Preparing, Waiting (browser open, code copied), Finishing, Done, or Failed with a way on for each reason
(`MsaAuth::Problem`). A lost connection while the person is in the browser only means to ask again. Leaving the page or closing the window ends it, and nothing is saved afterwards.

The setup opens the saved sign-in as soon as it starts, so by this page it knows whether it is locked, was sealed on another computer, or has run out. Somebody who brought a `config/account.dat` with a
master password along sees "Welcome back" with the password, and "Use another account" below it. After the right password the page waits up to six seconds for a new Minecraft token: if Microsoft wants to see
the player again, that belongs here, and the new sign-in keeps the password.

How the sign-in is kept, and who asks for the password: [SIGN_IN.md](SIGN_IN.md).

## The packs page

It has a tab for each version that was picked, up to four, and the first is the one the player starts with (`picked.first()`, also `config.gameVersion`). The lists are asked for when the versions page is left,
and again when the last answer was empty. Until one is there its tab has empty places for the cards, never packs of another version. A list that grows leaves the cards that are there where they are. Of
the player's own packs only those this version can read are offered.

The popular ones (`packshop.*`) come from Modrinth's `/v2/search`, `/v2/projects` and `/v2/project/ID/version`, with the user agent `ATW-Client/VERSION` and nothing else about anybody.

- Answers and pictures are kept in `data/cache/modrinth` for a day, longer without internet.
- Files come from `cdn.modrinth.com` only and are checked by SHA-512 and size. Only what the player picked is loaded.
- `needsMods()` leaves out packs that do nothing without mods we do not have.
- For 1.8.9 the list is made by hand (`classicPicks()`): open a pack in the game before adding it, and see that it has a file for 1.8.9 with pack format 1.

## What is found (`foundgames.*`)

`FoundGames::search` looks into the official folder with its profiles, Lunar's places (`profiles/*`, `profiles/lunar/*`, `.minecraft/lunarclient`, and the folder chosen in its launcher), Badlion, and the
instance folders of other launchers that the Packs tab knows (`PackPlaces`). It opens options, server lists, `level.dat`, Lunar's profile list and the launchers' own lists of profiles.

- **It never opens a file with accounts or tokens. Nothing found is sent anywhere or logged.**
- On the Mac it leaves out what macOS would ask about, such as an instance in Documents ([which](MAC_BUILD.md#what-macos-asks-about)).
- Lunar and Badlion often play in `.minecraft`, so each folder counts once, servers once by address, packs once by name.
- `programicons.*` reads the logos from the installed programs. They belong to others: never put one into the repository or a package. Without one there is a small drawing of ours.

## What comes over (`importer.*`)

Only copies; packs in use are hard links, as in the Packs tab. What it replaces in the package goes to `data/replaced/<time>` first. `data/cache/import.json` has the hashes of the files after the last import, so
a later one asks before it replaces something the player changed.

| | From | To |
| --- | --- | --- |
| Options, key binds | the game played last, not a modpack; for a version of the same big number one of its own, if that was played within 90 days of it | `options.txt` of every version, also of those that are not downloaded yet; for 1.8.9 `optionsLC.txt` too |
| Servers | all lists, the last played first | `servers.dat` of every version; servers that were there stay below |
| Packs | those in use in that game which fit the version | `resourcepacks`; all others show in the Packs tab where they are |
| Lunar | profiles, `waypoints.json`, `pinned_manager.json`, `favorite_colors.json`, `statistics.json` | both Lunars of the package; ATW's own layout stays as the profile "ATW" |
| Worlds, only when chosen | every `saves` | the first version here that is not older than the world |

Not taken: sign-ins, frame limit, vsync, full screen and other settings of speed and screen (`ours()` in `gameoptions.cpp`), mods, shaders, Lunar's cosmetics cache, and Badlion's own mod settings, which have
another format.

Profiles that come with the package (`branding/profiles`, `sharedprofiles.*`) are no import: every start offers each of them to Lunar's list once. From then on it is the player's, and does not come back when deleted.

### Options between versions (`gameoptions.*`)

- To a newer version the lines go over with the `version:` they had. Minecraft brings them up to date itself, from key numbers to key names as well.
- To an older one nobody converts: key names become numbers for 1.8.9, and `ao`, `graphicsPreset`, quotes and languages what the older game reads.
- Lunar's `optionsLC.txt` wins while it is not older than `options.txt`. It has some values in words of its own (`"fov":"70"`).
- Starting 1.8.9 keeps the player's existing frame limit in both files. The launcher only repairs malformed pack lists and the old stream-server line.
- **A new Minecraft version needs its number** in `kVersions` (`foundgames.cpp`): the `version:` line of an `options.txt` it wrote.

### Lunar's two formats

- The build of 1.8.9 (May 2026) writes format 7, `mods.json` with everything. Current builds write format 44, with a file for each mod in `mods/` beside it.
- A newer build brings 7 up to date when `settings/game/version` says 7, so that file is copied too. For 1.8.9 `forClassicLunar` turns 44 into 7.
- `borderlessFullscreen` stays ATW's in 1.8.9: without it, `fullscreen` in the options changes the screen's mode.

## Tests

Build with `-DATW_TESTS=ON`; the parts of each test are in `scripts/tests/tests.cmake`. **Never make a package from such a build**: its programs take a made-up home folder, Microsoft and Modrinth from the environment.

- `onboard_test` checks finding, options, import, worlds, popular packs and profiles.
- `setup_test` clicks through the real window without a screen, with a stand-in for `atw-launch`; `fast` clicks faster than anything moves.
- To try the setup by hand: `ATW_TEST_HOME` is the home folder (it may have `icons/minecraft.png`, `lunar.png` and `badlion.png`), `ATW_SIGNIN_TEST=http://127.0.0.1:PORT` stands in for Microsoft, `ATW_PACKS_TEST` for
  Modrinth and `ATW_LOOK_TEST` for the [skin service](../weave-mods/atw-rebrand/README.md#skin-engine). With both `ATW_SIGNIN_TEST` and `ATW_LOOK_TEST` the Skin tab uses the saved, made-up sign-in instead of the
  fixed made-up token.
