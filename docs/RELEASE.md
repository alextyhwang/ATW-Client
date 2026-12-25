# Making a release

One version goes out for Windows, Linux and the Mac. People get the small download with a pasted line ([DOWNLOADS.md](DOWNLOADS.md)); launchers they have update themselves
([UPDATES.md](UPDATES.md)). Alex decides when. What is uploaded under the real word reaches people at once, so everything is tried under another word first (step 5).

Private things stay outside the repository: the server's address, the word in the download line, finished packages, the changed Lunar jars, shared profiles, and the server's folder.
**Keep the server's folder between releases.** Launchers people have still ask for old files by name.

## Numbers and branches

- **Players see 1.0.0**, everywhere and after every update, until Alex says that it is time for another number. It stands in `CMakeLists.txt`, `modern/start/com/atw/start/Patch.java` and
  `weave-mods/atw-rebrand/.../skin/Version.java`; a test compares them.
- **We count v1, v2, v3** (`LCQT_VERSION_TAG` in `CMakeLists.txt`): one more for every release, also a small one. Git tags, [NEWS.md](NEWS.md), logs and our notes use it, nothing a player reads does.
  Our own copies show it in the launcher beside the log button, in the windows' titles and the game's menu: "v8 nightly" from the trial word's page (`small.py --nightly`), "v8 dev" without a page (`BuildConfig::shown`).
  v2 to v4 said 1.0.1 and 1.0.2 outside. The launcher makes its prepared starts anew when this number changes, so never forget it.
- **`main` is the stable branch**: exactly what players have. **`nightly` is ours**: finished work is merged there, from a branch per task.
- The trial word (step 5) is the channel of `nightly`: copies installed with it update themselves to every nightly, all others only to releases.

## 1. Prepare

- [ ] `LCQT_VERSION_TAG` is one more than on `main`.
- [ ] `docs/NEWS.md` has one to three lines for it, and `big` behind its number if the scene shall play. `small.py` stops without them.
- [ ] `python scripts/versions/check.py PACKAGE`: Lunar still gives out every pinned file. If not, pin again ([VERSIONS.md](VERSIONS.md)).
      Ask twice before you believe it: right after an upload some answers fail.
- [ ] Nothing private in the commits since the last release: paths with a user name, mail addresses, the server's address, the word.

## 2. Build

- [ ] The launcher, and [its tests](../README.md#tests) in a build folder of their own.
- [ ] 1.8.9's mods: `scripts/build_mods.ps1` ([MODS.md](../MODS.md)).
- [ ] The newer versions: `modern/build.py` for every version in `scripts/versions/versions.json`. Four at a time are fine.

## 3. The Windows package

Start from a copy of the last clean package, never from one somebody plays with.

- [ ] Copy in the two programs, `java/agents/ATWLunarEnable.jar`, 1.8.9's mods, `branding/`, and `docs/WINDOWS.md` as `README.md`.
- [ ] `python scripts/clean_package.py PACKAGE` takes out everything personal.
- [ ] `python scripts/patch_lunar_branding.py PACKAGE/data/home/.lunarclient/offline/multiver` changes Lunar's names and pictures in 1.8.9's jar.
- [ ] `scripts/versions/server.py FOLDER --mods DIR --packs DIR` fills the server's folder. Then `scripts/versions/package.py PACKAGE ... --server ADDRESS --marks ADDRESS` writes the lists of versions; `--marks` is the address of [services/marks](CLIENT_MARKS.md#test-it-and-put-it-online).
- [ ] Record the starts: play a copy as `scripts/versions/starts.py` describes, twice, once into a world, and let `starts.py COPY PACKAGE` take the caches over. Skipping this makes the first start slow.

## 4. Linux and Mac

Both are made from the finished Windows package: [LINUX_BUILD.md](LINUX_BUILD.md), [MAC_BUILD.md](MAC_BUILD.md). A class cache of 1.8.9 only fits the system it was recorded on, so each has its own.

Pack a Mac ZIP on the Mac with `ditto`, and never again elsewhere: links, rights and signatures get lost. In the private releases a Mac build is never "Latest" (`--latest=false`), because
that place is Windows'.

## 5. Try it

Make the small download of each system with a trial word (`small.py --code WORD --nightly`), and upload the server's folder. Each word has its own page, archives and `latest.json`, so only copies that
were installed with the trial word see it. Then on each system, with an empty list of servers:

- [ ] The pasted line installs it.
- [ ] LAUNCH starts 1.8.9 and one newer version up to the menu, then into a world.
- [ ] The Mods, Packs, Skin and Settings pages open, and the HUD editor.
- [ ] A copy from an earlier trial finds the update, exchanges itself and starts again. Without an earlier one, change a line in the package's README and make the trial once more.

Before you time a start, let `atw-launch --prepare VERSION` finish, as the launcher does after a download. A game that is closed right after the menu has not saved its cache, and the launcher then
prepares the version again in the background.

## 6. Publish

- [ ] `scripts/versions/small.py` with the real word for each system. It writes `latest.json`, the list of files and the setup scripts. Films are in the ones for Windows and the Mac.
- [ ] Upload the server's folder. From here on people get it.
- [ ] Install it once with the pasted line on each system.
- [ ] Bring `nightly` to `main`, tag it with our number (`v5`), and push both branches and the tag.
- [ ] Copies people play with are brought up to date with `scripts/update_copy.py NEW COPY --backup FOLDER`. It leaves everything of the player alone.
      With an installed small download as NEW (1.8.9 downloaded), COPY updates itself from then on. A full package does not.
