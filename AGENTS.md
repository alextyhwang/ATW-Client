# Agent notes

This is the independent ATW-Client-Performance checkout. The main client is Lunar Minecraft
1.8.9 with Weave 1.4.1 and Java 17. Every other version runs beside it on its own files
([docs/VERSIONS.md](docs/VERSIONS.md)). Keep other checkouts and global game profiles separate.

## Goal

Someone who knows nothing about Minecraft or mods starts ATW and gets the fastest, best
setup for their computer, on any version Lunar offers. So:

- Good defaults, no choices needed: the launcher picks renderer, speed mods and Java for the
  version and the PC. Vulkan or OpenGL on Windows, whichever measures faster; Metal on the Mac.
- A speed mod is on by default only after it was measured and found stable with Lunar.
- Players who do know mods can add any mod to any version that has a mod loader, and find every
  mod in one place, Lunar's own mod list.

## Read only what the task needs

- Build or change the launcher: [README.md](README.md).
- Change the launcher/config UI: [docs/UI_DESIGN.md](docs/UI_DESIGN.md)
  (Figma reference, tokens, components); styles live in `src/gui/style/atwtheme.*`.
- Change the first start, or what comes over from Minecraft and Lunar:
  [docs/ONBOARDING.md](docs/ONBOARDING.md).
- Change logos, app/process icons or game branding: [docs/BRANDING.md](docs/BRANDING.md).
- Design new branding, banners or screenshots: [branding/README.md](branding/README.md)
  (brand kit and proposal workflow).
- Change launcher settings: `src/config/config.h` and `src/config/config.cpp`
  own schema, defaults and persistence. Add/load/save fields there and consume
  them in launch/UI code. Use `atw-config` for settings; `--gui` and
  `autoLaunchOnOpen` apply to the legacy `atw-client`, not `atw-launch`.
- Change authentication, package paths, releases or diagnose server joins:
  [docs/PORTABLE.md](docs/PORTABLE.md).
- Change another Minecraft version, its mod (`modern/`) or the version picker:
  [docs/VERSIONS.md](docs/VERSIONS.md).
- Change what the player reads after a crash, or the report they copy: [docs/CRASH_HELP.md](docs/CRASH_HELP.md).
- Change any Weave mod: [MODS.md](MODS.md), then that module's README and scoped
  AGENTS.md if present.
- Assess performance or select experiments: [ATW_RENDER_BOOST.md](ATW_RENDER_BOOST.md).
- Find supporting evidence: [docs/README.md](docs/README.md). Load individual
  reports as needed; historical plans and reviews are not a current task list.

## Package boundaries

Canonical executables are `atw-launch` and `atw-config`. Settings live in
`config/settings.json`; Java's private home is `data/home`. Lunar uses
`.lunarclient`, Weave `.weave/mods`, and Minecraft
`AppData/Roaming/.minecraft/lunarclient` beneath that home. Versions other than
1.8.9 use `data/lunar`, `data/games/<version>`, `runtime/java-*` and `versions/`. Keep path changes
aligned with CMake and `scripts/create_portable_bundle.ps1`.
The bundle leaves out files the game never opens (unused Lunar mods, the Lunar
launcher web UI, GraalVM tooling, music); on the Mac, `scripts/slim_mac_package.py`
applies the same rules before `create_mac_app.py`. [docs/PACKAGE_SIZE.md](docs/PACKAGE_SIZE.md)
gives the evidence. Before shipping something it excludes, or excluding something
new, repeat its access-time trace and check the launcher code that loads it.

Use `cmake-build-weave141` as the build tree; `build/` is the existing private
runtime package. Preserve its settings and account when refreshing binaries.
Saved settings may override source defaults; inspect the relevant keys.

## Authentication and distribution

Never print or commit tokens, account files, private settings or runtime payloads.
Lunar's `accounts.json` entry must omit `refreshToken` entirely: even an empty
string triggers Lunar's failing refresh and account invalidation.
Run account-store self-tests only in an empty scratch package.
The release ZIP contains Minecraft/Lunar files and belongs only in the PRIVATE
`alextyhwang/ATW-Client-Portable` repository; the source remote is public.

For packaging/auth changes, run the two regression scripts documented in
`docs/PORTABLE.md` with Windows PowerShell 5.1. Mod builds use PowerShell 7.

## Linux

[docs/LINUX_BUILD.md](docs/LINUX_BUILD.md): toolchain, package, what differs and why. The package takes 1.8.9 from a finished Windows package.
Players read [docs/LINUX.md](docs/LINUX.md), which is the README inside it.

## Mac

[docs/MAC_BUILD.md](docs/MAC_BUILD.md): the package with every version, what differs and why. It is made like the one for Linux.
Players read [docs/MAC.md](docs/MAC.md), which is the README inside it.

## The earlier Apple-Silicon app (1.8.9 only, with its own updater)

Build, package and update details: [docs/MAC_TEST_READY.md](docs/MAC_TEST_READY.md),
[docs/MAC_TEST_BUILD.md](docs/MAC_TEST_BUILD.md) and
[docs/MAC_UPDATES.md](docs/MAC_UPDATES.md). Shared Windows/Mac source is on
`main`; the system seals the sign-in in `config/account.dat` (version 1, Keychain here,
DPAPI on Windows), or a master password does where the player set one (version 2).
Automatic updates come from the native Swift helper `scripts/mac/ATWUpdate.swift`
reading the PRIVATE release feed (tags `mac-stable-vX.Y.Z`); copies from the
small download update themselves instead ([docs/UPDATES.md](docs/UPDATES.md)). The helper's tests run only on a Mac:
`python3 -B -m unittest scripts.tests.test_mac_updater scripts.tests.test_create_mac_app`.
Over SSH the login keychain is locked, so any Keychain write or credential read
must happen in the desktop session (see `scripts/mac/import_github_token.sh`).
Never publish a Mac release as "Latest" (it is the Windows default) and never
grant the Mac more than read access to the private repository where avoidable.
Installed optimization state can differ from source; consult qualification
reports before replacing retained baseline jars.
