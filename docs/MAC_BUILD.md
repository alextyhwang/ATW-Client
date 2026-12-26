# Building the Mac package

How the package for Apple Silicon is made, what differs and why. What players read is [MAC.md](MAC.md), which goes into the package as its README. It is made as the one for Linux is
([LINUX_BUILD.md](LINUX_BUILD.md)): a finished package of another system gives 1.8.9, and only programs, Java and natives differ. What the newer versions draw with is in [METAL.md](METAL.md). The first
app, with 1.8.9 alone and its own updater, is in [MAC_OLD_APP.md](MAC_OLD_APP.md).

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
| The game's window from outside, the order of our windows, less motion | `src/util/gamewindow_mac.mm`, `src/util/macdesktop.h` |
| Which programs of the package run, and whether a file is open | `src/util/processes.*`, through libproc |
| The key for the kept master password | `src/auth/keyring.*`: login Keychain, through `atw-keychain` (`src/mac/keychain`) |
| Sounds | `Output` in `src/util/uisounds.cpp`: an audio queue |
| All pixels of a Retina screen for 1.8.9, and how far fingers moved on the trackpad | `src/mac/scroll.mm`, as `runtime/libatw-scroll.dylib`. Without it 1.8.9 draws in points and takes a mouse with notches for fingers |
| The game comes to the front only when the player asks for it, all versions | `src/mac/front.mm` in the same library, given to Java with `-agentpath` ([MOTION.md](MOTION.md#launch-animation)) |
| A left click with Control held stays one in the game | The same library for 1.8.9, `ControlClickMixin` for the versions before 26.3 |
| Shader looks are written down for the Mac by themselves, as `apple`, `vulkan` or `metal` | `ShaderFiles::renderer` ([SHADERS.md](SHADERS.md)) |

- **Resizing the window of 1.8.9.** macOS renews what a window draws on in the moment its size changes, on its main thread. The game's thread could be handing over a picture just then, and Java crashed in
  Apple's driver (`GLRDrawable::dealloc`) after a few drags of the corner. `scroll.mm` holds that renewal back, and `Retina.renew` asks for it between two pictures. Test it with quick drags, not one.
- **The game's folder.** Lunar and Weave look for libraries in `Library/Application Support/minecraft` below Java's `user.home`. `FS::linkMinecraftFolder()` links that to ours.
- **`HOME` stays the player's**, as on Linux.
- **Keychain.** One small program that never changes owns the key for sign-ins and the kept master password ([SIGN_IN.md](SIGN_IN.md#the-macs-keychain)).
- **A question of `atw-launch` asks for the front again** a moment after its window opens (`SetupDialog::showEvent`). It gets its icon in the Dock at the same time, and macOS drops the first wish: the sign-in window
  lay behind the launcher. To see who has the front use `lsappinfo front` or `SETFRONT` in macOS' log. System Events names the owner of the menu bar instead, and Apple's Python takes the front itself.
- **Protected folders** are never read by themselves ([below](#what-macos-asks-about)).
- **Mice with 2,000 reports a second or more** made clicks late and lost them in 1.8.9, because LWJGL 2 keeps movements and clicks in one short line. [Low Ping Feel](../weave-mods/atw-feel/README.md) leaves the movements out.
- **Control and a click.** On the Mac LWJGL 2, and Minecraft from 1.13 to 26.2, make a right click of a left click while Control is held. Control also sprints: whoever ran at somebody blocked with the
  sword and hit nothing. In the game we take the Control off the click, in menus it stays a right click. From 26.3 on Minecraft has a switch for it, which is off.
- **No closing fade.** It needs a picture of the game's window, for which macOS would ask the player whether ATW may record the screen.
- **No name or picture from outside.** No program may change another's window. The name comes from the bundle around Java and from Lunar's own title.
- **Java's setup outlives a launcher that was killed** by some seconds. It works in a folder of its own, so nothing breaks.
- **Paths with accents** are written differently on the disk (`QFile::encodeName`). Compare them in that form.

## The signature

`relocate_mac_qt.py` signs the programs without a certificate. macOS then knows a program by its very bytes, so each build is another one, and permissions the player gave are asked for again. For the Keychain
`atw-keychain` solves that. **A certificate made by ourselves does not**: two builds with the same one were still refused in the login Keychain (error -25293), though a Keychain file made with `security
create-keychain` lets them, so try such things in the login Keychain. A Developer ID from Apple costs money and was not tried.

## What macOS asks about

`PackPlaces::guarded` names the folders macOS protects: Downloads, Desktop, Documents, iCloud, other clouds, other programs' containers, other disks. The search for packs and the first start leave them out, also
when a link or a profile of Minecraft leads there. Our own folder counts wherever it lies. What the player chooses in the system's file window or drops needs no permission, but only for the program that asked:
so `atw-launch --choose-packs` adds the packs itself, and `--choose-skin` hands the game a copy.

| Question | When |
| --- | --- |
| Downloads, Desktop, Documents | never by itself. Only for a package that lies there, a mod of 1.8.9 or Java agent chosen from there, which the game opens at each start, or a game folder or Java chosen there |
| Microphone | when the player uses voice chat in the game |
| Screen, input, accessibility | never: no picture of other windows is taken ("No closing fade"), and keys come from our own windows |
| Local network | macOS can ask when Multiplayer looks for worlds opened to the network, which Minecraft does. No such question stood in the log of the test Mac |

So the first start has no page about permissions. To see what a program asked for: `log show --last 1h --predicate 'subsystem == "com.apple.TCC"'`, lines with `AUTHREQ_PROMPTING`. Give a test copy names of its own
(`CFBundleIdentifier`), or macOS mixes its answers up with the player's.

## All pixels in 1.8.9

LWJGL 2 counts a Mac's window and mouse in points, of which a Retina screen has half as many each way as pixels, and macOS stretches the picture. `RetinaHook` in Rebrand changes that inside LWJGL's
two classes for the Mac, so the game, Lunar and our pages see one window with more pixels and need to know nothing (`Retina`). It is on for every Mac; `-Datw.retina=false` in the Java arguments switches it off.

- **LWJGL's own switch, `org.lwjgl.opengl.Display.enableHighDPI`, does nothing here.** Lunar's LWJGL for Apple Silicon tells macOS NO whatever the switch says, but reports two pixels per point: the game would
  fill a quarter of its window. So `sharpen()` in `src/mac/scroll.mm` asks macOS itself after each new window, and only its answer switches the rest on. An older library or none leaves everything in points.
- **Lunar has its own copy of Minecraft's GUI scale**, and places the crosshair, the chat and its HUD with it. Its HUD keeps one size by a table for the scales 1 to 4, and
  its crosshair divides its size by the scale. `RetinaHook` corrects all of them. After a new 1.8.9 build of Lunar run `classic_measure.py --only mouse,mouse-before`:
  the same pictures at three scales, in a window and in full screen, and a real mouse in menus, inventory and world, with all pixels and without.
- How far the mouse moved while it is caught stays as macOS says it, so looking around feels the same. Its place in menus is in pixels.
- LWJGL's full screen has its size in pixels already. It gets the desktop's mode with all pixels, which macOS does not list (`Retina.modes`).
- macOS calls LWJGL from its main thread while the game's thread may hold LWJGL's lock and wait for it. Nothing called from there may ask `Display`.
- A window that goes to an ordinary screen is drawn in points again: macOS says the new scale, and that counts as a new size.
- `-Datw.retina.pretend=2` makes Windows or Linux believe in such a window. The game's own pictures are right then, the window is not.

## Tests

Start 1.8.9 from the desktop session, not from SSH alone: there LWJGL 2 gets no display mode and Java crashes in `nGetCurrentDisplayMode`. From SSH, put the command into a small
launch agent with `LimitLoadToSessionType` `Aqua` and load it with `launchctl bootstrap gui/$(id -u) FILE`. The newer versions do not mind.

A full copy (not the small download) can bring the caches of a first start along: [FAST_START.md](FAST_START.md#before-the-first-start). Record those of 1.8.9 on a Mac, those from Windows do not fit.

A test mod for 1.8.9 must not name a screen such as `GuiIngameMenu` in its code: Java then loads that class before ATW Rebrand can change it, and the game shows its own
pause menu without a word in the log. Look it up by name when it is needed.

`-DATW_TESTS=ON`, `ninja atw-tests`, `ctest -j6`, and the Python tests, as on Linux. `scripts/tests/test_mac_package.py` is about this package. `ATW_KEYCHAIN_SERVICE=some.name` gives `atw-launch --account-store-selftest`
entries apart from a player's own. It removes that again.
