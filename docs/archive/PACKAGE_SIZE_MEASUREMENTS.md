# Package size audit

## Windows with Zink, December 21

The full account-free package has 1,694 files totaling 681,136,343 bytes
(649.6 MiB before compression). The two Mesa DLLs contribute 61,868,544
bytes in the existing Java runtime. The test process loaded both from
that directory. The export passed full release verification with all
734 indexed assets, nine Weave mods and the 3,113-file ATW pack. A scratch
copy failed verification as expected with a driver removed, a driver
modified and an obsolete launcher added in separate checks.
See [standard launcher verification](VULKAN_MEASUREMENTS.md#standard-launcher-verification).

## Unified Windows package, December 20

The full December 20 export contains 1,692 files (619,092,140 bytes).
The standard ZIP is 388,513,545 bytes and solid 7z is 337,855,915 bytes.
The ZIP extraction matched every staged SHA-256 in a new folder with spaces.
The full verifier rejected a missing Safe Walk jar, ATW pack or music object
in separate negative checks. The account-free extraction used bundled Java
17 and selected a 3 GiB heap on the test PC. The game reached the main menu,
loaded the ATW pack and reported the ledge hook and lean chunk buffers.
Lunar required Microsoft sign-in for world entry. The host had no active
playback endpoint, so audio and gameplay remain unverified on this export.

## Complete Windows build (2026-12-20)

The private 1.8.9 build includes all 734 indexed asset entries, including
the 29 music tracks, nine Weave jars and all 3,113 files in the ATW pack.
Its 1,692 files total 590.4 MiB, or 398.8 MiB stored after NTFS compression.
The ZIP is 370.5 MiB. The baseline solid 7z archive is 322.2 MiB. The latest
HUD-refresh 7z artifact is 323.4 MiB. Both archives were extracted and every
file matched the staged package byte for byte.

To reproduce the smaller archive, run the following from the repository root
with a new output name and 7-Zip installed. Keep the archive private.

```powershell
./scripts/create_portable_bundle.ps1 -OutputDir releases/ATW-Full -Full -CompactRuntime
Push-Location releases
try {
    & "$env:ProgramFiles/7-Zip/7z.exe" a -t7z -mx=9 -mmt=4 -md=64m -ms=on ATW-Full.7z ATW-Full
    if ($LASTEXITCODE) { throw '7-Zip failed' }
} finally { Pop-Location }
```

An access-time trace of the extracted copy through offline world loading
showed zero reads of the music objects at the default muted volume. The
launcher passes the 1.8 asset index to the game, which resolves sounds from
the game folder. This build includes them so the music slider works offline.

The ATW pack fell from 27,751,974 to 20,762,063 bytes after lossless PNG
compression. Java 17 ImageIO returned identical pixels for 2,777 PNGs, and
the other 336 files matched byte for byte. The development seed also held
a 27,961,604-byte backup ZIP containing exactly the same files. The pack
writer checks the paths and file contents before omitting such a backup.

## Windows runtime storage (2026-12-20)

On NTFS, `scripts/compact_portable_runtime.ps1 -BundleDir <folder>` uses
Windows' built-in `compact.exe /C /EXE:LZX` on large read-mostly launcher,
Qt, Java and Lunar files. It checks SHA-256 before and after. The operation
is repeatable and `-Undo` decompresses the selected files. The bundle builder
also accepts `-CompactRuntime` for its local output directory. A ZIP carries
the original file contents, so run the included helper once after extraction.

In a scratch extraction of the November Windows release with the account
omitted, 29 files went from 298,310,846 to 97,394,688 stored bytes in about
seven seconds. Across all 1,660 files, the sum of Windows
`GetCompressedFileSizeW` values fell from 569,795,931 to 368,879,773 bytes,
saving 191.6 MiB (35.3%). This measure excludes directory and other filesystem
overhead. Every path and SHA-256 matched after compression and again after
restoring. The dependency checks, Java 17 startup and Lunar account contract
passed on the compressed copy.

With the same 1,660 files, 7-Zip at `-mx=7` produced a 340,246,563-byte ZIP
in 34 seconds, saving 1.6 MiB over `-mx=5` (341,923,134 bytes in 11 seconds).
The builder now uses level 7 when 7-Zip is installed and keeps the .NET
fallback. Both ZIPs used only Store and Deflate entries.

## Earlier Windows packaging changes

On 2026-11-03 the Windows download shrank from 618 MB to 326 MB (47%). Extracted,
it went from 925 MB to 543 MB and from 8,937 files to 1,660.
`scripts/create_portable_bundle.ps1` applies every rule below. The Mac app
(1.0.4) uses the same rules plus Mac-only ones; see the end.

## How usage was measured

1. A copy of the release package had every file's access time set to 2001.
   This PC records access times (`fsutil behavior query disablelastaccess` = 2).
2. The copy was launched signed in. It reached the title screen, joined
   bedwarspractice.club (an online-mode server) and received chat. `atw-config`
   was opened separately.
3. Files with a new access time were in use. 441 files (569 MB) were read and
   8,687 files (427 MB) were never opened.
4. The launcher source was checked for each never-read item. For example,
   `Utils::getClassPath` and `getExternalFiles` decide which Lunar jars load for
   the OptiFine loader that `atw-launch` always uses.

On-demand files such as game sounds can stay unread in a short session.
Nothing was removed only because it went unread in this run; each cut also
has a code reason below.

## What was removed

| Item | Size | Why it is unused |
|---|---|---|
| NEU, SkyblockAddons, ReplayMod, `Forge_v1_8`, `forge-0.1.0` jars | 67 MB | Only loaded for the Forge loader; `atw-launch` forces OptiFine |
| `multiver/config` (NEU's SkyBlock repository, Forge/SBA settings) | 20 MB, 6,986 files | Data for the mods above |
| `modern-0.1.0`, all `*-mixins-*` jars, `.ichor` Fabric loaders | 25 MB | Classpath skips them for 1.8 and OptiFine |
| `hypixel-skyblock-*.json` | 0.3 MB | SkyBlock data for NEU |
| `multiver/natives`, `multiver/client-natives-win-x86-v1_8` | 39 MB | Natives are extracted from the zip into `data/natives/<hash>` at launch |
| `.lunarclient/ui` (three builds) | 35 MB | The Lunar launcher's web UI; no game class references it |
| Java `lib/installer`, `lib/truffle`, `lib/svm`, `lib/graalvm`, `jvm.lib` | 84 MB | GraalVM updater, native-image and polyglot languages. The Graal JIT is `bin/jvmcicompiler.dll`, and the JIT flags are identical before and after |
| `opengl32sw.dll`, `D3Dcompiler_47.dll`, `tls/qopensslbackend.dll` | 25 MB | Neither app uses OpenGL or Qt Quick, and no OpenSSL DLLs ship; Windows TLS handles sign-in |
| `CustomAutoGG`, `LevelHeadImproved`, `LunarBetterHurtCam`, `WeaveLoader` agents | 3 MB | The launcher passes only `NativesPrepare` and `ATWLunarEnable` |
| Game-folder `versions/1.8.9` jar, native-classifier library jars | 17 MB | Lunar reads `.minecraft/versions`, Weave uses `runtime/weave`, and DLLs come from Lunar's zip |
| Background music (`minecraft/sounds/music/`) | 83 MB | The shipped music volume is 0, and Minecraft never opens a sound at volume 0. Add it back with `-IncludeMusic` |

All other sounds, including jukebox records, all languages, Lunar's textures and
the user's resource packs stay. The verifier still checks every other asset
object and skips only `minecraft/sounds/music/`.

## Validation

The slim package was launched signed in from a scratch copy and joined
bedwarspractice.club with chat. Lunar kept the account. The game menu and the
ATW Options entry rendered with ATW branding. Compared with the full package's
log, the only new lines are Minecraft's one-time warnings for each missing
music file and "Unable to play empty soundEvent: minecraft:music.game". The
release check, the account-file scan and the Lunar account contract test all
pass under Windows PowerShell 5.1. Lunar's mod menu itself was not opened:
the remote key press did not reach it.

## Considered and not done

- **Maximum Deflate (`-mx=9`)** saves 2.3 MB (0.7%) and adds more than four
  minutes per build. LZMA zips are smaller but Windows Explorer cannot extract
  them.
- **A `jlink` Java runtime** could shrink `lib/modules` (167 MB), which is read
  as one file. GraalVM EE with libgraal needs its JVMCI modules, and a missing
  module would only fail on a rarely used path. Worth a separate test with a
  class-load trace of a long session.
- **32-bit DLLs inside Lunar's natives zip.** This is about 3 MB, and rewriting
  Lunar's archive changes the native cache identity.
- **Records and non-English languages** are about 17 MB and 8 MB of audio and
  text that work today. They are kept.

## Mac package

The Mac seed package went from 1,179 MB to 558 MB in 1.0.4, and the archive
from about 875 MB to 364 MB. `scripts/slim_mac_package.py` applies the rules to
a copy of a prepared, credential-free package before `create_mac_app.py`.
`scripts/tests/test_slim_mac_package.py` covers it.

The same Mac trace method (`touch -a`, then one run) confirmed the shared
rules and found Mac-only waste:

| Item | Size | Why it is unused |
|---|---|---|
| Same Lunar mods, data, mixins, web UI, natives folders, old agents and music as Windows | ~280 MB | Same shared launcher code. The natives folders are even Windows DLLs |
| Temurin JDK files: `jmods`, `lib/src.zip`, `lib/ct.sym`, `include`, `man` | 133 MB | The game runs on the runtime and never compiles or links |
| `AppData/Roaming/.minecraft/assets` (a full second copy) | 115 MB | Assets come from the game folder (`lunarclient/assets`) |
| `AppData/Roaming/.minecraft/libraries`, `versions`, `lunarclient/versions` | 39 MB | On macOS, Genesis reads libraries and the version jar only from `data/home/Library/Application Support/minecraft` |
| `atw-config.app/Contents/Frameworks` | 69 MB | Byte-identical to `atw-launch.app`'s copy. It is now a relative link (`--share-qt-frameworks`), and Settings loads Qt through it |

The slim package's Settings app ran and loaded every Qt framework through the
link. An offline game start reached Lunar's started state, and the only
missing-file warnings were for music. (Both 1.0.3 and 1.0.4 also log the same
274 Lunar cosmetic-model warnings; they come from Lunar, not from this change.)
The app bootstrap stages a fresh copy of each new seed and carries over only user
state, so an update also removes the unused files from an installed Mac.

1.0.4 is published as `mac-stable-v1.0.4` (private, not marked Latest). The M2 Pro
updated itself from 1.0.3 through the private feed on 2026-11-04. Its installed
package went from 1,193 MB to 558 MB, the 59 tracked settings, mod and
resource-pack files were unchanged, and no downloaded archive was left in
`updates/`. The archive was uploaded from Blackbox in 50 MB pieces with
per-piece checksums. GitHub timed out a direct upload from the Mac because its
upstream connection kept stalling.
