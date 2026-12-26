# The guides

Find your task, open that guide. Each stands on its own.

## Everyone

| Task | Guide |
| --- | --- |
| Understand the parts and how they talk | [Architecture](ARCHITECTURE.md) |
| Build the launcher | [README](../README.md#build) |
| Publish a version | [Release](RELEASE.md), with its lines in [News](NEWS.md) |

## The launcher

| Task | Guide |
| --- | --- |
| Change how it looks; the design rules | [Launcher design](UI_DESIGN.md) |
| Change an animation, the loading window or a sound | [Movement and sounds](MOTION.md) |
| Change the first start or what comes over from other launchers | [First start](ONBOARDING.md) |
| Change sign-in, saved accounts or the master password | [Sign-in](SIGN_IN.md) |
| Change what is said after a crash | [Crash help](CRASH_HELP.md) |
| Change how the launcher updates itself | [Updates](UPDATES.md) |

## The game

| Task | Guide |
| --- | --- |
| Change the menus in the game | [Game menus](GAME_MENUS.md) |
| Change Mods, Packs, Shaders or Skin in launcher or game | [Shared pages](SHARED_PAGES.md) |
| Change a mod of 1.8.9 | [Weave mods](../MODS.md) |
| Change the mod of the newer versions | [modern/](../modern/README.md) |
| Change the minimap | [Minimap](MAP.md), [how blocks become the map](../weave-mods/optimal-zone/docs/MAP_TERRAIN.md) |
| Change outlines, aim point or arrow path on 1.8.9 | [Overlay](../weave-mods/optimal-zone/README.md) |
| Change packs, their conversion or custom item textures | [Resource packs](PACKS.md) |
| Change how shaders are offered or loaded | [Shaders](SHADERS.md) |
| Bring shaders to every version and renderer | [the plan](research/shaders-everywhere.md) |
| Change what happens while connecting to a server | [Connecting](CONNECTING.md) |
| Change the marks of players' clients beside names, or their service | [Client marks](CLIENT_MARKS.md), [how other clients do it](research/client-marks.md) |

## Speed

| Task | Guide |
| --- | --- |
| More frames, less memory; how to measure | [Performance](PERFORMANCE.md) |
| Measure a full lobby on 1.8.9, or see where its frames go | [The lobby](LOBBY.md) |
| A quicker start | [Fast starts](FAST_START.md) |
| See what was tried, write down a trial | [Speed log](SPEED_LOG.md) |
| Compare renderer candidates and version groups | [Renderer field](research/renderer-field.md) |
| Share draws between game versions | [Renderer interfaces](../fast/README.md) |
| Choose or update mods for speed in newer versions | [Speed mods](SPEED_MODS.md) |
| 1.8.9 on Vulkan under Windows | [Vulkan](VULKAN.md) |
| Newer versions on Metal | [Metal](METAL.md) |
| 1.8.9 on real Metal, not in a package yet | [Our OpenGL on Metal](../src/mac/atwgl/README.md), its [research](research/metal-1.8.9.md) |
| Reach 1,000 FPS in a lobby, 144 with shaders | [the budget and the order](research/thousand-frames.md) |

## Versions and packages

| Task | Guide |
| --- | --- |
| Add or refresh a Minecraft version | [Versions](VERSIONS.md) |
| Bring out a new Minecraft version quickly | [A new version](NEW_VERSION.md) |
| Change how versions are downloaded, our server, the small download | [Downloads](DOWNLOADS.md) |
| Build or check the Windows package | [Windows package](PORTABLE.md) |
| Build the Linux package | [Linux package](LINUX_BUILD.md) |
| Build the Mac package | [Mac package](MAC_BUILD.md) |
| Leave files out of a package | [Package size](PACKAGE_SIZE.md) |
| Look after the first Mac app, for 1.8.9 only | [The old Mac app](MAC_OLD_APP.md) |

Players read [Windows](WINDOWS.md), [Linux](LINUX.md) and [Mac](MAC.md); each is the README in its package.

## Looks and research

| Task | Guide |
| --- | --- |
| Change names, icons or logos in programs and game; keep Lunar's look out | [Branding](BRANDING.md) |
| Make a banner, a picture or something new with the logo | [Brand kit](../branding/README.md) |
| Change a letter of our font, or test how readable a font is | [Fonts](../scripts/fonts/README.md) |
| See what is known about waiting, for loading screens | [Waiting](research/waiting.md) |
| Work on the flight behind the loading bar | [Cinematic start](research/cinematic-launch.md), [what others did](research/cinematic-launch-prior-art.md) |

Old plans, reviews and measurements are in the [archive](archive/README.md).
