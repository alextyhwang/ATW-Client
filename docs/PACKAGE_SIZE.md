# What the package leaves out

A seed or a Lunar installation has far more than the game ever opens. This is what stays out of the package with 1.8.9, why, and how to check a change. `scripts/create_portable_bundle.ps1` applies it on
Windows. Linux and the Mac take their package from that one, so it counts for them too. `scripts/slim_mac_package.py` has the same rules for [the old Mac app](MAC_OLD_APP.md); change both.

Files about the person who built the package are another matter: `scripts/clean_package.py`. What the small download leaves out besides is in [DOWNLOADS.md](DOWNLOADS.md#the-small-download).

## Left out

| What | Why nobody misses it |
| --- | --- |
| Lunar's Forge mods (`NEU-*`, `SBA-*`, `ReplayMod-*`, `Forge_v*`, `forge-0.1.0-*`), `multiver/config`, `hypixel-skyblock-*` | Only Lunar's Forge loader opens them. `atw-launch` always takes the one for OptiFine |
| `modern-0.1.0-*`, `*-mixins-*`, `.ichor` | For other versions of the game. They have their own Lunar in `data/lunar` |
| Unpacked natives in `multiver` | At launch they come out of `client-natives-*.zip` into `data/natives/<hash>` |
| `.lunarclient/ui` | The web page of Lunar's own launcher. No class of the game reads it |
| Java's `installer`, `svm`, `truffle`, `graalvm`, `jmods`, `include`, `src.zip`, `ct.sym`, `jvm.lib` | Tools for compiling. The fast compiler of the game is `bin/jvmcicompiler.dll`, which stays |
| `opengl32sw.dll`, `D3Dcompiler_47.dll`, `tls/qopensslbackend.dll` | Qt's drawing without a graphics card, Qt Quick, and OpenSSL, which is not shipped. Windows' own TLS does the sign-in |
| Every agent but `NativesPrepare` and `ATWLunarEnable` | The launcher starts no other |
| `versions/1.8.9` in the game folder, library jars with natives | Lunar reads `.minecraft/versions`, Weave `runtime/weave`; the DLLs come from Lunar's ZIP |
| Music (`minecraft/sounds/music/`, 83 MB) | The music volume is 0, and Minecraft opens no sound at volume 0. `-Full` and `-IncludeMusic` bring it, so that the slider works |

All other sounds, languages, Lunar's textures and the enabled resource packs stay.

## Looks unused and is needed

- Weave's name tables in `.weave/.cache/mappings`, and the libraries only Lunar's list names. Without them the first start downloads them, or ends without internet.
- `client-natives-win-x86-v1_8.zip`, although the unpacked natives are gone.
- `msvcp140.dll` and `vcruntime140*.dll` in `runtime/java/bin`, which a new Windows does not have.
- On the Mac the libraries below `Library/Application Support/minecraft`. The old app has only that copy; in today's package it is a link.

## Checking a change

A file that nobody read is no proof: sounds, languages and Java's rare parts stay unread in a short session. Take something out only when both hold.

1. **Nobody reads it.** Copy the package, set the access time of every file to a day long ago, and see that Windows records them (`fsutil behavior query disablelastaccess`; on the Mac `touch -a` does the
   first part). Start signed in, load a world, join a server, open `atw-config`. Files with a new access time were read.
2. **The code says why.** For Lunar's jars that is `Utils::getClassPath` and `getExternalFiles`, for agents `offlinelauncher.cpp`.

Before shipping something that is left out today, do the same the other way round: find the code that opens it.

Then start the smaller package from a new folder, join a server, and compare the game's log with that of the old one. New lines about missing files may only be about music. Run the
[checks of the package](PORTABLE.md#checks). `verify_portable_bundle.ps1` wants every asset but the music, and with `-Full` the music too; a new rule about assets has to go in there as well.

## Tried or thought about, and not done

- **Stronger packing.** Deflate at `-mx=9` saves 0.7 % and takes four minutes more, so the ZIP uses 7. LZMA in a ZIP is smaller, but Windows' Explorer cannot open it. A solid 7z is about 13 % smaller, for people
  who have 7-Zip.
- **A smaller Java with `jlink`.** `lib/modules` is 167 MB and read as one file. GraalVM needs its JVMCI modules, and a missing module only shows on a path that is rarely used. It would need a
  trace of all classes of a long session.
- **The 32-bit DLLs in Lunar's natives ZIP**, about 3 MB. Another ZIP means another hash, and the natives are kept by that.
- **Records and other languages**, about 25 MB. They work today.

The measurements behind this, for Windows and the old Mac app: [PACKAGE_SIZE_MEASUREMENTS.md](archive/PACKAGE_SIZE_MEASUREMENTS.md).
