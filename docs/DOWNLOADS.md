# Downloads: versions, our server, the small download

How a Minecraft version gets onto the player's computer, what our server gives out, and how the small download that people get is made. Pinning the files is in
[VERSIONS.md](VERSIONS.md), updates of the launcher itself are in [UPDATES.md](UPDATES.md).

## Getting a version

`VersionStore` (`src/core/versions/versionstore.*`) is all the windows know: state, progress, size, install, cancel, remove. Behind it `VersionInstaller` works in a
thread of its own, one version after the other.

| Files | From | Where they go |
| --- | --- | --- |
| Lunar's jars, browser, menu page, textures | Lunar | `data/lunar` |
| Sounds and pictures, version file, game, libraries | Mojang, Lunar's Maven mirror | `data/lunar/shared/assets`, `data/home/AppData/Roaming/.minecraft` |
| Java | Azul | `runtime/java-<n>` |
| Packs of the shader looks | Modrinth, by the open launcher ([SHADERS.md](SHADERS.md#offer-a-look)) | `data/looks` |
| Fabric API, speed mods | Lunar's mirror, Modrinth | `versions/mods`, `data/games/<version>/mods` |
| ATW's mods, menu script, setup program, converted pack | our server | `versions/mods`, `data/lunar`, `data/games/<version>/resourcepacks` |

- **Trust.** `versions/files.json` in the package names every file with its place, size and hash, ours too. Whoever controls a server can stop an install but not
  change what runs. New files therefore need a new launcher package; no list is read from a server. Only [the launcher's own update](UPDATES.md) trusts our server.
- **What is here already** is not fetched again (`VersionFiles`). Sounds of 1.8.9 are hard-linked, its other files copied. 1.8.9's own files are never written to.
- **Speed.** `Downloads` uses HTTP/2 on 8 connections. 900 small files took 3.7 s on one connection, 1.0 s on eight, and more did not help.
- **Going on.** Files over 2 MB grow in `data/lunar/atw-store/parts` and go on where they stopped, if the server knows ranges. Cloudflare's does not, so ours start
  again.
- **Setup.** `com.atw.start.Setup` in `ATW-start.jar` runs with the package's Java 17 while the rest still arrives. It unpacks, puts ATW's name into Lunar's jars
  (`Brand`), adds our calls (`Patch`) and links our script into the menu page. `package.py` runs the same program on the same jars and pins what comes out, so a
  player gets the bytes we tested.
- `Brand` has to give the same as `scripts/patch_lunar_branding.py`, which 1.8.9 uses. `scripts/tests/test_setup.py` checks it.
- `.tar.gz` (Java for Linux and the Mac) is unpacked by `tarball.*`, which keeps links and programs.
- **The mark.** Everything is made in `atw-store/work` and moved to its place in one step. The last file is `atw-store/ready/<version>` with the version's `pin`, and
  `GameVersions::installed()` reads only that. An install that ends earlier has no mark, and the next one uses what is there.
- `atw-store/have.txt` notes which files were checked, so that nothing is read twice.
- Removing takes what no other installed version needs. `data/games` stays, and so do the libraries that came with 1.8.9 (`keep` in the list).
- Below Java's `user.home` Lunar looks for `.minecraft` where the system usually has it. `FS::linkMinecraftFolder` links that place to ours on Linux and the Mac;
  without it Lunar fetches all libraries again, unchecked.
- A start from a desktop icon does not download. It says that the version is not here yet and opens the launcher.
- The icon pressed twice opens one game: until the menu is there (at most a minute) `data/tmp/starting-VERSION.lock` ends a second start of the same version. Later a second game is possible.

Without a window: `atw-launch --install VERSION...` and `--remove VERSION...`. `package.py --install` uses that to make a package with versions in it. `ATW_FILES`
names a folder of files by hash that is looked into first, such as the packager's cache.

The first version is about 1 GB, 16 s on a fast line and 90 s on a 100 Mbit line; the next ones are 250 to 450 MB.
[Measurements](archive/VERSIONS_MEASUREMENTS_2026-12.md#downloads).

Tests: `versionstore` and `tarball` in `scripts/tests/tests.cmake`, `scripts/tests/test_setup.py`, `test_version_package.py`.

## Our server

It gives out only what is ours, each file named by its SHA-256: the mods, `ATW-look.jar`, `ATW-start.jar`, `modern/ui`, the class lists of starts and the packs. It
is a Cloudflare Worker with static files and no code: free, 25 MB a file, 20,000 files. Nothing lists the names.

```powershell
python scripts/versions/server.py SERVER --mods MODS --packs PACKS       # SERVER/public and SERVER/wrangler.jsonc
npx wrangler deploy                                                      # in SERVER: puts the folder online and prints its address
python scripts/versions/package.py PACKAGE --cache FILES --mods MODS --packs PACKS --server https://ADDRESS
python scripts/versions/check.py PACKAGE
```

- **Keep SERVER for the next release.** An upload replaces the whole folder, and people's launchers still ask for files of older releases.
- The repository is public and the pack is private, so the address is only in the package. Without `--server` our files go into the package (`versions/files`).

## The small download

What people get is the launcher alone, about 22 MB. `small.py` makes it of a finished package of any system:

```powershell
python scripts/versions/small.py PACKAGE OUT --cache FILES --server SERVER --code WORD
npx wrangler deploy                                                      # in SERVER, as above
```

It prints the line people paste: `irm https://ADDRESS/get/WORD/windows | iex` in PowerShell, `curl -fsSL https://ADDRESS/get/WORD/unix | bash` on a Mac or Linux. The
scripts are in `scripts/setup`. The same line again brings the newest version and keeps everything of the player.

- **Every run of `small.py` with an upload after it is an update for everybody.** Installed launchers take it by themselves. It needs lines in [NEWS.md](NEWS.md)
  first ([Publishing](UPDATES.md#publishing)).
- WORD is only in the address, never in the repository.
- Why a pasted line: a file a terminal downloads has no mark "from the internet", so neither SmartScreen nor Gatekeeper asks.
- `catalog.json` has `classic` with a pin, and then 1.8.9 is downloaded like the others (`Version::bundled()` is false).
- Minecraft's files come from Mojang, or from `.minecraft`, Prism, PolyMC, Modrinth or CurseForge on that computer when size and content are right (`Disk::nearby`).
  They are copied, never linked, and nothing is written there. `ATW_NEARBY` names other folders for a test.
- Java is Azul's 17, on Windows with Mesa's OpenGL put into it. It comes first, together with what the skin page needs, because it also runs our setup program.
  Windows unpacks it with its own `tar.exe`, which only gets relative paths: it cannot open names outside the system's code page.
- Files of ours above 24 MB are on the server in pieces packed with zlib (`File::pieces`).
- The class cache is not in it, because it has Minecraft's classes. The launcher makes it after the download ([FAST_START.md](FAST_START.md#before-the-first-start)).
- The pictures of the versions are in it small. The large ones come with the first version, a film with its own version, on Windows and the Mac.
- `clean_package.py` runs over it, and what it calls personal is never put on the server.
