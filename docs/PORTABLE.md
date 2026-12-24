# ATW portable package

ATW Client for Minecraft 1.8.9 (Lunar + Weave) in one folder. No installer and
no administrator rights are needed. Java 17 is bundled. The standard Windows
export chooses the heap on first launch from the destination PC's RAM.
Pass an explicit `-SettingsPath` when building to retain custom heap settings.

## Using it on a Windows PC

1. Download the latest `ATW-Portable-*.zip` from the private releases at
   https://github.com/alextyhwang/ATW-Client-Portable/releases (sign in to a GitHub account with access to that private repository).
2. Right-click the zip, choose **Extract All**, and extract it into a folder you
   own, such as Desktop, Documents or Downloads. Not Program Files.
3. Open the extracted folder and double-click **Start ATW.cmd**. If Windows shows
   "Windows protected your PC", choose **More info** > **Run anyway**. This is
   SmartScreen, not an administrator prompt. The first run clears Windows'
   "downloaded from the internet" mark on the package files.
4. The ATW window opens and shows you around, once. Every step can be skipped:
   - your color;
   - your things from Minecraft, Lunar and Badlion, if you have them: key binds, options, servers, resource packs, and Lunar's
     profiles with their mod settings. **Bring everything over** copies them; nothing changes in the other folders. **Choose**
     leaves single things out, or brings your worlds too;
   - sign-in with Microsoft: your browser opens, and you use the account that owns Minecraft. There is no password to invent;
   - the versions you want to play, which download while you go on;
   - resource packs, your own and popular ones from Modrinth.

   Then press **LAUNCH**. (`Start ATW.cmd --offline` still goes straight to the game.) In the Game tab,
   **Import from Minecraft or Lunar** does the second step again later. How it works: [ONBOARDING.md](ONBOARDING.md).

Windows protects the saved sign-in (`config/account.dat`) for your Windows account on this PC. A copy of the folder on
another PC, or for another Windows user, cannot open it: sign in once more there. It holds Microsoft's refresh token,
which ATW uses to get a fresh Minecraft token (valid about 24 hours) at each start. The refresh token stays valid for
roughly 90 days after its last use; after that, or if Microsoft revokes it, ATW asks you to sign in again. Packages never
contain a sign-in: everybody uses their own account.

If you share your Windows account, or want one sign-in for several PCs, switch on **Master Password** in the Game tab. The
file is then encrypted with that password and opens on any computer where you type it, Windows, Mac or Linux: copy
`config/account.dat` into the other package, and its first start says "Welcome back" and asks for the password instead of
Microsoft. **Change** beside the switch sets another one. Sign-ins that already have a master password keep it. Switching it
off gives them back to Windows. Forgot the password? Choose **Forgot it?** and sign in again; your settings stay.

A relocated Java binary may trigger Windows Firewall's network-access prompt.
The local multiplayer test passed after cancelling it; no firewall rule change
was needed for that test. See [current coverage](archive/PORTABILITY_TODO.md).

Quit with Lunar's in-game close button. Open `atw-config.exe` to change settings.

`data/cache/packs.bin` lists resource packs with their paths on this computer. Never
ship it; the release script copies neither it nor `unlock.dat`.

With a master password, ATW keeps it in `config/unlock.dat`, encrypted by Windows for your Windows account only, so you type
it once on each PC. Clear **Remember on this PC** when typing it to be asked once every time the launcher is opened. Signing out deletes the file, and
packages never include it.

**On a shared PC:** open `atw-config.exe` and choose **Sign out** before you leave,
then delete the folder and the zip. Other Windows users cannot open
`config/account.dat`, but `accounts.json` keeps the current Minecraft token
(about 24 hours) until you sign out.

Launcher settings live in `config/settings.json`. Game files, Lunar settings,
Weave mods and caches live in `data/home`; temporary files live in `data/tmp`;
launcher logs live in `logs/launcher`. The launcher removes the session token
that Minecraft 1.8.9 prints into its logs. Windows and graphics drivers can keep
their own caches; deleting the folder removes ATW's files but is not a secure
erasure of the computer.

