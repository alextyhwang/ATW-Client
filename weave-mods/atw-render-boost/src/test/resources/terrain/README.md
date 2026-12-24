# Captured classes for the terrain tests

Thirty files that belong here are classes captured from the running game: Minecraft, Lunar, LWJGL and OptiFine. **They may never be staged or published.** `.gitignore` names each of them, and the
mod and its source archive hold no test resources. Without them the build runs the public tests only and says so. With some of them missing it stops.

They prove that `TerrainHook` accepts exactly the known game and refuses anything else. That cache is off ([Render Boost](../../../../README.md)), so only a change to it needs them.

## Put them in place

Copy them under their own names from these private folders of `upgrade-work/environment-20261005`:

| Files | From |
| --- | --- |
| 4 core classes | `terrain-vao/capture-20261005T055122270Z` |
| 10 support classes | `terrain-implementation/capture-20261005T060457821Z` |
| 1 owner of Lunar's matrix bridge | `terrain-bridge/capture-20261005T061928930Z` |
| 15 classes as they were before the hook, into `hookstage/` with `.dat` added to the name | `terrain-hookstage/*.hook-input.class` |

The last 15 are written from ASM's tree before our change, not the bytes Java loaded. `hookstage-hashes.properties` checks them.

If a capture is lost, make a new one of that very class, reading only, with permission. A made-up class or new fingerprints in `terrain-evidence.properties` would prove nothing.

## Run

```powershell
./scripts/build_mods.ps1 -Modules atw-render-boost -Offline
./scripts/build_mods.ps1 -Modules atw-render-boost -Offline -Tasks @('build','-PterrainCaptureTests=required')
./scripts/build_mods.ps1 -Modules atw-render-boost -Offline -Tasks @('build','-PterrainCaptureTests=required','-PterrainRestartCaptureTests=required')
```

`auto` is the default, `required` fails without the files, `public` leaves them out even if they are there. The last command also compares two starts of the game, from
`terrain-hookstage` and `terrain-restart-evidence/first-start`, which stay where they are.

Passing says nothing about pictures or speed: no test draws on a graphics card.
