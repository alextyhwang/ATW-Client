# The Windows package

How the package with 1.8.9 is built, checked and published. The packages for Linux and the Mac are made from it ([LINUX_BUILD.md](LINUX_BUILD.md), [MAC_BUILD.md](MAC_BUILD.md)), so what goes in here
goes in everywhere.

Elsewhere: the other versions and the download for friends in [DOWNLOADS.md](DOWNLOADS.md), sign-in and accounts in [SIGN_IN.md](SIGN_IN.md), what is left out and why in
[PACKAGE_SIZE.md](PACKAGE_SIZE.md). [WINDOWS.md](WINDOWS.md) is for players and goes into the package as its README.

## Where it comes from

`build/` is the seed: a whole private installation with Lunar's files, 1.8.9, mods, settings and the ATW pack. It is not in the repository. `scripts/create_portable_bundle.ps1` copies out of it only what
1.8.9 needs, takes everything personal out (`clean_package.py`) and checks the result (`verify_portable_bundle.ps1`).

The build tree of CMake is another folder, `cmake-build-weave141`. Do not use `build/` as one, and do not move a CMake tree to another path: its cache names the old one.

For a fresh clone, first `./scripts/fetch_weave_runtime.ps1`. It gets Weave's agent, its API and Mojang's 1.8.9 by hash into `runtime/weave`; CMake stops without them. The
package takes the mods that `build_mods.ps1 -Install` put into the seed ([MODS.md](../MODS.md)).

## Building and publishing

With PowerShell 7, Python 3.12 and 7-Zip. Close ATW first and keep a copy of the seed's programs.

```powershell
cmake --build cmake-build-weave141 --target atw-launch atw-config
Copy-Item cmake-build-weave141/atw-launch.exe, cmake-build-weave141/atw-config.exe build/
python -B scripts/vulkan/lunar/prepare.py build --mesa cmake-build-weave141/runtime/java/bin      # Mesa into the seed's Java
./scripts/create_portable_bundle.ps1 -Full -Zip                                                   # releases/ATW-Portable-<time>, its ZIP and SHA-256
```

`python scripts/versions/package.py` then tells the package about the other versions ([DOWNLOADS.md](DOWNLOADS.md)). It works on the folder, so a ZIP with all versions is packed after it. The script for publishing wants a `.sha256` beside the ZIP.

| Option | |
| --- | --- |
| `-Full` | With music, and the check wants every asset by hash, the seven default mods and the ATW pack. Use it for everything that leaves this computer |
| `-SettingsPath FILE` | Other launcher settings than the seed's. Without it the package has no heap size, and the first start chooses one by the player's memory |
| `-CompactRuntime` | Stores the folder packed on NTFS. A ZIP carries none of that; players have `compact_portable_runtime.ps1` |

The first build downloads Mesa and checks it by hash. `-DATW_MESA_DIR=<folder with the two DLLs>` does without the internet.

`./scripts/publish_portable_release.ps1` uploads the newest ZIP to the private repository `alextyhwang/ATW-Client-Portable`. The package has files of Lunar and Minecraft, so it goes nowhere else. The script
refuses a public repository, an archive over GitHub's 2 GiB and one with an account file.

`create_atw_test_bundle.ps1` and the targets behind `ATW_BUILD_LEGACY_TARGETS` belong to an older client and are never shipped.

## Checks

| Command | What it proves |
| --- | --- |
| `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/tests/test_verify_portable_bundle.ps1` | The search for account files works. Run it with Windows PowerShell 5.1, which players have: there `-Include` does nothing beside `-LiteralPath` |
| `powershell -NoProfile -ExecutionPolicy Bypass -File scripts/tests/test_lunar_account_contract.ps1` | The bundled Lunar keeps our accounts ([SIGN_IN.md](SIGN_IN.md#what-the-game-gets)) |
| `verify_portable_bundle.ps1 -BundleDir FOLDER -Release -Full` | The package is whole, its pinned files are the right ones, no account is in it, no path is too long. The build runs it; run it again on an extracted ZIP |
| `python scripts/clean_package.py PACKAGE --check` | Nothing about the person who built it is left |

Then extract the ZIP into a new folder with a space in its name and start it there. `logs/launcher/renderer.log` has to name `zink Vulkan` and the right graphics card.

If a server refuses the player, `atw-launch --online-readiness` tests the account and `scripts/diagnose_server_reachability.ps1` the network, without an account. A successful join is in
`data/home/.lunarclient/offline/multiver/logs/latest.log` as `[CHAT]` lines after `Connecting to`.

## The ATW pack

- The seed has it as a folder, the package as a ZIP: its paths are too deep for the extraction built into Windows.
- `optimize_atw_pack.py` writes that ZIP, because PowerShell 5.1 writes backslashes into archives and Java then finds no asset. Other folder packs still go through PowerShell.
- A ZIP of the same name inside the folder is left out when it holds exactly the same files.
- A new version of the pack: install Pillow and pyoxipng and run `python scripts/optimize_atw_pack.py "<pack folder>" "<new zip>" --optimize-png`. It compares the decoded pixels. Unpack the result over a
  fresh folder of the old name in the seed.
- Only packs that are switched on in the seed's `options.txt` are shipped. `-Full` wants the ATW pack alone.

## Traps

- **`options.txt` of 1.8 is in the Windows code page**, not UTF-8. The section signs in pack names break otherwise.
- **Weave's name tables** (`.weave/.cache/mappings`) have to be in the package. Without them the first start fetches them from three websites and ends when one does not answer. If the script misses one, start
  1.8.9 once in the seed.
- **Lunar loads more libraries than Minecraft's list names** and downloads what is missing. `lunar_libraries.py` finds them in Lunar's own list.
- **Paths inside the package stay under 170 characters.** Without administrator rights Windows cannot switch on long paths, and the player's folder comes in front.
- **Another Java than the bundled one is without our renderer.** `opengl32.dll` and `libgallium_wgl.dll` belong in `runtime/java/bin`, never in Windows' own folders.
- **`data/cache/packs.bin` names folders of the computer** it was made on. Never ship it.
- **Saved settings win over the defaults in the source.** After a change of a default look into the seed's `config/settings.json`.
- **Counters in the HUD** (FPS, ping) are set by `set_hud_defaults.py`, not by the seed's profile.
- 1.8.9 prints its session token into the log. The launcher takes it out (`offlinelauncher.cpp`); keep that when the logs change.
- The bundled Java is new to Windows Firewall in every folder, so it may ask. Playing on servers works after "Cancel".