The Windows x64 package needs a Vulkan graphics driver and permission to
run programs from your user folders. The standard launcher uses [Mesa](https://docs.mesa3d.org/license.html) Zink
26.3.2 in the bundled Java 17 runtime. No second Java installation or
separate Vulkan shortcut is needed. On a dual-GPU Windows PC the launcher
prefers NVIDIA when present. The tested GPU is an RTX 4070. Other GPUs
have not been qualified. The launcher does not change system graphics
settings. Confirm the renderer in `logs/launcher/renderer.log` by looking
for `zink Vulkan` and the expected GPU name.

The files `opengl32.dll` and `libgallium_wgl.dll` belong in
`runtime/java/bin`. If verification reports a missing or modified file,
extract a fresh copy and run the verifier again. Leave Windows system
directories unchanged. Selecting an external JRE bypasses the bundled
renderer. Memory use can be
reduced in `atw-config.exe` or with `atw-launch.exe --xmx 3072`.

Run `powershell -ExecutionPolicy Bypass -File .\verify_portable_bundle.ps1`
from the extracted folder to check dependencies.

To save about 192 MiB on a local NTFS drive, close ATW and run
`powershell -NoProfile -ExecutionPolicy Bypass -File .\compact_portable_runtime.ps1`
once in the extracted folder. Windows reads these files directly. Add `-Undo`
to restore ordinary storage. If a file is busy, close ATW and repeat the command.
Each new extraction needs its own pass.

## Checking online play

If a server will not let you in, run these from the extracted folder. Neither
prints a token, a code or account data.

1. `atw-launch.exe --online-readiness > readiness.txt`, then open `readiness.txt`.
   It checks, in order: the saved sign-in decrypts for this Windows user; the
   Minecraft token has time left; Minecraft services accept it; Mojang's
   session server accepts a join and confirms it (the same check Hypixel and
   other online-mode servers make); Lunar's `accounts.json` holds the token;
   and the last game log shows Lunar kept the account. `READY` means the
   account side of a server join works. Lunar's `LC Auth ... 403 Forbidden`
   lines are listed for information only: that service serves Lunar cosmetics
   and does not change your account or server sessions.
2. `powershell -ExecutionPolicy Bypass -File .\diagnose_server_reachability.ps1 -Servers mc.hypixel.net,bedwarspractice.club`
   asks each server for its status, the same request as the multiplayer list,
   without signing in. `status_ok` means the network reaches the server; a
   reset or timeout points to the network rather than ATW or the account.
3. In game, join the server. A successful join shows chat; the log
   `data/home/.lunarclient/offline/multiver/logs/latest.log` records it as
   `[CHAT]` lines after `Connecting to <server>`.

## What the package contains

The package is built from the development build's private home and keeps only
what 1.8.9 uses: the launcher, Qt, Java 17, Weave 1.4.1 and its mods, Lunar's
1.8.9 files, the 1.8 asset index and its objects, Lunar settings and the 1.8
profile, `options*.txt`, `servers.dat`, keystrokes and the enabled resource packs.
Folder resource packs are shipped as zip packs, because their deep paths cannot
be extracted by Windows without long-path support.

Building a portable package requires Python 3.9+ on the build machine.
The default Lunar profile puts compact FPS and ping counters on one matching
row in the upper right beneath the movement indicator. CPS uses the same
compact text scale and a center-aware bottom anchor. The minimap stays in the
upper left.

The ATW resource pack writer
uses forward slashes so Java can find the assets even on Windows PowerShell 5.1.
It omits a same-named ZIP inside the pack only after matching all paths and
file contents against the folder. Distinct resources stay at their original
paths even when they share identical bytes.

For a new version of the private ATW pack, install Pillow and pyoxipng on the
build machine and run `python scripts/optimize_atw_pack.py "<pack folder>" "<new zip>" --optimize-png`.
This checks decoded RGBA pixels and keeps PNG metadata intact. Use the verified
contents as the next build seed under the original folder name. The game
reads the finished pack directly.

It never contains worlds, screenshots, replays, logs, caches, other Minecraft
versions or any account file (`accounts.json`, `launcher_lc_msa.json`,
`launcher_accounts.json`, `account.dat`), and nothing else about the person who played in the build folder:
`scripts/clean_package.py` takes out Lunar's statistics, waypoints, saved skins and other profiles, the server list, the
last server and old mod settings, and `clean_package.py PACKAGE --check` looks for them. The build fails if one is present or
if a path is too long for Windows' built-in extraction.

Files the game never opens are left out as well: Lunar's Forge-only mods (NEU,
SkyblockAddons, ReplayMod, Forge) and their data, modern-version and mixin jars,
the Lunar launcher's web UI, pre-extracted natives, GraalVM's updater, native-image
and Truffle files, Qt's software-OpenGL DLLs, old ATW agents and background music.
[PACKAGE_SIZE.md](PACKAGE_SIZE.md) has the evidence for each and the 618 MB to
326 MB result. Add `-IncludeMusic` to the build to ship music again.

