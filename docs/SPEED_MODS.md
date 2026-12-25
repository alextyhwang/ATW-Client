# Speed mods

The Fabric mods every version but 1.8.9 starts with: how they are picked, how they get into the mods folder, and what goes wrong between them, Lunar and ATW. What
makes 1.8.9 fast, and how to measure frames, is in [PERFORMANCE.md](PERFORMANCE.md).

A mod is on by default only after it was measured and found stable with Lunar.

## Pick them

`scripts/versions/speedmods.txt` lists the mods in order of importance, with the reason above each exception. `speedmods.py` turns it into `speedmods.json`, and
`package.py` puts that into the catalog:

```powershell
python scripts/versions/speedmods.py --cache JARS 26.4.1     # without a version: all, about 20 seconds
```

For each mod it takes the newest release (then beta, then alpha) made for exactly that Minecraft, checks what the jar itself needs and breaks, and puts required
libraries in front. It prints what it left out and why. Marks in the list: `!1.21.11` leaves a mod out on that version, `@darwin/arm64` keeps it to one system,
`~iris` names a mod it cannot run beside.

A new mod also needs:

- its words in `res/mod-texts.json` and an icon ([What a mod does](SHARED_PAGES.md#what-a-mod-does))
- a look at outlines, HUD, menus, the Packs page with a pack, Lunar's editor and every settings page, and a measurement ([below](#measure)).

## Into the mods folder

Their licenses keep the files out of the package. The install brings them from Modrinth, and `src/launch/speedmods.cpp` gets what is missing before a start, checked
by size and SHA-512. Without internet the game starts without them. A build of our own ([Metal](METAL.md#iris-on-pure-metal)) comes with the version instead.

`src/core/mods/gamemods.cpp` owns `data/games/<version>/mods`:

- `atw-speed.json` says which files are ours. A newer pick replaces our older file once it has arrived, and a mod no longer picked goes. **A file whose hash is not
  the one we put there belongs to the player and is never touched.**
- A jar the player added with the same Fabric id counts instead of ours.
- `atw-off.txt` lists the jars switched off. The game's Mods page and the launcher's Mods tab both write it. Only a start renames files (`X.jar` to `X.jar.disabled`
  and back), because a running game holds them open. A speed mod on the list is not downloaded.
- A speed mod whose library is off or missing waits for that start: Fabric would refuse to start the game. So does one of two that exclude each other (`holdBack`).

Most mods keep their config in `data/lunar/offline/multiver/config`, the folder the game starts in, so one file serves every version. Sodium on 1.16.5 uses the
version's own folder. No mod needs a config of ours.

## Traps

- **Outlines and culling.** Outlines win at the game's own two questions, not in any mod: `EntityCullMixin` answers after Sodium whether an entity is in view,
  `SectionCullMixin` whether its part of the world was ever built. Entity Culling asks for the glow itself. Do not use its whitelist: on 1.16.5 a whitelisted player
  that was already hidden stays hidden. The test driver's `culling` reports what really reached the renderer.
- **ImmediatelyFast** draws the plain copy of an invisible player's outline after the colored one, which made it white on 1.21.11. `InvisibleTintMixin` colors both
  from 1.21.9. Its author lists Lunar as unsupported, without a reason; that outline is all we found broken.
- **ModernFix** up to 1.20.3 frees leaked buffers that Lunar has freed already, and the game goes down (`UnsafeBufferHelper.free` on the finalizer thread in
  `hs_err_pid*.log`). So the launcher starts every version with `-Dmodernfix.config.mixin.bugfix.buffer_builder_leak=false`.
- **Fabric API for 1.16.5 to 1.18.2** comes from Modrinth. Lunar's mirror has files of the right name there without any module, and mods that need them start
  halfway: Entity Culling then only works while the camera moves. `pin.py` checks for this.
- **More Culling on 1.20** expects Sodium 0.5 where only 0.4 exists: the game stopped while starting.
- **Phosphor or Starlight** takes the place of ScalableLux on older versions; they exclude each other.
- **Iris and Pure Metal** exclude each other: [METAL.md](METAL.md).
- **VulkanMod** 0.6.8 on 1.21.11 (in place of Sodium, Iris and Better Block Entities) runs with our menus, but swaps red and blue in every outline, so a red team
  looks blue. Its mistake, not worked around.
- **Particle Core** works, but is off: 11 MB with its two libraries, and nobody has measured a gain yet.

## Settings pages of mods

The Mods page opens a mod's settings through Mod Menu's API, whose two small interfaces ATW brings along (`com.terraformersmc.modmenu.api`), so Mod Menu is not
needed. Our copy must have every method of the real one, because with Mod Menu installed the game takes either for everybody. Libraries are recognized by Mod Menu's
own mark. Sodium has no entry, so its Video Settings page stands in, also for mods with a tab there. BadOptimizations opens its text file; that is all it has.

## Measure

`scripts/benchmarks/rounds.py` with the test driver's `settle`, `bench` and `crowd` ([how](PERFORMANCE.md#measure)).

What was decided from the numbers of December 2026 ([all of them](archive/VERSIONS_MEASUREMENTS_2026-12.md#speed-mods)):

- The default set against no speed mods: with 80 players on a fast PC +49 % (26.4.1), +75 % (1.21.11, 1.16.5); on a weak laptop with 40 players +15 % (26.4.1) and
  +40 % (1.21.11). Looking around on 26.4.1 there: the same within the noise.
- Sodium alone brings all or most of it when looking around. The rest of the set shows with many players.
- Connected glass, random mobs and the ATW pack cost nothing beyond the noise of about 10 %, so they are on.
- 26.4.1 stays on Vulkan, the game's own choice: OpenGL averages 5 % more on the laptop, but its 1% lows are lower.
