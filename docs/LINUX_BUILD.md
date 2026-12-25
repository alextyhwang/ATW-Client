# Building the Linux package

How the package for Linux is made, what differs from Windows and why. What players read is [LINUX.md](LINUX.md), which goes into the package as its README.

```bash
scripts/linux/toolchain.sh TOOLS                                   # once, on Linux: compiler, Qt and libraries in one folder, nothing installed
TOOLS/in.sh cmake -G Ninja -S SOURCE -B BUILD -DCMAKE_BUILD_TYPE=Release -DCMAKE_PREFIX_PATH=TOOLS/qt    # SOURCE and BUILD below TOOLS
TOOLS/in.sh ninja -C BUILD atw-launch atw-config
python3 scripts/create_linux_package.py ATW-Linux --base WINDOWS_PACKAGE --programs BUILD --qt TOOLS/qt --libraries TOOLS/libraries \
    --java zulu17...-ca-jre17...-linux_x64.tar.gz --natives client-natives-linux-x86-v1_8.zip --mods WEAVE_MODS
python3 scripts/versions/package.py ATW-Linux --cache FILES --mods MODS --packs PACKS --server ADDRESS     # docs/VERSIONS.md
python3 scripts/create_linux_package.py ATW-Linux --archive        # ATW-Linux.tar.gz and its SHA-256
```

- The base is a finished Windows package from `create_portable_bundle.ps1`. 1.8.9 with Lunar, Weave, mods, settings and packs is taken from there, so both systems
  have the same files. Only Java, natives, programs and the mods in `WEAVE_MODS` (ATW Rebrand and Raw Input with their Linux parts) differ.
- Start 1.8.9 twice in a copy (`cp -a`), up to the menu and half a minute longer, the second time also into a world with animals for a minute, then `scripts/versions/starts.py COPY ATW-Linux --only-classic`. The first
  start of 1.8.9 then takes half as long ([FAST_START.md](FAST_START.md#before-the-first-start)).
- Lunar gives out the natives of 1.8.9 under `client-natives-linux-x86-v1_8.zip/0b3523f8cb5e6e63dbf7d06dc2f43aa05a1ae8c6`.
- Java for 1.8.9 is Azul's 17, the one `versions.json` pins for 1.17 to 1.20.4. The full Windows package has Oracle's GraalVM 17 there.
- The files keep their dates, from the base to the archive: 1.8.9 orders its class path by them. Copy a package with `cp -a`.
- The menu pictures (`res/menu`) are not in the repository. Copy them before building, or the launcher is plain.

## What is different on Linux

| Part | Where |
| --- | --- |
| X11 before Wayland, menu entry, less motion | `src/util/linuxdesktop.*` |
| The game's window from outside: find, follow, name, picture | `src/util/gamewindow.*`, with libX11 loaded when it is needed |
| Which programs of the package run, and whether a file is open | `src/util/processes.*`, from `/proc` |
| The key for the kept master password | `src/auth/keyring.*`: Secret Service, or a file |
| Java's archives with links and programs | `src/core/versions/tarball.*` |
| One launcher for each package | `alreadyOpen` in `src/apps/config_main.cpp` |
| Sounds | `Output` in `src/util/uisounds.cpp`: PulseAudio or PipeWire, else ALSA |
| Raw mouse of 1.8.9 | `LinuxRawMotion` in the Raw Input mod: XInput 2 through JNA |

- **The game's folder.** Below Java's `user.home` Lunar and Weave look for libraries in `.minecraft` on Linux, not in `AppData/Roaming/.minecraft` as in our package. Without the link
  from `FS::linkMinecraftFolder()` Weave finds no game, and Lunar downloads every library once more, unchecked.
- **`HOME` stays the player's.** Java gets the package's home as `user.home`. With another `HOME` a browser opened from the game would start without bookmarks and sign-ins.
- **The window of 1.8.9 does not say its process**: LWJGL 2 leaves `_NET_WM_PID` out. `GameWindow::find` takes a window without one whose title begins with "ATW Client". Without that the launcher's picture does
  not follow the game's window, its title stays Lunar's, and Space on the loading screen is not heard.
- **`xrandr`.** LWJGL 2 runs this program to learn about the screens and ends the game without it. Many systems no longer have it, so ours is in `tools`, last in the path.
- **JNA.** Lunar stops JNA from unpacking its native part, and Lunar's Linux archive does not have it. It is in `lib/jna`.
- **glibc and libstdc++.** `src/util/olderglibc.h` keeps the launcher at glibc 2.34 and GCC 11. After a change look: `objdump -T atw-launch | grep -oE 'GLIBC(XX)?_[0-9.]+' | sort -Vu`.
- **The bundled libraries** carry `$ORIGIN` as their search path. On a computer that has them anyway one notices nothing when it is missing, so the script checks it.

## Renderer of 1.8.9

The graphics driver's own OpenGL, not Zink as on Windows. On Intel Iris Xe it is twice as fast: 160 against 78 FPS looking around, 189 against 97 with 40 players. The drawing tricks our mods use on Zink
bring nothing there ([numbers](archive/VERSIONS_MEASUREMENTS_2026-12.md#the-renderer-of-189-on-linux)). NVIDIA and AMD cards were not measured on Linux.

To try Zink start with `MESA_LOADER_DRIVER_OVERRIDE=zink GALLIUM_DRIVER=zink ./atw-launch --game-version 1.8.9`; the mods see the second name and turn their Zink tricks on. The crowd's
buffers are on without that ([Overlay](../weave-mods/optimal-zone/docs/RENDERING.md#a-crowd-in-a-handful-of-draws-crowdbodies)); the other tricks together showed nothing certain with Mesa's own driver.
The newer versions keep Minecraft's own choice: OpenGL, and Vulkan from 26.4.

## Tests

`-DATW_TESTS=ON` adds the launcher's own tests (`scripts/tests/tests.cmake`): `ninja atw-tests`, then `ctest -j6`. They run on Windows too.
`python -m unittest scripts.tests.test_linux_package scripts.tests.test_systems` needs neither Linux nor game files.
`atw-launch --account-store-selftest` checks the kept sign-in in an empty copy of the package. Give it a message bus of its own (`dbus-run-session`), or it writes into your real keyring.
