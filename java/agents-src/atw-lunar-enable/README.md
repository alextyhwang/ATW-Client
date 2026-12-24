# ATW LunarEnable

A Java agent for 1.8.9 that does two things:

- **Servers cannot switch Lunar's mods off.** `BukkitTransformer` empties the handler of the mod-settings packet. `MetadataTransformer` renames the key `modSettings` that Lunar looks for in a server's
  metadata, so that Lunar does not find it. IP, brand, client settings and the sign-in in the same metadata go on working.
- **Fewer starts that end while the sound is set up.** `SoundTransformer` repairs an old mistake of LWJGL 2; the class says which.

It is a port of `LunarEnable` from [`Nilsen84/lunar-client-agents`](https://github.com/Nilsen84/lunar-client-agents), commit `9169a0dd9959cb41f21ebd6ede3b26e3c6fd16ce` (GPL-3.0). The original takes out
the whole method that handles metadata. Hypixel's sign-in needs that method: without it joining ends with `Failed to authenticate your connection!`.

Build it from the repository root:

```powershell
.\java\agents-src\atw-lunar-enable\build.ps1
```

That writes `java/agents/ATWLunarEnable.jar`, which is in the repository, so commit it with the source. A whole CMake build copies it into the package without its ending. `enableLunarEnable` in
`config/settings.json` switches it off.

A transformer that finds nothing says nothing, and the game starts all the same. After a new Lunar build look for the lines `[ATW LunarEnable] Preserved connection metadata` and `Ignored Bukkit` in
`logs/launcher/renderer.log`.
