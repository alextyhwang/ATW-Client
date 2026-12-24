# Building the Mac package

What it is for players: [MAC.md](MAC.md), which also goes into the package as its README. The Mac is done as Linux is ([LINUX_BUILD.md](LINUX_BUILD.md)): a finished
package of another system gives 1.8.9, and only programs, Java and natives differ. The older 1.8.9-only app with its own updater is in [MAC_TEST_READY.md](MAC_TEST_READY.md).

```bash
scripts/mac/toolchain.sh TOOLS                          # once: Qt in one folder. Also needed: Apple's command line tools, cmake, ninja
cmake -G Ninja -S . -B BUILD -DCMAKE_BUILD_TYPE=Release -DCMAKE_OSX_DEPLOYMENT_TARGET=14.4 -DCMAKE_PREFIX_PATH=TOOLS/qt
ninja -C BUILD atw-launch atw-config          # and libatw-scroll.dylib, which atw-launch asks for
python3 scripts/create_mac_package.py ATW-Mac --base LINUX_OR_WINDOWS_PACKAGE --programs BUILD \
    --java zulu17...-ca-jre17...-macosx_aarch64.tar.gz --natives client-natives-macos-aarch64-v1_8.zip
python3 scripts/versions/package.py ATW-Mac --cache FILES --mods MODS --packs PACKS --server ADDRESS     # docs/VERSIONS.md
python3 scripts/create_mac_package.py ATW-Mac --archive        # ATW-Mac.zip and its SHA-256
```

- Copy a package with `cp -cRp`: the files' dates count (1.8.9 orders its class path by them), and on APFS the copy takes no space.
- The menu pictures (`res/menu`) are not in the repository. Copy them before building, or the launcher is plain.
- `modern/ui/atw.js` has Windows' line ends in every checkout (`.gitattributes`), because our server names it by its hash.

## What is different on the Mac

| Part | Where |
| --- | --- |
| Two bundles beside the data; the window's is called "ATW Client.app" | `FS::getPackageRoot`, `FS::program`, `scripts/create_mac_package.py` |
| `atw-launch.app` has no icon in the Dock | `cmake/MacAgent.plist.in` |
| Java as "ATW Client" with its picture, and Game Mode | `src/util/javahost.*`: a small bundle around Java's launcher in each `runtime/java*` |
| The game's window from outside, the animation above everything, less motion | `src/util/gamewindow_mac.mm`, `src/util/macdesktop.h` |
| Which programs of the package run, and whether a file is open | `src/util/processes.*`, through libproc |
| The key for the kept master password | `src/auth/keyring.*`: login Keychain, one entry for each program and package |
| Sounds | `Output` in `src/util/uisounds.cpp`: an audio queue |
| How far fingers moved on the trackpad, for 1.8.9 | `src/mac/scroll.mm`, as `runtime/libatw-scroll.dylib`. Without it 1.8.9 still scrolls, but takes a mouse with notches for fingers |
| Shader looks are seen for the Mac by themselves | `ShaderFiles::named` |

- **The game's folder.** Lunar and Weave look for libraries in `Library/Application Support/minecraft` below Java's `user.home`. `FS::linkMinecraftFolder()` links that to ours.
- **`HOME` stays the player's**, as on Linux.
- **Keychain.** macOS lets only the program that made an entry read it without a question, and a program that was built again is another one. So `atw-config` has
  `atw-launch --account-work` do everything with the saved sign-in ([PORTABLE.md](PORTABLE.md#who-opens-the-sign-in-and-who-asks-for-the-password)),
  `atw-launch` tells the Keychain not to show windows, and an entry that cannot be read counts as none: the master password is typed once more.
- **No closing fade.** It needs a picture of the game's window, for which macOS would ask the player whether ATW may record the screen.
- **No name or picture from outside.** No program may change another's window. The name comes from the bundle around Java and from Lunar's own title.
- **Java's setup outlives a launcher that was killed** by some seconds. It works in a folder of its own, so nothing breaks.
- **Paths with accents** are written differently on the disk (`QFile::encodeName`). Compare them in that form.

## Shader looks

Frames per second in one view of a new world, window of 1280 x 720 points on a Retina screen (2560 x 1440 pixels), Apple M3 Pro, December 23, 2026, one run each, so only for a rough idea:

| | Off | Mellow | MakeUp | BSL | Complementary |
| --- | --- | --- | --- | --- | --- |
| 26.4.1 | 285 | 173 | 85 | 63 | 48 |
| 1.21.11 | 384 | 160 | 93 | 71 | 57 |
| 1.20.1 | 243 | 152 | 78 | 62 | 49 |

## Tests

Start 1.8.9 from the desktop session, not from SSH alone: there LWJGL 2 gets no display mode and Java crashes in `nGetCurrentDisplayMode`. From SSH, put the command into a small
launch agent with `LimitLoadToSessionType` `Aqua` and load it with `launchctl bootstrap gui/$(id -u) FILE`. The newer versions do not mind.

A full copy (not the small download) can bring the caches of a first start along. Lunar names those of 1.8.9 differently on Windows than on the Mac and Linux, so record them on
the system they are for (`scripts/versions/starts.py --only-classic`).

A test mod for 1.8.9 must not name a screen such as `GuiIngameMenu` in its code: Java then loads that class before ATW Rebrand can change it, and the game shows its own
pause menu without a word in the log. Look it up by name when it is needed.

`-DATW_TESTS=ON`, `ninja atw-tests`, `ctest -j6`, and the Python tests, as on Linux. `ATW_KEYCHAIN_SERVICE=some.name` gives `atw-launch --account-store-selftest`
an entry apart from a player's own. It removes that again.
