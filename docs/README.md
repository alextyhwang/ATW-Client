# Documentation map

Start with the current guide for your task. Read supporting reports only when
you need their evidence; this directory is not a collection to load wholesale.

| Task | Current entry point |
| --- | --- |
| Build and repository layout | [Root README](../README.md) |
| First start, import from Minecraft and Lunar, Modrinth packs | [Onboarding](ONBOARDING.md) |
| Launcher/config UI and Figma reference | [UI design](UI_DESIGN.md) |
| App icons, process names and game logos | [Branding](BRANDING.md) |
| Brand kit: logo files, colours, type, screenshots | [Brand kit](../branding/README.md) |
| Authentication, portable releases, server checks | [Portable guide](PORTABLE.md) |
| What the download contains and why | [Package size audit](PACKAGE_SIZE.md) |
| Remaining portability work | [Portability status](archive/PORTABILITY_TODO.md) |
| Latest local package test | [2026-11-02 smoke test](archive/PORTABLE_SMOKE_TEST_20261102.md) |
| Performance defaults and qualification | [Render Boost status](../ATW_RENDER_BOOST.md) |
| 240 Hz frame intervals, Vulkan and Metal | [Renderer roadmap and hardware probe](archive/RENDER_BACKEND_ROADMAP.md) |
| Windows renderer, upgrades, benchmarks and archived experiments | [Lunar on Mesa Zink](VULKAN.md) |
| Player skins, through-wall masks and nametag measurements | [Crowded 1.8.9 rendering](archive/research/PLAYER_RENDERING_360.md) |
| How the launcher updates itself | [Updates](UPDATES.md) |
| Minecraft versions other than 1.8.9 | [More versions](VERSIONS.md) |
| The window after a crash, its causes and the report | [Crash help](CRASH_HELP.md) |
| Weave changes and deployment | [Mod development](../MODS.md) |
| Native architecture and deferred work | [Architecture status](archive/ARCHITECTURE_TODO.md) |
| Linux: what it runs on, sign-in, where things are | [ATW Client for Linux](LINUX.md) |
| Building and changing the Linux package | [Linux build](LINUX_BUILD.md) |
| Mac: using the package, sign-in, where things are | [ATW Client for the Mac](MAC.md) |
| Building and changing the Mac package with all versions | [Mac build](MAC_BUILD.md) |
| The earlier 1.8.9-only Mac app, download and build | [Mac status and download](MAC_TEST_READY.md) |
| Mac automatic updates, private feed, credential | [Native Mac updates](MAC_UPDATES.md) |

## Evidence and historical material

Implementation, review, research, execution-plan and experiment reports record
specific revisions and test conditions. Their instructions describe those tasks;
they do not authorize starting new work or override current source/runtime pins.
Follow the current summary's links to the report that answers your question.

- Name cache measurements: [NAME_PARSE_PERFORMANCE.md](archive/NAME_PARSE_PERFORMANCE.md).
- OptiFine Render Regions: [RENDER_REGIONS_QUALIFICATION.md](archive/RENDER_REGIONS_QUALIFICATION.md).
- Retained/withheld multiplayer changes: [MULTIPLAYER_QUALIFICATION.md](archive/MULTIPLAYER_QUALIFICATION.md).
- RawInput and PvP qualification: [PVP_RESULTS.md](archive/PVP_RESULTS.md).
- Default-OFF experiments and remaining live coverage: [PVP_EXPERIMENT_TESTING.md](archive/PVP_EXPERIMENT_TESTING.md).
- Early migration evidence: [UPGRADE_VALIDATION.md](archive/UPGRADE_VALIDATION.md).
- Raw committed frame samples: [benchmarks/](archive/benchmarks/).
- Exploratory platform/API research: [research/](research/); not a platform roadmap.

Mac status separates build, offline launch and multiplayer qualification.
The Apple-Silicon package uses OpenGL; Metal research is historical evidence.

Ignored `upgrade-work/` paths in older reports identify local evidence that may
not exist in a fresh clone. They are not prerequisites for canonical builds.
Keep new active instructions in the relevant current guide, not another handoff.
