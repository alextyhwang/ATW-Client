# ATW LevelHead

Standalone Weave mod for the ATW launcher stack. It targets Lunar Client
Minecraft 1.8.9 with Weave Loader 1.4.1 and Java 17.

The mod can show Hypixel network level or BedWars star/FKDR above player heads.
By default, BedWars mode is contextual: active BedWars games show BedWars stats
above heads and in tab, while BedWars lobbies and other Hypixel modes fall back
to normal network LevelHead above heads and in tab. BedWars rows show stars and
FKDR before player names with padding so the FKDR columns align consistently.

## Lobby rendering

Above-head labels waiting for stats share the BedWars waiting-room check
within a rendered frame. The first lookup reads the sidebar, then the others
reuse its yes/no result. A different objective, client tick, frame index or
session forces a fresh check. A missing sidebar clears the result. Tab,
chat, roster and worker lookups still read current state independently.
Player names, network requests and per-mode stats keep their existing lifetimes.

## Screenshots

### BedWars Tab List

BedWars mode adds star and FKDR context directly in tab while preserving
Hypixel's team colors and spacing.

![ATW LevelHead BedWars tab list](docs/images/bedwars-tab.png)

### Above-Head Tag

The above-head renderer shows the same BedWars context in world, including the
player's star and FKDR.

![ATW LevelHead above-head BedWars tag](docs/images/above-head-tag.png)

## Requirements

- Minecraft/Lunar Client 1.8.9.
- Weave Loader/API/Gradle 1.4.1 and a Java 17 JDK.
- Gson and Minecraft classes from the client runtime.
- BedWars mode needs a Hypixel developer API key supplied by the user. Public
  release jars do not include an API key. Add one in game with
  `/atwlh api add <hypixel-api-key>`, or provide it at startup with the
  `ATW_LEVELHEAD_HYPIXEL_API_KEY` environment variable or
  `-Datw.levelhead.hypixelApiKey=...` JVM system property.

Keep the pinned Lunar/Weave stack aligned; command and hook behavior is version-specific.

## Config

Runtime settings are saved to:

```text
<package>/data/home/.weave/atw-levelhead.json
```

Current keys:

- `enabled`: tags and lookups. On unless switched off. Off leaves the shared
  chat command bridge running, because every other mod depends on it.
- `backgroundEnabled`: controls the translucent tag background.
- `displayMode`: `level` or `bedwars`. The default is `bedwars`; this enables
  contextual BedWars stats in active BedWars games and normal network levels
  elsewhere.

Disk cache is saved to:

```text
<package>/data/home/.weave/atw-levelhead-cache.json
```

Cache behavior:

- `level`: Hypixel network levels are cached for 6 hours.
- `bedwars`: BedWars star/FKDR entries are cached for 1 day.

Use `/atwlh clearcache` to clear both in-memory and disk caches.

## Build and install

From the repository root in PowerShell 7:

```powershell
./scripts/build_mods.ps1 -Modules atw-levelhead
```

Artifact: `build/libs/ATWLevelHead-0.1.0-atw-weave1.4.1.jar` beneath this module.
The label-cache candidate is present in source, but the installed baseline was
retained pending Hypixel coverage. Read
[qualification](../../docs/archive/MULTIPLAYER_QUALIFICATION.md) before using `-Install`;
that switch updates both package mod stores. Restart Minecraft after installation.

The source also reuses the formatted player name within one render or roster
scan. A crowded BedWars lobby recording showed repeated display-name construction
in the NPC and visibility checks. Names are read again on the next render so
team and disguise changes remain visible. Verify NPC filtering, team changes,
obfuscated names and missing-tag lookups on Hypixel before promoting this build.

BedWars FKDR/star lookups require your own Hypixel developer API key:

```text
/atwlh api add <hypixel-api-key>
/atwlh api test
```

For clean testing, disable the old `LevelHeadImproved.jar` Java agent if it is
enabled in the launcher. This mod is loaded by Weave from `.weave\mods`, not as
a launcher Java agent.

## Menu page

The client menu (Right Shift, then Mods) has a Level Head page with the same
settings; the format is in [MODULE_SETTINGS.md](../MODULE_SETTINGS.md). The API
key is typed as stars and is never handed back to the menu or written to the log.

## Commands

- `/atwlevelhead status`
- `/atwlevelhead <on|off>`
- `/atwlevelhead reload`
- `/atwlevelhead clearcache`
- `/atwlevelhead background <on|off|toggle>`
- `/atwlevelhead mode <level|bedwars>`
- `/atwlh stats <player/prefix>`
- `/atwlh status <player/prefix>`
- `/atwlh players`
- `/atwlh status`

`/atwlh status` includes the configured mode, effective mode, detected Hypixel
context, and current network fetch state, such as `cache-only`, `fetching:20`,
or `ok:20/20`.

`/atwlh players` fetches stats for players who typed in chat in the last 2
minutes. `/atwlh stats <prefix>` and `/atwlh status <prefix>` prefer recent
chat speakers, then fall back to matching players from the tab list. Player
stats use one Hypixel player API call and include network level, BedWars star,
FKDR, WLR, BBLR, and winstreak.

## Notes

Manual chat commands and Lunar auto-text hotkeys can use different send paths.
This mod keeps a packet-send fallback so Weave commands such as `/togglechams`,
`/history`, and `/atwlh` are handled locally instead of being sent to the
server as unknown commands.
