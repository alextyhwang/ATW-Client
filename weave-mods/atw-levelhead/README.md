# ATW LevelHead

Shows Hypixel's network level, or Bed Wars stars and FKDR, above heads and in the tab list. It also holds the bridge that brings chat commands from hotkeys to all our mods
([what the mods share](../../MODS.md#what-the-mods-share)).

![Bed Wars stats in the tab list](docs/images/bedwars-tab.png)
![Bed Wars stats above a player](docs/images/above-head-tag.png)

## What it shows when

In the mode `bedwars`, the default, Bed Wars stats appear only in a running Bed Wars game. In its lobbies and everywhere else on Hypixel it is the network level, as in the mode `level`. `HypixelContextDetector` decides
from the words in the sidebar. In the tab list the numbers stand before the name, padded so the columns line up, with Hypixel's team colors left alone.

- Network levels come from Sk1er's service, Bed Wars stats from Hypixel's own API. That needs **the player's own key**. Never put one into the source, a package or the log.
- The key comes from `/atwlh api add <key>`, the menu page, the variable `ATW_LEVELHEAD_HYPIXEL_API_KEY` or `-Datw.levelhead.hypixelApiKey`. The page never gets it back, only stars.
- After "too many requests" both services are left alone for 5 minutes. Keep the pauses between lookups.

| File in `data/home/.weave` | Holds |
| --- | --- |
| `atw-levelhead.json` | `enabled`, `backgroundEnabled`, `displayMode` and the key. `enabled` off stops tags and lookups, never the command bridge |
| `atw-levelhead-cache.json` | levels for 6 hours, Bed Wars stats for a day, each mode by itself. `/atwlh clearcache` empties it |

## Speed

- `WaitingRoomFrame` reads the sidebar once per frame for all labels above heads. It made up a fifth of what a lobby allocated. Another sidebar, tick, frame or session reads again. Tab list, chat and other threads read for
  themselves.
- The text of a label is kept with its tag, and a player's formatted name for one pass only: teams and disguises change. After a change here look at NPCs, a change of team, and names with moving letters, on Hypixel.

## Commands

`/atwlevelhead` or `/atwlh`:

- `status`: settings, the mode that really applies, what Hypixel place it sees, and the lookups (`cache-only`, `fetching:20`, `ok:20/20`)
- `on`, `off`, `mode level|bedwars`, `background on|off|toggle`, `reload`, `clearcache`
- `api add <key>`, `api test`, `api status`, `api clear`
- `stats <name or its beginning>` (or `status <name>`): one lookup with level, star, FKDR, WLR, BBLR and streak. Prefers people who spoke lately, then the tab list
- `players`: the same for everybody who wrote in the chat in the last 2 minutes
- `context`: writes why it takes this place for a lobby or a game to the log. `debug` adds the state of the tab list

## Build

`./scripts/build_mods.ps1 -Modules atw-levelhead` ([MODS.md](../../MODS.md)). Switch the old `LevelHeadImproved.jar` off among the launcher's Java agents while testing; it draws the same labels.