The package includes Lunar Client and Minecraft files and must only be shared
through the private release repository.

## Building and publishing

Build both executables in `cmake-build-weave141`. The Windows build
downloads the pinned x64 Mesa archive once and verifies it. For offline
builds configure CMake with `-DATW_MESA_DIR=<extracted-x64-directory>`.
With ATW closed, back up the private seed's executables and runtime.
Refresh the seed without replacing its private home or configuration.

```powershell
cmake --build cmake-build-weave141 --target atw-launch atw-config
Copy-Item cmake-build-weave141/atw-launch.exe,cmake-build-weave141/atw-config.exe build/
python -B scripts/vulkan/lunar/prepare.py build --mesa cmake-build-weave141/runtime/java/bin
```

Run the regression checks below before packaging. A release must contain
the pinned DLLs and one Java runtime. Earlier size figures predate the
59 MiB of uncompressed Mesa files. Publish only to the private repository.

```powershell
./scripts/create_portable_bundle.ps1 -Full -Zip
./scripts/publish_portable_release.ps1
```

Use `-Full` to include music and require all indexed game assets by hash,
the default Weave mods and the ATW pack. Repeat the dependency check with
`-Full` on an extraction to enforce those requirements again.
Add `-CompactRuntime` to the build command to compress the output folder on
NTFS. The ZIP uses standard Deflate and contains the helper for use after
extraction.

