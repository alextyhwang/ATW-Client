# The old Mac app (1.8.9 only)

The first ATW Client for Apple Silicon: one `ATW Client.app` for `/Applications` with 1.8.9 alone and an updater of its own in Swift. The last version is `mac-stable-v1.0.4`. Read this only to look after a
copy that is still in use, or to publish another version of it. Everything new goes into [today's Mac package](MAC_BUILD.md), which updates itself in another way ([UPDATES.md](UPDATES.md)).

## What belongs to it

| Only for the old app | What it does |
| --- | --- |
| `scripts/create_mac_app.py` | Puts a prepared package into the `.app`. Its `BOOTSTRAP` is the shell program that runs when the app is opened |
| `scripts/mac/ATWUpdate.swift` | The updater, `Contents/MacOS/atw-update`. CMake's target `BuildMacUpdater` builds it, only with `-DATW_ONLY_PROGRAMS=OFF` |
| `scripts/create_mac_update_manifest.py` | The description of a version that the updater reads |
| `scripts/mac/import_github_token.sh` | Gives the updater its access from another computer |
| `scripts/prepare_mac_test.py`, `inventory_mac_runtime.py`, `create_mac_bundle.py`, `config/mac-test-settings.json` | Make the prepared package out of a payload, a Mac Java 17, Mac Lunar files and Qt |
| `scripts/slim_mac_package.py` | Takes out what the game never opens ([PACKAGE_SIZE.md](PACKAGE_SIZE.md)) |
| `scripts/create_mac_transfer.py` | Packed the source and payload for the first Mac build |

Shared with today's package: `scripts/relocate_mac_qt.py`, the Mac parts of `CMakeLists.txt`, the launcher, and the [sign-in](SIGN_IN.md).

## How it runs

The app itself is read-only. On opening, `BOOTSTRAP` takes a lock, lets the updater look for a new version, copies the package inside the app to `~/Library/Application Support/ATW Client/package` when its
`package-id` is another one, and starts Settings from there. `--launch` starts the game directly; other options go to `atw-launch`. Its log is `logs/bootstrap.log` beside `package`.

The updater looks through the newest 100 releases of the private repository for the highest version of its channel. It checks size, SHA-256, paths and every file of the package, then exchanges the two apps in one
step (`RENAME_SWAP`), so there is an app at every moment. Only when the new package is usable is the old app deleted. If that never happens, the next opening brings the old app back and notes the version in
`updates/failed-version`; it is not tried again until that file is deleted or a newer version is there. While a game runs nothing is replaced.

## Build and publish a version

You need a Mac with Apple's command line tools, CMake, Qt, a Java 17 **JDK** for the Mac, Lunar's Mac files with exactly one `client-natives-macos-*` ZIP for 1.8.9, a Minecraft folder with `lunarclient`, the
1.8 assets and all libraries Lunar names, and a payload (mods, agents, Weave, libraries) with a manifest of its hashes. `prepare_mac_test.py --help` lists the options.

```sh
python3 scripts/prepare_mac_test.py --build --arch arm64 ... --work-root NEW_WORK --output PACKAGE       # PACKAGE and NEW_WORK must not exist
cmake --build NEW_WORK/cmake-build --target BuildMacUpdater                                              # NEW_WORK/cmake-build/atw-update
python3 -B scripts/slim_mac_package.py --package PACKAGE --share-qt-frameworks                           # changes PACKAGE itself, so use a copy
python3 -B scripts/create_mac_app.py --package PACKAGE --output 'RELEASE/ATW Client.app' --updater-helper NEW_WORK/cmake-build/atw-update \
    --version 1.0.5 --channel stable --archive RELEASE/ATW-Client-Mac-arm64-1.0.5.zip
python3 -B scripts/create_mac_update_manifest.py --archive RELEASE/ATW-Client-Mac-arm64-1.0.5.zip --output RELEASE/atw-mac-stable.json --channel stable
gh release create mac-stable-v1.0.5 RELEASE/ATW-Client-Mac-arm64-1.0.5.zip RELEASE/atw-mac-stable.json --repo alextyhwang/ATW-Client-Portable --latest=false
```

- **Never as "Latest".** `releases/latest` is the Windows package, and people's links go there. That is what `--latest=false` is for.
- **Only the private repository.** The app has Lunar's and Minecraft's files. The updater has the repository compiled in.
- The version has three numbers and only grows. Tag, ZIP and manifest need exactly these names; beta has `mac-beta-v`, `atw-mac-beta.json` and `--channel beta`.
- Without `--encrypted-account` the app has no sign-in, and that is the rule. The option takes only an `account.dat` with a master password.
- Keep the newest Mac release among the last 100 releases, or installed copies no longer find it.

### Before you publish: what an update deletes

An update keeps only what `STATE` in `BOOTSTRAP` names: `config`, Lunar's settings, `.weave/config`, `options.txt`, `optionsof.txt`, resource packs, and mods the player added. The rest of the old package is deleted.
`saves`, `servers.dat`, `optionsLC.txt`, `screenshots` and the settings of mods directly in `data/home/.weave` are not in the list, so worlds would be lost. Add them first.

### Known obstacles

- `prepare_mac_test.py` refuses every path with a folder called `ATW-Client-Performance`. Clone under another name.
- `create_mac_transfer.py` only runs in a checkout called `ATW-Client-Mac-Metal`, and its kit lacks `patch_lunar_branding.py`, which the build runs. Build from a whole clone instead.
- The payload's manifest has to name every mod in the folder. Take the hashes from the mods that are in use, not from a fresh build, or untested mods slip in.
- Lunar looks for its libraries in `data/home/Library/Application Support/minecraft` on the Mac. `create_mac_app.py` stops when one is missing.
- Weave asks for the game in its usual Mac place before it reads our setting. `create_mac_bundle.py` puts a copy there.

## The updater's access

The updater reads the private repository with a GitHub token in a Keychain entry of its own (`com.alextyhwang.atw-client.github-updates`), apart from the sign-in. Use a fine-grained token for that one repository
with "Contents: read". The one of GitHub's command line tool can write to every repository.

```sh
'/Applications/ATW Client.app/Contents/MacOS/atw-update' --import-github-token-stdin < TOKEN_FILE        # on the Mac's desktop
scp scripts/mac/import_github_token.sh mac:/tmp/ && ssh mac 'bash /tmp/import_github_token.sh' < TOKEN_FILE   # from another computer
```

- Over SSH the login Keychain is locked (error -25308, `credential-unavailable`). The script therefore runs the import in the desktop session, through a launch agent that is used once.
- The token goes through standard input only: never into an argument, a log, a settings file or the app.
- The app is only signed ad hoc. A rebuilt `atw-update` or `atw-launch` is a new program for the Keychain: macOS asks once, or token and sign-in have to be given again. Take the same `atw-update` file for the next version
  when its source did not change.

## When something goes wrong

`atw-update --app '/Applications/ATW Client.app' --check-only` looks without changing anything. It prints one word, which is also in `updates/status.json`:

| Word | Meaning |
| --- | --- |
| `auth-required`, `credential-unavailable` | No token, or the Keychain does not give it. The app starts as it is |
| `invalid-update` | Name, size, hash or content is not what the manifest says |
| `read-only` | The app lies where it cannot be replaced |
| `installation-failed` | Often a full disk. An update needs about 5 GB for a while |
| `rolled-back`, `previous-update-failed` | The new version did not start; see `failed-version` above |

The others are `current`, `available`, `downloading`, `updated`, `busy` and `offline`.

- **Pack and upload.** Only `ditto` keeps rights and links, so never unpack and pack the ZIP on another system. A matching SHA-256 does not prove a whole ZIP, because it may be the hash of a cut one;
  `--archive` reads every file back first. The updater refuses ZIPs of 4 GB and more.
- GitHub ended an upload from a Mac on a slow line. Copying the ZIP to a faster computer in pieces and uploading there worked.

## Tests

On a Mac: `python3 -B -m unittest scripts.tests.test_mac_updater scripts.tests.test_create_mac_app -v`. They build the updater and use made-up apps and a server on the same computer, never the real Keychain or GitHub.
`test_slim_mac_package` runs everywhere. macOS writes the temporary folder both as `/var/...` and `/private/var/...`, so compare paths only after bringing them into one form.

## Reports from that time

[State and tests](archive/MAC_TEST_READY.md), [preparing the package in detail](archive/MAC_TEST_BUILD.md), [the updater and its live test](archive/MAC_UPDATES.md).
