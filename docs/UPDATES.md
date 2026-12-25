# How the launcher updates itself

For copies from the small download ([DOWNLOADS.md](DOWNLOADS.md#the-small-download)) on Windows, Linux and the Mac. They carry `versions/update.json`; a full package or a developer's build
does not, and nothing of this happens there. The code is in `src/updater`. The versions of Minecraft and their files are another matter: [DOWNLOADS.md](DOWNLOADS.md).

## What the player sees

A button "Update" at the top once everything is downloaded and checked. One click opens the scene ([MOTION.md](MOTION.md#update-scene)): squares burst and build "ATW" while the work is done, the window folds into the
logo, and the new launcher unfolds from it with up to three lines of news, "Play" and "Not now". While a game runs it waits and goes on by itself. Nothing happens without that click, and LAUNCH never waits for any of it.

That scene is for **big updates**, marked in [NEWS.md](NEWS.md). A small one shows the same steps and news as a still picture, as with less motion. `big` in `latest.json` is the build of the last big
update, so a launcher that missed it still plays the scene when a small one came after it.

**Our own copies** (`"nightly": true` in `versions/update.json`) have the whole scene for every update, and it shows our count: "v9" becomes "v10". The new number is `inner` in `latest.json`, the old one the launcher's own
(`BuildConfig::VERSION_TAG`). Both go into `ready.json`, so that the new launcher shows the same. Players never see them.

## Publishing

`small.py` does it with every run, and the upload after it puts it online ([how](DOWNLOADS.md#the-small-download)). [NEWS.md](NEWS.md) needs lines for the version first. It writes

| | |
| --- | --- |
| `versions/update.json` in the package | address, system, version, build and the names of the program's files |
| `get/WORD/latest.json` | for each system the version, its build, the news, the archives, and the hash of the list |
| the list and the files, by their hash | name, SHA-256, size, rights and date of each file, and its pieces, each packed by zlib |

- **Only the build decides what is newer**, never the version, which stays 1.0.0. The build is the time in minutes, so it grows on every computer that packs. The same files again keep the build and are no update; a version can be published as often as needed.
- The three systems are packed on three computers, which use the same SERVER folder one after the other. `get-WORD.json` beside `public` carries their part of `latest.json`, and `small.scripts` writes it with the setup scripts.
- `latest.json` is below `/get`, which is never cached (`HEADERS` in `server.py`): launchers see it at their next look, 2.5 s after they open and then every three hours.
- An installed version puts its large pictures over the small ones in `branding/scenes`. Both hashes are in the list, so an update leaves them. Films and the menu's moving pictures (`.loop`) are not in it at all: they belong to a version.
  When `versions/files.json` has another film or jar for an installed version, LAUNCH fetches that, as after every new package.
- A name the launcher would not take, such as one of the player's folders, stops `small.py`.

The address holds the private word. It is only in the package: never in the repository, a log or a message, and `ReportCleaner` takes it out of crash reports.
Whoever can write to the server can change what runs on the players' computers. `latest.json` is trusted because it comes over HTTPS from that address, and is not signed.

## On the player's computer

Everything lies in `update-files` in the package, so that names can change without copying.

1. **Look and fetch** (`UpdateWork`, on a thread of its own). Only files that differ are fetched, with the engine of the versions (`Downloads`): it goes on where it stopped, and checks size and SHA-256.
   No download while a game runs. Without internet or room, or with a wrong hash, nothing is said unless the player clicked.
2. **Get ready.** The new files are made in `update-files/new`. On the Mac each `.app` as a whole. `ready.json` comes last, when all is on the disk.
3. **Exchange** (`Swap`). The files are checked once more, then only names change: here to `old`, `new` to here, the programs last. Windows allows that for programs that run. `state` holds one word:
   `swapping`, `back`, `fresh`, `tried`, `started`. What is where says how far it got, so the next start of either program finishes it or takes it back (`Swap::settle`). A file has a second name
   while it is exchanged and the Mac exchanges folders in one step, so there is a launcher at every moment.
4. **The new launcher** is started with `--updated` and the window's place. Once its window is there it writes `started`, and the old one ends. If it ends first, or needs more than a minute, the old launcher puts
   its own files back and says so. If the old one is gone too, the next start finds `tried` and goes back. A build that did not start is not offered again until the player asks or a newer one is there.
5. Twelve seconds later the old files are deleted.

Never touched: the folders in `kTheirs` (`updatefiles.cpp`), the same as `THEIRS` in `scripts/update_copy.py`; a test compares them. A mod of 1.8.9 that is switched off stays off.
Files of the player beside ours stay, because only names in `update.json` are ever removed.

## Tests

    ATW_UPDATE_RUN=BUILD/update_run-package python scripts/tests/test_update.py [NAME...]      # Qt's bin in PATH, a build with ATW_TESTS=ON, target update_run

A whole launcher that clicks by itself, with a made-up server for each part: a normal update, connections that break, wrong hashes, a full disk, no internet, the power that goes at five places,
a new launcher that is no program or ends at once, going back at the next start, a running game. It compares every file afterwards. It runs on all three systems, on the Mac with signed bundles.