Before packaging, run the regression tests with Windows PowerShell 5.1, the
version on a stock Windows PC:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/tests/test_verify_portable_bundle.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/tests/test_lunar_account_contract.ps1
```

`create_portable_bundle.ps1 -Full -Zip` writes `releases/ATW-Portable-<timestamp>`
with its ZIP and SHA-256 file. `publish_portable_release.ps1` uploads the newest archive to the private
`alextyhwang/ATW-Client-Portable` repository. It refuses a public repository, an
archive over GitHub's 2 GiB asset limit and any archive containing an account file.
The old `create_atw_test_bundle.ps1` is for legacy development builds only.

## Microsoft sign-in

Diagnostic launch options:

- `--offline` skips sign-in and starts the game offline.
- `--auth-selftest` checks the live authentication endpoints without signing in.
- `--account-store-selftest` checks account storage. Run it only in an empty
  scratch copy of the package, never in a signed-in installation.
- `--online-readiness` produces the redacted account/session report described above.
- `--sign-in` and `--sign-out` manage the account without starting Minecraft.
- `--master-password` gives the saved sign-ins a master password, or takes it away again.
- `--account-work` and `--password-from` are for the launcher's window, see below.
- `--import-account <file>` consumes a one-time private JSON transfer containing
  `clientId`, `uuid` and `refreshToken`, refreshes the session, checks its profile,
  and saves it in the destination package. On Mac the input must be a
  regular nonsymlink file with mode 0600. Never distribute or log this file.

`atw-launch` signs in with Microsoft's device-code flow, then Xbox Live, XSTS and
Minecraft services. `config/account.dat` is sealed by the system (version 1: Windows DPAPI, a Mac Keychain entry, or
`src/auth/keyring.*` on Linux). With a master password it is version 2, encrypted with a key derived from it. Each account
keeps the protection it has when its session is renewed; only `AccountStore::changePassword` changes it.
Temporary Keychain failures preserve the saved account. On Mac, `atw-config`
reads only nonsecret account metadata and delegates account actions to
`atw-launch`, keeping Keychain access under one executable identity. Run live
Mac sign-in checks through the desktop session: SSH can report Keychain error
`-25308` even while the same launcher succeeds from the desktop.
The launcher keeps several accounts: the current one in `config/account.dat`, each other one in
`config/accounts/<localId>/account.dat`, in the same format. Choosing one swaps the files, and a
switch made in the game is taken over the next time the launcher or `atw-launch` starts. Every
file keeps the name `account.dat`, which is what the release checks and `.gitignore` look for.
At each start `atw-launch` also renews the other accounts (`src/auth/othersessions.*`), so that
switching works in the game. Add accounts in the launcher.

### Who opens the sign-in, and who asks for the password

- The launcher's window has one `AccountSession` (`src/auth/accountsession.*`), which belongs to the account plate. The setup, both
  skin pages, the Game tab and LAUNCH all use it and listen to `changed()`, so the password is typed once and everybody who
  waited goes on. It tries what was typed since the window opened, then the remembered password, renews an old token without a
  window, and asks nobody. `AccountPlate::unlock()` is the only place in the window that opens the password dialog.
- `AccountWork` does the errand: open, renew, change the protection. On the Mac the Keychain answers `atw-launch` alone, so the
  window runs `atw-launch --account-work` for each errand; one line of JSON goes in and one or two come out, through pipes. That
  is also how the window's skin page gets a token of a sign-in without a password there.
- LAUNCH hands the typed password on through `PasswordPipe`: the command line names a pipe that is open for this user only,
  answers once, and only the process LAUNCH has started. `atw-launch` tries that one, then the remembered one, and asks
  itself (`src/auth/accountgate.*`) when it was started without the window or neither fits.
- The remembered password (`config/unlock.dat`) counts for every saved account. Where it cannot be kept the player reads that
  once and types it at each start; it is no error.
- `AccountStore::renew` saves a renewed session where the account is now and never brings back an account or a password that
  was changed or removed meanwhile. `config/account.lock` exists while one of the two programs replaces a file.

The Skin tab hands the token to its Java helper through standard input, never on a command line.
Before each launch the
launcher refreshes the Minecraft token if it expires within 10 minutes and
writes it to Lunar's `accounts.json`. That entry has no `refreshToken` key at
all: at startup Lunar refreshes every account whose refresh token is not null,
using its own client ID. An empty value made that refresh fail, and Lunar then
wiped the access token and dropped the account ("Going to invalidate this
account"). With the key absent Lunar skips the refresh and keeps ATW's token.
`scripts/tests/test_lunar_account_contract.ps1` checks this against the bundled
`lunar.jar`. The default client ID is Microsoft's Nintendo Switch Minecraft
title on login.live.com; `msaClientId` in `config/settings.json` overrides it.

Lunar's assets authenticator answers `403 Forbidden` to this launcher, as it
did with copied Lunar accounts. It runs before and independently of the account
refresh, never changes account tokens, and only affects Lunar cosmetics;
servers and gameplay are unaffected.

## Pinned Weave runtime

This package targets Minecraft 1.8.9, Java 17, and Weave 1.4.1.
`runtime/weave` contains the pinned agent and vanilla Minecraft jar. The API jar
lives under `data/home/.weave/.maven-repository/net/weavemc/api/api-v1_8/1.4.1`.
`weaveOffline` defaults to true; every Weave storage path stays inside the package.
LevelHead owns Lunar hotkey command bridging. Restart Minecraft after replacing mods.

For a source build, run `scripts/fetch_weave_runtime.ps1` before configuring
CMake. It verifies pinned hashes and produces the agent, vanilla Minecraft
1.8.9 jar and API Maven repository under `runtime/weave`; CMake copies the API
into the package's private home. Vanilla download metadata comes from Mojang's
official version manifest. Build canonical mods with PowerShell 7 and `scripts/build_mods.ps1`.
Install only qualified module outputs with `-Modules <name> -Install`; see
[deployment contracts](../MODS.md), especially the retained LevelHead baseline.
These commands require no staged port sources.
